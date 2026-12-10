package com.wanderstar.app

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The shape and colour of one planet's ground: the height at any point (from continents down to stones a
 * couple of metres across), and the colour and makeup of the ground there. Used by the terrain builders
 * (several threads at once) and by the ship and walker to stand on.
 */
class World(val spec: PlanetSpec) {
    val R = spec.radius
    private val Rf = R.toFloat()
    private val n = Noise(spec.seed)
    private val m = Noise(spec.seed * 31 + 7)
    val sea = spec.seaLevel
    val hasSea = spec.liquid != Liquid.NONE
    private val top = max(1f, spec.maxHeight * 0.75f)
    /** Ground dug out or built up with the terrain tool (shared with the save, so it outlasts this object). */
    @Volatile var edits: Edits? = null

    /** How many octaves of noise starting at [freq] (cycles round a unit sphere) are worth adding when detail below [minWave] metres can't be seen. */
    private fun octaves(freq: Float, minWave: Float, cap: Float): Float {
        val wave = Rf / freq
        if (wave <= minWave) return 0f
        return min(cap, (ln(wave / minWave) / ln(2.03f)).toFloat() + 1f)
    }

    /**
     * Height in metres above the base radius toward the unit direction (x, y, z), with no detail finer than
     * [minWave] metres (the builders pass about twice their vertex spacing).
     */
    fun height(x: Double, y: Double, z: Double, minWave: Float): Float {
        val px = x.toFloat(); val py = y.toFloat(); val pz = z.toFloat()
        val s = spec
        // Warp the ground a little so nothing looks like plain noise
        val wo = octaves(1.4f, minWave, 3f)
        val qx = px + s.warp * n.fbm(px * 1.4f + 3.1f, py * 1.4f, pz * 1.4f, wo)
        val qy = py + s.warp * n.fbm(px * 1.4f, py * 1.4f + 7.3f, pz * 1.4f, wo)
        val qz = pz + s.warp * n.fbm(px * 1.4f, py * 1.4f, pz * 1.4f + 1.9f, wo)

        // Continents and ocean floors
        val c = n.fbm(qx * 1.1f, qy * 1.1f, qz * 1.1f, octaves(1.1f, minWave, 7f)) * 1.25f + s.continentBias
        var h = s.continentAmp * c
        val land = Noise.smooth01((c + 0.02f) / 0.18f)

        // Mountain ranges where the range mask says so, only on land
        if (s.mountainAmp > 0f) {
            val mask = Noise.smooth01((m.fbm(qx * 1.7f, qy * 1.7f, qz * 1.7f, octaves(1.7f, minWave, 3f)) + 0.15f) / 0.5f) * land
            if (mask > 0.001f) {
                val f = s.mountainFreq
                val r = n.ridged(qx * f, qy * f, qz * f, octaves(f, minWave, 9f))
                h += s.mountainAmp * r * r * mask * 1.6f
            }
        }
        // Rolling hills
        if (s.hillAmp > 0f) h += s.hillAmp * m.fbm(px * 16f, py * 16f, pz * 16f, octaves(16f, minWave, 5f)) * (0.4f + 0.6f * land)

        // Mesas and terraces
        if (s.plateau > 0f) h += s.plateau * Noise.smooth01((n.fbm(px * 4f, py * 4f, pz * 4f, octaves(4f, minWave, 3f)) - 0.05f) / 0.08f) * land
        if (s.terrace > 0f && h > sea) {
            val tmask = Noise.smooth01((m.fbm(px * 3f + 9f, py * 3f, pz * 3f, octaves(3f, minWave, 3f)) + 0.1f) / 0.3f)
            if (tmask > 0f) {
                val t = s.terrace
                val k = (h - sea) / t
                val fl = kotlin.math.floor(k)
                val fr = k - fl
                val stepped = sea + t * (fl + Noise.smooth01((fr - 0.72f) / 0.28f))
                h += (stepped - h) * tmask
            }
        }
        // Craters
        if (s.craterAmp > 0f) {
            var cr = n.craters(px * 7f, py * 7f, pz * 7f, 11, s.craterFill)
            if (Rf / 22f > minWave) cr += 0.45f * n.craters(px * 22f, py * 22f, pz * 22f, 23, s.craterFill)
            if (Rf / 70f > minWave) cr += 0.2f * n.craters(px * 70f, py * 70f, pz * 70f, 37, s.craterFill)
            h += s.craterAmp * cr
        }
        // Tall spires of rock
        if (s.spireAmp > 0f && Rf / 24f > minWave * 0.5f) {
            val d = n.cells(px * 24f, py * 24f, pz * 24f, 5)
            val sp = Noise.smooth01((0.3f - d) / 0.12f)
            if (sp > 0f) h += s.spireAmp * sp * (0.55f + 0.45f * m.noise(px * 40f, py * 40f, pz * 40f)) * land
        }
        // Dunes in the low sandy ground
        if (s.duneAmp > 0f) {
            val dw = Rf / 160f
            if (Rf / dw > minWave) {
                val lowMask = 1f - Noise.smooth01((h - sea - s.continentAmp * 0.5f) / (s.mountainAmp * 0.3f + 1f))
                val wob = m.fbm(px * 30f, py * 30f, pz * 30f, 2f) * 2.5f
                val ph = (px * 0.8f + pz * 0.6f) * dw + wob
                val ridge = 1f - abs(sin(ph))
                h += s.duneAmp * ridge * ridge * lowMask * (0.6f + 0.4f * n.noise(px * 12f, py * 12f, pz * 12f))
            }
        }
        // Fine detail: rocks, ruts and bumps
        val dfreq = Rf / 60f
        val dO = octaves(dfreq, minWave, 7f)
        if (dO > 0f) h += s.detailAmp * n.fbm(px * dfreq, py * dfreq, pz * dfreq, dO) * (0.5f + land)
        // What's been dug out or built up (too small to matter in coarse ground)
        val ed = edits
        if (ed != null && minWave < Edits.DETAIL && ed.count > 0) h = ed.apply(x, y, z, h)
        return h
    }

    /**
     * Colour of the ground (linear RGB into [out] 0..2) and how rocky it is (out[3], 0..1) at unit direction
     * (x, y, z), [h] metres up, on ground [slope] steep (0 flat .. 1 a cliff).
     */
    fun surface(x: Double, y: Double, z: Double, h: Float, slope: Float, out: FloatArray, minWave: Float = 0f) {
        val s = spec
        val px = x.toFloat(); val py = y.toFloat(); val pz = z.toFloat()
        val above = h - sea
        val e = (above / top).coerceIn(0f, 1.2f)
        val patch = m.fbm(px * 9f, py * 9f, pz * 9f, 4f)
        val fine = n.noise(px * 160f, py * 160f, pz * 160f)
        // Lowland to highland, with patches of the second ground colour
        var r = lerp(s.low[0], s.high[0], Noise.smooth01(e * 1.6f))
        var g = lerp(s.low[1], s.high[1], Noise.smooth01(e * 1.6f))
        var b = lerp(s.low[2], s.high[2], Noise.smooth01(e * 1.6f))
        val pa = Noise.smooth01((patch + 0.05f) / 0.3f) * 0.75f
        r = lerp(r, s.alt[0], pa); g = lerp(g, s.alt[1], pa); b = lerp(b, s.alt[2], pa)
        // Brightness varies a little from place to place
        val v = 1f + 0.12f * fine + 0.1f * patch
        r *= v; g *= v; b *= v
        // Beaches and sea floor
        if (hasSea) {
            val beachW = 7f + 5f * patch
            val bt = 1f - Noise.smooth01((above - beachW * 0.4f) / beachW)
            if (bt > 0f) { r = lerp(r, s.beach[0], bt); g = lerp(g, s.beach[1], bt); b = lerp(b, s.beach[2], bt) }
        }
        // Rock on the steep ground
        var rocky = Noise.smooth01((slope - 0.16f + 0.06f * patch) / 0.16f)
        // Snow on the heights and at the poles, but not on cliffs
        val lat = abs(py)
        val snowAmt = max(
            Noise.smooth01((e - s.snowLine + 0.08f * patch) / 0.1f),
            Noise.smooth01((lat - s.polarSnow + 0.05f * patch) / 0.06f)
        ) * (1f - Noise.smooth01((slope - 0.35f) / 0.2f))
        r = lerp(r, s.rock[0], rocky); g = lerp(g, s.rock[1], rocky); b = lerp(b, s.rock[2], rocky)
        if (snowAmt > 0f) {
            r = lerp(r, s.snow[0], snowAmt); g = lerp(g, s.snow[1], snowAmt); b = lerp(b, s.snow[2], snowAmt)
            rocky *= (1f - snowAmt)
        }
        // Freshly dug ground is darker earth; built-up ground is packed rock
        val ed = edits
        if (ed != null && minWave < Edits.DETAIL && ed.count > 0) {
            val mk = ed.mark(x, y, z)
            if (mk < 0f) { r = lerp(r, s.rock[0] * 0.5f + s.low[0] * 0.08f, 0.75f); g = lerp(g, s.rock[1] * 0.46f + s.low[1] * 0.08f, 0.75f); b = lerp(b, s.rock[2] * 0.42f + s.low[2] * 0.08f, 0.75f) }
            else if (mk > 0f) { r = lerp(r, s.rock[0], 0.65f); g = lerp(g, s.rock[1], 0.65f); b = lerp(b, s.rock[2], 0.65f); rocky = max(rocky, 0.6f) }
        }
        out[0] = r; out[1] = g; out[2] = b; out[3] = rocky
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    /** Radius of the solid (or liquid) surface toward unit (x, y, z): where a walker's feet or a landing ship rest. */
    fun groundRadius(x: Double, y: Double, z: Double, minWave: Float = 1.2f): Double {
        val h = height(x, y, z, minWave)
        return R + (if (hasSea) max(h, sea) else h)
    }
}
