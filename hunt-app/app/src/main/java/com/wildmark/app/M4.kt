package com.wildmark.app

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * 4×4 matrices stored column by column (the same layout OpenGL uses), with no Android code, so the models and the
 * hunt can be built and checked anywhere. Every operation multiplies on the right, like android.opengl.Matrix.
 */
object M4 {
    fun identity(m: FloatArray, o: Int = 0) {
        for (i in 0 until 16) m[o + i] = 0f
        m[o] = 1f; m[o + 5] = 1f; m[o + 10] = 1f; m[o + 15] = 1f
    }

    /** r = a × b (r must not share storage with a or b). */
    fun mul(r: FloatArray, ro: Int, a: FloatArray, ao: Int, b: FloatArray, bo: Int) {
        for (c in 0 until 4) {
            val b0 = b[bo + c * 4]; val b1 = b[bo + c * 4 + 1]; val b2 = b[bo + c * 4 + 2]; val b3 = b[bo + c * 4 + 3]
            for (rr in 0 until 4) {
                r[ro + c * 4 + rr] = a[ao + rr] * b0 + a[ao + 4 + rr] * b1 + a[ao + 8 + rr] * b2 + a[ao + 12 + rr] * b3
            }
        }
    }

    fun translate(m: FloatArray, o: Int, x: Float, y: Float, z: Float) {
        for (i in 0 until 4) m[o + 12 + i] += m[o + i] * x + m[o + 4 + i] * y + m[o + 8 + i] * z
    }

    fun scale(m: FloatArray, o: Int, x: Float, y: Float, z: Float) {
        for (i in 0 until 4) { m[o + i] *= x; m[o + 4 + i] *= y; m[o + 8 + i] *= z }
    }

    /** Turns about the local x axis (positive tips +y toward +z). */
    fun rotX(m: FloatArray, o: Int, deg: Float) {
        if (deg == 0f) return
        val a = deg * DEG; val c = cos(a); val s = sin(a)
        for (i in 0 until 4) {
            val y = m[o + 4 + i]; val z = m[o + 8 + i]
            m[o + 4 + i] = y * c + z * s
            m[o + 8 + i] = -y * s + z * c
        }
    }

    /** Turns about the local y axis (positive turns +z toward +x). */
    fun rotY(m: FloatArray, o: Int, deg: Float) {
        if (deg == 0f) return
        val a = deg * DEG; val c = cos(a); val s = sin(a)
        for (i in 0 until 4) {
            val x = m[o + i]; val z = m[o + 8 + i]
            m[o + i] = x * c - z * s
            m[o + 8 + i] = x * s + z * c
        }
    }

    /** Turns about the local z axis (positive turns +x toward +y). */
    fun rotZ(m: FloatArray, o: Int, deg: Float) {
        if (deg == 0f) return
        val a = deg * DEG; val c = cos(a); val s = sin(a)
        for (i in 0 until 4) {
            val x = m[o + i]; val y = m[o + 4 + i]
            m[o + i] = x * c + y * s
            m[o + 4 + i] = -x * s + y * c
        }
    }

    /** Where local point (x, y, z) ends up: written to out[0..2]. */
    fun point(m: FloatArray, o: Int, x: Float, y: Float, z: Float, out: FloatArray, oo: Int = 0) {
        out[oo] = m[o] * x + m[o + 4] * y + m[o + 8] * z + m[o + 12]
        out[oo + 1] = m[o + 1] * x + m[o + 5] * y + m[o + 9] * z + m[o + 13]
        out[oo + 2] = m[o + 2] * x + m[o + 6] * y + m[o + 10] * z + m[o + 14]
    }

    fun perspective(m: FloatArray, fovyDeg: Float, aspect: Float, near: Float, far: Float) {
        val f = 1f / tan(fovyDeg * DEG / 2f)
        for (i in 0 until 16) m[i] = 0f
        m[0] = f / aspect; m[5] = f
        m[10] = (far + near) / (near - far); m[11] = -1f
        m[14] = 2f * far * near / (near - far)
    }

    fun lookAt(m: FloatArray, ex: Float, ey: Float, ez: Float, cx: Float, cy: Float, cz: Float) {
        var fx = cx - ex; var fy = cy - ey; var fz = cz - ez
        val fl = sqrt(fx * fx + fy * fy + fz * fz); fx /= fl; fy /= fl; fz /= fl
        // side = f × up(0,1,0)
        var sx = -fz; var sz = fx; val sy = 0f
        val sl = sqrt(sx * sx + sz * sz).coerceAtLeast(1e-6f); sx /= sl; sz /= sl
        // up = side × f
        val ux = sy * fz - sz * fy; val uy = sz * fx - sx * fz; val uz = sx * fy - sy * fx
        m[0] = sx; m[1] = ux; m[2] = -fx; m[3] = 0f
        m[4] = sy; m[5] = uy; m[6] = -fy; m[7] = 0f
        m[8] = sz; m[9] = uz; m[10] = -fz; m[11] = 0f
        m[12] = -(sx * ex + sy * ey + sz * ez)
        m[13] = -(ux * ex + uy * ey + uz * ez)
        m[14] = fx * ex + fy * ey + fz * ez
        m[15] = 1f
    }

    const val DEG = (PI / 180.0).toFloat()
}

/** A stack of matrices: push to remember where you are, move and turn, draw, pop to go back. */
class MStack(depth: Int = 48) {
    val m = FloatArray(16 * depth)
    var sp = 0
        private set
    val off get() = sp * 16

    fun reset() { sp = 0; M4.identity(m, 0) }
    fun push() { System.arraycopy(m, sp * 16, m, sp * 16 + 16, 16); sp++ }
    fun pop() { sp-- }
    fun tr(x: Float, y: Float, z: Float) = M4.translate(m, sp * 16, x, y, z)
    fun rx(d: Float) = M4.rotX(m, sp * 16, d)
    fun ry(d: Float) = M4.rotY(m, sp * 16, d)
    fun rz(d: Float) = M4.rotZ(m, sp * 16, d)
    fun sc(x: Float, y: Float, z: Float) = M4.scale(m, sp * 16, x, y, z)
    /** Replaces the top with a stored matrix (e.g. a bone of the wyvern). */
    fun load(src: FloatArray, so: Int) { System.arraycopy(src, so, m, sp * 16, 16) }
    fun point(x: Float, y: Float, z: Float, out: FloatArray, oo: Int = 0) = M4.point(m, sp * 16, x, y, z, out, oo)
}
