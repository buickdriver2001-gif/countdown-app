package com.wildmark.app

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Collects triangles: position, normal, colour and how much each vertex sways in the wind (grass and leaves),
 * ten numbers per vertex. Pure Kotlin: the phone uploads the result to the graphics card, the tests draw it.
 */
class MeshBuilder {
    var data = FloatArray(VERT * 4096)
    var size = 0
    /** Wind sway for what's added next (0 = solid ground, 1 = a grass tip). */
    var sway = 0f

    fun vert(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, c: FloatArray, sw: Float = sway) {
        if (size + VERT > data.size) data = data.copyOf(data.size * 2)
        data[size++] = x; data[size++] = y; data[size++] = z
        data[size++] = nx; data[size++] = ny; data[size++] = nz
        data[size++] = c[0]; data[size++] = c[1]; data[size++] = c[2]
        data[size++] = sw
    }

    fun quad(p: Array<FloatArray>, n: FloatArray, c: FloatArray) {
        for (i in intArrayOf(0, 1, 2, 0, 2, 3)) vert(p[i][0], p[i][1], p[i][2], n[0], n[1], n[2], c)
    }

    fun tri(a: FloatArray, b: FloatArray, cc: FloatArray, n: FloatArray, c: FloatArray) {
        vert(a[0], a[1], a[2], n[0], n[1], n[2], c)
        vert(b[0], b[1], b[2], n[0], n[1], n[2], c)
        vert(cc[0], cc[1], cc[2], n[0], n[1], n[2], c)
    }

    /** A triangle facing whichever way its corners wind (normal worked out). */
    fun tri3(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, cx: Float, cy: Float, cz: Float, c: FloatArray,
             swA: Float = sway, swB: Float = sway, swC: Float = sway) {
        val ux = bx - ax; val uy = by - ay; val uz = bz - az
        val vx = cx - ax; val vy = cy - ay; val vz = cz - az
        var nx = uy * vz - uz * vy; var ny = uz * vx - ux * vz; var nz = ux * vy - uy * vx
        val l = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f); nx /= l; ny /= l; nz /= l
        vert(ax, ay, az, nx, ny, nz, c, swA); vert(bx, by, bz, nx, ny, nz, c, swB); vert(cx, cy, cz, nx, ny, nz, c, swC)
    }

    /** A box centred at (cx, cy, cz), full sizes sx, sy, sz, turned by yaw then tipped by tilt (degrees). */
    fun box(cx: Float, cy: Float, cz: Float, sx: Float, sy: Float, sz: Float, c: FloatArray, yawDeg: Float = 0f, tiltDeg: Float = 0f) {
        val ya = yawDeg * M4.DEG; val ta = tiltDeg * M4.DEG
        val cy0 = cos(ya); val sy0 = sin(ya); val ct = cos(ta); val st = sin(ta)
        fun tr(x: Float, y: Float, z: Float): FloatArray {
            val y1 = y * ct - z * st; val z1 = y * st + z * ct
            return floatArrayOf(x * cy0 + z1 * sy0, y1, -x * sy0 + z1 * cy0)
        }
        fun pt(x: Float, y: Float, z: Float): FloatArray { val v = tr(x, y, z); return floatArrayOf(cx + v[0], cy + v[1], cz + v[2]) }
        val hx = sx / 2; val hy = sy / 2; val hz = sz / 2
        for (n in FACES) {
            val u = if (n[0] != 0f) floatArrayOf(0f, 1f, 0f) else floatArrayOf(1f, 0f, 0f)
            val v = floatArrayOf(n[1] * u[2] - n[2] * u[1], n[2] * u[0] - n[0] * u[2], n[0] * u[1] - n[1] * u[0])
            val ox = n[0] * hx; val oy = n[1] * hy; val oz = n[2] * hz
            val ux = u[0] * hx; val uy = u[1] * hy; val uz = u[2] * hz
            val vx = v[0] * hx; val vy = v[1] * hy; val vz = v[2] * hz
            val corners = arrayOf(
                pt(ox - ux - vx, oy - uy - vy, oz - uz - vz), pt(ox + ux - vx, oy + uy - vy, oz + uz - vz),
                pt(ox + ux + vx, oy + uy + vy, oz + uz + vz), pt(ox - ux + vx, oy - uy + vy, oz - uz + vz))
            // (Wound so the face points out)
            val e1 = floatArrayOf(corners[1][0] - corners[0][0], corners[1][1] - corners[0][1], corners[1][2] - corners[0][2])
            val e2 = floatArrayOf(corners[2][0] - corners[0][0], corners[2][1] - corners[0][1], corners[2][2] - corners[0][2])
            val nn = tr(n[0], n[1], n[2])
            val cr = (e1[1] * e2[2] - e1[2] * e2[1]) * nn[0] + (e1[2] * e2[0] - e1[0] * e2[2]) * nn[1] + (e1[0] * e2[1] - e1[1] * e2[0]) * nn[2]
            if (cr >= 0) quad(corners, nn, c) else quad(arrayOf(corners[0], corners[3], corners[2], corners[1]), nn, c)
        }
    }

    /** An upright cylinder from y = cy up h, narrowing to rTop (0 = a cone). */
    fun cylinder(cx: Float, cy: Float, cz: Float, r: Float, h: Float, sides: Int, c: FloatArray, top: Boolean = true, rTop: Float = r, bottom: Boolean = false,
                 smooth: Boolean = false) {
        val slope = (r - rTop) / h
        if (smooth) {
            // Shaded round (each corner's own normal), for the Detailed look
            val nl = sqrt(1 + slope * slope)
            for (i in 0 until sides) {
                val a0 = (i.toFloat() / sides * 2 * PI).toFloat(); val a1 = ((i + 1).toFloat() / sides * 2 * PI).toFloat()
                val n0x = sin(a0) / nl; val n0z = cos(a0) / nl; val n1x = sin(a1) / nl; val n1z = cos(a1) / nl; val ny = slope / nl
                val x0 = cx + sin(a0) * r; val z0 = cz + cos(a0) * r; val x1 = cx + sin(a1) * r; val z1 = cz + cos(a1) * r
                val tx0 = cx + sin(a0) * rTop; val tz0 = cz + cos(a0) * rTop; val tx1 = cx + sin(a1) * rTop; val tz1 = cz + cos(a1) * rTop
                vert(x0, cy, z0, n0x, ny, n0z, c); vert(x1, cy, z1, n1x, ny, n1z, c); vert(tx1, cy + h, tz1, n1x, ny, n1z, c)
                vert(x0, cy, z0, n0x, ny, n0z, c); vert(tx1, cy + h, tz1, n1x, ny, n1z, c); vert(tx0, cy + h, tz0, n0x, ny, n0z, c)
                if (top && rTop > 0f) tri(floatArrayOf(cx, cy + h, cz), floatArrayOf(tx0, cy + h, tz0), floatArrayOf(tx1, cy + h, tz1), floatArrayOf(0f, 1f, 0f), c)
                if (bottom) tri(floatArrayOf(cx, cy, cz), floatArrayOf(x1, cy, z1), floatArrayOf(x0, cy, z0), floatArrayOf(0f, -1f, 0f), c)
            }
            return
        }
        for (i in 0 until sides) {
            val a0 = (i.toFloat() / sides * 2 * PI).toFloat(); val a1 = ((i + 1).toFloat() / sides * 2 * PI).toFloat()
            val am = (a0 + a1) / 2
            val nl = sqrt(1 + slope * slope)
            val n = floatArrayOf(sin(am) / nl, slope / nl, cos(am) / nl)
            quad(arrayOf(
                floatArrayOf(cx + sin(a0) * r, cy, cz + cos(a0) * r), floatArrayOf(cx + sin(a1) * r, cy, cz + cos(a1) * r),
                floatArrayOf(cx + sin(a1) * rTop, cy + h, cz + cos(a1) * rTop), floatArrayOf(cx + sin(a0) * rTop, cy + h, cz + cos(a0) * rTop)
            ), n, c)
            if (top && rTop > 0f) tri(floatArrayOf(cx, cy + h, cz), floatArrayOf(cx + sin(a0) * rTop, cy + h, cz + cos(a0) * rTop),
                floatArrayOf(cx + sin(a1) * rTop, cy + h, cz + cos(a1) * rTop), floatArrayOf(0f, 1f, 0f), c)
            if (bottom) tri(floatArrayOf(cx, cy, cz), floatArrayOf(cx + sin(a1) * r, cy, cz + cos(a1) * r),
                floatArrayOf(cx + sin(a0) * r, cy, cz + cos(a0) * r), floatArrayOf(0f, -1f, 0f), c)
        }
    }

    fun annulus(r0: Float, r1: Float, y: Float, sides: Int, c: FloatArray, cx: Float = 0f, cz: Float = 0f) {
        val n = floatArrayOf(0f, 1f, 0f)
        for (i in 0 until sides) {
            val a0 = (i.toFloat() / sides * 2 * PI).toFloat(); val a1 = ((i + 1).toFloat() / sides * 2 * PI).toFloat()
            quad(arrayOf(
                floatArrayOf(cx + sin(a0) * r0, y, cz + cos(a0) * r0), floatArrayOf(cx + sin(a1) * r0, y, cz + cos(a1) * r0),
                floatArrayOf(cx + sin(a1) * r1, y, cz + cos(a1) * r1), floatArrayOf(cx + sin(a0) * r1, y, cz + cos(a0) * r1)
            ), n, c)
        }
    }

    /** A ball, stretched to radii (rx, ry, rz). */
    fun sphere(cx: Float, cy: Float, cz: Float, r: Float, rings: Int, segs: Int, c: FloatArray, ry: Float = r, rz: Float = r) {
        fun p(i: Int, j: Int): FloatArray {
            val th = (i.toFloat() / rings * PI).toFloat(); val ph = (j.toFloat() / segs * 2 * PI).toFloat()
            return floatArrayOf(sin(th) * sin(ph), cos(th), sin(th) * cos(ph))
        }
        for (i in 0 until rings) for (j in 0 until segs) {
            val a = p(i, j); val b = p(i + 1, j); val d = p(i + 1, j + 1); val e = p(i, j + 1)
            for (q in arrayOf(a, b, d, a, d, e)) {
                val nx = q[0] / r; val ny = q[1] / ry; val nz = q[2] / rz
                val nl = sqrt(nx * nx + ny * ny + nz * nz)
                vert(cx + q[0] * r, cy + q[1] * ry, cz + q[2] * rz, nx / nl, ny / nl, nz / nl, c)
            }
        }
    }

    /**
     * A unit box (±0.5) with its edges and corners rounded off by [r], shaded smoothly round them: each face a grid
     * (closer together toward the edges), each point pulled onto the rounded surface.
     */
    fun roundBox(r: Float, c: FloatArray) {
        val k = 0.5f - r
        val ts = floatArrayOf(-0.5f, -k - r * 0.5f, -k, k, k + r * 0.5f, 0.5f)
        val n = ts.size
        val px = FloatArray(n * n * 3); val nv = FloatArray(n * n * 3)
        for (f in FACES) {
            val u = if (f[0] != 0f) floatArrayOf(0f, 1f, 0f) else floatArrayOf(1f, 0f, 0f)
            val v = floatArrayOf(f[1] * u[2] - f[2] * u[1], f[2] * u[0] - f[0] * u[2], f[0] * u[1] - f[1] * u[0])
            for (i in 0 until n) for (j in 0 until n) {
                // A point on the face of the plain box, then onto the rounded one
                val x = f[0] * 0.5f + u[0] * ts[i] + v[0] * ts[j]
                val y = f[1] * 0.5f + u[1] * ts[i] + v[1] * ts[j]
                val z = f[2] * 0.5f + u[2] * ts[i] + v[2] * ts[j]
                val qx = x.coerceIn(-k, k); val qy = y.coerceIn(-k, k); val qz = z.coerceIn(-k, k)
                var dx = x - qx; var dy = y - qy; var dz = z - qz
                val l = sqrt(dx * dx + dy * dy + dz * dz)
                if (l < 1e-6f) { dx = f[0]; dy = f[1]; dz = f[2] } else { dx /= l; dy /= l; dz /= l }
                val o = (i * n + j) * 3
                px[o] = qx + dx * r; px[o + 1] = qy + dy * r; px[o + 2] = qz + dz * r
                nv[o] = dx; nv[o + 1] = dy; nv[o + 2] = dz
            }
            // (wound so each face points out)
            val cx = u[1] * v[2] - u[2] * v[1]; val cy = u[2] * v[0] - u[0] * v[2]; val cz = u[0] * v[1] - u[1] * v[0]
            val flip = cx * f[0] + cy * f[1] + cz * f[2] < 0f
            fun put(i: Int, j: Int) { val o = (i * n + j) * 3; vert(px[o], px[o + 1], px[o + 2], nv[o], nv[o + 1], nv[o + 2], c) }
            for (i in 0 until n - 1) for (j in 0 until n - 1) {
                if (!flip) { put(i, j); put(i + 1, j); put(i + 1, j + 1); put(i, j); put(i + 1, j + 1); put(i, j + 1) }
                else { put(i, j); put(i + 1, j + 1); put(i + 1, j); put(i, j); put(i, j + 1); put(i + 1, j + 1) }
            }
        }
    }

    companion object {
        const val VERT = 10
        private val FACES = arrayOf(
            floatArrayOf(1f, 0f, 0f), floatArrayOf(-1f, 0f, 0f), floatArrayOf(0f, 1f, 0f),
            floatArrayOf(0f, -1f, 0f), floatArrayOf(0f, 0f, 1f), floatArrayOf(0f, 0f, -1f))
    }
}

/** The shapes the creatures are built from, each made once at unit size and placed with a matrix. */
object Shapes {
    const val BOX = 0      // 1×1×1, centred
    const val BALL = 1     // radius 1, centred
    const val CONE = 2     // base radius 1 at y = 0, point at y = 1 (horns, teeth, claws, spikes)
    const val CYL = 3      // radius 1, y from 0 to 1
    const val TRI = 4      // corners (0,0,0), (1,0,0), (0,1,0), seen from both sides (wing membranes)
    const val DISC = 5     // radius 1, flat at y = 0 (shadows, scorch marks)
    const val RING = 6     // flat ring, inner radius 0.82
    const val BLOB = 7     // a smoother ball, for the big body parts
    const val COUNT = 8

    /** A plainer version of the round shapes, for things far from the camera (null: the shape has none). */
    fun buildLow(kind: Int): MeshBuilder? {
        val w = floatArrayOf(1f, 1f, 1f)
        val b = MeshBuilder()
        when (kind) {
            BALL -> b.sphere(0f, 0f, 0f, 1f, 6, 8, w)
            CYL -> b.cylinder(0f, 0f, 0f, 1f, 1f, 8, w, top = true, bottom = true)
            BLOB -> b.sphere(0f, 0f, 0f, 1f, 8, 11, w)
            else -> return null
        }
        return b
    }

    /**
     * The shapes made smoother for the Detailed look: the round ones with more facets, boxes with rounded edges
     * (what Classic draws stays as it was).
     */
    fun buildFine(kind: Int): MeshBuilder {
        val w = floatArrayOf(1f, 1f, 1f)
        val b = MeshBuilder()
        when (kind) {
            BOX -> b.roundBox(0.07f, w)
            BALL -> b.sphere(0f, 0f, 0f, 1f, 16, 24, w)
            CONE -> b.cylinder(0f, 0f, 0f, 1f, 1f, 22, w, top = false, rTop = 0f, bottom = true, smooth = true)
            CYL -> b.cylinder(0f, 0f, 0f, 1f, 1f, 26, w, top = true, bottom = true, smooth = true)
            BLOB -> b.sphere(0f, 0f, 0f, 1f, 22, 32, w)
            else -> return build(kind)
        }
        return b
    }

    /** A softer box for the Detailed look: leather, cloth, wood, hide (metal keeps the crisper [buildFine] box). */
    fun buildSoftBox(): MeshBuilder = MeshBuilder().also { it.roundBox(0.2f, floatArrayOf(1f, 1f, 1f)) }

    fun build(kind: Int): MeshBuilder {
        val w = floatArrayOf(1f, 1f, 1f)
        val b = MeshBuilder()
        when (kind) {
            BOX -> b.box(0f, 0f, 0f, 1f, 1f, 1f, w)
            BALL -> b.sphere(0f, 0f, 0f, 1f, 9, 13, w)
            CONE -> b.cylinder(0f, 0f, 0f, 1f, 1f, 10, w, top = false, rTop = 0f, bottom = true)
            CYL -> b.cylinder(0f, 0f, 0f, 1f, 1f, 14, w, top = true, bottom = true)
            TRI -> {
                b.vert(0f, 0f, 0f, 0f, 0f, 1f, w); b.vert(1f, 0f, 0f, 0f, 0f, 1f, w); b.vert(0f, 1f, 0f, 0f, 0f, 1f, w)
                b.vert(0f, 0f, 0f, 0f, 0f, -1f, w); b.vert(0f, 1f, 0f, 0f, 0f, -1f, w); b.vert(1f, 0f, 0f, 0f, 0f, -1f, w)
            }
            DISC -> b.annulus(0f, 1f, 0f, 20, w)
            RING -> b.annulus(0.82f, 1f, 0f, 48, w)
            BLOB -> b.sphere(0f, 0f, 0f, 1f, 13, 18, w)
        }
        return b
    }
}

/** Surfaces: how the texture and shine are applied. */
object Mat {
    const val EARTH = 0   // grass, soil, bark, hide with a mottled pattern
    const val METAL = 1
    const val HIDE = 2    // leather, cloth, scales (fine grain)
    const val PLAIN = 3   // flat colour (effects, glowing bits)
}

/**
 * Where the models go: the phone draws each shape with the graphics card, the tests with a small software renderer.
 * [m] is the shape's full placement (column-major, at [mo]); the size along each axis (for the texture) is
 * [tx], [ty], [tz].
 */
interface Sink {
    fun shape(kind: Int, m: FloatArray, mo: Int, r: Float, g: Float, b: Float, mat: Int, spec: Float,
              er: Float, eg: Float, eb: Float, alpha: Float, tx: Float, ty: Float, tz: Float)
}

fun rgb(hex: Int) = floatArrayOf(((hex shr 16) and 255) / 255f, ((hex shr 8) and 255) / 255f, (hex and 255) / 255f)

fun shade(c: FloatArray, k: Float) = floatArrayOf((c[0] * k).coerceAtMost(1f), (c[1] * k).coerceAtMost(1f), (c[2] * k).coerceAtMost(1f))

fun mix(a: FloatArray, b: FloatArray, k: Float) = floatArrayOf(a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k)

fun normalize3(x: Float, y: Float, z: Float): FloatArray {
    val l = sqrt(x * x + y * y + z * z)
    return floatArrayOf(x / l, y / l, z / l)
}
