package com.wanderstar.app

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * The shapes of plants and rocks, each built once and drawn many times (one copy per plant, turned, sized and
 * tinted to suit its world). Built on [ShipModel.Builder]; the third material number is read differently here:
 * "metal" is how much the world's tint applies, "rough" how much it sways in the wind, "glow" how much it shines.
 * Plants stand on +y with their base at 0.
 */
object FloraModel {
    const val TREE = 0; const val TREE_FAR = 1
    const val PINE = 2; const val PINE_FAR = 3
    const val FUNGUS = 4; const val SPIRE = 5; const val CACTUS = 6
    const val BUSH = 7; const val GRASS = 8; const val ROCK = 9
    const val BIRCH = 10; const val BIRCH_FAR = 11; const val SNOWPINE = 12; const val SNOWPINE_FAR = 13
    const val PALM = 14; const val DEAD = 15; const val FLOWERS = 16; const val BERRIES = 17
    const val COUNT = 18

    /** The simpler shape a tree kind uses far off (itself if it has none). */
    fun farOf(kind: Int) = when (kind) { TREE -> TREE_FAR; PINE -> PINE_FAR; BIRCH -> BIRCH_FAR; SNOWPINE -> SNOWPINE_FAR; else -> kind }
    /** A far shape (only drawn far off). */
    fun isFar(kind: Int) = kind == TREE_FAR || kind == PINE_FAR || kind == BIRCH_FAR || kind == SNOWPINE_FAR
    /** Trees with far shapes (drawn near only; their far shapes take over). */
    fun hasFar(kind: Int) = kind == TREE || kind == PINE || kind == BIRCH || kind == SNOWPINE
    /** Small plants, seen about as far as bushes. */
    fun isShrub(kind: Int) = kind == BUSH || kind == FLOWERS || kind == BERRIES

    /** A plain name for the discoveries log. */
    fun plantName(kind: Int): String = when (kind) {
        TREE, TREE_FAR -> "Broadleaf tree"
        PINE, PINE_FAR -> "Pine"
        FUNGUS -> "Giant mushroom"
        SPIRE -> "Crystal spire"
        CACTUS -> "Cactus"
        BUSH -> "Bush"
        GRASS -> "Grass"
        ROCK -> "Rock"
        BIRCH, BIRCH_FAR -> "Birch"
        SNOWPINE, SNOWPINE_FAR -> "Snow pine"
        PALM -> "Palm"
        DEAD -> "Dead tree"
        FLOWERS -> "Flowers"
        BERRIES -> "Berry bush"
        else -> "Plant"
    }

    private fun m(c: Float, tint: Float, sway: Float, glow: Float = 0f) = ShipModel.Mat(floatArrayOf(c, c, c), tint, sway, glow)
    private fun m(r: Float, g: Float, b: Float, tint: Float, sway: Float, glow: Float = 0f) = ShipModel.Mat(floatArrayOf(r, g, b), tint, sway, glow)

    /** The kinds that have a made (CC0) model: assets/models/flora_<name>.wsf (see tools/convert_flora.py). */
    private val MADE = mapOf(TREE to "tree", TREE_FAR to "tree_far", PINE to "pine", PINE_FAR to "pine_far",
        BUSH to "bush", ROCK to "rock", CACTUS to "cactus", FUNGUS to "fungus", SPIRE to "spire", GRASS to "grass",
        BIRCH to "birch", BIRCH_FAR to "birch_far", SNOWPINE to "snowpine", SNOWPINE_FAR to "snowpine_far",
        PALM to "palm", DEAD to "dead", FLOWERS to "flowers", BERRIES to "berries")

    /**
     * A kind's made model, ready to upload as [build]'s would be (12 floats a vertex, then indices); null if it hasn't
     * one, or it's missing or bad (then it's built from shapes).
     */
    fun made(kind: Int, load: (String) -> ByteArray?): Pair<ByteBuffer, ShortArray>? {
        val name = MADE[kind] ?: return null
        return try {
            val bytes = load("models/flora_$name.wsf") ?: return null
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            if (bb.get().toInt() != 'W'.code || bb.get().toInt() != 'S'.code || bb.get().toInt() != 'F'.code || bb.get().toInt() != '1'.code) return null
            val nv = bb.int; val ni = bb.int
            if (nv <= 0 || ni <= 0 || nv >= 32768 || ni % 3 != 0 || 12 + nv.toLong() * 48 + ni.toLong() * 2 > bytes.size) return null
            val v = ByteBuffer.allocateDirect(nv * 48).order(ByteOrder.nativeOrder())
            for (i in 0 until nv * 12) v.putFloat(bb.float)
            v.flip()
            val idx = ShortArray(ni) { bb.short }
            for (k in idx) if ((k.toInt() and 0xffff) >= nv) return null
            v to idx
        } catch (_: Exception) { null }
    }

    fun build(kind: Int): ShipModel.Builder {
        val b = ShipModel.Builder()
        when (kind) {
            TREE -> tree(b, 8, 12, 5)
            TREE_FAR -> tree(b, 4, 6, 3)
            PINE -> pine(b, 10, 5)
            PINE_FAR -> pine(b, 6, 3)
            FUNGUS -> fungus(b)
            SPIRE -> spire(b)
            CACTUS -> cactus(b)
            BUSH -> bush(b)
            GRASS -> grass(b)
            ROCK -> rock(b)
            // (the newer kinds' stand-ins, if their models can't be read)
            BIRCH, PALM, DEAD -> tree(b, 8, 12, 5)
            BIRCH_FAR -> tree(b, 4, 6, 3)
            SNOWPINE -> pine(b, 10, 5)
            SNOWPINE_FAR -> pine(b, 6, 3)
            FLOWERS, BERRIES -> bush(b)
        }
        return b
    }

    /** A rough ball: an ellipsoid pushed in and out a little, darker underneath and inside (where less light gets). */
    private fun blob(b: ShipModel.Builder, cx: Float, cy: Float, cz: Float, rx: Float, ry: Float, rz: Float, nu: Int, nv: Int,
                     seed: Int, bump: Float, tint: Float, sway: Float, base: Float, glow: Float = 0f) {
        b.grid(nu + 1, nv, true, false, { i, j, out ->
            val th = PI.toFloat() * i / nu
            val ph = 2 * PI.toFloat() * j / nv
            val k = 1f + bump * (sin(ph * 3f + seed * 1.7f + th * 2.3f) * 0.5f + sin(ph * 5f - seed * 2.1f + th * 4.1f) * 0.3f + sin(th * 7f + seed) * 0.2f)
            out[0] = cx + rx * k * sin(th) * sin(ph)
            out[1] = cy + ry * k * cos(th)
            out[2] = cz + rz * k * sin(th) * cos(ph)
        }) { p, _ ->
            val shade = base * (0.5f + 0.5f * ((p[1] - cy) / ry * 0.5f + 0.5f).coerceIn(0f, 1f))
            m(shade, tint, sway, glow)
        }
    }

    /** A tapering, slightly bending trunk from [y0] to [y1]. */
    private fun trunk(b: ShipModel.Builder, y0: Float, y1: Float, r0: Float, r1: Float, bend: Float, nu: Int, nv: Int,
                      r: Float, g: Float, bl: Float, tint: Float = 0f) {
        b.grid(nu, nv, true, false, { i, j, out ->
            val t = i / (nu - 1f)
            val a = 2 * PI.toFloat() * j / nv
            val rr = (r0 + (r1 - r0) * t) * (if (i == 0) 1.45f else 1f)
            val ox = bend * sin(t * 2.2f)
            out[0] = ox + cos(a) * rr; out[1] = y0 + (y1 - y0) * t; out[2] = sin(a) * rr
        }) { p, _ -> val k = 0.7f + 0.3f * (p[1] - y0) / (y1 - y0); m(r * k, g * k, bl * k, tint, 0.25f * (p[1] - y0) / (y1 - y0)) }
    }

    private fun tree(b: ShipModel.Builder, nu: Int, nv: Int, blobs: Int) {
        trunk(b, -0.4f, 4.6f, 0.34f, 0.15f, 0.25f, if (nu > 5) 6 else 2, if (nu > 5) 10 else 6, 0.075f, 0.05f, 0.032f)
        val spots = arrayOf(floatArrayOf(0.25f, 5.3f, 0f, 2.4f), floatArrayOf(-1.4f, 4.6f, 0.6f, 1.7f), floatArrayOf(1.5f, 4.5f, -0.5f, 1.8f),
            floatArrayOf(0.2f, 4.4f, 1.6f, 1.6f), floatArrayOf(0.4f, 4.5f, -1.6f, 1.6f))
        for (k in 0 until blobs) {
            val s = spots[k]
            blob(b, s[0], s[1], s[2], s[3], s[3] * 0.78f, s[3], nu, nv, k, 0.13f, 1f, 1f, 0.95f)
        }
    }

    private fun pine(b: ShipModel.Builder, nv: Int, tiers: Int) {
        trunk(b, -0.4f, 8.2f, 0.28f, 0.06f, 0f, if (nv > 6) 4 else 2, if (nv > 6) 8 else 5, 0.07f, 0.045f, 0.03f)
        for (t in 0 until tiers) {
            val f = t / (tiers - 1f)
            val y = 1.6f + f * 6.0f
            val rad = 2.5f - f * 1.8f
            val h = 2.6f - f * 1.0f
            // A drooping cone: point at the top, a ragged rim below
            b.grid(3, nv, true, false, { i, j, out ->
                val a = 2 * PI.toFloat() * j / nv + t * 0.7f
                val rr = when (i) { 0 -> 0.02f; 1 -> rad * 0.62f; else -> rad * (1f + 0.13f * sin(j * 2.7f + t)) }
                val yy = when (i) { 0 -> y + h; 1 -> y + h * 0.35f; else -> y - 0.1f }
                out[0] = cos(a) * rr; out[1] = yy; out[2] = sin(a) * rr
            }) { p, _ -> val k = 0.55f + 0.45f * ((p[1] - y + 0.1f) / (h + 0.1f)).coerceIn(0f, 1f); m(0.85f * k, 1f, 0.6f + 0.4f * f) }
        }
    }

    private fun fungus(b: ShipModel.Builder) {
        trunk(b, -0.4f, 3.8f, 0.42f, 0.28f, 0.35f, 6, 10, 0.55f, 0.5f, 0.42f)
        val cx = 0.35f * sin(2.2f)
        // The cap: a dome, gills underneath, glowing spots on top
        b.grid(9, 16, true, false, { i, j, out ->
            val th = PI.toFloat() / 2 * i / 8
            val ph = 2 * PI.toFloat() * j / 16
            val k = 1f + 0.05f * sin(ph * 5f)
            out[0] = cx + 2.5f * k * sin(th) * sin(ph); out[1] = 3.7f + 1.0f * cos(th); out[2] = 2.5f * k * sin(th) * cos(ph)
        }) { _, _ -> m(0.9f, 1f, 0.3f) }
        b.grid(2, 16, true, true, { i, j, out ->
            val ph = 2 * PI.toFloat() * j / 16
            val r = if (i == 0) 0.35f else 2.5f
            out[0] = cx + r * sin(ph); out[1] = if (i == 0) 3.55f else 3.7f; out[2] = r * cos(ph)
        }) { _, _ -> m(0.32f, 0.6f, 0.3f) }
        for (k in 0 until 7) {
            val a = k * 2.4f; val rr = 0.6f + (k % 3) * 0.55f
            val th = rr / 2.5f * (PI.toFloat() / 2)
            blob(b, cx + 2.5f * sin(th) * sin(a), 3.7f + 1.0f * cos(th) + 0.03f, 2.5f * sin(th) * cos(a), 0.22f, 0.1f, 0.22f, 3, 6, k, 0f, 1f, 0.3f, 1f, 0.9f)
        }
    }

    private fun spire(b: ShipModel.Builder) {
        val parts = arrayOf(floatArrayOf(0f, 0f, 6.5f, 0.55f), floatArrayOf(1.1f, 0.6f, 3.8f, 0.35f), floatArrayOf(-0.9f, -0.8f, 4.6f, 0.4f))
        for ((n, p) in parts.withIndex()) {
            b.grid(12, 6, true, false, { i, j, out ->
                val t = i / 11f
                val a = 2 * PI.toFloat() * j / 6 + t * 3.2f + n
                val rr = p[3] * (1f - t).pow(0.8f) + 0.015f
                val lean = t * t * 0.6f
                out[0] = p[0] + cos(a) * rr + lean; out[1] = -0.3f + t * p[2]; out[2] = p[1] + sin(a) * rr
            }) { q, _ -> val t = (q[1] + 0.3f) / p[2]; m(0.55f + 0.4f * t, 1f, 0.15f, if (t > 0.8f) (t - 0.8f) * 4f else 0f) }
        }
    }

    private fun cactus(b: ShipModel.Builder) {
        fun column(x0: Float, y0: Float, x1: Float, y1: Float, r: Float) {
            b.grid(6, 16, true, false, { i, j, out ->
                val t = i / 5f
                val a = 2 * PI.toFloat() * j / 16
                val rr = r * (1f + 0.09f * cos(a * 8f)) * (if (i == 5) 0.55f else 1f)
                out[0] = x0 + (x1 - x0) * t + cos(a) * rr; out[1] = y0 + (y1 - y0) * t + (if (i == 5) r * 0.35f else 0f); out[2] = sin(a) * rr
            }) { _, _ -> m(0.85f, 1f, 0f) }
        }
        column(0f, -0.3f, 0f, 3.4f, 0.36f)
        column(0.32f, 1.3f, 1.0f, 1.45f, 0.2f)
        column(1.0f, 1.4f, 1.05f, 2.5f, 0.2f)
        column(-0.32f, 1.8f, -0.85f, 1.9f, 0.18f)
        column(-0.85f, 1.85f, -0.9f, 2.7f, 0.18f)
        blob(b, 0f, 3.55f, 0f, 0.13f, 0.08f, 0.13f, 3, 6, 1, 0f, 0f, 0f, 1f, 0.6f)
    }

    private fun bush(b: ShipModel.Builder) {
        blob(b, 0f, 0.55f, 0f, 1.0f, 0.75f, 1.0f, 6, 9, 0, 0.16f, 1f, 0.5f, 0.9f)
        blob(b, 0.7f, 0.45f, 0.3f, 0.7f, 0.55f, 0.7f, 5, 8, 1, 0.16f, 1f, 0.5f, 0.85f)
        blob(b, -0.5f, 0.4f, -0.5f, 0.75f, 0.5f, 0.7f, 5, 8, 2, 0.16f, 1f, 0.5f, 0.8f)
    }

    private fun grass(b: ShipModel.Builder) {
        for (k in 0 until 9) {
            val a = k * 2.399f
            val off = 0.06f + 0.11f * (k % 3)
            val bx = cos(a) * off; val bz = sin(a) * off
            val h = 0.45f + 0.12f * ((k * 7) % 5)
            val lean = 0.18f + 0.05f * (k % 4)
            val dx = cos(a); val dz = sin(a)
            // A blade: two strips of quads narrowing to a point, bending outward as it rises
            b.grid(4, 2, false, false, { i, j, out ->
                val t = i / 3f
                val w = 0.035f * (1f - t)
                val side = if (j == 0) -w else w
                out[0] = bx + dx * lean * t * t - dz * side; out[1] = h * t - 0.03f; out[2] = bz + dz * lean * t * t + dx * side
            }) { p, _ -> m(0.45f + 0.55f * (p[1] / h).coerceIn(0f, 1f), 1f, 1f) }
        }
    }

    private fun rock(b: ShipModel.Builder) {
        blob(b, 0f, 0.15f, 0f, 1.0f, 0.62f, 0.85f, 7, 10, 3, 0.2f, 1f, 0f, 0.9f)
    }

    /** Which kinds a world grows (trees, then smaller plants) and how much, or null for a bare world (rocks only). */
    class Flora(val trees: IntArray, val shrubs: IntArray, val grass: Boolean, val forest: Float)

    fun floraOf(spec: PlanetSpec): Flora? {
        val roll = Rng(spec.seed xor 0x51A7L).d()
        if (spec.moon || !spec.hasAir) return null
        return when (spec.kind) {
            Kind.LUSH -> Flora(when {
                roll < 0.34 -> intArrayOf(TREE, TREE, PINE, BIRCH)
                roll < 0.67 -> intArrayOf(TREE, PALM, PALM, BIRCH)
                else -> intArrayOf(PINE, PINE, BIRCH, TREE)
            }, intArrayOf(BUSH, BUSH, FLOWERS, BERRIES, GRASS, ROCK), true, 0.95f)
            Kind.OCEAN -> if (roll < 0.85) Flora(intArrayOf(TREE, PALM, PALM), intArrayOf(BUSH, FLOWERS, ROCK), true, 0.6f) else null
            Kind.MARSH -> Flora(intArrayOf(TREE, PALM, BIRCH), intArrayOf(BUSH, FLOWERS, BERRIES, ROCK), true, 0.7f)
            Kind.FUNGAL -> Flora(intArrayOf(FUNGUS, FUNGUS, DEAD), intArrayOf(BUSH, ROCK), false, 0.55f)
            Kind.TOXIC -> if (roll < 0.75) Flora(intArrayOf(FUNGUS, FUNGUS, TREE, DEAD), intArrayOf(BUSH, ROCK), true, 0.5f) else null
            Kind.EXOTIC -> if (roll < 0.75) Flora(intArrayOf(SPIRE, SPIRE, FUNGUS), intArrayOf(BUSH, FLOWERS, ROCK), false, 0.45f) else null
            Kind.FROZEN -> if (roll < 0.55) Flora(intArrayOf(SNOWPINE), intArrayOf(ROCK), false, 0.3f) else null
            Kind.GLACIAL -> if (roll < 0.4) Flora(intArrayOf(SNOWPINE), intArrayOf(ROCK), false, 0.2f) else null
            Kind.DESERT -> if (roll < 0.6) Flora(intArrayOf(CACTUS, CACTUS, DEAD), intArrayOf(BUSH, ROCK, ROCK), false, 0.18f) else null
            Kind.SCORCHED -> if (roll < 0.25) Flora(intArrayOf(DEAD, CACTUS), intArrayOf(ROCK), false, 0.08f) else null
            else -> null
        }
    }

    /** The colour each kind takes on this world (linear), varied a little per plant by the caller. */
    fun tint(spec: PlanetSpec, kind: Int): FloatArray {
        val r = Rng(spec.seed xor (kind * 7919L + 3))
        fun pick(vararg c: FloatArray) = c[r.int(c.size)].let { floatArrayOf(it[0] * it[0], it[1] * it[1], it[2] * it[2]) }
        return when (kind) {
            TREE, TREE_FAR, BUSH, GRASS, BIRCH, BIRCH_FAR, PALM, FLOWERS, BERRIES -> when (spec.kind) {
                Kind.TOXIC -> pick(floatArrayOf(0.55f, 0.6f, 0.15f), floatArrayOf(0.45f, 0.25f, 0.5f))
                Kind.EXOTIC -> pick(floatArrayOf(0.25f, 0.55f, 0.75f), floatArrayOf(0.75f, 0.35f, 0.6f))
                Kind.DESERT -> pick(floatArrayOf(0.55f, 0.5f, 0.3f))
                else -> floatArrayOf(spec.low[0] * 0.75f + 0.02f, spec.low[1] * 0.85f + 0.03f, spec.low[2] * 0.7f + 0.01f)
            }
            PINE, PINE_FAR, SNOWPINE, SNOWPINE_FAR -> if (spec.kind == Kind.FROZEN || spec.kind == Kind.GLACIAL) pick(floatArrayOf(0.62f, 0.7f, 0.68f)) else pick(floatArrayOf(0.22f, 0.36f, 0.24f), floatArrayOf(0.25f, 0.33f, 0.2f))
            FUNGUS -> pick(floatArrayOf(0.85f, 0.35f, 0.75f), floatArrayOf(0.95f, 0.6f, 0.2f), floatArrayOf(0.3f, 0.85f, 0.6f))
            SPIRE -> pick(floatArrayOf(0.4f, 0.75f, 1f), floatArrayOf(0.95f, 0.55f, 0.9f), floatArrayOf(0.6f, 1f, 0.75f))
            CACTUS -> pick(floatArrayOf(0.4f, 0.55f, 0.3f), floatArrayOf(0.5f, 0.55f, 0.35f))
            else -> floatArrayOf(spec.rock[0], spec.rock[1], spec.rock[2])
        }
    }
}
