package com.wanderstar.app

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * A few wormholes in each galaxy. Each one joins two systems and can be flown both ways.
 * The pair in the system you start this version in is pinned so there is always one to find.
 */
object Highways {
    /** How close you have to fly to the mouth before you are inside it (metres). */
    const val MOUTH = 340.0

    class Mouth(val x: Double, val y: Double, val z: Double, val other: Int)

    /** The wormhole placed in the system you were in when this version started. -1 until then. */
    @Volatile var introA = -1
    @Volatile var introB = -1

    private var cacheSeed = Long.MIN_VALUE
    private var cacheA = Int.MIN_VALUE
    private var cacheB = Int.MIN_VALUE
    private var cached = emptyList<Pair<Int, Int>>()
    private val mouths = HashMap<Int, Mouth>()

    /** Every wormhole in the loaded galaxy, as the two systems it joins. */
    fun pairs(): List<Pair<Int, Int>> {
        ensure()
        return cached
    }

    /** The mouth in [sys], or null if this system has none. */
    fun mouth(sys: Int): Mouth? {
        if (sys !in 0 until Galaxy.COUNT) return null
        ensure()
        return mouths[sys]
    }

    private fun ensure() {
        val a = introA
        val b = introB
        if (cacheSeed == Galaxy.SEED && cacheA == a && cacheB == b && cached.isNotEmpty()) return
        cacheSeed = Galaxy.SEED
        cacheA = a
        cacheB = b
        val used = HashSet<Int>()
        val out = ArrayList<Pair<Int, Int>>()
        val rng = Rng(Rng.mix(Galaxy.SEED, 0x110E))
        val n = Galaxy.COUNT
        var i = 3
        while (i < n - 4) {
            val p = i
            var q = (i + 37 + rng.int(90)) % n
            if (q == p) q = (p + 50) % n
            if (p !in used && q !in used) {
                out.add(p to q)
                used.add(p)
                used.add(q)
            }
            i += 11
        }
        if (a in 0 until n && b in 0 until n && a != b) {
            out.removeAll { it.first == a || it.second == a || it.first == b || it.second == b }
            val lo = minOf(a, b)
            val hi = maxOf(a, b)
            out.add(0, lo to hi)
        }
        cached = out
        mouths.clear()
        for ((p, q) in out) {
            val vp = place(p, q)
            val vq = place(q, p)
            mouths[p] = Mouth(vp.x, vp.y, vp.z, q)
            mouths[q] = Mouth(vq.x, vq.y, vq.z, p)
        }
    }

    /** A point well outside the planets, the same every time for this pair. */
    private fun place(sys: Int, other: Int): V3 {
        val rng = Rng(Rng.mix(Galaxy.seedOf(sys), other.toLong() + 91))
        val star = Galaxy.system(sys)
        var r = 160_000.0
        for (p in star.planets) r = maxOf(r, hypot(p.x, hypot(p.y, p.z)) + p.radius * 4 + 40_000)
        star.giant?.let { r = maxOf(r, hypot(it.x, hypot(it.y, it.z)) + it.radius * 3) }
        val ang = rng.d() * 6.283185307179586
        val elev = (rng.d() - 0.5) * 0.5
        val c = kotlin.math.cos(elev)
        return V3(cos(ang) * c * r, sin(elev) * r, sin(ang) * c * r)
    }
}
