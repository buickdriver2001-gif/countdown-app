package com.wanderstar.app

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * A planet's air worked out on the processor, the same way the shaders do it: the table of how much sunlight
 * gets through (which the shaders look up), and the colours of the sky and the sun where the camera is (for
 * lighting the ship and choosing the exposure).
 */
class Air(val spec: PlanetSpec) {
    val R = spec.radius
    val Ra = spec.radius + spec.airHeight
    private val bR = spec.betaR
    private val bM = spec.betaM
    private val hR = spec.hR.toDouble()
    private val hM = spec.hM.toDouble()

    /** Sunlight getting through, by sun height (x, cos -1..1) and height up the air (y): RGBA bytes, LUT_W x LUT_H. */
    val lut: ByteBuffer by lazy { makeLut() }

    /** Fraction of each colour of sunlight that reaches [h] metres above the base radius with the sun at [mu] (cos of its angle from overhead). */
    fun sunTrans(h: Double, mu: Double, out: FloatArray) {
        val r = R + max(0.0, h)
        // The planet itself in the way (softened, so dusk isn't a hard line)
        val sin2 = max(0.0, 1 - mu * mu)
        var shadow = 1.0
        if (mu < 0) {
            val closest = r * sqrt(sin2)
            shadow = smooth((closest - (R - R * 0.002)) / (R * 0.006))
        }
        if (shadow <= 0.0) { out[0] = 0f; out[1] = 0f; out[2] = 0f; return }
        if (!spec.hasAir) { out.fill(shadow.toFloat(), 0, 3); return }
        // March along the ray to the top of the air
        val ox = 0.0; val oy = r
        val dx = sqrt(sin2); val dy = mu
        val b = ox * dx + oy * dy
        val c = r * r - Ra * Ra
        val t1 = -b + sqrt(max(0.0, b * b - c))
        val steps = 24
        val ds = t1 / steps
        var odR = 0.0; var odM = 0.0
        for (i in 0 until steps) {
            val t = (i + 0.5) * ds
            val px = ox + dx * t; val py = oy + dy * t
            val hh = max(0.0, sqrt(px * px + py * py) - R)
            odR += exp(-hh / hR) * ds; odM += exp(-hh / hM) * ds
        }
        // (sunlight is reddened as if it crossed more air than the view does, for proper sunsets on thin air)
        for (k in 0..2) out[k] = (exp(-(bR[k] * odR + bM * 1.1 * odM) * SUNSET) * shadow).toFloat()
    }

    private fun makeLut(): ByteBuffer {
        val b = ByteBuffer.allocateDirect(LUT_W * LUT_H * 4).order(ByteOrder.nativeOrder())
        val t = FloatArray(3)
        for (y in 0 until LUT_H) for (x in 0 until LUT_W) {
            val mu = x / (LUT_W - 1.0) * 2 - 1
            val h = y / (LUT_H - 1.0) * spec.airHeight
            sunTrans(h, mu, t)
            b.put(byte(t[0])); b.put(byte(t[1])); b.put(byte(t[2])); b.put(255.toByte())
        }
        b.flip()
        return b
    }

    private fun byte(v: Float) = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte()

    /**
     * Light scattered toward a viewer at planet-relative (ox, oy, oz) from the direction (dx, dy, dz) (unit),
     * with the sun toward [sun] at brightness [sunCol]: the colour of that patch of sky, into [out].
     */
    fun sky(ox: Double, oy: Double, oz: Double, dx: Double, dy: Double, dz: Double, sun: V3, sunCol: FloatArray, out: FloatArray) {
        out.fill(0f)
        if (!spec.hasAir) return
        val b = ox * dx + oy * dy + oz * dz
        val c = ox * ox + oy * oy + oz * oz - Ra * Ra
        val disc = b * b - c
        if (disc < 0) return
        val s = sqrt(disc)
        val t0 = max(0.0, -b - s); var t1 = -b + s
        if (t1 <= 0) return
        val cp = ox * ox + oy * oy + oz * oz - R * R
        val dp = b * b - cp
        if (dp > 0 && -b - sqrt(dp) > 0) t1 = minOf(t1, -b - sqrt(dp))
        val steps = 16
        val ds = (t1 - t0) / steps
        var odR = 0.0; var odM = 0.0
        val sumR = DoubleArray(3); val sumM = DoubleArray(3)
        val ts = FloatArray(3)
        for (i in 0 until steps) {
            val t = t0 + (i + 0.5) * ds
            val px = ox + dx * t; val py = oy + dy * t; val pz = oz + dz * t
            val r = sqrt(px * px + py * py + pz * pz)
            val h = max(0.0, r - R)
            val dr = exp(-h / hR) * ds; val dm = exp(-h / hM) * ds
            odR += dr * 0.5; odM += dm * 0.5
            val mu = (px * sun.x + py * sun.y + pz * sun.z) / r
            sunTrans(h, mu, ts)
            for (k in 0..2) {
                val tv = exp(-(bR[k] * odR + bM * 1.1 * odM))
                sumR[k] += dr * tv * ts[k]; sumM[k] += dm * tv * ts[k]
            }
            odR += dr * 0.5; odM += dm * 0.5
        }
        val mu = dx * sun.x + dy * sun.y + dz * sun.z
        val pr = 3.0 / (16.0 * PI) * (1 + mu * mu)
        val g = spec.mieG.toDouble()
        val pm = 3.0 / (8.0 * PI) * ((1 - g * g) * (1 + mu * mu)) / ((2 + g * g) * max(1e-4, 1 + g * g - 2 * g * mu).pow(1.5))
        for (k in 0..2) out[k] = (sunCol[k] * (sumR[k] * bR[k] * pr * 1.25 * GAIN + sumM[k] * bM * pm * GAIN_M)).toFloat()
    }

    companion object {
        /** Brightening of scattered light (the same as GAIN in atmo.glsl). */
        const val GAIN = 4.5
        const val GAIN_M = 1.6
        /** How much more air sunlight seems to cross than it does (redder low sun, redder dusk skies). */
        const val SUNSET = 4.0
        const val LUT_W = 64
        const val LUT_H = 32
        fun smooth(t: Double): Double { val c = t.coerceIn(0.0, 1.0); return c * c * (3 - 2 * c) }
    }
}
