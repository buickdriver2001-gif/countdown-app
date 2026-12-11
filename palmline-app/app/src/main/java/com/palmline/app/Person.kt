package com.palmline.app

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * A person: a body of rounded parts on a simple skeleton, posed every frame by a walk and run cycle that follows how
 * fast they're going (legs striding, knees bending, arms swinging against the legs, the body bobbing and leaning into
 * a run), breathing when standing, and tucked up in a jump.
 */
class Person(skin: FloatArray, shirt: FloatArray, pants: FloatArray, hair: FloatArray, shoes: FloatArray) {
    // The parts, each built round its joint (limbs hang down -y from it)
    private val parts = Array(PARTS) { Mesh() }
    private val gpu = arrayOfNulls<GpuMesh>(PARTS)

    init {
        val skinM = Mat(skin, 0f, 0.55f); val shirtM = Mat(shirt, 0f, 0.8f); val pantsM = Mat(pants, 0f, 0.75f)
        val hairM = Mat(hair, 0f, 0.6f); val shoeM = Mat(shoes, 0f, 0.4f)
        // Pelvis and torso (from the hips up)
        parts[PELVIS].blob(0f, 0f, 0f, 0.165f, 0.11f, 0.11f, pantsM)
        parts[TORSO].blob(0f, 0.26f, 0f, 0.185f, 0.27f, 0.115f, shirtM)
        parts[TORSO].tube(0f, 0.5f, 0f, 0f, 0.58f, 0f, 0.05f, 0.048f, 8, skinM)
        // Head: face, hair over the top and back, a nose and ears
        parts[HEAD].blob(0f, 0.11f, 0f, 0.1f, 0.125f, 0.112f, skinM)
        parts[HEAD].blob(0f, 0.15f, -0.012f, 0.106f, 0.1f, 0.11f, hairM)
        parts[HEAD].blob(0f, 0.095f, 0.107f, 0.016f, 0.024f, 0.02f, skinM, 6, 8)
        for (sd in intArrayOf(1, -1)) parts[HEAD].blob(sd * 0.1f, 0.1f, 0f, 0.016f, 0.03f, 0.022f, skinM, 6, 8)
        // Limbs
        for (k in intArrayOf(THIGH_L, THIGH_R)) parts[k].tube(0f, 0.04f, 0f, 0f, -0.45f, 0f, 0.088f, 0.064f, 10, pantsM)
        for (k in intArrayOf(SHIN_L, SHIN_R)) {
            parts[k].tube(0f, 0.03f, 0f, 0f, -0.42f, 0f, 0.062f, 0.045f, 10, pantsM)
            parts[k].blob(0f, -0.455f, 0.045f, 0.055f, 0.042f, 0.125f, shoeM, 6, 12)
        }
        for (k in intArrayOf(UPPER_L, UPPER_R)) parts[k].tube(0f, 0.04f, 0f, 0f, -0.29f, 0f, 0.056f, 0.046f, 10, shirtM)
        for (k in intArrayOf(FORE_L, FORE_R)) {
            parts[k].tube(0f, 0.02f, 0f, 0f, -0.25f, 0f, 0.042f, 0.034f, 10, skinM)
            parts[k].blob(0f, -0.3f, 0.01f, 0.036f, 0.055f, 0.022f, skinM, 6, 10)
        }
    }

    fun upload(gl: Gl) { for (k in 0 until PARTS) gpu[k] = GpuMesh.upload(gl, parts[k]) }

    // ---- The pose ----
    private var phase = 0.0
    private var runAmt = 0.0
    private var moveAmt = 0.0
    private var time = 0.0
    val models = Array(PARTS) { FloatArray(16) }
    private val f = Frame()

    /**
     * Poses the body at [pos] (feet on the ground) facing [yaw], moving at [speed] m/s; [air]: off the ground (0..1).
     */
    fun pose(pos: V3, yaw: Double, speed: Double, air: Double, dt: Double) {
        time += dt
        val run = ((speed - 2.5) / 3.5).coerceIn(0.0, 1.0)
        val move = (speed / 1.4).coerceIn(0.0, 1.0)
        runAmt += (run - runAmt) * min(1.0, dt * 6)
        moveAmt += (move - moveAmt) * min(1.0, dt * 8)
        // A stride is about 1.4 m walking, 2.6 m running
        phase += speed * dt * 2 * PI / (1.4 + 1.2 * runAmt)
        val s = sin(phase); val c = cos(phase)
        val fw = V3(sin(yaw), 0.0, cos(yaw))
        val up = V3(0.0, 1.0, 0.0)
        val right = V3().cross(fw, up).norm()
        val swing = moveAmt * (0.42 + 0.38 * runAmt)
        val bob = moveAmt * (0.025 + 0.035 * runAmt) * abs(c)
        val breathe = (1.0 - moveAmt) * 0.008 * sin(time * 2.1)
        val tuck = air
        val hipY = 0.93 - 0.05 * runAmt * moveAmt - bob - 0.12 * tuck
        val hips = V3(pos.x, pos.y + hipY, pos.z)
        // The body leans into a run, and twists a little with each stride
        val lean = 0.05 + 0.17 * runAmt * moveAmt
        val tUp = V3(up.x * cos(lean) + fw.x * sin(lean), up.y * cos(lean) + fw.y * sin(lean), up.z * cos(lean) + fw.z * sin(lean))
        val twist = s * 0.12 * moveAmt
        val tFw = V3(fw.x * cos(twist) + right.x * sin(twist), 0.0, fw.z * cos(twist) + right.z * sin(twist)).norm()
        f.look(fw, up); M4.model(models[PELVIS], hips.x.toFloat(), hips.y.toFloat(), hips.z.toFloat(), f, 1f)
        val tf = V3(tFw.x, tFw.y, tFw.z).add(tUp, -tFw.dot(tUp)).norm()
        f.look(tf, tUp)
        M4.model(models[TORSO], hips.x.toFloat(), (hips.y + 0.05).toFloat(), hips.z.toFloat(), f, (1.0 + breathe).toFloat())
        val tRight = V3().cross(tf, tUp).norm()
        val neck = V3(hips.x, hips.y + 0.05, hips.z).add(tUp, 0.58)
        f.look(V3(fw.x, 0.0, fw.z).add(up, -0.05 * runAmt).norm(), up)
        M4.model(models[HEAD], neck.x.toFloat(), neck.y.toFloat(), neck.z.toFloat(), f, 1f)
        // Legs: hips swing forward and back; the knee bends as the leg comes through (more when running)
        for ((side, thigh, shin) in listOf(Triple(-1.0, THIGH_L, SHIN_L), Triple(1.0, THIGH_R, SHIN_R))) {
            val ph = if (side < 0) 0.0 else PI
            val hipA = swing * sin(phase + ph) + tuck * 0.9
            val knee = moveAmt * (0.12 + 0.95 * runAmt) * max(0.0, sin(phase + ph + PI * 0.55)) + 0.05 + tuck * 1.6
            val hj = V3(hips.x, hips.y, hips.z).add(right, side * 0.095)
            val d1 = limb(fw, hipA)
            orient(models[thigh], hj, d1, fw)
            val kj = V3(hj.x, hj.y, hj.z).add(d1, 0.45)
            val d2 = limb(fw, hipA - knee)
            orient(models[shin], kj, d2, fw)
        }
        // Arms: against the legs, the elbows bent more when running
        for ((side, upper, fore) in listOf(Triple(-1.0, UPPER_L, FORE_L), Triple(1.0, UPPER_R, FORE_R))) {
            val ph = if (side < 0) PI else 0.0
            val shA = swing * 0.85 * sin(phase + ph) + tuck * 0.5
            val elbow = 0.18 + moveAmt * (0.15 + 1.0 * runAmt) + tuck * 0.6
            val sj = V3(hips.x, hips.y + 0.05, hips.z).add(tUp, 0.48).add(tRight, side * 0.215)
            val out = V3(tRight.x * side * 0.08, tRight.y * side * 0.08, tRight.z * side * 0.08)
            val d1 = limbT(tf, tUp, shA).add(out).norm()
            orient(models[upper], sj, d1, tf)
            val ej = V3(sj.x, sj.y, sj.z).add(d1, 0.29)
            val d2 = limbT(tf, tUp, shA + elbow)
            orient(models[fore], ej, d2, tf)
        }
    }

    /** Straight down, swung forward by [a] radians. */
    private fun limb(fw: V3, a: Double) = V3(fw.x * sin(a), -cos(a), fw.z * sin(a))
    /** Down the body (as it leans), swung forward by [a]. */
    private fun limbT(f: V3, u: V3, a: Double) = V3(f.x * sin(a) - u.x * cos(a), f.y * sin(a) - u.y * cos(a), f.z * sin(a) - u.z * cos(a))

    /** A limb's matrix: its joint at [j], hanging along [d], its front toward [fwHint]. */
    private fun orient(m: FloatArray, j: V3, d: V3, fwHint: V3) {
        val fp = V3(fwHint.x, fwHint.y, fwHint.z).add(d, -fwHint.dot(d))
        if (fp.len() < 1e-6) fp.set(0.0, 0.0, 1.0)
        f.look(fp.norm(), V3(-d.x, -d.y, -d.z))
        M4.model(m, j.x.toFloat(), j.y.toFloat(), j.z.toFloat(), f, 1f)
    }

    /** Draws each part with [draw] (its mesh and matrix). */
    fun each(draw: (GpuMesh, FloatArray) -> Unit) { for (k in 0 until PARTS) gpu[k]?.let { draw(it, models[k]) } }

    companion object {
        const val PELVIS = 0; const val TORSO = 1; const val HEAD = 2
        const val THIGH_L = 3; const val THIGH_R = 4; const val SHIN_L = 5; const val SHIN_R = 6
        const val UPPER_L = 7; const val UPPER_R = 8; const val FORE_L = 9; const val FORE_R = 10
        const val PARTS = 11
    }
}
