package com.wanderstar.app

import kotlin.math.sqrt

/** A planet or moon of the system you're in: its ground, its air and (on the graphics card) its patches. */
class Body(val spec: PlanetSpec, gpu: Terrain.Gpu) {
    val world = World(spec)
    val air = Air(spec)
    val pos = V3(spec.x, spec.y, spec.z)
    val R = spec.radius
    val airTop = spec.radius + spec.airHeight
    /** How far out its rings (or its air) reach. */
    val reach = if (spec.rings) spec.ringOuter else airTop
    /** Unit vector from the planet toward its star. */
    val sunDir = V3(-pos.x, -pos.y, -pos.z).norm()
    val terrain = Terrain(world, gpu, sunDir)
    /** Plants and rocks round the camera (made and drawn by the renderer). */
    var foliage: Foliage? = null
    /** Its animals near you (made by the game when you're low over it). */
    var fauna: Fauna? = null
    /** The graphics card's sunlight table for this planet (set by the renderer). */
    var lutTex = 0
    /** Daylight from the whole sky on its ground (worked out once). */
    val skyLight = FloatArray(3)
    var skyLightReady = false
    /** A turn for its clouds, so each planet's weather looks different. */
    val cloudTurn = Frame().apply {
        val r = Rng(spec.seed * 13 + 1)
        rotate(0.0, 1.0, 0.0, r.d() * 6.28); rotate(1.0, 0.0, 0.0, r.d() * 6.28); rotate(0.0, 0.0, 1.0, r.d() * 6.28)
    }

    /** Height of camera-like point (system coordinates) above the base radius. */
    fun altitude(p: V3): Double {
        val dx = p.x - pos.x; val dy = p.y - pos.y; val dz = p.z - pos.z
        return sqrt(dx * dx + dy * dy + dz * dz) - R
    }

    /** Height above the actual ground (or sea) below point [p] (system coordinates). */
    fun aboveGround(p: V3): Double {
        val dx = p.x - pos.x; val dy = p.y - pos.y; val dz = p.z - pos.z
        val r = sqrt(dx * dx + dy * dy + dz * dz)
        return r - world.groundRadius(dx / r, dy / r, dz / r, 2f)
    }
}

/** Everything the renderer needs to draw one frame. */
class Scene {
    var system: StarSystem? = null
    val bodies = ArrayList<Body>()
    val cam = V3()
    val camFrame = Frame()
    /** Vertical field of view, radians. */
    var fov = 1.05f
    var time = 0.0

    // The ship
    var shipShown = false
    val shipPos = V3()
    val shipFrame = Frame()
    /** The helm is the corvette's (draw that hull instead of the small ship). */
    var corvetteFly = false
    /** The corvette is parked in this system, and where. */
    var corvetteParked = false
    val corvettePos = V3()
    val corvetteFrame = Frame()
    /** How hard its engines are burning while it is parked or coming in. */
    var corvetteThrust = 0.45f
    /** Hyperspace flash when a called battleship drops in (seconds since, large means none). */
    var cvFlash = 99f
    val cvFlashAt = V3()
    val cvFlashDir = V3()
    var gear = 1f           // landing legs: 0 up .. 1 down
    var engine = 0f         // 0 idle .. 1 full thrust (glow and flame)
    var boost = 0f
    /** The ship is close enough to the ground (or the walker is out) that it must hide behind hills properly. */
    var shipNearGround = false
    var onFoot = false
    /** A spacewalk tether, from the ship to the player (world positions). */
    var tether = false
    val tetherFrom = V3()
    val tetherTo = V3()
    /** Inside a wormhole tube (the system is not drawn; the tunnel is). */
    var tube = 0f
    var tubeU = 0f
    /** A wormhole mouth in this system, drawn as a violet ring. */
    var worm = false
    val wormPos = V3()
    /** A leviathan in this system, and a beam from its mouth when a battleship is close. */
    var leviathan = false
    val leviPos = V3()
    val leviFrame = Frame()
    var leviTime = 0.0
    var leviLaser = 0f
    val leviMouth = V3()
    val leviAim = V3()

    // Effects
    var pulse = 0f          // pulse drive, 0..1
    var flash = 0f          // white-out of a hyperspace jump
    /** Docked inside the station: its hangar is drawn instead of space, the camera drifting round the parked ship as this turns. */
    var hangar = false
    var hangarAng = 0.0
    /** 0..1: the screen fading to black, going into or out of the hangar. */
    var curtain = 0f
    /** 0..1: dying, the colour drained out of everything. */
    var death = 0f
    var heat = 0f           // flames of coming down into air too fast
    var warp = 0f           // the hyperspace tunnel, 0..1
    val vel = V3()          // camera's velocity (for the dust streaks)

    /** The body whose air (or near space) the camera is in, if any. */
    var near: Body? = null

    /** The system's trade station: where, which way its bay faces, its name; crystal deposits near the walker. */
    val stationPos = V3()
    val stationFwd = V3(0.0, 0.0, 1.0)
    val stationUp = V3(0.0, 1.0, 0.0)
    var stationName = ""
    /** Which design the system's station is (ShipModel.STATION_FILES). */
    var stationKind = 0
    var deposits: List<Deposit> = emptyList()
    /** Places on the world below (pods, outposts, wrecks, monoliths), and which of them have been used. */
    var places: List<Place> = emptyList()
    var placesUsed: Set<Long> = emptySet()

    /** Flying between the stars: how strongly (0..1), how far along, and which way the course's star is. */
    var cruise = 0f
    var cruiseProgress = 0f
    var courseOn = false
    var courseTo = -1
    /** Being pulled into a black hole: how stretched (0..1). */
    var stretch = 0f
    /** The weather where you are: on which world (null: none), what kind ([Weather]), how far it's set in (0..1), a lightning flash (fades) and where its bolt struck. */
    var weatherBody: Body? = null
    var weather = Weather.CLEAR
    var weatherAmt = 0f
    var lightning = 0f
    val boltAt = V3()
    /** The asteroid field's rocks near the camera (empty: none). */
    var rocks: List<Rock> = emptyList()
    /** The fuel cab, when one's about. */
    var cab: FuelCab? = null
    /** The scanner's pulse: seconds since it went out (large: none), and from where. */
    var scanAge = 99f
    /** How brightly crystals shine (0: not at all; they light up after a scan). */
    var crystalGlow = 0f
    /** The super pulse's look, 0..1 (on top of [pulse] and [cruise]). */
    var superPulse = 0f
    val scanCentre = V3()
    val courseDir = V3(0.0, 0.0, 1.0)

    /** Pirates, bolts and blasts (the game's own; read on the drawing thread). */
    var combat: Combat? = null

    /** Which ship design is being flown. */
    var shipDesign = 0
    /** The terrain tool, held on foot: shown, its beam (0..1) to [beamHit] (or [beamEnd] when it hits nothing), building or digging, kick. */
    var gun = false
    var beam = 0f
    var beamHits = false
    val beamEnd = V3()
    var gunBuild = false
    var gunKick = 0f

    /** Where the terrain tool is (relative to the camera) and which way it's turned, held low on the right. */
    fun gunPose(f: Frame): V3 {
        val cf = camFrame
        val k = gunKick * 0.03
        val ox = cf.right.x * 0.2 - cf.up.x * 0.175 + cf.fwd.x * (0.52 - k)
        val oy = cf.right.y * 0.2 - cf.up.y * 0.175 + cf.fwd.y * (0.52 - k)
        val oz = cf.right.z * 0.2 - cf.up.z * 0.175 + cf.fwd.z * (0.52 - k)
        // Turned in toward the sight and tipped up a little, so its side and top show
        val a = V3(cf.fwd.x * 4 + cf.up.x * 0.25 - ox, cf.fwd.y * 4 + cf.up.y * 0.25 - oy, cf.fwd.z * 4 + cf.up.z * 0.25 - oz).norm()
        f.look(a, cf.up)
        return V3(ox, oy, oz)
    }
}
