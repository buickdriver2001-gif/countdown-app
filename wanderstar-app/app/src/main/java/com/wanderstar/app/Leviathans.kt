package com.wanderstar.app

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * A space leviathan in some systems of every galaxy. It does not fight the player.
 * [pinned] is the system the mystery scan pointed at, so that one always has the creature.
 */
object Leviathans {
    @Volatile var pinned = -1

    private var cacheSeed = Long.MIN_VALUE
    private val have = HashSet<Int>()

    fun has(sys: Int): Boolean {
        if (sys !in 0 until Galaxy.COUNT) return false
        ensure()
        return sys == pinned || sys in have
    }

    /** Where it swims around, in system metres. */
    fun anchor(sys: Int): V3 {
        val rng = Rng(Rng.mix(Galaxy.seedOf(sys), 0x1E11))
        val star = Galaxy.system(sys)
        var r = 200_000.0
        for (p in star.planets) r = maxOf(r, hypot(p.x, hypot(p.y, p.z)) + 70_000)
        val ang = rng.d() * 6.283185307179586
        return V3(cos(ang) * r, (rng.d() - 0.5) * r * 0.2, sin(ang) * r)
    }

    /** Systems in this galaxy that have one. */
    fun systems(): List<Int> {
        ensure()
        val out = ArrayList(have)
        if (pinned in 0 until Galaxy.COUNT && pinned !in have) out.add(pinned)
        return out
    }

    private fun ensure() {
        if (cacheSeed == Galaxy.SEED && have.isNotEmpty()) return
        cacheSeed = Galaxy.SEED
        have.clear()
        var i = 7
        while (i < Galaxy.COUNT) {
            if (Rng(Rng.mix(Galaxy.seedOf(i), 0x1E11)).chance(0.62f)) have.add(i)
            i += 11
        }
    }
}
