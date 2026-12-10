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
    var gear = 1f           // landing legs: 0 up .. 1 down
    var engine = 0f         // 0 idle .. 1 full thrust (glow and flame)
    var boost = 0f
    /** The ship is close enough to the ground (or the walker is out) that it must hide behind hills properly. */
    var shipNearGround = false
    var onFoot = false

    // Effects
    var pulse = 0f          // pulse drive, 0..1
    var flash = 0f          // white-out of a hyperspace jump
    var heat = 0f           // flames of coming down into air too fast
    var warp = 0f           // the hyperspace tunnel, 0..1
    val vel = V3()          // camera's velocity (for the dust streaks)

    /** The body whose air (or near space) the camera is in, if any. */
    var near: Body? = null
}
