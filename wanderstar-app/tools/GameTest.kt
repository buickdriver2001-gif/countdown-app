import com.wanderstar.app.*
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.PI

/** Plays the game without drawing: walking, flying out to space, pulsing to another planet, landing, warping, saving. */
class FakeGpu : Terrain.Gpu {
    var n = 0
    override fun upload(c: Terrain.Chunk): Boolean { n++; c.vbo = n; c.vao = n; c.data = null; return true }
    override fun free(c: Terrain.Chunk) { c.vbo = 0; c.vao = 0 }
}

var problems = 0
fun check(ok: Boolean, what: String) { if (!ok) { problems++; println("  !! $what") } }

fun main() {
    val gpu = FakeGpu()
    val g = Game(gpu, { it.terrain.dispose() })
    g.start()
    val dt = 1.0 / 30
    fun run(sec: Double, each: () -> Unit = {}) { var t = 0.0; while (t < sec) { each(); g.step(dt); t += dt; for (m in g.takeMessages()) println("    [$m]") } }
    run(0.5)
    println("start: mode ${g.mode} on ${g.near?.spec?.name} alt ${"%.2f".format(g.altitude)} discovered ${g.discovered}")
    check(g.mode == Game.Mode.LANDED, "starts landed")
    check(g.altitude in 1.2..2.2, "ship sits on its legs (alt ${g.altitude})")
    // Out and about
    g.input.exit = true; run(0.2)
    check(g.mode == Game.Mode.WALK, "walks out")
    g.input.my = 1f; run(6.0); g.input.my = 0f
    println("walked: ${"%.1f".format(g.walkPos.dist(g.pos))} m from the ship, alt ${"%.2f".format(g.altitude)}")
    check(g.altitude > -0.3 && g.altitude < 0.6, "feet on the ground (alt ${g.altitude})")
    g.input.jet = true; run(1.5); val up = g.altitude; g.input.jet = false
    println("jetpack: up to ${"%.1f".format(up)} m, fuel ${"%.2f".format(g.fuel)}")
    check(up > 3, "jetpack lifts")
    run(4.0)
    check(g.altitude < 0.6, "falls back down (alt ${g.altitude})")
    // The suit, the scanner and the animals
    val life0 = g.life
    run(3.0)
    println("suit: hazard ${"%.3f".format(g.hazard)} (${g.hazardName.ifEmpty { "no hazard" }}), life ${"%.3f".format(g.life)}, health ${g.health}")
    check(g.life < life0 && g.health == 1.0, "life support runs down slowly on foot")
    g.input.scan = true; run(0.1)
    check(g.scanAge < 0.5 && g.scanCd > 0, "scans")
    val sa = g.scanAge
    g.input.scan = true; run(0.1)
    check(g.scanAge > sa, "no second scan while it recharges")
    val fa = g.near!!.fauna
    println("animals: ${fa?.species?.size ?: 0} kinds here (${fa?.species?.joinToString { it.name }}), ${fa?.near?.size ?: 0} nearby")
    check(!g.near!!.spec.hasAir || fa != null && fa.species.isNotEmpty(), "a world with air has animals")
    if (fa != null && fa.species.isNotEmpty()) {
        // (the scan may already have logged it: then analysing it says so and pays nothing; otherwise it pays once)
        val known = g.foundFauna.contains("${g.system}:${g.near!!.spec.index}:0")
        val n0 = g.foundFauna.size
        val c0 = g.credits
        g.input.nav = Game.NAV_FAUNA; run(0.1)
        check(if (known) g.credits == c0 else g.credits > c0 && g.foundFauna.size == n0 + 1, "analysing a new creature pays (+${g.credits - c0} cr)")
        val c1 = g.credits; val n1 = g.foundFauna.size
        g.input.nav = Game.NAV_FAUNA; run(0.1)
        check(g.credits == c1 && g.foundFauna.size == n1, "but only the first time")
        val gs = Game(FakeGpu(), { it.terrain.dispose() })
        check(gs.load(g.save()) && gs.foundFauna == g.foundFauna && kotlin.math.abs(gs.life - g.life) < 0.01, "discoveries and the suit are saved")
    }
    // The terrain tool: dig a hole in front, then build a mound
    run(0.5)
    val b0 = g.near!!
    g.input.addLook(0f, 110f); run(0.1)
    fun groundAt(p: V3, edited: Boolean): Double {
        val w = b0.world; val e = w.edits; if (!edited) w.edits = null
        val d = V3(p.x - b0.pos.x, p.y - b0.pos.y, p.z - b0.pos.z).norm()
        val r = w.groundRadius(d.x, d.y, d.z, 0.8f); w.edits = e; return r
    }
    g.input.fire = true; run(0.05)
    val aim = V3(g.scene.beamEnd.x, g.scene.beamEnd.y, g.scene.beamEnd.z)
    check(g.scene.beamHits, "the tool's beam reaches the ground")
    val t0 = System.nanoTime()
    run(2.0); g.input.fire = false
    val dug = groundAt(aim, false) - groundAt(aim, true)
    println("dug: ${"%.2f".format(dug)} m deep at ${"%.1f".format(aim.dist(g.walkPos))} m, ${b0.world.edits?.count} changes, ${"%.0f".format((System.nanoTime() - t0) / 1e6)} ms")
    check(dug > 2.0, "digging lowers the ground")
    println("cargo after digging: ${g.cargoUsed}; ${g.deposits.size} crystal deposits nearby")
    check(g.cargoUsed > 0, "digging fills the cargo hold")
    check(g.deposits.isNotEmpty(), "crystal deposits nearby")
    check(g.altitude > -0.3 && g.altitude < 0.8, "still standing after digging (alt ${g.altitude})")
    g.input.swap = true; run(0.1)
    check(g.toolBuild, "swaps to building")
    // (turned well aside first, so the mound goes on untouched ground and not in the slope of the hole just dug)
    g.input.addLook(300f, -60f); run(0.1)
    g.input.fire = true; run(0.05)
    val aim2 = V3(g.scene.beamEnd.x, g.scene.beamEnd.y, g.scene.beamEnd.z)
    run(1.5); g.input.fire = false
    val built = groundAt(aim2, true) - groundAt(aim2, false)
    println("built: ${"%.2f".format(built)} m up at ${"%.1f".format(aim2.dist(g.walkPos))} m, ${b0.world.edits?.count} changes")
    check(built > 0.8, "building raises the ground")
    check(g.altitude > -0.3 && g.altitude < 0.8, "still standing after building (alt ${g.altitude})")
    g.input.swap = true; run(0.1)
    g.input.addLook(0f, -50f); run(0.1)
    // Turn round and walk back
    g.input.addLook(700f, 0f); run(0.1)
    for (i in 0 until 400) {
        // steer straight to the ship
        val b = g.near!!
        val upv = V3(g.walkPos.x - b.pos.x, g.walkPos.y - b.pos.y, g.walkPos.z - b.pos.z).norm()
        val to = V3(g.pos.x - g.walkPos.x, g.pos.y - g.walkPos.y, g.pos.z - g.walkPos.z)
        to.add(upv, -to.dot(upv)).norm()
        val f = g.scene.camFrame.fwd.copy().add(upv, -g.scene.camFrame.fwd.dot(upv)).norm()
        val r = V3().cross(f, upv).norm()
        g.input.my = to.dot(f).toFloat().coerceIn(0f, 1f); g.input.mx = to.dot(r).toFloat()
        g.step(dt)
        if (g.nearShip()) break
    }
    g.input.my = 0f; g.input.mx = 0f
    check(g.nearShip(), "walks back to the ship")
    g.input.board = true; run(0.2)
    check(g.mode == Game.Mode.LANDED, "boards")
    // Landed: REFUEL turns 5 of something you've mined into a quarter of a tank
    g.input.test = "dry"; run(0.1)
    val used0 = g.cargoUsed
    g.input.refuel = true; run(0.1)
    println("refuel from cargo: tank ${(g.shipFuel * 100).toInt()}%, cargo $used0 -> ${g.cargoUsed}")
    check(used0 < 5 || (g.shipFuel in 0.24..0.26 && g.cargoUsed == used0 - 5), "landed, REFUEL turns 5 mined units into a quarter of a tank")
    g.input.test = "fuel"; run(0.1)
    g.input.ship = 1; run(0.1)
    check(g.design == 0, "can't fly a ship it hasn't bought")

    // Up and away
    val lf0 = g.launchFuel
    g.input.takeOff = true; run(2.6)
    check(g.mode == Game.Mode.FLY, "takes off")
    check(g.launchFuel < lf0, "taking off burns launch fuel (${"%.2f".format(lf0)} to ${"%.2f".format(g.launchFuel)})")
    g.input.boost = true
    var t = 0.0
    fun climb() {
        val b = g.near!!
        val u = V3(g.pos.x - b.pos.x, g.pos.y - b.pos.y, g.pos.z - b.pos.z).norm()
        val d = V3(u.x * 0.8 + g.frame.fwd.x * 0.3, u.y * 0.8 + g.frame.fwd.y * 0.3, u.z * 0.8 + g.frame.fwd.z * 0.3).norm()
        g.input.mx = (d.dot(g.frame.right) * 3).toFloat().coerceIn(-1f, 1f)
        g.input.my = (d.dot(g.frame.up) * 3).toFloat().coerceIn(-1f, 1f)
    }
    while (t < 120 && g.inAir) { climb(); g.step(dt); t += dt; g.takeMessages() }
    g.input.my = 0f; g.input.mx = 0f
    println("left the air after ${"%.0f".format(t)} s at ${"%.0f".format(g.speed)} m/s")
    check(!g.inAir, "reaches space")
    run(25.0) { g.input.boost = true }
    g.input.boost = false
    // Pulse to another planet
    val home = g.near!!
    // (the nearest planet whose straight path doesn't pass the star)
    fun clearance(a: V3, b: V3): Double {
        val dx = b.x - a.x; val dy = b.y - a.y; val dz = b.z - a.z
        val tt = (-(a.x * dx + a.y * dy + a.z * dz) / (dx * dx + dy * dy + dz * dz)).coerceIn(0.0, 1.0)
        return V3(a.x + dx * tt, a.y + dy * tt, a.z + dz * tt).len()
    }
    val cands = g.scene.bodies.filter { it !== home && !it.spec.moon }
    val target = cands.filter { clearance(home.pos, it.pos) > g.sys.starRadius * 1.9 }.minByOrNull { it.pos.dist(home.pos) } ?: cands.maxByOrNull { clearance(home.pos, it.pos) }!!
    println("heading for ${target.spec.name} (${target.spec.kind}) ${"%.0f".format(target.pos.dist(g.pos) / 1000)} km away")
    fun steer(tp: V3) {
        val d = V3(tp.x - g.pos.x, tp.y - g.pos.y, tp.z - g.pos.z).norm()
        g.input.mx = (d.dot(g.frame.right) * 3).toFloat().coerceIn(-1f, 1f)
        g.input.my = (d.dot(g.frame.up) * 3).toFloat().coerceIn(-1f, 1f)
    }
    run(8.0) { steer(target.pos) }
    check(g.canPulse(), "can pulse out here")
    // Target it and let the pulse autopilot fly (round the star if it's in the way)
    g.input.nav = g.scene.bodies.indexOf(target); run(0.1)
    g.input.mx = 0f; g.input.my = 0f
    g.input.pulse = true
    t = 0.0
    var maxSpeed = 0.0
    while (t < 200) {
        if (g.combat.jammed) g.combat.reset()
        g.step(dt); t += dt
        maxSpeed = max(maxSpeed, g.speed)
        for (m in g.takeMessages()) println("    [$m]")
        if (!g.pulsing && t > 3) {
            // Dropped out short (round the star, say): pulse on again
            if (target.altitude(g.pos) > 60_000 && g.canPulse()) g.input.pulse = true else break
        }
    }
    println("pulse: ${"%.0f".format(t)} s, top speed ${"%.0f".format(maxSpeed)} m/s, now ${"%.0f".format((target.altitude(g.pos)) / 1000)} km above ${target.spec.name}")
    check(maxSpeed > 10000, "pulse drive gets fast")
    println("pulse top speed: ${maxSpeed.toInt()} m/s in the ${ShipModel.DESIGNS[g.design].name}")

    check(!g.pulsing && target.altitude(g.pos) < 60000, "drops out near the planet")
    // Dive down and land
    t = 0.0
    while (t < 240 && g.altitude > 250) {
        steer(target.pos)
        g.input.boost = !g.inAir
        g.step(dt); t += dt
        for (m in g.takeMessages()) println("    [$m]")
    }
    g.input.boost = false
    println("down to ${"%.0f".format(g.altitude)} m over ${g.near?.spec?.name} after ${"%.0f".format(t)} s, speed ${"%.0f".format(g.speed)}")
    // level out and slow
    run(6.0) { g.input.brake = true; g.input.my = 0f; g.input.mx = 0f }
    g.input.brake = false
    g.input.land = true; run(3.6)
    println("after landing: ${g.mode}, alt ${"%.2f".format(g.altitude)}")
    check(g.mode == Game.Mode.LANDED, "lands")
    check(g.altitude in 1.0..2.4, "on its legs after landing (alt ${g.altitude})")

    // Save and carry on
    val saved = g.save()
    val g2 = Game(FakeGpu(), { it.terrain.dispose() })
    check(g2.load(saved), "save loads")
    g2.step(dt)
    println("loaded: ${g2.mode} at ${g2.near?.spec?.name}, alt ${"%.2f".format(g2.altitude)}; found ${g2.discovered.size}")
    check(g2.mode == Game.Mode.LANDED && g2.near?.spec?.index == g.near?.spec?.index, "carries on in the same place")
    check(g2.design == g.design, "remembers the ship")
    // The main menu's slow turn round the ship stays above the ground and looks at the ship
    var lowest = 1e9
    repeat(900) {
        g2.menuView(1.0 / 30)
        val bb = g2.near!!
        val rel = V3(g2.scene.cam.x - bb.pos.x, g2.scene.cam.y - bb.pos.y, g2.scene.cam.z - bb.pos.z)
        val r = rel.len()
        lowest = minOf(lowest, r - bb.world.groundRadius(rel.x / r, rel.y / r, rel.z / r, 1.2f))
    }
    val toShip = V3(g2.scene.shipPos.x - g2.scene.cam.x, g2.scene.shipPos.y - g2.scene.cam.y, g2.scene.shipPos.z - g2.scene.cam.z).norm()
    println("menu camera: lowest ${"%.1f".format(lowest)} m above ground, facing ship ${"%.2f".format(toShip.dot(g2.scene.camFrame.fwd))}")
    check(lowest > 1.0 && toShip.dot(g2.scene.camFrame.fwd) > 0.95, "menu camera circles the ship above the ground")
    check(g2.terraform.size == g.terraform.size && g2.terraform.values.sumOf { it.count } == g.terraform.values.sumOf { it.count }, "remembers the changed ground (${g.terraform.values.sumOf { it.count }})")

    // Hyperdrive to a neighbouring system
    g.input.takeOff = true; run(2.6)
    g.input.boost = true
    t = 0.0
    while (t < 200 && !g.canWarp()) { climb(); g.step(dt); t += dt; g.takeMessages() }
    g.input.boost = false; g.input.my = 0f
    check(g.canWarp(), "can warp once clear")
    val next = Galaxy.inReach(g.system).first()
    g.startWarp(next)
    run(5.5)
    println("warped to ${g.sys.name}: mode ${g.mode}, ${g.scene.bodies.size} worlds, ${"%.0f".format(g.near!!.altitude(g.pos) / 1000)} km from ${g.near!!.spec.name}")
    check(g.system == next && g.mode == Game.Mode.FLY, "arrives in the new system")
    // Fly to the trade station, dock, trade and take a mission
    println("station ${g.scene.stationName} ${"%.0f".format(g.pos.dist(g.scene.stationPos))} m away; cargo ${g.cargoUsed}, ${g.credits} cr")
    t = 0.0
    while (t < 60 && !g.canDock()) {
        val to = V3(g.scene.stationPos.x - g.pos.x, g.scene.stationPos.y - g.pos.y, g.scene.stationPos.z - g.pos.z).norm()
        g.frame.look(to, g.frame.up)
        g.step(dt); t += dt; g.takeMessages()
    }
    check(g.canDock(), "reaches the station (${"%.0f".format(g.pos.dist(g.scene.stationPos))} m, ${g.speed.toInt()} m/s)")
    g.input.dock = true; run(3.0)
    check(g.mode == Game.Mode.DOCKED && g.takeEvents().contains("dock"), "docks")
    check(g.pos.dist(g.scene.stationPos) > Game.STATION_R, "waits outside the hull")
    // Into the hangar: dark on the way in, light inside, and the station's screen comes up once there
    var darkest = 0f
    run(2.0) { darkest = maxOf(darkest, g.scene.curtain) }
    check(darkest > 0.95f && g.scene.hangar && g.scene.curtain < 0.01f && g.takeEvents().contains("inside"), "goes into the hangar (darkest ${"%.2f".format(darkest)})")
    check(g.pos.dist(g.scene.stationPos) > Game.STATION_R, "still outside the hull, in the world")
    val ang0 = g.scene.hangarAng
    g.pausedView(1.0)
    check(g.scene.hangarAng > ang0 && g.mode == Game.Mode.DOCKED && g.scene.hangar, "the hangar view drifts on behind the paused screen")
    val shop = g.shop()
    println("offers: " + shop.offers.joinToString(" | ") { "${it.title} (${it.reward} cr)" })
    check(shop.offers.size >= 2, "missions on offer")
    val c0 = g.credits
    var sold = 0
    for ((k, n) in shop.cargo.withIndex()) if (n > 0) sold += g.sell(k, n)
    check(sold > 0 && g.credits == c0 + sold && g.cargoUsed == 0, "sells cargo ($sold cr)")
    check(g.accept(shop.offers[0]) == null && g.shop().missions.size == 1, "takes a mission")
    check(g.buy(Trade.forSale(g.system)[0], 5) == null && g.cargoUsed == 5, "buys goods")
    check(g.buyShip(4) != null, "can't afford the dearest ship yet")
    val saved2 = g.save()
    val g3 = Game(FakeGpu(), { it.terrain.dispose() })
    check(g3.load(saved2) && g3.credits == g.credits && g3.cargoUsed == 5 && g3.shop().missions.size == 1, "remembers credits, cargo and missions")
    // An older save flying a ship that was never bought goes back to the Kestrel
    val old = saved2.lines().filter { !it.startsWith("owned") }.joinToString("\n").replace(Regex("(?m)^ship \\d+"), "ship 2")
    val g4 = Game(FakeGpu(), { it.terrain.dispose() })
    check(g4.load(old) && g4.design == 0 && !g4.owns(2), "no free ships from old saves")
    g.input.undock = true; run(1.0)
    check(g.mode == Game.Mode.FLY && g.pos.dist(g.scene.stationPos) > Game.STATION_R, "undocks")
    check(!g.scene.hangar && g.scene.curtain < 0.05f, "out of the hangar, the screen light again (${g.scene.curtain})")
    // Pirates: they jam the pulse drive; lock on, lead, shoot them down
    // (away from the station first: pirates keep clear of stations)
    g.input.boost = true; run(12.0); g.input.boost = false
    g.combat.spawn(2500)
    run(0.5)
    check(g.combat.pirates.size >= 2 && g.combat.jammed && !g.canPulse(), "pirates arrive and jam the pulse drive (${g.combat.pirates.size})")
    val c0k = g.credits
    t = 0.0
    var hitsTaken = 0.0
    var lockWait = 0.0
    while (t < 120 && g.combat.pirates.isNotEmpty()) {
        val c = g.combat
        val tgt = c.lock?.let { if (c.leadOn) c.lead else it.pos } ?: c.pirates.minByOrNull { it.pos.dist(g.pos) }!!.pos
        // Turn toward it at a pilot's pace (as the stick would)
        val want = V3(tgt.x - g.pos.x, tgt.y - g.pos.y, tgt.z - g.pos.z).norm()
        val f = g.frame.fwd
        val k = minOf(1.0, 1.6 * dt / maxOf(1e-6, kotlin.math.acos(f.dot(want).coerceIn(-1.0, 1.0))))
        g.frame.look(V3(f.x + (want.x - f.x) * k, f.y + (want.y - f.y) * k, f.z + (want.z - f.z) * k).norm(), g.frame.up)
        // Tap LOCK once the nose is on one (as a player would), then follow the lead marker
        if (c.lock == null && f.dot(want) > 0.9 && lockWait <= 0) { g.input.lockBtn = true; lockWait = 0.5 }
        lockWait -= dt
        g.input.fire = true
        val before = c.shield + c.hull
        g.step(dt); t += dt; g.takeMessages()
        hitsTaken += maxOf(0.0, before - (c.shield + c.hull))
    }
    g.input.fire = false
    println("fight: ${g.kills} pirates down in ${"%.0f".format(t)} s; took ${"%.0f".format(hitsTaken)} damage; shield ${g.combat.shield.toInt()}, hull ${g.combat.hull.toInt()}; ${g.credits - c0k} cr salvaged")
    check(g.kills >= 2 && g.combat.pirates.isEmpty(), "shoots the pirates down")
    check(g.mode == Game.Mode.FLY, "survives the fight")
    check(g.combat.heat > 0.5, "shooting pirates down makes you wanted (${"%.2f".format(g.combat.heat)})")
    check(g.credits > c0k, "salvages their loot")
    check(g.canPulse() || g.scene.bodies.any { it.altitude(g.pos) < it.spec.airHeight + 3000 }, "pulse drive free again")
    // Shooting where you look: the shots leave the guns at the nose and go the way you're looking, as far as the guns swing
    run(0.5) { g.combat.pirates.clear() }
    fun fireOnce(): Bolt? { g.combat.bolts.clear(); g.input.fire = true; g.step(dt); g.input.fire = false; return g.combat.bolts.firstOrNull { it.mine } }
    fun relDir(b: Bolt) = V3(b.vel.x - g.vel.x, b.vel.y - g.vel.y, b.vel.z - g.vel.z).norm()
    fun ahead(b: Bolt) = V3(b.pos.x - g.pos.x, b.pos.y - g.pos.y, b.pos.z - g.pos.z).dot(g.frame.fwd)
    // (a little to the right: within the guns' swing, so straight where you're looking)
    g.input.looking = true; g.input.addLook((-0.4 / 0.006).toFloat(), 0f); run(0.05)
    val look1 = g.lookDir()
    val shot1 = fireOnce()
    println("looking a little right: view ${"%.2f".format(look1.dot(g.frame.fwd))} along the nose; shot ${"%.3f".format(if (shot1 != null) relDir(shot1).dot(look1) else 0.0)} along the view, ${"%.1f".format(if (shot1 != null) ahead(shot1) else 0.0)} m ahead")
    check(shot1 != null && relDir(shot1).dot(look1) > 0.995, "a shot goes the way you're looking")
    check(shot1 != null && ahead(shot1) > 3.0, "from the guns at the nose")
    // (a quarter turn round: past the guns' swing, so at its edge, toward where you're looking, still from the nose)
    // (after the guns have recharged: seven shots a second)
    g.input.addLook((-(Math.PI / 2 - 0.4) / 0.006).toFloat(), 0f); run(0.25)
    val look2 = g.lookDir()
    val shot2 = fireOnce()
    val d2 = if (shot2 != null) relDir(shot2) else V3()
    println("looking round: view ${"%.2f".format(look2.dot(g.frame.fwd))} along the nose; shot ${"%.2f".format(d2.dot(g.frame.fwd))} along the nose, ${"%.2f".format(d2.dot(look2))} toward the view, ${"%.1f".format(if (shot2 != null) ahead(shot2) else 0.0)} m ahead")
    check(look2.dot(g.frame.fwd) < 0.2, "the view swings round off the nose")
    check(shot2 != null && d2.dot(g.frame.fwd) > kotlin.math.cos(Combat.FIRE_ARC) - 0.01 && d2.dot(look2) > 0.5 && ahead(shot2) > 3.0,
        "looking right round, a shot still leaves the nose, swung toward where you're looking")
    // A missile locked on to a pirate behind you leaves from the front, then curves round to it
    g.input.looking = false; run(9.5) { g.combat.pirates.clear() }
    g.combat.spawn(0); run(0.05)
    val aft = g.combat.pirates.firstOrNull()
    if (aft != null) {
        g.combat.pick(aft)
        val before = g.combat.missiles.size
        g.combat.launch()
        val ms = g.combat.missiles.drop(before).firstOrNull()
        val toIt = V3(aft.pos.x - g.pos.x, aft.pos.y - g.pos.y, aft.pos.z - g.pos.z).norm()
        val leftAhead = if (ms != null) V3(ms.pos.x - g.pos.x, ms.pos.y - g.pos.y, ms.pos.z - g.pos.z).dot(g.frame.fwd) else 0.0
        val d0 = if (ms != null) ms.pos.dist(aft.pos) else 0.0
        var closest = d0
        var tm = 0.0
        while (ms != null && tm < 6.0 && ms in g.combat.missiles) { g.step(dt); tm += dt; g.takeMessages(); if (ms in g.combat.missiles) closest = minOf(closest, ms.pos.dist(aft.pos)) }
        val struck = ms != null && ms !in g.combat.missiles && tm < 6.0 && ms.life > 0
        println("missile at a pirate behind (${"%.2f".format(toIt.dot(g.frame.fwd))} along the nose): left ${"%.1f".format(leftAhead)} m ahead, ${d0.toInt()} m off; closest ${closest.toInt()} m after ${"%.1f".format(tm)} s, struck $struck")
        check(ms != null && leftAhead > 0.0, "a missile leaves from the front of the ship")
        check(ms != null && (struck || closest < d0 * 0.3), "and curves round to a locked target behind you")
    }
    g.combat.pirates.clear(); g.combat.missiles.clear(); run(9.5) { g.combat.pirates.clear() }
    // A missile at a locked pirate, and the lock chasing it with hands off the stick
    val heatWas = g.combat.heat
    g.combat.heat = 0.0
    g.combat.spawn(0)
    run(1.0)
    val prey = g.combat.pirates.first()
    g.input.lockPick = 0; run(0.1)
    check(g.combat.lock === prey, "taps to lock a pirate")
    val far0 = prey.pos.dist(g.pos)
    run(6.0)
    check(g.chasing, "the lock chases it (${far0.toInt()} m, then ${prey.pos.dist(g.pos).toInt()} m)")
    g.takeEvents()
    g.input.missile = true; run(0.1)
    // (it may already have struck a pirate that close; the launch is what counts)
    check(g.takeEvents().contains("missile") && g.combat.missileCd > 0, "fires a missile, which then reloads")
    g.input.missile = true; run(0.1)
    check(g.combat.missiles.size <= 1, "no second missile while reloading")
    t = 0.0
    var relock = 0.0
    while (t < 60 && g.combat.pirates.isNotEmpty()) {
        // Hands off while locked; when it's gone (another pirate still about), turn to the next and tap LOCK
        val c = g.combat
        if (c.lock == null) {
            val p = c.pirates.minByOrNull { it.pos.dist(g.pos) }!!
            val want = V3(p.pos.x - g.pos.x, p.pos.y - g.pos.y, p.pos.z - g.pos.z).norm()
            val f = g.frame.fwd
            val k = minOf(1.0, 1.6 * dt / maxOf(1e-6, kotlin.math.acos(f.dot(want).coerceIn(-1.0, 1.0))))
            g.frame.look(V3(f.x + (want.x - f.x) * k, f.y + (want.y - f.y) * k, f.z + (want.z - f.z) * k).norm(), g.frame.up)
            if (f.dot(want) > 0.9 && relock <= 0) { g.input.lockBtn = true; relock = 0.5 }
        }
        relock -= dt
        g.input.fire = true; g.step(dt); t += dt; g.takeMessages()
    }
    g.input.fire = false
    check(g.combat.pirates.isEmpty(), "missile and guns finish it (${t.toInt()} s)")
    g.combat.heat = heatWas
    // Tap the station's marker, pulse: the ship steers itself there and the pulse drops out on arrival
    g.input.boost = true; run(3.0); g.input.boost = false
    g.frame.look(V3(g.frame.right.x, g.frame.right.y, g.frame.right.z), g.frame.up)
    g.input.nav = Game.NAV_STATION; run(0.1)
    check(g.nav == Game.NAV_STATION, "targets the station")
    t = 0.0
    var flew = false
    g.combat.reset()
    // (with no wanted level: hunters coming again and again would keep jamming the drive, as they should)
    val heatBefore = g.combat.heat
    g.combat.heat = 0.0
    val trail = ArrayList<String>()
    var tn = 0.0
    while (t < 90 && g.pos.dist(g.scene.stationPos) > 6500) {
        if (g.combat.jammed) g.combat.reset()
        if (!g.pulsing && g.canPulse()) g.input.pulse = true
        if (g.pulsing) flew = true
        g.step(dt); t += dt
        for (m in g.takeMessages()) trail.add("t=${t.toInt()} [$m]")
        tn += dt
        if (tn > 5) { tn = 0.0; val sp = g.scene.stationPos; val to = V3(sp.x - g.pos.x, sp.y - g.pos.y, sp.z - g.pos.z).norm(); trail.add("t=${t.toInt()} d ${g.pos.dist(sp).toInt()} pulsing ${g.pulsing} canPulse ${g.canPulse()} nav ${g.nav} facing ${"%.2f".format(g.frame.fwd.dot(to))} speed ${g.speed.toInt()} pirates ${g.combat.pirates.size} inAir ${g.inAir}") }
    }
    // (pirates are random: one turning up on the last stretch jams the drive, as it should; clear it as above)
    run(8.0) { if (g.combat.jammed) g.combat.reset() }
    if (!(flew && g.mode == Game.Mode.DOCKED && g.pos.dist(g.scene.stationPos) < 200)) for (l in trail) println("   $l")
    g.combat.heat = heatBefore
    check(flew && g.mode == Game.Mode.DOCKED && g.pos.dist(g.scene.stationPos) < 200, "the pulse autopilot takes you to the station and docks (${g.pos.dist(g.scene.stationPos).toInt()} m, ${g.mode})")
    check(g.scene.pulse < 0.05f && g.scene.cruise < 0.05f, "docked, the pulse drive's effect has died away (${"%.2f".format(g.scene.pulse)})")
    g.input.undock = true; run(1.0)
    // Fly to another star: set a course, aim at it, pulse, cruise, arrive at its edge still flying
    val dest = Galaxy.inReach(g.system, 90f).first { Galaxy.distance(g.system, it) > 30f }
    val from = g.system
    g.input.course = dest; run(0.1)
    check(g.course == dest, "sets a course for ${Galaxy.name(dest)} (${Galaxy.distance(from, dest).toInt()} ly, ${g.cruiseTime().toInt()} s)")
    t = 0.0
    var cruised = false
    while (t < 200 && g.system == from) {
        if (g.combat.jammed) g.combat.reset()
        g.frame.look(g.courseDir(), g.frame.up)
        if (!g.pulsing && g.canPulse()) g.input.pulse = true
        g.step(dt); t += dt; g.takeMessages()
        if (g.cruising) cruised = true
    }
    println("cruise to ${Galaxy.name(dest)}: ${"%.0f".format(t)} s, now in ${g.sys.name}, ${"%.0f".format(g.pos.len() / 1000)} km from its star, pulsing ${g.pulsing}")
    check(cruised && g.system == dest && g.mode == Game.Mode.FLY && g.course == -1, "flies there between the stars")
    check(g.scene.bodies.all { it.pos.dist(g.pos) > it.reach }, "arrives clear of every world")
    // Super pulse: one tap lines the ship up by itself and crosses in about half the time, for half as much fuel again
    if (g.pulsing) { g.input.pulse = true; run(2.0) }
    g.input.test = "fuel"; run(0.1)
    if (!g.canPulse()) { g.input.test = "space"; run(0.5) }
    val sp0 = g.system
    val dest2 = Galaxy.inReach(sp0, 90f).first { Galaxy.distance(sp0, it) > 30f && it != from }
    g.input.course = dest2; run(0.1)
    g.frame.look(V3(-g.courseDir().x, -g.courseDir().y, -g.courseDir().z), g.frame.up)   // (facing away: it must turn round by itself)
    val normalT = g.cruiseTime(); val normalF = g.cruiseFuel(Galaxy.distance(sp0, dest2).toDouble()); val fs = g.shipFuel
    g.input.superPulse = true; run(0.1)
    t = 0.0
    while (t < 200 && g.system == sp0) { if (g.combat.jammed) g.combat.reset(); g.step(dt); t += dt; g.takeMessages() }
    println("super pulse to ${Galaxy.name(dest2)}: ${t.toInt()} s (a cruise takes ${normalT.toInt()} s), ${((fs - g.shipFuel) * 100).toInt()}% of a tank (a cruise takes ${(normalF * 100).toInt()}%)")
    check(g.system == dest2 && t < normalT * 0.4, "super pulse turns you round, lines up and gets there in a fraction of the time (${t.toInt()} s)")
    check(fs - g.shipFuel > normalF * 1.25, "and burns more fuel than a cruise")
    // To the black hole at the galaxy's heart, into it, and out through a wormhole in another galaxy
    val visitedHere = g.visited.size
    g.input.test = "fuel"; run(0.1)   // (filled up for the long trips, as a player would at a station)
    g.input.course = Galaxy.CORE; run(0.1)
    println("course for the core: ${g.courseName()}, ${g.lyText(g.courseLeft())}, ${g.cruiseTime().toInt()} s")
    t = 0.0
    while (t < 300 && g.system != Galaxy.CORE) {
        if (g.combat.jammed) g.combat.reset()
        g.frame.look(g.courseDir(), g.frame.up)
        if (!g.pulsing && g.canPulse()) g.input.pulse = true
        g.step(dt); t += dt; g.takeMessages()
    }
    check(g.system == Galaxy.CORE && g.sys.starKind == Galaxy.STAR_HOLE, "cruises to the black hole system (${t.toInt()} s)")
    g.input.nav = Game.NAV_HOLE; run(0.1)
    check(g.nav == Game.NAV_HOLE, "targets the black hole")
    t = 0.0
    var maxStretch = 0f
    while (t < 300 && g.galaxy == 0) {
        if (g.combat.jammed) g.combat.reset()
        if (!g.pulsing && g.canPulse() && g.mode == Game.Mode.FLY) g.input.pulse = true
        if (g.mode == Game.Mode.FLY && !g.pulsing) { g.frame.look(V3(-g.pos.x, -g.pos.y, -g.pos.z).norm(), g.frame.up); g.input.boost = true }
        g.step(dt); t += dt; g.takeMessages()
        maxStretch = maxOf(maxStretch, g.scene.stretch)
    }
    g.input.boost = false
    run(5.0)
    println("through the wormhole after ${t.toInt()} s: now in galaxy ${g.galaxy} (${Galaxy.galaxyName}), system ${g.sys.name}, stretched to ${"%.2f".format(maxStretch)}")
    check(g.galaxy != 0 && g.mode == Game.Mode.FLY && maxStretch > 0.5f, "stretched and thrown into another galaxy")
    val g1 = g.galaxy
    // Saved there; your first galaxy's progress kept aside
    val saved3 = g.save()
    val g5 = Game(FakeGpu(), { it.terrain.dispose() })
    check(g5.load(saved3) && g5.galaxy == g1 && g5.system == g.system, "carries on in the new galaxy")
    // Fly home across the gulf: set a course for galaxy 0
    g.input.test = "fuel"; run(0.1)
    g.input.course = -1000; run(0.1)
    // (from open space past the edge of the system, on the course's side, so the test is about the trip and not a world in the way)
    g.pos.set(g.courseDir()).scale(g.scene.bodies.maxOf { it.pos.len() + it.reach } + 60_000.0)
    check(g.galaxyCourse == 0, "sets a course for the first galaxy (${g.lyText(g.courseLeft())}, ${g.cruiseTime().toInt()} s)")
    t = 0.0
    var dbg = 0.0
    while (t < 400 && g.galaxy != 0) {
        if (g.combat.jammed) g.combat.reset()
        g.frame.look(g.courseDir(), g.frame.up)
        if (!g.pulsing && g.canPulse()) g.input.pulse = true
        g.step(dt); t += dt; g.takeMessages()
        dbg += dt
        if (dbg > 25 && t > 200) { dbg = 0.0; println("   slow trip home: t=${t.toInt()} sys ${g.sys.name} gal ${g.galaxy} mode ${g.mode} pulsing ${g.pulsing} cruising ${g.cruising} canPulse ${g.canPulse()} left ${g.lyText(g.courseLeft())} star ${(g.pos.len()/1000).toInt()} km jam ${g.combat.jammed} gc ${g.galaxyCourse}") }
    }
    check(g.galaxy == 0 && g.visited.size >= visitedHere, "flies home between galaxies, progress there kept (${t.toInt()} s, ${g.visited.size} visited)")
    // An old save (from before there were other galaxies) still loads, in the first galaxy
    val oldSave = g.save().lines().filter { !it.startsWith("galaxy") && !it.startsWith("elsewhere") }.joinToString("\n")
    val g6 = Game(FakeGpu(), { it.terrain.dispose() })
    check(g6.load(oldSave) && g6.galaxy == 0, "old saves load in the first galaxy")

    // Wanted: three stars brings a battleship; shoot out its turrets, then its reactor
    // Out into open space, away from the station and the planets
    g.frame.look(V3(g.pos.x - g.scene.stationPos.x, g.pos.y - g.scene.stationPos.y, g.pos.z - g.scene.stationPos.z).norm(), g.frame.up)
    t = 0.0
    while (t < 60 && (g.pos.dist(g.scene.stationPos) < 30000 || !g.canPulse() && t < 2)) {
        if (!g.pulsing && g.canPulse()) g.input.pulse = true
        if (g.combat.jammed) g.combat.reset()
        g.step(dt); t += dt; g.takeMessages()
    }
    if (g.pulsing) g.input.pulse = true
    run(2.0)
    g.combat.reset()
    g.combat.heat = 3.2
    run(0.5)
    val bs = g.combat.battleship
    check(bs != null, "at three stars a battleship arrives (${g.pos.dist(g.scene.stationPos).toInt()} m from the station)")
    if (bs != null) {
        val c0 = g.credits
        val k0 = g.kills
        // Each weak point in turn: fly up close, aim straight at it and fire (the shield kept up so the test isn't about dodging)
        var guard = 0.0
        g.input.autoChase = false
        while (g.combat.battleship != null && bs.dying < 0 && guard < 300) {
            val w = bs.weak.firstOrNull { it.alive && (!it.reactor || bs.exposed) } ?: break
            val away = V3(w.pos.x - bs.pos.x, w.pos.y - bs.pos.y, w.pos.z - bs.pos.z).norm()
            g.pos.set(w.pos).add(away, 900.0)
            g.frame.look(V3(w.pos.x - g.pos.x, w.pos.y - g.pos.y, w.pos.z - g.pos.z).norm(), bs.frame.up)
            g.input.fire = true
            g.step(dt); guard += dt; g.takeMessages()
            g.combat.repair()
            g.combat.pirates.clear()
        }
        g.input.fire = false
        println("weak points: " + bs.weak.joinToString { "${it.hp.toInt()}" } + "; player ${g.pos.dist(bs.pos).toInt()} m from it, mode ${g.mode}")
        println("battleship: ${bs.turretsLeft} turrets left, exposed ${bs.exposed}, reactor ${bs.reactor.hp.toInt()}, dying ${"%.1f".format(bs.dying)} after ${guard.toInt()} s")
        check(bs.dying >= 0, "turrets, then the reactor, destroy it")
        run(6.0)
        check(g.combat.battleship == null && g.credits - c0 >= Game.BATTLESHIP_REWARD && g.combat.heat == 0.0 && g.kills == k0 + 1, "it blows up, pays its bounty and clears your record (+${g.credits - c0} cr)")
    }
    // Wanted when you jump: it tracks you to the next system
    g.combat.reset()
    g.combat.heat = 3.5
    run(0.5)
    check(g.combat.battleship != null, "another one comes while you're still wanted")
    val nextSys = Galaxy.inReach(g.system, g.jumpRange.toFloat()).firstOrNull { it != g.system && it != Galaxy.CORE }
    if (nextSys != null && g.combat.battleship != null) {
        // (move clear of its jamming to jump)
        g.combat.reset(); g.combat.heat = 3.5
        g.input.test = "fuel"; run(0.1)
        g.startWarp(nextSys)
        check(g.combat.huntT > 0, "jumping away while wanted: it's tracking you (${g.combat.huntT.toInt()} s)")
        run(6.0)
        val arrived = g.system == nextSys
        // Out of the station's safe zone, then wait for it
        g.near?.let { nb -> g.pos.add(V3(g.pos.x - nb.pos.x, g.pos.y - nb.pos.y, g.pos.z - nb.pos.z).norm(), 30000.0) }
        var waited = 0.0
        while (g.combat.battleship == null && waited < 90) { g.step(dt); waited += dt; g.takeMessages(); g.combat.pirates.clear() }
        check(arrived && g.combat.battleship != null, "the battleship follows you to the next system (${waited.toInt()} s)")
        // The record is saved
        val sv = g.save()
        val g7 = Game(FakeGpu(), { it.terrain.dispose() })
        check(g7.load(sv) && g7.combat.stars == 3 && g7.combat.huntT > 0, "being wanted is saved, and the hunt resumes")
        // The one hunting you has its own name and looks, saved, and still its own when it tracks you down again
        val bsA = g.combat.battleship
        if (bsA != null) {
            check(bsA.look != 0L && g.combat.bsLook == bsA.look && g7.combat.bsLook == bsA.look && bsA.paint in Combat.BS_PAINTS.indices &&
                bsA.weak.all { it.reactor || it.kind in 0..1 }, "the battleship ${bsA.name} has its own looks (paint ${bsA.paint}), saved")
            val from2 = g.system
            val next2 = Galaxy.inReach(g.system, g.jumpRange.toFloat()).firstOrNull { it != g.system && it != Galaxy.CORE && it != nextSys }
            if (next2 != null) {
                g.combat.pirates.clear()
                g.pos.add(V3(g.pos.x - bsA.pos.x, g.pos.y - bsA.pos.y, g.pos.z - bsA.pos.z).norm(), 40000.0)
                g.input.test = "fuel"; run(0.1)
                g.startWarp(next2)
                run(6.0)
                g.near?.let { nb -> g.pos.add(V3(g.pos.x - nb.pos.x, g.pos.y - nb.pos.y, g.pos.z - nb.pos.z).norm(), 30000.0) }
                var w2 = 0.0
                while (g.combat.battleship == null && w2 < 90) { g.step(dt); w2 += dt; g.takeMessages(); g.combat.pirates.clear() }
                val bsB = g.combat.battleship
                println("the battleship ${bsA.name} (paint ${bsA.paint}); after the second jump: ${bsB?.name} (paint ${bsB?.paint}), ${w2.toInt()} s")
                check(g.system != from2 && bsB != null && bsB.look == bsA.look && bsB.name == bsA.name && bsB.paint == bsA.paint, "and it's the same battleship when it tracks you down again (${bsB?.name})")
            }
        }
        // Paying it off at a station
        g.combat.reset()
    }
    // ---- Pirates far off and coming at you aren't "lost" while you fly toward them ----
    g.combat.reset(); g.combat.heat = 0.0
    run(0.5)
    if (g.mode == Game.Mode.DOCKED) { g.input.undock = true; run(1.0) }
    g.pos.set(V3(-0.7, 0.3, 0.6).norm()).scale(g.scene.bodies.maxOf { it.pos.len() + it.reach } + 90_000.0)
    g.combat.spawn(0); run(0.2)
    val pf = g.combat.pirates.firstOrNull()
    if (pf != null) {
        val awayP = V3(g.pos.x - pf.pos.x, g.pos.y - pf.pos.y, g.pos.z - pf.pos.z).norm()
        g.pos.set(pf.pos).add(awayP, 20_000.0)
        g.frame.look(V3(-awayP.x, -awayP.y, -awayP.z), g.frame.up)
        run(18.0)
        check(g.combat.pirates.isNotEmpty(), "pirates coming at you from 20 km aren't lost while you fly toward them")
    }
    g.combat.reset(); g.combat.heat = 0.0

    // ---- Fuel: the pulse burns it; dry out in space, a fuel cab comes out, fills you up and leaves ----
    g.combat.reset(); g.combat.heat = 0.0
    run(0.5)
    if (g.mode == Game.Mode.DOCKED) { g.input.undock = true; run(1.0) }
    // Somewhere open: well clear of the station and every world
    // (out past the edge of the system, clear of the star, every world and the station)
    g.pos.set(V3(0.8, 0.25, 0.55).norm()).scale(g.scene.bodies.maxOf { it.pos.len() + it.reach } + 80_000.0)
    val openSpot = V3(g.pos.x, g.pos.y, g.pos.z)
    // (facing out from the star, so the pulse heads away from everything)
    g.frame.look(V3(g.pos.x, g.pos.y, g.pos.z).norm(), g.frame.up)
    g.input.test = "fuel"; run(0.2)
    println("fuel test: ${(g.pos.dist(g.scene.stationPos) / 1000).toInt()} km from the station, can pulse ${g.canPulse()}")
    val f0 = g.shipFuel
    g.input.pulse = true; run(10.0)
    check(kotlin.math.abs(g.burnRate - Game.PULSE_BURN) < 1e-9, "the fuel bar's rate shows the pulse drive's burn (${"%.3f".format(g.burnRate * 6000)}%/min)")
    check(g.pulsing && g.shipFuel < f0 - 0.0001 && g.shipFuel > f0 - 0.001, "the pulse drive burns fuel, a hundredth as fast as it once did (${(f0 * 100).toInt()}% to ${(g.shipFuel * 100).toInt()}%)")
    if (g.pulsing) { g.input.pulse = true; run(3.0) }
    g.pos.set(openSpot)
    g.input.test = "dry"; run(0.2)
    val offered = g.takeEvents().contains("outoffuel")
    check(g.shipFuel == 0.0 && !g.pulsing, "out of fuel")
    g.input.pulse = true; run(0.2)
    check(!g.pulsing, "no pulse drive without fuel")
    check(g.warpBlocked().contains("fuel"), "no hyperdrive jump without fuel (${g.warpBlocked()})")
    run(1.0)
    val coast0 = g.speed; val v0 = V3(g.vel.x, g.vel.y, g.vel.z).norm()
    g.input.boost = true
    g.frame.look(V3(g.frame.right.x, g.frame.right.y, g.frame.right.z), g.frame.up)   // (turned to the side: it still coasts the old way)
    run(15.0)
    g.input.boost = false
    val v1 = V3(g.vel.x, g.vel.y, g.vel.z).norm()
    println("coasting dry: ${"%.1f".format(coast0)} m/s, then ${"%.1f".format(g.speed)} m/s; heading change ${"%.3f".format(1 - v0.dot(v1))}")
    check(coast0 > 50 && kotlin.math.abs(g.speed - coast0) < 1.0 && v0.dot(v1) > 0.999, "out of fuel in space, the ship coasts on at the speed and heading it had (no boost)")
    check(offered && g.cabOk().isEmpty(), "running dry out in space offers a fuel cab (${g.cabOk()})")
    g.input.test = "credits"; run(0.1)
    // Pirates turning up while you wait: the cab holds off until they're gone
    g.combat.spawn(0); run(0.5)
    g.input.cab = true; run(10.0)
    check(g.cab != null && g.cab!!.phase == FuelCab.Phase.CALLED, "called in a fight, the cab waits for it to end")
    g.combat.reset(); g.combat.heat = 0.0
    run(0.1)
    g.takeEvents()
    val cr0 = g.credits
    val cab = g.cab
    check(cab != null, "calls a fuel cab")
    if (cab != null) {
        var tc = 0.1; var dropDist = 0.0; var alongsideAt = -1.0; var fillSpeed = 0.0; var gone = -1.0; var minGap = 1e9
        while (tc < 200 && g.cab != null) {
            // Try to fly off and boost during the fill: the ship must hold still
            if (cab.holding) { g.input.my = 1f; g.input.boost = true } else { g.input.my = 0f; g.input.boost = false }
            g.step(dt); tc += dt
            for (e in g.takeEvents()) when (e) {
                "cabdrop" -> dropDist = cab.pos.dist(g.pos)
                "cabhook" -> alongsideAt = tc
            }
            g.takeMessages()
            if (cab.phase == FuelCab.Phase.FILLING) fillSpeed = maxOf(fillSpeed, g.speed)
            if (cab.shown) minGap = minOf(minGap, cab.pos.dist(g.pos))
        }
        g.input.my = 0f; g.input.boost = false
        println("fuel cab: dropped in ${(dropDist / 1000).toInt()} km off, alongside after ${alongsideAt.toInt()} s, closest ${minGap.toInt()} m, top speed while filling ${"%.1f".format(fillSpeed)}, gone after ${tc.toInt()} s; tank ${(g.shipFuel * 100).toInt()}%, paid ${cr0 - g.credits} cr")
        check(dropDist > 2000, "it drops out of hyperspace a couple of kilometres away")
        check(alongsideAt in 11.0..13.5, "it comes alongside ten seconds after it appears (${alongsideAt.toInt()} s)")
        check(minGap > 15, "it never runs into you (${minGap.toInt()} m)")
        check(fillSpeed < 1.0, "your ship holds still while the hose is connected")
        check(g.shipFuel >= 0.999 && cr0 - g.credits == Game.CAB_PRICE, "it fills you up and charges ${Game.CAB_PRICE} cr")
        check(g.cab == null && g.mode == Game.Mode.FLY, "then it jumps away")
        g.input.pulse = true; run(0.5)
        check(g.pulsing, "the pulse drive works again")
        if (g.pulsing) { g.input.pulse = true; run(3.0) }
    }
    // A cab that's called and then left behind (you jump away) costs nothing
    g.input.test = "dry"; run(0.2); g.takeEvents()
    val cr1 = g.credits
    // (jumping while it's still on its way in: it arrives in ten seconds)
    g.input.cab = true; run(4.0)
    g.input.test = "fuel"; run(0.1)
    val away = Galaxy.inReach(g.system, g.jumpRange.toFloat()).firstOrNull { it != g.system && it != Galaxy.CORE }
    if (away != null) {
        g.startWarp(away); run(6.0)
        check(g.cab == null && g.credits == cr1, "a cab you leave behind turns back, and costs nothing")
    }
    // The fuel level is saved
    val gf = Game(FakeGpu(), { it.terrain.dispose() })
    check(gf.load(g.save()) && kotlin.math.abs(gf.shipFuel - g.shipFuel) < 1e-6, "the tank's level is saved (${(g.shipFuel * 100).toInt()}%)")
    // Docking fills the tank, at the station's price
    g.combat.reset(); g.combat.heat = 0.0
    g.input.test = "dry"; run(0.2)
    val cr2 = g.credits
    g.pos.set(g.scene.stationPos).add(g.scene.stationFwd, 900.0)
    g.input.dock = true; run(8.0)
    check(g.mode == Game.Mode.DOCKED && g.shipFuel >= 0.999 && cr2 - g.credits == Game.FUEL_PRICE.toInt(), "docking fills the tank (-${cr2 - g.credits} cr)")
    g.input.undock = true; run(1.0)
    // The camera: on free look the view stays where you drag it; on the chase camera it swings back behind the ship
    check(g.mode == Game.Mode.FLY, "flying, for the camera")
    check(g.scene.camFrame.fwd.dot(g.frame.fwd) > 0.9, "after undocking, the camera's behind the ship")
    g.input.freeLook = true
    g.input.addLook(-260f, 0f); run(0.1)
    run(2.5)
    val sideOn = g.scene.camFrame.fwd.dot(g.frame.fwd)
    check(sideOn < 0.5, "free look stays where you leave it (facing ${"%.2f".format(sideOn)} along the ship)")
    g.input.freeLook = false; run(3.0)
    val behind = g.scene.camFrame.fwd.dot(g.frame.fwd)
    check(behind > 0.85, "the chase camera swings back behind the ship (${"%.2f".format(behind)})")
    // Shot down: slow motion and the colour drained, the title; then towed in to the station's hangar, the hold emptied
    g.takeEvents()
    g.input.test = "shotdown"; run(1.5)
    check(g.dying && g.deathTitle == "SHIP DESTROYED" && g.deathShown > 0.9 && g.scene.death > 0.9 && !g.scene.shipShown && g.takeEvents().contains("destroyed"), "shot down: the death screen")
    run(4.5)
    check(!g.dying && g.mode == Game.Mode.DOCKED && g.cargoUsed == 0 && g.scene.death == 0f, "then towed in to the station")
    run(1.0)
    check(g.scene.hangar && g.scene.curtain < 0.01f && g.takeEvents().contains("inside"), "coming round in its hangar")
    g.input.undock = true; run(1.0)
    check(g.mode == Game.Mode.FLY, "and off again")
    // Blacking out on foot (a new game, out by the ship): the view slumps, the colour drains, the title; then you
    // come round by your ship
    run {
        val gb = Game(FakeGpu(), { it.terrain.dispose() })
        gb.start()
        fun runB(sec: Double) { var tt = 0.0; while (tt < sec) { gb.step(dt); tt += dt; gb.takeMessages() } }
        runB(0.5)
        gb.input.exit = true; runB(0.3)
        check(gb.mode == Game.Mode.WALK, "out on foot, for blacking out")
        gb.input.my = 1f; runB(2.0); gb.input.my = 0f
        val walkAt = V3(gb.walkPos.x, gb.walkPos.y, gb.walkPos.z)
        gb.takeEvents()
        gb.input.test = "faint"; runB(1.5)
        check(gb.dying && gb.deathTitle == "BLACKED OUT" && gb.scene.death > 0.9 && gb.takeEvents().contains("blackout"), "blacking out on foot: the death screen")
        check(gb.scene.cam.dist(walkAt) < 1.5, "the view slumps to the ground where you fell")
        runB(4.5)
        check(!gb.dying && gb.mode == Game.Mode.LANDED && gb.health > 0.4 && gb.scene.death == 0f, "then you come round by your ship")
        runB(1.0)
        check(gb.scene.curtain < 0.01f, "and the screen's light again")
    }

    // Missiles leave smoke that lingers after them, then clears; pirates come in all five designs and their paints;
    // each system's station is one of the designs, always the same one
    run {
        val gm = Game(FakeGpu(), { it.terrain.dispose() })
        gm.start()
        fun runM(sec: Double) { var tt = 0.0; while (tt < sec) { gm.step(dt); tt += dt; gm.takeMessages() } }
        runM(0.5)
        gm.input.takeOff = true; runM(2.6)
        gm.input.test = "space"; runM(0.1)
        gm.combat.pirates.clear()
        gm.input.missile = true; runM(0.1)
        check(gm.combat.missiles.size == 1, "a missile away (no lock)")
        var tm = 0.0; var longest = 0
        while (gm.combat.missiles.isNotEmpty() && tm < 10) { longest = maxOf(longest, gm.combat.missiles[0].trail.size); gm.step(dt); tm += dt; gm.takeMessages(); gm.combat.pirates.clear() }
        check(gm.combat.missiles.isEmpty() && gm.combat.smokes.size == 1 && gm.combat.smokes[0].trail.size > 10 && longest == Combat.TRAIL_POINTS, "it burns out, its smoke left behind (${tm.toInt()} s, trail $longest)")
        runM(Combat.SMOKE_LIFE + 0.2)
        check(gm.combat.smokes.isEmpty(), "and the smoke clears")
        gm.input.test = "pirates"; runM(0.1)
        check(gm.combat.pirates.isNotEmpty() && gm.combat.pirates.all { it.design in 0 until Combat.PIRATE_DESIGNS && it.paint in Combat.PIRATE_PAINTS.indices }, "pirates come in their designs and paints")
        check(Combat.PIRATE_DESIGNS == ShipModel.PIRATES.size && ShipModel.PIRATE_FILES.size == ShipModel.PIRATES.size && ShipModel.PIRATE_NOZZLES.size == ShipModel.PIRATES.size && ShipModel.PIRATE_LUM.size == ShipModel.PIRATES.size, "every pirate design has its model, engines and paint")
        val kinds = IntArray(ShipModel.STATION_FILES.size)
        for (i in 0 until 200) kinds[ShipModel.stationKind(Galaxy.system(i))]++
        check(kinds.all { it > 20 } && gm.scene.stationKind == ShipModel.stationKind(gm.sys), "stations come in all ${kinds.size} designs (${kinds.joinToString()}), each system's its own")
    }

    // The Comet: bought for its price, it pulses past 100,000 mph, and still drops out in time before a world's air
    run {
        val gc = Game(FakeGpu(), { it.terrain.dispose() })
        gc.start()
        fun runC(sec: Double) { var tt = 0.0; while (tt < sec) { gc.step(dt); tt += dt; gc.takeMessages(); gc.combat.pirates.clear() } }
        runC(0.5)
        val comet = ShipModel.DESIGNS.indexOfFirst { it.name == "Comet" }
        check(comet >= 0 && Trade.SHIP_PRICE.size == ShipModel.DESIGNS.size && Trade.CARGO.size == ShipModel.DESIGNS.size &&
            ShipModel.MODEL_FILES.size == ShipModel.DESIGNS.size && ShipModel.MODEL_NOZZLES.size == ShipModel.DESIGNS.size, "the Comet is for sale, with its price, hold, model and engines")
        // (and every ship has its picture for the ships menu, listed in the app)
        val app = "/home/claude/countdown-app/wanderstar-app/app/src/main/"
        val menu = java.io.File(app + "java/com/wanderstar/app/MainActivity.kt").readText()
        val noPic = ShipModel.DESIGNS.indices.filter { !java.io.File(app + "res/drawable-nodpi/ship_$it.jpg").exists() || !menu.contains("R.drawable.ship_$it") }
        check(noPic.isEmpty(), "every ship has its picture in the ships menu (missing: $noPic)")
        check(gc.buyShip(comet) != null && !gc.owns(comet), "it's sold only at stations (and dearly: ${Trade.SHIP_PRICE[comet]} cr)")
        // (owned, as if bought)
        val owning = gc.save().lines().map { if (it.startsWith("owned ")) "owned " + (0 until ShipModel.DESIGNS.size).joinToString(",") { if (it == 0 || it == comet) "1" else "0" } else it }.joinToString("\n")
        check(gc.load(owning) && gc.owns(comet), "(owning the Comet)")
        gc.input.ship = comet; runC(0.2)
        check(gc.design == comet, "and flies it")
        gc.input.takeOff = true; runC(2.6)
        gc.input.test = "space"; runC(0.1)
        gc.input.test = "fuel"; runC(0.1)
        // (out in open space, heading away from everything)
        gc.pos.set(gc.pos).norm().scale(gc.scene.bodies.maxOf { it.pos.len() + it.reach } + 400_000.0)
        gc.frame.look(V3(gc.pos.x, gc.pos.y, gc.pos.z).norm(), gc.frame.up)
        gc.input.pulse = true; runC(0.1)
        var top = 0.0
        var tc = 0.0
        while (tc < 12) { gc.frame.look(V3(gc.pos.x, gc.pos.y, gc.pos.z).norm(), gc.frame.up); gc.step(dt); tc += dt; gc.takeMessages(); top = maxOf(top, gc.speed) }
        println("the Comet's top pulse speed: ${"%,.0f".format(top * 2.236936)} mph (${"%,.0f".format(top)} m/s)")
        check(gc.pulsing && top >= 100_000 / 2.236936, "the Comet pulses past 100,000 mph")
        // Now at a world: it drops out with room to slow down, and never meets the air at pulse speed
        val w = gc.scene.bodies.filter { it.spec.hasAir }.minByOrNull { it.pos.dist(gc.pos) }
        if (w != null) {
            val away = V3(gc.pos.x - w.pos.x, gc.pos.y - w.pos.y, gc.pos.z - w.pos.z).norm()
            gc.pos.set(w.pos).add(away, w.R + w.spec.airHeight + 600_000.0)
            gc.frame.look(V3(w.pos.x - gc.pos.x, w.pos.y - gc.pos.y, w.pos.z - gc.pos.z).norm(), gc.frame.up)
            if (!gc.pulsing) { gc.input.pulse = true; runC(0.1) }
            var hot = 0.0; var tw = 0.0; var dropped = false
            var shown = -1
            while (tw < 40) {
                gc.frame.look(V3(w.pos.x - gc.pos.x, w.pos.y - gc.pos.y, w.pos.z - gc.pos.z).norm(), gc.frame.up)
                gc.step(dt); tw += dt
                gc.takeMessages()
                if (!gc.pulsing && shown < 0) { shown = 0; println("     dropped out ${"%.0f".format(w.altitude(gc.pos) - w.spec.airHeight)} m from the air at ${"%.0f".format(gc.speed)} m/s") }
                if (!gc.pulsing) dropped = true
                if (w.altitude(gc.pos) < w.spec.airHeight) { hot = gc.speed; break }
            }
            check(dropped && hot < 2000.0, "it drops out of the pulse in time before ${w.spec.name}'s air (meets it at ${"%.0f".format(hot)} m/s)")
        }
    }

    // Every plant kind has its made model (and a stand-in), and every world's plants are kinds that exist
    run {
        val assets = "/home/claude/countdown-app/wanderstar-app/app/src/main/assets/"
        val missing = (0 until FloraModel.COUNT).filter { k -> FloraModel.made(k) { java.io.File(assets + it).takeIf { f -> f.exists() }?.readBytes() }.let { it == null || it.second.isEmpty() } }
        val noStandIn = (0 until FloraModel.COUNT).filter { FloraModel.build(it).finish().second.isEmpty() }
        check(missing.isEmpty() && noStandIn.isEmpty(), "every plant kind has a made model and a stand-in (missing $missing, no stand-in $noStandIn)")
        var bad = 0
        for (i in 0 until 60) for (p in Galaxy.system(i).planets) FloraModel.floraOf(p)?.let { f -> if ((f.trees + f.shrubs).any { it !in 0 until FloraModel.COUNT || FloraModel.isFar(it) }) bad++ }
        check(bad == 0, "worlds only grow kinds that exist")
    }

    // Across the universes: each one's Rift (a black hole in one of its galaxies) leads on to the next, one way, to the
    // Far Shore. The first trip there is flown for real; the rest use the test build's shortcut to the Rift.
    run {
        val gr = Game(FakeGpu(), { it.terrain.dispose() })
        gr.start()
        val said = ArrayList<String>()
        fun runR(sec: Double) { var tt = 0.0; while (tt < sec) { gr.step(dt); tt += dt; said.addAll(gr.takeMessages()) } }
        runR(0.5)
        check(Universe.current == 0 && Universe.rift > 0 && Galaxy.galaxyName == "Wanderer's Reach", "a new game starts in the first universe, which has a Rift (in ${Universe.name(Universe.rift)}, ${Units.ly(Universe.distance(0, Universe.rift) * 1e6)} out)")
        val startSave = gr.save()
        gr.input.takeOff = true; runR(2.6)
        gr.input.test = "space"; runR(0.1)
        gr.input.test = "fuel"; runR(0.1)
        val rift0 = Universe.rift
        gr.input.course = -1000 - rift0; runR(0.1)
        gr.pos.set(gr.courseDir()).scale(gr.scene.bodies.maxOf { it.pos.len() + it.reach } + 60_000.0)
        check(gr.galaxyCourse == rift0, "sets a course for the Rift's galaxy (${gr.lyText(gr.courseLeft())}, ${gr.cruiseTime().toInt()} s, ${(gr.cruiseFuel(gr.courseLeft()) * 100).toInt()}% of a tank)")
        check(gr.cruiseFuel(gr.courseLeft()) < 0.97, "which one tank can reach")
        var t = 0.0
        while (t < 400 && gr.galaxy != rift0) {
            if (gr.combat.jammed) gr.combat.reset()
            gr.frame.look(gr.courseDir(), gr.frame.up)
            if (!gr.pulsing && gr.canPulse()) gr.input.pulse = true
            gr.step(dt); t += dt; said.addAll(gr.takeMessages())
        }
        check(gr.galaxy == rift0 && Galaxy.isRift && Galaxy.name(Galaxy.CORE) == "The Rift", "cruises to the Rift's galaxy (${t.toInt()} s)")
        gr.input.test = "fuel"; runR(0.1)
        gr.input.course = Galaxy.CORE; runR(0.1)
        // (from open space past the edge of the system, on the course's side, so the test is about the trip and not a
        // world or the station in the way)
        gr.pos.set(gr.courseDir()).scale(gr.scene.bodies.maxOf { it.pos.len() + it.reach } + 60_000.0)
        t = 0.0
        while (t < 300 && gr.system != Galaxy.CORE) {
            if (gr.combat.jammed) gr.combat.reset()
            gr.frame.look(gr.courseDir(), gr.frame.up)
            if (!gr.pulsing && gr.canPulse()) gr.input.pulse = true
            gr.step(dt); t += dt; said.addAll(gr.takeMessages())
        }
        check(gr.system == Galaxy.CORE && gr.sys.rift, "and on to the Rift itself (${t.toInt()} s)")
        // Into it (as with any black hole): warned first, then through into the next universe
        fun fallIn(): Double {
            gr.input.nav = Game.NAV_HOLE; runR(0.1)
            val u0 = Universe.current; val g0 = gr.galaxy
            var tt = 0.0
            while (tt < 300 && Universe.current == u0 && gr.galaxy == g0) {
                if (gr.combat.jammed) gr.combat.reset()
                if (!gr.pulsing && gr.canPulse() && gr.mode == Game.Mode.FLY) gr.input.pulse = true
                if (gr.mode == Game.Mode.FLY && !gr.pulsing) { gr.frame.look(V3(-gr.pos.x, -gr.pos.y, -gr.pos.z).norm(), gr.frame.up); gr.input.boost = true }
                gr.step(dt); tt += dt; said.addAll(gr.takeMessages())
            }
            gr.input.boost = false
            runR(5.0)
            return tt
        }
        val credits0 = gr.credits
        gr.takeEvents(); said.clear()
        val ft = fallIn()
        val ev = gr.takeEvents()
        println("through the Rift after ${ft.toInt()} s: universe ${Universe.current + 1} (${Universe.title()}), galaxy ${gr.galaxy} (${Galaxy.galaxyName}), system ${gr.sys.name}")
        check(said.any { it.startsWith("This is the Rift") } && said.any { it.startsWith("Torn through the Rift") }, "warned at the Rift, then torn through it")
        check(Universe.current == 1 && gr.galaxy == 0 && gr.mode == Game.Mode.FLY && ev.contains("crossed") && said.any { it.startsWith("Through the Rift: you're in the Ember Deep") }, "into the next universe")
        check(Galaxy.galaxyName != "Wanderer's Reach" && Galaxy.SEED != Galaxy.BASE_SEED && gr.galaxiesSeen == setOf(0) && gr.visited == setOf(gr.system) && gr.discovered.isEmpty(), "a whole new universe, the last one's finds left behind")
        check(gr.credits == credits0, "your credits come with you")
        // Saved in the new universe: it carries on there; the first save carries on back in the first
        val crossedSave = gr.save()
        val name1 = Galaxy.galaxyName; val sys1 = gr.system
        val gl = Game(FakeGpu(), { it.terrain.dispose() })
        check(gl.load(startSave) && Universe.current == 0 && Galaxy.galaxyName == "Wanderer's Reach" && Galaxy.SEED == Galaxy.BASE_SEED, "an old save loads back in the first universe (galaxy 0 there, not this one's)")
        check(gl.load(crossedSave) && Universe.current == 1 && gl.galaxy == 0 && Galaxy.galaxyName == name1 && gl.system == sys1, "the new universe is saved and loads again")
        // On through the rest (the test build's shortcut to each Rift), every one leading on
        for (u in 1 until Universe.UNIVERSES - 1) {
            gr.input.test = "fuel"; runR(0.1)
            gr.input.test = "rift"; runR(0.2)
            if (!(gr.sys.rift && Galaxy.isRift)) { check(false, "the shortcut finds universe ${u + 1}'s Rift"); break }
            gr.takeEvents()
            val tu = fallIn()
            check(Universe.current == u + 1 && gr.galaxy == 0 && gr.takeEvents().contains("crossed"), "universe ${u + 1}'s Rift leads to universe ${u + 2} (${tu.toInt()} s)")
        }
        println("at the end: universe ${Universe.current + 1} of ${Universe.UNIVERSES}, ${Universe.title()}, ${Units.ly(Universe.fromHome())} from home")
        check(Universe.toFarShore == 0 && Universe.rift == -1 && said.any { it.startsWith("You've reached the Far Shore, 1.2 quintillion light years") }, "the eighth universe is the Far Shore, 1.2 quintillion light years from home")
        // No Rift there: its black holes are ordinary wormholes again (to another of its galaxies)
        gr.input.test = "rift"; runR(0.1)
        check(said.any { it.startsWith("There's no Rift in the last universe") }, "no Rift in the last universe")
        gr.input.test = "fuel"; runR(0.1)
        gr.input.course = Galaxy.CORE; runR(0.1)
        // (from open space past the edge of the system, on the course's side, so the test is about the trip and not a
        // world or the station in the way)
        gr.pos.set(gr.courseDir()).scale(gr.scene.bodies.maxOf { it.pos.len() + it.reach } + 60_000.0)
        t = 0.0
        while (t < 300 && gr.system != Galaxy.CORE) {
            if (gr.combat.jammed) gr.combat.reset()
            gr.frame.look(gr.courseDir(), gr.frame.up)
            if (!gr.pulsing && gr.canPulse()) gr.input.pulse = true
            gr.step(dt); t += dt; said.addAll(gr.takeMessages())
        }
        if (gr.system != Galaxy.CORE) println("   far shore core trip: t=${t.toInt()} sys ${gr.system} (core ${Galaxy.CORE}) mode ${gr.mode} course ${gr.course} pulsing ${gr.pulsing} cruising ${gr.cruising} canPulse ${gr.canPulse()} left ${gr.lyText(gr.courseLeft())} fuel ${"%.2f".format(gr.shipFuel)} inAir ${gr.inAir} wanted ${gr.combat.stars} bs ${gr.combat.battleship != null}")
        check(gr.system == Galaxy.CORE && !gr.sys.rift, "the Far Shore's black hole isn't a Rift")
        gr.takeEvents()
        fallIn()
        check(Universe.current == Universe.UNIVERSES - 1 && gr.galaxy != 0 && !gr.takeEvents().contains("crossed"), "and falling in throws you into another of its galaxies")
        // A new game: back in the first universe
        gr.start()
        check(Universe.current == 0 && gr.galaxy == 0 && Galaxy.galaxyName == "Wanderer's Reach" && Galaxy.SEED == Galaxy.BASE_SEED, "a new game starts back in the first universe")
    }

    // Scanning from the cockpit, landed (you can't get out of the ship): the animals round you are logged and paid for
    run {
        val g = Game(FakeGpu(), { it.terrain.dispose() }); Universe.load(0); Galaxy.reload(0); g.start()
        fun run(sec: Double) { var t = 0.0; while (t < sec) { g.step(1.0 / 30); t += 1.0 / 30; g.takeMessages() } }
        run(1.0)
        val cr0 = g.credits; val known0 = g.foundFauna.size
        g.input.scan = true; run(0.2)
        check(g.foundFauna.size > known0 && g.credits > cr0, "a scan from the landed ship logs the animals round it (+${g.credits - cr0} cr)")
        // and tapping a creature's marker analyses it (one not yet known, if there's one in reach; otherwise a known one)
        val wb = g.near!!
        val rel = V3(g.pos.x - wb.pos.x, g.pos.y - wb.pos.y, g.pos.z - wb.pos.z)
        val cr = wb.fauna?.near?.firstOrNull { it.pos.dist(rel) < g.scanReach() }
        if (cr != null) {
            val said = ArrayList<String>()
            g.input.nav = Game.NAV_FAUNA + cr.species.index; g.step(1.0 / 30); said.addAll(g.takeMessages())
            check(said.any { it.contains(cr.species.name) }, "tapping a creature's marker from the ship analyses it (${said.joinToString()})")
        }
    }

    // Meeting up with friends: a jump to a chosen system (in this galaxy or another), arriving by its trade station
    run {
        val g = Game(FakeGpu(), { it.terrain.dispose() }); Universe.load(0); Galaxy.reload(0); g.start()
        val said = ArrayList<String>()
        fun run(sec: Double) { var t = 0.0; while (t < sec) { g.step(1.0 / 30); t += 1.0 / 30; said.addAll(g.takeMessages()) } }
        run(1.0)
        val here = g.system
        val there = Galaxy.inReach(here, 200f).first { it != here && it != Galaxy.CORE }
        g.input.meetTo = intArrayOf(Universe.current, g.galaxy, there); run(0.2)
        check(g.mode == Game.Mode.LANDED && g.system == here && said.any { it.contains("Take off") }, "landed, going to a meeting point asks you to take off first")
        g.input.takeOff = true; run(3.0)
        g.input.test = "space"; run(0.5)
        said.clear()
        g.input.meetTo = intArrayOf(Universe.current, g.galaxy, there); run(7.0)
        val toStation = g.pos.dist(g.scene.stationPos)
        println("meeting point: now in ${g.sys.name} (${g.system}, wanted $there), ${toStation.toInt()} m from the station, mode ${g.mode}; ${said.joinToString(" | ")}")
        check(g.system == there && g.mode == Game.Mode.FLY && toStation in 1200.0..2000.0, "a meeting point in this galaxy: there, by its trade station")
        // another galaxy
        val g0 = g.galaxy
        val og = (g0 + 5) % Universe.COUNT
        said.clear()
        g.input.meetTo = intArrayOf(Universe.current, og, 3); run(7.0)
        println("meeting point in another galaxy: now galaxy ${g.galaxy} (${Galaxy.galaxyName}), system ${g.system} ${g.sys.name}, ${g.pos.dist(g.scene.stationPos).toInt()} m from its station; ${said.joinToString(" | ")}")
        check(g.galaxy == og && g.system == 3 && g.mode == Game.Mode.FLY && g.pos.dist(g.scene.stationPos) < 2000.0, "a meeting point in another galaxy: there too")
        // another universe: refused
        said.clear()
        g.input.meetTo = intArrayOf((Universe.current + 1) % Universe.UNIVERSES, 0, 0); run(0.2)
        check(g.galaxy == og && said.any { it.contains("another universe") }, "a meeting point in another universe is refused")
        Universe.load(0); Galaxy.reload(0)
    }
    // Places to find on worlds: supply pods, abandoned outposts, crashed ships and ancient monoliths, used on foot
    run {
        val g = Game(FakeGpu(), { it.terrain.dispose() }); Universe.load(0); Galaxy.reload(0); g.start()
        val said = ArrayList<String>()
        fun run(sec: Double) { var t = 0.0; while (t < sec) { g.step(1.0 / 30); t += 1.0 / 30; said.addAll(g.takeMessages()) } }
        run(1.0)
        val b = g.near!!
        val list = g.placesNow().toList()
        val here = V3(g.pos.x - b.pos.x, g.pos.y - b.pos.y, g.pos.z - b.pos.z)
        println("places round the start on ${b.spec.name}: ${list.size}: " + list.take(6).joinToString { "${it.name} ${it.local.dist(here).toInt()} m" })
        check(list.size in 2..40, "there are places to find round where you start (${list.size})")
        var grounded = true
        for (pl in list) {
            val u = V3(pl.local.x, pl.local.y, pl.local.z).norm()
            val h = b.world.height(u.x, u.y, u.z, 1.2f)
            val r = pl.local.len() - b.R
            if (r > h + 0.01 || r < h - Places.STEEP[pl.kind] - 0.01 || (b.world.hasSea && h < b.world.sea)) grounded = false
            if (pl.local.dist(here) > Places.SHOW + 1.0) grounded = false
        }
        check(grounded, "every place stands on dry ground near you, never floating")
        val again = ArrayList<Place>(); Places.near(b, here, again)
        check(again.map { it.key } == list.map { it.key }, "the same places every time")
        // Marking one: its marker stays (tap it again to clear)
        said.clear(); g.input.nav = Game.NAV_PLACE + 0; run(0.1)
        check(g.trackedIndex() == 0 && said.any { it.startsWith("Marked") }, "tapping a place's marker marks it (${said.joinToString()})")
        g.input.nav = Game.NAV_PLACE + 0; run(0.1)
        check(g.trackedIndex() == -1, "tapping it again clears the mark")
        // Out on foot: walk up to one of each kind and use it
        g.input.exit = true; run(0.3)
        check(g.mode == Game.Mode.WALK, "out on foot to explore")
        val probe = ArrayList<Place>()
        val cr0 = g.credits
        for (kind in 0 until 4) {
            // the nearest of this kind: round here, or farther over this world
            var target: Place? = g.places.firstOrNull { it.kind == kind && !g.placeUsed(it) }
            var k = 0
            while (target == null && k < 60) {
                val a = k * 0.37; val rr = 3000.0 * (1 + k / 6)
                val t1 = V3().cross(V3(here.x, here.y, here.z).norm(), V3(0.0, 1.0, 0.0)).norm()
                val t2 = V3().cross(V3(here.x, here.y, here.z).norm(), t1)
                val p = V3(here.x, here.y, here.z).add(t1, kotlin.math.cos(a) * rr).add(t2, kotlin.math.sin(a) * rr).norm().scale(b.R)
                Places.near(b, p, probe)
                target = probe.firstOrNull { it.kind == kind }
                k++
            }
            if (target == null) { check(false, "a ${Places.NAMES[kind]} somewhere on ${b.spec.name}"); continue }
            // Stand beside it
            val at = V3(b.pos.x + target.local.x, b.pos.y + target.local.y, b.pos.z + target.local.z).add(target.fwd, Places.REACH[kind] * 0.5).add(target.up, 2.0)
            g.walkPos.set(at); run(0.4); g.placesNow(); run(0.1)
            val act = g.placeAction()
            check(act == Places.ACTION[kind], "beside a ${Places.NAMES[kind].lowercase()}, its button shows (\"${act.replace('\n', ' ')}\")")
            val suit0 = g.suitLevel; val jet0 = g.jetLevel; val c0 = g.credits; val cargo0 = g.cargoUsed
            said.clear(); g.input.usePlace = true; run(0.1)
            println("  used ${Places.NAMES[kind]}: ${said.joinToString(" | ")}")
            when (kind) {
                Places.POD -> check(g.suitLevel == suit0 + 1 && g.suitLast() > 1.3, "a supply pod upgrades your suit (level ${g.suitLevel})")
                Places.OUTPOST -> check(g.credits > c0 && said.any { it.contains("map") }, "an outpost's terminal pays and charts the places round it")
                Places.WRECK -> check(g.cargoUsed > cargo0 || g.credits > c0 + 100, "a wreck gives salvage")
                Places.MONOLITH -> check(g.jetLevel == jet0 + 1 && g.jetLast() > 1.3, "a monolith upgrades your jetpack (level ${g.jetLevel})")
            }
            check(g.placeAction() == "" && g.placeUsed(target), "once used, it's spent")
            g.input.usePlace = true; run(0.1)
            check(g.suitLevel <= suit0 + 1 && g.jetLevel <= jet0 + 1, "using it again gives nothing more")
        }
        check(g.credits > cr0, "places paid out (+${g.credits - cr0} cr)")
        // The jetpack lasts longer with its upgrade
        if (g.jetLevel > 0) {
            run(3.0); val f0 = g.fuel; g.input.jet = true; run(1.0); g.input.jet = false
            val used = f0 - g.fuel
            check(kotlin.math.abs(used - 1.0 / (4.5 * g.jetLast())) < 0.04, "the jetpack burns slower once upgraded (${"%.3f".format(used)} a second)")
        }
        // Kept in the save
        val text = g.save()
        val g2 = Game(FakeGpu(), { it.terrain.dispose() })
        check(g2.load(text), "the save with places loads")
        repeat(3) { g2.step(1.0 / 30) }
        g2.placesNow()
        check(g2.suitLevel == g.suitLevel && g2.jetLevel == g.jetLevel, "suit and jetpack upgrades are kept (${g2.suitLevel}, ${g2.jetLevel})")
        val usedNow = g.places.count { g.placeUsed(it) }
        check(usedNow == 0 || g2.places.count { g2.placeUsed(it) } == usedNow, "used places stay used after loading")
        // A new game starts without them
        g2.start(); run(0.1)
        check(g2.suitLevel == 0 && g2.jetLevel == 0, "a new game starts with no upgrades")
        Universe.load(0); Galaxy.reload(0)
    }
    // Places across many worlds: all four kinds turn up, spread fairly
    run {
        Universe.load(0); Galaxy.reload(0)
        val kinds = IntArray(4); var spots = 0; var none = 0
        val out = ArrayList<Place>()
        for (si in intArrayOf(5, 40, 300, 777, 1500)) {
            for (spec in Galaxy.system(si).planets) {
                val b = Body(spec, FakeGpu())
                for (k in 0 until 4) {
                    val d = V3(kotlin.math.cos(k * 1.7) , 0.4 * k - 0.6, kotlin.math.sin(k * 1.7)).norm()
                    Places.near(b, V3(d.x, d.y, d.z).scale(b.world.groundRadius(d.x, d.y, d.z)), out)
                    spots++; if (out.isEmpty()) none++
                    for (p in out) kinds[p.kind]++
                }
            }
        }
        println("places over $spots spots: ${kinds.toList()} (pod, outpost, wreck, monolith), $none spots with none in reach")
        check(kinds.all { it > 20 }, "all four kinds of place turn up")
        check(none < spots / 4, "most spots have something to find in reach")
    }
    // Every galaxy is a spiral (or, for a few real dwarfs, a round one), each shaped its own way, and its stars hug its arms.
    run {
        Universe.load(0)
        val first = Galaxy.Data(0)
        val again = Galaxy.Data(0)
        check(first.arms == 4 && first.count == again.count, "the home galaxy keeps its four-arm layout")
        /** Mean angle from each outer disk star to its nearest arm, against what a shapeless disk would give (1.0). */
        fun armHug(d: Galaxy.Data): Double {
            val l = d.look
            var total = 0.0; var n = 0
            val inner = maxOf(360.0, l.bar + 120.0) * d.size
            for (i in 0 until d.count - 1) {
                val radius = kotlin.math.hypot(d.x[i].toDouble(), d.z[i].toDouble())
                if (radius < inner) continue
                val angle = kotlin.math.atan2(d.z[i], d.x[i]).toDouble()
                var best = 9.0
                for (j in 0 until d.arms) {
                    var off = (angle - l.wound(j, (radius / d.size).toFloat())) % (2 * kotlin.math.PI)
                    if (off > kotlin.math.PI) off -= 2 * kotlin.math.PI
                    if (off < -kotlin.math.PI) off += 2 * kotlin.math.PI
                    best = minOf(best, kotlin.math.abs(off))
                }
                total += best; n++
            }
            return if (n > 500) total / n / (kotlin.math.PI / (2 * d.arms)) else 9.0
        }
        var samples = 0
        var verticalTotal = 0.0
        for (i in 100 until first.count - 1) {
            val radius = kotlin.math.hypot(first.x[i].toDouble(), first.z[i].toDouble())
            if (radius < 360.0) continue
            verticalTotal += kotlin.math.abs(first.y[i].toDouble())
            samples++
            if (i % 997 == 0) {
                check(first.x[i] == again.x[i] && first.y[i] == again.y[i] && first.z[i] == again.z[i],
                    "galaxy star positions are deterministic")
            }
        }
        val meanHeight = if (samples > 0) verticalTotal / samples else 99.0
        val homeHug = armHug(first)
        println("galaxy layout: $samples disk stars, arm hug ${"%.2f".format(homeHug)} (1 = shapeless), mean height ${"%.1f".format(meanHeight)} ly")
        check(samples > 5000 && homeHug < 0.7, "the home galaxy has defined spiral arms")
        check(meanHeight < 20.0, "the home galaxy forms a thin stellar disk")
        check(first.look.bar > 0f, "the Milky Way has its bar")
        // Generated galaxies, in this universe and the next: all spirals with clear arms, and no two alike
        var worst = 0.0; var barred = 0; var made = 0
        var pitchLo = 9f; var pitchHi = 0f
        val seen = HashSet<String>()
        for (u in 0..1) {
            Universe.load(u)
            for (g in 30 until 54) {
                val d = Galaxy.Data(g)
                if (RealSky.fact(g) != null) continue
                made++
                check(d.arms in 2..6, "a generated galaxy is a spiral (galaxy $g of universe $u has ${d.arms} arms)")
                worst = maxOf(worst, armHug(d))
                if (d.look.bar > 0f) barred++
                pitchLo = minOf(pitchLo, d.look.pitch); pitchHi = maxOf(pitchHi, d.look.pitch)
                seen.add("${d.arms}/${"%.3f".format(d.look.pitch)}/${d.look.bar.toInt()}")
                // The universe map draws the same shape the galaxy really has
                val l = Universe.look(g)
                check(l.arms == d.arms && l.pitch == d.look.pitch && l.bar == d.look.bar && l.phase.contentEquals(d.look.phase),
                    "the universe map's picture of galaxy $g matches its stars")
            }
        }
        println("generated galaxies: $made, worst arm hug ${"%.2f".format(worst)}, barred $barred, pitch ${"%.2f".format(pitchLo)}..${"%.2f".format(pitchHi)}")
        check(worst < 0.8, "every generated galaxy has clear arms")
        check(seen.size == made, "no two generated galaxies are shaped alike")
        check(barred in (made / 5)..(made * 7 / 10), "some galaxies are barred and some aren't")
        check(pitchHi - pitchLo > 0.15f, "arms wind tightly in some galaxies and open wide in others")
        // A star's kind never depends on its galaxy's shape: laying a star always takes the same draws
        run {
            val a = Rng(77); val b = Rng(77); val at = FloatArray(3)
            var same = true
            val other = Galaxy.Look.of(12345L, 6)
            repeat(3000) { Galaxy.lay(Galaxy.HOME_LOOK, 1f, a, at); Galaxy.lay(other, 1.4f, b, at); if (a.f() != b.f()) same = false }
            check(same, "a star's kind is drawn the same whatever its galaxy's shape")
        }
        // Its picture on the universe map: lit, and the same every time
        Universe.load(0)
        val p1 = GalaxyArt.picture(Universe.look(44), 44L)
        val p2 = GalaxyArt.picture(Universe.look(44), 44L)
        val lit = p1.count { (it ushr 24) > 40 }
        check(p1.contentEquals(p2) && lit in 600..5000, "a galaxy's picture is drawn, the same each time ($lit lit pixels)")
        Universe.load(0); Galaxy.reload(0)
    }

    println(if (problems == 0) "ALL GOOD" else "PROBLEMS: $problems")
    println("systems in reach of home: ${Galaxy.inReach(Galaxy.home).size}")
}
