package com.wanderstar.app

import kotlin.math.abs
import kotlin.math.sqrt

/** Seeded random numbers (SplitMix64): the same seed always gives the same galaxy. */
class Rng(seed: Long) {
    private var s = seed
    fun nextLong(): Long {
        s += -0x61c8864680b583ebL
        var z = s
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }
    /** 0 until 1 */
    fun f(): Float = ((nextLong() ushr 40).toFloat() / (1L shl 24).toFloat())
    fun d(): Double = ((nextLong() ushr 11).toDouble() / (1L shl 53).toDouble())
    fun range(a: Float, b: Float) = a + (b - a) * f()
    fun int(n: Int): Int = ((nextLong() ushr 33) % n).toInt()
    fun chance(p: Float) = f() < p

    companion object {
        fun mix(a: Long, b: Long): Long {
            var z = a * -0x61c8864680b583ebL + b
            z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
            z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
            return z xor (z ushr 31)
        }
    }
}

/**
 * Seeded 3D gradient noise (Perlin's improved noise) and the fractal sums built on it. Pure maths with no
 * shared state after it's made, so the terrain builders on several threads can all use one.
 */
class Noise(seed: Long) {
    private val p = IntArray(512)

    init {
        val r = Rng(seed)
        val a = IntArray(256) { it }
        for (i in 255 downTo 1) {
            val j = r.int(i + 1)
            val t = a[i]; a[i] = a[j]; a[j] = t
        }
        for (i in 0 until 512) p[i] = a[i and 255]
    }

    private fun fade(t: Float) = t * t * t * (t * (t * 6f - 15f) + 10f)
    private fun lerp(t: Float, a: Float, b: Float) = a + t * (b - a)
    private fun grad(h: Int, x: Float, y: Float, z: Float): Float {
        val hh = h and 15
        val u = if (hh < 8) x else y
        val v = if (hh < 4) y else if (hh == 12 || hh == 14) x else z
        return (if (hh and 1 == 0) u else -u) + (if (hh and 2 == 0) v else -v)
    }

    /** About -1..1, smooth, with features about 1 unit across. */
    fun noise(x: Float, y: Float, z: Float): Float {
        val fx = floor(x); val fy = floor(y); val fz = floor(z)
        val X = fx and 255; val Y = fy and 255; val Z = fz and 255
        val xf = x - fx; val yf = y - fy; val zf = z - fz
        val u = fade(xf); val v = fade(yf); val w = fade(zf)
        val A = p[X] + Y; val AA = p[A] + Z; val AB = p[A + 1] + Z
        val B = p[X + 1] + Y; val BA = p[B] + Z; val BB = p[B + 1] + Z
        return lerp(w,
            lerp(v, lerp(u, grad(p[AA], xf, yf, zf), grad(p[BA], xf - 1, yf, zf)),
                lerp(u, grad(p[AB], xf, yf - 1, zf), grad(p[BB], xf - 1, yf - 1, zf))),
            lerp(v, lerp(u, grad(p[AA + 1], xf, yf, zf - 1), grad(p[BA + 1], xf - 1, yf, zf - 1)),
                lerp(u, grad(p[AB + 1], xf, yf - 1, zf - 1), grad(p[BB + 1], xf - 1, yf - 1, zf - 1))))
    }

    /** Fractal sum, about -1..1. [octaves] can be fractional: the last one fades in (no popping as detail grows). */
    fun fbm(x: Float, y: Float, z: Float, octaves: Float, lac: Float = 2.03f, gain: Float = 0.5f): Float {
        var sum = 0f; var amp = 1f; var fx = x; var fy = y; var fz = z; var norm = 0f
        val n = octaves.toInt()
        for (i in 0 until n) {
            sum += amp * noise(fx, fy, fz); norm += amp
            amp *= gain; fx = fx * lac + 1.7f; fy = fy * lac + 9.2f; fz = fz * lac + 3.1f
        }
        val frac = octaves - n
        if (frac > 0f) { sum += frac * amp * noise(fx, fy, fz); norm += frac * amp }
        return if (norm > 0f) sum / norm else 0f
    }

    /** Sharp-crested ridges (mountain ranges), 0..1, with each octave weighted by the one before (Musgrave). */
    fun ridged(x: Float, y: Float, z: Float, octaves: Float, lac: Float = 2.1f, gain: Float = 0.5f): Float {
        var sum = 0f; var amp = 1f; var fx = x; var fy = y; var fz = z; var norm = 0f; var weight = 1f
        val n = octaves.toInt()
        val total = if (octaves > n) n + 1 else n
        for (i in 0 until total) {
            var s = 1f - abs(noise(fx, fy, fz))
            s *= s
            s *= weight
            weight = (s * 1.6f).coerceIn(0f, 1f)
            val a = if (i == n) amp * (octaves - n) else amp
            sum += s * a; norm += a
            amp *= gain; fx = fx * lac + 5.3f; fy = fy * lac + 1.9f; fz = fz * lac + 7.7f
        }
        return if (norm > 0f) sum / norm else 0f
    }

    /** Bowl-and-rim craters scattered on a grid of cells (one per cell, some cells empty): a height change in about -1..0.35. */
    fun craters(x: Float, y: Float, z: Float, seed: Int, fill: Float): Float {
        val cx = floor(x); val cy = floor(y); val cz = floor(z)
        var h = 0f
        for (dz in -1..1) for (dy in -1..1) for (dx in -1..1) {
            val ix = cx + dx; val iy = cy + dy; val iz = cz + dz
            val hs = hash(ix, iy, iz, seed)
            if ((hs and 1023) / 1023f > fill) continue
            val ox = ((hs ushr 10) and 255) / 255f
            val oy = ((hs ushr 18) and 255) / 255f
            val oz = (hash(iz, ix, iy, seed + 7) and 255) / 255f
            val rad = 0.18f + 0.3f * ((hash(iy, iz, ix, seed + 13) and 255) / 255f)
            val ddx = ix + 0.2f + 0.6f * ox - x; val ddy = iy + 0.2f + 0.6f * oy - y; val ddz = iz + 0.2f + 0.6f * oz - z
            val d = sqrt(ddx * ddx + ddy * ddy + ddz * ddz) / rad
            if (d >= 1.6f) continue
            // A smooth bowl inside, a raised rim at the edge, fading to nothing outside it
            val c = if (d < 1f) (d * d - 1f) + 0.35f * smooth01((d - 0.65f) / 0.35f) else 0.35f * (1f - smooth01((d - 1f) / 0.6f))
            h = if (c < 0f) minOf(h, c) else maxOf(h, c)
        }
        return h
    }

    /** Distance to the nearest of a cell grid's scattered points (Worley), 0 at a point to about 1. */
    fun cells(x: Float, y: Float, z: Float, seed: Int): Float {
        val cx = floor(x); val cy = floor(y); val cz = floor(z)
        var best = 9f
        for (dz in -1..1) for (dy in -1..1) for (dx in -1..1) {
            val ix = cx + dx; val iy = cy + dy; val iz = cz + dz
            val hs = hash(ix, iy, iz, seed)
            val px = ix + (hs and 255) / 255f - x
            val py = iy + ((hs ushr 8) and 255) / 255f - y
            val pz = iz + ((hs ushr 16) and 255) / 255f - z
            val d = px * px + py * py + pz * pz
            if (d < best) best = d
        }
        return sqrt(best)
    }

    companion object {
        fun floor(x: Float): Int { val i = x.toInt(); return if (x < i) i - 1 else i }
        fun smooth01(t: Float): Float { val c = t.coerceIn(0f, 1f); return c * c * (3f - 2f * c) }
        fun hash(x: Int, y: Int, z: Int, s: Int): Int {
            var h = x * 374761393 + y * 668265263 + z * 1274126177 + s * 1103515245
            h = (h xor (h ushr 13)) * 1274126177
            return (h xor (h ushr 16)) and 0x7fffffff
        }
    }
}
