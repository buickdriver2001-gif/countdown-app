package com.palmline.app

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** A surface's look: colour (linear), how metallic, how rough, and its kind (for the shader: 1 walls with windows, 2 glass tower, 3 road, 4 sidewalk, 5 glowing, 6 leaves). */
class Mat(val color: FloatArray, val metal: Float = 0f, val rough: Float = 0.7f, val kind: Float = 0f) {
    companion object {
        /** A colour picked by eye (sRGB 0..1) as linear light. */
        fun lin(r: Float, g: Float, b: Float) = floatArrayOf(r * r, g * g, b * b)
    }
}

/** Builds a mesh: vertices of position, normal, colour and material (12 floats), and triangles. */
class Mesh {
    private var f = FloatArray(12 * 4096)
    private var n = 0
    private var idx = ShortArray(6 * 4096)
    private var ni = 0
    val vertices get() = n / 12
    val indexCount get() = ni

    fun vert(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, m: Mat): Int {
        if (n + 12 > f.size) f = f.copyOf(f.size * 2)
        f[n++] = x; f[n++] = y; f[n++] = z; f[n++] = nx; f[n++] = ny; f[n++] = nz
        f[n++] = m.color[0]; f[n++] = m.color[1]; f[n++] = m.color[2]; f[n++] = m.metal; f[n++] = m.rough; f[n++] = m.kind
        return n / 12 - 1
    }

    fun tri(a: Int, b: Int, c: Int) {
        if (ni + 3 > idx.size) idx = idx.copyOf(idx.size * 2)
        idx[ni++] = a.toShort(); idx[ni++] = b.toShort(); idx[ni++] = c.toShort()
    }

    /** A flat four-sided face (corners counter-clockwise seen from the front). */
    fun quad(a: FloatArray, b: FloatArray, c: FloatArray, d: FloatArray, m: Mat) {
        val ux = b[0] - a[0]; val uy = b[1] - a[1]; val uz = b[2] - a[2]
        val vx = d[0] - a[0]; val vy = d[1] - a[1]; val vz = d[2] - a[2]
        var nx = uy * vz - uz * vy; var ny = uz * vx - ux * vz; var nz = ux * vy - uy * vx
        val l = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-9f); nx /= l; ny /= l; nz /= l
        val i0 = vert(a[0], a[1], a[2], nx, ny, nz, m); val i1 = vert(b[0], b[1], b[2], nx, ny, nz, m)
        val i2 = vert(c[0], c[1], c[2], nx, ny, nz, m); val i3 = vert(d[0], d[1], d[2], nx, ny, nz, m)
        tri(i0, i1, i2); tri(i0, i2, i3)
    }

    /** An axis-aligned box from (x0,y0,z0) to (x1,y1,z1); [bottom] false leaves its underside off. */
    fun box(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, m: Mat, bottom: Boolean = false, top: Mat = m) {
        fun p(x: Float, y: Float, z: Float) = floatArrayOf(x, y, z)
        quad(p(x0, y0, z1), p(x1, y0, z1), p(x1, y1, z1), p(x0, y1, z1), m)   // +z
        quad(p(x1, y0, z0), p(x0, y0, z0), p(x0, y1, z0), p(x1, y1, z0), m)   // -z
        quad(p(x1, y0, z1), p(x1, y0, z0), p(x1, y1, z0), p(x1, y1, z1), m)   // +x
        quad(p(x0, y0, z0), p(x0, y0, z1), p(x0, y1, z1), p(x0, y1, z0), m)   // -x
        quad(p(x0, y1, z1), p(x1, y1, z1), p(x1, y1, z0), p(x0, y1, z0), top) // top
        if (bottom) quad(p(x0, y0, z0), p(x1, y0, z0), p(x1, y0, z1), p(x0, y0, z1), m)
    }

    /** A tube from a to b, radius r0 at a narrowing to r1 at b, [sides] around (closed at the far end with [cap]). */
    fun tube(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, r0: Float, r1: Float, sides: Int, m: Mat, cap: Boolean = true) {
        val dx = bx - ax; val dy = by - ay; val dz = bz - az
        val l = sqrt(dx * dx + dy * dy + dz * dz)
        val tx = dx / l; val ty = dy / l; val tz = dz / l
        var ux = -tz; var uy = 0f; var uz = tx
        if (ux * ux + uz * uz < 1e-4f) { ux = 1f; uy = 0f; uz = 0f }
        val ul = sqrt(ux * ux + uy * uy + uz * uz); ux /= ul; uy /= ul; uz /= ul
        val vx = ty * uz - tz * uy; val vy = tz * ux - tx * uz; val vz = tx * uy - ty * ux
        val base = vertices
        for (i in 0..sides) {
            val a = 2 * PI.toFloat() * i / sides
            val c = cos(a); val s = sin(a)
            val nx = ux * c + vx * s; val ny = uy * c + vy * s; val nz = uz * c + vz * s
            vert(ax + nx * r0, ay + ny * r0, az + nz * r0, nx, ny, nz, m)
            vert(bx + nx * r1, by + ny * r1, bz + nz * r1, nx, ny, nz, m)
        }
        for (i in 0 until sides) { val a = base + i * 2; tri(a, a + 2, a + 1); tri(a + 1, a + 2, a + 3) }
        if (cap) {
            val c0 = vert(bx, by, bz, tx, ty, tz, m)
            val ring = vertices
            for (i in 0..sides) {
                val a = 2 * PI.toFloat() * i / sides
                val nx = ux * cos(a) + vx * sin(a); val ny = uy * cos(a) + vy * sin(a); val nz = uz * cos(a) + vz * sin(a)
                vert(bx + nx * r1, by + ny * r1, bz + nz * r1, tx, ty, tz, m)
            }
            for (i in 0 until sides) tri(c0, ring + i, ring + i + 1)
        }
    }

    /** A rounded blob (an ellipsoid) round (cx,cy,cz). */
    fun blob(cx: Float, cy: Float, cz: Float, rx: Float, ry: Float, rz: Float, m: Mat, nu: Int = 10, nv: Int = 16) {
        val base = vertices
        for (i in 0..nu) {
            val th = PI.toFloat() * i / nu
            for (j in 0..nv) {
                val ph = 2 * PI.toFloat() * j / nv
                val x = sin(th) * cos(ph); val y = cos(th); val z = sin(th) * sin(ph)
                val nx = x / rx; val ny = y / ry; val nz = z / rz
                val nl = sqrt(nx * nx + ny * ny + nz * nz)
                vert(cx + x * rx, cy + y * ry, cz + z * rz, nx / nl, ny / nl, nz / nl, m)
            }
        }
        for (i in 0 until nu) for (j in 0 until nv) {
            val a = base + i * (nv + 1) + j; val b = a + nv + 1
            tri(a, a + 1, b); tri(a + 1, b + 1, b)
        }
    }

    fun buffers(): Pair<ByteBuffer, ShortArray> {
        val b = ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder())
        b.asFloatBuffer().put(f, 0, n)
        b.limit(n * 4)
        return b to idx.copyOf(ni)
    }

    companion object { const val STRIDE = 48; const val MAX_VERTS = 32000 }
}

/** A mesh on the graphics card. */
class GpuMesh(val vao: Int, val count: Int) {
    companion object {
        fun upload(gl: Gl, m: Mesh): GpuMesh {
            val (v, idx) = m.buffers()
            val vao = gl.genVertexArray()
            gl.bindVertexArray(vao)
            val vb = gl.genBuffer(); gl.bindBuffer(Gl.ARRAY_BUFFER, vb)
            gl.bufferData(Gl.ARRAY_BUFFER, v.limit(), v, Gl.STATIC_DRAW)
            val s = Mesh.STRIDE
            gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 3, Gl.FLOAT, false, s, 0)
            gl.enableVertexAttribArray(1); gl.vertexAttribPointer(1, 3, Gl.FLOAT, false, s, 12)
            gl.enableVertexAttribArray(2); gl.vertexAttribPointer(2, 3, Gl.FLOAT, false, s, 24)
            gl.enableVertexAttribArray(3); gl.vertexAttribPointer(3, 3, Gl.FLOAT, false, s, 36)
            val ib = gl.genBuffer(); gl.bindBuffer(Gl.ELEMENT_ARRAY_BUFFER, ib)
            val b = ByteBuffer.allocateDirect(idx.size * 2).order(ByteOrder.nativeOrder())
            b.asShortBuffer().put(idx); b.limit(idx.size * 2)
            gl.bufferData(Gl.ELEMENT_ARRAY_BUFFER, idx.size * 2, b, Gl.STATIC_DRAW)
            gl.bindVertexArray(0)
            return GpuMesh(vao, idx.size)
        }
    }
}
