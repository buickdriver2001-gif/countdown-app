package com.wanderstar.app

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Wormholes. The first time a save loads with this update, one is placed in the system you are in.
 * Fly through it and a random handful of others appear across the galaxy. Most systems never have one.
 * Each joins two systems and can be flown both ways. They are not drawn as lines across the galaxy map.
 */
object Highways {
    /** How close you have to fly to the mouth before you are inside it (metres). */
    const val MOUTH = 340.0

    class Mouth(val x: Double, val y: Double, val z: Double, val other: Int)

    /** The wormhole placed in the system you were in the first time this update loaded. -1 until then. */
    @Volatile var introA = -1
    @Volatile var introB = -1
    /** Which galaxy and universe that first wormhole belongs to. It does not follow you to another galaxy. */
    @Volatile var introGalaxy = -1
    @Volatile var introUniverse = -1
    /** Set once you have flown through a wormhole. Until then, only the first one exists. */
    @Volatile var opened = false
    /**
     * How many times the web has moved since you first flew through.
     * Each time you leave a system, the one you left may close and another may open somewhere else.
     */
    @Volatile var shift = 0

    private var cacheSeed = Long.MIN_VALUE
    private var cacheA = Int.MIN_VALUE
    private var cacheB = Int.MIN_VALUE
    private var cacheOpen = false
    private var cacheShift = Int.MIN_VALUE
    private var cacheUni = Int.MIN_VALUE
    private var cacheGal = Int.MIN_VALUE
    private var cached = emptyList<Pair<Int, Int>>()
    private val mouths = HashMap<Int, Mouth>()

    /** Every wormhole in the loaded galaxy, as the two systems it joins. */
    @Synchronized
    fun pairs(): List<Pair<Int, Int>> {
        ensure()
        return cached
    }

    /** The mouth in [sys], or null if this system has none. */
    @Synchronized
    fun mouth(sys: Int): Mouth? {
        if (sys !in 0 until Galaxy.COUNT) return null
        ensure()
        return mouths[sys]
    }

    /** Forgets the first wormhole. Used when a brand-new game starts, or the first load of this update. */
    @Synchronized
    fun clearPin() {
        introA = -1
        introB = -1
        introGalaxy = -1
        introUniverse = -1
        opened = false
        shift = 0
        cacheSeed = Long.MIN_VALUE
    }

    /** Puts back the saved wormhole. Does not place a new one. */
    @Synchronized
    fun restore(a: Int, b: Int, galaxy: Int, universe: Int, open: Boolean, moved: Int) {
        introA = a
        introB = b
        introGalaxy = galaxy
        introUniverse = universe
        opened = open
        shift = moved.coerceAtLeast(0)
        cacheSeed = Long.MIN_VALUE
    }
    @Synchronized
    fun pin(sys: Int) {
        if (introA >= 0 || sys !in 0 until Galaxy.COUNT) return
        val rng = Rng(Rng.mix(Galaxy.SEED, sys.toLong() + 17))
        var other = (sys + 48 + rng.int(140)) % Galaxy.COUNT
        if (other == sys) other = (sys + 1) % Galaxy.COUNT
        introA = minOf(sys, other)
        introB = maxOf(sys, other)
        introGalaxy = Galaxy.index
        introUniverse = Universe.current
        cacheSeed = Long.MIN_VALUE
    }

    /** The player flew through. Random wormholes in other systems turn on. The first one stays until you leave again. */
    @Synchronized
    fun markOpened(): Boolean {
        if (opened) return false
        opened = true
        cacheSeed = Long.MIN_VALUE
        return true
    }

    /**
     * You just left [from] for another system in this galaxy.
     * If it had a wormhole, that one may close. If it did not, one may open somewhere else.
     * Returns a line to show, or null if nothing changed.
     */
    @Synchronized
    fun noteLeave(from: Int): String? {
        if (!opened || from !in 0 until Galaxy.COUNT || shift > 40) return null
        val had = mouth(from) != null
        val rng = Rng(System.nanoTime() xor (from.toLong() * 31 + shift))
        if (had) {
            if (!rng.chance(0.5f)) return null
            shift++
            cacheSeed = Long.MIN_VALUE
            return "The wormhole you left has closed. Another may have opened in a different system."
        }
        if (!rng.chance(0.22f)) return null
        shift++
        cacheSeed = Long.MIN_VALUE
        return "A wormhole has opened in another system."
    }

    @Synchronized
    private fun ensure() {
        val a = introA
        val b = introB
        if (cacheSeed == Galaxy.SEED && cacheA == a && cacheB == b && cacheOpen == opened && cacheShift == shift &&
            cacheUni == Universe.current && cacheGal == Galaxy.index) return
        cacheSeed = Galaxy.SEED
        cacheA = a
        cacheB = b
        cacheOpen = opened
        cacheShift = shift
        cacheUni = Universe.current
        cacheGal = Galaxy.index
        val n = Galaxy.COUNT
        val out = ArrayList<Pair<Int, Int>>()
        if (opened && n > 2) {
            val rng = Rng(Rng.mix(Galaxy.SEED, 0x110E + shift.toLong()))
            val used = HashSet<Int>()
            var guard = 0
            while (out.size < 7 && guard < 500) {
                guard++
                val p = rng.int(n)
                val q = rng.int(n)
                if (p == q || p in used || q in used) continue
                out.add(p to q)
                used.add(p)
                used.add(q)
            }
        }
        val introHere = a in 0 until n && b in 0 until n && a != b &&
            introUniverse == Universe.current && introGalaxy == Galaxy.index
        if (introHere && shift == 0) {
            out.removeAll { it.first == a || it.second == a || it.first == b || it.second == b }
            out.add(0, minOf(a, b) to maxOf(a, b))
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

    /** A point outside the busy part of the system, the same every time for this pair. Not past the far ice. */
    private fun place(sys: Int, other: Int): V3 {
        val rng = Rng(Rng.mix(Galaxy.seedOf(sys), other.toLong() + 91))
        val star = Galaxy.system(sys)
        val orbits = ArrayList<Double>()
        for (p in star.planets) if (!p.moon) orbits.add(hypot(p.x, hypot(p.y, p.z)))
        for (g in star.giants) orbits.add(hypot(g.x, hypot(g.y, g.z)))
        orbits.sort()
        var r = if (orbits.isEmpty()) 220_000.0 else maxOf(orbits[orbits.size / 2] * 2.15, 200_000.0)
        repeat(6) {
            var hit = r
            for (p in star.planets) {
                val d = hypot(p.x, hypot(p.y, p.z))
                val pad = p.radius * 6 + 40_000
                if (kotlin.math.abs(d - r) < pad) hit = maxOf(hit, d + pad)
            }
            for (g in star.giants) {
                val d = hypot(g.x, hypot(g.y, g.z))
                val pad = g.radius * 6 + 40_000
                if (kotlin.math.abs(d - r) < pad) hit = maxOf(hit, d + pad)
            }
            if (hit <= r) return@repeat
            r = hit
        }
        val ang = rng.d() * 6.283185307179586
        val elev = (rng.d() - 0.5) * 0.4
        val c = cos(elev)
        return V3(cos(ang) * c * r, sin(elev) * r, sin(ang) * c * r)
    }
}
