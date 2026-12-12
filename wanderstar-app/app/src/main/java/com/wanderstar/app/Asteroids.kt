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
    private var cx = Double.NaN; private var cy = 0.0; private var cz = 0.0
    private var forSys = -1
    /** Whether the camera's in the belt, a meteorite cloud, or a planet's ring of rocks. */
    var inside = false; private set
    var inMeteors = false; private set
    var inRing = false; private set

    fun update(sys: StarSystem, cam: V3) {
        val b = sys.belt
        val m = sys.meteors
        val rings = sys.planets.filter { it.rings }
        if (b == null && m == null && rings.isEmpty()) {
            near.clear(); inside = false; inMeteors = false; inRing = false; return
        }
        if (forSys == sys.index && !cx.isNaN() && cam.dist(V3(cx, cy, cz)) < 350) return
        forSys = sys.index; cx = cam.x; cy = cam.y; cz = cam.z
        near.clear()
        inside = false; inMeteors = false; inRing = false
        if (b != null) {
            val rr = sqrt(cam.x * cam.x + cam.z * cam.z)
            inside = abs(rr - b.radius) < b.halfWidth && abs(cam.y) < b.halfHeight
        }
        if (m != null) {
            val dx = cam.x - m.x; val dy = cam.y - m.y; val dz = cam.z - m.z
            inMeteors = dx * dx + dy * dy + dz * dz < m.radius * m.radius
        }
        for (p in rings) {
            if (inRing) break
            inRing = ringHit(p, cam.x, cam.y, cam.z)
        }
        val ix0 = floor(cam.x / CELL).toLong(); val iy0 = floor(cam.y / CELL).toLong(); val iz0 = floor(cam.z / CELL).toLong()
        val n = (REACH / CELL).toInt() + 1
        for (i in -n..n) for (j in -n..n) for (k in -n..n) {
            val ix = ix0 + i; val iy = iy0 + j; val iz = iz0 + k
            val x0 = ix * CELL; val y0 = iy * CELL; val z0 = iz * CELL
            if (b != null) rockInBelt(b, ix, iy, iz, x0, y0, z0, cam)
            if (m != null) rockInCloud(m, ix, iy, iz, x0, y0, z0, cam)
            for (p in rings) rockInRing(p, ix, iy, iz, x0, y0, z0, cam)
        }
        halo(sys, cam)
        near.sortBy { it.pos.dist(cam) }
        while (near.size > MAX) near.removeAt(near.size - 1)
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

    /** Bigger meteorites you can see before you're in among the small ones: a planet's ring, a giant's ring, a field. */
    private fun halo(sys: StarSystem, cam: V3) {
        for (p in sys.planets) if (p.rings) {
            haloRing(p.x, p.y, p.z, p.ringInner, p.ringOuter, V3(p.ringNormal[0], p.ringNormal[1], p.ringNormal[2]), p.seed xor 0xA11, cam, 52, 28_000.0, 16.0, 110.0)
        }
        sys.giant?.let { g ->
            if (g.rings) haloRing(g.x, g.y, g.z, g.radius * 1.4, g.radius * 2.25, GIANT_AXIS, g.seed.toRawBits().toLong() xor 0x61L, cam, 64, 100_000.0, 220.0, 1100.0)
        }
        val m = sys.meteors ?: return
        val dx = cam.x - m.x; val dy = cam.y - m.y; val dz = cam.z - m.z
        if (dx * dx + dy * dy + dz * dz > m.radius * m.radius * 2.2) return
        val rng = Rng(m.seed xor 0x31)
        repeat(48) {
            val a = rng.d() * 6.283185; val b = rng.d() * 3.14159
            val rad = m.radius * (0.15 + 0.8 * rng.d())
            val x = m.x + cos(a) * sin(b) * rad
            val y = m.y + cos(b) * rad * 0.35
            val z = m.z + sin(a) * sin(b) * rad
            val f = rng.d()
            val ex = x - cam.x; val ey = y - cam.y; val ez = z - cam.z
            if (ex * ex + ey * ey + ez * ez > 24_000.0 * 24_000.0) return@repeat
            add(x, y, z, 18.0 + 80.0 * f * f, rng, 0.5f + 0.4f * rng.f())
        }
    }

    /** Meteorites sitting in a ring, large enough to read as a ring of rock from a way off. */
    private fun haloRing(cx: Double, cy: Double, cz: Double, inner: Double, outer: Double, axis: V3, seed: Long, cam: V3, n: Int, reach: Double, minS: Double, maxS: Double) {
        val dx = cam.x - cx; val dy = cam.y - cy; val dz = cam.z - cz
        if (dx * dx + dy * dy + dz * dz > (outer + reach) * (outer + reach)) return
        val up = if (abs(axis.y) < 0.85) V3(0.0, 1.0, 0.0) else V3(1.0, 0.0, 0.0)
        val u = V3().cross(axis, up).norm()
        val v = V3().cross(u, axis).norm()
        val rng = Rng(seed)
        repeat(n) {
            val ang = rng.d() * 6.283185
            val rad = inner + (outer - inner) * (0.06 + 0.88 * rng.d())
            val lift = (rng.d() - 0.5) * (outer - inner) * 0.035
            val ca = cos(ang); val sa = sin(ang)
            val x = cx + (u.x * ca + v.x * sa) * rad + axis.x * lift
            val y = cy + (u.y * ca + v.y * sa) * rad + axis.y * lift
            val z = cz + (u.z * ca + v.z * sa) * rad + axis.z * lift
            val f = rng.d()
            val ex = x - cam.x; val ey = y - cam.y; val ez = z - cam.z
            if (ex * ex + ey * ey + ez * ez > reach * reach) return@repeat
            add(x, y, z, minS + (maxS - minS) * f * f, rng, 0.55f + 0.4f * rng.f())
        }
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

    private fun add(x: Double, y: Double, z: Double, size: Double, r: Rng, shade: Float) {
        near.add(Rock(V3(x, y, z), size, V3(r.d() - 0.5, r.d() - 0.5, r.d() - 0.5).norm(), 0.05 + r.d() * 0.45, r.d() * 6.28, shade))
    }


    companion object {
        const val CELL = 650.0
        const val REACH = 5000.0
        const val MAX = 280
        private val GIANT_AXIS = V3(0.18, 1.0, 0.1).norm()
    }
}
