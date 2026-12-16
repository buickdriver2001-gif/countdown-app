package com.wanderstar.app

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** What the player's thumbs are doing, written by the screen (UI thread) and read by the game (drawing thread). */
class Input {
    /** The LOCK button was tapped. */
    @Volatile var lockBtn = false
    /** The SCAN button was tapped (on foot). */
    @Volatile var scan = false
    /** Call a fuel cab; top up the ship's tank from crystals you carry (landed). */
    @Volatile var cab = false
    @Volatile var refuel = false
    /** SUPER PULSE: line up on the course and cross to another star (or galaxy). */
    @Volatile var superPulse = false
    /** The test build's shortcuts (see [Game.testCommand]); null when there's none. */
    @Volatile var test: String? = null
    @Volatile var mx = 0f            // left stick, -1..1 (right +)
    @Volatile var my = 0f            // left stick, -1..1 (up +)
    @Volatile var boost = false
    @Volatile var brake = false
    @Volatile var jet = false
    private var lookX = 0f
    private var lookY = 0f
    @Volatile var looking = false    // a finger is dragging the view

    @Synchronized fun addLook(dx: Float, dy: Float) { lookX += dx; lookY += dy }
    @Synchronized fun takeLook(out: FloatArray) { out[0] = lookX; out[1] = lookY; lookX = 0f; lookY = 0f }

    // One-off actions: set by a button, done (and cleared) by the game
    @Volatile var pulse = false
    @Volatile var land = false
    @Volatile var takeOff = false
    @Volatile var exit = false
    @Volatile var board = false
    @Volatile var warpTo = -1
    /** Go to the room's meeting point: universe, galaxy, system (null: no request). */
    @Volatile var meetTo: IntArray? = null
    /** Held: the terrain tool fires. */
    @Volatile var fire = false
    /** The terrain tool switches between digging and building. */
    @Volatile var swap = false
    /** Use the place you're standing at (open the pod, use the terminal, salvage the wreck, touch the stone). */
    @Volatile var usePlace = false
    /** A ship chosen in the hangar (-1: none). */
    @Volatile var ship = -1
    /** A target picked by tapping its marker (a planet's index, [Game.NAV_STATION]; -2 none), a pirate to lock (its index), a missile. */
    @Volatile var nav = -1
    @Volatile var lockPick = -1
    @Volatile var missile = false
    /** Settings: how sharply the ship turns (1 normal), whether a lock steers after the pirate, whether the pulse drive steers to the target. */
    @Volatile var steer = 1f
    @Volatile var autoChase = true
    @Volatile var autoPilot = true
    /** The camera when flying: free look (it stays where you drag it) rather than the chase camera (it swings back behind). */
    @Volatile var freeLook = false
    /** A star system to fly to (set from the map; -2 clears the course). */
    @Volatile var course = -1
    /** Dock at the station / leave it. Dock the corvette, launch the small ship, or call the corvette here. */
    @Volatile var dock = false
    @Volatile var undock = false
    @Volatile var cvDock = false
    @Volatile var cvLaunch = false
    @Volatile var cvCall = false
}

/** A crystal deposit on the ground (planet-relative), mined with the terrain tool. */
class Deposit(val key: Long, val local: V3, val up: V3, val fwd: V3, val res: Int, val size: Float, val amount: Int) {
    var mined = 0f
}

/** What the station's screens show: a snapshot taken under the game's lock. */
class Shop(
    val sys: Int, val credits: Int, val cargo: IntArray, val capacity: Int, val docked: Boolean,
    val offers: List<Trade.Mission>, val missions: List<Trade.Mission>, val owned: BooleanArray, val design: Int, val rangeLevel: Int,
)

/** One row in the discoveries log: a heading, where it was found, and a plain description. */
class DiscoveryCard(val group: String, val title: String, val body: String, val here: Boolean)

/** What the trade screen says, in plain language. */
class TradeMenu(
    val partner: String,
    val metres: Int,
    val myCredits: Int,
    val theirCredits: Int,
    val mine: List<Pair<Int, Int>>,
    val theirs: List<Pair<Int, Int>>,
    val selling: String,
    val buying: String,
    val buyPrice: Int,
    val canBuy: Boolean,
)

/**
 * The game: flying the ship through a system and down onto its planets, landing, walking, taking off, the
 * pulse drive between planets and the hyperdrive between stars. Runs on the drawing thread, one step a frame.
 */
class Game(private val gpu: Terrain.Gpu, private val release: (Body) -> Unit, val input: Input = Input()) {
    enum class Mode { FLY, LANDING, LANDED, TAKEOFF, WALK, WARP, DOCKED }

    val scene = Scene()
    @Volatile var mode = Mode.LANDED; private set
    var system = -1; private set
    val sys get() = scene.system!!

    // The ship
    val pos = V3()
    val vel = V3()
    val frame = Frame()
    var speed = 0.0; private set
    var pulsing = false; private set
    /** The pulse began away from the station (so heading for it docks; leaving it doesn't). */
    private var pulseFar = false
    private var pulseAmt = 0.0
    private var heat = 0.0
    private var gear = 1.0

    // The walker
    val walkPos = V3()
    private val walkFwd = V3(0.0, 0.0, 1.0)
    private var walkPitch = 0.0
    private var walkVv = 0.0
    var fuel = 1.0; private set
    private var onGround = true

    // Camera
    private val camOff = V3()        // chase camera's offset from the ship, in the ship's own axes (right, up, fwd)
    /** The way the camera faces, easing after the ship's nose (so the sight swings out in a turn and catches up). */
    private val lagFwd = V3(0.0, 0.0, 1.0)
    private val lagUp = V3(0.0, 1.0, 0.0)
    private val lag = Frame()
    private var orbitYaw = 0.0
    private var orbitPitch = 0.0
    private var shake = 0.0

    // Moves between modes
    private var t = 0.0
    private val from = V3(); private val to = V3()
    private val fromFrame = Frame(); private val toFrame = Frame()
    private var warpTarget = -1
    private var warpFrom = -1
    /** A line about a wormhole that moved, shown with the arrival message. */
    private var highwayNote: String? = null
    private var warpLoaded = false
    /** This jump is to the room's meeting point: in this galaxy, arriving by the station. */
    private var meeting = false
    private var meetGalaxy = 0
    /** The newest meeting point heard of (so a new one is announced once). */
    private var meetHeard = 0L
    private var warpBoom = false

    /** Planets entered so far ("system:planet"), and star systems been to. */
    /** The galaxy you're in, the ones you've been to, and your progress in the others (their part of the save). */
    var galaxy = 0; private set
    val galaxiesSeen = HashSet<Int>().also { it.add(0) }
    private val elsewhere = HashMap<Int, String>()
    val discovered = HashSet<String>()
    val visited = HashSet<Int>()
    /** A copy of [visited] that other threads may read. */
    @Volatile var visitedCopy: Set<Int> = emptySet(); private set
    /** Short messages for the screen (taken by the HUD). */
    private val messages = ArrayList<String>()
    @Synchronized fun say(m: String) { messages.add(m) }
    private var roomNames = ""

    /** Tells the other pilots where this ship is, and mentions it when someone joins or leaves. */
    private fun shareRoom() {
        if (system < 0) return
        val walking = mode == Mode.WALK
        val p = if (walking) walkPos else pos
        val hold = synchronized(lock) { cargo.copyOf() }
        Room.share(Universe.current, galaxy, system, p.x, p.y, p.z,
            frame.fwd.x, frame.fwd.y, frame.fwd.z, frame.up.x, frame.up.y, frame.up.z,
            design, aboard, walking && !eva, course, cruise, galaxyCourse, credits, hold)
        if (!Room.linked) { roomNames = ""; return }
        // A new meeting point from someone else: said once
        Room.meeting()?.let { m ->
            if (m.heard > meetHeard) {
                meetHeard = m.heard
                if (m.by != "You") say("${m.by} set a meeting point: ${m.name}. Open Play together and tap Go to the meeting point")
            }
        }
        val n = Room.pilotNames()
        if (n == roomNames) return
        val prev = roomNames.split('\n').filter { it.isNotEmpty() }.toSet()
        val next = n.split('\n').filter { it.isNotEmpty() }.toSet()
        for (a in next - prev) say("$a is with you. Open the map: they move on it as they fly")
        for (a in prev - next) say("$a left")
        roomNames = n
    }
    @Synchronized fun takeMessages(): List<String> { val l = ArrayList(messages); messages.clear(); return l }
    /** Things that happened this frame, for sounds and a buzz ("land", "scrape", "jump"). */
    private val events = ArrayList<String>()
    @Synchronized private fun event(e: String) { events.add(e) }
    @Synchronized fun takeEvents(): List<String> { val l = ArrayList(events); events.clear(); return l }
    private val tipsShown = HashSet<String>()
    private var scrapeT = 0.0
    private var spaceT = 0.0
    /** A hint, the first time it applies. */
    private fun tip(id: String, text: String) { if (tipsShown.add(id)) say(TIP + text) }

    /** The body nearest (by its own size), and how high above its ground the ship (or walker) is. */
    var near: Body? = null; private set
    var altitude = 1e9; private set
    var inAir = false; private set

    private val look = FloatArray(2)

    /** The ship being flown (one of [ShipModel.DESIGNS]). */
    @Volatile var design = 0; private set
    private val ship get() = ShipModel.DESIGNS[design]

    /** Ground changed with the terrain tool, per planet ("system:planet"), most recently changed last. */
    val terraform = LinkedHashMap<String, Edits>()
    /** The terrain tool builds (true) or digs (false). */
    @Volatile var toolBuild = false; private set
    private var toolT = 0.0
    private var toolSaidT = -10.0
    private var editsText = ""
    private var editsSig = -1L

    // ---- Trade, cargo and missions (shared with the station's screens: always under [lock]) ----
    private val lock = Any()
    private var creditsN = 250
    private val cargo = IntArray(Trade.RES.size)
    private val owned = BooleanArray(ShipModel.DESIGNS.size).also { it[0] = true }
    private var rangeLevel = 0
    private val missions = ArrayList<Trade.Mission>()
    /** Goes up as jobs are taken or done, so stations offer new ones. */
    private var round = 0
    /** Crystal deposits already mined, per planet ("system:planet"). */
    private val mined = LinkedHashMap<String, HashSet<Long>>()
    /** Places used (pods opened, terminals read, wrecks salvaged, stones touched) and places an outpost's map charted, per planet. */
    private val usedPlaces = LinkedHashMap<String, HashSet<Long>>()
    private val chartedPlaces = LinkedHashMap<String, HashSet<Long>>()
    /** Your suit's upgrades (from supply pods) and your jetpack's (from monoliths). */
    var suitLevel = 0; private set
    var jetLevel = 0; private set

    val credits get() = synchronized(lock) { creditsN }
    val capacity get() = Trade.CARGO[design]
    val cargoUsed get() = synchronized(lock) { cargo.sum() }
    /** How far the hyperdrive reaches (light years). */
    val jumpRange get() = Trade.RANGE[rangeLevel]

    /** Deposits near the walker (refreshed as they go). */
    val deposits = ArrayList<Deposit>()
    private var depBody: Body? = null
    private val depAt = V3()
    private var dugRes = -1
    private var dugCount = 0
    private var dugSaidT = 0.0
    private var dockT = 0.0
    private var dockDur = 2.5
    /** Dying: seconds into it (-1 when not), how (0: your ship destroyed, 1: blacked out on foot), where, and the view. */
    private var deathT = -1.0
    private var deathKind = 0
    private val deathAt = V3()
    private val deathFrame = Frame()
    private var deathAng = 0.0
    private var deathR = 30.0
    val dying get() = deathT >= 0
    /** The death screen: how far it's come in (0..1), its title, and the line under it. */
    val deathShown: Float get() = if (deathT < 0) 0f else smooth(deathT / 1.1).toFloat()
    val deathTitle get() = if (deathKind == 0) "SHIP DESTROYED" else "BLACKED OUT"
    val deathLine get() = if (deathKind == 0) "The pirates took everything in your hold" else "Half of what you carried is lost"
    /** Going into the hangar once docked: 0..0.5 on into the bay as the screen goes dark, 0.5..1 inside as it lightens. */
    private var hangarT = 0.0
    /** Leaving the hangar: 0..1 as the screen goes dark (from as dark as it already was), -1 when not. */
    private var leaveT = -1.0
    private var leaveFrom = 0.0
    /** Fading back in after undocking (1 .. 0). */
    private var curtainOut = 0.0
    /** Where the camera's drifted to round the ship in the hangar. */
    private var hangarAng = 0.0
    private val dockFrom = V3()
    private val dockFwd = V3()
    /** Your corvette: where it's parked, which system, and whether its helm is yours. cvDockT is 0..1 while the small ship eases into the bay. */
    private var aboard = false
    private var cvSys = -1
    private var cvDockT = -1.0
    /** Seconds since CALL, or -1 when it is not on its way. It drops out, then closes in. */
    private var cvCallT = -1.0
    private var cvDropped = false
    /** Already in this system: it flies over from where it is, instead of vanishing and jumping back in. */
    private var cvLocal = false
    private var cvLocalTime = 40.0
    private val cvRecall = V3()
    private val cvInFrom = V3()
    private val cvPos = V3()
    private val cvFrame = Frame()
    private val cvFrom = V3()
    /** Out of the ship in space. The line runs from [tetherAt] and stops at [TETHER] metres. */
    private var eva = false
    private val tetherAt = V3()
    val spacewalking get() = eva
    fun tetherMetres(): Double = if (eva) walkPos.dist(tetherAt) else 0.0

    /** Inside a wormhole. The tunnel is flown here; the next system loads part-way along. */
    private var inTube = false
    private var tubeU = 0.0
    private var tubeFrom = -1
    private var tubeTo = -1
    private var tubeLoaded = false
    private val tubeFwd = V3(0.0, 0.0, 1.0)
    /** The mystery scan: done once, and the system it pinned in this galaxy. */
    private var mysteryDone = false
    private var mystery = -1
    private var mysteryGalaxy = -1
    /** This galaxy's hunt for the creature is finished. [leviHint] is the system we already told you about. */
    private var leviFound = false
    private var leviHint = -1
    /** The leviathan swims around its anchor. */
    private val leviPos = V3()
    private val leviFrame = Frame()
    private var leviAng = 0.0
    private var leviBeamT = 0.0
    /** A sale waiting on the other pilot, and the sale they are offering us. */
    private var offerRes = -1
    private var offerPrice = 0
    private var offerSeq = 0L
    private var offerAt = 0L
    private var theirFrom = ""
    private var theirRes = -1
    private var theirQty = 0
    private var theirPrice = 0
    private var theirSeq = 0L
    private var gaveRes = -1
    private var gaveQty = 0

    /** The scanner button is gone. The hunt is a mission now. */
    fun showMysteryScan() = false

    /** The other pilot close enough to trade with, if any. */
    fun tradePartner(): Room.Pilot? {
        if (!Room.linked || inTube) return null
        val p0 = if (mode == Mode.WALK) walkPos else pos
        var best: Room.Pilot? = null
        var bestD = 900.0
        for (p in Room.pilots()) {
            if (p.universe != Universe.current || p.galaxy != galaxy || p.system != system) continue
            val d = p0.dist(V3(p.x, p.y, p.z))
            if (d < bestD) { bestD = d; best = p }
        }
        return best
    }

    // ---- Setting up ----

    /** Goes to system [index] (leaving the one before), building its planets. */
    fun enter(index: Int) {
        for (b in scene.bodies) release(b)
        scene.bodies.clear()
        system = index
        riftWarned = false
        if (cvCallT >= 0) { cvCallT = -1.0; cvDropped = false; cvLocal = false; say("The battleship turned back") }
        visited.add(index)
        visitedCopy = HashSet(visited)
        val s = Galaxy.system(index)
        scene.system = s
        for (p in s.planets) scene.bodies.add(Body(p, gpu))
        for (b in scene.bodies) b.world.edits = terraform[editKey(b)]
        near = null
        nav = -1
        // The system's trade station: a little way in from where ships arrive, off to one side
        val (pick, d) = arrivalPoint()
        val a = V3(pick.pos.x, pick.pos.y, pick.pos.z).add(d, pick.R * 4.5 + 9000)
        val toP = V3(pick.pos.x - a.x, pick.pos.y - a.y, pick.pos.z - a.z).norm()
        val side = V3().cross(toP, V3(0.2, 1.0, 0.1).norm()).norm()
        scene.stationPos.set(a).add(toP, 2600.0).add(side, 650.0)
        scene.stationFwd.set(a.x - scene.stationPos.x, a.y - scene.stationPos.y, a.z - scene.stationPos.z).norm()
        scene.stationUp.set(V3().cross(scene.stationFwd, side).norm())
        scene.stationName = Trade.stationName(s.index)
        // (its design: the same for this system every time)
        scene.stationKind = ShipModel.stationKind(s)
        if (aboard) cvSys = index else if (cvSys < 0) parkCorvette()
        if (aimSystem == index && aimNav >= 0) {
            nav = aimNav
            val aimed = navName()
            aimSystem = -1; aimNav = -1
            if (aimed.isNotEmpty()) say("On course for $aimed: engage PULSE and the ship flies you there")
        }
        deposits.clear(); depBody = null
        scene.deposits = deposits
        Leviathans.pinned = if (mysteryGalaxy == galaxy) mystery else -1
    }

    /** The planet ships arrive at in this system, and which way from it they come in. */
    private fun arrivalPoint(): Pair<Body, V3> {
        val pick = scene.bodies.filter { !it.spec.moon }.maxByOrNull {
            when (it.spec.kind) { Kind.LUSH -> 5; Kind.OCEAN -> 4; Kind.MARSH -> 4; Kind.EXOTIC -> 4; Kind.FUNGAL -> 3; Kind.FROZEN -> 3; Kind.GLACIAL -> 3; Kind.DESERT -> 3; Kind.TOXIC -> 2; Kind.VOLCANIC -> 2; Kind.SCORCHED -> 2; else -> 1 } +
                (if (it.spec.rings) 2 else 0)
        } ?: scene.bodies.first()
        // Off to the day side, a good way out
        val sideways = V3().cross(pick.sunDir, V3(0.2, 1.0, 0.1).norm()).norm()
        val d = V3(pick.sunDir.x * 0.75 + sideways.x * 0.66, pick.sunDir.y * 0.75 + sideways.y * 0.66, pick.sunDir.z * 0.75 + sideways.z * 0.66).norm()
        return Pair(pick, d)
    }

    private fun editKey(b: Body) = "$system:${b.spec.index}"

    /** A new game: on the home system's lush world, landed near the sea in the late afternoon. */
    fun start() {
        combat.reset(); kills = 0
        // (back in the first universe)
        if (Universe.current != 0) { Universe.load(0); Galaxy.reload(0) } else Galaxy.load(0)
        galaxy = 0; elsewhere.clear(); galaxiesSeen.clear(); galaxiesSeen.add(0)
        crossing = false; wormhole = false
        discovered.clear(); visited.clear(); foundFauna.clear(); foundFlora.clear()
        terraform.clear()
        course = -1; galaxyCourse = -1; cruise = 0.0; cruising = false
        hazard = 1.0; life = 1.0; health = 1.0; launchFuel = 1.0; shipFuel = 1.0; cvFuel = 1.0; warned = 0
        cab = null; scene.cab = null; dryWarned = false
        hangarT = 0.0; leaveT = -1.0; curtainOut = 0.0; scene.hangar = false; scene.curtain = 0f
        aboard = false; cvSys = -1; cvDockT = -1.0; cvCallT = -1.0; cvDropped = false; cvLocal = false
        eva = false
        deathT = -1.0; scene.death = 0f
        inTube = false
        Highways.clearPin()
        mysteryDone = false; mystery = -1; mysteryGalaxy = -1
        leviFound = false; leviHint = -1
        Leviathans.pinned = -1
        clearTrade()
        synchronized(lock) {
            creditsN = 250; cargo.fill(0); owned.fill(false); owned[0] = true; rangeLevel = 0; round = 0
            if (BuildConfig.TESTER) for (i in owned.indices) owned[i] = true
            missions.clear(); mined.clear()
        }
        usedPlaces.clear(); chartedPlaces.clear(); trackedPlace = -1L; suitLevel = 0; jetLevel = 0
        placesBody = null; scene.placesUsed = emptySet()
        design = 0
        enter(Galaxy.home)
        Highways.pin(system)
        say("A violet wormhole is in this system. Fly into the mouth. Go through it and more can appear in other systems. Most systems have none.")
        val b = scene.bodies.firstOrNull { it.spec.kind == Kind.LUSH && !it.spec.moon } ?: scene.bodies.first()
        val spot = findSpot(b, 72.0)
        landAt(b, spot)
        mode = Mode.LANDED
        orbitYaw = 2.4; orbitPitch = 0.25
        discover(b)
        tip("start", "GET OUT to explore on foot, or TAKE OFF to fly. Your first job is to find the mysterious space creature.")
        ensureHunt()
    }

    /** A place on dry, fairly level ground with the sun about [sunAngle] degrees from overhead (golden light). */
    fun findSpot(b: Body, sunAngle: Double): V3 {
        val sun = b.sunDir
        val ax = V3().cross(sun, V3(0.3, 1.0, 0.2).norm()).norm()
        var best = V3(sun.x, sun.y, sun.z); var bestScore = -1e18
        val r = Rng(b.spec.seed + 99)
        for (k in 0 until 600) {
            val a = Math.toRadians(sunAngle + (r.f() - 0.5) * 16.0)
            // Turn the sun's direction by about [sunAngle] round a random axis square to it
            val spin = r.d() * 2 * PI
            val axis = rotateAbout(ax, sun, spin)
            val d = rotateAbout(sun, axis, a).norm()
            val h = b.world.height(d.x, d.y, d.z, 2f)
            if (b.world.hasSea && h < b.world.sea + 3f) continue
            // Level ground a little above the sea is best
            val e = 6.0
            val side1 = V3().cross(d, axis).norm()
            val h1 = b.world.height(d.x + side1.x * e / b.R, d.y + side1.y * e / b.R, d.z + side1.z * e / b.R, 2f)
            val h2 = b.world.height(d.x + axis.x * e / b.R, d.y + axis.y * e / b.R, d.z + axis.z * e / b.R, 2f)
            val slope = (abs(h1 - h) + abs(h2 - h)) / e
            val score = -slope * 200.0 - abs(h - b.world.sea - 30.0) * (if (b.world.hasSea) 1.0 else 0.0)
            if (score > bestScore) { bestScore = score; best = d }
        }
        return best
    }

    private fun rotateAbout(v: V3, ax: V3, a: Double): V3 {
        val c = cos(a); val s = sin(a); val d = v.dot(ax)
        val cx = V3().cross(ax, v)
        return V3(v.x * c + cx.x * s + ax.x * d * (1 - c), v.y * c + cx.y * s + ax.y * d * (1 - c), v.z * c + cx.z * s + ax.z * d * (1 - c))
    }

    /** Puts the ship down on its legs at direction [d] from [b]'s centre, facing along the ground. */
    private fun landAt(b: Body, d: V3) {
        val up = groundNormal(b, d)
        val g = b.world.groundRadius(d.x, d.y, d.z, 1.2f)
        pos.set(b.pos).add(d, g + LEG + 0.05)
        // Face across the slope with the sun to one side
        val f = V3().cross(up, b.sunDir).norm()
        if (f.len() < 0.5) f.set(V3().cross(up, V3(0.0, 1.0, 0.0)).norm())
        frame.look(f, up)
        vel.set(0.0, 0.0, 0.0); speed = 0.0; gear = 1.0
        near = b
    }

    /** The ground's slope round point [d] on [b]: a normal blended toward straight up. */
    private fun groundNormal(b: Body, d: V3): V3 {
        val ax = V3().cross(d, if (abs(d.y) < 0.9) V3(0.0, 1.0, 0.0) else V3(1.0, 0.0, 0.0)).norm()
        val ay = V3().cross(ax, d).norm()
        val e = 3.0 / b.R
        fun p(u: Double, v: Double): V3 {
            val q = V3(d.x + ax.x * u + ay.x * v, d.y + ax.y * u + ay.y * v, d.z + ax.z * u + ay.z * v).norm()
            return q.scale(b.world.groundRadius(q.x, q.y, q.z, 1.5f))
        }
        val a = p(-e, 0.0); val bb = p(e, 0.0); val c = p(0.0, -e); val dd = p(0.0, e)
        val n = V3().cross(bb - a, dd - c).norm()
        if (n.dot(d) < 0) n.scale(-1.0)
        return V3(n.x * 0.65 + d.x * 0.35, n.y * 0.65 + d.y * 0.35, n.z * 0.65 + d.z * 0.35).norm()
    }

    // ---- Each frame ----

    fun step(dtIn: Double) {
        val dt = min(dtIn, 0.05)
        if (deathT >= 0) { deathStep(dt); return }
        // (no spacewalks: anyone left outside in space is back in the cockpit. On a planet you can get out and walk)
        if (eva) {
            eva = false
            mode = Mode.FLY
            speed = 0.0
            vel.set(0.0, 0.0, 0.0)
        }
        scene.time += dt
        input.takeLook(look)
        val nv = input.nav
        if (nv != -1) { input.nav = -1; pickNav(if (nv == -2) -1 else nv) }
        val mt = input.meetTo
        if (mt != null) { input.meetTo = null; startMeet(mt[0], mt[1], mt[2]) }
        val lp = input.lockPick
        if (lp != -1) { input.lockPick = -1; combat.pirates.getOrNull(lp)?.let { combat.pick(it); say("Locked on") } }
        val crs = input.course
        if (crs != -1) { input.course = -1; setCourse(if (crs == -2) -1 else crs) }
        input.test?.let { input.test = null; testCommand(it) }
        if (input.lockBtn) { input.lockBtn = false; if (mode == Mode.FLY) say(combat.toggleLock()) }
        val pick = input.ship
        if (pick >= 0) {
            input.ship = -1
            if (pick < ShipModel.DESIGNS.size && pick != design && owns(pick)) {
                if (mode == Mode.WARP) say("Wait until the jump's over")
                else { design = pick; say("Now flying the ${ship.name}") }
            }
        }
        val b = nearest(if (mode == Mode.WALK) walkPos else pos)
        near = b
        val p = if (mode == Mode.WALK) walkPos else pos
        altitude = b.aboveGround(p)
        inAir = b.spec.hasAir && b.altitude(p) < b.spec.airHeight
        weatherStep(b, p, dt)
        faunaStep(b, p, dt)
        survival(b, dt)
        scanStep(dt)
        placesStep(b, p)
        burnRate = 0.0
        when (mode) {
            Mode.FLY -> {
                if (inTube) tubeFly(dt) else fly(b, dt)
            }
            Mode.LANDING -> landing(b, dt)
            Mode.LANDED -> landed(b, dt)
            Mode.TAKEOFF -> takingOff(b, dt)
            Mode.WALK -> walk(b, dt)
            Mode.WARP -> warp(dt)
            Mode.DOCKED -> docked(dt)
        }
        if (mode != Mode.DOCKED) {
            // (out of the hangar: the screen lightens again after undocking)
            scene.hangar = false
            curtainOut = max(0.0, curtainOut - dt / CURTAIN_OUT)
            scene.curtain = smooth(curtainOut).toFloat()
        }
        // Pirates, lasers, shields
        val flying = mode == Mode.FLY
        val inSpace = flying && scene.bodies.all { it.altitude(pos) > it.spec.airHeight + 500 }
        if (input.missile) { input.missile = false; if (flying) combat.launch() }
        cabStep(dt)
        battleshipCallStep(dt)
        combat.step(dt, flying, inSpace && !inTube, flying && input.fire && !inTube, if (flying) cargoWorth() else 0, pos.dist(scene.stationPos) < 3500 || cab != null)
        if (mode == Mode.DOCKED) combat.repair()
        scene.combat = combat
        if (mode == Mode.FLY && !inTube) tryEnterTube()
        leviathanStep(dt)
        tradeStep()
        // First time in a planet's air (or low over an airless one): it's discovered
        if (mode != Mode.WARP && (inAir || b.altitude(p) < 2500)) discover(b)
        camera(b, dt)
        scene.near = near
        scene.shipPos.set(pos); scene.shipFrame.set(frame)
        scene.shipShown = mode != Mode.WARP || t < 1.2
        scene.gear = gear.toFloat()
        scene.onFoot = mode == Mode.WALK
        scene.shipNearGround = mode == Mode.WALK || mode == Mode.LANDED || mode == Mode.LANDING || mode == Mode.TAKEOFF ||
            (b.aboveGround(pos) < 900 && b.altitude(pos) < b.spec.airHeight * 1.5)
        scene.heat = heat.toFloat()
        if (mode != Mode.FLY && mode != Mode.WARP) {
            // (docked, landed or out walking: the pulse drive's look and sound die away)
            val k = min(1.0, dt * 2.5)
            pulseAmt -= pulseAmt * k; cruiseAmt -= cruiseAmt * k; superAmt -= superAmt * k
        }
        scene.pulse = (pulseAmt * (1.0 + 0.7 * cruiseAmt) + stretchAmt * 1.6).toFloat()
        scene.cruise = cruiseAmt.toFloat()
        scene.superPulse = superAmt.toFloat()
        scene.cruiseProgress = cruise.toFloat()
        scene.courseOn = courseOn || mysteryHeading()
        scene.courseTo = if (galaxyCourse >= 0) -1 else if (course >= 0) course else if (mysteryHeading()) mystery else -1
        scene.stretch = stretchAmt.toFloat()
        if (scene.courseOn) scene.courseDir.set(courseDir(if (course >= 0 || galaxyCourse >= 0) course else mystery))
        scene.tube = if (inTube) 1f else 0f
        scene.tubeU = tubeU.toFloat()
        val wormHere = if (inTube || mode == Mode.WARP || mode == Mode.DOCKED) null else Highways.mouth(system)
        scene.worm = wormHere != null
        if (wormHere != null) scene.wormPos.set(wormHere.x, wormHere.y, wormHere.z)
        if (flashT > 0) { flashT = max(0.0, flashT - dt); if (mode != Mode.WARP) scene.flash = (flashT / 0.6).toFloat() }
        scene.shipDesign = design
        if (aboard) { cvPos.set(pos); cvFrame.look(frame.fwd, frame.up); cvSys = system }
        scene.corvetteFly = aboard
        scene.corvetteParked = !aboard && cvSys == system && mode != Mode.WARP
        if (!aboard) { scene.corvettePos.set(cvPos); scene.corvetteFrame.look(cvFrame.fwd, cvFrame.up) }
        if (cvCallT < 0) scene.corvetteThrust = 0.45f
        if (scene.cvFlash < 50f) scene.cvFlash += dt.toFloat()
        scene.tether = eva
        if (eva) {
            scene.tetherFrom.set(tetherAt)
            scene.tetherTo.set(walkPos).add(frame.up, 1.0)
            val hx = tetherAt.x - walkPos.x; val hy = tetherAt.y - walkPos.y; val hz = tetherAt.z - walkPos.z
            val hl = sqrt(hx * hx + hy * hy + hz * hz)
            if (hl > 0.4) {
                scene.tetherTo.x += hx / hl * 0.15
                scene.tetherTo.y += hy / hl * 0.15
                scene.tetherTo.z += hz / hl * 0.15
            }
        }
        scene.gun = mode == Mode.WALK && !eva
        if (mode != Mode.WALK) scene.beam = 0f
        scene.gunBuild = toolBuild
        shareRoom()
        clearOneOffs()
    }

    /** Clears one-off buttons that didn't apply. */
    private fun clearOneOffs() {
        input.pulse = false; input.land = false; input.takeOff = false; input.exit = false; input.board = false; input.swap = false; input.scan = false
        input.cab = false; input.refuel = false; input.superPulse = false
        input.dock = false; input.undock = false
        input.cvDock = false; input.cvLaunch = false; input.cvCall = false
    }

    private fun nearest(p: V3): Body {
        var best = scene.bodies[0]; var bs = Double.MAX_VALUE
        for (b in scene.bodies) {
            val s = b.altitude(p) / b.R
            if (s < bs) { bs = s; best = b }
        }
        return best
    }

    private fun discover(b: Body) {
        val key = "$system:${b.spec.index}"
        if (!discovered.add(key)) return
        findAge = 0.0
        survey = "New world: ${b.spec.name}"
        surveyNote = worldFacts(b.spec)
    }

    /** What a world is like, in one line. */
    private fun worldFacts(p: PlanetSpec): String {
        val what = when (p.kind) {
            Kind.LUSH -> "Living world"
            Kind.OCEAN -> "Mostly water"
            Kind.DESERT -> "Hot desert"
            Kind.FROZEN, Kind.GLACIAL -> "Frozen"
            Kind.VOLCANIC -> "Lava and ash"
            Kind.BARREN -> "Bare rock"
            Kind.EXOTIC -> "Strange world"
            Kind.TOXIC -> "Poison in the air"
            Kind.SCORCHED -> "Burnt rock"
            Kind.MARSH -> "Wet marsh"
            Kind.FUNGAL -> "Mushroom forest"
            else -> p.kind.label
        }
        val air = if (p.hasAir) "You can breathe" else "No air, so stay in your suit"
        val extra = (if (p.moon) " A moon." else "") + (if (p.rings) " It has rings." else "")
        return "$what. $air. ${p.weather}.$extra"
    }

    /** Worlds you have flown down to, newest systems last is fine: grouped by the star. */
    fun worldLog(): List<DiscoveryCard> {
        val herePi = near?.spec?.index ?: -1
        val keys = discovered.mapNotNull { parseKey(it, 2) }.sortedWith(compareBy({ it[0] }, { it[1] }))
        val out = ArrayList<DiscoveryCard>()
        for (k in keys) {
            val pl = Galaxy.system(k[0]).planets.getOrNull(k[1]) ?: continue
            val animals = Fauna.speciesOf(pl)
            val plants = floraKinds(pl)
            val gotA = animals.count { "${k[0]}:${pl.index}:${it.index}" in foundFauna }
            val gotP = plants.count { "${k[0]}:${pl.index}:$it" in foundFlora }
            val life = if (animals.isEmpty() && plants.isEmpty()) "Nothing lives here."
                else "Animals found: $gotA of ${animals.size}. Plants found: $gotP of ${plants.size}."
            val here = k[0] == system && k[1] == herePi
            out.add(DiscoveryCard(Galaxy.name(k[0]), pl.name, "${if (pl.moon) "Moon" else "World"} · ${pl.kind.label.lowercase()}\n${worldFacts(pl)}\n$life", here))
        }
        return out
    }

    /** Animals you have walked up to or scanned. */
    fun animalLog(): List<DiscoveryCard> {
        val out = ArrayList<DiscoveryCard>()
        for (k in foundFauna.mapNotNull { parseKey(it, 3) }.sortedWith(compareBy({ it[0] }, { it[1] }, { it[2] }))) {
            val pl = Galaxy.system(k[0]).planets.getOrNull(k[1]) ?: continue
            val sp = Fauna.speciesOf(pl).getOrNull(k[2]) ?: continue
            val here = k[0] == system && near?.spec?.index == k[1]
            out.add(DiscoveryCard(pl.name, sp.name, "${Fauna.gait(sp.plan)}. Found on ${pl.name}, in ${Galaxy.name(k[0])}.", here))
        }
        return out
    }

    /** Plants a scan has logged. */
    fun plantLog(): List<DiscoveryCard> {
        val out = ArrayList<DiscoveryCard>()
        for (k in foundFlora.mapNotNull { parseKey(it, 3) }.sortedWith(compareBy({ it[0] }, { it[1] }, { it[2] }))) {
            val pl = Galaxy.system(k[0]).planets.getOrNull(k[1]) ?: continue
            val here = k[0] == system && near?.spec?.index == k[1]
            out.add(DiscoveryCard(pl.name, FloraModel.plantName(k[2]), "Grows on ${pl.name}, in ${Galaxy.name(k[0])}.", here))
        }
        return out
    }

    /** Plain lines for the discoveries page: worlds, then animals, then plants. */
    fun logbook(): List<String> {
        val lines = ArrayList<String>()
        for (c in worldLog()) lines.add("${c.title}\n${c.group}\n${c.body}")
        for (c in animalLog()) lines.add("${c.title}\n${c.body}")
        for (c in plantLog()) lines.add("${c.title}\n${c.body}")
        return lines
    }

    private fun parseKey(key: String, n: Int): IntArray? {
        val p = key.split(':')
        if (p.size != n) return null
        val a = IntArray(n)
        for (i in 0 until n) a[i] = p[i].toIntOrNull() ?: return null
        return a
    }

    // ---- Flying ----

    /** Can the pulse drive start? (out in space, clear of every planet's air) */
    fun canPulse(): Boolean = mode == Mode.FLY && !combat.jammed && scene.bodies.all { it.altitude(pos) > it.spec.airHeight + 3000 } &&
        !(sys.starKind == Galaxy.STAR_HOLE && pos.len() < sys.starRadius * HOLE_GRIP)

    /** A tap on SUPER PULSE will start one, in the small ship or the battleship. */
    fun canSuperPulse(): Boolean {
        if (mode != Mode.FLY || superOn || inAir) return false
        if (cab?.holding == true || tank() <= 0) return false
        if (!pulsing && !canPulse()) return false
        return true
    }
    /** Can the ship set down here? (low over ground, not too fast). The corvette stays in space. */
    fun canLand(): Boolean = mode == Mode.FLY && !aboard && !pulsing && altitude < 300 && speed < 160
    fun canWarp(): Boolean = mode == Mode.FLY && !pulsing && scene.bodies.all { it.altitude(pos) > it.spec.airHeight + 1500 }
    /** Close enough to the trade station, and slow enough, to dock? (Not while the corvette's helm is yours.) */
    fun canDock(): Boolean = mode == Mode.FLY && !aboard && !pulsing && pos.dist(scene.stationPos) < DOCK_RANGE && speed < 260
    /** The corvette is parked in this system and you're in the small ship. */
    fun corvetteParked(): Boolean = !aboard && cvSys == system
    val aboardCorvette get() = aboard
    fun corvetteAt(): V3 = cvPos
    /** Right at the stern bay. It will not pull you in from a mile away. */
    fun canBoard(): Boolean {
        if (mode != Mode.FLY || aboard || pulsing || cvDockT >= 0 || cvSys != system) return false
        if (pos.dist(bayPoint()) > 140.0) return false
        if (shipFuel <= 0.001) return true
        return speed < 22.0
    }
    /** Call it in from another system, from far off, or when the small ship is dry and cannot fly the last stretch. Not while one is already coming in. */
    fun canCallCorvette(): Boolean = cvCallT < 0 && mode == Mode.FLY && !aboard && cvDockT < 0 && !canBoard() &&
        (cvSys != system || pos.dist(cvPos) > 12_000 || shipFuel <= 0.001)
    /** -1 if it is not on its way, otherwise seconds until it holds ahead of you. */
    fun battleshipEta(): Float = if (cvCallT < 0) -1f else max(0.0, (if (cvLocal) CV_DROP + cvLocalTime else CV_ARRIVE) - cvCallT).toFloat()
    /** 0 while it is still jumping in, 1 once it has dropped out and is closing, -1 if you did not call it. */
    fun battleshipCall(): Int = when {
        cvCallT < 0 -> -1
        !cvDropped -> 0
        else -> 1
    }
    /** You stay in the ship. There is no climb-out. */
    fun canSpacewalk(): Boolean = false

    /** Why a hyperdrive jump can't start right now ("" if it can). */
    fun warpBlocked(): String = when {
        mode == Mode.WARP -> "Jumping…"
        mode == Mode.DOCKED -> "Undock first"
        combat.jammed -> "Pirates are jamming the hyperdrive"
        mode != Mode.FLY -> "Take off first"
        pulsing -> "Stop the pulse drive first"
        cab?.holding == true -> "Wait for the fuel cab to finish"
        !canWarp() -> "Fly out of the planet's air first"
        shipFuel < WARP_COST && !aboard -> "Not enough fuel for a jump: it takes ${(WARP_COST * 100).toInt()}% of a tank"
        aboard && cvFuel < WARP_COST -> "The battleship doesn't have enough fuel for a jump"
        else -> ""
    }

    private fun fly(b: Body, dt: Double) {
        if (input.cvLaunch && aboard) launchFromCorvette()
        if (input.cvCall && canCallCorvette()) summonCorvette()
        if (input.cvDock && canBoard()) { pulsing = false; cvDockT = 0.0; cvFrom.set(pos); say("Docking with your battleship") }
        if (cvDockT >= 0) { easeIntoBay(dt); return }
        val up = V3(pos.x - b.pos.x, pos.y - b.pos.y, pos.z - b.pos.z).norm()
        val lowish = b.altitude(pos) < b.spec.airHeight * 2.5 + 1500
        // Steering: the stick pitches and turns; near a planet the ship banks into turns and levels itself
        val holdStill = cab?.holding == true
        val mx = if (holdStill) 0.0 else input.mx.toDouble(); val my = if (holdStill) 0.0 else input.my.toDouble()
        val sh = ship
        val agility = (if (pulsing) 0.35 else 1.0) * (if (aboard) 0.4 else 1.0) * sh.agility * input.steer
        frame.pitch(my * 1.15 * agility * dt)
        frame.yaw(-mx * 0.95 * agility * dt)
        // Hands off the stick: the pulse drive steers for its target (or the course's star); a lock chases its pirate
        val handsOff = abs(mx) < 0.12 && abs(my) < 0.12
        chasing = false
        // (where the pulse drive's steering is taking you, round the star and any world in the way; null when you're steering)
        val np = navPos()
        // A course to another star wins over a local target. The local target only steers when no course is set.
        val autoDir: V3? = if (!pulsing || !handsOff) null else when {
            courseOn -> aroundObstacles(V3(pos.x, pos.y, pos.z).add(courseDir(), 1e10))
            input.autoPilot && np != null -> if (nav == NAV_HOLE) V3(np.x - pos.x, np.y - pos.y, np.z - pos.z).norm() else aroundObstacles(np)
            else -> null
        }
        if (handsOff) {
            val lk = combat.lock
            when {
                autoDir != null -> steerToward(autoDir, if (superOn) 2.2 else 0.9, dt)
                !pulsing && input.autoChase && lk != null -> {
                    val aim = if (combat.leadOn) combat.lead else lk.pos
                    steerToward(V3(aim.x - pos.x, aim.y - pos.y, aim.z - pos.z).norm(), 1.5 * sh.agility * input.steer, dt)
                    chasing = true
                }
            }
        }
        // Pulsing to the station (as the target, or straight at it): drop out and dock by itself
        if (pulsing && pulseFar) {
            val sp = scene.stationPos
            val sd = pos.dist(sp)
            val along = (sp.x - pos.x) * frame.fwd.x + (sp.y - pos.y) * frame.fwd.y + (sp.z - pos.z) * frame.fwd.z
            val side = sqrt(max(0.0, sd * sd - along * along))
            if ((nav == NAV_STATION && sd < AUTO_DOCK) || (along > 0 && side < 2500 && sd < AUTO_DOCK)) {
                pulsing = false
                if (nav == NAV_STATION) nav = -1
                beginDock(sd)
            }
        }
        if (lowish) {
            // Bank: above 0 with the right wing up. Turning right should drop the right wing (bank below 0),
            // and a positive roll lowers the right wing.
            val bank = asin(clampD(frame.right.dot(up), -1.0, 1.0))
            val wantBank = -mx * 0.75
            frame.roll((bank - wantBank) * 2.2 * dt)
        } else frame.roll(mx * 0.6 * dt)

        // Super pulse: one tap, and the ship lines up on the course and crosses the light years
        if (input.superPulse) {
            when {
                superOn -> { superOn = false; say("Super pulse off") }
                holdStill -> say("Hold still: the fuel cab's hose is connected")
                tank() <= 0 -> say("No fuel for the super pulse" + (if (cabOk().isEmpty()) ": tap FUEL CAB to call one" else ""))
                !pulsing && !canPulse() -> say(if (combat.jammed) "Super pulse jammed: pirates nearby" else "Get clear of the planet's air to super pulse")
                else -> {
                    if (!pulsing) { pulsing = true; pulseFar = courseOn || pos.dist(scene.stationPos) > AUTO_DOCK }
                    superOn = true
                    cruiseCharge = 0.0
                    say(if (courseOn) "Super pulse: lining up on ${courseName()}. It uses more fuel." else "Super pulse on. It uses more fuel.")
                }
            }
        }
        if (!pulsing) superOn = false
        // Pulse drive
        if (input.pulse) {
            if (pulsing) { pulsing = false; say("Pulse drive off") }
            else if (holdStill) say("Hold still: the fuel cab's hose is connected")
            else if (tank() <= 0) say("No fuel for the pulse drive" + (if (cabOk().isEmpty()) ": tap FUEL CAB to call one" else ""))
            else if (canPulse()) { pulsing = true; pulseFar = pos.dist(scene.stationPos) > AUTO_DOCK; say("Pulse drive engaged") }
            else say(if (combat.jammed) "Pulse drive jammed: pirates nearby" else if (mode == Mode.FLY) "Get clear of the planet to pulse" else "")
        }
        if (pulsing) {
            // Drop out of the pulse before running into a planet's air (one on the way ahead, or any very close), far
            // enough ahead to slow down in time (the fastest ships need more than 1.6 s of their speed to stop)
            val ahead = pulseAhead(sh)
            // (checked along where the autopilot is taking you, when it's steering round a world)
            val ahd = autoDir ?: frame.fwd
            for (o in scene.bodies) {
                val gap = o.altitude(pos) - o.spec.airHeight
                val rx = o.pos.x - pos.x; val ry = o.pos.y - pos.y; val rz = o.pos.z - pos.z
                val along = rx * ahd.x + ry * ahd.y + rz * ahd.z
                val side2 = rx * rx + ry * ry + rz * rz - along * along
                val onPath = along > 0 && side2 < (o.airTop + ahead * 0.5) * (o.airTop + ahead * 0.5)
                if ((onPath && gap < ahead) || gap < 1500) { pulsing = false; say("Pulse drive disengaged: ${o.spec.name} ahead"); break }
            }
            // (and before a gas giant)
            sys.giants.forEach { gs ->
                val rx = gs.x - pos.x; val ry = gs.y - pos.y; val rz = gs.z - pos.z
                val d = sqrt(rx * rx + ry * ry + rz * rz)
                val along = rx * frame.fwd.x + ry * frame.fwd.y + rz * frame.fwd.z
                val side2 = d * d - along * along
                val r = gs.radius * 1.25
                if (pulsing && ((along > 0 && side2 < (r + ahead * 0.5) * (r + ahead * 0.5) && d - gs.radius < ahead + gs.radius * 0.25) || d - gs.radius < 9000)) {
                    pulsing = false; say("Pulse drive disengaged: ${gs.name} ahead")
                }
            }
        }
        if (pulsing && combat.jammed) { pulsing = false; say("Pirates pulled you out of the pulse!") }
        // The star: the pulse drive drops out before it, and nothing flies into it (a black hole pulls instead)
        val starR = sys.starRadius
        val toStar = pos.len()
        val hole = sys.starKind == Galaxy.STAR_HOLE
        if (hole) holePull(dt)
        // The asteroid field: rocks round you to steer clear of
        asteroids.update(sys, pos, scene.time)
        scene.rocks = asteroids.near
        if (asteroids.inside && !inBelt) tip("belt", "An asteroid field: steer clear of the rocks (your guns chip sparks off them)")
        inBelt = asteroids.inside
        if (asteroids.inMeteors && !inMeteors) tip("meteors", "A meteorite field: smaller rocks, packed close together")
        inMeteors = asteroids.inMeteors
        if (asteroids.inRing && !inRocks) tip("ring", "This ring is rock and dust: meteorites tumble through it")
        inRocks = asteroids.inRing
        for (rk in asteroids.near) {
            val dx = pos.x - rk.pos.x; val dy = pos.y - rk.pos.y; val dz = pos.z - rk.pos.z
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            if (d > rk.r + 400) break
            if (d < rk.r * 0.92 + (if (aboard) 28.0 else 7.0)) {
                val n = V3(dx / d, dy / d, dz / d)
                pos.set(rk.pos).add(n, rk.r * 0.92 + (if (aboard) 30.0 else 7.5))
                if (speed > 45) {
                    val blow = Combat.PIRATE_DAMAGE * (0.55 + (speed / 900.0).coerceAtMost(3.4)) * (0.65 + (rk.r / 120.0).coerceAtMost(1.3))
                    combat.strike(blow, V3(rk.pos.x, rk.pos.y, rk.pos.z).add(n, rk.r))
                    shake = max(shake, 0.85)
                    event("scrape")
                }
                speed *= 0.32; pulsing = false
            }
        }
        // A gas giant has no ground: its crushing winds throw you back out
        for (gs in sys.giants) {
            val rx = pos.x - gs.x; val ry = pos.y - gs.y; val rz = pos.z - gs.z
            val d = sqrt(rx * rx + ry * ry + rz * rz)
            if (d < gs.radius * 1.004 && d > 1.0) {
                pos.set(gs.x, gs.y, gs.z).add(V3(rx / d, ry / d, rz / d), gs.radius * 1.006)
                speed *= 0.3; shake = max(shake, 0.9); pulsing = false
                say("${gs.name}'s crushing winds throw you back: there's no ground on a gas giant")
            }
        }
        if (pulsing && !hole) {
            val along = -(pos.x * frame.fwd.x + pos.y * frame.fwd.y + pos.z * frame.fwd.z)
            val side2 = toStar * toStar - along * along
            val ahead = pulseAhead(sh)
            val gap = toStar - starR * 1.35
            if ((along > 0 && side2 < (starR * 1.35 + ahead * 0.5) * (starR * 1.35 + ahead * 0.5) && gap < ahead) || gap < 3000) {
                pulsing = false; say("Pulse drive disengaged: the star is ahead")
            }
        }
        if (!hole && toStar < starR * 1.3) {
            heat = max(heat, ((starR * 1.3 - toStar) / (starR * 0.15)).coerceIn(0.0, 1.0))
            if (toStar < starR * 1.15) {
                pos.scale(starR * 1.15 / toStar)
                val out = V3(pos.x, pos.y, pos.z).norm()
                val into = vel.dot(out)
                if (into < 0) vel.add(out, -into * 1.2)
                speed = min(speed, 120.0); shake = max(shake, 0.5)
                if (scene.time - scrapeT > 2.0) { scrapeT = scene.time; say("Too close to the star! Its heat pushes you back") }
            }
        }
        cruiseStep(dt, inAir)
        if (input.land) {
            if (canLand()) startLanding(b) else if (altitude >= 300) say("Fly lower to land") else say("Slow down to land")
        }

        // Fuel of the ship you are flying. The battleship has its own tank.
        val boosting = input.boost && tank() > 0 && !holdStill
        val burn = when {
            cruising -> CRUISE_BURN * (if (superOn) SUPER_BURN else 1.0)
            pulsing && superOn -> PULSE_BURN * SUPER_BURN
            pulsing -> PULSE_BURN
            boosting -> BOOST_BURN
            else -> 0.0
        }
        burnRate = if (tank() > 0) burn * fuelUse() else 0.0
        if (burn > 0 && tank() > 0) {
            setTank(tank() - burn * dt * fuelUse())
            if (tank() <= 0) runDry()
        }
        if (tank() > 0.05) dryWarned = false

        // Speed
        val target: Double; val accel: Double
        when {
            holdStill -> { target = 0.0; accel = 400.0 }
            // Out of fuel the engines cut out. In space you coast on at the speed you had, like anything thrown (a pulse
            // collapses to ordinary flying speed first); in the air it slows and sinks, and sets down (to refuel from what you've mined)
            tank() <= 0 && !pulsing -> {
                if (inAir) { target = 0.0; accel = 25.0 } else { target = min(speed, 160.0 * sh.speed); accel = 6000.0 }
            }
            pulsing -> { target = PULSE_SPEED * sh.pulse * (if (superOn) SUPER_SPEED else 1.0); accel = 9000.0 * sh.pulse }
            inAir -> {
                val cruise = 95.0 * sh.speed
                val fast = 330.0 * sh.speed
                target = when {
                    boosting && speed >= cruise * 0.92 -> fast
                    boosting -> cruise
                    input.brake -> if (altitude < 500) 0.0 else 8.0
                    else -> IDLE_MPS
                }
                accel = (if (speed > 360 * sh.speed) 220.0 else 90.0) * sh.speed
            }
            else -> {
                val lk = combat.lock
                val cruise = 160.0 * sh.speed
                val fast = 900.0 * sh.speed
                target = when {
                    boosting && speed >= cruise * 0.92 -> fast
                    boosting -> cruise
                    input.brake -> 0.0
                    // Chasing: keep a few hundred metres behind the pirate
                    chasing && lk != null -> (lk.vel.len() + (lk.pos.dist(pos) - (if (lk is WeakPoint) 2000.0 else 320.0)) * 0.9).coerceIn(60.0, 700.0 * sh.speed)
                    else -> IDLE_MPS
                }
                accel = (if (speed > 1000 * sh.speed) 6000.0 else 220.0) * sh.speed
            }
        }
        val pace = if (aboard) (if (pulsing) 0.75 else 0.58) else 1.0
        speed = if (speed < target * pace) min(target * pace, speed + accel * dt) else max(target * pace, speed - accel * 1.4 * dt)
        pulseAmt += ((if (pulsing) 1.0 else 0.0) - pulseAmt) * min(1.0, dt * 2.5)
        // Coming into air too fast: it burns
        heat += ((if (inAir) clampD((speed - 340 * max(1.0, sh.speed.toDouble())) / 300, 0.0, 1.0) else 0.0) - heat) * min(1.0, dt * 3)
        if (heat > 0.05) shake = max(shake, heat * 0.4)

        val dry = tank() <= 0 && !pulsing && !holdStill
        if (dry && !inAir) {
            // Coasting: the way you were going, whichever way you turn the ship
            val vl = vel.len()
            if (vl > 1e-6) vel.scale(speed / vl) else vel.set(frame.fwd).scale(speed)
        } else {
            val k = 1 - exp(-3.5 * dt)
            vel.x += (frame.fwd.x * speed - vel.x) * k
            vel.y += (frame.fwd.y * speed - vel.y) * k
            vel.z += (frame.fwd.z * speed - vel.z) * k
        }
        pos.add(vel, dt)
        if (dry && inAir) {
            // Sinking without power, and setting down once it's low and slow enough
            pos.add(up, -12.0 * dt)
            if (altitude < 300 && speed < 160 && mode == Mode.FLY) { startLanding(b); say("Out of fuel: setting down. Land, then REFUEL from what you've mined") }
        }

        // Never through the ground: skim it instead
        val clear = b.aboveGround(pos) - (if (aboard) 18.0 else 2.2)
        if (clear < 0) {
            pos.add(up, -clear)
            val down = vel.dot(up)
            if (down < 0) vel.add(up, -down * 1.3)
            if (speed > 60) {
                shake = max(shake, 0.6); speed *= 0.8
                if (scene.time - scrapeT > 0.6) { scrapeT = scene.time; event("scrape") }
            }
            // pull the nose up off the ground
            if (frame.fwd.dot(up) < 0.05) frame.pitch(0.8 * dt)
        }
        // Never through the station
        val sd = pos.dist(scene.stationPos)
        if (sd < STATION_R) {
            val out = V3(pos.x - scene.stationPos.x, pos.y - scene.stationPos.y, pos.z - scene.stationPos.z).norm()
            pos.set(scene.stationPos).add(out, STATION_R)
            val into = vel.dot(out)
            if (into < 0) vel.add(out, -into * 1.3)
            if (pulsing) { pulsing = false; say("Pulse drive stopped: too close to the station") }
            if (speed > 40) { shake = max(shake, 0.6); speed *= 0.6; if (scene.time - scrapeT > 0.6) { scrapeT = scene.time; event("scrape") } }
        }
        if (sd < 7000 && !aboard) tip("station", "A trade station: fly up close and tap DOCK to sell what you've collected and take on missions")
        if (input.dock && canDock()) beginDock(pos.dist(scene.stationPos))
        if (!aboard && cvSys == system) shoveOffCorvette()
        if (canPulse() && corvetteParked()) tip("corvette", "Your battleship is in this system. Fly to its stern and slow down, then tap BOARD. It will not pull you in from far away. It has its own fuel tank. LAUNCH puts you back in the small ship. CALL brings the battleship to you.")
        gear += ((if (altitude < 60 && speed < 40) 1.0 else 0.0) - gear) * min(1.0, dt * 2)
        // Hints, the first time each applies
        if (inAir && altitude < 1200) tip("land", "To land: fly low and slow, then tap LAND")
        if (canPulse()) {
            tip("pulse", "Out of the air: tap PULSE to cross the system fast")
            spaceT += dt
            if (spaceT > 12) tip("map", "Open the MAP to jump to another star")
        }
        scene.engine = if (dry) 0.04f else (0.25 + 0.75 * min(1.0, speed / 330.0)).toFloat()
        scene.boost = (if (boosting) 1f else 0f)
        scene.vel.set(vel)
    }

    private fun startLanding(b: Body) {
        mode = Mode.LANDING; t = 0.0
        from.set(pos); fromFrame.set(frame)
        val d = V3(pos.x - b.pos.x, pos.y - b.pos.y, pos.z - b.pos.z).norm()
        val up = groundNormal(b, d)
        val g = b.world.groundRadius(d.x, d.y, d.z, 1.2f)
        // A liquid surface lands like ground (the ship floats on its legs' pads)
        to.set(b.pos).add(d, g + LEG + 0.05)
        // Keep heading, level out along the ground
        val f = V3(frame.fwd.x, frame.fwd.y, frame.fwd.z).add(up, -frame.fwd.dot(up)).norm()
        toFrame.look(f, up)
        pulsing = false
        say("Landing")
    }

    private fun landing(b: Body, dt: Double) {
        t += dt / 3.0
        val e = smooth(t)
        pos.set(from.x + (to.x - from.x) * e, from.y + (to.y - from.y) * e, from.z + (to.z - from.z) * e)
        blendFrames(fromFrame, toFrame, smooth(min(1.0, t * 1.4)), frame)
        gear = min(1.0, gear + dt * 1.2)
        speed = 0.0; vel.set(0.0, 0.0, 0.0)
        scene.engine = (0.5 * (1 - e)).toFloat(); scene.boost = 0f; scene.vel.set(0.0, 0.0, 0.0)
        if (t >= 1) { mode = Mode.LANDED; scene.engine = 0f; shake = 0.15; event("land"); surveyed(b) }
    }

    private fun landed(b: Body, dt: Double) {
        scene.engine = 0f; scene.boost = 0f; scene.vel.set(0.0, 0.0, 0.0)
        vel.set(0.0, 0.0, 0.0); speed = 0.0
        if (input.refuel) refuelFromCargo()
        if (input.exit) {
            // Step out on the left side, onto the ground
            mode = Mode.WALK
            val up = V3(pos.x - b.pos.x, pos.y - b.pos.y, pos.z - b.pos.z).norm()
            val side = V3(-frame.right.x, -frame.right.y, -frame.right.z)
            walkPos.set(pos).add(side, 4.0)
            val d = V3(walkPos.x - b.pos.x, walkPos.y - b.pos.y, walkPos.z - b.pos.z).norm()
            walkPos.set(b.pos).add(d, b.world.groundRadius(d.x, d.y, d.z, 0.8f) + 0.02)
            walkFwd.set(frame.fwd).add(up, -frame.fwd.dot(up)).norm()
            walkPitch = -0.05; walkVv = 0.0; fuel = 1.0
            tip("walk", "Hold DIG to dig with the terrain tool, or SWITCH TO BUILD to heap ground up. Tap BOARD by the ship to fly")
            return
        }
        if (input.takeOff && launchOk()) {
            mode = Mode.TAKEOFF; t = 0.0
            from.set(pos)
            val up = V3(pos.x - b.pos.x, pos.y - b.pos.y, pos.z - b.pos.z).norm()
            to.set(pos).add(up, 28.0)
            fromFrame.set(frame)
            val f = V3(frame.fwd.x, frame.fwd.y, frame.fwd.z).add(up, -frame.fwd.dot(up)).norm()
            toFrame.look(f, up)
        }
    }

    private fun takingOff(b: Body, dt: Double) {
        t += dt / 2.2
        val e = smooth(t)
        pos.set(from.x + (to.x - from.x) * e, from.y + (to.y - from.y) * e, from.z + (to.z - from.z) * e)
        blendFrames(fromFrame, toFrame, e, frame)
        gear = max(0.0, 1 - t * 1.5)
        scene.engine = (0.5 + 0.5 * e).toFloat(); scene.vel.set(0.0, 0.0, 0.0)
        if (t >= 1) { mode = Mode.FLY; speed = 35.0; vel.set(frame.fwd).scale(10.0) }
    }

    // ---- Walking ----

    private fun walk(b: Body, dt: Double) {
        if (eva) { spacewalk(dt); return }
        scene.engine = 0f; scene.boost = 0f
        val up = V3(walkPos.x - b.pos.x, walkPos.y - b.pos.y, walkPos.z - b.pos.z).norm()
        // Look round with the drag
        val yaw = -look[0] * 0.0045
        walkFwd.set(rotateAbout(walkFwd, up, yaw))
        walkFwd.add(up, -walkFwd.dot(up)).norm()
        walkPitch = clampD(walkPitch - look[1] * 0.0045, -1.35, 1.35)
        val right = V3().cross(walkFwd, up).norm()
        // Move
        val run = if (input.boost) 1.8 else 1.0
        val wade = b.world.hasSea && b.world.height(up.x, up.y, up.z, 1f) < b.world.sea - 0.5
        val sp = 5.5 * run * (if (wade) 0.45 else 1.0)
        val mvx = walkFwd.x * input.my + right.x * input.mx
        val mvy = walkFwd.y * input.my + right.y * input.mx
        val mvz = walkFwd.z * input.my + right.z * input.mx
        walkPos.add(V3(mvx, mvy, mvz), sp * dt)
        // Footsteps, at a walker's (or runner's) pace
        val moving = sqrt(input.mx * input.mx + input.my * input.my.toDouble()).coerceAtMost(1.0)
        if (onGround && moving > 0.2 && !wade) {
            stepT += dt * moving * sp / 1.6
            if (stepT >= 1) { stepT -= 1; event("step") }
        } else stepT = 0.6
        // Jetpack and gravity
        val g = b.spec.gravity
        if (input.jet && fuel > 0) { walkVv += 17.0 * dt; fuel = max(0.0, fuel - dt / (4.5 * jetLast())) } else if (onGround) fuel = min(1.0, fuel + dt / 2.5)
        walkVv -= g * dt
        walkVv = max(walkVv, -35.0)
        walkPos.add(up, walkVv * dt)
        // Stand on the ground where we are now
        val d = V3(walkPos.x - b.pos.x, walkPos.y - b.pos.y, walkPos.z - b.pos.z)
        val r = d.len()
        d.scale(1.0 / r)
        val gr = b.world.groundRadius(d.x, d.y, d.z, 0.8f)
        onGround = r <= gr + 0.02
        if (r < gr) { walkPos.set(b.pos).add(d, gr); if (walkVv < 0) walkVv = 0.0 }
        refreshDeposits(b)
        // The terrain tool
        if (input.swap) {
            toolBuild = !toolBuild
            say(if (toolBuild) "Terrain tool: build up ground" else "Terrain tool: dig")
        }
        scene.gunKick = max(0f, scene.gunKick - dt.toFloat() * 6f)
        if (input.fire) tool(b, up, right, dt) else { scene.beam = max(0f, scene.beam - dt.toFloat() * 8f); toolT = 0.0 }
        // Back aboard
        if (input.board) {
            if (walkPos.dist(pos) < 10) { mode = Mode.LANDED; orbitYaw = 3.0; orbitPitch = 0.3 }
            else say("Walk back to the ship to board")
        }
        scene.vel.set(0.0, 0.0, 0.0)
    }

    /** Fires the terrain tool along the line of sight: digs out or builds up ground where it hits, a few times a second. */
    private fun tool(b: Body, up: V3, right: V3, dt: Double) {
        val eye = V3(walkPos.x, walkPos.y, walkPos.z).add(up, 1.7)
        val dir = rotateAbout(walkFwd, right, walkPitch).norm()
        scene.beam = min(1f, scene.beam + dt.toFloat() * 10f)
        val hit = groundHit(b, eye, dir, RANGE)
        // A crystal deposit in the line of fire (and nearer than the ground behind it) is mined instead
        var target: Deposit? = null
        var best = hit?.dist(eye)?.plus(1.5) ?: RANGE
        for (dp in deposits) {
            val cx = b.pos.x + dp.local.x + dp.up.x * 0.6 * dp.size
            val cy = b.pos.y + dp.local.y + dp.up.y * 0.6 * dp.size
            val cz = b.pos.z + dp.local.z + dp.up.z * 0.6 * dp.size
            val tt = (cx - eye.x) * dir.x + (cy - eye.y) * dir.y + (cz - eye.z) * dir.z
            if (tt <= 0 || tt > best) continue
            val ox = eye.x + dir.x * tt - cx; val oy = eye.y + dir.y * tt - cy; val oz = eye.z + dir.z * tt - cz
            if (ox * ox + oy * oy + oz * oz < (0.8 * dp.size + 0.3).let { it * it }) { target = dp; best = tt }
        }
        if (target != null) {
            mine(b, target, eye, dir, best, dt)
            return
        }
        scene.beamHits = hit != null
        scene.beamEnd.set(hit ?: V3(eye.x, eye.y, eye.z).add(dir, RANGE))
        if (hit == null) return
        toolT -= dt
        if (toolT > 0) return
        toolT = 0.22
        val build = toolBuild
        val r = if (build) 2.0 else 2.2
        // Digging: a sphere a little in front of the ground (so the hole's rim meets the ground smoothly);
        // building: one a little into it (so the mound rises out of the ground)
        val c = V3(hit.x, hit.y, hit.z).add(dir, if (build) 0.8 else -1.3)
        val sayOnce = { m: String -> if (scene.time - toolSaidT > 2.5) { toolSaidT = scene.time; say(m) } }
        if (c.dist(pos) < r + Edits.TALUS + 5.0) { sayOnce("Too close to your ship"); return }
        if (build) {
            // Not on top of yourself
            val feet = V3(walkPos.x, walkPos.y, walkPos.z)
            val along = clampD((c.x - feet.x) * up.x + (c.y - feet.y) * up.y + (c.z - feet.z) * up.z, 0.0, 1.8)
            if (c.dist(V3(feet.x, feet.y, feet.z).add(up, along)) < r + 0.45) { sayOnce("Too close to build there"); return }
        }
        val key = editKey(b)
        val ed = b.world.edits ?: Edits(b.R).also { b.world.edits = it }
        if (ed.full) { sayOnce("This world can't take any more changes"); return }
        val lx = c.x - b.pos.x; val ly = c.y - b.pos.y; val lz = c.z - b.pos.z
        if (!ed.add(lx, ly, lz, r, build)) return
        // Digging turns up the world's ground: some to keep
        if (!build) {
            val res = Trade.soil(b.spec.kind)
            val got = synchronized(lock) { if (cargo.sum() < capacity) { cargo[res]++; true } else false }
            if (got) {
                if (dugRes != res) { dugRes = res; dugCount = 0 }
                dugCount++
                if (scene.time - dugSaidT > 2.5) { dugSaidT = scene.time; say("+$dugCount ${Trade.RES[res].name}  ·  cargo ${cargoUsed}/$capacity"); dugCount = 0 }
            } else sayOnce("Cargo hold full: sell some at a station")
        }
        // (kept in order of last use; the oldest worlds' changes are let go of past a limit)
        terraform.remove(key); terraform[key] = ed
        while (terraform.size > MAX_WORLDS) {
            val old = terraform.keys.first()
            terraform.remove(old)
            scene.bodies.firstOrNull { editKey(it) == old }?.world?.edits = null
        }
        b.terrain.touch(lx, ly, lz, r + Edits.TALUS)
        scene.gunKick = 1f
        event(if (build) "build" else "dig")
    }

    /** The beam on a crystal deposit: it breaks up over a second or so, then its crystals are yours. */
    private fun mine(b: Body, dp: Deposit, eye: V3, dir: V3, dist: Double, dt: Double) {
        scene.beamHits = true
        scene.beamEnd.set(eye).add(dir, dist)
        val room = capacity - cargoUsed
        if (room <= 0) {
            if (scene.time - toolSaidT > 2.5) { toolSaidT = scene.time; say("Cargo hold full: sell some at a station") }
            return
        }
        dp.mined += (dt / 1.4).toFloat()
        toolT -= dt
        if (toolT <= 0) { toolT = 0.22; scene.gunKick = 0.6f; event("mine") }
        if (dp.mined < 1f) return
        val n = min(dp.amount, room)
        synchronized(lock) { cargo[dp.res] += n }
        val key = editKey(b)
        val set = mined.remove(key) ?: HashSet()
        set.add(dp.key); mined[key] = set
        while (mined.size > 16) mined.remove(mined.keys.first())
        deposits.remove(dp)
        event("collect")
        say("+$n ${Trade.RES[dp.res].name}  ·  cargo ${cargoUsed}/$capacity")
        tip("sell", "Crystals sell well at trade stations. Fly out into space and look for the station marker")
    }

    /** Finds the crystal deposits within reach of the walker (every so often, as they move). */
    private fun refreshDeposits(b: Body) {
        if (depBody === b && depAt.dist(walkPos) < 25) return
        depBody = b; depAt.set(walkPos)
        deposits.clear()
        val R = b.R
        val lx = walkPos.x - b.pos.x; val ly = walkPos.y - b.pos.y; val lz = walkPos.z - b.pos.z
        val ax = abs(lx); val ay = abs(ly); val az = abs(lz)
        // Which cube face the walker's over, and where on it (deposits sit on a grid of cells across each face)
        val axis = if (ax >= ay && ax >= az) 0 else if (ay >= az) 1 else 2
        val m = when (axis) { 0 -> lx; 1 -> ly; else -> lz }
        val face = axis * 2 + (if (m < 0) 1 else 0)
        val am = abs(m)
        val pu = when (axis) { 0 -> ly; else -> lx } / am
        val pv = when (axis) { 2 -> ly; else -> lz } / am
        val cs = DEP_CELL / R
        val iu0 = kotlin.math.floor(pu / cs).toInt(); val iv0 = kotlin.math.floor(pv / cs).toInt()
        val skip = mined[editKey(b)]
        val res = Trade.crystal(b.spec.kind)
        val seed = b.spec.seed
        for (du in -DEP_SPAN..DEP_SPAN) for (dv in -DEP_SPAN..DEP_SPAN) {
            val iu = iu0 + du; val iv = iv0 + dv
            val key = (face.toLong() shl 44) or ((iu + (1 shl 21)).toLong() shl 22) or (iv + (1 shl 21)).toLong()
            if (Trade.hash01(seed xor key) > DEP_CHANCE) continue
            if (skip != null && key in skip) continue
            val u = (iu + 0.15 + 0.7 * Trade.hash01(seed + key * 3 + 1)) * cs
            val v = (iv + 0.15 + 0.7 * Trade.hash01(seed + key * 5 + 2)) * cs
            val sg = if (m < 0) -1.0 else 1.0
            val d = when (axis) { 0 -> V3(sg, u, v); 1 -> V3(u, sg, v); else -> V3(u, v, sg) }.norm()
            val w = b.world
            val h = w.height(d.x, d.y, d.z, 0.8f)
            if (w.hasSea && h < w.sea + 0.3f) continue
            val p = V3(d.x, d.y, d.z).scale(R + h)
            if (p.dist(V3(lx, ly, lz)) > DEP_CELL * DEP_SPAN) continue
            val size = (1.1 + 0.8 * Trade.hash01(seed + key * 7 + 3)).toFloat()
            val ang = 6.283 * Trade.hash01(seed + key * 11 + 4)
            val t1 = V3().cross(d, if (abs(d.y) < 0.9) V3(0.0, 1.0, 0.0) else V3(1.0, 0.0, 0.0)).norm()
            val t2 = V3().cross(d, t1)
            val f = V3(t1.x * cos(ang) + t2.x * sin(ang), t1.y * cos(ang) + t2.y * sin(ang), t1.z * cos(ang) + t2.z * sin(ang))
            val amount = ((6 + size * 6) * (if (Trade.RES[res].value > 50) 0.6f else 1f)).toInt()
            deposits.add(Deposit(key, p.add(d, -0.15), d, f, res, size, amount))
        }
    }

    /** Landed somewhere: a survey job for it is done. */
    private fun surveyed(b: Body) {
        synchronized(lock) {
            val m = missions.firstOrNull { it.kind == Trade.Mission.SURVEY && it.sys == system && it.target == b.spec.index } ?: return
            missions.remove(m); creditsN += m.reward; round++
            say("Mission done: ${m.title}  ·  +${"%,d".format(m.reward)} cr")
        }
        event("reward")
    }

    /** Docked: anything owed to this station is handed in. */
    private fun handIn() {
        var paid = false
        synchronized(lock) {
            val it = missions.iterator()
            while (it.hasNext()) {
                val m = it.next()
                if (m.sys != system) continue
                val ok = when (m.kind) {
                    Trade.Mission.COURIER -> true
                    Trade.Mission.GATHER -> if (cargo[m.res] >= m.qty) { cargo[m.res] -= m.qty; true } else false
                    else -> false
                }
                if (!ok) continue
                it.remove(); creditsN += m.reward; round++; paid = true
                say("Mission done: ${m.title}  ·  +${"%,d".format(m.reward)} cr")
            }
        }
        if (paid) event("reward")
    }

    /** Starts easing in to the station's bay from wherever the ship is ([dist] metres away). */
    private fun beginDock(dist: Double) {
        mode = Mode.DOCKED; dockT = 0.0
        hangarT = 0.0; leaveT = -1.0; hangarAng = 0.0
        dockFrom.set(pos); dockFwd.set(frame.fwd)
        dockDur = 2.5 + max(0.0, dist - DOCK_RANGE) / 2200.0
        pulsing = false; cruising = false
        say("Docking at ${scene.stationName}")
    }

    /** Easing in to the station's bay, then held there until you undock. */
    private fun docked(dt: Double) {
        val sp = scene.stationPos; val sf = scene.stationFwd
        val bay = V3(sp.x, sp.y, sp.z).add(sf, BAY)
        if (dockT < 1.0) {
            dockT = min(1.0, dockT + dt / dockDur)
            val k = dockT * dockT * (3 - 2 * dockT)
            pos.set(dockFrom.x + (bay.x - dockFrom.x) * k, dockFrom.y + (bay.y - dockFrom.y) * k, dockFrom.z + (bay.z - dockFrom.z) * k)
            val f = V3(dockFwd.x + (-sf.x - dockFwd.x) * k, dockFwd.y + (-sf.y - dockFwd.y) * k, dockFwd.z + (-sf.z - dockFwd.z) * k)
            if (f.len() > 0.1) frame.look(f.norm(), frame.up)
            scene.engine = (0.4 * (1 - k)).toFloat()
            if (dockT >= 1.0) { event("dock"); handIn(); stationRefuel(); hangarT = 0.0 }
        } else {
            // On into the bay as the screen goes dark; then parked inside (out here, the ship waits at the bay)
            val g = if (hangarT < 0.5 && leaveT < 0) smooth(hangarT / 0.5) else 0.0
            pos.set(bay).add(sf, -HANGAR_GLIDE * g)
            scene.engine = if (g > 0) 0.12f else 0f
            hangarView(dt)
        }
        speed = 0.0; vel.set(0.0, 0.0, 0.0)
        // Undocking: the screen goes dark, then you're outside the bay, flying clear
        if (input.undock && dockT >= 1.0 && leaveT < 0) { leaveT = 0.0; leaveFrom = scene.curtain.toDouble() }
        if (leaveT >= 0) {
            leaveT = min(1.0, leaveT + dt / LEAVE_TIME)
            if (leaveT >= 1.0) {
                leaveT = -1.0; hangarT = 0.0; curtainOut = 1.0
                pos.set(bay)
                frame.look(V3(sf.x, sf.y, sf.z), frame.up)
                // (turned right round: the camera starts behind the ship, while the screen's still dark)
                snapCamera()
                mode = Mode.FLY; speed = 70.0; vel.set(frame.fwd).scale(70.0)
                say("Undocked from ${scene.stationName}")
            }
        }
    }

    /** The hangar's look: the camera drifting round the ship, the way in finishing ("inside" once it has), the fades. */
    private fun hangarView(dt: Double) {
        hangarAng += dt * HANGAR_DRIFT
        scene.hangarAng = hangarAng
        if (hangarT < 1.0 && leaveT < 0) {
            hangarT = min(1.0, hangarT + dt / HANGAR_IN)
            if (hangarT >= 1.0) event("inside")
        }
        scene.hangar = hangarT >= 0.5
        val c = if (hangarT < 0.5) smooth(hangarT / 0.5) else 1.0 - smooth((hangarT - 0.5) / 0.5)
        scene.curtain = (if (leaveT >= 0) leaveFrom + (1.0 - leaveFrom) * smooth(leaveT) else c).toFloat()
    }

    /** Paused at the station's screen: only the view inside the hangar moves on. */
    fun pausedView(dt: Double) {
        if (mode == Mode.DOCKED && dockT >= 1.0) hangarView(dt)
        shareRoom()
        tradeStep()
    }

    // ---- The station's screens (called from the screen thread) ----

    fun shop(): Shop = synchronized(lock) {
        val active = ArrayList(missions)
        val offers = if (mode == Mode.DOCKED) Trade.offers(system, round).filter { o -> active.none { it.write() == o.write() } } else emptyList()
        Shop(system, creditsN, cargo.copyOf(), capacity, mode == Mode.DOCKED, offers, active, owned.copyOf(), design, rangeLevel)
    }

    /** Sells [n] of [res] here; what it made. */
    fun sell(res: Int, n: Int): Int = synchronized(lock) {
        if (mode != Mode.DOCKED) return 0
        val k = min(n, cargo[res])
        cargo[res] -= k
        val got = k * Trade.sellPrice(system, res)
        creditsN += got
        got
    }

    /** Buys [n] of [res] here (null if done, else why not). */
    fun buy(res: Int, n: Int): String? = synchronized(lock) {
        if (mode != Mode.DOCKED) return "Dock first"
        if (res !in Trade.forSale(system)) return "Not sold here"
        val room = capacity - cargo.sum()
        val k = min(n, room)
        if (k <= 0) return "No room in the cargo hold"
        val cost = k * Trade.buyPrice(system, res)
        if (cost > creditsN) return "Not enough credits"
        creditsN -= cost; cargo[res] += k
        null
    }

    fun accept(m: Trade.Mission): String? = synchronized(lock) {
        val jobs = missions.count { it.kind != Trade.Mission.HUNT }
        if (jobs >= Trade.MAX_MISSIONS) return "You can take ${Trade.MAX_MISSIONS} missions at a time"
        if (missions.any { it.write() == m.write() }) return null
        missions.add(m); round++
        null
    }

    fun abandon(m: Trade.Mission) = synchronized(lock) { missions.removeAll { it.write() == m.write() }; Unit }

    /** Buys ship [k] (at a station) and flies it. */
    fun buyShip(k: Int): String? = synchronized(lock) {
        if (k !in owned.indices || owned[k]) return null
        if (mode != Mode.DOCKED) return "Ships are sold at trade stations: dock at one"
        if (creditsN < Trade.SHIP_PRICE[k]) return "Not enough credits"
        creditsN -= Trade.SHIP_PRICE[k]; owned[k] = true
        null
    }

    private var menuAng = 0.0

    // ---- Targets ----
    /** What the pulse drive steers for: a planet (its index among the bodies), the station, or nothing (-1). */
    @Volatile var nav = -1; private set
    private fun navPos(): V3? = when {
        nav == NAV_STATION -> scene.stationPos
        nav == NAV_HOLE -> V3(0.0, 0.0, 0.0)
        nav in Game.NAV_GIANT until Game.NAV_GIANT + 8 -> sys.giants.getOrNull(nav - Game.NAV_GIANT)?.let { V3(it.x, it.y, it.z) }
        nav == NAV_WORM -> Highways.mouth(system)?.let { V3(it.x, it.y, it.z) }
        nav == NAV_LEVI -> if (Leviathans.has(system)) Leviathans.anchor(system) else null
        nav in scene.bodies.indices -> scene.bodies[nav].pos
        else -> null
    }
    fun navName(): String = when {
        nav == NAV_STATION -> scene.stationName
        nav == NAV_HOLE -> if (sys.rift) "the Rift" else "the black hole"
        nav in NAV_GIANT until NAV_GIANT + 8 -> sys.giants.getOrNull(nav - NAV_GIANT)?.name ?: ""
        nav == NAV_WORM -> "the wormhole"
        nav == NAV_LEVI -> "the leviathan"
        nav in scene.bodies.indices -> scene.bodies[nav].spec.name
        else -> ""
    }

    private fun pickNav(code: Int) {
        if (code == NAV_PILOT) return
        if (code >= NAV_FAUNA && code < NAV_FAUNA + 100) { analyse(code - NAV_FAUNA); return }
        if (code >= NAV_PLACE && code < NAV_PLACE + 1000) { markPlace(code - NAV_PLACE); return }
        if (code < 0 || code == nav) { if (nav >= 0) say("Target cleared"); nav = -1; return }
        if (code == NAV_WORM) {
            if (Highways.mouth(system) == null) return
            nav = code
            say("Target: the wormhole. Fly into the mouth. PULSE is not needed")
            return
        }
        if (code == NAV_LEVI) {
            if (!Leviathans.has(system)) return
            nav = code
            val where = if (RealSky.isSol(system)) "out past Mars, just before the asteroid belt" else "out past the planets"
            val how = when {
                mode == Mode.LANDED || mode == Mode.WALK -> " Take off, then hold PULSE and the ship flies there."
                mode == Mode.FLY && inAir -> " Climb out of the air, then hold PULSE."
                mode == Mode.FLY -> " Hold PULSE and the ship flies there."
                else -> " Follow the marker."
            }
            say("The leviathan is $where. It will not attack you.$how")
            return
        }
        val gi = code - NAV_GIANT
        if (gi in sys.giants.indices) {
            nav = code
            say("Target: ${sys.giants[gi].name}" + (if (mode == Mode.FLY) "  ·  engage PULSE and the ship flies you there" else ""))
            return
        }
        if (code != NAV_STATION && code != NAV_HOLE && code !in scene.bodies.indices) return
        if (code == NAV_HOLE && sys.starKind != Galaxy.STAR_HOLE) return
        nav = code
        say("Target: ${navName()}" + (if (mode == Mode.FLY) "  ·  engage PULSE and the ship flies you there" else ""))
    }

    /** Which way to head for [to]: straight there, or past the star's side if it's in the way. */
    /** Which way to steer for [to] without flying into any world's air (a point out to the side of the first one in the way), or the star. */
    private fun aroundObstacles(to: V3): V3 {
        val dx = to.x - pos.x; val dy = to.y - pos.y; val dz = to.z - pos.z
        val l2 = dx * dx + dy * dy + dz * dz
        if (l2 < 1.0) return V3(frame.fwd.x, frame.fwd.y, frame.fwd.z)
        var bestT = 2.0
        val w = V3()
        for (o in scene.bodies) {
            val r = o.airTop + 2500.0
            // (not the world you're heading for)
            if (o.pos.dist(to) < r * 1.3) continue
            val t = ((o.pos.x - pos.x) * dx + (o.pos.y - pos.y) * dy + (o.pos.z - pos.z) * dz) / l2
            if (t <= 0.0 || t >= 1.0 || t >= bestT) continue
            val cx = pos.x + dx * t - o.pos.x; val cy = pos.y + dy * t - o.pos.y; val cz = pos.z + dz * t - o.pos.z
            val cl = sqrt(cx * cx + cy * cy + cz * cz)
            if (cl > r * 1.15) continue
            // Aim well out to the side the path already leans to
            val off = if (cl > 1.0) V3(cx / cl, cy / cl, cz / cl) else V3().cross(V3(dx, dy, dz).norm(), frame.up).norm()
            bestT = t
            w.set(o.pos).add(off, r * 1.6)
        }
        if (bestT < 2.0) return V3(w.x - pos.x, w.y - pos.y, w.z - pos.z).norm()
        return aroundStar(to)
    }

    private fun aroundStar(to: V3): V3 {
        val dx = to.x - pos.x; val dy = to.y - pos.y; val dz = to.z - pos.z
        val l2 = dx * dx + dy * dy + dz * dz
        val t = (-(pos.x * dx + pos.y * dy + pos.z * dz) / l2).coerceIn(0.0, 1.0)
        val c = V3(pos.x + dx * t, pos.y + dy * t, pos.z + dz * t)
        val R = sys.starRadius
        if (t <= 0.0 || t >= 1.0 || c.len() > R * 1.8) return V3(dx, dy, dz).norm()
        // Aim for a point well out to the side the path already leans to
        val off = if (c.len() > 1.0) V3(c.x, c.y, c.z).norm() else V3().cross(V3(dx, dy, dz).norm(), V3(0.0, 1.0, 0.0)).norm()
        val w = V3(off.x, off.y, off.z).scale(R * 2.4)
        return V3(w.x - pos.x, w.y - pos.y, w.z - pos.z).norm()
    }

    /** Turns the ship's nose toward [want] at up to [rate] radians a second, keeping its roll. */
    private fun steerToward(want: V3, rate: Double, dt: Double) {
        val f = frame.fwd
        val ang = kotlin.math.acos(f.dot(want).coerceIn(-1.0, 1.0))
        if (ang < 1e-4) return
        if (ang > 2.9) {
            // Facing (nearly) straight away: blending the two directions wouldn't turn at all, so swing round about "up" first
            val th = rate * dt; val c = cos(th); val sn = sin(th)
            val ax = frame.up.x; val ay = frame.up.y; val az = frame.up.z
            val kd = ax * f.x + ay * f.y + az * f.z
            val nf = V3(f.x * c + (ay * f.z - az * f.y) * sn + ax * kd * (1 - c),
                f.y * c + (az * f.x - ax * f.z) * sn + ay * kd * (1 - c),
                f.z * c + (ax * f.y - ay * f.x) * sn + az * kd * (1 - c)).norm()
            frame.look(nf, frame.up)
            return
        }
        val k = min(1.0, rate * dt / ang)
        val nf = V3(f.x + (want.x - f.x) * k, f.y + (want.y - f.y) * k, f.z + (want.z - f.z) * k).norm()
        frame.look(nf, frame.up)
    }

    // ---- Pirates and lasers ----
    val combat = Combat(this)
    /** The lock's steering the ship after its pirate this frame. */
    var chasing = false; private set
    /** Pirates shot down (for the record). */
    var kills = 0; private set

    internal fun combatSay(m: String) = say(m)
    /** Test build: shifts the weather on (each step, one spell further). */
    private var weatherShift = 0.0
    /** Test build: which world type to visit next. */
    private var worldPick = 0

    /** The test build's shortcuts. */
    private fun testCommand(c: String) {
        val space = mode == Mode.FLY && !inAir
        when (c) {
            "pirates" -> if (space) combat.spawn(cargoWorth()) else say("Fly out into space first")
            "star" -> { combat.heat = min(Combat.MAX_STARS + 0.99, combat.heat + 1.0); say("Wanted: ${combat.stars} stars") }
            "battleship" -> { combat.heat = maxOf(combat.heat, Combat.BS_STARS.toDouble()); combat.huntT = if (space) 0.01 else 5.0; say(if (space) "A battleship is on its way" else "A battleship will come once you're in space") }
            "clear" -> { combat.clearRecord(); say("Wanted level cleared") }
            "credits" -> { synchronized(lock) { creditsN += 10_000 }; say("+10,000 credits") }
            "ships" -> { synchronized(lock) { for (i in owned.indices) owned[i] = true }; say("Every ship is yours") }
            "repair" -> { combat.repair(); say("Ship repaired") }
            "weather" -> { weatherShift += Weather.SPELL; weatherBase = 0f; scene.weatherAmt = 0f; say("The weather changes") }
            "dry" -> { setTank(0.0); dryWarned = false; if (mode == Mode.FLY) runDry() else say("Tank emptied") }
            "fuel" -> { setTank(1.0); say(if (aboard) "Battleship tank filled" else "Tank filled") }
            "faint" -> if (mode == Mode.WALK) { health = 0.0; hazard = 0.0 } else say("Get out of the ship first")
            "shotdown" -> if (mode == Mode.FLY) destroyed() else say("Take off first")
            "rift" -> if (Universe.rift < 0) say("There's no Rift in the last universe") else if (mode != Mode.FLY) say("Take off first") else {
                // Straight to the edge of the Rift's system (in its galaxy)
                combat.leftSystem()
                course = -1; galaxyCourse = -1; cruise = 0.0; cruising = false; pulsing = false
                switchGalaxy(Universe.rift)
                enter(Galaxy.CORE)
                arrive()
                say("At the Rift, in ${Galaxy.galaxyName}")
            }
            "space" -> if (mode != Mode.FLY) say("Take off first") else {
                val b = near ?: scene.bodies.first()
                val up = V3(pos.x - b.pos.x, pos.y - b.pos.y, pos.z - b.pos.z).norm()
                pos.set(b.pos).add(up, b.R + b.spec.airHeight + 25_000)
                frame.look(V3().cross(up, frame.right).norm().let { if (it.len() < 0.5) frame.fwd else it }, up)
                say("Out in space")
            }
            "animals" -> lineup(true)
            "plants" -> lineup(false)
            "clearmodels" -> {
                val b = near
                if (b == null) say("Get close to a world first") else {
                    b.fauna?.clearLine(); b.foliage?.clearLine(); say("Model rows cleared")
                }
            }
            "worlds" -> nextWorld()
            "dust" -> {
                val cloud = scene.system?.dust?.minByOrNull { pos.dist(V3(it.x, it.y, it.z)) }
                if (cloud == null) say("This system has no dust clouds")
                else if (mode != Mode.FLY) say("Take off first")
                else {
                    pulsing = false; cruising = false
                    pos.set(cloud.x, cloud.y, cloud.z)
                    say("Inside a dust cloud")
                }
            }
            "leviathan" -> goToLeviathan()
            "wormhole" -> goToWormhole()
        }
    }

    /** Drops the test ship beside a leviathan. Jumps to a system that has one if this one does not. */
    private fun goToLeviathan() {
        if (mode == Mode.WARP || mode == Mode.DOCKED) { say("Not while doing that"); return }
        val target = if (Leviathans.has(system)) system else Leviathans.nearest(system)
        if (target < 0) { say("No leviathan in this galaxy"); return }
        if (target != system) {
            combat.leftSystem()
            course = -1; galaxyCourse = -1; cruise = 0.0; cruising = false; pulsing = false; superOn = false
            inTube = false
            enter(target)
        }
        mode = Mode.FLY
        leviAng = 0.0
        val a = Leviathans.anchor(target)
        pos.set(a.x + 4200.0, a.y + 30.0, a.z + 280.0)
        frame.look(V3(0.0, -0.08, -1.0), V3(0.0, 1.0, 0.0))
        speed = 30.0
        vel.set(frame.fwd).scale(speed)
        gear = 0.0
        snapCamera()
        say("Beside a leviathan in ${Galaxy.name(target)}. It will not attack you.")
    }

    /** Drops the test ship just outside a wormhole mouth, facing into it. */
    private fun goToWormhole() {
        if (mode == Mode.WARP || mode == Mode.DOCKED) { say("Not while doing that"); return }
        var dest = system
        var mouth = Highways.mouth(system)
        if (mouth == null) {
            val pair = Highways.pairs().firstOrNull()
            if (pair == null) {
                if (Highways.introA < 0) Highways.pin(system) else Highways.markOpened()
            }
            val jump = Highways.pairs().firstOrNull()
            if (jump != null && Highways.mouth(system) == null) {
                dest = jump.first
                combat.leftSystem()
                course = -1; galaxyCourse = -1; cruise = 0.0; cruising = false; pulsing = false; superOn = false
                inTube = false
                enter(dest)
            }
            mouth = Highways.mouth(dest)
        }
        if (mouth == null) { say("No wormhole could be placed"); return }
        mode = Mode.FLY
        inTube = false
        val len = kotlin.math.sqrt(mouth.x * mouth.x + mouth.y * mouth.y + mouth.z * mouth.z).coerceAtLeast(1.0)
        val nx = mouth.x / len; val ny = mouth.y / len; val nz = mouth.z / len
        val back = Highways.MOUTH + 120.0
        pos.set(mouth.x - nx * back, mouth.y - ny * back, mouth.z - nz * back)
        frame.look(V3(nx, ny, nz), V3(0.0, 1.0, 0.0))
        speed = 20.0
        vel.set(frame.fwd).scale(speed)
        gear = 0.0
        snapCamera()
        say("At the wormhole to ${Galaxy.name(mouth.other)}. Fly forward to go through.")
    }

    /** The world under you, close enough to stand the models on. */
    private fun lineup(animals: Boolean) {
        val b = near
        if (b == null || b.altitude(pos) > 600) { say("Land, or fly low over a world, first"); return }
        val rel = V3(pos.x - b.pos.x, pos.y - b.pos.y, pos.z - b.pos.z)
        if (animals) {
            val f = b.fauna ?: Fauna(b).also { b.fauna = it }
            f.lineUp(rel)
            say("Every animal is lined up ahead. Get out and walk up to them.")
        } else {
            val f = b.foliage ?: Foliage(b).also { b.foliage = it }
            f.lineUp(rel.x, rel.y, rel.z)
            say("Every plant and rock is lined up ahead.")
        }
    }

    /** Puts you low over the next kind of world in this system, so you can see what grows there. */
    private fun nextWorld() {
        if (mode == Mode.WARP || mode == Mode.DOCKED) { say("Not while you're travelling"); return }
        val kinds = Kind.values()
        val k = kinds[worldPick % kinds.size]
        worldPick++
        val b = scene.bodies.firstOrNull { it.spec.kind == k && !it.spec.moon }
            ?: scene.bodies.firstOrNull { it.spec.kind == k }
        if (b == null) { say("No ${k.label} in this system"); return }
        if (mode == Mode.WALK) { eva = false; mode = Mode.FLY }
        pulsing = false; cruising = false
        val up = V3(b.pos.x, b.pos.y, b.pos.z)
        if (up.len() < 1.0) up.set(0.0, 1.0, 0.0) else up.norm()
        val h = b.world.height(up.x, up.y, up.z, 2f).toDouble()
        pos.set(b.pos).add(up, b.R + h + 350)
        val nose = V3(-up.x, -up.y, -up.z)
        frame.look(nose, V3(0.0, 1.0, 0.0))
        say("${b.spec.name}: ${k.label}. ${b.spec.weather}")
    }

    /** The asteroid field's rocks near you. */
    val asteroids = Asteroids()
    private var inBelt = false
    private var inMeteors = false
    private var inRocks = false

    // ---- Survival: your suit's hazard protection and life support, your health, the ship's launch fuel ----
    var hazard = 1.0; private set
    var life = 1.0; private set
    var health = 1.0; private set
    var launchFuel = 1.0; private set
    /** What the world's doing to you out there ("" when nothing: it's safe). */
    var hazardName = ""; private set
    private var warned = 0

    /** How fast this world wears down your hazard protection out on foot (a fraction a second), and why. */
    private fun hazardOf(b: Body): Pair<String, Double> {
        val sp = b.spec
        val base = when {
            !sp.hasAir -> "No air" to 1.0 / 240
            sp.kind == Kind.VOLCANIC || sp.kind == Kind.SCORCHED -> "Extreme heat" to 1.0 / 150
            sp.kind == Kind.FROZEN || sp.kind == Kind.GLACIAL -> "Freezing cold" to 1.0 / 180
            sp.kind == Kind.TOXIC -> "Toxic air" to 1.0 / 160
            sp.kind == Kind.FUNGAL -> "Spores" to 1.0 / 260
            sp.kind == Kind.EXOTIC -> "Radiation" to 1.0 / 220
            sp.kind == Kind.DESERT -> "Heat" to 1.0 / 320
            else -> "" to 0.0
        }
        // Storms make it much worse
        val storm = scene.weatherBody === b && scene.weather in intArrayOf(Weather.STORM, Weather.BLIZZARD, Weather.DUST, Weather.ASH, Weather.ACID)
        return if (storm && base.second > 0) (base.first + " storm") to base.second * 2.5 else if (storm) "Storm" to 1.0 / 400 else base
    }

    /** On foot, your suit wears down; aboard the ship it all recharges. Run out and you lose consciousness. */
    private fun survival(b: Body, dt: Double) {
        if (mode == Mode.WALK) {
            val (name, rate) = hazardOf(b)
            hazardName = name
            hazard = max(0.0, hazard - rate * dt / suitLast())
            life = max(0.0, life - dt / (900.0 * suitLast()))
            if (hazard <= 0 || life <= 0) health = max(0.0, health - dt / 35.0)
            val low = minOf(hazard, life)
            if (low < 0.25 && warned < 1) { warned = 1; say(if (hazard < life) "Hazard protection low: get back to your ship" else "Life support low: get back to your ship") }
            if (health < 0.4 && warned < 2) { warned = 2; say("Your suit's failing: you're taking damage!") }
            if (health <= 0 && deathT < 0) {
                // Out cold: you slump to the ground (see deathStep), and come round at your ship
                deathT = 0.0; deathKind = 1; deathAt.set(walkPos)
                event("blackout")
            }
        } else {
            hazardName = ""
            hazard = min(1.0, hazard + dt / 6.0); life = min(1.0, life + dt / 6.0); health = min(1.0, health + dt / 10.0)
            if (hazard > 0.5 && life > 0.5) warned = 0
            if (mode == Mode.DOCKED) launchFuel = 1.0
        }
    }

    /** Taking off burns launch fuel: refuelled from your cargo (three of whatever you have most of) when it runs low. */
    private fun launchOk(): Boolean {
        if (launchFuel >= LAUNCH_COST) { launchFuel -= LAUNCH_COST; return true }
        synchronized(lock) {
            val k = cargo.indices.maxByOrNull { cargo[it] } ?: -1
            if (k >= 0 && cargo[k] >= 3) {
                cargo[k] -= 3; launchFuel = 1.0 - LAUNCH_COST
                say("Launch thrusters refuelled with 3 ${Trade.RES[k].name}")
                return true
            }
            if (creditsN >= 200) {
                creditsN -= 200; launchFuel = 1.0 - LAUNCH_COST
                say("No crystals to refuel with: an emergency refuel cost 200 cr (mine crystals to refuel for free)")
                return true
            }
        }
        // (never stranded: with nothing to pay with, the thrusters scrape together enough to go)
        say("Launch thrusters nearly dry: mine crystals to refuel them")
        return true
    }

    private var stepT = 0.0

    // ---- Ship fuel, and the fuel cab ----
    /** The small ship's tank (0..1). The battleship does not share it. */
    var shipFuel = 1.0; private set
    /** How fast the tank you're flying on is draining right now (share of a tank a second; 0 when it isn't). */
    var burnRate = 0.0; private set
    /** The battleship's own tank (0..1). It stays full when you board from an empty starship. */
    var cvFuel = 1.0; private set
    /** The tank of whichever ship you are flying. */
    fun tank() = if (aboard) cvFuel else shipFuel
    private fun setTank(v: Double) {
        val n = v.coerceIn(0.0, 1.0)
        if (aboard) cvFuel = n else shipFuel = n
    }
    /** The battleship drinks more. The small ship's usual rate is unchanged. */
    private fun fuelUse() = fuelThrift() * if (aboard) 1.1 else 1.0
    /** The fuel cab coming, alongside or leaving (null: none). */
    var cab: FuelCab? = null; private set
    private var dryWarned = false
    private var cabFrom = 0.0
    private var cabWaiting = false
    /** The cab's holding off until a fight's over. */
    val cabHeld get() = cabWaiting

    /** Bigger, heavier ships burn a little more. */
    private fun fuelThrift() = when (design) { 2 -> 1.15; 3 -> 0.9; else -> 1.0 }

    /** The tank's run dry: the pulse and the cruise stop; out in space, the offer of a fuel cab. */
    private fun runDry() {
        if (pulsing) pulsing = false
        if (cruising) { cruising = false; cruiseCharge = 0.0 }
        if (!dryWarned) {
            dryWarned = true
            say(if (inAir) "Out of fuel! Your engines have cut out: glide down, land and REFUEL with something you've mined"
                else "Out of fuel! Your engines have cut out and you're drifting to a stop")
            event("outoffuel")
        }
    }

    /** What a fuel cab costs to call (a fill-up is included). */
    val cabPrice get() = CAB_PRICE

    /** Why a fuel cab can't be called now ("" if it can). */
    fun cabOk(): String = when {
        cab != null -> "A fuel cab's already on its way"
        mode != Mode.FLY -> "Fuel cabs come out to ships in space"
        inAir || scene.bodies.any { it.altitude(pos) < it.spec.airHeight + 3000 } -> "Fly up out of the air: fuel cabs come out to ships in space"
        tank() > 0.6 -> "Your tank's more than half full"
        else -> ""
    }

    /** Calls a fuel cab (it charges when the hose connects). */
    private fun callCab() {
        val why = cabOk()
        if (why.isNotEmpty()) { say(why); return }
        cab = FuelCab()
        say("Fuel cab on its way: it'll be alongside in about ${FuelCab.ARRIVE.toInt()} seconds")
        event("cabcall")
    }

    private fun cabStep(dt: Double) {
        if (input.cab) callCab()
        val c = cab
        if (c == null) { scene.cab = null; return }
        // Gone back (you landed, docked, jumped or were shot down): no charge unless it had already started filling
        if (mode != Mode.FLY && c.phase != FuelCab.Phase.LEAVING && c.phase != FuelCab.Phase.GONE) {
            cab = null; scene.cab = null
            if (c.phase == FuelCab.Phase.CALLED || c.phase == FuelCab.Phase.INBOUND) say("The fuel cab turned back")
            return
        }
        // Pirates about: it holds off (out of sight, or where it is) until the fight's over
        if ((combat.pirates.isNotEmpty() || combat.battleship != null) && (c.phase == FuelCab.Phase.CALLED || c.phase == FuelCab.Phase.INBOUND)) {
            if (!cabWaiting) { cabWaiting = true; say("The fuel cab will come in once the fight's over") }
            scene.cab = c
            return
        }
        if (cabWaiting) { cabWaiting = false; if (c.phase == FuelCab.Phase.INBOUND) say("The fuel cab's coming in again") }
        when (c.step(dt, pos, frame)) {
            "drop" -> { say("The fuel cab's dropped out of hyperspace: it's on its way in"); event("cabdrop") }
            "alongside" -> { say("The fuel cab's alongside: hold still while it connects"); event("cabhook") }
            "connected" -> {
                cabFrom = tank()
                val paid: Int
                synchronized(lock) { paid = min(creditsN, CAB_PRICE); creditsN -= paid }
                say(if (paid >= CAB_PRICE) "Hose connected: filling up (-$paid cr)" else "Hose connected: filling up. The driver took what you had (-$paid cr)")
                event("cabfill")
            }
            "full" -> { setTank(1.0); say(if (aboard) "Battleship tank full: the hose is coming back in" else "Tank full: the hose is coming back in") }
            "stowed" -> { say("All done: you're free to fly. Safe travels!"); event("reward") }
            "jump" -> event("cabjump")
            "gone" -> cab = null
        }
        if (c.phase == FuelCab.Phase.FILLING) setTank(cabFrom + (1 - cabFrom) * c.fill)
        scene.cab = cab
    }

    /** Docked: the station fills your tank (at its price; as much as you can pay for). */
    private fun stationRefuel() {
        if (shipFuel >= 0.995) return
        synchronized(lock) {
            val want = 1.0 - shipFuel
            val cost = kotlin.math.ceil(want * FUEL_PRICE).toInt()
            val pay = min(creditsN, cost)
            if (pay <= 0) { say("No credits to refuel with"); return }
            shipFuel = if (pay >= cost) 1.0 else shipFuel + pay / FUEL_PRICE
            creditsN -= pay
            say("Refuelled to ${(shipFuel * 100).toInt()}% (-$pay cr)")
        }
    }

    /** Landed: tops up the tank from what you've mined (a quarter of a tank from 5 of one thing: dug minerals first, crystals if that's all you have). */
    private fun refuelFromCargo() {
        if (shipFuel >= 0.995) { say("Your tank's full"); return }
        synchronized(lock) {
            val minerals = cargo.indices.filter { !Trade.RES[it].crystal && cargo[it] >= REFUEL_UNITS }
            val crystals = cargo.indices.filter { Trade.RES[it].crystal && cargo[it] >= REFUEL_UNITS }
            val k = minerals.maxByOrNull { cargo[it] } ?: crystals.maxByOrNull { cargo[it] } ?: -1
            if (k < 0) { say("Refuelling takes $REFUEL_UNITS of something you've mined: dig some ground or mine crystals first"); return }
            cargo[k] -= REFUEL_UNITS
            shipFuel = min(1.0, shipFuel + REFUEL_AMOUNT)
            say("Refuelled with $REFUEL_UNITS ${Trade.RES[k].name}: tank ${(shipFuel * 100).toInt()}%")
        }
        event("collect")
    }

    // ---- Places to find on worlds: supply pods, abandoned outposts, crashed ships and ancient monoliths ----
    /** The places near you on the world below (found off the game's thread as you go; read on the drawing thread). */
    val places = ArrayList<Place>()
    private var placesBody: Body? = null
    private val placesAt = V3()
    private var placesBusy = false
    private class PlaceSearch(val body: Body, val at: V3, val list: List<Place>)
    private val placesDone = java.util.concurrent.atomic.AtomicReference<PlaceSearch?>(null)
    /** The place you've marked (its key; -1 for none), and on which world ("system:planet"). */
    var trackedPlace = -1L; private set
    private var trackedWorld = ""
    /** The unused place close enough to use, on foot (null: none). */
    var placeHere: Place? = null; private set

    /** How much longer your suit's hazard protection and life support last, and your jetpack's burst. */
    fun suitLast(): Double = 1.0 + SUIT_STEP * suitLevel
    fun jetLast(): Double = 1.0 + JET_STEP * jetLevel

    fun placeUsed(pl: Place): Boolean = near?.let { usedPlaces[editKey(it)]?.contains(pl.key) } ?: false
    fun placeCharted(pl: Place): Boolean = near?.let { chartedPlaces[editKey(it)]?.contains(pl.key) } ?: false
    /** The button for the place you're at ("" when there's none). */
    fun placeAction(): String = placeHere?.let { Places.ACTION[it.kind] } ?: ""

    /**
     * Keeps [places] to the ones round you on world [b] (near its ground: on foot, landed, or flying low), searching
     * again on a worker thread after you've moved a few hundred metres; finds the one you can use; uses it when asked.
     */
    private fun placesStep(b: Body, p: V3) {
        val low = mode == Mode.WALK || mode == Mode.LANDED || mode == Mode.LANDING || mode == Mode.TAKEOFF ||
            (mode == Mode.FLY && !inTube && b.aboveGround(p) < PLACES_ALT)
        if (!low || eva) {
            if (places.isNotEmpty()) { places.clear(); scene.places = emptyList() }
            placesBody = null; placeHere = null
            input.usePlace = false
            return
        }
        // A finished search for this world: take it
        placesDone.getAndSet(null)?.let { r ->
            placesBusy = false
            if (r.body === b) {
                places.clear(); places.addAll(r.list)
                scene.places = ArrayList(r.list)
                placesBody = b; placesAt.set(r.at)
                showUsed(b)
            }
        }
        val lx = p.x - b.pos.x; val ly = p.y - b.pos.y; val lz = p.z - b.pos.z
        if (!placesBusy && (placesBody !== b || placesAt.dist(V3(lx, ly, lz)) > PLACES_MOVE)) {
            placesBusy = true
            val at = V3(lx, ly, lz)
            PLACE_POOL.execute {
                val out = ArrayList<Place>()
                try { Places.near(b, at, out) } catch (_: Exception) { out.clear() }
                placesDone.set(PlaceSearch(b, at, out))
            }
        }
        if (placesBody !== b) { placeHere = null; return }
        val used = usedPlaces[editKey(b)]
        // The one you're standing at
        placeHere = if (mode == Mode.WALK) {
            val wl = V3(walkPos.x - b.pos.x, walkPos.y - b.pos.y, walkPos.z - b.pos.z)
            places.firstOrNull { pl -> (used == null || pl.key !in used) && wl.dist(pl.local) < Places.REACH[pl.kind] }
        } else null
        if (input.usePlace) {
            input.usePlace = false
            placeHere?.let { usePlace(b, it) }
        }
        if (placeHere != null) tip("useplace", "You're at a ${placeHere!!.name.lowercase()}: tap ${Places.ACTION[placeHere!!.kind].replace('\n', ' ')}")
    }

    /** Tells the drawing which places on [b] have been used (their lamps and glyphs dim). */
    private fun showUsed(b: Body) { scene.placesUsed = usedPlaces[editKey(b)]?.let { HashSet(it) } ?: emptySet() }

    /** Waits (up to [ms]) for the places round you to be found: for tests, which can't wait a frame at a time. */
    fun placesNow(ms: Long = 3000): List<Place> {
        val until = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < until) {
            val b = near ?: break
            placesStep(b, if (mode == Mode.WALK) walkPos else pos)
            if (placesBody === b && !placesBusy) break
            Thread.sleep(5)
        }
        return places
    }

    /** Marks (or unmarks) the place at [i] in [places]: its marker stays up wherever you go on this world. */
    private fun markPlace(i: Int) {
        val b = near ?: return
        val pl = places.getOrNull(i) ?: return
        if (trackedPlace == pl.key) { trackedPlace = -1L; trackedWorld = ""; say("Marker cleared"); return }
        trackedPlace = pl.key; trackedWorld = editKey(b)
        val at = V3(b.pos.x + pl.local.x, b.pos.y + pl.local.y, b.pos.z + pl.local.z)
        val from = if (mode == Mode.WALK) walkPos else pos
        say("Marked: ${pl.name.lowercase()}, ${Units.dist(at.dist(from))} away. Its marker stays up")
    }

    /** The place you're marking, if it's on this world and still in reach of the search (null: none). */
    fun trackedIndex(): Int {
        val b = near ?: return -1
        if (trackedPlace < 0 || trackedWorld != editKey(b)) return -1
        return places.indexOfFirst { it.key == trackedPlace }
    }

    /** Opens the pod, reads the terminal, salvages the wreck or touches the stone: what it gives you, once. */
    private fun usePlace(b: Body, pl: Place) {
        val key = editKey(b)
        val set = usedPlaces.remove(key) ?: HashSet()
        if (pl.key in set) { usedPlaces[key] = set; return }
        set.add(pl.key); usedPlaces[key] = set
        while (usedPlaces.size > 64) usedPlaces.remove(usedPlaces.keys.first())
        showUsed(b)
        if (trackedPlace == pl.key) { trackedPlace = -1L; trackedWorld = "" }
        val seed = b.spec.seed xor (pl.key * 0x2545F491L)
        fun roll(k: Int) = Trade.hash01(seed + k * 7919L)
        event("collect")
        when (pl.kind) {
            Places.POD -> {
                hazard = 1.0; life = 1.0
                if (suitLevel < SUIT_MAX) {
                    suitLevel++
                    say("Supply pod: a suit upgrade, fitted. Hazard protection and life support last ${pct(suitLast())} longer now (level $suitLevel of $SUIT_MAX)")
                } else {
                    synchronized(lock) { creditsN += 250 }
                    say("Supply pod: your suit's fully upgraded, so you take its supplies: +250 cr. Suit recharged")
                }
            }
            Places.OUTPOST -> {
                val cr = 150 + (roll(1) * 250).toInt()
                synchronized(lock) { creditsN += cr }
                say("Outpost terminal: +$cr cr in unclaimed wages. The last log: ${Places.log(seed)}")
                // Its map: the other places round here, marked for you
                val chart = chartedPlaces.remove(key) ?: HashSet()
                var n = 0
                for (o in places) if (o.key != pl.key && o.key !in set && chart.add(o.key)) n++
                chartedPlaces[key] = chart
                while (chartedPlaces.size > 64) chartedPlaces.remove(chartedPlaces.keys.first())
                say(if (n > 0) "Its map shows $n more ${if (n == 1) "place" else "places"} nearby: they're marked now" else "Its map shows nothing else nearby you haven't found")
            }
            Places.WRECK -> {
                val res = intArrayOf(9, 10, 11)[(roll(2) * 3).toInt().coerceIn(0, 2)]
                val cr = 120 + (roll(3) * 180).toInt()
                val want = 4 + (roll(4) * 5).toInt()
                val got = synchronized(lock) { val g = min(want, capacity - cargo.sum()).coerceAtLeast(0); cargo[res] += g; creditsN += cr + (want - g) * Trade.RES[res].value; g }
                say(if (got > 0) "Salvaged from the wreck: +$got ${Trade.RES[res].name} and +$cr cr of parts  ·  cargo ${cargoUsed}/$capacity"
                    else "Salvaged from the wreck: your hold's full, so you sold the ${Trade.RES[res].name} to a passing trader: +${cr + want * Trade.RES[res].value} cr")
            }
            Places.MONOLITH -> {
                val (w, meaning) = Places.word(seed)
                if (jetLevel < JET_MAX) {
                    jetLevel++
                    say("The glyphs flare. A word of the old tongue: \"$w\", $meaning. Your jetpack hums: it lasts ${pct(jetLast())} longer now (level $jetLevel of $JET_MAX)")
                } else {
                    synchronized(lock) { creditsN += 300 }
                    say("The glyphs flare. A word of the old tongue: \"$w\", $meaning. A cache opens at the stone's foot: +300 cr")
                }
            }
        }
    }

    private fun pct(k: Double) = "${((k - 1.0) * 100).roundToInt()}%"

    // ---- The scanner: a pulse that shows the crystals and animals round you for a while ----
    /** Seconds the "new world" card stays up. */
    var findAge = 99.0
    /** Seconds since the last scan (it shows things for [SCAN_SHOWS] seconds), and until the next can be made. */
    var scanAge = 99.0; private set
    var scanCd = 0.0; private set
    val scanCentre = V3()
    /** What the analysis visor is showing: the world's tally, and the last thing uploaded. */
    var survey = ""
    var surveyNote = ""

    private fun scanStep(dt: Double) {
        scanAge += dt; scanCd = max(0.0, scanCd - dt); findAge += dt
        scene.scanAge = scanAge.toFloat(); scene.scanCentre.set(scanCentre)
        scene.crystalGlow = if (scanAge < SCAN_SHOWS) (min(1.0, scanAge / 0.6) * min(1.0, (SCAN_SHOWS - scanAge) / 3.0)).toFloat() else 0f
        if (!input.scan) return
        input.scan = false
        // (from the ship too, landed or flying: you can't get out now, so the scanner works from the cockpit)
        if (mode != Mode.WALK && mode != Mode.FLY && mode != Mode.LANDED) { say("Not while doing that"); return }
        if (scanCd > 0) { say("Scanner recharging: ${scanCd.toInt() + 1} s"); return }
        val b = near
        val at = if (mode == Mode.WALK) walkPos else pos
        val low = b != null && b.altitude(at) < (if (b.spec.hasAir) b.spec.airHeight + 2500 else 4000.0)
        scanAge = 0.0; scanCd = SCAN_COOLDOWN; scanCentre.set(at)
        event("scan")
        if (b != null && (mode == Mode.WALK || low)) say(surveyWorld(b, at))
        else { survey = "Worlds are marked"; surveyNote = "Tap one to fly toward it"; say(surveyNote) }
    }

    /** How far a scan reaches: on foot, or (further) from the ship. */
    fun scanReach(): Double = if (mode == Mode.WALK) SCAN_RANGE else SHIP_SCAN_RANGE

    /** One scan, in the style of an analysis visor: tag the creatures in range, and one new plant of this world. */
    private fun surveyWorld(b: Body, at: V3): String {
        val f = b.fauna ?: Fauna(b).also { b.fauna = it }
        val rel = V3(at.x - b.pos.x, at.y - b.pos.y, at.z - b.pos.z)
        if (b.spec.hasAir && b.altitude(at) < 800) f.update(0.0, rel, mode == Mode.WALK)
        val range = scanReach()
        var credits = 0
        var newFauna = 0
        var newFlora = 0
        for (c in f.near) {
            if (c.pos.dist(rel) > range) continue
            val key = "$system:${b.spec.index}:${c.species.index}"
            if (foundFauna.add(key)) {
                credits += (120 + c.species.size * 90).toInt()
                newFauna++
            }
        }
        val kinds = floraKinds(b.spec)
        for (k in kinds) {
            val key = "$system:${b.spec.index}:$k"
            if (foundFlora.add(key)) {
                credits += 80
                newFlora++
                break
            }
        }
        if (credits > 0) { synchronized(lock) { creditsN += credits }; event("reward") }
        refreshSurvey(b)
        val faunaMax = f.species.size
        var floraN = 0
        for (k in kinds) if ("$system:${b.spec.index}:$k" in foundFlora) floraN++
        surveyNote = when {
            newFauna + newFlora == 0 -> if (faunaMax == 0 && kinds.isEmpty()) b.spec.name else "Plants $floraN of ${kinds.size} · nothing new"
            else -> "Plants $floraN of ${kinds.size} · +$credits credits"
        }
        return when {
            faunaMax == 0 && kinds.isEmpty() -> "Nothing lives on ${b.spec.name}"
            newFauna + newFlora == 0 -> "Already in your log. $survey. $surveyNote"
            else -> "Added ${listOfNotNull(if (newFauna > 0) "$newFauna animal" + if (newFauna == 1) "" else "s" else null, if (newFlora > 0) "a plant" else null).joinToString(" and ")} (+$credits credits)"
        }
    }

    private fun floraKinds(spec: PlanetSpec): List<Int> {
        val flora = FloraModel.floraOf(spec) ?: return emptyList()
        val out = ArrayList<Int>()
        for (k in flora.trees) if (!FloraModel.isFar(k) && k !in out) out.add(k)
        for (k in flora.shrubs) if (k != FloraModel.ROCK && !FloraModel.isFar(k) && k !in out) out.add(k)
        if (flora.grass && FloraModel.GRASS !in out) out.add(FloraModel.GRASS)
        return out
    }

    private fun refreshSurvey(b: Body) {
        val f = b.fauna
        val faunaMax = f?.species?.size ?: 0
        var faunaN = 0
        if (f != null) for (sp in f.species) if ("$system:${b.spec.index}:${sp.index}" in foundFauna) faunaN++
        val kinds = floraKinds(b.spec)
        var floraN = 0
        for (k in kinds) if ("$system:${b.spec.index}:$k" in foundFlora) floraN++
        survey = "FAUNA $faunaN/$faunaMax   ·   FLORA $floraN/${kinds.size}"
    }

    /** The plants you've logged (system:world:kind). */
    val foundFlora = HashSet<String>()

    /** Tapping a scanned creature's marker: analysed from afar (a new kind is yours). */
    private fun analyse(speciesIndex: Int) {
        val b = near ?: return
        val f = b.fauna ?: return
        val sp = f.species.getOrNull(speciesIndex) ?: return
        val key = "$system:${b.spec.index}:${sp.index}"
        if (foundFauna.add(key)) {
            val reward = (120 + sp.size * 90).toInt()
            synchronized(lock) { creditsN += reward }
            say("New creature discovered: ${sp.name} (+$reward cr)")
            event("reward")
            refreshSurvey(b)
        } else say("${sp.name}: already in your discoveries")
    }

    /** The animals you've found (system:world:species). */
    val foundFauna = HashSet<String>()

    /** Animals round you on the world you're on: they move, and the first time you walk up to a new kind it's yours. */
    private fun faunaStep(b: Body, p: V3, dt: Double) {
        if (!b.spec.hasAir || b.altitude(p) > 900) return
        val f = b.fauna ?: Fauna(b).also { b.fauna = it }
        val rel = V3(p.x - b.pos.x, p.y - b.pos.y, p.z - b.pos.z)
        f.update(dt, rel, mode == Mode.WALK)
        if (mode != Mode.WALK) return
        for (c in f.near) {
            if (c.pos.dist(rel) > 18 + c.species.size * 3) continue
            if (c.pinned) continue
            val key = "$system:${b.spec.index}:${c.species.index}"
            if (foundFauna.add(key)) {
                val reward = (120 + c.species.size * 90).toInt()
                synchronized(lock) { creditsN += reward }
                say("New creature discovered: ${c.species.name} (+$reward cr)")
                event("reward")
                refreshSurvey(b)
            }
        }
    }

    private val wrng = Rng(System.nanoTime())
    private var thunderT = -1.0
    /** How far the weather's set in (0..1) before it thins with height. */
    private var weatherBase = 0f

    /** The weather on the world you're on or flying over: it settles in, changes now and then, and storms throw lightning. */
    private fun weatherStep(b: Body, p: V3, dt: Double) {
        val sc = scene
        sc.lightning = max(0f, sc.lightning - dt.toFloat() * 3f)
        if (thunderT >= 0) { thunderT -= dt; if (thunderT < 0) event("thunder") }
        if (!b.spec.hasAir || b.altitude(p) > b.spec.airHeight * 1.3) { sc.weatherBody = null; sc.weatherAmt = 0f; weatherBase = 0f; return }
        val want = Weather.at(b.spec, sc.time + weatherShift)
        if (sc.weatherBody !== b) { sc.weatherBody = b; sc.weather = want; weatherBase = 0f }
        if (want != sc.weather) {
            weatherBase -= dt.toFloat() * 0.12f
            if (weatherBase <= 0f) { weatherBase = 0f; sc.weather = want; say(TIP + "The weather's turning: ${Weather.NAMES[want].lowercase()}") }
        } else weatherBase = min(1f, weatherBase + dt.toFloat() * 0.1f)
        // Thinner the higher you climb, gone by the top of the air: the sun and the sky come back gently, not all at once
        val top = b.spec.airHeight.toFloat()
        sc.weatherAmt = weatherBase * (1f - smoothF(top * 0.35f, top * 0.95f, b.altitude(p).toFloat()))
        // Lightning in a storm: a flash, a bolt somewhere round you, the thunder a moment later
        if (sc.weather == Weather.STORM && sc.weatherAmt > 0.6f && wrng.d() < dt * 0.1) {
            sc.lightning = 1f
            val up = V3(p.x - b.pos.x, p.y - b.pos.y, p.z - b.pos.z).norm()
            val side = V3().cross(up, if (kotlin.math.abs(up.y) < 0.9) V3(0.0, 1.0, 0.0) else V3(1.0, 0.0, 0.0)).norm()
            val fwd = V3().cross(side, up)
            val a = wrng.d() * 6.283; val d = 900.0 + wrng.d() * 2500.0
            val at = V3(p.x, p.y, p.z).add(side, kotlin.math.cos(a) * d).add(fwd, kotlin.math.sin(a) * d)
            val g = b.aboveGround(at)
            sc.boltAt.set(at).add(up, -g)
            thunderT = d / 1200.0 + 0.3
        }
    }

    /** A jolt to the camera from the fight (firing, hits, explosions nearby). */
    internal fun combatShake(a: Double) { shake = max(shake, a) }
    internal fun combatEvent(e: String) = event(e)
    internal fun isPulsingFar() = cruising

    /** What the cargo's worth at its usual price (pirates come sooner for more). */
    private fun cargoWorth(): Int = synchronized(lock) { cargo.indices.sumOf { cargo[it] * Trade.RES[it].value } }

    /** A pirate shot down: what it was carrying is yours. */
    internal fun pirateDown(r: Rng) {
        kills++
        val cr = 150 + r.int(7) * 50
        val res = Trade.crystal(scene.bodies[r.int(scene.bodies.size)].spec.kind)
        val n = 2 + r.int(5)
        var got = 0
        synchronized(lock) {
            creditsN += cr
            got = min(n, capacity - cargo.sum()).coerceAtLeast(0)
            cargo[res] += got
        }
        say("Pirate destroyed: +$cr cr" + (if (got > 0) ", +$got ${Trade.RES[res].name}" else ""))
        event("reward")
    }

    /** A battleship's turret knocked out ([left] still firing; [exposed]: its reactor's shield is down). */
    internal fun turretDown(left: Int, exposed: Boolean) {
        synchronized(lock) { creditsN += TURRET_REWARD }
        val firstExposed = exposed && left == Combat.TURRETS - Combat.TURRETS_TO_EXPOSE
        say(if (firstExposed) "Turret destroyed: +$TURRET_REWARD cr. The reactor's shield is down! Hit the glowing core at its stern"
            else "Turret destroyed: +$TURRET_REWARD cr ($left left)")
        event("reward")
    }

    /** The battleship's reactor destroyed: the ship breaks up, a huge bounty is yours, and the clans back off. */
    internal fun battleshipDown() {
        kills++
        synchronized(lock) { creditsN += BATTLESHIP_REWARD }
        say("BATTLESHIP DESTROYED: +${"%,d".format(BATTLESHIP_REWARD)} cr. The pirate clans have stopped hunting you")
        event("reward")
    }

    /** What clearing your wanted record costs at a station now (0: nothing to clear). */
    fun bountyCost(): Int = if (combat.heat < 0.5) 0 else BOUNTY_PER_STAR * maxOf(1, combat.stars)

    /** Pays off your record at the station: no longer wanted. */
    fun payBounty(): Boolean = synchronized(lock) {
        val c = bountyCost()
        if (mode != Mode.DOCKED || c == 0 || creditsN < c) return false
        creditsN -= c
        combat.clearRecord()
        say("Your record's clean: the pirate clans have stopped hunting you")
        true
    }

    /** Shot down: the ship blows apart, the world slows, the colour drains away (see [deathStep]); then you're towed in. */
    internal fun destroyed() {
        if (deathT >= 0) return
        eva = false
        deathT = 0.0; deathKind = 0
        deathAt.set(pos); deathFrame.set(frame)
        pulsing = false; cruising = false; cruiseCharge = 0.0
        speed = 0.0; vel.set(0.0, 0.0, 0.0)
        // (the camera starts where it is, then draws back and circles the wreck)
        val rel = V3(scene.cam.x - pos.x, scene.cam.y - pos.y, scene.cam.z - pos.z)
        deathR = rel.len().coerceIn(12.0, 60.0)
        deathAng = kotlin.math.atan2(rel.dot(frame.right), -rel.dot(frame.fwd))
        combat.blasts.add(Blast(V3(pos.x, pos.y, pos.z), 2.4))
        event("destroyed")
    }

    /**
     * Dying, GTA-style (in our own words): time slows to a crawl, the colour drains out of everything, the title
     * comes up; the screen goes dark, and you come round (docked at the station, or by your ship).
     */
    private fun deathStep(dt: Double) {
        deathT += dt
        input.takeLook(look)
        clearOneOffs(); input.missile = false
        // Slow motion: the world sinks to a fifth of its speed
        val slow = dt * (1.0 - 0.8 * smooth(deathT / 0.6))
        scene.time += slow
        combat.stepBlastsOnly(slow)
        val e = smooth(deathT / 3.5)
        if (deathKind == 0) {
            // Drawing back from the wreck and circling it, looking on
            val f = deathFrame
            deathAng += slow * 0.35
            val r = deathR + (65.0 - deathR) * e
            val dir = V3(-f.fwd.x * cos(deathAng) + f.right.x * sin(deathAng), -f.fwd.y * cos(deathAng) + f.right.y * sin(deathAng), -f.fwd.z * cos(deathAng) + f.right.z * sin(deathAng))
            scene.cam.set(deathAt).add(dir, r).add(f.up, 6.0 + 10.0 * e)
            scene.camFrame.look(V3(deathAt.x - scene.cam.x, deathAt.y - scene.cam.y, deathAt.z - scene.cam.z).norm(), f.up)
            scene.shipShown = false
        } else {
            // Slumping to the ground: the view sinks, tips over and drops
            val b = nearest(deathAt)
            val up = V3(deathAt.x - b.pos.x, deathAt.y - b.pos.y, deathAt.z - b.pos.z).norm()
            val k = smooth(deathT / 1.6)
            scene.cam.set(deathAt).add(up, 1.7 - 1.35 * k)
            val right = V3().cross(walkFwd, up).norm()
            val f = rotateAbout(walkFwd, right, walkPitch - 0.9 * k)
            scene.camFrame.look(f, up)
            scene.camFrame.roll(1.1 * k)
            scene.gun = false; scene.beam = 0f
        }
        scene.engine = 0f
        scene.death = smooth(deathT / 1.1).toFloat()
        scene.curtain = smooth((deathT - (DEATH_TIME - 1.0)) / 1.0).toFloat()
        if (deathT >= DEATH_TIME) {
            deathT = -1.0
            scene.death = 0f
            if (deathKind == 0) towedIn() else cameRound()
        }
    }

    /**
     * The last start never got going: you're put safely in this system's station hangar, with everything you had
     * (ship, credits, cargo, missions). Used once, when the app comes back after a start that stalled.
     */
    fun rescueToStation() {
        val sp = scene.stationPos; val sf = scene.stationFwd
        pos.set(sp).add(sf, BAY)
        frame.look(V3(-sf.x, -sf.y, -sf.z), scene.stationUp)
        speed = 0.0; vel.set(0.0, 0.0, 0.0)
        pulsing = false; cruising = false; inTube = false
        mode = Mode.DOCKED; dockT = 1.0
        hangarT = 0.5; leaveT = -1.0; hangarAng = 0.0; scene.hangar = true; scene.curtain = 1f
        scene.shipShown = true
        say("Wanderstar couldn't start where you left off, so you're safe in ${scene.stationName}'s hangar. Everything you had is here.")
    }

    /** After being shot down: towed to the station and mended; you come round in its hangar, your cargo gone. */
    private fun towedIn() {
        synchronized(lock) { cargo.fill(0) }
        val sp = scene.stationPos; val sf = scene.stationFwd
        pos.set(sp).add(sf, BAY)
        frame.look(V3(-sf.x, -sf.y, -sf.z), scene.stationUp)
        speed = 0.0; vel.set(0.0, 0.0, 0.0)
        mode = Mode.DOCKED; dockT = 1.0
        // (in the dark, half way into the hangar: it lightens there, and the station's screen comes up)
        hangarT = 0.5; leaveT = -1.0; hangarAng = 0.0; scene.hangar = true; scene.curtain = 1f
        scene.shipShown = true
        say("Your ship was shot down. The pirates took your cargo; you've been towed to ${scene.stationName} and repaired")
    }

    /** After blacking out on foot: you come round by your ship, having lost half of what you carried. */
    private fun cameRound() {
        synchronized(lock) { for (i in cargo.indices) cargo[i] /= 2 }
        health = 0.5; hazard = 0.5; life = 0.5; warned = 0
        curtainOut = 1.0; scene.curtain = 1f
        if (eva) {
            eva = false
            mode = Mode.FLY
            speed = 0.0
            vel.set(0.0, 0.0, 0.0)
            snapCamera()
            say("You blacked out and came round back in the cockpit. Half your cargo was lost")
        } else {
            mode = Mode.LANDED; orbitYaw = 3.0; orbitPitch = 0.3
            say("You blacked out and came round back at your ship. Half your cargo was lost")
        }
    }

    // ---- Flying between the stars ----
    /** The system you've set course for (-1: none), how far along the way you are (0..1), and whether cruising now. */
    /** A world to head for once [aimSystem] is reached (a planet index, or a nav code; -1 none). */
    @Volatile var aimSystem = -1
    @Volatile var aimNav = -1

    fun aimAt(system: Int, nav: Int) { aimSystem = system; aimNav = nav }
    fun clearAim() { aimSystem = -1; aimNav = -1 }

    @Volatile var course = -1; private set
    @Volatile var cruise = 0.0; private set
    @Volatile var cruising = false; private set
    private var cruiseCharge = 0.0
    /** The super pulse is lining up / carrying you (it steers onto the course by itself). */
    private var superOn = false
    private var superAmt = 0.0
    /** The super pulse is on (lining up or crossing). */
    val superPulsing get() = superOn
    /** Seconds still to go on the course at the speed you're crossing now. */
    fun cruiseLeftSeconds() = cruiseTime() * (1 - cruise) / (if (superOn) SUPER_SPEED else 1.0)
    /** Seconds and fuel (share of a tank) for [ly] light years by super pulse. */
    fun superSeconds(ly: Double) = cruiseSeconds(ly) / SUPER_SPEED
    fun superFuel(ly: Double) = cruiseFuel(ly) * SUPER_BURN / SUPER_SPEED
    private var cruiseAmt = 0.0
    private var flashT = 0.0

    /** A course to another galaxy (-1: none). */
    @Volatile var galaxyCourse = -1; private set
    /** Any course set (to a star here, or another galaxy). */
    val courseOn get() = course >= 0 || galaxyCourse >= 0

    fun courseName(): String = when {
        galaxyCourse >= 0 -> Universe.name(galaxyCourse)
        course >= 0 -> Galaxy.name(course)
        mysteryHeading() -> "Mysterious movement"
        else -> ""
    }

    /** Which way the course lies: the star (the sky's stars are where they really are), or the other galaxy. */
    fun courseDir(to: Int = course): V3 {
        if (galaxyCourse >= 0 && (to == course || to < 0)) {
            val g = galaxyCourse
            return V3((Universe.x[g] - Universe.x[galaxy]).toDouble(), (Universe.y[g] - Universe.y[galaxy]).toDouble(), (Universe.z[g] - Universe.z[galaxy]).toDouble()).norm()
        }
        val dest = when {
            to >= 0 -> to
            mysteryHeading() -> mystery
            else -> -1
        }
        if (dest !in 0 until Galaxy.COUNT || dest == system) return V3(frame.fwd.x, frame.fwd.y, frame.fwd.z)
        val dx = (Galaxy.x[dest] - Galaxy.x[system]).toDouble(); val dy = (Galaxy.y[dest] - Galaxy.y[system]).toDouble(); val dz = (Galaxy.z[dest] - Galaxy.z[system]).toDouble()
        return V3(dx, dy, dz).norm()
    }

    /** Light years to the course's end (all of it). */
    private fun courseLy(): Double = when {
        galaxyCourse >= 0 -> Universe.distance(galaxy, galaxyCourse) * 1e6
        course >= 0 -> Galaxy.distance(system, course).toDouble()
        mysteryHeading() -> Galaxy.distance(system, mystery).toDouble()
        else -> 0.0
    }

    /** Seconds of cruising for [ly] light years: longer for farther, but never more than a few minutes. */
    fun cruiseSeconds(ly: Double) = 10.0 + 22.0 * kotlin.math.log10(1.0 + ly / 5.0)

    /** How much of a tank cruising [ly] light years burns. */
    fun cruiseFuel(ly: Double) = cruiseSeconds(ly) * CRUISE_BURN * fuelThrift()

    /** A note on the fuel a cruise of [ly] needs. [superOk] adds the super-pulse cost, only when a super pulse can make that trip. */
    private fun fuelNote(ly: Double, superOk: Boolean): String {
        val need = cruiseFuel(ly)
        return if (need > tank() + 0.005) " It takes ${if (need < 0.01) "" else "about "}${tankPct(need)} of a tank and you have ${(tank() * 100).toInt()}%: refuel first, or call a fuel cab if you run dry"
        else " It takes ${if (need < 0.01) "" else "about "}${tankPct(need)} of a tank" +
            (if (superOk) " (${tankPct(need * SUPER_BURN / SUPER_SPEED)} by super pulse)" else "")
    }

    /** Seconds of cruising for the whole course (or to system [to]). */
    fun cruiseTime(to: Int = course) = if (to == course) cruiseSeconds(courseLy()) else cruiseSeconds(Galaxy.distance(system, to).toDouble())

    /** Light years still to go on the course. */
    fun courseLeft() = courseLy() * (1 - cruise)

    /** Out of any air, pulsing toward the course: the cruise starts, carries you there, then drops you at the edge. */
    private fun cruiseStep(dt: Double, inAir: Boolean) {
        val heading = courseOn || mysteryHeading()
        if (heading && pulsing && !inAir && !inTube) {
            val want = courseDir()
            val steer = if (input.autoPilot) aroundObstacles(V3(pos.x, pos.y, pos.z).add(want, 1e10)) else want
            val onLine = superOn || frame.fwd.dot(want) > cos(0.17) || frame.fwd.dot(steer) > cos(0.22)
            if (!cruising) {
                if (onLine) {
                    cruiseCharge += dt
                    if (cruiseCharge > (if (superOn) 0.6 else 1.2)) {
                        cruising = true; event("cruise")
                        say(when {
                            superOn && galaxyCourse >= 0 -> "Intergalactic super pulse: heading for ${courseName()}. It uses more fuel."
                            superOn -> "Super pulse: heading for ${courseName()}. It uses more fuel."
                            galaxyCourse >= 0 -> "Intergalactic cruise: heading for ${courseName()}"
                            else -> "Interstellar cruise: heading for ${courseName()}"
                        })
                    }
                } else cruiseCharge = 0.0
            } else if (!superOn && !input.autoPilot && frame.fwd.dot(want) < cos(0.5) && frame.fwd.dot(steer) < cos(0.5)) {
                cruising = false; cruiseCharge = 0.0
                say("Course lost: turn back toward ${courseName()}")
            } else {
                cruise += dt / cruiseTime() * (if (superOn) SUPER_SPEED else 1.0)
                if (cruise >= 1.0) arriveByCruise()
            }
        } else if (cruising) {
            cruising = false; cruiseCharge = 0.0
            say("Stopped between the stars: ${lyText(courseLeft())} to go")
        }
        cruiseAmt += ((if (cruising) 1.0 else 0.0) - cruiseAmt) * min(1.0, dt * 1.5)
        superAmt += ((if (superOn) 1.0 else 0.0) - superAmt) * min(1.0, dt * 2.0)
    }

    /** At the edge of the new system (in another galaxy, if that was the course), still pulsing, facing in. */
    private fun arriveByCruise() {
        combat.leftSystem()
        val left = system
        val dir = courseDir(if (course >= 0 || galaxyCourse >= 0) course else mystery)
        val toGalaxy = galaxyCourse
        val mysteryHop = toGalaxy < 0 && course < 0 && mysteryHeading()
        val to: Int
        if (toGalaxy >= 0) {
            switchGalaxy(toGalaxy)
            to = Galaxy.outskirts(Rng(System.nanoTime()))
        } else if (course >= 0) to = course
        else to = mystery
        enter(to)
        highwayNote = if (toGalaxy < 0) Highways.noteLeave(left) else null
        val edge = scene.bodies.maxOf { it.pos.len() + it.reach } + 60_000
        pos.set(dir).scale(-edge)
        frame.look(dir, if (abs(dir.y) < 0.9) V3(0.0, 1.0, 0.0) else V3(1.0, 0.0, 0.0))
        snapCamera()
        speed = PULSE_SPEED * 0.5; vel.set(frame.fwd).scale(speed)
        pulsing = true; pulseFar = true
        if (!mysteryHop) { course = -1; galaxyCourse = -1 }
        cruise = 0.0; cruising = false; cruiseCharge = 0.0
        flashT = 0.6
        event("jump")
        val note = highwayNote
        highwayNote = null
        val base = if (toGalaxy >= 0) "Welcome to ${Galaxy.galaxyName}: arrived at ${sys.name}" else "Arrived: ${sys.name} (${sys.planets.size} worlds)"
        say(if (note.isNullOrEmpty()) base else "$base. $note")
    }

    /** Sets (or clears, with -1) the course to fly to another system. A new one replaces the old, even mid-cruise. */
    private fun setCourse(to: Int) {
        if (to <= -1000) { setGalaxyCourse(-1000 - to); return }
        if (to < 0 || to == system) { if (courseOn) say("Course cleared"); course = -1; galaxyCourse = -1; cruise = 0.0; cruising = false; clearAim(); return }
        val changed = to != course || galaxyCourse >= 0
        if (changed) {
            course = to; galaxyCourse = -1; cruise = 0.0; cruising = false; cruiseCharge = 0.0
            nav = -1
        }
        if (aimSystem != to) clearAim()
        val ly = Galaxy.distance(system, to).toDouble()
        val how = if (changed && pulsing && !inAir) " The ship is turning onto it now."
            else if (ly > jumpRange) " It's past the hyperdrive (${lyText(jumpRange.toDouble())}): out of the air, PULSE at the gold marker, or tap SUPER PULSE (six times as fast, and it uses more fuel)."
            else ": out of the air, PULSE at the gold marker to cruise, or tap SUPER PULSE (six times as fast, and it uses more fuel)."
        say("Course set for ${Galaxy.name(to)}$how" + fuelNote(ly, true))
    }

    private fun setGalaxyCourse(g: Int) {
        if (g !in 0 until Universe.COUNT || g == galaxy) return
        val changed = g != galaxyCourse
        if (changed) { galaxyCourse = g; course = -1; cruise = 0.0; cruising = false; cruiseCharge = 0.0; nav = -1 }
        clearAim()
        val how = if (changed && pulsing && !inAir) " The ship is turning onto it now."
            else " Out of the air, PULSE at the gold marker to cruise, or tap SUPER PULSE (six times as fast, and it uses more fuel)."
        say("Course set for ${Universe.name(g)}, ${lyText(courseLy())} away.$how" + fuelNote(courseLy(), true))
    }

    /** Light years, readably ("34 light years", "2.6 million light years", "1.2 quintillion light years"). */
    fun lyText(ly: Double) = Units.ly(ly)

    // ---- The black hole ----
    /** How far through the black hole's grip you are (0 outside it .. 1 at the event horizon): the stretching. */
    private var stretchAmt = 0.0
    private var wormhole = false
    private var wormholeTo = -1
    private var wormholeFrom = 0
    /** Falling through the Rift into the next universe (not just another galaxy). */
    private var crossing = false
    /** Told about the Rift since arriving in this system. */
    private var riftWarned = false

    /** Near a black hole: its pull drags the ship in; close in, the ship stretches; at the horizon, a wormhole. */
    private fun holePull(dt: Double) {
        val Rs = sys.starRadius
        val d = pos.len()
        val reach = Rs * Galaxy.PULL_REACH
        if (d > reach) { stretchAmt = 0.0; return }
        if (sys.rift && Universe.current < Universe.UNIVERSES - 1) {
            if (!riftWarned) {
                riftWarned = true
                say("This is the Rift. Past its horizon lies ${Universe.title(Universe.current + 1)}, a whole new universe, and there's no way back: " +
                    "what you've found in this one stays behind (your ship, credits and cargo come with you). Boost away if you're not ready")
            }
        } else tip("hole", "A black hole! Its pull grows the closer you get; boost away while you can, or fall in and see where it takes you")
        if (pulsing && d < Rs * HOLE_GRIP) { pulsing = false; say("The black hole's gravity drags you out of the pulse") }
        val pull = 3600.0 * (Rs / d) * (Rs / d)
        pos.add(V3(-pos.x / d, -pos.y / d, -pos.z / d), pull * dt)
        stretchAmt = ((Rs * 4.0 - d) / (Rs * 2.8)).coerceIn(0.0, 1.0)
        shake = max(shake, stretchAmt * 0.8)
        if (d < Rs * 1.3 && mode == Mode.FLY) enterWormhole()
    }

    /** Through the event horizon: a wormhole to a galaxy picked at random (or, through the Rift, into the next universe). */
    private fun enterWormhole() {
        val r = Rng(System.nanoTime())
        crossing = sys.rift && Universe.current < Universe.UNIVERSES - 1
        var g = r.int(Universe.COUNT)
        if (g == galaxy) g = (g + 1 + r.int(Universe.COUNT - 1)) % Universe.COUNT
        if (crossing) g = 0
        wormhole = true; wormholeTo = g
        mode = Mode.WARP; t = 0.0; warpTarget = -1; warpLoaded = false; warpBoom = false
        pulsing = false; cruising = false
        combat.leftSystem()
        event("wormhole")
        say(if (crossing) "Torn through the Rift..." else "Torn through the event horizon...")
    }

    /**
     * Behind the main menu: the game stands still while the camera drifts slowly round the ship, keeping above
     * the ground. (Only time moves on, for the clouds and the ship's lights.)
     */
    fun menuView(dt: Double) {
        scene.time += dt
        menuAng += dt * 0.07
        scene.gun = false; scene.beam = 0f
        scene.fov = 1.0f
        val sp = scene.shipPos
        val b = scene.bodies.minByOrNull { it.altitude(sp) } ?: return
        val low = b.altitude(sp) < 40_000
        val up = if (low) V3(sp.x - b.pos.x, sp.y - b.pos.y, sp.z - b.pos.z).norm() else V3(scene.shipFrame.up.x, scene.shipFrame.up.y, scene.shipFrame.up.z)
        val f0 = V3(scene.shipFrame.fwd.x, scene.shipFrame.fwd.y, scene.shipFrame.fwd.z).add(up, -scene.shipFrame.fwd.dot(up))
        val fwd = if (f0.len() > 0.1) f0.norm() else V3().cross(up, if (abs(up.y) < 0.9) V3(0.0, 1.0, 0.0) else V3(1.0, 0.0, 0.0)).norm()
        val right = V3().cross(fwd, up).norm()
        val a = menuAng + 2.2
        val cam = V3(sp.x, sp.y, sp.z).add(fwd, cos(a) * 24.0).add(right, sin(a) * 24.0).add(up, 5.5)
        if (low) {
            val rel = V3(cam.x - b.pos.x, cam.y - b.pos.y, cam.z - b.pos.z)
            val r = rel.len()
            val g = b.world.groundRadius(rel.x / r, rel.y / r, rel.z / r, 1.2f) + 2.5
            if (r < g) cam.set(b.pos).add(rel.norm(), g)
        }
        scene.cam.set(cam)
        val at = V3(sp.x, sp.y, sp.z).add(up, 1.0)
        scene.camFrame.look(V3(at.x - cam.x, at.y - cam.y, at.z - cam.z).norm(), up)
    }

    /** The first mission, as a short line for the screen ("" for none). */
    fun goalText(): String = synchronized(lock) {
        val m = missions.firstOrNull { it.kind != Trade.Mission.HUNT } ?: missions.firstOrNull() ?: return ""
        if (m.kind == Trade.Mission.GATHER) "${m.title} (${min(cargo[m.res], m.qty)}/${m.qty})" else m.title
    }

    /** Systems your missions lead to. The creature hunt is not marked. */
    fun goalSystems(): Set<Int> = synchronized(lock) { missions.filter { it.kind != Trade.Mission.HUNT }.map { it.sys }.toSet() }

    fun owns(k: Int) = synchronized(lock) { k in owned.indices && owned[k] }

    fun buyRange(): String? = synchronized(lock) {
        if (rangeLevel >= Trade.RANGE.size - 1) return "Your hyperdrive's fully upgraded"
        if (mode != Mode.DOCKED) return "Dock at a station first"
        val price = Trade.RANGE_PRICE[rangeLevel + 1]
        if (creditsN < price) return "Not enough credits"
        creditsN -= price; rangeLevel++
        null
    }

    /** Where the line from [o] along [d] first meets the ground of [b] within [maxD] metres (null: it doesn't). */
    private fun groundHit(b: Body, o: V3, d: V3, maxD: Double): V3? {
        fun below(t: Double): Boolean {
            val x = o.x + d.x * t - b.pos.x; val y = o.y + d.y * t - b.pos.y; val z = o.z + d.z * t - b.pos.z
            val r = sqrt(x * x + y * y + z * z)
            return r <= b.world.groundRadius(x / r, y / r, z / r, 0.8f)
        }
        var prev = 0.0
        var t = 0.3
        while (t <= maxD) {
            if (below(t)) {
                var lo = prev; var hi = t
                repeat(7) { val m = (lo + hi) * 0.5; if (below(m)) hi = m else lo = m }
                return V3(o.x, o.y, o.z).add(d, hi)
            }
            prev = t
            t += 0.45 + t * 0.035
        }
        return null
    }

    /** Can the walker get back in? */
    fun nearShip(): Boolean = mode == Mode.WALK && if (eva) walkPos.dist(tetherAt) < 16.0 else walkPos.dist(pos) < 10

    // ---- Hyperdrive ----

    fun startWarp(target: Int) {
        if (!canWarp() || target == system || Galaxy.distance(system, target) > jumpRange) return
        if (cab?.holding == true) { say("Wait for the fuel cab to finish"); return }
        if (tank() < WARP_COST) { say(if (aboard) "The battleship doesn't have enough fuel for a jump" else "Not enough fuel for a jump: it takes ${(WARP_COST * 100).toInt()}% of a tank"); return }
        setTank(tank() - WARP_COST)
        if (target == course) { course = -1; cruise = 0.0 }
        cruising = false; cruiseCharge = 0.0
        mode = Mode.WARP; t = 0.0; warpTarget = target; warpFrom = system; warpLoaded = false; warpBoom = false
        pulsing = false
        combat.leftSystem()
        say("Hyperdrive: jumping to ${Galaxy.name(target)}")
    }

    private fun warp(dt: Double) {
        t += dt
        // Charge (the stars stretch), the tunnel, then arrival in a white flash
        scene.pulse = 0f
        pulseAmt = min(1.0, t / 1.2)
        scene.warp = clampD((t - 1.0) / 0.6, 0.0, 1.0).toFloat() * (1f - clampD((t - 4.0) / 0.5, 0.0, 1.0).toFloat())
        scene.flash = (clampD(1 - abs(t - 4.1) / 0.45, 0.0, 1.0)).toFloat()
        // (arriving at a meeting point, the ship holds where it came out, by the station, while the jump's light fades)
        if (!(meeting && warpLoaded)) pos.add(frame.fwd, dt * 4000.0 * min(1.0, t))
        scene.vel.set(frame.fwd).scale(4000.0)
        if (t > 4.0 && scene.flash > 0.3f && !warpBoom) { warpBoom = true; event("jump") }
        if (!warpLoaded && t > 2.4) {
            warpLoaded = true
            if (meeting) {
                // The meeting point: its galaxy (if it's another), its system, by its trade station
                if (meetGalaxy != galaxy) switchGalaxy(meetGalaxy)
                enter(warpTarget.coerceIn(0, Galaxy.COUNT - 1))
                arriveAtMeeting()
            } else if (wormhole) {
                // Out the far end, in another galaxy altogether (or, through the Rift, on the edge of the next universe's first)
                val from = galaxy
                if (crossing) crossUniverse() else switchGalaxy(wormholeTo)
                val r = Rng(System.nanoTime())
                warpTarget = if (crossing) Galaxy.outskirts(r) else r.int(Galaxy.COUNT - 1)
                enter(warpTarget)
                arrive()
                wormholeFrom = from
            } else {
                val left = warpFrom
                enter(warpTarget)
                arrive()
                highwayNote = Highways.noteLeave(left)
            }
        }
        if (t > 4.6) {
            mode = Mode.FLY; speed = 400.0; vel.set(frame.fwd).scale(400.0); pulseAmt = 0.0
            scene.warp = 0f; scene.flash = 0f
            if (meeting) {
                meeting = false
                speed = 40.0; vel.set(frame.fwd).scale(40.0)
                say("At the meeting point: ${sys.name}${if (galaxy != 0 || Universe.current != 0) ", ${Universe.name(galaxy)}" else ""}. The trade station is ahead")
            } else if (wormhole && crossing) {
                wormhole = false; crossing = false; stretchAmt = 0.0
                say(if (Universe.toFarShore == 0) "You've reached the Far Shore, ${lyText(Universe.fromHome())} from where you began"
                    else "Through the Rift: you're in ${Universe.title()}, ${lyText(Universe.fromHome())} from home")
                event("crossed")
            } else if (wormhole) {
                wormhole = false; stretchAmt = 0.0
                say("Through the wormhole: you're in ${Galaxy.galaxyName}, ${lyText(Universe.distance(wormholeFrom, galaxy) * 1e6)} from ${Universe.name(wormholeFrom)}")
            } else {
                val note = highwayNote
                highwayNote = null
                val base = "Arrived: ${sys.name} (${sys.planets.size} worlds)"
                say(if (note.isNullOrEmpty()) base else "$base. $note")
            }
        }
    }

    /**
     * Off to the room's meeting point, as a hyperdrive jump: from open space, out of any planet's air, and free (it's
     * to meet your friends, wherever they are in this universe). Another universe is too far: crossing one leaves
     * everything you've found behind, so that only happens through the Rift.
     */
    private fun startMeet(u: Int, g: Int, s: Int) {
        if (mode == Mode.WARP || deathT >= 0) return
        if (u != Universe.current) { say("The meeting point is in another universe (${Universe.title(u)}). You can only meet in the same universe"); return }
        if (g !in 0 until Universe.COUNT || s < 0) return
        if (g == galaxy && s == system) { say("You're already at the meeting point: ${sys.name}"); return }
        if (cab?.holding == true) { say("Wait for the fuel cab to finish"); return }
        if (mode != Mode.FLY || inTube) { say("Take off and fly out into space first, then go to the meeting point"); return }
        if (pulsing) { say("Drop out of the pulse first, then go to the meeting point"); return }
        if (!canWarp()) { say("Fly out of the air first (as for a hyperdrive jump), then go to the meeting point"); return }
        course = -1; galaxyCourse = -1; cruise = 0.0; cruising = false; cruiseCharge = 0.0
        mode = Mode.WARP; t = 0.0; warpTarget = s; warpFrom = system; warpLoaded = false; warpBoom = false
        meeting = true; meetGalaxy = g
        pulsing = false
        combat.leftSystem()
        say("Jumping to the meeting point")
    }

    /** At the meeting point: in front of the trade station's bay, each pilot a little apart from the others. */
    private fun arriveAtMeeting() {
        val sp = scene.stationPos; val sf = scene.stationFwd; val su = scene.stationUp
        val side = V3().cross(sf, su).norm()
        val k = Room.mySlot()
        pos.set(sp).add(sf, 1500.0 + (k / 4) * 60.0).add(side, ((k % 4) - 1.5) * 55.0)
        frame.look(V3(sp.x - pos.x, sp.y - pos.y, sp.z - pos.z).norm(), su)
        snapCamera()
        gear = 0.0
    }

    /** Puts the ship in space near the system's most inviting planet, facing it. */
    private fun arrive() {
        val (pick, d) = arrivalPoint()
        pos.set(pick.pos).add(d, pick.R * 4.5 + 9000)
        val toP = V3(pick.pos.x - pos.x, pick.pos.y - pos.y, pick.pos.z - pos.z).norm()
        frame.look(toP, V3(0.0, 1.0, 0.0))
        snapCamera()
        gear = 0.0
    }

    // ---- Camera ----

    /** Puts the chase camera straight behind the ship as it faces now (after it's been turned in one go). */
    private fun snapCamera() {
        camOff.set(0.0, 4.5, -17.0)
        orbitYaw = 0.0; orbitPitch = 0.0
        lagFwd.set(frame.fwd); lagUp.set(frame.up)
    }

    /**
     * Which way you're looking from the ship: its nose, turned by however far you've swung the view round it
     * (straight ahead when you're not looking around). Your guns and missiles fire this way.
     */
    fun lookDir(): V3 {
        if (mode != Mode.FLY) return V3(frame.fwd.x, frame.fwd.y, frame.fwd.z)
        val cy = cos(orbitYaw); val sy = sin(orbitYaw); val cp = cos(orbitPitch); val sp = sin(orbitPitch)
        val f = frame
        return V3(f.fwd.x * cy * cp - f.right.x * sy * cp - f.up.x * sp,
            f.fwd.y * cy * cp - f.right.y * sy * cp - f.up.y * sp,
            f.fwd.z * cy * cp - f.right.z * sy * cp - f.up.z * sp).norm()
    }

    private fun camera(b: Body, dt: Double) {
        val cam = scene.cam
        val cf = scene.camFrame
        shake = max(0.0, shake - dt * 1.5)
        if (mode == Mode.WALK && eva) {
            val up = frame.up
            cam.set(walkPos).add(up, 1.65)
            val right = V3().cross(walkFwd, up).norm()
            val f = rotateAbout(walkFwd, right, walkPitch)
            cf.look(f, up)
            scene.fov = 1.15f
            return
        }
        if (mode == Mode.WALK) {
            val up = V3(walkPos.x - b.pos.x, walkPos.y - b.pos.y, walkPos.z - b.pos.z).norm()
            cam.set(walkPos).add(up, 1.7)
            val right = V3().cross(walkFwd, up).norm()
            val f = rotateAbout(walkFwd, right, walkPitch)
            cf.look(f, up)
            scene.fov = 1.15f
            return
        }
        // Orbit with a drag: round the ship while landed, a free look while flying (it springs back)
        // (free look, flying: it stays where you leave it, and can look further up and down. The limits never jump the
        // view: back on the chase camera, it eases in from wherever it was)
        val free = input.freeLook && mode == Mode.FLY
        orbitYaw -= look[0] * 0.006
        orbitPitch = clampD(orbitPitch + look[1] * 0.006, if (free) -1.35 else min(-0.7, orbitPitch), if (free) 1.35 else max(1.2, orbitPitch))
        if (mode == Mode.FLY && !input.looking && !free) { orbitYaw *= exp(-2.5 * dt); orbitPitch *= exp(-2.5 * dt) }
        val planetUp = V3(pos.x - b.pos.x, pos.y - b.pos.y, pos.z - b.pos.z).norm()
        val dist = (when (mode) { Mode.LANDED, Mode.LANDING -> 19.0; else -> 17.0 + 5.0 * pulseAmt + min(6.0, speed / 120.0) }) * (if (aboard) 10.0 else if (cvDockT >= 0) 5.5 else 1.0)
        val height = (when (mode) { Mode.LANDED, Mode.LANDING -> 3.5; else -> 4.2 }) * (if (aboard) 5.0 else if (cvDockT >= 0) 3.0 else 1.0)
        // Behind and above, turned by the orbit
        // The camera's own frame trails the ship's when flying
        val kl = 1 - exp(-(if (mode == Mode.FLY) 4.5 else 14.0) * dt)
        // (turned about the axis between them, so even facing right round the other way it swings back, never sticks)
        val turn = V3().cross(lagFwd, frame.fwd)
        val ang = kotlin.math.atan2(turn.len(), lagFwd.dot(frame.fwd))
        if (ang > 1e-6) {
            val ax = if (turn.len() > 1e-6) turn.norm() else V3(lagUp.x, lagUp.y, lagUp.z)
            val a = ang * kl
            val c = cos(a); val sn = sin(a); val d = ax.dot(lagFwd)
            val cx = ax.y * lagFwd.z - ax.z * lagFwd.y; val cy = ax.z * lagFwd.x - ax.x * lagFwd.z; val cz = ax.x * lagFwd.y - ax.y * lagFwd.x
            lagFwd.set(lagFwd.x * c + cx * sn + ax.x * d * (1 - c), lagFwd.y * c + cy * sn + ax.y * d * (1 - c), lagFwd.z * c + cz * sn + ax.z * d * (1 - c)).norm()
        }
        lagUp.set(lagUp.x + (frame.up.x - lagUp.x) * kl, lagUp.y + (frame.up.y - lagUp.y) * kl, lagUp.z + (frame.up.z - lagUp.z) * kl).norm()
        if (lagFwd.len() < 0.5 || abs(lagFwd.dot(lagUp)) > 0.98) { lagFwd.set(frame.fwd); lagUp.set(frame.up) }
        lag.look(lagFwd, lagUp)
        val frame = lag
        val cy = cos(orbitYaw); val sy = sin(orbitYaw); val cp = cos(orbitPitch); val sp = sin(orbitPitch)
        val back = V3(-frame.fwd.x, -frame.fwd.y, -frame.fwd.z)
        val dir = V3(back.x * cy * cp + frame.right.x * sy * cp + frame.up.x * sp,
            back.y * cy * cp + frame.right.y * sy * cp + frame.up.y * sp,
            back.z * cy * cp + frame.right.z * sy * cp + frame.up.z * sp)
        val want = V3(dir.x * dist + frame.up.x * height, dir.y * dist + frame.up.y * height, dir.z * dist + frame.up.z * height)
        // Ease toward it in the ship's own frame (so it never lags behind at speed)
        val k = 1 - exp(-6.0 * dt)
        camOff.x += (want.dot(frame.right) - camOff.x) * k
        camOff.y += (want.dot(frame.up) - camOff.y) * k
        camOff.z += (want.dot(frame.fwd) - camOff.z) * k
        cam.set(pos).add(frame.right, camOff.x).add(frame.up, camOff.y).add(frame.fwd, camOff.z)
        // Keep it above the ground
        val ca = b.aboveGround(cam)
        if (ca < 1.5) cam.add(V3(cam.x - b.pos.x, cam.y - b.pos.y, cam.z - b.pos.z).norm(), 1.5 - ca)
        // Look a little ahead of the ship
        val aim = V3(pos.x - cam.x, pos.y - cam.y, pos.z - cam.z).add(frame.fwd, if (aboard) 30.0 else 6.0).add(frame.up, if (aboard) 4.0 else 1.0)
        val camUp = if (inAir || mode != Mode.FLY) V3(planetUp.x * 0.6 + frame.up.x * 0.4, planetUp.y * 0.6 + frame.up.y * 0.4, planetUp.z * 0.6 + frame.up.z * 0.4) else frame.up
        cf.look(aim.norm(), camUp)
        if (shake > 0.01) {
            val r = Rng((scene.time * 60).toLong())
            cf.pitch((r.d() - 0.5) * shake * 0.02); cf.yaw((r.d() - 0.5) * shake * 0.02)
        }
        scene.fov = (1.05 + 0.42 * pulseAmt + 0.12 * superAmt + 0.05 * min(1.0, speed / 330.0)).toFloat()
    }

    // ---- Saving ----

    /** Everything needed to carry on later, as plain text. */
    fun save(): String {
        val sb = StringBuilder("ws1\n")
        sb.append("universe ").append(Universe.current).append('\n')
        sb.append("galaxy ").append(galaxy).append('\n')
        sb.append("whv 2\n")
        if (Highways.introA >= 0 && Highways.introB >= 0) {
            sb.append("whintro ").append(Highways.introA).append(' ').append(Highways.introB).append(' ')
                .append(Highways.introGalaxy).append(' ').append(Highways.introUniverse).append('\n')
        }
        sb.append("whopen ").append(if (Highways.opened) 1 else 0).append('\n')
        sb.append("whshift ").append(Highways.shift).append('\n')
        sb.append("sys ").append(system).append('\n')
        val b = near ?: scene.bodies.first()
        sb.append("body ").append(b.spec.index).append('\n')
        // Saved relative to the nearest planet (in case orbits are ever added) and as landed or flying
        val m = when {
            eva -> "fly"
            mode == Mode.WALK || mode == Mode.LANDED || mode == Mode.LANDING -> "landed"
            else -> "fly"
        }
        sb.append("mode ").append(m).append('\n')
        fun v(n: String, x: V3) = sb.append(n).append(' ').append(x.x - b.pos.x).append(' ').append(x.y - b.pos.y).append(' ').append(x.z - b.pos.z).append('\n')
        fun d(n: String, x: V3) = sb.append(n).append(' ').append(x.x).append(' ').append(x.y).append(' ').append(x.z).append('\n')
        val here = if (mode == Mode.LANDING) to else pos
        v("pos", here)
        d("abs", here)
        sb.append("spd ").append(if (mode == Mode.LANDED || mode == Mode.WALK) 0.0 else speed).append('\n')
        d("fwd", if (mode == Mode.LANDING) toFrame.fwd else frame.fwd)
        d("up", if (mode == Mode.LANDING) toFrame.up else frame.up)
        sb.append("ship ").append(design).append('\n')
        val cx = if (aboard) pos else cvPos
        val cf = if (aboard) frame else cvFrame
        sb.append("corvette ").append(if (aboard) system else cvSys).append(' ')
            .append(cx.x).append(' ').append(cx.y).append(' ').append(cx.z).append(' ')
            .append(cf.fwd.x).append(' ').append(cf.fwd.y).append(' ').append(cf.fwd.z).append(' ')
            .append(cf.up.x).append(' ').append(cf.up.y).append(' ').append(cf.up.z).append(' ')
            .append(if (aboard) 1 else 0).append('\n')
        if (galaxyCourse >= 0) sb.append("gcourse ").append(galaxyCourse).append(' ').append(cruise).append('\n')
        synchronized(lock) {
            sb.append("credits ").append(creditsN).append('\n')
            sb.append("cargo ").append(cargo.joinToString(",")).append('\n')
            sb.append("owned ").append(owned.joinToString(",") { if (it) "1" else "0" }).append('\n')
            sb.append("range ").append(rangeLevel).append('\n')
        }
        sb.append("tool ").append(if (toolBuild) 1 else 0).append('\n')
        if (combat.heat > 0.01) sb.append("wanted ").append(combat.heat).append('\n')
        // (the battleship hunting you, so it's the same one when it finds you again)
        if (combat.bsLook != 0L) sb.append("bslook ").append(combat.bsLook).append('\n')
        sb.append("suit ").append(hazard).append(' ').append(life).append(' ').append(health).append(' ').append(launchFuel).append('\n')
        sb.append("gear ").append(suitLevel).append(' ').append(jetLevel).append('\n')
        sb.append("fuel ").append(shipFuel).append('\n')
        sb.append("cvfuel ").append(cvFuel).append('\n')
        sb.append(localText())
        // Your progress in the other galaxies you've been to
        for ((g, t) in elsewhere) sb.append("elsewhere ").append(g).append(' ').append(java.util.Base64.getEncoder().encodeToString(t.toByteArray())).append('\n')
        return sb.toString()
    }

    /** What belongs to this galaxy: worlds found, systems visited, missions, mined deposits, changed ground, the course. */
    private fun localText(): String {
        val sb = StringBuilder()
        sb.append("found ").append(discovered.joinToString(",")).append('\n')
        sb.append("visited ").append(visited.joinToString(",")).append('\n')
        if (foundFauna.isNotEmpty()) sb.append("fauna ").append(foundFauna.joinToString(",")).append('\n')
        if (foundFlora.isNotEmpty()) sb.append("flora ").append(foundFlora.joinToString(",")).append('\n')
        if (course >= 0) sb.append("course ").append(course).append(' ').append(cruise).append('\n')
        sb.append("levifound ").append(if (leviFound) 1 else 0).append('\n')
        synchronized(lock) {
            sb.append("round ").append(round).append('\n')
            for (m in missions) sb.append("mission ").append(m.write()).append('\n')
            for ((k, set) in mined) if (set.isNotEmpty()) sb.append("mined ").append(k.replace(':', ' ')).append(' ').append(set.joinToString(" ")).append('\n')
        }
        for ((k, set) in usedPlaces) if (set.isNotEmpty()) sb.append("places ").append(k.replace(':', ' ')).append(' ').append(set.joinToString(" ")).append('\n')
        for ((k, set) in chartedPlaces) if (set.isNotEmpty()) sb.append("charted ").append(k.replace(':', ' ')).append(' ').append(set.joinToString(" ")).append('\n')
        // The ground changed on each world (written again only when it's changed)
        var sig = terraform.size.toLong()
        for ((k, e) in terraform) sig = sig * 31 + e.version + k.hashCode()
        if (sig != editsSig) {
            editsSig = sig
            val t = StringBuilder()
            for ((k, e) in terraform) {
                val ks = k.split(':')
                t.append("edits ").append(ks[0]).append(' ').append(ks[1])
                e.write(t)
                t.append('\n')
            }
            editsText = t.toString()
        }
        sb.append(editsText)
        return sb.toString()
    }

    /** Takes this galaxy's part of a save (from [localText]); [here] is the system you're in (not a course). */
    private fun readLocal(text: String, here: Int) {
        val kv = HashMap<String, List<String>>()
        for (line in text.lines()) { val p = line.trim().split(' '); if (p.size >= 2) kv[p[0]] = p.drop(1) }
        discovered.clear(); visited.clear(); terraform.clear(); editsSig = -1
        foundFauna.clear(); foundFlora.clear()
        usedPlaces.clear(); chartedPlaces.clear(); trackedPlace = -1L
        placesBody = null; scene.placesUsed = emptySet()
        for (line in text.lines()) {
            val into = when { line.startsWith("places ") -> usedPlaces; line.startsWith("charted ") -> chartedPlaces; else -> null } ?: continue
            val p = line.trim().split(' ')
            if (p.size > 3 && p[1].toIntOrNull() != null && p[2].toIntOrNull() != null) into["${p[1]}:${p[2]}"] = p.drop(3).mapNotNull { it.toLongOrNull() }.toHashSet()
        }
        kv["fauna"]?.getOrNull(0)?.split(',')?.forEach { if (it.count { ch -> ch == ':' } == 2) foundFauna.add(it) }
        kv["flora"]?.getOrNull(0)?.split(',')?.forEach { if (it.count { ch -> ch == ':' } == 2) foundFlora.add(it) }
        for (line in text.lines()) {
            if (!line.startsWith("edits ")) continue
            val p = line.trim().split(' ')
            val si = p.getOrNull(1)?.toIntOrNull() ?: continue
            val bi = p.getOrNull(2)?.toIntOrNull() ?: continue
            if (si !in 0 until Galaxy.COUNT) continue
            val spec = Galaxy.system(si).planets.firstOrNull { it.index == bi } ?: continue
            val e = Edits(spec.radius)
            e.read(p.drop(3))
            if (e.count > 0) terraform["$si:$bi"] = e
        }
        synchronized(lock) {
            round = kv["round"]?.getOrNull(0)?.toIntOrNull() ?: 0
            missions.clear(); mined.clear()
            for (line in text.lines()) {
                if (line.startsWith("mission ")) Trade.Mission.read(line.substring(8).trim())?.let { m ->
                    val jobs = missions.count { it.kind != Trade.Mission.HUNT }
                    if (m.kind == Trade.Mission.HUNT || jobs < Trade.MAX_MISSIONS) missions.add(m)
                }
                if (line.startsWith("mined ")) {
                    val p = line.trim().split(' ')
                    if (p.size > 3) mined["${p[1]}:${p[2]}"] = p.drop(3).mapNotNull { it.toLongOrNull() }.toHashSet()
                }
            }
        }
        course = kv["course"]?.getOrNull(0)?.toIntOrNull()?.takeIf { it in 0 until Galaxy.COUNT && it != here } ?: -1
        if (galaxyCourse < 0) cruise = if (course >= 0) (kv["course"]?.getOrNull(1)?.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 0.99) else 0.0
        mystery = -1; mysteryGalaxy = -1; mysteryDone = true
        leviFound = kv["levifound"]?.getOrNull(0) == "1"
        leviHint = -1
        Leviathans.pinned = -1
        if (!leviFound) ensureHunt()
        kv["found"]?.getOrNull(0)?.split(',')?.filter { it.isNotBlank() }?.let { discovered.addAll(it) }
        kv["visited"]?.getOrNull(0)?.split(',')?.mapNotNull { it.toIntOrNull() }?.filter { it in 0 until Galaxy.COUNT }?.let { visited.addAll(it) }
        visitedCopy = HashSet(visited)
    }

    /** Leaves this galaxy for [g]: this one's progress is kept aside, [g]'s (if you've been) brought back. */
    private fun switchGalaxy(g: Int) {
        if (g == galaxy) return
        elsewhere[galaxy] = localText()
        Galaxy.load(g)
        galaxy = g
        readLocal(elsewhere.remove(g) ?: "", -1)
        galaxiesSeen.add(g)
    }

    /**
     * Through the Rift into the next universe: its first galaxy, with the last universe's galaxies (and what you found
     * in them) left behind for good. Your ship, credits, cargo and suit come with you.
     */
    private fun crossUniverse() {
        elsewhere.clear(); galaxiesSeen.clear()
        course = -1; galaxyCourse = -1; cruise = 0.0; cruising = false; cruiseCharge = 0.0
        Universe.load(Universe.current + 1)
        Galaxy.reload(0)
        galaxy = 0
        readLocal("", -1)
        galaxiesSeen.add(0)
    }

    /**
     * How far ahead the pulse drive looks for worlds and stars to drop out before: 1.6 s at this speed, or what it takes
     * to slow down from it (out of the pulse the engines brake at 6000 x 1.4 m/s² for each of [sh]'s speed), with room
     * to spare, whichever's further.
     */
    private fun pulseAhead(sh: ShipModel.Design): Double {
        val stop = speed * speed / (2.0 * 6000.0 * 1.4 * sh.speed)
        return max(speed * 1.6, stop * 1.25) + 4000
    }

    /** Carries on from [text] (from [save]); false if it can't be read (then start a new game). */
    fun load(text: String): Boolean {
        try {
            val kv = HashMap<String, List<String>>()
            for (line in text.lines()) { val p = line.trim().split(' '); if (p.size >= 2) kv[p[0]] = p.drop(1) }
            if (!text.startsWith("ws1")) return false
            val gx = (kv["galaxy"]?.getOrNull(0)?.toIntOrNull() ?: 0).coerceIn(0, Universe.COUNT - 1)
            // The universe first (older saves are all in the first), then the galaxy in it
            val uv = (kv["universe"]?.getOrNull(0)?.toIntOrNull() ?: 0).coerceIn(0, Universe.UNIVERSES - 1)
            if (uv != Universe.current) { Universe.load(uv); Galaxy.reload(gx) } else Galaxy.load(gx)
            crossing = false; wormhole = false
            galaxy = gx
            val s0 = kv["sys"]?.getOrNull(0)?.toIntOrNull()
            val s = if (s0 != null && s0 in 0 until Galaxy.COUNT) s0 else Galaxy.home
            elsewhere.clear(); galaxiesSeen.clear(); galaxiesSeen.add(gx)
            for (line in text.lines()) {
                if (!line.startsWith("elsewhere ")) continue
                val p = line.trim().split(' ')
                val g = p.getOrNull(1)?.toIntOrNull() ?: continue
                val body = p.getOrNull(2) ?: ""
                if (g !in 0 until Universe.COUNT || g == gx) continue
                try { elsewhere[g] = String(java.util.Base64.getDecoder().decode(body)); galaxiesSeen.add(g) } catch (_: IllegalArgumentException) { }
            }
            kv["ship"]?.getOrNull(0)?.toIntOrNull()?.let { if (it in ShipModel.DESIGNS.indices) design = it }
            synchronized(lock) {
                creditsN = kv["credits"]?.getOrNull(0)?.toIntOrNull()?.coerceAtLeast(0) ?: 250
                cargo.fill(0)
                kv["cargo"]?.getOrNull(0)?.split(',')?.forEachIndexed { i, v -> if (i < cargo.size) cargo[i] = (v.toIntOrNull() ?: 0).coerceAtLeast(0) }
                owned.fill(false); owned[0] = true
                kv["owned"]?.getOrNull(0)?.split(',')?.forEachIndexed { i, v -> if (i < owned.size && v == "1") owned[i] = true }
                // Only ships actually bought (the starter aside): anything else goes back to the Kestrel
                if (!owned[design]) design = 0
                if (BuildConfig.TESTER) for (i in owned.indices) owned[i] = true
                rangeLevel = (kv["range"]?.getOrNull(0)?.toIntOrNull() ?: 0).coerceIn(0, Trade.RANGE.size - 1)
            }
            toolBuild = kv["tool"]?.getOrNull(0) == "1"
            combat.heat = (kv["wanted"]?.getOrNull(0)?.toDoubleOrNull() ?: 0.0).coerceIn(0.0, Combat.MAX_STARS + 0.99)
            combat.bsLook = kv["bslook"]?.getOrNull(0)?.toLongOrNull() ?: 0L
            combat.huntT = if (combat.stars >= Combat.BS_STARS) 40.0 else -1.0
            kv["suit"]?.let { v -> hazard = (v.getOrNull(0)?.toDoubleOrNull() ?: 1.0).coerceIn(0.2, 1.0); life = (v.getOrNull(1)?.toDoubleOrNull() ?: 1.0).coerceIn(0.2, 1.0)
                health = (v.getOrNull(2)?.toDoubleOrNull() ?: 1.0).coerceIn(0.3, 1.0); launchFuel = (v.getOrNull(3)?.toDoubleOrNull() ?: 1.0).coerceIn(0.0, 1.0) }
            suitLevel = (kv["gear"]?.getOrNull(0)?.toIntOrNull() ?: 0).coerceIn(0, SUIT_MAX)
            jetLevel = (kv["gear"]?.getOrNull(1)?.toIntOrNull() ?: 0).coerceIn(0, JET_MAX)
            shipFuel = (kv["fuel"]?.getOrNull(0)?.toDoubleOrNull() ?: 1.0).coerceIn(0.0, 1.0)
            cvFuel = (kv["cvfuel"]?.getOrNull(0)?.toDoubleOrNull() ?: 1.0).coerceIn(0.0, 1.0)
            cab = null; scene.cab = null
            galaxyCourse = kv["gcourse"]?.getOrNull(0)?.toIntOrNull()?.takeIf { it in 0 until Universe.COUNT && it != gx } ?: -1
            cruise = if (galaxyCourse >= 0) (kv["gcourse"]?.getOrNull(1)?.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 0.99) else 0.0
            cruising = false
            readLocal(text, s)
            // First load of this update (no whv 2): put one wormhole in the system you are in, and nowhere else yet.
            // After that the same wormhole stays. It is not placed again when you enter another system.
            if (kv["whv"]?.getOrNull(0) == "2") {
                val wh = kv["whintro"]
                val wa = wh?.getOrNull(0)?.toIntOrNull() ?: -1
                val wb = wh?.getOrNull(1)?.toIntOrNull() ?: -1
                val wg = wh?.getOrNull(2)?.toIntOrNull() ?: gx
                val wu = wh?.getOrNull(3)?.toIntOrNull() ?: uv
                if (wa >= 0 && wb >= 0 && wa != wb) Highways.restore(wa, wb, wg, wu, kv["whopen"]?.getOrNull(0) == "1", kv["whshift"]?.getOrNull(0)?.toIntOrNull() ?: 0)
                else Highways.clearPin()
            } else Highways.clearPin()
            enter(s)
            if (Highways.introA < 0) {
                Highways.pin(s)
                say("A violet wormhole is in this system. Fly into the mouth. Go through it and more can appear in other systems. Most systems have none.")
            }
            val bi = kv["body"]?.getOrNull(0)?.toIntOrNull()
            var b = if (bi != null) scene.bodies.firstOrNull { it.spec.index == bi } else null
            fun vec(n: String): V3? {
                val t = kv[n] ?: return null
                if (t.size < 3) return null
                val x = t[0].toDoubleOrNull() ?: return null
                val y = t[1].toDoubleOrNull() ?: return null
                val z = t[2].toDoubleOrNull() ?: return null
                return V3(x, y, z)
            }
            val rel = vec("pos")
            val absPos = vec("abs")
            if (b == null && absPos != null) b = scene.bodies.minByOrNull { it.pos.dist(absPos) }
            if (b == null) b = scene.bodies.firstOrNull() ?: return false
            val fwd = vec("fwd") ?: V3(0.0, 0.0, 1.0)
            val up = vec("up") ?: V3(0.0, 1.0, 0.0)
            val spot = rel
            val landed = kv["mode"]?.getOrNull(0) == "landed" && bi != null && b.spec.index == bi && spot != null
            if (landed && spot != null) {
                pos.set(b.pos).add(spot)
                landAt(b, spot.norm())
                frame.look(fwd, frame.up)
                mode = Mode.LANDED
                orbitYaw = 2.4; orbitPitch = 0.25
                speed = 0.0
            } else {
                when {
                    bi != null && b.spec.index == bi && rel != null -> pos.set(b.pos).add(rel)
                    absPos != null -> pos.set(absPos)
                    rel != null -> pos.set(b.pos).add(rel)
                    else -> {
                        val (pick, d) = arrivalPoint()
                        pos.set(pick.pos).add(d, pick.R * 3.0 + 8000)
                    }
                }
                frame.look(fwd, up)
                mode = Mode.FLY
                speed = (kv["spd"]?.getOrNull(0)?.toDoubleOrNull() ?: 60.0).coerceIn(0.0, 4000.0)
                if (speed < 1.0) speed = 60.0
                gear = 0.0
                vel.set(frame.fwd).scale(speed)
            }
            near = b
            kv["corvette"]?.let { v ->
                cvSys = v.getOrNull(0)?.toIntOrNull() ?: -1
                if (v.size >= 10) {
                    cvPos.set(v[1].toDouble(), v[2].toDouble(), v[3].toDouble())
                    cvFrame.look(V3(v[4].toDouble(), v[5].toDouble(), v[6].toDouble()), V3(v[7].toDouble(), v[8].toDouble(), v[9].toDouble()))
                }
                aboard = v.getOrNull(10) == "1"
                if (aboard) { cvPos.set(pos); cvFrame.look(frame.fwd, frame.up); cvSys = system }
            }
            dryWarned = tank() <= 0
            if (cvSys < 0) parkCorvette()
            eva = false
            inTube = false
            return true
        } catch (_: Exception) {
            return false
        }
    }

    /** Parks the corvette off to the side of this system's station, nose toward it. */
    private fun parkCorvette() {
        cvSys = system
        val side = V3().cross(scene.stationFwd, scene.stationUp)
        if (side.len() < 1e-6) side.set(1.0, 0.0, 0.0) else side.norm()
        cvPos.set(scene.stationPos).add(scene.stationFwd, -3200.0).add(side, 1600.0)
        cvFrame.look(scene.stationFwd, scene.stationUp)
    }

    /** The open bay at the stern, where the small ship settles. */
    private fun bayPoint(): V3 {
        val sc = CV_SCALE.toDouble()
        return V3(cvPos.x, cvPos.y, cvPos.z).add(cvFrame.fwd, -40.0 * sc).add(cvFrame.up, -1.0 * sc)
    }

    /** The small ship swings in behind the stern, then slides into the bay. Then the helm is the battleship's. */
    private fun easeIntoBay(dt: Double) {
        cvDockT = min(1.0, cvDockT + dt / 4.4)
        val k = cvDockT
        val sc = CV_SCALE.toDouble()
        val bay = bayPoint()
        val line = V3(cvPos.x, cvPos.y, cvPos.z).add(cvFrame.fwd, -62.0 * sc).add(cvFrame.up, 6.0 * sc)
        if (k < 0.58) {
            val u = smooth(k / 0.58)
            val lift = sin(u * Math.PI) * 55.0
            pos.set(cvFrom.x + (line.x - cvFrom.x) * u, cvFrom.y + (line.y - cvFrom.y) * u + lift, cvFrom.z + (line.z - cvFrom.z) * u)
            blendFrames(frame, cvFrame, u, frame)
            scene.engine = 0.85f
        } else {
            val u = smooth((k - 0.58) / 0.42)
            pos.set(line.x + (bay.x - line.x) * u, line.y + (bay.y - line.y) * u, line.z + (bay.z - line.z) * u)
            frame.look(cvFrame.fwd, cvFrame.up)
            scene.engine = (0.9 - 0.7 * u).toFloat()
        }
        speed = 40.0 + (1.0 - k) * 80.0
        vel.set(frame.fwd).scale(speed)
        if (cvDockT >= 1.0) {
            aboard = true
            cvDockT = -1.0
            pos.set(cvPos)
            frame.look(cvFrame.fwd, cvFrame.up)
            speed = min(speed, 70.0)
            vel.set(frame.fwd).scale(speed)
            flashT = 0.45
            say("Battleship helm. It has its own fuel tank. LAUNCH puts you back in the ${ship.name}")
        }
    }

    /** Back in the small ship, off the battleship's side, so flying on doesn't meet the hull. */
    private fun launchFromCorvette() {
        cvPos.set(pos); cvFrame.look(frame.fwd, frame.up); cvSys = system
        aboard = false
        val sc = CV_SCALE.toDouble()
        // Starboard, clear of the hull. Same heading as the battleship, so ahead is open air.
        pos.add(frame.right, 9.8 * sc + 36.0).add(frame.up, 4.0)
        speed = 60.0
        vel.set(frame.fwd).scale(speed)
        say("Launched the ${ship.name} alongside. The battleship holds here, with its own fuel.")
    }

    /** Climb out beside the ship. It holds still. The tether is tied to that hatch. */
    private fun startSpacewalk() {
        pulsing = false
        speed = 0.0
        vel.set(0.0, 0.0, 0.0)
        pulseAmt = 0.0
        cruiseAmt = 0.0
        superAmt = 0.0
        val sc = if (aboard) CV_SCALE.toDouble() else 1.0
        val out = if (aboard) 9.8 * sc + 8.0 else 8.0
        val lift = if (aboard) 4.0 else 1.5
        tetherAt.set(pos).add(frame.right, out).add(frame.up, lift)
        walkPos.set(tetherAt)
        walkFwd.set(frame.fwd)
        walkPitch = 0.0
        eva = true
        mode = Mode.WALK
        fuel = 1.0
        say("Out on the tether. It holds at 100 m. BOARD when you're back at the hatch.")
    }

    /** Back in the cockpit, ship still where you left it. */
    private fun endSpacewalk() {
        eva = false
        mode = Mode.FLY
        speed = 0.0
        vel.set(0.0, 0.0, 0.0)
        snapCamera()
        say(if (aboard) "Back at the battleship's helm." else "Back aboard the ${ship.name}.")
    }

    /** Float where you're looking. The line, and the hull, stop you. */
    private fun spacewalk(dt: Double) {
        scene.engine = 0.15f
        scene.boost = 0f
        val up = frame.up
        walkFwd.set(rotateAbout(walkFwd, up, -look[0] * 0.0045))
        walkFwd.add(up, -walkFwd.dot(up))
        if (walkFwd.len() < 1e-4) walkFwd.set(frame.fwd)
        walkFwd.norm()
        walkPitch = clampD(walkPitch - look[1] * 0.0045, -1.35, 1.35)
        val right = V3().cross(walkFwd, up).norm()
        val lookDir = rotateAbout(walkFwd, right, walkPitch).norm()
        val sp = (if (input.boost) 14.0 else 8.0)
        walkPos.add(lookDir, input.my.toDouble() * sp * dt)
        walkPos.add(right, input.mx.toDouble() * sp * dt)
        if (input.jet) walkPos.add(lookDir, 6.0 * dt)
        keepClearOfHull()
        val dx = walkPos.x - tetherAt.x; val dy = walkPos.y - tetherAt.y; val dz = walkPos.z - tetherAt.z
        val d = sqrt(dx * dx + dy * dy + dz * dz)
        if (d > TETHER) walkPos.set(tetherAt.x + dx * TETHER / d, tetherAt.y + dy * TETHER / d, tetherAt.z + dz * TETHER / d)
        keepClearOfHull()
        if (input.board) {
            if (walkPos.dist(tetherAt) < 16.0) endSpacewalk()
            else say("Follow the tether back to the hatch to climb in")
        }
        scene.vel.set(0.0, 0.0, 0.0)
    }

    /** Don't float through the hull you just left. */
    private fun keepClearOfHull() {
        if (aboard) {
            val f = frame
            val dx = walkPos.x - pos.x; val dy = walkPos.y - pos.y; val dz = walkPos.z - pos.z
            val lx = -(dx * f.right.x + dy * f.right.y + dz * f.right.z)
            val ly = dx * f.up.x + dy * f.up.y + dz * f.up.z
            val lz = dx * f.fwd.x + dy * f.fwd.y + dz * f.fwd.z
            val sc = CV_SCALE.toDouble()
            val hx = 9.8 * sc + 3.0; val hy = 6.6 * sc + 3.0; val hz = 50.0 * sc + 3.0
            if (abs(lx) >= hx || abs(ly) >= hy || abs(lz) >= hz) return
            val px = hx - abs(lx); val py = hy - abs(ly); val pz = hz - abs(lz)
            val dir = when {
                px <= py && px <= pz -> V3(-f.right.x, -f.right.y, -f.right.z).scale(if (lx >= 0) 1.0 else -1.0)
                py <= pz -> V3(f.up.x, f.up.y, f.up.z).scale(if (ly >= 0) 1.0 else -1.0)
                else -> V3(f.fwd.x, f.fwd.y, f.fwd.z).scale(if (lz >= 0) 1.0 else -1.0)
            }
            walkPos.add(dir, min(px, min(py, pz)) + 0.4)
        } else {
            val dx = walkPos.x - pos.x; val dy = walkPos.y - pos.y; val dz = walkPos.z - pos.z
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            if (d < 7.5 && d > 1e-4) walkPos.add(V3(dx, dy, dz), (7.5 - d) / d)
            else if (d <= 1e-4) walkPos.add(frame.right, 7.5)
        }
    }

    /** Drops the corvette out of hyperspace if it is in another system. If it is already here, it flies over from where it sits. */
    private fun summonCorvette() {
        if (cvSys == system) {
            val d = pos.dist(cvPos)
            if (d < 220.0) {
                say("Your battleship is already beside you. Fly to the stern and slow down, then tap BOARD.")
                return
            }
            cvLocal = true
            cvDropped = true
            cvCallT = CV_DROP
            cvRecall.set(cvPos)
            cvLocalTime = (16.0 + d / 900.0).coerceAtMost(75.0)
            say("Your battleship is coming from where it is. About ${cvLocalTime.toInt()} seconds.")
            return
        }
        cvLocal = false
        cvCallT = 0.0
        cvDropped = false
        cvSys = -1
        say("Calling your battleship. It drops out of hyperspace, then comes in. About ${CV_ARRIVE.toInt()} seconds.")
    }

    private fun battleshipCallStep(dt: Double) {
        if (cvCallT < 0) return
        if (mode != Mode.FLY || inTube || aboard) {
            cvCallT = -1.0; cvDropped = false; cvLocal = false
            say("The battleship turned back")
            return
        }
        if (cvLocal) {
            cvCallT += dt
            val u = ((cvCallT - CV_DROP) / cvLocalTime).coerceIn(0.0, 1.0)
            val inv = 1.0 - u
            val e = 1.0 - inv * inv * inv
            val hold = holdAhead()
            cvPos.set(
                cvRecall.x + (hold.x - cvRecall.x) * e,
                cvRecall.y + (hold.y - cvRecall.y) * e,
                cvRecall.z + (hold.z - cvRecall.z) * e
            )
            val nose = V3(hold.x - cvPos.x, hold.y - cvPos.y, hold.z - cvPos.z)
            if (nose.len() > 8.0) cvFrame.look(nose.norm(), frame.up)
            scene.corvetteThrust = (0.45 + 0.55 * (1.0 - u)).toFloat()
            if (u >= 1.0) {
                cvCallT = -1.0
                cvDropped = false
                cvLocal = false
                cvPos.set(hold)
                cvFrame.look(frame.fwd, frame.up)
                scene.corvetteThrust = 0.45f
                say(if (shipFuel <= 0.001)
                    "The battleship is here. Tap BOARD."
                    else "Battleship in. Fly to the stern and slow down, then tap BOARD.")
            }
            return
        }
        cvCallT += dt
        if (!cvDropped) {
            if (cvCallT < CV_DROP) return
            cvDropped = true
            cvSys = system
            val dir = V3(frame.fwd.x, frame.fwd.y, frame.fwd.z).scale(0.92).add(frame.up, 0.12).norm()
            cvInFrom.set(dir).scale(CV_DROP_DIST)
            val hold = holdAhead()
            cvPos.set(hold).add(cvInFrom)
            cvFrame.look(V3(-dir.x, -dir.y, -dir.z), frame.up)
            scene.cvFlash = 0f
            scene.cvFlashAt.set(cvPos)
            scene.cvFlashDir.set(-dir.x, -dir.y, -dir.z)
            say("Your battleship dropped out of hyperspace. It's coming in.")
            event("jump")
        }
        val u = ((cvCallT - CV_DROP) / (CV_ARRIVE - CV_DROP)).coerceIn(0.0, 1.0)
        val inv = 1.0 - u
        val e = 1.0 - inv * inv * inv
        val hold = holdAhead()
        cvPos.set(hold).add(cvInFrom, 1.0 - e)
        val nose = V3(-cvInFrom.x, -cvInFrom.y, -cvInFrom.z)
        val nl = nose.len()
        if (nl > 1e-4) {
            nose.scale(1.0 / nl)
            val k = smooth(((u - 0.72) / 0.28))
            val f = V3(
                nose.x + (frame.fwd.x - nose.x) * k,
                nose.y + (frame.fwd.y - nose.y) * k,
                nose.z + (frame.fwd.z - nose.z) * k
            )
            if (f.len() > 1e-3) cvFrame.look(f.norm(), frame.up)
        }
        scene.corvetteThrust = (0.4 + 0.6 * (1.0 - u)).toFloat()
        if (u >= 1.0) {
            cvCallT = -1.0
            cvDropped = false
            cvPos.set(hold)
            cvFrame.look(frame.fwd, frame.up)
            scene.corvetteThrust = 0.45f
            say(if (shipFuel <= 0.001)
                "The battleship is here. Tap BOARD."
                else "Battleship in. Fly to the stern and slow down, then tap BOARD.")
        }
    }

    /** Where the called battleship comes to rest: ahead of you, bay facing you. */
    private fun holdAhead(): V3 {
        val bayBack = 40.0 * CV_SCALE
        val ahead = if (shipFuel <= 0.001) 90.0 else 700.0
        return V3(pos.x, pos.y, pos.z).add(frame.fwd, ahead + bayBack).add(frame.up, 16.0)
    }

    /** The small ship can't fly through the corvette's hull. The stern bay is left open. */
    private fun shoveOffCorvette() {
        val f = cvFrame
        val dx = pos.x - cvPos.x; val dy = pos.y - cvPos.y; val dz = pos.z - cvPos.z
        val lx = -(dx * f.right.x + dy * f.right.y + dz * f.right.z)
        val ly = dx * f.up.x + dy * f.up.y + dz * f.up.z
        val lz = dx * f.fwd.x + dy * f.fwd.y + dz * f.fwd.z
        val sc = CV_SCALE.toDouble()
        val hx = 9.8 * sc; val hy = 6.6 * sc; val hz = 50.0 * sc
        if (lz < -hz * 0.7 && abs(lx) < hx * 0.5 && ly > -hy * 0.25 && ly < hy * 0.6) return
        if (abs(lx) >= hx || abs(ly) >= hy || abs(lz) >= hz) return
        val px = hx - abs(lx); val py = hy - abs(ly); val pz = hz - abs(lz)
        val dir = when {
            px <= py && px <= pz -> V3(-f.right.x, -f.right.y, -f.right.z).scale(if (lx >= 0) 1.0 else -1.0)
            py <= pz -> V3(f.up.x, f.up.y, f.up.z).scale(if (ly >= 0) 1.0 else -1.0)
            else -> V3(f.fwd.x, f.fwd.y, f.fwd.z).scale(if (lz >= 0) 1.0 else -1.0)
        }
        pos.add(dir, min(px, min(py, pz)) + 1.5)
        val into = vel.dot(dir)
        if (into < 0) vel.add(dir, -into)
        if (speed > 40) { speed *= 0.7; shake = max(shake, 0.35) }
    }

    /** The mystery course is on, and it is not the system you are already in. */
    private fun mysteryHeading() = mystery >= 0 && mysteryGalaxy == galaxy && mystery != system && mystery in 0 until Galaxy.COUNT

    /** The system the mystery scan pointed at, in this galaxy (-1 if none). */
    fun mysterySystem() = if (mysteryHeading() || (mystery >= 0 && mysteryGalaxy == galaxy)) mystery else -1

    /** Flies the tunnel. The far system loads part-way along, with no cut to black. */
    private fun tubeFly(dt: Double) {
        val mx = input.mx.toDouble(); val my = input.my.toDouble()
        frame.pitch(my * 0.8 * dt)
        frame.yaw(-mx * 0.7 * dt)
        val along = frame.fwd.dot(tubeFwd).coerceIn(-1.0, 1.0)
        val boosting = input.boost && shipFuel > 0
        tubeU += (if (boosting) 0.085 else 0.038) * along * dt
        if (boosting) {
            burnRate = BOOST_BURN * fuelThrift()
            shipFuel = max(0.0, shipFuel - BOOST_BURN * dt * fuelThrift())
            speed += (160.0 * ship.speed - speed) * min(1.0, dt * 0.8)
        } else speed += (IDLE_MPS - speed) * min(1.0, dt * 0.7)
        if (speed < 0) speed = 0.0
        pos.add(frame.fwd, speed * dt)
        vel.set(frame.fwd).scale(speed)
        pulsing = false; cruising = false
        if (!tubeLoaded && tubeU > 0.42 && tubeFrom in 0 until Galaxy.COUNT) {
            tubeTo = randomSystem(tubeFrom)
            combat.leftSystem()
            enter(tubeTo)
            tubeLoaded = true
            if (Highways.markOpened()) say("The tunnel bends. More wormholes can open in other systems now. This one lets you out somewhere else in the galaxy.")
            else say("The tunnel bends. It will let you out somewhere else in the galaxy.")
        }
        if (tubeU >= 1.0) leaveTube(tubeTo)
        else if (tubeU <= 0.0) leaveTube(tubeFrom)
    }

    private fun leaveTube(dest: Int) {
        val sp = max(IDLE_MPS, min(speed, 80.0))
        val going = dest.coerceIn(0, Galaxy.COUNT - 1)
        if (going != system) {
            combat.leftSystem()
            enter(going)
        }
        val m = Highways.mouth(system)
        val backed = going == tubeFrom
        if (m != null && backed) {
            val out = V3(m.x, m.y, m.z)
            if (out.len() < 1.0) out.set(0.0, 0.0, 1.0) else out.norm()
            pos.set(m.x, m.y, m.z).add(out, 900.0)
            frame.look(out, if (abs(out.y) < 0.85) V3(0.0, 1.0, 0.0) else V3(1.0, 0.0, 0.0))
        } else arrive()
        speed = sp
        vel.set(frame.fwd).scale(speed)
        inTube = false
        tubeLoaded = false
        scene.tube = 0f
        snapCamera()
        say(if (backed) "Back out of the wormhole" else "Out of the wormhole, in ${Galaxy.system(system).name}")
    }

    /** A system that is not [except]. The far end of a wormhole comes out at one of these. */
    private fun randomSystem(except: Int): Int {
        val n = Galaxy.COUNT
        if (n < 2) return except
        val rng = Rng(System.nanoTime() xor except.toLong() * 131)
        var s = rng.int(n - 1)
        if (s >= except) s++
        return s
    }

    private fun tryEnterTube() {
        if (inTube || eva || aboard || cvDockT >= 0 || inAir || mode != Mode.FLY) return
        val m = Highways.mouth(system) ?: return
        val mouth = V3(m.x, m.y, m.z)
        val d = pos.dist(mouth)
        if (d > Highways.MOUTH) return
        val to = V3(mouth.x - pos.x, mouth.y - pos.y, mouth.z - pos.z)
        if (d > 60 && to.len() > 1 && frame.fwd.dot(to.norm()) < 0.12) return
        inTube = true
        tubeU = 0.04
        tubeFrom = system
        tubeTo = m.other
        tubeLoaded = false
        tubeFwd.set(if (to.len() > 1) to.norm() else V3(frame.fwd.x, frame.fwd.y, frame.fwd.z))
        pulsing = false
        cruising = false
        superOn = false
        say("Wormhole. Fly the tunnel. It comes out somewhere else in the galaxy.")
    }

    /** Once, until pressed: the old scan. The hunt is a mission now. */
    fun scanMystery() {}

    private fun huntMission() = Trade.Mission(Trade.Mission.HUNT, 0, 0, 0, 0, 8000)

    private fun ensureHunt() {
        if (leviFound) return
        synchronized(lock) {
            if (missions.none { it.kind == Trade.Mission.HUNT }) missions.add(0, huntMission())
        }
    }

    private fun foundLeviathan() {
        if (leviFound) return
        leviFound = true
        val pay = synchronized(lock) {
            val m = missions.firstOrNull { it.kind == Trade.Mission.HUNT }
            missions.removeAll { it.kind == Trade.Mission.HUNT }
            val pay = m?.reward ?: 8000
            creditsN += pay
            pay
        }
        say("You found the creature. It is the size of a station, and it will not attack you. Hunt complete. +${"%,d".format(pay)} cr")
        event("reward")
    }

    /**
     * Points the ship at a leviathan. [prefer] is a system the map was showing.
     * Returns a short line for a toast, since the message feed is not drawn.
     */
    fun seekLeviathan(prefer: Int): String {
        val target = when {
            prefer in 0 until Galaxy.COUNT && Leviathans.has(prefer) -> prefer
            Leviathans.has(system) -> system
            else -> Leviathans.nearest(system)
        }
        if (target < 0) return "No leviathan in this galaxy."
        if (target == system) {
            input.nav = NAV_LEVI
            val where = if (RealSky.isSol(system)) "out past Mars, just before the asteroid belt" else "out past the planets"
            val how = when {
                mode == Mode.LANDED || mode == Mode.WALK -> "Take off, then hold PULSE."
                mode == Mode.FLY && inAir -> "Climb out of the air, then hold PULSE."
                else -> "Hold PULSE and the ship flies there."
            }
            return "The leviathan is in this system, $where. $how It will not attack you."
        }
        aimAt(target, NAV_LEVI)
        input.course = target
        val ly = Galaxy.distance(system, target).toInt()
        return "A leviathan swims in ${Galaxy.name(target)}, $ly light years out. Gold course set. It will not attack you."
    }

    private fun leviathanStep(dt: Double) {
        Leviathans.pinned = if (mysteryGalaxy == galaxy && mystery >= 0) mystery else -1
        val on = !inTube && mode != Mode.WARP && Leviathans.has(system)
        scene.leviathan = on
        scene.leviLaser = 0f
        if (!on) { leviBeamT = 0.0; return }
        val a = Leviathans.anchor(system)
        leviAng += dt * 0.12
        val rad = 4200.0
        leviPos.set(a.x + cos(leviAng) * rad, a.y + sin(leviAng * 0.65) * 700.0, a.z + sin(leviAng) * rad)
        val fwd = V3(-sin(leviAng), 0.0, cos(leviAng))
        leviFrame.look(fwd, V3(0.0, 1.0, 0.0))
        scene.leviPos.set(leviPos)
        scene.leviFrame.look(leviFrame.fwd, leviFrame.up)
        scene.leviTime += dt
        if (!leviFound && leviHint != system) {
            leviHint = system
            nav = NAV_LEVI
            say("Something enormous is swimming out past the planets. Follow the marker. It will not attack you.")
        }
        val here = if (mode == Mode.WALK) walkPos else pos
        if (!leviFound && here.dist(leviPos) < 18_000) foundLeviathan()
        if (mode == Mode.FLY || mode == Mode.WALK) pushFromLeviathan()
        val bs = combat.battleship
        if (bs != null && bs.dying < 0) {
            val mouth = V3(leviPos.x, leviPos.y, leviPos.z).add(leviFrame.fwd, 90.0)
            if (mouth.dist(bs.pos) < 28_000) {
                scene.leviLaser = 1f
                scene.leviMouth.set(mouth)
                scene.leviAim.set(bs.pos)
                leviBeamT += dt
                if (leviBeamT > 1.7) { combat.leviathanAte(); leviBeamT = 0.0 }
            } else leviBeamT = 0.0
        } else leviBeamT = 0.0
    }

    private fun pushFromLeviathan() {
        val p = if (mode == Mode.WALK) walkPos else pos
        val fwd = leviFrame.fwd
        val along = (p.x - leviPos.x) * fwd.x + (p.y - leviPos.y) * fwd.y + (p.z - leviPos.z) * fwd.z
        val c = along.coerceIn(-100.0, 80.0)
        val cx = leviPos.x + fwd.x * c
        val cy = leviPos.y + fwd.y * c
        val cz = leviPos.z + fwd.z * c
        var dx = p.x - cx; var dy = p.y - cy; var dz = p.z - cz
        var d2 = dx * dx + dy * dy + dz * dz
        val rad = 34.0
        if (d2 >= rad * rad) return
        if (d2 < 0.25) { dx = leviFrame.up.x; dy = leviFrame.up.y; dz = leviFrame.up.z; d2 = 1.0 }
        val d = sqrt(d2)
        val away = V3(dx / d, dy / d, dz / d)
        p.add(away, rad - d + 1.5)
        if (mode != Mode.WALK) {
            val into = vel.dot(away)
            if (into < 0) vel.add(away, -into)
            if (speed > 40) speed *= 0.8
        }
    }

    private fun clearTrade() {
        offerRes = -1; offerPrice = 0; offerSeq = 0L
        theirFrom = ""; theirRes = -1; theirQty = 0; theirPrice = 0; theirSeq = 0L
        gaveRes = -1; gaveQty = 0
    }

    /** Asks the other pilots to meet for a trade, or stops asking. */
    fun setTradeSignal(on: Boolean) {
        Room.setWant(on)
        say(if (on) "Trade signal on. Other pilots see a marker that says WANTS TO TRADE. Meet within half a kilometre."
            else "Trade signal off")
    }

    /** What the trade screen shows. Null if nobody is close enough. */
    fun tradeMenu(): TradeMenu? {
        val who = tradePartner() ?: return null
        val here = if (mode == Mode.WALK) walkPos else pos
        val metres = here.dist(V3(who.x, who.y, who.z)).toInt()
        return synchronized(lock) {
            val mine = ArrayList<Pair<Int, Int>>()
            for (i in cargo.indices) if (i < Trade.RES.size && cargo[i] > 0) mine.add(i to cargo[i])
            val their = ArrayList<Pair<Int, Int>>()
            for (i in who.cargo.indices) if (i < Trade.RES.size && who.cargo[i] > 0) their.add(i to who.cargo[i])
            val selling = if (offerRes in Trade.RES.indices) "You are selling 1 ${Trade.RES[offerRes].name} for $offerPrice cr. Waiting for ${who.name} to tap BUY." else ""
            val can = theirRes in Trade.RES.indices && theirFrom == who.id
            val buying = if (can) "${who.name} is selling 1 ${Trade.RES[theirRes].name} for $theirPrice cr." else "${who.name} is not selling anything right now."
            TradeMenu(who.name, metres, creditsN, who.credits, mine, their, selling, buying, if (can) theirPrice else 0, can)
        }
    }

    fun giveTrade(res: Int): String {
        val who = tradePartner() ?: return "Nobody is close enough. Stay within about half a kilometre."
        if (res !in Trade.RES.indices) return "That isn't a material."
        return synchronized(lock) {
            if (cargo[res] < 1) return@synchronized "You don't have any ${Trade.RES[res].name}."
            cargo[res] -= 1
            gaveRes = res; gaveQty = 1
            Room.postDeal('G', res, 1, 0)
            "You gave 1 ${Trade.RES[res].name} to ${who.name}. It was free."
        }
    }

    fun sellTrade(res: Int): String {
        if (tradePartner() == null) return "Nobody is close enough. Stay within about half a kilometre."
        if (res !in Trade.RES.indices) return "That isn't a material."
        return synchronized(lock) {
            if (cargo[res] < 1) return@synchronized "You don't have any ${Trade.RES[res].name}."
            if (offerRes in cargo.indices) cargo[offerRes] += 1
            cargo[res] -= 1
            val price = Trade.sellPrice(system, res)
            offerRes = res
            offerPrice = price
            offerAt = System.currentTimeMillis()
            offerSeq = Room.postDeal('S', res, 1, price)
            "Selling 1 ${Trade.RES[res].name} for $price cr. They have to tap BUY. You can cancel it."
        }
    }

    fun cancelTrade(): String = synchronized(lock) {
        if (offerRes !in Trade.RES.indices) return@synchronized "You are not selling anything."
        cargo[offerRes] += 1
        val name = Trade.RES[offerRes].name
        Room.postDeal('C', offerRes, 1, offerPrice)
        offerRes = -1
        "Cancelled. 1 $name is back in your hold."
    }

    fun buyTrade(): String {
        val who = tradePartner() ?: return "Nobody is close enough."
        return synchronized(lock) {
            if (theirRes !in Trade.RES.indices || theirFrom != who.id) return@synchronized "They are not selling anything right now."
            if (creditsN < theirPrice) return@synchronized "That costs $theirPrice cr. You have $creditsN."
            if (cargo.sum() + theirQty > capacity) return@synchronized "Your hold is full. Sell or give something first."
            creditsN -= theirPrice
            cargo[theirRes] += theirQty
            val name = Trade.RES[theirRes].name
            val price = theirPrice
            Room.postDeal('B', theirRes, theirQty, theirPrice, theirSeq)
            theirRes = -1
            "You paid $price cr for 1 $name."
        }
    }

    private fun tradeStep() {
        if (offerRes >= 0 && System.currentTimeMillis() - offerAt > 45_000L) {
            synchronized(lock) {
                if (offerRes in cargo.indices) cargo[offerRes] += 1
                offerRes = -1
            }
            say("Nobody bought it. The material is back in your hold.")
        }
        val deals = Room.takeDeals()
        for (d in deals) applyDeal(d)
    }

    private fun applyDeal(d: Room.Deal) {
        val who = Room.pilots().firstOrNull { it.id == d.from }?.name ?: "Another pilot"
        if (d.res !in Trade.RES.indices) return
        when (d.kind) {
            'G' -> synchronized(lock) {
                if (cargo.sum() + d.qty <= capacity) {
                    cargo[d.res] += d.qty
                    say("$who gave you ${d.qty} ${Trade.RES[d.res].name}.")
                } else {
                    Room.postDeal('R', d.res, d.qty, 0)
                    say("$who tried to give you ${Trade.RES[d.res].name}, but your hold is full.")
                }
            }
            'R' -> synchronized(lock) {
                if (gaveRes == d.res) {
                    cargo[d.res] += d.qty
                    gaveRes = -1
                    say("They had no room. Your ${Trade.RES[d.res].name} is back.")
                }
            }
            'S' -> {
                theirFrom = d.from
                theirRes = d.res
                theirQty = d.qty
                theirPrice = d.price
                theirSeq = d.seq
                say("$who wants to sell 1 ${Trade.RES[d.res].name} for ${d.price} cr. Open TRADE and tap BUY.")
            }
            'B' -> synchronized(lock) {
                if (offerRes >= 0 && d.seq == offerSeq && d.res == offerRes) {
                    creditsN += offerPrice
                    say("$who bought your ${Trade.RES[offerRes].name} for $offerPrice cr.")
                    offerRes = -1
                }
            }
            'C' -> if (theirFrom == d.from) {
                theirRes = -1
                say("$who cancelled the sale.")
            }
        }
    }

    private fun smooth(x: Double): Double { val c = clampD(x, 0.0, 1.0); return c * c * (3 - 2 * c) }

    private fun blendFrames(a: Frame, b: Frame, t: Double, out: Frame) {
        val f = V3(a.fwd.x + (b.fwd.x - a.fwd.x) * t, a.fwd.y + (b.fwd.y - a.fwd.y) * t, a.fwd.z + (b.fwd.z - a.fwd.z) * t)
        val u = V3(a.up.x + (b.up.x - a.up.x) * t, a.up.y + (b.up.y - a.up.y) * t, a.up.z + (b.up.z - a.up.z) * t)
        out.look(f, u)
    }

    companion object {
        /** The ship's centre above its feet. */
        const val LEG = 1.55
        /** Seconds from CALL until the battleship drops out, and until it is holding ahead of you. Same pace as a fuel cab. */
        const val CV_DROP = 6.0
        const val CV_ARRIVE = 90.0
        /** Metres off it drops out of hyperspace, when it was not already in this system. */
        const val CV_DROP_DIST = 1800.0
        const val PULSE_SPEED = 16000.0
        /** Marks a message as a tip (help for newcomers, which can be turned off). */
        const val TIP = "\u0001"
        /** The station as a target. */
        const val NAV_STATION = 1000
        /** The black hole (at a galaxy's heart) as a target. */
        const val NAV_HOLE = 2000
        const val NAV_GIANT = 3000
        /** Another pilot. Shown on the screen, not something you set a course to. */
        const val NAV_PILOT = 4000
        /** The wormhole mouth in this system. */
        const val NAV_WORM = 6000
        /** The leviathan. */
        const val NAV_LEVI = 7000
        /** Marker codes for scanned animals: this plus the species' number (tapping one analyses it). */
        const val NAV_FAUNA = 5000
        /** A place on the world below (plus its place in [places]). */
        const val NAV_PLACE = 8000
        /** Places: found below this height when flying (metres), searched again after moving this far; the upgrades they give. */
        const val PLACES_ALT = 4000.0
        const val PLACES_MOVE = 350.0
        const val SUIT_MAX = 4
        const val SUIT_STEP = 0.35
        const val JET_MAX = 3
        const val JET_STEP = 0.4
        /** Finds the places round you, off the game's thread (one at a time). */
        private val PLACE_POOL = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "places").apply { isDaemon = true; priority = Thread.MIN_PRIORITY + 1 } }
        /** Hands off the stick, the ship creeps at one mile an hour. Boost climbs to the old cruise, then to full. */
        const val IDLE_MPS = 0.44704
        /** Fuel burnt a second: pulsing, cruising between the stars, boosting; a hyperdrive jump's share of a tank.
         * (against the first release: pulse 1/100 the burn, cruising between stars 1/50, boost 1/200, a jump 1/8)
         * Pulse: a full tank covers about 200,000 miles, so a 4,000 mile hop is about 2%. Boost: about 55,000 miles. */
        const val PULSE_BURN = 1.0 / 21000
        /** A share of a tank as words: "12%", or "under 1%" rather than a misleading 0%. */
        fun tankPct(f: Double): String = if (f > 0 && f < 0.01) "under 1%" else "${(f * 100).toInt()}%"
        const val CRUISE_BURN = 1.0 / 9750
        const val BOOST_BURN = 1.0 / 100000
        const val WARP_COST = 0.03
        /** The super pulse goes six times as fast as a pulse or a cruise (three times what it once did), and burns fuel
         * faster in step with that speed: per light year it costs 1.5x a cruise, the same premium it always had. */
        const val SUPER_SPEED = 6.0
        const val SUPER_BURN = 9.0
        /** A full tank at a station; a fuel cab (with the fill); crystals for a top-up when landed and how much it gives. */
        const val FUEL_PRICE = 300.0
        const val CAB_PRICE = 450
        const val REFUEL_UNITS = 5
        const val REFUEL_AMOUNT = 0.25

        /** A take-off's share of the launch fuel (a full load lasts twenty-five take-offs). */
        const val LAUNCH_COST = 0.04
        const val SCAN_COOLDOWN = 8.0
        const val SCAN_SHOWS = 25.0
        const val SCAN_RANGE = 160.0
        /** A scan from the ship, landed or low over the ground, reaches this far (metres). */
        const val SHIP_SCAN_RANGE = 450.0
        const val TURRET_REWARD = 350
        const val BATTLESHIP_REWARD = 12000
        const val BOUNTY_PER_STAR = 700
        /** Inside this many event-horizon radii a black hole's grip is too strong for the pulse drive. */
        const val HOLE_GRIP = 3.0
        /** Pulsing toward the station, the ship drops out and docks by itself inside this range (m). */
        const val AUTO_DOCK = 7000.0
        /** How far the terrain tool reaches (metres). */
        const val RANGE = 40.0
        /** Worlds whose changed ground is remembered. */
        const val MAX_WORLDS = 12
        /** The station's size (as a sphere ships keep out of), how near to dock, and where docked ships wait. */
        const val STATION_R = 95.0
        const val DOCK_RANGE = 1200.0
        /** How far a spacewalk tether reaches (metres). */
        const val TETHER = 100.0
        /** The corvette's hull, times the battleship mesh (100 units long): about 220 metres. */
        const val CV_SCALE = 2.2f
        const val BAY = 130.0
        /** Going into the hangar (seconds), how far on into the bay the ship glides as the screen goes dark (metres),
         *  going dark to leave, lightening outside, and how fast the camera drifts round the ship inside. */
        /** How long dying takes, from the blast (or blackout) to coming round (seconds). */
        const val DEATH_TIME = 5.2
        const val HANGAR_IN = 1.6
        const val HANGAR_GLIDE = 25.0
        const val LEAVE_TIME = 0.45
        const val CURTAIN_OUT = 0.6
        const val HANGAR_DRIFT = 0.05
        /** Crystal deposits: grid cell (metres), cells searched each way, and how many cells have one. */
        const val DEP_CELL = 40.0
        const val DEP_SPAN = 6
        const val DEP_CHANCE = 0.2
    }
}
