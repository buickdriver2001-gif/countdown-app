package com.wildmark.app

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * The hunting grounds: the ruined castle at the heart of a wild land, and round it six more areas joined by passes,
 * numbered like a hunter's map. The ground is level everywhere (y = 0); cliffs wall each area in, so where you can go
 * is the areas and the passes between them. The beasts are too big for the castle gate: they come and go by the
 * breaches in its walls.
 */
object Atlas {
    /** An area: its number on the map, its name, where it is (a round clearing), and what kind of land it is. */
    class Area(val no: Int, val name: String, val x: Float, val z: Float, val r: Float, val kind: Int)

    /**
     * A piece of walkable land: a straight band from (x0, z0) to (x1, z1), [r] either side (a round clearing when the
     * ends meet). [beasts]: the monsters can use it. [cam]: how far past its edge the camera may go.
     */
    class Shape(val x0: Float, val z0: Float, val x1: Float, val z1: Float, val r: Float, val beasts: Boolean, val cam: Float, val area: Int)

    /** A way the beasts go from one area to another: the points they walk through, from [a] to [b]. */
    class Way(val a: Int, val b: Int, val pts: Array<FloatArray>)

    const val COURTYARD = 0; const val MEADOW = 1; const val FOREST = 2; const val MARSH = 3
    const val HIGHLANDS = 4; const val FROST = 5; const val PEAK = 6
    const val COUNT = 7

    val AREAS = arrayOf(
        Area(1, "Castle Courtyard", 0f, 0f, 41f, COURTYARD),
        Area(2, "Gate Meadow", 0f, -112f, 46f, MEADOW),
        Area(3, "Whisperwood", -125f, -150f, 50f, FOREST),
        Area(4, "Mirefen", -128f, -15f, 48f, MARSH),
        Area(5, "Windswept Highlands", 118f, 92f, 46f, HIGHLANDS),
        Area(6, "Frost Hollow", 135f, -75f, 44f, FROST),
        Area(7, "Ember Peak", 60f, 185f, 44f, PEAK))

    /**
     * The two breaches in the castle wall (angles round from north): the beasts' ways in and out. Each is two lengths
     * of the wall's 48 knocked clean away, between columns of the courtyard's ring and clear of the towers.
     */
    const val BREACH_NE = (10 * 2 * PI / 48).toFloat()
    const val BREACH_W = (-14 * 2 * PI / 48).toFloat()
    /** Half the width of each breach's gap (radians). */
    const val BREACH_HALF = (2 * PI / 48).toFloat()

    /** Is the wall knocked clean away at angle [a] (the open middle of a breach)? */
    fun breachOpen(a: Float): Boolean = kotlin.math.abs(wrapAngle(a - BREACH_NE)) < BREACH_HALF || kotlin.math.abs(wrapAngle(a - BREACH_W)) < BREACH_HALF

    private fun at(a: Float, r: Float) = floatArrayOf(sin(a) * r, cos(a) * r)

    /** Every piece of walkable land: the areas, then the passes. */
    val SHAPES: Array<Shape> = run {
        val list = ArrayList<Shape>()
        for (a in AREAS) list.add(Shape(a.x, a.z, a.x, a.z, a.r, true, if (a.kind == COURTYARD) 3.3f else 1.2f, a.kind))
        fun pass(x0: Float, z0: Float, x1: Float, z1: Float, r: Float, beasts: Boolean, cam: Float, area: Int) = list.add(Shape(x0, z0, x1, z1, r, beasts, cam, area))
        // Out through the gatehouse (too narrow for the beasts), then the road down to the meadow
        pass(0f, -38f, 0f, -58f, 2.4f, false, 0.3f, MEADOW)
        pass(0f, -59f, 0f, -70f, 6f, false, 1.2f, MEADOW)
        // The north-east breach, and the valley beyond it up to the highlands
        val ne0 = at(BREACH_NE, 34f); val ne1 = at(BREACH_NE, 62f); val ne2 = at(BREACH_NE, 60f)
        pass(ne0[0], ne0[1], ne1[0], ne1[1], 4.6f, true, 1.0f, HIGHLANDS)
        pass(ne2[0], ne2[1], 88f, 64f, 8.5f, true, 1.2f, HIGHLANDS)
        // The west breach, and the way down into the marsh
        val w0 = at(BREACH_W, 34f); val w1 = at(BREACH_W, 62f)
        pass(w0[0], w0[1], w1[0], w1[1], 4.6f, true, 1.0f, MARSH)
        pass(w1[0], w1[1], -92f, -16f, 8f, true, 1.2f, MARSH)
        pass(-38f, -122f, -82f, -137f, 8f, true, 1.2f, FOREST)       // meadow to the forest
        pass(-127f, -55f, -126f, -108f, 8f, true, 1.2f, FOREST)      // marsh to the forest
        pass(38f, -103f, 98f, -86f, 8f, true, 1.2f, FROST)           // meadow to the frost hollow
        pass(124f, 50f, 132f, -36f, 8f, true, 1.2f, FROST)           // highlands to the frost hollow
        pass(100f, 130f, 76f, 148f, 8f, true, 1.2f, PEAK)            // highlands up to the peak
        list.toTypedArray()
    }

    val WAYS = arrayOf(
        Way(COURTYARD, HIGHLANDS, arrayOf(at(BREACH_NE, 28f), at(BREACH_NE, 61f), floatArrayOf(90f, 67f))),
        Way(COURTYARD, MARSH, arrayOf(at(BREACH_W, 28f), at(BREACH_W, 61f), floatArrayOf(-94f, -16f))),
        Way(MEADOW, FOREST, arrayOf(floatArrayOf(-36f, -121f), floatArrayOf(-84f, -138f))),
        Way(MARSH, FOREST, arrayOf(floatArrayOf(-127f, -53f), floatArrayOf(-126f, -110f))),
        Way(MEADOW, FROST, arrayOf(floatArrayOf(36f, -103f), floatArrayOf(100f, -86f))),
        Way(HIGHLANDS, FROST, arrayOf(floatArrayOf(124f, 52f), floatArrayOf(132f, -38f))),
        Way(HIGHLANDS, PEAK, arrayOf(floatArrayOf(101f, 128f), floatArrayOf(75f, 150f))))

    // ------------------------------------------------------------------ where you can go

    /** Distance from (x, z) to the middle line of [s], and the nearest point on it (into [near]). */
    private fun core(s: Shape, x: Float, z: Float, near: FloatArray?): Float {
        val ex = s.x1 - s.x0; val ez = s.z1 - s.z0
        val l2 = ex * ex + ez * ez
        val k = if (l2 < 1e-4f) 0f else (((x - s.x0) * ex + (z - s.z0) * ez) / l2).coerceIn(0f, 1f)
        val px = s.x0 + ex * k; val pz = s.z0 + ez * k
        if (near != null) { near[0] = px; near[1] = pz }
        val dx = x - px; val dz = z - pz
        return sqrt(dx * dx + dz * dz)
    }

    /** How a body of [margin] bulk fits in [s]: its usable radius (never squeezed to nothing). */
    private fun fit(s: Shape, margin: Float) = s.r - min(margin, s.r - 1f)

    /**
     * How far (x, z) is inside the land a body of [margin] bulk may stand on (negative: how far outside it). [beast]:
     * only the land the beasts may use.
     */
    fun room(x: Float, z: Float, margin: Float = 0f, beast: Boolean = false): Float {
        var best = -1e9f
        for (s in SHAPES) {
            if (beast && !s.beasts) continue
            val v = fit(s, margin) - core(s, x, z, null)
            if (v > best) best = v
        }
        return best
    }

    private val tmp2 = FloatArray(2)

    /**
     * Keeps a body at (p[0], p[1]) on the land: moved back to the nearest edge if it has left it. True if it moved.
     * (For the drawing thread's update only: shares a scratch array.)
     */
    fun keepIn(p: FloatArray, margin: Float = 0f, beast: Boolean = false): Boolean {
        var best: Shape? = null; var bestV = -1e9f
        for (s in SHAPES) {
            if (beast && !s.beasts) continue
            val v = fit(s, margin) - core(s, p[0], p[1], null)
            if (v >= 0f) return false
            if (v > bestV) { bestV = v; best = s }
        }
        val s = best ?: return false
        val d = core(s, p[0], p[1], tmp2)
        val r = fit(s, margin) - 0.01f
        if (d < 1e-4f) { p[0] = tmp2[0]; p[1] = tmp2[1]; return true }
        p[0] = tmp2[0] + (p[0] - tmp2[0]) / d * r; p[1] = tmp2[1] + (p[1] - tmp2[1]) / d * r
        return true
    }

    /** May the camera be at (x, z)? (A little past the edge of the land is fine: the cliffs start further out.) */
    fun cameraRoom(x: Float, z: Float): Float {
        var best = -1e9f
        for (s in SHAPES) { val v = s.r + s.cam - core(s, x, z, null); if (v > best) best = v }
        return best
    }

    /**
     * Which area (x, z) is in, staying with [current] until it's clearly in another (so walking along where two meet
     * doesn't flicker between them).
     */
    fun areaFirm(x: Float, z: Float, current: Int): Int {
        var best = -1; var bestV = -1e9f; var curV = -1e9f
        for (s in SHAPES) {
            val v = s.r - core(s, x, z, null)
            if (v > bestV) { bestV = v; best = s.area }
            if (s.area == current && v > curV) curV = v
        }
        if (best < 0 || bestV <= -2f) return current
        return if (best == current || curV < -0.5f || bestV - curV > 3f) best else current
    }

    /** The area whose clearing (x, z) is in or nearest to (passes don't count): where to work out a way from. */
    fun nearestDisc(x: Float, z: Float): Int {
        var best = 0; var bestV = 1e9f
        for (a in AREAS) { val v = dist(x, z, a.x, a.z) - a.r; if (v < bestV) { bestV = v; best = a.kind } }
        return best
    }

    /** Which area (x, z) is in: the area whose clearing (or pass) holds it best; -1 off the land. */
    fun areaAt(x: Float, z: Float): Int {
        var best = -1; var bestV = -1e9f
        for (s in SHAPES) {
            val v = s.r - core(s, x, z, null)
            if (v > bestV) { bestV = v; best = s.area }
        }
        return if (bestV > -2f) best else -1
    }

    /** A random spot well inside area [a], with room for [margin] of bulk, clear of anything standing there. */
    fun spotIn(a: Int, rnd: Random, margin: Float, keepFrom: FloatArray? = null): FloatArray {
        val ar = AREAS[a]
        for (tries in 0 until 40) {
            val ang = rnd.nextFloat() * 2f * PI.toFloat()
            val rr = sqrt(rnd.nextFloat()) * (ar.r - margin - 3f).coerceAtLeast(2f)
            val x = ar.x + sin(ang) * rr; val z = ar.z + cos(ang) * rr
            if (room(x, z, margin, true) < 0f) continue
            if (OBSTACLES.any { val dx = x - it[0]; val dz = z - it[1]; dx * dx + dz * dz < (it[2] + margin + 1f) * (it[2] + margin + 1f) }) continue
            if (keepFrom != null) { val dx = x - keepFrom[0]; val dz = z - keepFrom[1]; if (dx * dx + dz * dz < keepFrom[2] * keepFrom[2]) continue }
            return floatArrayOf(x, z)
        }
        return floatArrayOf(ar.x, ar.z)
    }

    // ------------------------------------------------------------------ the beasts' ways

    /** The areas next to [a] that the beasts can walk to. */
    fun neighbours(a: Int): List<Int> = WAYS.filter { it.a == a || it.b == a }.map { if (it.a == a) it.b else it.a }

    /**
     * The points a beast walks through to get from area [from] to area [to] (the passes on the shortest way), not
     * including where it ends up inside [to]. Empty if they're the same area.
     */
    fun route(from: Int, to: Int): List<FloatArray> {
        if (from == to || from < 0 || to < 0) return emptyList()
        val prev = IntArray(COUNT) { -1 }
        val seen = BooleanArray(COUNT)
        val q = ArrayDeque<Int>()
        q.add(from); seen[from] = true
        while (q.isNotEmpty()) {
            val c = q.removeFirst()
            if (c == to) break
            for (n in neighbours(c)) if (!seen[n]) { seen[n] = true; prev[n] = c; q.add(n) }
        }
        if (!seen[to]) return emptyList()
        val chain = ArrayList<Int>()
        var c = to
        while (c != from) { chain.add(c); c = prev[c] }
        chain.add(from); chain.reverse()
        val out = ArrayList<FloatArray>()
        for (i in 0 until chain.size - 1) {
            val a = chain[i]; val b = chain[i + 1]
            val w = WAYS.first { (it.a == a && it.b == b) || (it.a == b && it.b == a) }
            if (w.a == a) out.addAll(w.pts) else out.addAll(w.pts.reversed())
        }
        return out
    }

    // ------------------------------------------------------------------ the beasts' homes

    /** Where each monster lives (and goes back to), and where it lies down to sleep when it's badly hurt. */
    fun home(species: Int): Int = when (species) {
        Species.RUKKA -> FOREST; Species.URSAK -> FROST; Species.BRAMOK -> MARSH; Species.KAELOS -> PEAK; else -> COURTYARD
    }

    /** The pool of lava on the Ember Peak (x, z, radius): it burns whoever wades into it. */
    val LAVA = floatArrayOf(60f + 16f, 185f - 12f, 5f)

    private val NESTS = arrayOf(floatArrayOf(-140f, -170f), floatArrayOf(148f, -92f), floatArrayOf(-142f, -4f), floatArrayOf(66f, 202f))

    fun nest(species: Int): FloatArray = when (species) {
        Species.RUKKA -> NESTS[0]; Species.URSAK -> NESTS[1]; Species.BRAMOK -> NESTS[2]; Species.KAELOS -> NESTS[3]
        else -> Land.NEST
    }

    /** Words for where a nest is ("by the keep doors"). */
    fun nestWords(species: Int): String = when (species) {
        Species.RUKKA -> "in the depths of the Whisperwood"
        Species.URSAK -> "under the ice of the Frost Hollow"
        Species.BRAMOK -> "in the mud of the Mirefen"
        Species.KAELOS -> "high on the Ember Peak"
        else -> "by the keep doors"
    }

    // ------------------------------------------------------------------ what stands in the way

    /** Kinds of thing standing out in the wilds (for their looks). */
    const val OB_COLUMN = 0; const val OB_TREE = 1; const val OB_DEAD_TREE = 2; const val OB_STONE = 3
    const val OB_SPIRE = 4; const val OB_BASALT = 5; const val OB_TOWER = 6; const val OB_OAK = 7

    /**
     * Everything you walk round and can't pass through, castle columns included: x, z, radius, height, kind. Spread
     * by a fixed seed, so the drawing and the hunt always agree.
     */
    val OBSTACLES: Array<FloatArray> = run {
        val list = ArrayList<FloatArray>()
        for (c in Land.TREES) list.add(floatArrayOf(c[0], c[1], c[2], c[3], OB_COLUMN.toFloat()))
        val rnd = Random(4242)
        fun clearOfPasses(x: Float, z: Float, gap: Float): Boolean {
            for (s in SHAPES) {
                if (s.x0 == s.x1 && s.z0 == s.z1) continue
                if (core(s, x, z, null) < s.r + gap) return false
            }
            return true
        }
        fun scatter(area: Int, n: Int, minR: Float, maxR: Float, h0: Float, h1: Float, kind: Int, spacing: Float, clear: Float, edge: Float) {
            val a = AREAS[area]
            var made = 0; var tries = 0
            while (made < n && tries < n * 60) {
                tries++
                val ang = rnd.nextFloat() * 2f * PI.toFloat()
                val rr = sqrt(rnd.nextFloat()) * (a.r - edge)
                val x = a.x + sin(ang) * rr; val z = a.z + cos(ang) * rr
                if (rr < clear) continue
                val r = minR + rnd.nextFloat() * (maxR - minR)
                if (!clearOfPasses(x, z, r + 3f)) continue
                if (list.any { val dx = x - it[0]; val dz = z - it[1]; dx * dx + dz * dz < (spacing + it[2] + r) * (spacing + it[2] + r) }) continue
                // (the beasts' nests stay clear)
                if (NESTS.any { val dx = x - it[0]; val dz = z - it[1]; dx * dx + dz * dz < (r + 8f) * (r + 8f) }) continue
                list.add(floatArrayOf(x, z, r, h0 + rnd.nextFloat() * (h1 - h0), kind.toFloat()))
                made++
            }
        }
        // The forest: tall pines, a clearing in the middle to fight in
        scatter(FOREST, 42, 0.7f, 1.15f, 16f, 24f, OB_TREE, 5.5f, 15f, 3f)
        // The marsh: dead trees standing out of the mud
        scatter(MARSH, 11, 0.45f, 0.7f, 7f, 11f, OB_DEAD_TREE, 9f, 14f, 4f)
        // The meadow: a ruined watchtower by the road, a few old oaks
        list.add(floatArrayOf(24f, -128f, 3.6f, 11f, OB_TOWER.toFloat()))
        scatter(MEADOW, 6, 0.8f, 1.1f, 9f, 12f, OB_OAK, 12f, 16f, 6f)
        // The highlands: a ring of standing stones, and a few more out on the moor
        for (k in 0 until 7) {
            val a = k / 7f * 2f * PI.toFloat() + 0.3f
            list.add(floatArrayOf(132f + sin(a) * 13f, 104f + cos(a) * 13f, 1.0f, 4.5f + (k % 3) * 0.8f, OB_STONE.toFloat()))
        }
        scatter(HIGHLANDS, 4, 1.0f, 1.3f, 3.5f, 5.5f, OB_STONE, 14f, 10f, 6f)
        // The frost hollow: spires of ice
        scatter(FROST, 9, 1.2f, 1.9f, 6f, 13f, OB_SPIRE, 9f, 14f, 4f)
        // The peak: clusters of black basalt columns
        scatter(PEAK, 8, 1.4f, 2.2f, 4f, 9f, OB_BASALT, 9f, 14f, 4f)
        list.toTypedArray()
    }

    /** The beasts' nests stay clear (checked by the tests). */
    fun nestClear(species: Int): Boolean {
        val n = nest(species)
        return OBSTACLES.none { val dx = n[0] - it[0]; val dz = n[1] - it[1]; dx * dx + dz * dz < (it[2] + 4f) * (it[2] + 4f) }
    }

    /** How far apart two points are on the ground. */
    fun dist(ax: Float, az: Float, bx: Float, bz: Float): Float { val dx = ax - bx; val dz = az - bz; return sqrt(dx * dx + dz * dz) }
}
