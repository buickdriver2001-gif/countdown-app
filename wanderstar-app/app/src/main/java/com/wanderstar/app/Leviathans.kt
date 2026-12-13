package com.wanderstar.app

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Several space leviathans in every galaxy, in random systems within one light jump of where that galaxy begins.
 * They are not marked on the map. You only find one by flying into its system. It does not fight you.
 */
object Leviathans {
    @Volatile var pinned = -1

    private var cacheSeed = Long.MIN_VALUE
    private var cacheSky = false
    private val have = HashSet<Int>()

    fun has(sys: Int): Boolean {
        if (sys !in 0 until Galaxy.COUNT) return false
        ensure()
        return sys in have
    }

    /** Where it swims around, in system metres. In the Solar System it waits past Mars, not out at Pluto. */
    fun anchor(sys: Int): V3 {
        if (RealSky.isSol(sys)) {
            val au = 780_000.0
            val ang = 5.2
            val r = 2.05 * au
            return V3(cos(ang) * r, 18_000.0, sin(ang) * r)
        }
        val rng = Rng(Rng.mix(Galaxy.seedOf(sys), 0x1E11))
        val star = Galaxy.system(sys)
        var r = 200_000.0
        for (p in star.planets) r = maxOf(r, hypot(p.x, hypot(p.y, p.z)) + 70_000)
        val ang = rng.d() * 6.283185307179586
        return V3(cos(ang) * r, (rng.d() - 0.5) * r * 0.2, sin(ang) * r)
    }

    /** The closest system that has one, or [from] itself if it does. -1 if this galaxy has none. */
    fun nearest(from: Int): Int {
        ensure()
        var best = -1
        var bestD = Float.MAX_VALUE
        for (s in systems()) {
            if (s == from) return s
            if (from !in 0 until Galaxy.COUNT) return s
            val d = Galaxy.distance(from, s)
            if (d < bestD) { bestD = d; best = s }
        }
        return best
    }

    /** Systems in this galaxy that have one. Not shown on the map. */
    fun systems(): List<Int> {
        ensure()
        return ArrayList(have)
    }

    private fun ensure() {
        val sky = RealSky.milkyWay()
        if (cacheSeed == Galaxy.SEED && cacheSky == sky && have.isNotEmpty()) return
        cacheSeed = Galaxy.SEED
        cacheSky = sky
        have.clear()
        val rng = Rng(Rng.mix(Galaxy.SEED, 0x1E11))
        val reach = Galaxy.JUMP_RANGE
        val want = 6
        fun near(from: Int): Int {
            val pool = ArrayList<Int>()
            for (i in 0 until Galaxy.COUNT) {
                if (i == from || i in have) continue
                val d = Galaxy.distance(from, i)
                if (d > 8f && d <= reach) pool.add(i)
            }
            if (pool.isEmpty()) return -1
            return pool[rng.int(pool.size)]
        }
        var guard = 0
        while (have.size < want && guard < 40) {
            guard++
            val s = near(0)
            if (s < 0) break
            have.add(s)
        }
    }
}
