package com.wanderstar.app

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** A position or direction in double precision (the solar system is far too big for floats). */
class V3(@JvmField var x: Double = 0.0, @JvmField var y: Double = 0.0, @JvmField var z: Double = 0.0) {
    fun set(a: Double, b: Double, c: Double): V3 { x = a; y = b; z = c; return this }
    fun set(o: V3): V3 { x = o.x; y = o.y; z = o.z; return this }
    fun add(o: V3, k: Double = 1.0): V3 { x += o.x * k; y += o.y * k; z += o.z * k; return this }
    fun scale(k: Double): V3 { x *= k; y *= k; z *= k; return this }
    fun len() = sqrt(x * x + y * y + z * z)
    fun dot(o: V3) = x * o.x + y * o.y + z * o.z
    fun norm(): V3 { val l = len(); if (l > 1e-12) { x /= l; y /= l; z /= l }; return this }
    fun copy() = V3(x, y, z)
    fun dist(o: V3): Double { val a = x - o.x; val b = y - o.y; val c = z - o.z; return sqrt(a * a + b * b + c * c) }
    /** this = a x b */
    fun cross(a: V3, b: V3): V3 {
        val cx = a.y * b.z - a.z * b.y; val cy = a.z * b.x - a.x * b.z; val cz = a.x * b.y - a.y * b.x
        x = cx; y = cy; z = cz; return this
    }
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Double) = V3(x * k, y * k, z * k)
    override fun toString() = "(%.1f, %.1f, %.1f)".format(x, y, z)
}

/**
 * Which way something faces: three unit axes (right, up, forward) that always stay square to each other, with
 * right = forward x up (as a camera sees it: looking along forward, right is to the right of the screen).
 * Turning is done about its own axes: positive pitch lifts the nose, positive yaw turns left, positive roll
 * rolls to the right.
 */
class Frame {
    val right = V3(-1.0, 0.0, 0.0)
    val up = V3(0.0, 1.0, 0.0)
    val fwd = V3(0.0, 0.0, 1.0)

    fun set(o: Frame): Frame { right.set(o.right); up.set(o.up); fwd.set(o.fwd); return this }

    /** Turn about an axis through the frame (unit axis a, angle in radians). */
    fun rotate(ax: Double, ay: Double, az: Double, ang: Double) {
        rot(right, ax, ay, az, ang); rot(up, ax, ay, az, ang); rot(fwd, ax, ay, az, ang)
        fix()
    }
    fun pitch(a: Double) = rotate(right.x, right.y, right.z, a)
    fun yaw(a: Double) = rotate(up.x, up.y, up.z, a)
    fun roll(a: Double) = rotate(fwd.x, fwd.y, fwd.z, a)

    /** Faces along [f] with [u] as near to up as it can be. */
    fun look(f: V3, u: V3) {
        fwd.set(f).norm()
        right.cross(fwd, u)
        if (right.len() < 1e-6) { right.cross(fwd, V3(0.0, 0.0, 1.0)); if (right.len() < 1e-6) right.cross(fwd, V3(1.0, 0.0, 0.0)) }
        right.norm()
        up.cross(right, fwd).norm()
    }

    /** Squares the axes up again (small errors creep in as it turns). */
    fun fix() {
        fwd.norm()
        right.cross(fwd, up).norm()
        up.cross(right, fwd).norm()
    }

    private fun rot(v: V3, ax: Double, ay: Double, az: Double, a: Double) {
        // Rodrigues' rotation formula
        val c = cos(a); val s = sin(a)
        val d = v.x * ax + v.y * ay + v.z * az
        val cx = ay * v.z - az * v.y; val cy = az * v.x - ax * v.z; val cz = ax * v.y - ay * v.x
        v.set(v.x * c + cx * s + ax * d * (1 - c), v.y * c + cy * s + ay * d * (1 - c), v.z * c + cz * s + az * d * (1 - c))
    }
}

/** 4x4 matrices in OpenGL's column order, in plain float arrays. */
object M4 {
    fun identity(m: FloatArray): FloatArray { m.fill(0f); m[0] = 1f; m[5] = 1f; m[10] = 1f; m[15] = 1f; return m }

    fun perspective(m: FloatArray, fovY: Float, aspect: Float, near: Float, far: Float) {
        val f = 1f / tan(fovY / 2f)
        m.fill(0f)
        m[0] = f / aspect; m[5] = f
        m[10] = (far + near) / (near - far); m[11] = -1f
        m[14] = 2f * far * near / (near - far)
    }

    /** A camera's turn only (no move): looking along [f] with [u] up and [r] to the right. */
    fun view(m: FloatArray, r: V3, u: V3, f: V3) {
        m[0] = r.x.toFloat(); m[4] = r.y.toFloat(); m[8] = r.z.toFloat(); m[12] = 0f
        m[1] = u.x.toFloat(); m[5] = u.y.toFloat(); m[9] = u.z.toFloat(); m[13] = 0f
        m[2] = -f.x.toFloat(); m[6] = -f.y.toFloat(); m[10] = -f.z.toFloat(); m[14] = 0f
        m[3] = 0f; m[7] = 0f; m[11] = 0f; m[15] = 1f
    }

    fun mul(out: FloatArray, a: FloatArray, b: FloatArray) {
        for (c in 0 until 4) for (r in 0 until 4) {
            var s = 0f
            for (k in 0 until 4) s += a[k * 4 + r] * b[c * 4 + k]
            tmp[c * 4 + r] = s
        }
        System.arraycopy(tmp, 0, out, 0, 16)
    }
    private val tmp = FloatArray(16)

    /**
     * The model matrix of a thing at camera-relative (x, y, z) facing [fr], scaled by [s]. Models are built nose
     * along +z and top along +y, so their +x side is the left (port) side.
     */
    fun model(m: FloatArray, x: Float, y: Float, z: Float, fr: Frame, s: Float) {
        m[0] = (-fr.right.x * s).toFloat(); m[1] = (-fr.right.y * s).toFloat(); m[2] = (-fr.right.z * s).toFloat(); m[3] = 0f
        m[4] = (fr.up.x * s).toFloat(); m[5] = (fr.up.y * s).toFloat(); m[6] = (fr.up.z * s).toFloat(); m[7] = 0f
        m[8] = (fr.fwd.x * s).toFloat(); m[9] = (fr.fwd.y * s).toFloat(); m[10] = (fr.fwd.z * s).toFloat(); m[11] = 0f
        m[12] = x; m[13] = y; m[14] = z; m[15] = 1f
    }

    /** Puts (x, y, z, 1) through [m]: the result in [out] (x, y, z, w). */
    fun apply(m: FloatArray, x: Float, y: Float, z: Float, out: FloatArray) {
        out[0] = m[0] * x + m[4] * y + m[8] * z + m[12]
        out[1] = m[1] * x + m[5] * y + m[9] * z + m[13]
        out[2] = m[2] * x + m[6] * y + m[10] * z + m[14]
        out[3] = m[3] * x + m[7] * y + m[11] * z + m[15]
    }
}

fun clampD(v: Double, a: Double, b: Double) = if (v < a) a else if (v > b) b else v
fun lerpD(a: Double, b: Double, t: Double) = a + (b - a) * t
fun lerpF(a: Float, b: Float, t: Float) = a + (b - a) * t
fun smoothF(e0: Float, e1: Float, x: Float): Float { val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f); return t * t * (3f - 2f * t) }
