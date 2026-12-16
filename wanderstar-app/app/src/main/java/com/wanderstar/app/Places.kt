package com.wanderstar.app

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * A place to find on a world: a supply pod, an abandoned outpost, a crashed ship or an ancient monolith. Where it
 * stands ([local], planet-relative), which way is up there and which way its front faces; [key] names it on its world.
 */
class Place(val key: Long, val kind: Int, val local: V3, val up: V3, val fwd: V3) {
    val name: String get() = Places.NAMES[kind]
}

/**
 * The places scattered over every world with ground, the same ones every time (from the world's seed): they sit on a
 * grid of cells over each face of the cube the world is made from, one in some cells, never in the sea or on a cliff.
 */
object Places {
    const val POD = 0
    const val OUTPOST = 1
    const val WRECK = 2
    const val MONOLITH = 3
    val NAMES = arrayOf("Supply pod", "Abandoned outpost", "Crashed ship", "Ancient monolith")
    /** What its button says. */
    val ACTION = arrayOf("OPEN\nPOD", "USE\nTERMINAL", "SALVAGE", "TOUCH\nSTONE")
    /** What its marker says under its name, before and after you've used it. */
    val HINT = arrayOf("Suit upgrade inside", "Terminal still powered", "Salvage aboard", "Glyphs glowing")
    val DONE = arrayOf("Opened", "Searched", "Salvaged", "Its glyphs are dark")
    /** How close you need to be on foot to use one (metres from its middle). */
    val REACH = doubleArrayOf(6.5, 10.0, 10.0, 7.0)
    /** How far out the ground under it is felt for (metres): the half-width of what stands there. */
    val FOOT = doubleArrayOf(3.4, 7.2, 7.0, 4.8)
    /** The most the ground may rise and fall under one (metres): steeper than this and nothing is put there. */
    val STEEP = doubleArrayOf(2.6, 3.0, 4.0, 2.6)

    /** The grid: a cell's size on the ground (metres), how many in a hundred have a place, and how far round they're found. */
    const val CELL = 1100.0
    const val CHANCE = 0.42
    const val SHOW = 3200.0

    /** Which kind stands in a cell: pods most often, monoliths least. */
    fun kindOf(h: Double): Int = when {
        h < 0.34 -> POD
        h < 0.60 -> OUTPOST
        h < 0.83 -> WRECK
        else -> MONOLITH
    }

    /** How far round each the ground is kept clear of trees, bushes, grass and loose rocks (metres). */
    val CLEAR = doubleArrayOf(6.5, 11.0, 10.5, 8.0)

    /**
     * Fills [out] with the places on [b] within [reach] of [at] (planet-relative, metres), nearest first. Every face of
     * the world near [at] is searched (so none pop up crossing from one face to the next).
     */
    fun near(b: Body, at: V3, out: ArrayList<Place>, reach: Double = SHOW) {
        out.clear()
        val R = b.R
        val w = b.world
        val seed = b.spec.seed
        val len = at.len()
        if (len < 1.0) return
        val ux = at.x / len; val uy = at.y / len; val uz = at.z / len
        val cs = CELL / R
        val reachAng = min((reach + CELL) / R, 2.0)
        // Points round the walker at the search's reach (and the walker): each face's cells are searched over the
        // span these cover on it
        val c1 = V3().cross(V3(ux, uy, uz), if (abs(uy) < 0.9) V3(0.0, 1.0, 0.0) else V3(1.0, 0.0, 0.0)).norm()
        val c2 = V3().cross(V3(ux, uy, uz), c1)
        val ring = ArrayList<V3>(17)
        ring.add(V3(ux, uy, uz))
        for (k in 0 until 16) {
            val a = k * Math.PI / 8
            val tx = c1.x * cos(a) + c2.x * sin(a); val ty = c1.y * cos(a) + c2.y * sin(a); val tz = c1.z * cos(a) + c2.z * sin(a)
            ring.add(V3(ux * cos(reachAng) + tx * sin(reachAng), uy * cos(reachAng) + ty * sin(reachAng), uz * cos(reachAng) + tz * sin(reachAng)))
        }
        for (face in 0 until 6) {
            val axis = face / 2
            val sg = if (face % 2 == 0) 1.0 else -1.0
            var u0 = 9.0; var u1 = -9.0; var v0 = 9.0; var v1 = -9.0
            var whole = false; var seen = false
            for (q in ring) {
                val m = when (axis) { 0 -> q.x; 1 -> q.y; else -> q.z } * sg
                // (past this face's horizon the projection runs off for ever: search the whole face)
                if (m <= 0.05) { whole = true; continue }
                seen = true
                val pu = when (axis) { 0 -> q.y; else -> q.x } / m
                val pv = when (axis) { 2 -> q.y; else -> q.z } / m
                u0 = min(u0, pu); u1 = max(u1, pu); v0 = min(v0, pv); v1 = max(v1, pv)
            }
            if (!seen) continue
            if (whole) { u0 = -1.0; u1 = 1.0; v0 = -1.0; v1 = 1.0 }
            if (u0 > 1.0 || u1 < -1.0 || v0 > 1.0 || v1 < -1.0) continue
            val iuA = floor(max(-1.0, u0) / cs).toInt() - 1; val iuB = floor(min(1.0, u1) / cs).toInt() + 1
            val ivA = floor(max(-1.0, v0) / cs).toInt() - 1; val ivB = floor(min(1.0, v1) / cs).toInt() + 1
            for (iu in iuA..iuB) for (iv in ivA..ivB) {
                val key = (face.toLong() shl 44) or ((iu + (1 shl 21)).toLong() shl 22) or (iv + (1 shl 21)).toLong()
                val h0 = Trade.hash01(seed xor (key * 0x9E37L + 0x51ACE))
                if (h0 > CHANCE) continue
                val u = (iu + 0.2 + 0.6 * Trade.hash01(seed + key * 13 + 5)) * cs
                val v = (iv + 0.2 + 0.6 * Trade.hash01(seed + key * 17 + 6)) * cs
                // (a point past the face's edge belongs to the next face, which makes its own)
                if (abs(u) > 1.0 || abs(v) > 1.0) continue
                val d = when (axis) { 0 -> V3(sg, u, v); 1 -> V3(u, sg, v); else -> V3(u, v, sg) }.norm()
                val ang = kotlin.math.acos((d.x * ux + d.y * uy + d.z * uz).coerceIn(-1.0, 1.0))
                if (ang * R > reach || ang > reachAng) continue
                val kind = kindOf(Trade.hash01(seed + key * 19 + 7))
                // The ground under it, felt at its middle and six points round its edge
                val t1 = V3().cross(d, if (abs(d.y) < 0.9) V3(0.0, 1.0, 0.0) else V3(1.0, 0.0, 0.0)).norm()
                val t2 = V3().cross(d, t1)
                var lo = Double.MAX_VALUE; var hi = -Double.MAX_VALUE
                var wet = false
                for (k in 0..6) {
                    val q = if (k == 0) V3(d.x, d.y, d.z) else {
                        val a = k * Math.PI / 3; val r = FOOT[kind] / R
                        V3(d.x + (t1.x * cos(a) + t2.x * sin(a)) * r, d.y + (t1.y * cos(a) + t2.y * sin(a)) * r, d.z + (t1.z * cos(a) + t2.z * sin(a)) * r).norm()
                    }
                    val hh = w.height(q.x, q.y, q.z, 1.2f).toDouble()
                    if (w.hasSea && hh < w.sea + 0.6f) wet = true
                    lo = min(lo, hh); hi = max(hi, hh)
                }
                if (wet || hi - lo > STEEP[kind]) continue
                // Set on the lowest of it (never floating), facing its own way
                val turn = 6.283 * Trade.hash01(seed + key * 23 + 8)
                val f = V3(t1.x * cos(turn) + t2.x * sin(turn), t1.y * cos(turn) + t2.y * sin(turn), t1.z * cos(turn) + t2.z * sin(turn))
                out.add(Place(key, kind, V3(d.x, d.y, d.z).scale(R + lo), d, f))
            }
        }
        out.sortBy { it.local.dist(at) }
    }

    /** A line from an outpost's log, the same at the same outpost. */
    fun log(seed: Long): String = LOGS[(Trade.hash01(seed) * LOGS.size).toInt().coerceIn(0, LOGS.size - 1)]

    /** A word of the old tongue a monolith teaches, and what it means. */
    fun word(seed: Long): Pair<String, String> {
        val r = Rng(seed xor 0x40D5L)
        val a = arrayOf("va", "el", "thr", "oru", "ka", "sei", "ny", "um", "ira", "zo", "qe", "lun")
        val b = arrayOf("n", "th", "ss", "r", "l", "x", "m", "sh", "k", "")
        val w = a[r.int(a.size)] + b[r.int(b.size)] + a[r.int(a.size)]
        val meanings = arrayOf("star", "home", "the long road", "light", "silence", "the deep", "voyager", "beginning",
            "the end of things", "gift", "water", "fire", "the sky", "friend", "memory", "journey")
        return w to meanings[r.int(meanings.size)]
    }

    private val LOGS = arrayOf(
        "\"Day 41. The supply run never came. We're taking the last ship out.\"",
        "\"Readings off the scale again. Whatever's under this ground, it's old.\"",
        "\"Note to the next crew: the dish works if you hit it.\"",
        "\"Storm season. Shutters down, power to the heaters, wait it out.\"",
        "\"Something walked past the window last night. Something tall.\"",
        "\"Survey complete. Rich seams to the north. Nobody's coming to mine them.\"",
        "\"If you're reading this, the coffee's in the second crate.\"",
        "\"The stones hum at dusk. I've started writing down the glyphs.\"",
        "\"Beacon set to repeat. If anyone hears it, we went home.\"",
        "\"Lost contact with the orbital relay. Switching to the old charts.\"",
        "\"Pod drops are landing off course. Marked the strays on the map.\"",
        "\"Three seasons out here. The sunsets are worth it.\"",
    )
}
