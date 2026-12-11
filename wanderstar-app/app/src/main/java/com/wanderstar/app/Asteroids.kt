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
    /** Whether the camera's in the field (for a warning the first time). */
    var inside = false; private set

    fun update(sys: StarSystem, cam: V3) {
        val b = sys.belt
        if (b == null) { near.clear(); inside = false; return }
        if (forSys == sys.index && !cx.isNaN() && cam.dist(V3(cx, cy, cz)) < 350) return
        forSys = sys.index; cx = cam.x; cy = cam.y; cz = cam.z
        near.clear()
        val rr = sqrt(cam.x * cam.x + cam.z * cam.z)
        inside = abs(rr - b.radius) < b.halfWidth && abs(cam.y) < b.halfHeight
        if (abs(rr - b.radius) > b.halfWidth + REACH || abs(cam.y) > b.halfHeight + REACH) return
        val ix0 = floor(cam.x / CELL).toLong(); val iy0 = floor(cam.y / CELL).toLong(); val iz0 = floor(cam.z / CELL).toLong()
        val n = (REACH / CELL).toInt() + 1
        for (i in -n..n) for (j in -n..n) for (k in -n..n) {
            val ix = ix0 + i; val iy = iy0 + j; val iz = iz0 + k
            val r = Rng(Rng.mix(b.seed, ix * 73856093L xor iy * 19349663L xor iz * 83492791L))
            val x = (ix + 0.15 + 0.7 * r.d()) * CELL; val y = (iy + 0.15 + 0.7 * r.d()) * CELL; val z = (iz + 0.15 + 0.7 * r.d()) * CELL
            val rad = sqrt(x * x + z * z)
            val fw = 1.0 - abs(rad - b.radius) / b.halfWidth; val fh = 1.0 - abs(y) / b.halfHeight
            if (fw <= 0 || fh <= 0) continue
            if (r.d() > 0.55 * fw * fh + 0.08) continue
            val dx = x - cam.x; val dy = y - cam.y; val dz = z - cam.z
            if (dx * dx + dy * dy + dz * dz > REACH * REACH) continue
            val f = r.d()
            val size = 18.0 + 110.0 * f * f * f + (if (r.chance(0.04f)) 260.0 else 0.0)
            near.add(Rock(V3(x, y, z), size, V3(r.d() - 0.5, r.d() - 0.5, r.d() - 0.5).norm(), 0.05 + r.d() * 0.3, r.d() * 6.28, 0.75f + 0.5f * r.f()))
        }
        near.sortBy { it.pos.dist(cam) }
        while (near.size > MAX) near.removeAt(near.size - 1)
    }

    companion object {
        const val CELL = 650.0
        const val REACH = 5000.0
        const val MAX = 110
    }
}
