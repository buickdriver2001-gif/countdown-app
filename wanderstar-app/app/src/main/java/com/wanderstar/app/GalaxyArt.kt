package com.wanderstar.app

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Little pictures of galaxies for the universe map: a spiral with [arms] arms (0: a round, elliptical glow) wound
 * out from a warm bright core, its arms tinted one of four colours and dotted with star-forming knots.
 */
object GalaxyArt {
    private val TINT = arrayOf(floatArrayOf(1f, 0.78f, 0.55f), floatArrayOf(0.55f, 0.72f, 1f), floatArrayOf(0.82f, 0.6f, 1f), floatArrayOf(0.55f, 1f, 0.82f))
    private val CORE = floatArrayOf(1f, 0.93f, 0.8f)
    private val KNOT = floatArrayOf(1f, 0.75f, 0.9f)
    private val WARM = floatArrayOf(1f, 0.84f, 0.62f)

    /**
     * One galaxy's own picture, [n]×[n] ARGB pixels: its stars scattered exactly the way its real ones are (same
     * arms, winding, bar and bulge, from [look]), then softened into glowing light. [seed] picks which stars.
     */
    fun picture(look: Galaxy.Look, seed: Long, n: Int = 80): IntArray {
        val acc = FloatArray(n * n)
        val r = Rng(seed xor 0x5B1A7EL)
        val at = FloatArray(3)
        // A round galaxy is small and bright: frame it closer so it fills its picture as a spiral does
        val extent = if (look.arms == 0) 760f else 1600f
        val half = n * 0.5f
        val samples = 3400
        for (i in 0 until samples) {
            Galaxy.lay(look, 1f, r, at)
            val fx = at[0] / extent * half + half - 0.5f
            val fy = at[2] / extent * half + half - 0.5f
            val ix = kotlin.math.floor(fx).toInt(); val iy = kotlin.math.floor(fy).toInt()
            if (ix < 0 || iy < 0 || ix >= n - 1 || iy >= n - 1) continue
            val tx = fx - ix; val ty = fy - iy
            val o = iy * n + ix
            acc[o] += (1 - tx) * (1 - ty); acc[o + 1] += tx * (1 - ty)
            acc[o + n] += (1 - tx) * ty; acc[o + n + 1] += tx * ty
        }
        // Soften (twice over three pixels), so single stars blend into lanes of light
        val tmp = FloatArray(n * n)
        repeat(2) {
            for (y in 0 until n) for (x in 0 until n) {
                val o = y * n + x
                tmp[o] = (acc[o] * 2f + (if (x > 0) acc[o - 1] else 0f) + (if (x < n - 1) acc[o + 1] else 0f)) * 0.25f
            }
            for (y in 0 until n) for (x in 0 until n) {
                val o = y * n + x
                acc[o] = (tmp[o] * 2f + (if (y > 0) tmp[o - n] else 0f) + (if (y < n - 1) tmp[o + n] else 0f)) * 0.25f
            }
        }
        // Brightness on a soft curve, scaled to how many stars fall on a typical lit pixel
        var sum = 0f; var lit = 0
        for (v in acc) if (v > 0.02f) { sum += v; lit++ }
        val typical = if (lit > 0) sum / lit else 1f
        // Round galaxies are old, warm stars; spirals take their own tint
        val ac = if (look.arms == 0) WARM else TINT[((look.tint % 4) + 4) % 4]
        val px = IntArray(n * n)
        for (y in 0 until n) for (x in 0 until n) {
            val o = y * n + x
            val v = acc[o] / typical
            if (v <= 0.004f) continue
            val b = 1f - exp(-v * 0.8f)
            val fx = (x + 0.5f) / n * 2 - 1; val fy = (y + 0.5f) / n * 2 - 1
            val rr = sqrt(fx * fx + fy * fy)
            val cm = exp(-rr * (if (look.arms == 0) 2.2f else 5.5f))
            val hot = ((v - 2.2f) * 0.25f).coerceIn(0f, 0.6f)
            var out = 0
            for (c in 0..2) {
                val col = ac[c] * (1 - cm) + CORE[c] * cm
                val q = min(1f, col * b * 1.15f + hot)
                out = out or ((q * 255).toInt().coerceIn(0, 255) shl (16 - 8 * c))
            }
            val edge = ((1f - rr) / 0.12f).coerceIn(0f, 1f)
            // (The faint disk between the arms still shows, softly)
            val a = (min(1f, b.pow(0.6f) * 1.2f) * edge * 255).toInt().coerceIn(0, 255)
            px[o] = (a shl 24) or out
        }
        return px
    }

    /** [n]×[n] ARGB pixels (premultiplied-free, alpha in the top byte). */
    fun pixels(arms: Int, tint: Int, n: Int = 96): IntArray {
        val ac = TINT[((tint % 4) + 4) % 4]
        val r0 = Rng(Rng.mix(0x6A1A7A27L, (arms * 31 + tint).toLong()))
        val k = if (arms <= 2) 2.35f else 1.9f
        // Knots of new stars along the arms
        val kx = FloatArray(36); val ky = FloatArray(36); val kb = FloatArray(36)
        val knots = if (arms > 0) 36 else 0
        for (i in 0 until knots) {
            val rk = 0.18f + 0.72f * r0.f(); val j = r0.int(arms)
            val th = j * 2f * PI.toFloat() / arms + k * ln(rk) + (r0.f() - 0.5f) * 0.35f
            kx[i] = rk * cos(th); ky[i] = rk * sin(th); kb[i] = 0.6f + 0.4f * r0.f()
        }
        val px = IntArray(n * n)
        for (y in 0 until n) for (x in 0 until n) {
            val fx = (x + 0.5f) / n * 2 - 1; val fy = (y + 0.5f) / n * 2 - 1
            val r = sqrt(fx * fx + fy * fy)
            if (r >= 1f) continue
            val th = atan2(fy, fx)
            val core = exp(-r * r * 55f)
            val b = if (arms == 0) exp(-r * 4.2f) * 1.1f + 1.2f * exp(-r * r * 40f) else {
                val arm = (0.5f + 0.5f * cos(arms * (th - k * ln(r + 0.02f)))).pow(3.0f)
                val ss = ((r - 0.06f) / 0.22f).coerceIn(0f, 1f)
                exp(-r * 3.5f) * (0.12f + 1.25f * arm * ss) + 1.55f * core
            }
            var kn = 0f
            for (i in 0 until knots) {
                val dx = fx - kx[i]; val dy = fy - ky[i]
                val d2 = (dx * dx + dy * dy) / (0.027f * 0.027f)
                if (d2 < 9f) kn += kb[i] * exp(-d2)
            }
            val edge = ((1f - r) / 0.25f).coerceIn(0f, 1f)
            val cm = exp(-r * 6f)
            val v = min(1f, b * 1.5f)
            var out = 0
            for (c in 0..2) {
                val col = ac[c] * (1 - cm) + CORE[c] * cm
                val q = min(1f, col * v + core * 0.6f + kn * KNOT[c] * 0.8f)
                out = out or ((q * 255).toInt().coerceIn(0, 255) shl (16 - 8 * c))
            }
            val a = (min(1f, b * 1.4f + kn * 0.8f) * edge * 255).toInt().coerceIn(0, 255)
            px[y * n + x] = (a shl 24) or out
        }
        return px
    }
}
