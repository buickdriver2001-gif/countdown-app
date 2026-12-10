package com.wanderstar.app

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Pictures the game paints for itself instead of loading: ground detail and the stars of each system's sky. */
object Textures {
    /** The ground detail picture once painted (on its own thread, so starting up never stalls). */
    @Volatile var detailData: ByteBuffer? = null
    private var started = false

    @Synchronized fun prepare() {
        if (started) return
        started = true
        Thread({ detailData = detail(Renderer.DETAIL) }, "textures").apply { isDaemon = true; start() }
    }

    /**
     * Ground detail that tiles seamlessly, [size] square, RGBA: r and g the slope of a field of small bumps
     * (0.5 flat), b the bumps' height, a a pattern of cracks between stones (dark in the cracks).
     */
    fun detail(size: Int): ByteBuffer {
        val h = FloatArray(size * size)
        val crack = FloatArray(size * size)
        for (y in 0 until size) for (x in 0 until size) {
            val u = x.toFloat() / size; val v = y.toFloat() / size
            var s = 0f; var a = 0.5f; var norm = 0f; var p = 6
            for (o in 0 until 6) { s += a * pnoise(u * p, v * p, p, o * 17); norm += a; a *= 0.55f; p *= 2 }
            h[x + y * size] = s / norm
            // Stones: distance to the nearest cell edge
            val c1 = cells(u * 9f, v * 9f, 9, 3)
            val c2 = cells(u * 23f, v * 23f, 23, 8)
            crack[x + y * size] = (smooth(0f, 0.09f, c1) * 0.7f + 0.3f * smooth(0f, 0.07f, c2))
        }
        val b = ByteBuffer.allocateDirect(size * size * 4).order(ByteOrder.nativeOrder())
        val k = 2.6f
        for (y in 0 until size) for (x in 0 until size) {
            val l = h[((x - 1 + size) % size) + y * size]; val r = h[((x + 1) % size) + y * size]
            val d = h[x + ((y - 1 + size) % size) * size]; val uu = h[x + ((y + 1) % size) * size]
            // (cracks are low, so they show in the slope as well)
            val cl = crack[((x - 1 + size) % size) + y * size]; val cr = crack[((x + 1) % size) + y * size]
            val cd = crack[x + ((y - 1 + size) % size) * size]; val cu = crack[x + ((y + 1) % size) * size]
            val gx = (r - l) * size / 64f * k + (cr - cl) * 0.6f
            val gy = (uu - d) * size / 64f * k + (cu - cd) * 0.6f
            b.put(byte(0.5f + gx * 0.5f)); b.put(byte(0.5f + gy * 0.5f))
            b.put(byte(h[x + y * size] * 0.5f + 0.5f)); b.put(byte(crack[x + y * size]))
        }
        b.flip()
        return b
    }

    private fun smooth(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3 - 2 * t) }
    private fun byte(v: Float) = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt().toByte()

    /** Gradient noise on a grid that repeats every [period] cells (so the picture tiles), about -1..1. */
    private fun pnoise(x: Float, y: Float, period: Int, seed: Int): Float {
        val x0 = floor(x).toInt(); val y0 = floor(y).toInt()
        val fx = x - x0; val fy = y - y0
        fun g(ix: Int, iy: Int, dx: Float, dy: Float): Float {
            val hh = Noise.hash(((ix % period) + period) % period, ((iy % period) + period) % period, 0, seed)
            val a = (hh and 1023) / 1023f * 2f * PI.toFloat()
            return cos(a) * dx + sin(a) * dy
        }
        val u = fx * fx * fx * (fx * (fx * 6 - 15) + 10); val v = fy * fy * fy * (fy * (fy * 6 - 15) + 10)
        val n00 = g(x0, y0, fx, fy); val n10 = g(x0 + 1, y0, fx - 1, fy)
        val n01 = g(x0, y0 + 1, fx, fy - 1); val n11 = g(x0 + 1, y0 + 1, fx - 1, fy - 1)
        return (n00 + (n10 - n00) * u + (n01 - n00) * v + (n00 - n10 - n01 + n11) * u * v) * 1.4f
    }

    /** Distance to the edge between the nearest two of a repeating scatter of points (0 on an edge). */
    private fun cells(x: Float, y: Float, period: Int, seed: Int): Float {
        val cx = floor(x).toInt(); val cy = floor(y).toInt()
        var d1 = 9f; var d2 = 9f
        for (j in -1..1) for (i in -1..1) {
            val ix = cx + i; val iy = cy + j
            val hh = Noise.hash(((ix % period) + period) % period, ((iy % period) + period) % period, 1, seed)
            val px = ix + 0.15f + 0.7f * ((hh and 255) / 255f) - x
            val py = iy + 0.15f + 0.7f * (((hh ushr 8) and 255) / 255f) - y
            val d = sqrt(px * px + py * py)
            if (d < d1) { d2 = d1; d1 = d } else if (d < d2) d2 = d
        }
        return (d2 - d1) * 0.5f
    }

    /**
     * The stars seen from system [sys]: the real neighbouring systems first (brightest when nearest), then a
     * scatter of faint far ones. Per star: direction (3 floats), colour (3 floats) and size (1 float).
     */
    fun stars(sys: Int, count: Int): ByteBuffer {
        val b = ByteBuffer.allocateDirect(count * 7 * 4).order(ByteOrder.nativeOrder())
        val r = Rng(Rng.mix(Galaxy.SEED, sys.toLong() * 7 + 3))
        var n = 0
        val gx = Galaxy.x[sys]; val gy = Galaxy.y[sys]; val gz = Galaxy.z[sys]
        // Neighbours within a few hundred light years
        for (i in 0 until Galaxy.COUNT) {
            if (i == sys || n >= count / 3) continue
            val dx = Galaxy.x[i] - gx; val dy = Galaxy.y[i] - gy; val dz = Galaxy.z[i] - gz
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            if (d > 260f) continue
            val c = Galaxy.starColor(i)
            val bright = (1.6f / (1f + d / 45f)).pow(1.4f) + 0.05f
            put(b, dx / d, dy / d, dz / d, c, bright * 2.2f, min(3.2f, 0.9f + bright * 2.6f))
            n++
        }
        // Far stars crowd toward the galaxy's disc
        while (n < count) {
            var dy = r.range(-1f, 1f)
            if (r.chance(0.55f)) dy *= 0.18f
            val a = r.f() * 2f * PI.toFloat()
            val s = sqrt(max(0f, 1f - dy * dy))
            val t = r.f()
            val c = when { t < 0.5f -> floatArrayOf(1f, 0.93f, 0.85f); t < 0.75f -> floatArrayOf(0.8f, 0.87f, 1f); t < 0.9f -> floatArrayOf(1f, 0.75f, 0.55f); else -> floatArrayOf(1f, 0.6f, 0.5f) }
            val bright = r.f().pow(5f) * 1.4f + 0.04f
            put(b, cos(a) * s, dy, sin(a) * s, c, bright, 0.8f + bright * 1.5f)
            n++
        }
        b.flip()
        return b
    }

    private fun put(b: ByteBuffer, x: Float, y: Float, z: Float, c: FloatArray, k: Float, size: Float) {
        b.putFloat(x); b.putFloat(y); b.putFloat(z)
        b.putFloat(c[0] * k); b.putFloat(c[1] * k); b.putFloat(c[2] * k); b.putFloat(size)
    }

    /** A unit sphere as a grid of latitude and longitude: positions (3 floats each) and triangle indices. */
    fun sphere(lat: Int, lon: Int): Pair<ByteBuffer, ShortArray> {
        val v = ByteBuffer.allocateDirect((lat + 1) * (lon + 1) * 12).order(ByteOrder.nativeOrder())
        for (j in 0..lat) {
            val th = PI * j / lat
            for (i in 0..lon) {
                val ph = 2 * PI * i / lon
                v.putFloat((sin(th) * cos(ph)).toFloat()); v.putFloat(cos(th).toFloat()); v.putFloat((sin(th) * sin(ph)).toFloat())
            }
        }
        v.flip()
        val idx = ShortArray(lat * lon * 6)
        var k = 0
        for (j in 0 until lat) for (i in 0 until lon) {
            val a = j * (lon + 1) + i; val b2 = a + lon + 1
            // Wound to face outward
            idx[k++] = a.toShort(); idx[k++] = (a + 1).toShort(); idx[k++] = b2.toShort()
            idx[k++] = (a + 1).toShort(); idx[k++] = (b2 + 1).toShort(); idx[k++] = b2.toShort()
        }
        return v to idx
    }

    /** A flat ring from radius [inner] to 1 in the x-z plane: positions and indices. */
    fun ring(inner: Float, segs: Int): Pair<ByteBuffer, ShortArray> {
        val rings = 8
        val v = ByteBuffer.allocateDirect((rings + 1) * (segs + 1) * 12).order(ByteOrder.nativeOrder())
        for (j in 0..rings) {
            val r = inner + (1f - inner) * j / rings
            for (i in 0..segs) {
                val a = 2 * PI * i / segs
                v.putFloat((cos(a) * r).toFloat()); v.putFloat(0f); v.putFloat((sin(a) * r).toFloat())
            }
        }
        v.flip()
        val idx = ShortArray(rings * segs * 6)
        var k = 0
        for (j in 0 until rings) for (i in 0 until segs) {
            val a = j * (segs + 1) + i; val b2 = a + segs + 1
            idx[k++] = a.toShort(); idx[k++] = b2.toShort(); idx[k++] = (a + 1).toShort()
            idx[k++] = (a + 1).toShort(); idx[k++] = b2.toShort(); idx[k++] = (b2 + 1).toShort()
        }
        return v to idx
    }
}
