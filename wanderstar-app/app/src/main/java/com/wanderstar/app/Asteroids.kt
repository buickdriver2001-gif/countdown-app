package com.wanderstar.app

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

/** One tumbling rock of an asteroid field: where (from the star), how big (metres), the axis it turns on and how fast. */
class Rock(val pos: V3, val r: Double, val axis: V3, val spin: Double, val phase: Double, val shade: Float)

/**
 * The rocks of the system's asteroid field near the camera: placed cell by cell (always the same rocks in the same
 * places), only within a few kilometres, worked out again as you move.
 */
class Asteroids {
    val near = ArrayList<Rock>()
    private val close = ArrayList<Rock>()
    private var cx = Double.NaN; private var cy = 0.0; private var cz = 0.0
    private var forSys = -1
    /** Whether the camera's in the belt, a meteorite cloud, or a planet's ring of rocks. */
    var inside = false; private set
    var inMeteors = false; private set
    var inRing = false; private set

    fun update(sys: StarSystem, cam: V3, time: Double) {
        val b = sys.belt
        val kuiperBelt = sys.kuiper
        val m = sys.meteors
        val rings = sys.planets.filter { it.rings }
        val giantRing = sys.giant?.rings == true
        if (b == null && kuiperBelt == null && m == null && rings.isEmpty() && !giantRing) {
            near.clear(); close.clear(); inside = false; inMeteors = false; inRing = false; return
        }
        inside = false; inMeteors = false; inRing = false
        if (b != null) {
            val rr = sqrt(cam.x * cam.x + cam.z * cam.z)
            inside = abs(rr - b.radius) < b.halfWidth && abs(cam.y) < b.halfHeight
        }
        if (!inside && kuiperBelt != null) {
            val rr = sqrt(cam.x * cam.x + cam.z * cam.z)
            inside = abs(rr - kuiperBelt.radius) < kuiperBelt.halfWidth && abs(cam.y) < kuiperBelt.halfHeight
        }
        if (m != null) {
            val dx = cam.x - m.x; val dy = cam.y - m.y; val dz = cam.z - m.z
            inMeteors = dx * dx + dy * dy + dz * dz < m.radius * m.radius
        }
        for (p in rings) {
            if (inRing) break
            inRing = ringHit(p, cam.x, cam.y, cam.z)
        }
        val still = forSys == sys.index && !cx.isNaN() && cam.dist(V3(cx, cy, cz)) < 350
        if (!still) {
            forSys = sys.index; cx = cam.x; cy = cam.y; cz = cam.z
            close.clear()
            val ix0 = floor(cam.x / CELL).toLong(); val iy0 = floor(cam.y / CELL).toLong(); val iz0 = floor(cam.z / CELL).toLong()
            val n = (REACH / CELL).toInt() + 1
            for (i in -n..n) for (j in -n..n) for (k in -n..n) {
                val ix = ix0 + i; val iy = iy0 + j; val iz = iz0 + k
                val x0 = ix * CELL; val y0 = iy * CELL; val z0 = iz * CELL
                if (b != null) rockInBelt(b, ix, iy, iz, x0, y0, z0, cam)
                if (kuiperBelt != null) rockInBelt(kuiperBelt, ix, iy, iz, x0, y0, z0, cam)
                if (m != null) rockInCloud(m, ix, iy, iz, x0, y0, z0, cam)
                for (p in rings) rockInRing(p, ix, iy, iz, x0, y0, z0, cam)
            }
            close.sortBy { it.pos.dist(cam) }
            while (close.size > MAX) close.removeAt(close.size - 1)
        }
        near.clear()
        near.addAll(close)
        orbit(sys, cam, time)
        near.sortBy { it.pos.dist(cam) }
    }

    private fun rockInBelt(b: BeltSpec, ix: Long, iy: Long, iz: Long, x0: Double, y0: Double, z0: Double, cam: V3) {
        val r = Rng(Rng.mix(b.seed, ix * 73856093L xor iy * 19349663L xor iz * 83492791L))
        val x = x0 + (0.15 + 0.7 * r.d()) * CELL; val y = y0 + (0.15 + 0.7 * r.d()) * CELL; val z = z0 + (0.15 + 0.7 * r.d()) * CELL
        val rad = sqrt(x * x + z * z)
        val fw = 1.0 - abs(rad - b.radius) / b.halfWidth; val fh = 1.0 - abs(y) / b.halfHeight
        if (fw <= 0 || fh <= 0 || r.d() > 0.55 * fw * fh + 0.08) return
        if (far(x, y, z, cam)) return
        val f = r.d()
        add(x, y, z, 18.0 + 110.0 * f * f * f + (if (r.chance(0.04f)) 260.0 else 0.0), r, 0.75f + 0.5f * r.f())
    }

    private fun rockInCloud(m: MeteorSpec, ix: Long, iy: Long, iz: Long, x0: Double, y0: Double, z0: Double, cam: V3) {
        val r = Rng(Rng.mix(m.seed, ix * 73856093L xor iy * 19349663L xor iz * 83492791L))
        val x = x0 + (0.15 + 0.7 * r.d()) * CELL; val y = y0 + (0.15 + 0.7 * r.d()) * CELL; val z = z0 + (0.15 + 0.7 * r.d()) * CELL
        val dx = x - m.x; val dy = y - m.y; val dz = z - m.z
        val dd = dx * dx + dy * dy + dz * dz
        if (dd > m.radius * m.radius) return
        val edge = 1.0 - sqrt(dd) / m.radius
        if (r.d() > 0.62 * edge + 0.22) return
        if (far(x, y, z, cam)) return
        val f = r.d()
        add(x, y, z, 8.0 + 36.0 * f * f + (if (r.chance(0.04f)) 80.0 else 0.0), r, 0.45f + 0.35f * r.f())
    }

    /** Rocks and meteorites sitting in the ring's dust, on the ring's own plane. */
    private fun rockInRing(p: PlanetSpec, ix: Long, iy: Long, iz: Long, x0: Double, y0: Double, z0: Double, cam: V3) {
        val reach = p.ringOuter + REACH
        val dx = cam.x - p.x; val dy = cam.y - p.y; val dz = cam.z - p.z
        if (dx * dx + dy * dy + dz * dz > reach * reach) return
        val r = Rng(Rng.mix(p.seed xor 0x12A6L, ix * 73856093L xor iy * 19349663L xor iz * 83492791L))
        val x = x0 + (0.12 + 0.76 * r.d()) * CELL; val y = y0 + (0.12 + 0.76 * r.d()) * CELL; val z = z0 + (0.12 + 0.76 * r.d()) * CELL
        if (!ringHit(p, x, y, z)) return
        if (r.d() > 0.84) return
        if (far(x, y, z, cam)) return
        val f = r.d()
        add(x, y, z, 4.0 + 22.0 * f * f + (if (r.chance(0.05f)) 55.0 else 0.0), r, 0.55f + 0.4f * r.f())
    }

    private fun add(x: Double, y: Double, z: Double, size: Double, r: Rng, shade: Float) {
        close.add(Rock(V3(x, y, z), size, V3(r.d() - 0.5, r.d() - 0.5, r.d() - 0.5).norm(), 0.05 + r.d() * 0.45, r.d() * 6.28, shade))
    }

    /** The ring is rocks going round the world. Rock fields are the same, far enough out that you see them as you approach. */
    private fun orbit(sys: StarSystem, cam: V3, time: Double) {
        val rings = sys.planets.filter { it.rings }.sortedBy { cam.dist(V3(it.x, it.y, it.z)) }
        for ((n, p) in rings.withIndex()) {
            if (n > 1) break
            val reach = maxOf(p.ringOuter * 8.0, 90_000.0)
            if (cam.dist(V3(p.x, p.y, p.z)) > reach) continue
            val width = (p.ringOuter - p.ringInner).coerceAtLeast(p.radius * 0.4)
            val lanes = if (n == 0) 3 else 2
            val each = if (n == 0) 80 else 46
            for (lane in 0 until lanes) {
                val a0 = lane / lanes.toDouble()
                val a1 = (lane + 1) / lanes.toDouble()
                val inner = p.ringInner + width * a0
                val outer = p.ringInner + width * a1
                haloRing(p.x, p.y, p.z, inner, outer, V3(p.ringNormal[0], p.ringNormal[1], p.ringNormal[2]), p.seed xor (0xA11L + lane), time, each, width * 0.022, width * 0.07, 0.05 - lane * 0.008)
            }
        }
        sys.giant?.let { g ->
            if (!g.rings) return@let
            if (cam.dist(V3(g.x, g.y, g.z)) > g.radius * 8.0) return@let
            haloRing(g.x, g.y, g.z, g.radius * 1.45, g.radius * 1.85, GIANT_AXIS, g.seed.toRawBits().toLong() xor 0x61L, time, 50, g.radius * 0.008, g.radius * 0.022, 0.014)
            haloRing(g.x, g.y, g.z, g.radius * 1.95, g.radius * 2.3, GIANT_AXIS, g.seed.toRawBits().toLong() xor 0x62L, time, 50, g.radius * 0.007, g.radius * 0.018, 0.01)
        }
        for (b in listOfNotNull(sys.belt, sys.kuiper)) {
            val span = b.radius * 0.004
            haloRing(0.0, 0.0, 0.0, b.radius - b.halfWidth * 0.45, b.radius + b.halfWidth * 0.45, V3(0.0, 1.0, 0.0), b.seed, time, 100, span * 0.4, span * 1.35, 0.006)
        }
        val m = sys.meteors ?: return
        if (cam.dist(V3(m.x, m.y, m.z)) > m.radius * 1.15) return
        val rng = Rng(m.seed xor 0x31)
        repeat(64) {
            val a = rng.d() * 6.283185 + time * 0.01
            val tilt = rng.d() * 3.14159
            val rad = m.radius * (0.12 + 0.78 * rng.d())
            val x = m.x + cos(a) * sin(tilt) * rad
            val y = m.y + cos(tilt) * rad * 0.32
            val z = m.z + sin(a) * sin(tilt) * rad
            val f = rng.d()
            if (cam.dist(V3(x, y, z)) > 42_000.0) return@repeat
            addOrbit(x, y, z, 28.0 + 160.0 * f * f, rng, 0.5f + 0.4f * rng.f())
        }
    }

    /** A band of rocks around a centre, the ones near the ship. */
    private fun fieldRing(cx: Double, cy: Double, cz: Double, radius: Double, band: Double, axis: V3, seed: Long, cam: V3, time: Double, n: Int, minS: Double, maxS: Double, reach: Double) {
        val up = if (abs(axis.y) < 0.85) V3(0.0, 1.0, 0.0) else V3(1.0, 0.0, 0.0)
        val u = V3().cross(axis, up).norm()
        val v = V3().cross(u, axis).norm()
        val rng = Rng(seed)
        repeat(n) {
            val base = rng.d() * 6.283185
            val rad = radius + (rng.d() - 0.5) * band
            val lift = (rng.d() - 0.5) * band * 0.25
            val ang = base + time * 0.02
            val f = rng.d()
            val ca = cos(ang); val sa = sin(ang)
            val x = cx + (u.x * ca + v.x * sa) * rad + axis.x * lift
            val y = cy + (u.y * ca + v.y * sa) * rad + axis.y * lift
            val z = cz + (u.z * ca + v.z * sa) * rad + axis.z * lift
            if (cam.dist(V3(x, y, z)) > reach) return@repeat
            addOrbit(x, y, z, minS + (maxS - minS) * f * f, rng, 0.55f + 0.4f * rng.f())
        }
    }

    /** Meteorites sitting in a ring and going round it. Every one is drawn, so the ring reads as rock. */
    private fun haloRing(cx: Double, cy: Double, cz: Double, inner: Double, outer: Double, axis: V3, seed: Long, time: Double, n: Int, minS: Double, maxS: Double, rate: Double) {
        val up = if (abs(axis.y) < 0.85) V3(0.0, 1.0, 0.0) else V3(1.0, 0.0, 0.0)
        val u = V3().cross(axis, up).norm()
        val v = V3().cross(u, axis).norm()
        val rng = Rng(seed)
        val mid = (inner + outer) * 0.5
        repeat(n) {
            val base = rng.d() * 6.283185
            val rad = inner + (outer - inner) * (0.08 + 0.84 * rng.d())
            val lift = (rng.d() - 0.5) * (outer - inner) * 0.04
            val ang = base + time * rate * (mid / rad)
            val f = rng.d()
            val ca = cos(ang); val sa = sin(ang)
            val x = cx + (u.x * ca + v.x * sa) * rad + axis.x * lift
            val y = cy + (u.y * ca + v.y * sa) * rad + axis.y * lift
            val z = cz + (u.z * ca + v.z * sa) * rad + axis.z * lift
            addOrbit(x, y, z, minS + (maxS - minS) * f * f, rng, 0.55f + 0.4f * rng.f())
        }
    }

    private fun addOrbit(x: Double, y: Double, z: Double, size: Double, r: Rng, shade: Float) {
        near.add(Rock(V3(x, y, z), size, V3(r.d() - 0.5, r.d() - 0.5, r.d() - 0.5).norm(), 0.04 + r.d() * 0.2, r.d() * 6.28, shade))
    }

    private fun ringHit(p: PlanetSpec, x: Double, y: Double, z: Double): Boolean {
        val dx = x - p.x; val dy = y - p.y; val dz = z - p.z
        val n0 = p.ringNormal[0]; val n1 = p.ringNormal[1]; val n2 = p.ringNormal[2]
        val h = dx * n0 + dy * n1 + dz * n2
        val thick = (p.ringOuter - p.ringInner) * 0.08 + p.radius * 0.05
        if (abs(h) > thick) return false
        val radial = sqrt((dx * dx + dy * dy + dz * dz - h * h).coerceAtLeast(0.0))
        return radial > p.ringInner && radial < p.ringOuter
    }

    private fun far(x: Double, y: Double, z: Double, cam: V3): Boolean {
        val dx = x - cam.x; val dy = y - cam.y; val dz = z - cam.z
        return dx * dx + dy * dy + dz * dz > REACH * REACH
    }

    companion object {
        const val CELL = 650.0
        const val REACH = 5000.0
        const val MAX = 280
        private val GIANT_AXIS = V3(0.18, 1.0, 0.1).norm()
    }
}
