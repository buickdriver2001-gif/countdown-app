import com.wanderstar.app.*
import java.io.File
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Draws named views of the galaxy with the game's own renderer, writing the GL calls to a trace that replay.py
 * plays back into PNGs. Usage: ShotKt view [view...]
 */
val ASSETS = "/home/claude/countdown-app/wanderstar-app/app/src/main/assets/shaders/"

fun main(args: Array<String>) {
    val views = if (args.isEmpty()) listOf("space") else args.toList()
    val gl = TraceGl("/tmp/ws/trace.bin")
    val r = Renderer(gl) { File(ASSETS + it).readText() }
    // The made models: read from the app's assets, pictures decoded with ImageIO
    val assetRoot = File(ASSETS).parentFile
    r.ship.loadAsset = { n -> File(assetRoot, n).takeIf { it.exists() }?.readBytes() }
    r.ship.decodeImage = { b -> javax.imageio.ImageIO.read(java.io.ByteArrayInputStream(b))?.let { im ->
        val w = im.width; val h = im.height; val px = IntArray(w * h); im.getRGB(0, 0, w, h, px, 0, w); ShipModel.Image(w, h, px) } }
    r.init()
    while (!r.initStep()) Thread.sleep(5)
    r.resize((System.getenv("W") ?: "1280").toInt(), (System.getenv("H") ?: "720").toInt(), 1f)
    val wantWeather = System.getenv("WEATHER")?.toIntOrNull()
    System.getenv("CLOUDSTEPS")?.toIntOrNull()?.let { r.cloudSteps = it }
    if (System.getenv("GFX") == "1") { r.shadowSize = 2048; r.smoothEdges = true; r.airReflections = true; Foliage.reach = 1.4 }
    val kindWanted = System.getenv("KIND")?.let { k -> Kind.values().first { it.name == k } } ?: Kind.LUSH
    // The home system, or the first system with a planet of the wanted kind
    val sysIndex = System.getenv("SYS")?.toInt() ?: if (kindWanted == Kind.LUSH) Galaxy.home else
        (0 until Galaxy.COUNT).first { i -> Galaxy.system(i).planets.any { it.kind == kindWanted && !it.moon } }
    val sys = Galaxy.system(sysIndex)
    val s = Scene()
    s.system = sys
    for (p in sys.planets) {
        System.getenv("COVER")?.let { p.cloudCover = it.toFloat() }
        s.bodies.add(Body(p, r))
    }
    val wantRings = System.getenv("RINGS") != null
    val home = s.bodies.firstOrNull { it.spec.kind == kindWanted && !it.spec.moon && (!wantRings || it.spec.rings) }
        ?: s.bodies.first { !it.spec.moon && (!wantRings || it.spec.rings) }
    println("system ${sys.name}: planet ${home.spec.name} ${home.spec.kind} R=${home.R.toInt()} sea=${home.spec.liquid} clouds=${home.spec.cloudCover}")
    for (v in views) {
        // A trailing digit picks the ship design ("landed2")
        val base = if (v.last().isDigit()) v.dropLast(1) else v
        s.shipDesign = if (v.last().isDigit()) v.last() - '0' else 0
        setUp(base, s, home)
        if (System.getenv("PULSE") != null) { s.pulse = System.getenv("PULSE").toFloat(); s.vel.set(s.camFrame.fwd).scale(30000.0) }
        if (System.getenv("CRUISE") != null) {
            s.courseOn = true; s.courseTo = 7; s.cruise = 1f; s.cruiseProgress = System.getenv("CRUISE").toFloat(); s.pulse = 1.6f
            s.superPulse = (System.getenv("SUPER") ?: "0").toFloat()
            s.courseDir.set(s.camFrame.fwd)
        }
        s.near = s.bodies.minByOrNull { it.altitude(s.cam) / it.reach }
        // Let the terrain build (drawing without recording the draws), then draw the frame for real
        // (the very first frame is kept: it paints the sky)
        if (wantWeather != null) { s.weatherBody = s.near ?: s.bodies.first(); s.weather = wantWeather; s.weatherAmt = 1f; s.lightning = if (wantWeather == 3) 0.8f else 0f; s.boltAt.set(s.cam).add(s.camFrame.fwd, 900.0) }
        if (wantWeather != null) { s.weatherBody = s.near ?: s.bodies[0]; s.weather = wantWeather; s.weatherAmt = 1f; s.lightning = if (wantWeather == 3) 0.8f else 0f; s.boltAt.set(s.cam).add(s.camFrame.fwd, 1500.0) }
        if (v == views.first()) repeat(8) { r.draw(s) }
        gl.muted = true
        var n = 0
        val t0 = System.currentTimeMillis()
        while (n < 400) {
            r.draw(s)
            n++
            if (n > 8 && s.bodies.all { it.terrain.pending == 0 && (it.foliage?.busy != true) }) break
            Thread.sleep(15)
        }
        gl.muted = false
        r.draw(s)
        println("$v: settled in $n frames (${System.currentTimeMillis() - t0} ms), chunks drawn ${r.chunksDrawn}, exposure ${r.exposure}")
        gl.snapshot(v)
    }
    gl.close()
}

/** Puts the camera (and ship) where view [v] wants them. */
fun setUp(v: String, s: Scene, b: Body) {
    val sun = b.sunDir
    // A direction round the planet from the sun by [deg] degrees (about an axis square to the sun)
    fun round(deg: Double, tilt: Double = 0.3): V3 {
        val ax = V3().cross(sun, V3(tilt, 1.0, 0.2).norm()).norm()
        val a = Math.toRadians(deg)
        val c = cos(a); val sn = sin(a)
        val d = sun.dot(ax)
        val cx = V3().cross(ax, sun)
        return V3(sun.x * c + cx.x * sn + ax.x * d * (1 - c), sun.y * c + cx.y * sn + ax.y * d * (1 - c), sun.z * c + cx.z * sn + ax.z * d * (1 - c)).norm()
    }
    s.shipShown = false; s.onFoot = false; s.shipNearGround = false
    s.time = 1000.0
    when (v) {
        "space" -> {
            val d = round(62.0)
            s.cam.set(b.pos).add(d, b.R * 2.7)
            val toP = V3(b.pos.x - s.cam.x, b.pos.y - s.cam.y, b.pos.z - s.cam.z).norm()
            // look a little to one side so the air's edge and space both show
            val side = V3().cross(toP, sun).norm()
            val look = V3(toP.x + side.x * 0.18, toP.y + side.y * 0.18, toP.z + side.z * 0.18)
            s.camFrame.look(look, V3(sun.x, sun.y, sun.z).add(d, 0.4))
            s.fov = 1.0f
        }
        "deep" -> {
            // Out between the planets, looking along the galaxy's disc
            s.cam.set(b.pos).add(round(40.0), b.R * 12.0)
            s.camFrame.look(V3(0.8, 0.05, 0.6), V3(0.0, 1.0, 0.0))
            s.fov = 1.2f
        }
        "rings" -> {
            val n = V3(b.spec.ringNormal[0], b.spec.ringNormal[1], b.spec.ringNormal[2])
            val d = round(60.0)
            s.cam.set(b.pos).add(d, b.R * 4.5).add(n, b.R * 1.8)
            val toP = V3(b.pos.x - s.cam.x, b.pos.y - s.cam.y, b.pos.z - s.cam.z).norm()
            s.camFrame.look(toP, n)
            s.fov = 1.1f
        }
        "high", "low", "ground", "dusk", "noon", "cloudview" -> {
            val deg = when (v) { "dusk" -> 86.0; "ground" -> 79.0; "noon" -> 35.0; "low" -> 70.0; else -> 66.0 }
            // Find land near the sea at about that sun angle
            var best = round(deg); var bestScore = -1e9
            for (k in 0 until 400) {
                val d = round(deg + (k % 20 - 10) * 0.6, 0.3 + (k / 20) * 0.13)
                val h = b.world.height(d.x, d.y, d.z, 2f)
                val score = if (h > b.world.sea + 4) -kotlin.math.abs(h - b.world.sea - 40.0) else -1e6
                if (score > bestScore) { bestScore = score; best = d }
            }
            val g = b.world.groundRadius(best.x, best.y, best.z, 1.2f)
            val alt = when (v) { "high" -> 2600.0; "low" -> 260.0; else -> 1.8 }
            s.cam.set(b.pos).add(best, g + alt)
            // (cloudview: CH cloud-layers' thicknesses above the layer's middle; -2 below it, 0 in it, 2 above it)
            if (v == "cloudview") {
                val span = (b.spec.airHeight * 0.22).coerceIn(150.0, 700.0)
                s.cam.set(b.pos).add(best, b.R + b.spec.cloudHeight + span * (0.15 + (System.getenv("CH") ?: "2").toDouble()))
                println("cloudview: ${"%.0f".format(span)} m thick layer, ${"%.0f".format(b.spec.cloudHeight)} m up; camera ${"%.0f".format(s.cam.dist(b.pos) - b.R)} m up (ground ${"%.0f".format(g - b.R)} m)")
            }
            val up = best
            // Face the sun's side of the horizon, a little to the side of it
            val toward = V3(sun.x, sun.y, sun.z).add(up, -sun.dot(up)).norm()
            val side = V3().cross(toward, up).norm()
            val dir = V3(toward.x * 0.8 + side.x * 0.6, toward.y * 0.8 + side.y * 0.6, toward.z * 0.8 + side.z * 0.6)
            val tilt = when (v) { "high" -> -0.35; "low" -> -0.18; "cloudview" -> (System.getenv("TILT") ?: "-0.1").toDouble(); else -> 0.04 }
            dir.add(up, tilt).norm()
            s.camFrame.look(dir, up)
            s.fov = 1.1f
            if (v == "ground" || v == "dusk" || v == "noon") s.onFoot = true
        }
        "ship" -> {
            val d = round(55.0)
            s.shipShown = true
            s.shipPos.set(b.pos).add(d, b.R * 1.9)
            val toP = V3(b.pos.x - s.shipPos.x, b.pos.y - s.shipPos.y, b.pos.z - s.shipPos.z).norm()
            val side = V3().cross(toP, sun).norm()
            val fwd = V3(toP.x + side.x * 0.5, toP.y + side.y * 0.5, toP.z + side.z * 0.5).norm()
            s.shipFrame.look(fwd, V3().cross(side, fwd))
            s.shipFrame.roll(0.25)
            // Chase camera: behind, above, a little to the side
            s.cam.set(s.shipPos).add(s.shipFrame.fwd, -17.0).add(s.shipFrame.up, 4.5).add(s.shipFrame.right, 3.0)
            val look = V3(s.shipPos.x - s.cam.x, s.shipPos.y - s.cam.y, s.shipPos.z - s.cam.z).norm().add(s.shipFrame.fwd, 0.6).norm()
            s.camFrame.look(look, s.shipFrame.up)
            s.fov = 1.0f
            s.engine = 0.6f
            s.gear = 0f
            // (BEHIND: straight behind and a little above, as in flight; ENGINE: how hard the engines are going)
            if (System.getenv("BEHIND") != null) {
                s.shipFrame.look(fwd, V3().cross(side, fwd))
                s.cam.set(s.shipPos).add(s.shipFrame.fwd, -15.0).add(s.shipFrame.up, 2.6)
                s.camFrame.look(V3(s.shipFrame.fwd.x, s.shipFrame.fwd.y, s.shipFrame.fwd.z).add(s.shipFrame.up, -0.05).norm(), s.shipFrame.up)
            }
            System.getenv("ENGINE")?.let { s.engine = it.toFloat() }
        }
        "hangar" -> {
            setUp("landed", s, b)
            val f = s.shipFrame
            val up = V3(s.shipPos.x - b.pos.x, s.shipPos.y - b.pos.y, s.shipPos.z - b.pos.z).norm()
            s.cam.set(s.shipPos).add(f.fwd, 11.0).add(f.right, -10.0).add(up, 6.0)
            val at = V3(s.shipPos.x, s.shipPos.y, s.shipPos.z).add(f.fwd, -0.8).add(up, -0.6)
            s.camFrame.look(V3(at.x - s.cam.x, at.y - s.cam.y, at.z - s.cam.z).norm(), up)
            s.fov = 0.78f
        }
        "inside" -> {
            // Docked, inside the station's hangar (ANG: where the camera's drifted to)
            setUp("space", s, b)
            s.hangar = true
            s.hangarAng = (System.getenv("ANG") ?: "0").toDouble()
            s.time = 20.0
        }
        "station" -> {
            setUp("space", s, b)
            val up = V3(0.0, 1.0, 0.0)
            val toB = V3(b.pos.x - s.cam.x, b.pos.y - s.cam.y, b.pos.z - s.cam.z).norm()
            val side = V3().cross(toB, up).norm()
            s.stationPos.set(s.cam).add(toB, 400.0)
            s.stationFwd.set(V3(-toB.x, -toB.y, -toB.z).add(side, 0.9).norm())
            s.stationUp.set(V3().cross(s.stationFwd, side).norm())
            val back = (System.getenv("FAR") ?: "1").toDouble()
            s.cam.set(s.stationPos).add(s.stationFwd, 300.0 * back).add(side, -150.0 * back).add(up, 70.0 * back)
            s.camFrame.look(V3(s.stationPos.x - s.cam.x, s.stationPos.y - s.cam.y, s.stationPos.z - s.cam.z).norm(), up)
            s.shipShown = false
            s.time = 20.0
            s.stationKind = (System.getenv("STYPE") ?: "0").toInt()
        }
        "crystals" -> {
            setUp("ground", s, b)
            s.onFoot = true
            val up = V3(s.cam.x - b.pos.x, s.cam.y - b.pos.y, s.cam.z - b.pos.z).norm()
            val f = V3(s.camFrame.fwd.x, s.camFrame.fwd.y, s.camFrame.fwd.z).add(up, -s.camFrame.fwd.dot(up)).norm()
            val right = V3().cross(f, up).norm()
            val list = ArrayList<Deposit>()
            for ((i, k) in intArrayOf(5, 8, 11, 7).withIndex()) {
                val p = V3(s.cam.x, s.cam.y, s.cam.z).add(f, 5.0 + i * 2.5).add(right, -2.5 + i * 1.8)
                val d = V3(p.x - b.pos.x, p.y - b.pos.y, p.z - b.pos.z).norm()
                val g = d.scale(b.world.groundRadius(d.x, d.y, d.z, 0.8f) - 0.15)
                list.add(Deposit(i.toLong(), g, V3(d.x, d.y, d.z).norm(), right, k, 1.0f + 0.15f * i, 10))
            }
            s.deposits = list
            s.camFrame.look(V3(f.x, f.y, f.z).add(up, -0.25).norm(), up)
            s.gun = true
        }
        "hole", "rift" -> {
            setUp("space", s, b)
            // (the Rift: the black hole in the galaxy that leads on to the next universe)
            if (v == "rift") Galaxy.load(Universe.rift)
            s.system = Galaxy.system(Galaxy.CORE)
            val R = s.system!!.starRadius
            val dir = V3(1.0, 0.22, 0.35).norm()
            s.cam.set(dir).scale(R * 16)
            s.camFrame.look(V3(-dir.x, -dir.y, -dir.z), V3(0.0, 1.0, 0.0))
            s.shipShown = false
            s.time = 80.0
        }
        "star" -> {
            setUp("space", s, b)
            val R = s.system!!.starRadius
            val dir = V3(1.0, 0.25, 0.3).norm()
            s.cam.set(dir).scale(R * 2.6)
            s.camFrame.look(V3(-dir.x, -dir.y, -dir.z).add(V3(0.0, 1.0, 0.0), 0.12).norm(), V3(0.0, 1.0, 0.0))
            s.shipShown = false
            s.time = 50.0
        }
        "boom" -> {
            // An explosion ahead of the ship (BS: its size, 1 a pirate; T: seconds into it; AT: how far off)
            setUp("ship", s, b)
            val g = Game(object : Terrain.Gpu { override fun upload(c: Terrain.Chunk) = true; override fun free(c: Terrain.Chunk) {} }, { })
            val c = g.combat
            val f = s.shipFrame
            val size = (System.getenv("BS") ?: "1").toDouble()
            val at = (System.getenv("AT") ?: "160").toDouble()
            c.blasts.add(Blast(V3(s.shipPos.x, s.shipPos.y, s.shipPos.z).add(f.fwd, at).add(f.right, at * 0.15).add(f.up, at * 0.12), size).also { it.t = (System.getenv("T") ?: "0.5").toDouble() })
            s.combat = c
            // (DEATH: how far into dying, 0..1: the colour drained away)
            s.death = (System.getenv("DEATH") ?: "0").toFloat()
        }
        "fight" -> {
            setUp("ship", s, b)
            val g = Game(object : Terrain.Gpu { override fun upload(c: Terrain.Chunk) = true; override fun free(c: Terrain.Chunk) {} }, { })
            val c = g.combat
            val f = s.shipFrame
            fun pirate(fw: Double, rt: Double, upv: Double, design: Int, hit: Float): Pirate {
                val p = V3(s.shipPos.x, s.shipPos.y, s.shipPos.z).add(f.fwd, fw).add(f.right, rt).add(f.up, upv)
                val fr = Frame(); fr.look(V3(s.shipPos.x - p.x, s.shipPos.y - p.y, s.shipPos.z - p.z).norm().add(f.right, 0.6).norm(), f.up)
                return Pirate(p, fr, 330.0, design).also { it.shieldHit = hit; c.pirates.add(it) }
            }
            val p1 = pirate(140.0, 25.0, 8.0, 0, 0.9f)
            pirate(260.0, -70.0, 30.0, 1, 0f)
            // Your bolts heading out, theirs coming in, an explosion further off
            for (k in 0 until 6) {
                val from = V3(s.shipPos.x, s.shipPos.y, s.shipPos.z).add(f.fwd, 12.0 + k * 22.0).add(f.right, if (k % 2 == 0) 1.9 else -1.9)
                val dir = V3(p1.pos.x - from.x, p1.pos.y - from.y, p1.pos.z - from.z).norm()
                c.bolts.add(Bolt(from, dir.scale(1700.0), 1.0, true))
            }
            for (k in 0 until 3) {
                val from = V3(p1.pos.x, p1.pos.y, p1.pos.z).add(f.fwd, -30.0 - k * 25.0).add(f.right, -4.0 - k * 2.0)
                c.bolts.add(Bolt(from, V3(-f.fwd.x, -f.fwd.y, -f.fwd.z).scale(1300.0), 1.0, false))
            }
            c.blasts.add(Blast(V3(s.shipPos.x, s.shipPos.y, s.shipPos.z).add(f.fwd, 420.0).add(f.right, 120.0).add(f.up, 60.0), 1.0).also { it.t = 0.5 })
            s.combat = c
        }
        "lasers" -> {
            // Side on to a fight: green bolts going out, red ones coming in, a heavy bolt, a missile with its smoke
            // (T: how far through, for the missile; the camera off to the right of your ship)
            setUp("ship", s, b)
            val g = Game(object : Terrain.Gpu { override fun upload(c: Terrain.Chunk) = true; override fun free(c: Terrain.Chunk) {} }, { })
            val c = g.combat
            val f = s.shipFrame
            val o = V3(s.shipPos.x, s.shipPos.y, s.shipPos.z)
            fun at(fw: Double, rt: Double, upv: Double) = V3(o.x, o.y, o.z).add(f.fwd, fw).add(f.right, rt).add(f.up, upv)
            for (k in 0 until 4) {
                val from = at(40.0 + k * 70.0, if (k % 2 == 0) 1.9 else -1.9, 0.0)
                c.bolts.add(Bolt(from, V3(f.fwd.x, f.fwd.y, f.fwd.z).scale(1700.0), 1.0, true).also { it.origin.set(at(0.0, 0.0, 0.0)) })
            }
            for (k in 0 until 3) {
                val from = at(90.0 + k * 55.0, -6.0, 9.0)
                c.bolts.add(Bolt(from, V3(-f.fwd.x, -f.fwd.y, -f.fwd.z).scale(1300.0), 1.0, false).also { it.origin.set(at(600.0, -6.0, 9.0)) })
            }
            c.bolts.add(Bolt(at(260.0, 40.0, 60.0), V3(-f.fwd.x, -f.fwd.y, -f.fwd.z).scale(1500.0), 1.0, false, 11.0, true).also { it.origin.set(at(2000.0, 40.0, 60.0)) })
            val m = Missile(at(70.0, 8.0, -4.0), V3(f.fwd.x, f.fwd.y, f.fwd.z).add(f.right, 0.15).norm().scale(600.0), null)
            m.origin.set(at(0.0, 0.0, -1.0))
            // (as in flight: a point every 0.03 s, further apart as it sped up)
            var back = 3.0
            for (k in 0 until 40) { m.trail.add(at(70.0 - back, 8.0 - back * 0.14, -4.0 + back * 0.015)); back += kotlin.math.max(3.0, 18.0 - k * 0.45) }
            c.missiles.add(m)
            val cp = (System.getenv("CP") ?: "110,95,6").split(',').map { it.toDouble() }
            val lk = (System.getenv("LK") ?: "110,0,0").split(',').map { it.toDouble() }
            s.cam.set(at(cp[0], cp[1], cp[2]))
            val look = at(lk[0], lk[1], lk[2])
            s.camFrame.look(V3(look.x - s.cam.x, look.y - s.cam.y, look.z - s.cam.z).norm(), V3(f.up.x, f.up.y, f.up.z))
            s.shipShown = System.getenv("NOSHIP") == null
            s.combat = c
        }
        "icon" -> {
            // The app icon: the ship from AZ degrees round from its nose, EL up, DIST metres off; ENGINE as given
            setUp("ship", s, b)
            val f = s.shipFrame
            val az = Math.toRadians((System.getenv("AZ") ?: "140").toDouble())
            val el = Math.toRadians((System.getenv("EL") ?: "18").toDouble())
            val dist = (System.getenv("DIST") ?: "14").toDouble()
            val h = V3(f.fwd.x * kotlin.math.cos(az) + f.right.x * kotlin.math.sin(az), f.fwd.y * kotlin.math.cos(az) + f.right.y * kotlin.math.sin(az), f.fwd.z * kotlin.math.cos(az) + f.right.z * kotlin.math.sin(az))
            val dir = V3(h.x * kotlin.math.cos(el) + f.up.x * kotlin.math.sin(el), h.y * kotlin.math.cos(el) + f.up.y * kotlin.math.sin(el), h.z * kotlin.math.cos(el) + f.up.z * kotlin.math.sin(el)).norm()
            s.cam.set(s.shipPos).add(dir, dist)
            val aimUp = (System.getenv("AIMUP") ?: "0").toDouble()
            val tgt = V3(s.shipPos.x, s.shipPos.y, s.shipPos.z).add(f.up, aimUp)
            s.camFrame.look(V3(tgt.x - s.cam.x, tgt.y - s.cam.y, tgt.z - s.cam.z).norm(), f.up)
            s.engine = (System.getenv("ENGINE") ?: "1.0").toFloat()
            System.getenv("FOV")?.let { s.fov = it.toFloat() }
            if (System.getenv("NOSHIP") != null) { s.shipShown = false; s.engine = 0f }
            System.getenv("TRAVEL")?.let { pv ->
                val k = pv.toFloat(); s.pulse = k; s.superPulse = (System.getenv("SUPER") ?: "0").toFloat(); s.cruise = 0f
                s.vel.set(f.fwd).scale(16000.0 * k)
            }
        }
        "portrait" -> {
            // For the ships menu: the ship three-quarters on from the front, a world behind it
            setUp("ship", s, b)
            val f = s.shipFrame
            val k = when (s.shipDesign) { 1 -> 1.25; 2 -> 1.15; 3 -> 0.95; 4 -> 1.1; else -> 1.05 }
            // (from the sunlit side, a little in front and above)
            val sd = b.sunDir
            val dir = V3(sd.x * 0.75 + f.fwd.x * 0.55 + f.up.x * 0.35, sd.y * 0.75 + f.fwd.y * 0.55 + f.up.y * 0.35, sd.z * 0.75 + f.fwd.z * 0.55 + f.up.z * 0.35).norm()
            s.cam.set(s.shipPos).add(dir, 13.0 * k)
            val look = V3(s.shipPos.x - s.cam.x, s.shipPos.y - s.cam.y, s.shipPos.z - s.cam.z).norm()
            s.camFrame.look(look, f.up)
            s.engine = 0.6f
        }
        "pirates" -> {
            setUp("ship", s, b)
            val g = Game(object : Terrain.Gpu { override fun upload(c: Terrain.Chunk) = true; override fun free(c: Terrain.Chunk) {} }, { })
            val c = g.combat
            val f = s.shipFrame
            // (DES: which designs, PAINT: their paints, for up to three)
            val des = (System.getenv("DES") ?: "0,1").split(',').map { it.toInt() }
            val paints = (System.getenv("PAINT") ?: "0,0,0").split(',').map { it.toInt() }
            val spots = listOf(Triple(34.0, -9.0, 0.5), Triple(40.0, 10.0, -0.5), Triple(58.0, 1.0, 0.15))
            for ((i, k) in des.withIndex()) {
                val t = spots[i]
                val p = V3(s.shipPos.x, s.shipPos.y, s.shipPos.z).add(f.fwd, t.first).add(f.right, t.second).add(f.up, 3.0)
                val fr = Frame(); fr.look(V3(-f.fwd.x, -f.fwd.y, -f.fwd.z).add(f.right, t.third).norm(), f.up)
                c.pirates.add(Pirate(p, fr, 300.0, k, paints.getOrElse(i) { 0 }))
            }
            s.combat = c
        }
        "cab", "cabfar", "cabmid" -> {
            setUp("ship", s, b)
            val cab = FuelCab()
            val f = s.shipFrame
            val until = when (v) { "cabfar" -> FuelCab.DROP + 0.25; "cabmid" -> 70.0; else -> FuelCab.ARRIVE + FuelCab.HOOK + 9.0 }
            var tt = 0.0
            while (tt < until) { cab.step(0.05, s.shipPos, f); tt += 0.05 }
            s.cab = cab
            println("cab: ${cab.phase}, ${"%.0f".format(cab.pos.dist(s.shipPos))} m away, hose ${"%.2f".format(cab.hose)}, flash ${"%.2f".format(cab.flashAge)}")
            if (System.getenv("CABCAM") != null) {
                // Close on the cab itself: CABCAM = forward, right, up metres from it in its own frame
                val cc = System.getenv("CABCAM")!!.split(',').map { it.toDouble() }
                val cf = cab.frame
                s.cam.set(cab.pos).add(cf.fwd, cc[0]).add(cf.right, cc[1]).add(cf.up, cc[2])
                s.camFrame.look(V3(cab.pos.x - s.cam.x, cab.pos.y - s.cam.y, cab.pos.z - s.cam.z).norm(), cf.up)
            } else if (v == "cab") {
                // From behind and above your starboard quarter, to see the hose across
                s.cam.set(s.shipPos).add(f.fwd, -26.0).add(f.right, 20.0).add(f.up, 10.0)
                val mid = V3(s.shipPos.x, s.shipPos.y, s.shipPos.z).add(f.right, 12.0).add(f.fwd, 1.0)
                s.camFrame.look(V3(mid.x - s.cam.x, mid.y - s.cam.y, mid.z - s.cam.z).norm(), f.up)
            }
        }
        "bsview" -> {
            // Close up on the battleship: the camera and where it looks, in the battleship's own frame (metres; +x its left)
            setUp("ship", s, b)
            val g = Game(object : Terrain.Gpu { override fun upload(c: Terrain.Chunk) = true; override fun free(c: Terrain.Chunk) {} }, { })
            val c = g.combat
            val f = s.shipFrame
            val at = V3(s.shipPos.x, s.shipPos.y, s.shipPos.z).add(f.fwd, 16000.0)
            val fr = Frame(); fr.look(V3(f.right.x, f.right.y, f.right.z), f.up)
            val bs = Battleship(at, fr, (System.getenv("LOOK") ?: "1").toLong()).also { println("battleship ${it.name}, paint ${it.paint}, turrets ${it.weak.filter { w -> !w.reactor }.map { w -> w.kind }}") }
            bs.arrive = 0f
            c.placeBattleship(bs)
            fun loc(e: String, d: String): V3 { val p = (System.getenv(e) ?: d).split(',').map { it.toDouble() }; return bs.world(V3(p[0], p[1], p[2]), V3()) }
            val cam = loc("BSCAM", "1400,1500,1800"); val look = loc("BSAT", "368,393,2625")
            if (System.getenv("EXPOSED") != null) for (k in 0 until 5) bs.weak[k].hp = 0.0
            // (your ship stands where the camera is, for the turrets to aim at)
            s.shipPos.set(cam)
            s.cam.set(cam)
            s.camFrame.look(V3(look.x - cam.x, look.y - cam.y, look.z - cam.z).norm(), V3(fr.up.x, fr.up.y, fr.up.z))
            s.shipShown = false
            s.combat = c
        }
        "battleship", "battle" -> {
            setUp("ship", s, b)
            val g = Game(object : Terrain.Gpu { override fun upload(c: Terrain.Chunk) = true; override fun free(c: Terrain.Chunk) {} }, { })
            val c = g.combat
            val f = s.shipFrame
            val far = if (v == "battle") 6000.0 else 16000.0
            val at = V3(s.shipPos.x, s.shipPos.y, s.shipPos.z).add(f.fwd, far).add(f.right, if (v == "battle") 1500.0 else 3000.0).add(f.up, if (v == "battle") -1200.0 else 800.0)
            val fr = Frame(); fr.look(V3(f.right.x, f.right.y, f.right.z).add(f.fwd, -0.45).norm(), f.up)
            val bs = Battleship(at, fr, (System.getenv("LOOK") ?: "1").toLong()).also { println("battleship ${it.name}, paint ${it.paint}, turrets ${it.weak.filter { w -> !w.reactor }.map { w -> w.kind }}") }
            bs.arrive = 0f
            c.placeBattleship(bs)
            if (v == "battle") {
                // Its heavy bolts coming at you, yours going out, a missile on its way with its smoke, sparks and a blast
                val tgt = bs.weak[2].pos
                for (k in 0 until 5) {
                    val from = V3(s.shipPos.x, s.shipPos.y, s.shipPos.z).add(f.fwd, 30.0 + k * 60.0).add(f.right, if (k % 2 == 0) 1.9 else -1.9)
                    val dir = V3(tgt.x - from.x, tgt.y - from.y, tgt.z - from.z).norm()
                    c.bolts.add(Bolt(from, dir.scale(1700.0), 1.0, true))
                }
                for (k in 0 until 3) {
                    val from = V3(bs.weak[k].pos.x, bs.weak[k].pos.y, bs.weak[k].pos.z)
                    val dir = V3(s.shipPos.x - from.x, s.shipPos.y - from.y, s.shipPos.z - from.z).norm()
                    c.bolts.add(Bolt(V3(from.x, from.y, from.z).add(dir, 1500.0 + k * 900.0), dir.scale(1500.0), 2.0, false, 11.0, true))
                }
                val m = Missile(V3(s.shipPos.x, s.shipPos.y, s.shipPos.z).add(f.fwd, 160.0).add(f.right, 20.0).add(f.up, -5.0), V3(f.fwd.x, f.fwd.y, f.fwd.z).scale(900.0), null)
                for (k in 0 until 24) m.trail.add(V3(m.pos.x, m.pos.y, m.pos.z).add(f.fwd, -9.0 - k * 26.0).add(f.right, -k * 1.5).add(f.up, k * 0.6))
                c.missiles.add(m)
                c.blasts.add(Blast(V3(tgt.x, tgt.y, tgt.z), 5.0).also { it.t = 1.2 })
                c.blasts.add(Blast(V3(bs.weak[4].pos.x, bs.weak[4].pos.y, bs.weak[4].pos.z), 0.6, 2).also { it.t = 0.1 })
                c.blasts.add(Blast(V3(s.shipPos.x, s.shipPos.y, s.shipPos.z).add(f.fwd, 300.0).add(f.right, -150.0), 1.0).also { it.t = 0.35 })
            }
            s.combat = c
        }
        "fauna" -> {
            setUp("ground", s, b)
            s.onFoot = true
            val f = Fauna(b); b.fauna = f
            // (MODELS: draw the species as these animals, to look at them)
            System.getenv("MODELS")?.split(',')?.let { ms -> for ((k, sp) in f.species.withIndex()) if (k < ms.size) sp.model = ms[k] }
            val rel = V3(s.cam.x - b.pos.x, s.cam.y - b.pos.y, s.cam.z - b.pos.z)
            val up = V3(rel.x, rel.y, rel.z).norm()
            val fw = V3(s.camFrame.fwd.x, s.camFrame.fwd.y, s.camFrame.fwd.z).add(up, -s.camFrame.fwd.dot(up)).norm()
            val rt = V3().cross(fw, up)
            println("species: " + f.species.joinToString { "${it.name} (${it.plan}, ${"%.1f".format(it.size)} m, ${it.model})" })
            for ((k, sp) in f.species.withIndex()) for (m in 0 until 2) {
                val p0 = V3(rel.x, rel.y, rel.z).add(fw, 9.0 + k * 4.5 + m * 2.0).add(rt, (k - 1.5) * 4.0 + m * 1.6)
                val c = Creature(sp, p0, V3(rt.x, rt.y, rt.z).add(fw, 0.3 * m).norm())
                c.speed = if (m == 0) sp.speed * 0.4 else 0.0; c.phase = k * 1.7 + m
                // (the walker mid-stride, the other standing)
                c.move = if (m == 0 || sp.flyer) 1.0 else 0.0; c.animT = k * 0.37 + 0.25
                f.near.add(c)
            }
            // settle them on the ground (no time passing)
            for (c in f.near) { val d = V3(c.pos.x, c.pos.y, c.pos.z).norm(); val h = b.world.height(d.x, d.y, d.z, 1.2f).toDouble(); c.pos.set(d).scale(b.R + h + (if (c.species.flyer) 8.0 else 0.0)) }
            val cen = V3(); for (c in f.near) cen.add(c.pos, 1.0 / f.near.size)
            cen.add(b.pos)
            s.camFrame.look(V3(cen.x - s.cam.x, cen.y - s.cam.y + 1.0, cen.z - s.cam.z).norm(), up)
            if (System.getenv("SCAN") != null) { s.scanAge = System.getenv("SCAN").toFloat(); s.scanCentre.set(s.cam).add(up, -1.7) }
        }
        "belt" -> {
            setUp("space", s, b)
            val bl = s.system!!.belt!!
            s.cam.set(bl.radius, 300.0, 0.0)
            s.camFrame.look(V3(0.15, -0.05, 1.0).norm(), V3(0.0, 1.0, 0.0))
            s.shipShown = false
            val a = Asteroids(); a.update(s.system!!, s.cam, s.time); s.rocks = a.near
            println("rocks near: ${a.near.size}")
        }
        "giant", "nebula" -> {
            setUp("space", s, b)
            val sys = s.system!!
            val tgt = if (v == "giant") sys.giant!!.let { V3(it.x, it.y, it.z) } else sys.nebula!!.let { V3(it.x, it.y, it.z) }
            val rad = if (v == "giant") sys.giant!!.radius else sys.nebula!!.radius
            // From the star's side, a little above, looking at it
            val dir = V3(-tgt.x, 0.0, -tgt.z).norm().add(V3(0.0, 1.0, 0.0), 0.25).norm()
            // (GD: how many radii off; OFF: turn the view so it sits up and to the right)
            val gd = (System.getenv("GD") ?: "").toDoubleOrNull() ?: if (v == "giant") 3.2 else 1.9
            s.cam.set(tgt).add(dir, rad * gd)
            s.camFrame.look(V3(tgt.x - s.cam.x, tgt.y - s.cam.y, tgt.z - s.cam.z).norm(), V3(0.0, 1.0, 0.0))
            val off = (System.getenv("OFF") ?: "0").toDouble()
            if (off != 0.0) { s.camFrame.yaw(off); s.camFrame.pitch(-off * 0.55) }
            if (System.getenv("LIST") != null) {
                val gdir = V3(tgt.x - s.cam.x, tgt.y - s.cam.y, tgt.z - s.cam.z).norm()
                for (bb in s.bodies) {
                    val d = V3(bb.pos.x - s.cam.x, bb.pos.y - s.cam.y, bb.pos.z - s.cam.z)
                    val dl = d.len()
                    val ang = Math.toDegrees(kotlin.math.acos(V3(d.x, d.y, d.z).norm().dot(gdir)))
                    println("  body ${bb.spec.name}: ${"%.0f".format(dl / 1000)} km, R ${"%.0f".format(bb.R / 1000)} km, reach ${"%.0f".format(bb.reach / 1000)} km, ${"%.2f".format(ang)} deg from the giant (its size ${"%.2f".format(Math.toDegrees(kotlin.math.atan(bb.reach / dl)))} deg)")
                }
                val sd = V3(-s.cam.x, -s.cam.y, -s.cam.z); val sl = sd.len()
                val sAng = Math.toDegrees(kotlin.math.acos(V3(sd.x, sd.y, sd.z).norm().dot(gdir)))
                val sSize = Math.toDegrees(kotlin.math.atan(sys.starRadius / sl))
                println("  star: " + "%.0f km, R %.1f km, %.2f deg from the giant, size %.2f deg (corona %.2f)".format(sl / 1000, sys.starRadius / 1000, sAng, sSize, sSize * 4.5))
                println("  giant ${"%.0f".format(V3(tgt.x - s.cam.x, tgt.y - s.cam.y, tgt.z - s.cam.z).len() / 1000)} km, size ${"%.2f".format(Math.toDegrees(kotlin.math.atan(rad * 2.4 / (rad * gd))))} deg")
            }
            if (v == "giant") println("giant: radius ${"%.0f".format(rad / 1000)} km, rings ${sys.giant!!.rings}, ${"%.0f".format(tgt.len() / 1000)} km from the star, camera ${"%.0f".format(rad * gd / 1000)} km off")
            s.shipShown = false
        }
        "tool" -> {
            setUp("ground", s, b)
            s.onFoot = true
            val up = V3(s.cam.x - b.pos.x, s.cam.y - b.pos.y, s.cam.z - b.pos.z).norm()
            val f = V3(s.camFrame.fwd.x, s.camFrame.fwd.y, s.camFrame.fwd.z).add(up, -s.camFrame.fwd.dot(up)).norm()
            val right = V3().cross(f, up).norm()
            val ed = Edits(b.R); b.world.edits = ed
            fun ground(dist: Double, side: Double): V3 {
                val p = V3(s.cam.x, s.cam.y, s.cam.z).add(f, dist).add(right, side)
                val d = V3(p.x - b.pos.x, p.y - b.pos.y, p.z - b.pos.z).norm()
                return d.scale(b.world.groundRadius(d.x, d.y, d.z, 0.8f))
            }
            // A trench dug ahead, deeper as it goes, and a mound built off to the left
            for (i in 0 until 14) {
                val g = ground(5.0 + i * 0.7, -0.5 + i * 0.15)
                val u = V3(g.x, g.y, g.z).norm()
                ed.add(g.x + u.x * 1.0, g.y + u.y * 1.0, g.z + u.z * 1.0, 2.2, false)
                if (i % 3 == 0) { val g2 = ground(5.0 + i * 0.7, -0.5 + i * 0.15); val u2 = V3(g2.x, g2.y, g2.z).norm(); ed.add(g2.x + u2.x * 1.0, g2.y + u2.y * 1.0, g2.z + u2.z * 1.0, 2.2, false) }
            }
            for (i in 0 until 6) {
                val g = ground(9.0, -6.0 + i * 0.3)
                val u = V3(g.x, g.y, g.z).norm()
                ed.add(g.x - u.x * 0.8, g.y - u.y * 0.8, g.z - u.z * 0.8, 2.0, true)
            }
            val aim = ground(14.0, 1.6)
            s.camFrame.look(V3(aim.x + b.pos.x - s.cam.x, aim.y + b.pos.y - s.cam.y, aim.z + b.pos.z - s.cam.z).norm().add(up, 0.12).norm(), up)
            s.gun = true; s.beam = 1f; s.beamHits = true; s.gunBuild = false
            s.beamEnd.set(b.pos).add(aim)
            if (System.getenv("FAR") != null) {
                s.gun = false; s.beam = 0f
                val mid = ground(10.0, -2.0)
                s.cam.add(up, 13.0).add(f, -9.0).add(right, 6.0)
                s.camFrame.look(V3(mid.x + b.pos.x - s.cam.x, mid.y + b.pos.y - s.cam.y, mid.z + b.pos.z - s.cam.z).norm(), up)
            }
        }
        "flylow", "night" -> {
            val d = round(if (v == "night") 118.0 else 64.0)
            val g = b.world.groundRadius(d.x, d.y, d.z, 2f)
            s.shipShown = true; s.shipNearGround = true; s.gear = 0f; s.engine = 0.8f
            s.shipPos.set(b.pos).add(d, g + 140.0)
            val toward = V3(sun.x, sun.y, sun.z).add(d, -sun.dot(d)).norm()
            val side = V3().cross(toward, d).norm()
            val f = V3(toward.x * 0.5 + side.x * 0.85, toward.y * 0.5 + side.y * 0.85, toward.z * 0.5 + side.z * 0.85).norm()
            s.shipFrame.look(f, d)
            s.shipFrame.roll(-0.3)
            s.cam.set(s.shipPos).add(s.shipFrame.fwd, -17.0).add(d, 4.5)
            val look = V3(s.shipPos.x - s.cam.x, s.shipPos.y - s.cam.y, s.shipPos.z - s.cam.z).norm().add(s.shipFrame.fwd, 0.4).norm()
            s.camFrame.look(look, d)
            s.fov = 1.1f
            s.vel.set(s.shipFrame.fwd).scale(120.0)
        }
        "landed" -> {
            val d = round(74.0)
            var best = d; var bestScore = -1e9
            for (k in 0 until 300) {
                val dd = round(74.0 + (k % 15 - 7) * 0.5, 0.3 + (k / 15) * 0.1)
                val h = b.world.height(dd.x, dd.y, dd.z, 2f)
                val score = if (h > b.world.sea + 6) -kotlin.math.abs(h - b.world.sea - 25.0) else -1e6
                if (score > bestScore) { bestScore = score; best = dd }
            }
            val g = b.world.groundRadius(best.x, best.y, best.z, 1.2f)
            s.shipShown = true; s.shipNearGround = true; s.gear = 1f; s.engine = 0f
            s.shipPos.set(b.pos).add(best, g + 1.55 + 0.6)
            val toward = V3(sun.x, sun.y, sun.z).add(best, -sun.dot(best)).norm()
            val side = V3().cross(toward, best).norm()
            s.shipFrame.look(V3(side.x * 0.7 + toward.x * 0.7, side.y * 0.7 + toward.y * 0.7, side.z * 0.7 + toward.z * 0.7), best)
            // Camera: off to the side and in front, looking back at the ship with the sunset behind
            s.cam.set(s.shipPos).add(s.shipFrame.fwd, 13.0).add(s.shipFrame.right, -9.0).add(best, 1.2)
            val look = V3(s.shipPos.x - s.cam.x, s.shipPos.y - s.cam.y, s.shipPos.z - s.cam.z).norm()
            s.camFrame.look(look, best)
            s.fov = 1.05f
        }
    }
}
