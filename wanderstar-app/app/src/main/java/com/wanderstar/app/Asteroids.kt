package com.wanderstar.app

import kotlin.math.abs
import kotlin.math.floor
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
        if (r.d() > 0.42 * edge + 0.12) return
        if (far(x, y, z, cam)) return
        val f = r.d()
        add(x, y, z, 6.0 + 28.0 * f * f + (if (r.chance(0.03f)) 70.0 else 0.0), r, 0.45f + 0.35f * r.f())
    }

    /** Rocks and meteorites sitting in the ring's dust, on the ring's own plane. */
    private fun rockInRing(p: PlanetSpec, ix: Long, iy: Long, iz: Long, x0: Double, y0: Double, z0: Double, cam: V3) {
        val reach = p.ringOuter + REACH
        val dx = cam.x - p.x; val dy = cam.y - p.y; val dz = cam.z - p.z
        if (dx * dx + dy * dy + dz * dz > reach * reach) return
        val r = Rng(Rng.mix(p.seed xor 0x12A6L, ix * 73856093L xor iy * 19349663L xor iz * 83492791L))
        val x = x0 + (0.12 + 0.76 * r.d()) * CELL; val y = y0 + (0.12 + 0.76 * r.d()) * CELL; val z = z0 + (0.12 + 0.76 * r.d()) * CELL
        if (!ringHit(p, x, y, z)) return
        if (r.d() > 0.62) return
        if (far(x, y, z, cam)) return
        val f = r.d()
        add(x, y, z, 4.0 + 22.0 * f * f + (if (r.chance(0.05f)) 55.0 else 0.0), r, 0.55f + 0.4f * r.f())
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
        const val MAX = 180
    }
}
