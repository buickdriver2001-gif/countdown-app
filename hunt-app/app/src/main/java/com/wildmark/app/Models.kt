package com.wildmark.app

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** How the hunter is posed this frame (angles in degrees). */
class Pose {
    var rootPitch = 0f; var rootRoll = 0f; var lift = 0f
    var lean = 0f; var twist = 0f; var sway = 0f; var headPitch = 0f; var headYaw = 0f
    var legL = 0f; var legR = 0f; var kneeL = 0f; var kneeR = 0f; var kneel = 0f
    var armRYaw = 0f; var armRPitch = 0f; var elbowR = 0f; var wristR = -90f; var wristRoll = 0f
    var armLYaw = 0f; var armLPitch = 0f; var elbowL = 0f
    var hipYaw = 0f
    /** 0 = the left hand hangs free, 1 = both hands on the grip. */
    var twoHand = 0f
    fun blendToward(o: Pose, k: Float) {
        fun l(a: Float, b: Float) = a + (b - a) * k
        var dp = (o.rootPitch - rootPitch) % 360f
        if (dp > 180f) dp -= 360f
        if (dp < -180f) dp += 360f
        rootPitch += dp * k
        rootRoll = l(rootRoll, o.rootRoll); lift = l(lift, o.lift); lean = l(lean, o.lean); twist = l(twist, o.twist)
        sway = l(sway, o.sway); headPitch = l(headPitch, o.headPitch); headYaw = l(headYaw, o.headYaw)
        legL = l(legL, o.legL); legR = l(legR, o.legR); kneeL = l(kneeL, o.kneeL); kneeR = l(kneeR, o.kneeR); kneel = l(kneel, o.kneel)
        armRYaw = l(armRYaw, o.armRYaw); armRPitch = l(armRPitch, o.armRPitch); elbowR = l(elbowR, o.elbowR); wristR = l(wristR, o.wristR)
        wristRoll = l(wristRoll, o.wristRoll)
        armLYaw = l(armLYaw, o.armLYaw); armLPitch = l(armLPitch, o.armLPitch); elbowL = l(elbowL, o.elbowL)
        hipYaw = l(hipYaw, o.hipYaw); twoHand = l(twoHand, o.twoHand)
    }
    fun copyFrom(o: Pose) { blendToward(o, 1f); rootPitch = o.rootPitch }
    fun reset() {
        rootPitch = 0f; rootRoll = 0f; lift = 0f; lean = 0f; twist = 0f; sway = 0f; headPitch = 0f; headYaw = 0f
        legL = 0f; legR = 0f; kneeL = 5f; kneeR = 5f; kneel = 0f
        armRYaw = 0f; armRPitch = -15f; elbowR = 20f; wristR = -70f; wristRoll = 0f
        armLYaw = 0f; armLPitch = -15f; elbowL = 25f; hipYaw = 0f; twoHand = 0f
    }
}

/**
 * Draws everything that moves: the hunter (leather and fur, a long sword with a scabbard on the back), Vorrun
 * (pale, blind, wrinkled, veined, its neck able to stretch, lightning running through it), its lightning orbs,
 * the fires' hearts and the crows. Everything goes to a [Sink], so the phone and the
 * tests draw exactly the same thing.
 */
class Models {
    internal val st = MStack()
    internal lateinit var sink: Sink
    internal var er = 0f; internal var eg = 0f; internal var eb = 0f
    internal var alpha = 1f
    private val pose = Pose()
    private val shown = Pose()
    private var poseInit = false
    private val v3 = FloatArray(3); private val w3 = FloatArray(3)
    private val triM = FloatArray(16)
    private var lastState = HState.IDLE
    private var sinceRoll = 9f
    /** Where the hunter's eyes are (the head turned toward the beast), eased so it never snaps. */
    private var lookYawSm = 0f; private var lookPitchSm = 0f
    /** For leaning into turns and against starts and stops. */
    private var lastYaw = 0f; private var turnSm = 0f; private var lastSpeed = 0f; private var accelSm = 0f
    /** The coat tails' swing (degrees back) and how fast it's swinging: a spring, so they lag and settle. */
    private var coatA = 8f; private var coatV = 0f
    /** Draw the finest details (warts, a second row of teeth, studs, veins when not glowing)? Off on a struggling phone. */
    var fine = true
    /** Where the blade's base and tip are this frame (for the sword trail). */
    val blade = FloatArray(6)
    var bladeActive = false

    // ------------------------------------------------------------------ drawing helpers

    private fun put(kind: Int, c: FloatArray, mat: Int, spec: Float, sx: Float, sy: Float, sz: Float) {
        var a = alpha
        if (fade) {
            // A part of Vorrun between the camera and the hunter turns see-through, so you never lose sight of yourself
            val wx = st.m[st.off + 12] - fx0; val wy = st.m[st.off + 13] - fy0; val wz = st.m[st.off + 14] - fz0
            val k = ((wx * fdx + wy * fdy + wz * fdz) / fLen2).coerceIn(0f, 1f)
            val ex = wx - fdx * k; val ey = wy - fdy * k; val ez = wz - fdz * k
            val r = max(sx, max(sy, sz)) * fadeScale + 0.35f
            if (k > 0.02f && k < 0.97f && ex * ex + ey * ey + ez * ez < r * r) a = min(a, 0.28f)
        }
        sink.shape(kind, st.m, st.off, c[0], c[1], c[2], mat, spec, er, eg, eb, a, sx, sy, sz)
    }

    /** See-through parts: on while drawing Vorrun; the line from the camera (fx0..) to the hunter's chest. */
    private var fade = false
    private var fadeScale = 1.35f
    private var fx0 = 0f; private var fy0 = 0f; private var fz0 = 0f; private var fdx = 0f; private var fdy = 0f; private var fdz = 0f; private var fLen2 = 1f

    /** A shape centred at (x, y, z) in the current frame, sized (sx, sy, sz). */
    internal fun p(kind: Int, x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float, c: FloatArray, mat: Int = Mat.HIDE, spec: Float = 0.15f) {
        st.push(); st.tr(x, y, z); st.sc(sx, sy, sz); put(kind, c, mat, spec, sx, sy, sz); st.pop()
    }

    /** The same, turned (yaw, pitch, roll in degrees) before sizing. */
    internal fun pr(kind: Int, x: Float, y: Float, z: Float, ry: Float, rx: Float, rz: Float, sx: Float, sy: Float, sz: Float, c: FloatArray, mat: Int = Mat.HIDE, spec: Float = 0.15f) {
        st.push(); st.tr(x, y, z); st.ry(ry); st.rx(rx); st.rz(rz); st.sc(sx, sy, sz); put(kind, c, mat, spec, sx, sy, sz); st.pop()
    }

    /** Something glowing (eyes, embers): its own light on top. */
    internal fun glow(kind: Int, x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float, r: Float, g: Float, b: Float) {
        val a = er; val bb = eg; val c = eb
        er = a + r; eg = bb + g; eb = c + b
        p(kind, x, y, z, sx, sy, sz, cBlack, Mat.PLAIN, 0f)
        er = a; eg = bb; eb = c
    }

    /** A triangle between three world points (wing membranes), seen from both sides. */
    internal fun tri(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, cx: Float, cy: Float, cz: Float, c: FloatArray, spec: Float = 0.1f) {
        val ux = bx - ax; val uy = by - ay; val uz = bz - az
        val vx = cx - ax; val vy = cy - ay; val vz = cz - az
        var nx = uy * vz - uz * vy; var ny = uz * vx - ux * vz; var nz = ux * vy - uy * vx
        val l = sqrt(nx * nx + ny * ny + nz * nz)
        if (l < 1e-5f) return
        nx /= l; ny /= l; nz /= l
        val m = triM
        m[0] = ux; m[1] = uy; m[2] = uz; m[3] = 0f
        m[4] = vx; m[5] = vy; m[6] = vz; m[7] = 0f
        m[8] = nx; m[9] = ny; m[10] = nz; m[11] = 0f
        m[12] = ax; m[13] = ay; m[14] = az; m[15] = 1f
        sink.shape(Shapes.TRI, m, 0, c[0], c[1], c[2], Mat.HIDE, spec, er, eg, eb, alpha, sqrt(ux * ux + uy * uy + uz * uz), sqrt(vx * vx + vy * vy + vz * vz), 1f)
    }

    // ------------------------------------------------------------------ colours (made once)

    internal val cBlack = rgb(0x000000)
    // Hunter
    internal val leather = rgb(0x5A3A24); internal val leatherDk = rgb(0x3A2618); internal val leatherLt = rgb(0x8A6240)
    private val padding = rgb(0xB8A27E); private val fur = rgb(0xC9BDA6); private val furDk = rgb(0x8C7F6A)
    private val skin = rgb(0xC48E6A); private val hair = rgb(0x2A1C14); private val scarf = rgb(0x9A2A22)
    internal val iron = rgb(0x6E7480); internal val ironDk = rgb(0x3E434C); internal val brass = rgb(0xB8913E)
    internal val bladeC = rgb(0xDCE3EC); internal val hamon = rgb(0xF4F8FF); internal val trimC = rgb(0xB8913E); internal val gripC = rgb(0x1E2A44); internal val gripLt = rgb(0x6A7898)
    private val sayaC = rgb(0x2A1412); internal val bone = rgb(0xE0D2B4); private val potionC = rgb(0x4ADA6A); private val glass = rgb(0xBFE8E0)
    // Vorrun: pale, rubbery, veined
    private val pale = rgb(0xE6D8D2); private val paleLt = rgb(0xF2E8E2); private val paleDk = rgb(0xC8B2AC); private val fold = rgb(0xC2ACA6)
    private val veinC = rgb(0x6A4262); private val claw = rgb(0x4E4442); private val membrane = rgb(0xD6BCB6); private val membraneDk = rgb(0xB89A96)
    private val pupil = rgb(0x120806)
    private val mouthC = rgb(0x5A1A26); private val gum = rgb(0xB8505E); private val tooth = rgb(0xF0E8D8); private val tongue = rgb(0x9A3A4A); private val flesh = rgb(0xB0404A)

    // ------------------------------------------------------------------ the hunter

    private fun deg(rad: Float) = rad * 180f / PI.toFloat()
    private fun ease(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    private fun lerp(a: Float, b: Float, k: Float) = a + (b - a) * k
    private fun snap(x: Float) = 1f - (1f - x.coerceIn(0f, 1f)).let { it * it * it }

    private fun gait(q: Pose, phase: Float, s: Float, stride: Float) {
        val sn = sin(phase); val cs = cos(phase)
        q.legL = sn * stride * s; q.legR = -sn * stride * s
        q.kneeL = 8f + s * (12f + 72f * max(0f, cs)); q.kneeR = 8f + s * (12f + 72f * max(0f, -cs))
        q.lift = -0.05f * s + 0.07f * s * abs(sn)
        q.lean = 12f * s; q.twist = -sn * 9f * s; q.sway = sn * 2f * s
        q.armLPitch = -15f + sn * 38f * s; q.armRPitch = -18f - sn * 30f * s
        q.elbowL = 25f + 45f * s; q.elbowR = 20f + 40f * s
        q.headPitch = -q.lean * 0.5f
    }

    private fun hunterPose(g: Hunt, dt: Float) {
        val h = g.hunter
        val q = pose; q.reset()
        val s = min(1f, h.speedNow / Hunter.RUN)
        val time = g.time
        gait(q, h.walkPhase * 0.85f, s, 50f)
        // Leaning into turns, and against the push of starting and stopping
        if (dt > 0f) {
            val tr = wrapAngle(h.yaw - lastYaw) / dt
            turnSm += (tr.coerceIn(-12f, 12f) - turnSm) * min(1f, dt * 10f)
            accelSm += (((h.speedNow - lastSpeed) / dt).coerceIn(-40f, 40f) - accelSm) * min(1f, dt * 8f)
        }
        lastYaw = h.yaw; lastSpeed = h.speedNow
        if (h.state == HState.IDLE) {
            q.rootRoll += (-turnSm * 3.2f * s).coerceIn(-14f, 14f)
            q.lean += (accelSm * 0.35f).coerceIn(-10f, 12f)
        }
        val type = g.weapon.type
        if (h.drawn && h.state != HState.ROLL && type != Gear.LONG_SWORD) {
            // Another weapon drawn: each type is held its own way
            val run = ((s - 0.25f) / 0.45f).coerceIn(0f, 1f)
            kitHeld(q, type, h.k, run, sin(h.walkPhase * 0.85f))
            if (s < 0.3f) { val k = 1f - s / 0.3f; q.kneeL += 14f * k; q.kneeR += 10f * k; q.legL += 12f * k; q.legR -= 10f * k; q.lift -= 0.04f * k }
        } else if (h.drawn && h.state != HState.ROLL) {
            // Sword drawn. Standing: both hands on the grip, the blade held out ready. Running: one hand, the blade
            // trailing low behind, the free arm pumping
            val run = ((s - 0.25f) / 0.45f).coerceIn(0f, 1f)
            val sw = sin(h.walkPhase * 0.85f)
            q.twoHand = 1f - run
            q.armRPitch = lerp(-40f, 12f + sw * 10f, run); q.armRYaw = lerp(22f, 14f, run); q.elbowR = lerp(50f, 22f, run); q.wristR = lerp(-40f, 55f, run)
            q.armLPitch = lerp(-45f, -15f + sw * 40f, run); q.armLYaw = lerp(-30f, 0f, run); q.elbowL = lerp(70f, 70f, run)
            q.twist += -6f * run
            if (s < 0.3f) { val k = 1f - s / 0.3f; q.kneeL += 14f * k; q.kneeR += 10f * k; q.legL += 12f * k; q.legR -= 10f * k; q.lift -= 0.04f * k; q.twist += -12f * k }
        }
        val still = 1f - s
        val breathe = sin(time * 2.1f) * still
        q.lift += breathe * 0.012f; q.armLPitch += breathe * 2f
        q.rootRoll += sin(time * 0.7f) * 1.1f * still; q.headYaw += sin(time * 0.35f) * 8f * still
        // Eyes on the beast: with one close and after you (or locked on), the head turns toward it as far as the neck
        // allows and tips up toward it; when it's right behind, the hunter doesn't crane round
        var wantYaw = 0f; var wantPitch = 0f
        if (g.mode == Hunt.MODE_HUNT && (h.state == HState.IDLE || h.state == HState.GUARD || h.state == HState.CHARGE)) {
            val m = g.focus().mon
            if (m.state != WState.DEAD && (m.noticed || g.locked)) {
                val dx = m.x - h.x; val dz = m.z - h.z
                val d = sqrt(dx * dx + dz * dz)
                if (d > 1f && d < 32f) {
                    val a = deg(wrapAngle(atan2(dx, dz) - h.yaw))
                    val k = (1f - ((d - 24f) / 8f).coerceIn(0f, 1f)) * (1f - 0.45f * s) * (1f - ((abs(a) - 110f) / 40f).coerceIn(0f, 1f))
                    wantYaw = a.coerceIn(-62f, 62f) * k
                    wantPitch = -min(24f, deg(atan2(2.4f, d))) * 0.6f * k
                }
            }
        }
        lookYawSm += (wantYaw - lookYawSm) * min(1f, dt * 5f)
        lookPitchSm += (wantPitch - lookPitchSm) * min(1f, dt * 5f)
        q.headYaw += lookYawSm; q.headPitch += lookPitchSm
        if (lastState == HState.ROLL && h.state != HState.ROLL) sinceRoll = 0f else sinceRoll += dt
        lastState = h.state
        if (h.state == HState.IDLE && sinceRoll < 0.3f) {
            val k = 1f - ease(sinceRoll / 0.3f)
            q.kneeL += 45f * k; q.kneeR += 32f * k; q.legL += 22f * k; q.legR -= 10f * k; q.lift -= 0.16f * k; q.lean += 18f * k
        }
        val t = h.t
        when (h.state) {
            HState.SWING -> if (type == Gear.LONG_SWORD) swingPose(q, h.swing, t) else Arms.of(type)?.moves?.getOrNull(h.swing)?.let { kitMovePose(q, h, type, it, h.k) }
            HState.GUARD -> kitGuardPose(q, type, h.k, t)
            HState.CHARGE -> kitChargePose(q, type, h.k, t, time)
            HState.COUNTER -> {
                // Steps back into a low iai stance, blade drawn back along the hip, ready to answer
                val k = ease(t / 0.12f)
                q.twoHand = 1f
                q.armRPitch = lerp(q.armRPitch, -20f, k); q.armRYaw = lerp(q.armRYaw, -40f, k); q.elbowR = 70f; q.wristR = lerp(-40f, 10f, k)
                q.armLPitch = -35f; q.armLYaw = -55f; q.elbowL = 85f
                q.kneeL = 55f * k; q.kneeR = 40f * k; q.legL = 30f * k; q.legR = -25f * k; q.lift = -0.2f * k; q.lean = 18f * k; q.twist = -30f * k
            }
            HState.ROLL -> {
                val k = t / Hunter.ROLL_LEN
                val rk = ((k - 0.04f) / 0.82f).coerceIn(0f, 1f)
                q.rootPitch = 360f * (rk * rk * (3f - 2f * rk))
                q.lift = -0.12f * ease(k / 0.1f) - 0.36f * sin(rk * PI.toFloat())
                q.legL = 80f; q.legR = 70f; q.kneeL = 120f; q.kneeR = 115f
                q.armRPitch = -70f; q.armLPitch = -70f; q.elbowR = 80f; q.elbowL = 90f; q.lean = 30f; q.headPitch = 20f; q.twoHand = 0f
            }
            HState.DRINK -> {
                val k = ease(t / 0.35f) * (1f - ease((t - 1.0f) / 0.3f))
                val gulp = ease((t - 0.3f) / 0.15f) * (1f - ease((t - 0.9f) / 0.2f))
                q.twoHand = 0f
                q.armLPitch = lerp(q.armLPitch, -110f, k); q.armLYaw = lerp(0f, -30f, k); q.elbowL = lerp(q.elbowL, 120f, k)
                q.headPitch = -25f * gulp; q.lean = -8f * gulp
                // A little flex of triumph after drinking
                val flex = ease((t - 1.0f) / 0.12f) * (1f - ease((t - 1.25f) / 0.05f))
                q.armRPitch = lerp(q.armRPitch, -90f, flex); q.elbowR = lerp(q.elbowR, 110f, flex); q.armRYaw = lerp(q.armRYaw, 40f, flex)
            }
            HState.FLINCH, HState.STAGGER -> {
                val hit = snap(t / 0.07f); val rec = ease((t - 0.12f) / (h.stunLen - 0.12f)); val k = hit * (1f - rec)
                val wob = sin(t * 18f) * 4f * k
                q.lean = -22f * k + wob; q.headPitch = -14f * k; q.armRPitch -= 25f * k; q.armLPitch -= 35f * k
                q.legL = 16f * k; q.kneeL = 28f * k; q.kneeR = 18f * k; q.lift = -0.06f * k; q.rootRoll += wob * 0.6f; q.twist += 10f * k
            }
            HState.EARS -> {
                // Hands over the ears, hunched against the roar
                val k = ease(t / 0.12f) * (1f - ease((t - h.stunLen + 0.2f) / 0.2f))
                q.twoHand = 0f
                q.armRPitch = lerp(q.armRPitch, -150f, k); q.armRYaw = lerp(q.armRYaw, -40f, k); q.elbowR = lerp(q.elbowR, 140f, k)
                q.armLPitch = lerp(q.armLPitch, -150f, k); q.armLYaw = lerp(q.armLYaw, 40f, k); q.elbowL = lerp(q.elbowL, 140f, k)
                q.lean = 20f * k; q.headPitch = 18f * k; q.kneeL = 30f * k; q.kneeR = 30f * k; q.lift = -0.1f * k
                q.rootRoll += sin(t * 30f) * 2f * k
            }
            HState.KNOCK -> {
                // Thrown flat on the back, then pushing up again
                val fall = ease(t / 0.35f); val up = ease((t - (h.stunLen - 0.55f)) / 0.55f)
                val k = fall * (1f - up)
                q.rootPitch = -88f * k; q.lift = -0.72f * k; q.armRPitch = -120f * k; q.armLPitch = -130f * k; q.elbowL = 30f
                q.legL = 40f * k; q.kneeL = 50f * k; q.legR = 15f * k; q.kneeR = 20f * k; q.headPitch = -10f * k
                q.kneel = up * (1f - up) * 2f
            }
            HState.GRAPPLE -> {
                // Flying on the line: the off hand out ahead holding it, legs drawn up, leaning into the pull
                val k = (t / h.grappleLen).coerceIn(0f, 1f)
                val tuck = ease(k / 0.25f) * (1f - ease((k - 0.75f) / 0.25f))
                q.twoHand = 0f
                q.armLPitch = -150f; q.armLYaw = 10f; q.elbowL = 10f
                q.armRPitch = lerp(q.armRPitch, -40f, tuck); q.elbowR = lerp(q.elbowR, 60f, tuck)
                q.legL = 70f * tuck; q.kneeL = 100f * tuck; q.legR = 45f * tuck; q.kneeR = 90f * tuck
                q.lean = 25f * tuck; q.headPitch = -10f * tuck
                if (h.grappleKind == Hunter.G_RECOVER) q.rootPitch = -40f * (1f - k)
            }
            HState.CARVE -> {
                // Kneels and carves with a knife
                val k = ease(t / 0.25f) * (1f - ease((t - 0.95f) / 0.25f))
                val saw = sin(t * 16f) * 18f * ease((t - 0.3f) / 0.1f) * (1f - ease((t - 0.85f) / 0.1f))
                q.twoHand = 0f
                q.kneel = k; q.lean = 30f * k; q.headPitch = 20f * k
                q.armRPitch = lerp(q.armRPitch, -70f + saw, k); q.elbowR = lerp(q.elbowR, 60f, k); q.armRYaw = 15f * k
                q.armLPitch = lerp(q.armLPitch, -50f, k); q.elbowL = 50f
            }
            HState.FAINT -> {
                val k = ease(t / 0.9f)
                q.kneeL = 60f * k; q.kneeR = 40f * k; q.rootPitch = -85f * k; q.lift = -0.72f * k
                q.armRPitch = -150f * k; q.armLPitch = -120f * k; q.headPitch = -20f * k; q.twoHand = 0f
            }
            HState.IDLE -> {}
        }
        // Paralysed by a shock: rigid, twitching
        if (h.shockT > 0f && h.state == HState.STAGGER) {
            val k = min(1f, h.shockT / 0.3f)
            q.rootRoll += sin(g.time * 71f) * 3.5f * k; q.lean += sin(g.time * 53f) * 4f * k; q.headPitch += sin(g.time * 61f) * 6f * k
            q.armRPitch += sin(g.time * 67f) * 8f * k
        }
        // The coat tails: pushed back by speed and by the legs' swing, lagging behind and bouncing a little
        if (dt > 0f) {
            val want = 8f + h.speedNow * 6f + max(abs(shown.legL), abs(shown.legR)) * 0.35f - accelSm * 0.4f + (if (h.state == HState.ROLL) 60f else 0f)
            coatV += ((want - coatA) * 120f - coatV * 14f) * min(dt, 0.05f)
            coatA = (coatA + coatV * min(dt, 0.05f)).coerceIn(-10f, 85f)
        }
        if (!poseInit) shown.copyFrom(q)
        else shown.blendToward(q, 1f - exp(-dt * 24f))
        if (h.state == HState.ROLL) shown.rootPitch = q.rootPitch
        poseInit = true
    }

    /** The long sword's cuts: wind-up, the snap through, follow-through, settle. */
    private fun swingPose(q: Pose, id: Int, t: Float) {
        val sw = Hunter.SWINGS[id]
        val k = t / sw.len
        q.twoHand = 1f
        when (id) {
            Hunter.DRAW, Hunter.OVER, Hunter.CUT_BACK -> {
                // Overhead: blade lifted high, then brought straight down in front
                val up = ease(t / (sw.hit0 * 0.9f)); val down = snap((t - sw.hit0 * 0.9f) / (sw.hit1 - sw.hit0 + 0.06f))
                q.armRPitch = lerp(lerp(-40f, -175f, up), -50f, down); q.elbowR = lerp(lerp(50f, 40f, up), 5f, down); q.wristR = lerp(-40f, -10f, down)
                q.armRYaw = lerp(22f, 8f, up)
                q.armLPitch = q.armRPitch; q.armLYaw = -22f; q.elbowL = q.elbowR + 25f
                q.lean = lerp(-8f * up, 22f, down); q.lift = lerp(0.02f * up, -0.1f, down); q.headPitch = lerp(-8f * up, 8f, down)
                q.legL = lerp(10f, 30f, down); q.legR = lerp(-6f, -22f, down); q.kneeL = lerp(12f, 42f, down); q.kneeR = lerp(12f, 26f, down)
            }
            Hunter.THRUST -> {
                val pull = ease(t / sw.hit0); val go = snap((t - sw.hit0 * 0.8f) / 0.1f)
                q.armRPitch = lerp(lerp(-40f, -70f, pull), -90f, go); q.armRYaw = lerp(lerp(22f, -30f, pull), 10f, go)
                q.elbowR = lerp(lerp(50f, 100f, pull), 0f, go); q.wristR = lerp(lerp(-40f, 0f, pull), 0f, go)
                q.armLPitch = q.armRPitch + 5f; q.armLYaw = q.armRYaw - 30f; q.elbowL = q.elbowR + 20f
                q.twist = lerp(-25f * pull, 15f, go); q.lean = lerp(4f, 24f, go); q.lift = -0.14f * go
                q.legL = 38f * go + 8f * pull; q.legR = -26f * go; q.kneeL = 48f * go; q.kneeR = 18f * go
            }
            Hunter.RISE -> {
                val low = ease(t / (sw.hit0 * 0.9f)); val up = snap((t - sw.hit0 * 0.85f) / (sw.hit1 - sw.hit0 + 0.06f))
                q.armRPitch = lerp(lerp(-40f, 10f, low), -165f, up); q.elbowR = lerp(30f, 10f, up); q.wristR = lerp(-10f, -60f, up)
                q.armRYaw = lerp(22f, 0f, low)
                q.armLPitch = q.armRPitch; q.armLYaw = -22f; q.elbowL = q.elbowR + 25f
                q.lean = lerp(18f * low, -10f, up); q.lift = lerp(-0.12f * low, 0.04f, up); q.headPitch = lerp(10f * low, -12f, up)
                q.kneeL = lerp(35f * low, 10f, up); q.kneeR = lerp(25f * low, 8f, up); q.legL = 10f; q.legR = -10f
            }
            Hunter.S1, Hunter.S2, Hunter.S3, Hunter.COUNTER_CUT -> {
                // Diagonal spirit cuts: from high on one side down across the body (S3: two quick cuts)
                var dir = if (id == Hunter.S2) -1f else 1f
                var tt = t; var h0 = sw.hit0
                if (id == Hunter.S3 && t > 0.3f) { dir = -1f; tt = t - 0.18f; h0 = sw.hit0 }
                val w = ease(tt / (h0 * 0.9f)); val c = snap((tt - h0 * 0.9f) / 0.14f)
                q.armRPitch = lerp(lerp(-40f, -150f, w), -40f, c); q.elbowR = lerp(30f, 5f, c); q.wristR = lerp(-30f, -5f, c)
                q.armRYaw = lerp(lerp(22f, 80f * dir, w), -70f * dir, c)
                q.armLPitch = q.armRPitch; q.armLYaw = q.armRYaw - 28f; q.elbowL = q.elbowR + 28f
                q.twist = lerp(-30f * dir * w, 35f * dir, c); q.lean = lerp(-4f, 18f, c); q.sway = lerp(-6f * dir * w, 8f * dir, c)
                q.legL = lerp(12f, 30f, c); q.legR = lerp(-10f, -22f, c); q.kneeL = lerp(20f, 40f, c); q.kneeR = lerp(12f, 24f, c); q.lift = -0.08f * c
                if (id == Hunter.COUNTER_CUT) { q.lift -= 0.08f; q.lean += 8f }
            }
            Hunter.FADE -> {
                // Fade slash: hops back, the blade lifted and brought down in front as the feet leave the ground
                val up = ease(t / 0.12f); val down = snap((t - 0.12f) / 0.16f); val hop = sin((t / (sw.hit1 + 0.08f)).coerceIn(0f, 1f) * PI.toFloat())
                q.armRPitch = lerp(lerp(-40f, -170f, up), -45f, down); q.elbowR = lerp(lerp(50f, 35f, up), 5f, down); q.wristR = lerp(-40f, -10f, down)
                q.armRYaw = lerp(22f, 6f, up)
                q.armLPitch = q.armRPitch; q.armLYaw = -22f; q.elbowL = q.elbowR + 25f
                q.lean = lerp(-14f * up, 12f, down); q.lift = 0.16f * hop - 0.06f * down * (1f - hop); q.headPitch = lerp(-6f * up, 6f, down)
                q.legL = lerp(-10f, 25f, down) + 20f * hop; q.legR = lerp(20f, -10f, down) - 10f * hop; q.kneeL = 20f + 40f * hop; q.kneeR = 15f + 50f * hop
            }
            Hunter.SP_THRUST -> {
                // Spirit thrust: the blade drawn far back along the hip, then driven forward in a long lunge
                val pull = ease(t / sw.hit0); val go = snap((t - sw.hit0 * 0.85f) / 0.1f)
                q.armRPitch = lerp(lerp(-40f, -60f, pull), -92f, go); q.armRYaw = lerp(lerp(22f, -55f, pull), 5f, go)
                q.elbowR = lerp(lerp(50f, 115f, pull), 0f, go); q.wristR = lerp(lerp(-40f, 10f, pull), 0f, go)
                q.armLPitch = q.armRPitch + 5f; q.armLYaw = q.armRYaw - 30f; q.elbowL = q.elbowR + 20f
                q.twist = lerp(-40f * pull, 20f, go); q.lean = lerp(-4f * pull, 30f, go); q.lift = lerp(-0.08f * pull, -0.22f, go)
                q.legL = 50f * go + 10f * pull; q.legR = -36f * go - 6f * pull; q.kneeL = 58f * go + 20f * pull; q.kneeR = 14f * go + 18f * pull
            }
            Hunter.HELM -> {
                // Helm breaker: a crouch, a leap high over it with the blade raised, down onto it, a flurry of cuts, a flourish
                val crouch = ease(t / 0.12f) * (1f - ease((t - 0.12f) / 0.08f))
                val air = ((t - 0.12f) / 0.48f).coerceIn(0f, 1f)
                val fall = snap((t - 0.5f) / 0.12f)
                val flurry = if (t in 0.62f..1.06f) sin((t - 0.62f) * 43f) else 0f
                val settle = ease((t - 1.1f) / 0.4f)
                q.lift = -0.25f * crouch + 2.4f * sin(air * PI.toFloat() * 0.92f) * (1f - fall) - 0.14f * fall * (1f - settle)
                q.armRPitch = lerp(lerp(-40f, -180f, ease(air / 0.5f)), -60f + 30f * flurry, fall); q.elbowR = lerp(30f, 10f, fall); q.wristR = lerp(-20f, -10f, fall)
                q.armRYaw = 10f + 25f * flurry * fall
                q.armLPitch = q.armRPitch; q.armLYaw = q.armRYaw - 28f; q.elbowL = q.elbowR + 25f
                q.lean = lerp(-15f * ease(air / 0.4f), 26f, fall) * (1f - settle); q.headPitch = lerp(-12f, 10f, fall)
                q.legL = 40f * (1f - fall) * ease(air / 0.2f) + 30f * fall * (1f - settle); q.legR = 30f * (1f - fall) * ease(air / 0.2f) - 20f * fall * (1f - settle)
                q.kneeL = 70f * (1f - fall) * ease(air / 0.2f) + 50f * fall * (1f - settle) + 30f * crouch; q.kneeR = 80f * (1f - fall) * ease(air / 0.2f) + 25f * fall * (1f - settle) + 30f * crouch
                if (settle > 0f) { q.armRPitch = lerp(q.armRPitch, -20f, settle); q.armRYaw = lerp(q.armRYaw, 60f, settle); q.wristR = lerp(q.wristR, -80f, settle) }
            }
            Hunter.ROUND -> {
                // Spirit roundslash: coils, spins all the way round with the blade out flat, lands with a flourish
                val coil = ease(t / 0.3f); val spin = ease((t - 0.3f) / 0.28f); val end = ease((t - 0.7f) / 0.3f)
                q.armRPitch = lerp(-40f, -85f, coil); q.elbowR = lerp(40f, 5f, coil); q.wristR = lerp(-40f, 0f, coil)
                q.armRYaw = lerp(22f, -70f, coil) + 150f * spin
                q.armLPitch = q.armRPitch; q.armLYaw = q.armRYaw - 30f; q.elbowL = 40f
                q.twist = lerp(-35f * coil, 35f, spin)
                q.hipYaw = 0f; q.lean = 10f; q.kneeL = 30f; q.kneeR = 30f; q.lift = -0.1f
                q.rootRoll = 0f
                if (end > 0f) { q.armRPitch = lerp(q.armRPitch, -20f, end); q.armRYaw = lerp(q.armRYaw, 60f, end); q.wristR = lerp(q.wristR, -80f, end); q.twist *= 1f - end }
            }
        }
        if (k > 0.7f) { val r = ease((k - 0.7f) / 0.3f) * 0.6f; q.lean *= 1f - r; q.twist *= 1f - r }
    }

    /** Extra spin of the whole body during the roundslash (degrees). */
    private fun roundSpin(h: Hunter, type: Int): Float {
        if (type != Gear.LONG_SWORD) return kitSpin(h, type)
        if (h.state != HState.SWING || h.swing != Hunter.ROUND) return 0f
        return 360f * ease((h.t - 0.3f) / 0.32f)
    }

    fun drawHunter(s: Sink, g: Hunt, dt: Float) {
        sink = s
        val h = g.hunter
        setWeapon(g.weapon)
        hunterPose(g, dt)
        val q = shown
        val flash = h.hurtFlash
        er = flash * 0.6f; eg = flash * 0.1f; eb = flash * 0.1f
        if (g.counterFlash > 0f) { er += 0.4f * g.counterFlash; eg += 0.6f * g.counterFlash; eb += 0.8f * g.counterFlash }
        alpha = 1f
        st.reset()
        st.tr(h.x, h.air, h.z)
        val type = g.weapon.type
        st.ry(deg(h.yaw) - roundSpin(h, type))
        bladeActive = if (type == Gear.LONG_SWORD) h.state == HState.SWING || h.state == HState.COUNTER
            else h.state == HState.SWING && !Gear.ranged(type) && (Arms.of(type)?.moves?.getOrNull(h.swing)?.mvs?.any { it > 0f } == true)
        weaponPulse = g.time * 5f
        body(q, h, g)
        er = 0f; eg = 0f; eb = 0f
        // The grappling line: from the hand held out ahead to where it's hooked, glowing, gone as you arrive
        if (h.state == HState.GRAPPLE) {
            val k = (h.t / h.grappleLen).coerceIn(0f, 1f)
            if (k < 0.85f) {
                val fx = sin(h.yaw); val fz = cos(h.yaw)
                val hx = h.x + fx * 0.45f; val hy = h.air + 1.55f; val hz = h.z + fz * 0.45f
                val fade = 1f - ease((k - 0.6f) / 0.25f)
                alpha = 0.85f * fade
                line(hx, hy, hz, h.hookX, h.hookY, h.hookZ, 0.03f, 0.9f, 1.4f, 1.6f)
                alpha = 1f
            }
        }
    }

    /** A thin glowing line between two points (the grappling line). */
    internal fun line(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, r: Float, cr: Float, cg: Float, cb: Float) {
        val dx = bx - ax; val dy = by - ay; val dz = bz - az
        val horiz = sqrt(dx * dx + dz * dz); val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (len < 0.05f) return
        st.reset(); st.tr(ax, ay, az)
        st.ry(deg(atan2(dx, dz))); st.rx(deg(atan2(horiz, dy)))
        glow(Shapes.CYL, 0f, 0f, 0f, r, len, r, cr, cg, cb)
    }

    internal val sides = intArrayOf(-1, 1)

    private fun body(q: Pose, h: Hunter, g: Hunt) {
        val time = g.time
        val wind = sin(time * 2.3f) * 4f + sin(time * 3.7f) * 2f
        st.tr(0f, 0.92f + q.lift - q.kneel * 0.42f, 0f)
        st.rx(q.rootPitch); st.rz(q.rootRoll)
        // Legs: rounded trousers, a plated thigh, an iron knee cop, a greave over the shin, a fur-cuffed boot
        st.push(); st.ry(q.hipYaw)
        for (side in sides) {
            st.push()
            st.tr(side * 0.13f, 0f, 0f)
            val right = side < 0
            val a = if (right) q.legR - q.kneel * 10f else q.legL + q.kneel * 80f
            st.rx(-a)
            p(Shapes.BALL, 0f, 0f, 0f, 0.115f, 0.1f, 0.115f, leatherDk)
            p(Shapes.CYL, 0f, -0.46f, 0f, 0.1f, 0.46f, 0.108f, leatherDk)
            p(Shapes.BOX, side * 0.015f, -0.2f, 0.085f, 0.15f, 0.3f, 0.05f, leather)
            p(Shapes.BOX, side * 0.095f, -0.22f, 0f, 0.03f, 0.32f, 0.17f, leatherLt)
            for (k in 0..1) p(Shapes.BOX, 0f, -0.1f - k * 0.18f, 0f, 0.225f, 0.025f, 0.225f, leather)
            st.push(); st.tr(0f, -0.47f, 0f)
            p(Shapes.BALL, 0f, 0f, 0f, 0.092f, 0.092f, 0.092f, leatherDk)
            p(Shapes.BLOB, 0f, 0.0f, 0.07f, 0.075f, 0.07f, 0.045f, iron, Mat.METAL, 0.9f)
            val kneeA = (if (right) q.kneeR else q.kneeL) + q.kneel * (if (right) 85f else 80f)
            st.rx(kneeA)
            p(Shapes.CYL, 0f, -0.41f, 0f, 0.084f, 0.41f, 0.09f, leather)
            p(Shapes.BOX, 0f, -0.19f, 0.075f, 0.13f, 0.3f, 0.04f, iron, Mat.METAL, 1f)
            p(Shapes.BOX, 0f, -0.19f, 0.097f, 0.03f, 0.28f, 0.01f, ironDk, Mat.METAL, 0.8f)
            for (k in 0..2) p(Shapes.BOX, 0f, -0.07f - k * 0.11f, 0f, 0.19f, 0.022f, 0.2f, leatherDk)
            st.push(); st.tr(0f, -0.41f, 0f)
            st.rx((a - kneeA) * 0.8f)
            p(Shapes.CYL, 0f, 0.02f, 0f, 0.1f, 0.09f, 0.105f, fur, Mat.HIDE, 0.05f)
            p(Shapes.BLOB, 0f, -0.02f, 0.05f, 0.095f, 0.075f, 0.165f, leatherDk)
            p(Shapes.BOX, 0f, -0.075f, 0.05f, 0.17f, 0.03f, 0.31f, ironDk, Mat.HIDE, 0.2f)
            p(Shapes.BOX, 0f, -0.01f, 0.13f, 0.15f, 0.025f, 0.05f, leather)
            st.pop(); st.pop(); st.pop()
        }
        // Belt-hung tassets: four leather plates trimmed with fur, flaring a little with the stride
        for (side in sides) for (fb in sides) {
            st.push(); st.tr(side * 0.13f, -0.02f, fb * 0.12f)
            st.rx(fb * (14f + abs(if (side < 0) q.legR else q.legL) * 0.25f)); st.rz(side * 8f)
            p(Shapes.BOX, 0f, -0.11f, 0f, 0.17f, 0.22f, 0.03f, leather)
            p(Shapes.BOX, 0f, -0.22f, 0f, 0.175f, 0.035f, 0.04f, furDk, Mat.HIDE, 0.05f)
            st.pop()
        }
        st.pop()
        // Coat tails behind, swinging on a spring with the run and the wind
        for (k in 0..1) {
            st.push(); st.tr(0.08f - k * 0.16f, 0.02f, -0.16f); st.rx(coatA + wind * 0.8f + k * 3f); st.rz((k * 2 - 1) * 4f)
            p(Shapes.BOX, 0f, -0.2f, 0f, 0.15f, 0.4f, 0.02f, leatherDk, Mat.HIDE, 0.1f)
            p(Shapes.BOX, 0f, -0.39f, 0f, 0.155f, 0.03f, 0.025f, scarf, Mat.HIDE, 0.05f)
            st.pop()
        }
        // Upper body
        st.push()
        st.rx(q.lean); st.ry(q.twist); st.rz(q.sway)
        p(Shapes.BLOB, 0f, 0.36f, 0f, 0.24f, 0.3f, 0.165f, padding)                         // the body under the armour
        p(Shapes.BOX, 0f, 0.08f, 0f, 0.46f, 0.12f, 0.3f, leatherDk)                      // belt
        p(Shapes.BOX, 0f, 0.08f, 0.155f, 0.09f, 0.08f, 0.02f, brass, Mat.METAL, 1f)       // buckle
        p(Shapes.BOX, 0.2f, 0.02f, 0.13f, 0.09f, 0.11f, 0.07f, leatherLt)                  // pouches
        p(Shapes.BOX, 0.24f, 0.02f, 0.0f, 0.06f, 0.11f, 0.1f, leatherLt)
        p(Shapes.BOX, -0.2f, 0.03f, 0.12f, 0.07f, 0.09f, 0.06f, leatherLt)
        p(Shapes.CYL, -0.24f, -0.04f, 0.06f, 0.035f, 0.11f, 0.035f, glass, Mat.PLAIN, 0.6f) // a potion vial at the hip
        for (k in 0..2) p(Shapes.BOX, 0f, 0.19f + k * 0.07f, 0f, 0.45f - k * 0.01f, 0.05f, 0.31f, leather)   // banded leather over the belly
        p(Shapes.BLOB, 0f, 0.47f, 0.035f, 0.235f, 0.19f, 0.16f, leather)                   // chest
        p(Shapes.BOX, 0f, 0.5f, 0.18f, 0.3f, 0.17f, 0.04f, iron, Mat.METAL, 1f)            // breastplate
        p(Shapes.BOX, 0f, 0.5f, 0.202f, 0.04f, 0.15f, 0.012f, ironDk, Mat.METAL, 0.8f)     // its ridge
        p(Shapes.BOX, 0f, 0.43f, -0.15f, 0.42f, 0.32f, 0.05f, leather)                    // back
        if (fine) for (k in 0..3) p(Shapes.BOX, -0.12f + k * 0.08f, 0.39f, 0.175f, 0.025f, 0.025f, 0.012f, brass, Mat.METAL, 1f) // studs
        p(Shapes.BOX, 0.1f, 0.44f, 0.2f, 0.04f, 0.42f, 0.012f, leatherDk, Mat.HIDE, 0.2f)   // strap across the chest
        // Fur mantle around the shoulders
        p(Shapes.BLOB, 0f, 0.66f, -0.03f, 0.25f, 0.085f, 0.18f, fur, Mat.HIDE, 0.05f)
        for (side in sides) p(Shapes.BLOB, side * 0.2f, 0.63f, -0.01f, 0.1f, 0.075f, 0.14f, fur, Mat.HIDE, 0.05f)
        // Scarf tails, blowing back
        for (k in 0..1) {
            st.push(); st.tr(0.06f - k * 0.1f, 0.7f, -0.16f); st.rx(25f + wind * (1.2f + k * 0.3f) + q.lean * 0.4f + h.speedNow * 3f)
            p(Shapes.BOX, 0f, -0.18f, 0f, 0.08f, 0.38f, 0.02f, scarf, Mat.HIDE, 0.05f)
            st.pop()
        }
        val type = g.weapon.type
        if (type != Gear.LONG_SWORD) {
            // Another weapon: on the back when put away
            if (!h.drawn) kitBack(type, h.k)
        } else {
        // Scabbard on the back: hilt over the right shoulder, running down to the left hip
        // (long enough to hold the whole blade: only the hilt shows, over the shoulder)
        st.push(); st.tr(0f, 0.38f, -0.2f); st.rz(-38f)
        p(Shapes.BOX, 0f, -0.25f, 0f, 0.075f, 1.75f, 0.05f, sayaC, Mat.HIDE, 0.5f)
        p(Shapes.BOX, 0f, -1.1f, 0f, 0.085f, 0.07f, 0.06f, brass, Mat.METAL, 1f)
        p(Shapes.BOX, 0f, 0.0f, 0f, 0.082f, 0.04f, 0.056f, brass, Mat.METAL, 1f)
        p(Shapes.BOX, 0f, 0.6f, 0f, 0.085f, 0.04f, 0.06f, brass, Mat.METAL, 1f)
        if (!h.drawn && h.state != HState.SWING) {
            st.push(); st.tr(0f, 0.88f, 0f); sword(false); st.pop()
        }
        st.pop()
        }
        // Head: a rounded face, a leather helm with a fur rim, an iron brow and two swept horns, the scarf over the chin
        st.push(); st.tr(0f, 0.72f, 0f); st.ry(q.headYaw); st.rx(q.headPitch)
        p(Shapes.CYL, 0f, -0.04f, 0f, 0.06f, 0.08f, 0.06f, skin)                            // neck
        p(Shapes.BLOB, 0f, 0.14f, 0.01f, 0.115f, 0.14f, 0.125f, skin)
        p(Shapes.BOX, 0f, 0.2f, 0.115f, 0.15f, 0.022f, 0.012f, hair)                         // brows
        for (side in sides) {
            p(Shapes.BALL, side * 0.045f, 0.17f, 0.118f, 0.018f, 0.015f, 0.008f, pupil, Mat.PLAIN, 0.4f)
            p(Shapes.BLOB, side * 0.11f, 0.14f, 0f, 0.025f, 0.04f, 0.03f, skin)              // ears
        }
        p(Shapes.BOX, 0f, 0.115f, 0.13f, 0.03f, 0.05f, 0.03f, skin)                          // nose
        p(Shapes.BLOB, 0f, 0.05f, 0.05f, 0.125f, 0.055f, 0.105f, scarf)                      // scarf over the chin
        p(Shapes.BLOB, 0f, 0.255f, -0.01f, 0.138f, 0.09f, 0.145f, leather)                   // helm
        p(Shapes.CYL, 0f, 0.2f, -0.005f, 0.14f, 0.045f, 0.148f, furDk, Mat.HIDE, 0.05f)       // fur rim
        p(Shapes.BOX, 0f, 0.27f, 0.12f, 0.08f, 0.1f, 0.05f, iron, Mat.METAL, 1f)             // brow plate
        p(Shapes.BOX, 0f, 0.33f, -0.01f, 0.03f, 0.05f, 0.24f, ironDk, Mat.METAL, 0.8f)       // crest
        for (side in sides) {
            st.push(); st.tr(side * 0.12f, 0.31f, 0.0f); st.rz(-side * 40f); st.rx(-35f)
            p(Shapes.CONE, 0f, 0f, 0f, 0.04f, 0.2f, 0.04f, bone, Mat.HIDE, 0.4f)
            st.pop()
        }
        p(Shapes.BLOB, 0f, 0.15f, -0.1f, 0.11f, 0.11f, 0.06f, hair)                          // hair at the back
        st.pop()
        // Shoulder guards: an iron cop over a leather one
        for (side in sides) {
            p(Shapes.BLOB, side * 0.32f, 0.61f, 0f, 0.1f, 0.065f, 0.11f, iron, Mat.METAL, 1f)
            p(Shapes.BLOB, side * 0.34f, 0.55f, 0f, 0.095f, 0.05f, 0.105f, leather)
        }
        // Right arm and the sword
        st.push(); st.tr(-0.32f, 0.56f, 0f)
        st.ry(q.armRYaw); st.rx(q.armRPitch)
        arm()
        st.push(); st.tr(0f, -0.24f, 0f)
        st.rx(-q.elbowR)
        forearm()
        st.push(); st.tr(0f, -0.22f, 0f); st.rx(q.wristR); st.ry(q.wristRoll)
        p(Shapes.BLOB, 0f, 0f, 0f, 0.058f, 0.06f, 0.062f, leatherDk)                       // glove
        if (h.drawn || h.state == HState.SWING) {
            if (type == Gear.LONG_SWORD) sword(true) else kitRight(type, h.k, bladeActive)
        } else if (h.state == HState.CARVE) {
            p(Shapes.BOX, 0f, -0.14f, 0f, 0.02f, 0.2f, 0.04f, iron, Mat.METAL, 1.2f)
        }
        st.pop(); st.pop(); st.pop()
        // Left arm: on the grip when two-handed, otherwise free (holding the potion when drinking)
        st.push(); st.tr(0.32f, 0.56f, 0f)
        st.ry(q.armLYaw); st.rx(q.armLPitch)
        arm()
        st.push(); st.tr(0f, -0.24f, 0f)
        st.rx(-q.elbowL)
        forearm()
        p(Shapes.BLOB, 0f, -0.24f, 0f, 0.058f, 0.06f, 0.062f, leatherDk)
        if (type != Gear.LONG_SWORD) kitLeft(type, h.k, h.drawn, bowDraw(h, type))
        if (h.state == HState.DRINK && h.t < 1.0f) {
            p(Shapes.CYL, 0f, -0.42f, 0.06f, 0.05f, 0.16f, 0.05f, glass, Mat.PLAIN, 0.8f)
            val a = er; val b = eg; val c = eb
            er += 0.15f; eg += 0.5f; eb += 0.2f
            p(Shapes.CYL, 0f, -0.4f, 0.06f, 0.042f, 0.1f, 0.042f, potionC, Mat.PLAIN, 0.2f)
            er = a; eg = b; eb = c
        }
        st.pop(); st.pop()
        st.pop()
    }

    /** How far back the bowstring is drawn (0 slack → 1 full). */
    private fun bowDraw(h: Hunter, type: Int): Float {
        if (type != Gear.BOW) return 0f
        return when (h.state) {
            HState.CHARGE -> min(1f, h.t / 0.25f)
            HState.SWING -> {
                val mv = Arms.BOWK.moves.getOrNull(h.swing) ?: return 0f
                when (mv.anim) {
                    Arms.A_SHOOT -> max(0f, 1f - h.t / 0.06f)
                    Arms.A_POWER -> if (h.t < mv.hits[0]) min(1f, h.t / (mv.hits[0] * 0.8f)) else 0f
                    else -> 0f
                }
            }
            else -> 0f
        }
    }

    /** An upper arm: a rounded sleeve from the shoulder to the elbow. */
    private fun arm() {
        p(Shapes.BALL, 0f, 0f, 0f, 0.08f, 0.08f, 0.08f, padding)
        p(Shapes.CYL, 0f, -0.24f, 0f, 0.064f, 0.24f, 0.068f, padding)
        p(Shapes.CYL, 0f, -0.1f, 0f, 0.07f, 0.03f, 0.074f, leatherDk)
        p(Shapes.BALL, 0f, -0.24f, 0f, 0.06f, 0.06f, 0.06f, leather)
    }

    /** A forearm in a strapped leather bracer, down to the wrist. */
    private fun forearm() {
        p(Shapes.CYL, 0f, -0.22f, 0f, 0.056f, 0.22f, 0.06f, leather)
        p(Shapes.BOX, 0f, -0.12f, 0.03f, 0.1f, 0.17f, 0.08f, leatherLt)
        for (k in 0..1) p(Shapes.CYL, 0f, -0.07f - k * 0.1f, 0f, 0.064f, 0.022f, 0.068f, leatherDk)
    }

    /** The weapon's own colours: its blade (and the bright edge, a little lighter), its fittings, a glow for its element. */
    private var weaponId = ""
    internal var weaponPulse = 0f
    internal var elemGlow = 0f; internal var elemR = 0f; internal var elemG = 0f; internal var elemB = 0f
    private fun setWeapon(w: WeaponDef) {
        if (w.id == weaponId) return
        weaponId = w.id
        val lin = rgb(w.blade); val tr = rgb(w.trim)
        for (i in 0..2) { bladeC[i] = lin[i]; hamon[i] = lin[i] * 0.45f + 0.55f }
        trimC[0] = tr[0]; trimC[1] = tr[1]; trimC[2] = tr[2]
        elemGlow = if (w.element == Gear.NONE) 0f else 0.18f
        when (w.element) { Gear.FIRE -> { elemR = 1f; elemG = 0.4f; elemB = 0.1f }; Gear.THUNDER -> { elemR = 0.6f; elemG = 0.75f; elemB = 1f }; Gear.ICE -> { elemR = 0.5f; elemG = 0.8f; elemB = 1f } }
    }

    /** The long sword: a gently curved blade with a bright tempered edge, round guard, wrapped grip. */
    private fun sword(capture: Boolean) {
        val brass = trimC
        p(Shapes.BOX, 0f, 0.13f, 0f, 0.045f, 0.035f, 0.045f, brass, Mat.METAL, 1f)          // pommel cap
        p(Shapes.BOX, 0f, -0.04f, 0f, 0.04f, 0.32f, 0.04f, gripC)                            // grip
        for (k in 0 until 5) p(Shapes.BOX, 0f, 0.09f - k * 0.065f, 0f, 0.046f, 0.022f, 0.046f, gripLt, Mat.HIDE, 0.3f)
        p(Shapes.CYL, 0f, -0.215f, 0f, 0.085f, 0.02f, 0.085f, brass, Mat.METAL, 1.1f)         // round guard
        p(Shapes.BOX, 0f, -0.24f, 0f, 0.035f, 0.04f, 0.05f, brass, Mat.METAL, 1.1f)          // collar
        // The blade in three lengths, each turned a touch more: a slight curve
        st.push(); st.tr(0f, -0.26f, 0f)
        for (seg in 0 until 3) {
            p(Shapes.BOX, 0f, -0.26f, 0f, 0.022f, 0.52f, 0.06f, bladeC, Mat.METAL, 1.8f)
            if (elemGlow > 0f) {
                // The edge glows faintly with the weapon's element
                val a = er; val b = eg; val c = eb
                val k = elemGlow * (0.8f + 0.2f * sin(seg * 1.7f + weaponPulse))
                er += elemR * k; eg += elemG * k; eb += elemB * k
                p(Shapes.BOX, 0f, -0.26f, 0.027f, 0.024f, 0.52f, 0.012f, hamon, Mat.METAL, 2.2f)
                er = a; eg = b; eb = c
            } else p(Shapes.BOX, 0f, -0.26f, 0.027f, 0.024f, 0.52f, 0.012f, hamon, Mat.METAL, 2.2f)
            st.tr(0f, -0.52f, 0f); st.rx(-3.2f)
        }
        st.rx(30f)
        p(Shapes.BOX, 0f, -0.05f, 0.005f, 0.02f, 0.12f, 0.045f, bladeC, Mat.METAL, 1.8f)    // tip
        if (capture) {
            st.point(0f, -0.08f, 0f, blade, 3)
        }
        st.pop()
        if (capture) st.point(0f, -0.3f, 0f, blade, 0)
    }

    // ------------------------------------------------------------------ Vorrun

    /** A vein: a thin dark line on the pale, glowing blue-white when lightning runs through the body. */
    private fun vein(x: Float, y: Float, z: Float, len: Float, ry: Float, rx: Float, rz: Float, k: Float) {
        if (k <= 0.05f && !fine) return
        if (k > 0.05f) {
            st.push(); st.tr(x, y, z); st.ry(ry); st.rx(rx); st.rz(rz)
            glow(Shapes.BOX, 0f, 0f, 0f, 0.05f, 0.05f, len, 0.55f * k, 0.85f * k, 1.4f * k)
            st.pop()
        } else pr(Shapes.BOX, x, y, z, ry, rx, rz, 0.05f, 0.05f, len, veinC, Mat.HIDE, 0.3f)
    }

    /** The monster of this hunt (parts of it between the camera and the hunter see-through). */
    fun drawBoss(s: Sink, g: Hunt) {
        sink = s
        alpha = 1f
        fade = g.mode == Hunt.MODE_HUNT
        fadeScale = g.rig.spec.scale
        fx0 = g.camX; fy0 = g.camY; fz0 = g.camZ
        fdx = g.hunter.x - fx0; fdy = 1.2f - fy0; fdz = g.hunter.z - fz0
        fLen2 = (fdx * fdx + fdy * fdy + fdz * fdz).coerceAtLeast(0.01f)
        // Hurt: a flush of red; its element glowing through it
        val m = g.mon
        val ch = g.species.glow(m); val gc = g.species.glowColor
        er = m.hurtFlash * 0.45f + 0.06f * ch * gc[0]; eg = m.hurtFlash * 0.1f + 0.06f * ch * gc[1]; eb = m.hurtFlash * 0.1f + 0.06f * ch * gc[2]
        when (g.species.id) {
            Species.KAELOS -> drawKaelos(g)
            Species.RUKKA -> drawRukka(g)
            Species.BRAMOK -> drawBramok(g)
            Species.URSAK -> drawUrsak(g)
            else -> drawVorrun(g)
        }
        er = 0f; eg = 0f; eb = 0f
        fade = false
    }

    private fun drawVorrun(g: Hunt) {
        val m = g.mon
        val rig = g.rig
        val wp = g.pose
        val f = rig.f
        val time = g.time
        val dead = m.state == WState.DEAD
        val ch = g.species.glow(m)
        // Hurt: a flush of red. Charged: a cold blue-white light through the pale pale
        er = m.hurtFlash * 0.45f + 0.08f * ch; eg = m.hurtFlash * 0.1f + 0.12f * ch; eb = m.hurtFlash * 0.1f + 0.22f * ch
        val R = WyvernRig
        // ---- hips and belly: smooth, soft, folds of loose pale
        st.load(f, R.PELVIS * 16)
        p(Shapes.BLOB, 0f, 0.05f, 0.2f, 1.42f, 1.45f, 1.78f, pale, Mat.EARTH, 0.55f)
        p(Shapes.BLOB, 0f, 0.05f, 1.3f, 1.32f, 1.36f, 1.3f, pale, Mat.EARTH, 0.55f)
        p(Shapes.BLOB, 0f, -0.55f, 0.7f, 1.22f, 0.98f, 1.55f, paleLt, Mat.HIDE, 0.5f)           // the soft belly, sagging
        for (sd in sides) p(Shapes.BLOB, sd * 0.95f, -0.25f, 0.4f, 0.55f, 0.75f, 1.05f, paleLt, Mat.HIDE, 0.45f) // loose flanks
        for (k in 0 until 5) p(Shapes.BLOB, 0f, -0.15f + (k % 2) * 0.05f, -0.4f + k * 0.45f, 1.46f, 1.22f - k * 0.02f, 0.07f, fold, Mat.HIDE, 0.4f)
        for (k in 0 until 4) p(Shapes.BLOB, 0f, 1.1f - k * 0.04f, 0.8f - k * 0.5f, 0.22f, 0.16f, 0.28f, paleDk, Mat.HIDE, 0.5f) // rubbery bumps down the back
        vein(0.95f, 0.35f, 0.4f, 0.9f, 20f, 10f, 0f, ch); vein(-0.9f, 0.2f, 0.9f, 0.8f, -25f, -12f, 0f, ch)
        // Rubbery warts scattered over the back and flanks
        if (fine) for (k in 0 until 12) {
            val a = (k * 137.5f) * PI.toFloat() / 180f; val u = (k % 4) / 3f
            val x = sin(a) * 1.25f; val y = 0.55f + cos(a) * 0.55f; val z = -0.6f + u * 2.2f
            p(Shapes.BALL, x, y, z, 0.13f - (k % 3) * 0.025f, 0.08f, 0.13f - (k % 3) * 0.025f, if (k % 2 == 0) paleDk else fold, Mat.HIDE, 0.5f)
        }
        // ---- chest: narrower than the hips, hunched
        st.load(f, R.CHEST * 16)
        p(Shapes.BLOB, 0f, -0.02f, 0f, 1.1f, 1.22f, 1.35f, pale, Mat.EARTH, 0.55f)
        p(Shapes.BLOB, 0f, -0.45f, 0.35f, 0.9f, 0.8f, 1.1f, paleLt, Mat.HIDE, 0.5f)
        for (k in 0 until 4) p(Shapes.BLOB, 0f, -0.12f, -0.45f + k * 0.36f, 1.11f, 1.02f, 0.07f, fold, Mat.HIDE, 0.4f)
        for (sd in sides) p(Shapes.BLOB, sd * 0.75f, 0.4f, 0.35f, 0.5f, 0.48f, 0.62f, paleDk, Mat.EARTH, 0.5f)
        for (k in 0 until 3) p(Shapes.BLOB, 0f, 1.0f, 0.6f - k * 0.45f, 0.2f, 0.14f, 0.26f, paleDk, Mat.HIDE, 0.5f)
        // Veins branching across the chest and flanks
        for (k in 0 until 5) vein(((k * 37) % 9 - 4) * 0.14f, -0.32f + (k % 3) * 0.28f, 1.15f, 0.5f, (k * 53 % 40) - 20f, 0f, k * 47f, ch)
        for (sd in sides) for (k in 0 until 3) vein(sd * 1.04f, -0.2f + k * 0.3f, 0.45f - k * 0.4f, 0.62f, sd * 90f, 0f, 30f + k * 50f, ch)
        // ---- neck: long, loose-skinned, ringed with folds
        val nl = rig.neckLen
        for (i in 0 until R.NECK_N) {
            st.load(f, (R.NECK0 + i) * 16)
            val r = 0.86f - i * 0.085f
            val r2 = 0.86f - (i + 1) * 0.085f
            tube(r, r2, nl, pale)
            p(Shapes.BLOB, 0f, -r * 0.4f, nl * 0.5f, r * 0.74f, r * 0.56f, nl * 0.68f, paleLt, Mat.HIDE, 0.5f)
            val rings = (1 + (nl / rig.spec.neckLen).toInt()).coerceAtMost(4)
            for (k in 0 until rings) { val u = (k + 0.5f) / rings; p(Shapes.BLOB, 0f, 0f, nl * u, r * 1.08f - u * 0.04f, r * 1.04f, 0.05f, fold, Mat.HIDE, 0.4f) }
            vein(r * 0.7f, r * 0.3f, nl * 0.5f, nl * 0.4f, 0f, 0f, 30f, ch)
            // Loose skin hanging under the neck, pulled taut when it stretches
            p(Shapes.BLOB, 0f, -r * (0.85f - 0.25f * wp.stretch), nl * 0.5f, r * 0.45f, r * (0.42f - 0.2f * wp.stretch), nl * 0.55f, paleLt, Mat.HIDE, 0.55f)
        }
        // ---- head: eyeless, wrinkled, a wide mouth full of teeth
        st.load(f, R.HEAD * 16)
        st.sc(1.28f, 1.28f, 1.28f)
        head(m, wp, ch, dead)
        // ---- jaw
        st.load(f, R.JAW * 16)
        st.sc(1.28f, 1.28f, 1.28f)
        p(Shapes.BLOB, 0f, -0.1f, 0.55f, 0.5f, 0.22f, 0.72f, paleDk, Mat.EARTH, 0.5f)
        p(Shapes.BLOB, 0f, -0.16f, 0.5f, 0.42f, 0.14f, 0.64f, paleLt, Mat.HIDE, 0.5f)
        p(Shapes.BOX, 0f, 0.04f, 0.56f, 0.56f, 0.05f, 0.96f, mouthC, Mat.PLAIN, 0f)
        p(Shapes.BOX, 0f, 0.06f, 0.52f, 0.54f, 0.06f, 0.9f, gum, Mat.HIDE, 0.6f)
        p(Shapes.BOX, 0f, 0.09f, 0.5f, 0.26f, 0.05f, 0.65f, tongue, Mat.HIDE, 0.7f)
        for (sd in sides) for (k in 0 until 9) {
            val z = 0.12f + k * 0.11f
            pr(Shapes.CONE, sd * (0.36f - (k * k) * 0.003f), 0.05f, z, 0f, 0f, 0f, 0.03f, 0.1f + (if (k >= 7) 0.05f else 0f), 0.03f, tooth, Mat.HIDE, 0.9f)
        }
        for (k in 0 until 3) p(Shapes.BLOB, 0f, -0.18f, 0.2f + k * 0.28f, 0.46f - k * 0.05f, 0.08f, 0.04f, fold, Mat.HIDE, 0.4f) // folds under the chin
        // ---- tail: thick and soft, ending blunt
        val tailN = if (m.tailCut) g.species.tailCutAt else R.TAIL_N
        for (i in 0 until tailN) {
            st.load(f, (R.TAIL0 + i) * 16)
            tailSegment(i, ch)
        }
        if (m.tailCut) {
            st.load(f, (R.TAIL0 + tailN) * 16)
            p(Shapes.BLOB, 0f, 0f, 0f, rig.spec.tailR[tailN] * 1.05f, rig.spec.tailR[tailN] * 0.95f, 0.06f, flesh, Mat.HIDE, 0.6f)
        }
        // ---- legs
        for (b in intArrayOf(R.LEG_L, R.LEG_R)) leg(f, b)
        // ---- wings
        for (side in 0..1) wing(g, side, m.wingTorn[side], ch)
    }

    private fun head(m: Monster, wp: WPose, ch: Float, dead: Boolean) {
        // A smooth, blind, blunt skull: no eyes, no horns; the pale wrinkled where eyes would be; nostril pits
        p(Shapes.BLOB, 0f, 0.14f, 0.42f, 0.58f, 0.52f, 0.8f, pale, Mat.EARTH, 0.6f)
        p(Shapes.BLOB, 0f, 0.04f, 1.0f, 0.52f, 0.44f, 0.6f, pale, Mat.EARTH, 0.6f)
        p(Shapes.BLOB, 0f, 0.3f, 0.75f, 0.4f, 0.2f, 0.5f, paleLt, Mat.EARTH, 0.6f)
        for (k in 0 until 4) p(Shapes.BLOB, 0f, 0.28f + k * 0.02f, 0.45f + k * 0.14f, 0.5f - k * 0.04f, 0.32f, 0.035f, fold, Mat.HIDE, 0.45f)
        if (fine) for (k in 0 until 5) p(Shapes.BALL, ((k * 3) % 5 - 2) * 0.09f, 0.5f - (k % 2) * 0.04f, 0.2f + k * 0.13f, 0.06f, 0.035f, 0.07f, paleDk, Mat.HIDE, 0.5f) // bumps on the crown
        for (sd in sides) p(Shapes.BLOB, sd * 0.36f, -0.1f, 1.0f, 0.12f, 0.1f, 0.5f, paleDk, Mat.HIDE, 0.6f)            // thick rubbery lips
        for (sd in sides) {
            p(Shapes.BLOB, sd * 0.42f, 0.04f, 0.55f, 0.18f, 0.25f, 0.42f, paleDk, Mat.EARTH, 0.5f)       // cheek pouch
            for (k in 0 until 3) pr(Shapes.BOX, sd * 0.45f, 0.22f - k * 0.08f, 0.75f, sd * 8f, 0f, sd * (10f + k * 8f), 0.02f, 0.025f, 0.28f, fold, Mat.HIDE, 0.4f)
            p(Shapes.BALL, sd * 0.12f, 0.02f, 1.58f, 0.035f, 0.025f, 0.03f, paleDk, Mat.HIDE, 0.3f)        // nostril slit (no eyes at all)
            vein(sd * 0.32f, 0.36f, 0.45f, 0.42f, sd * 15f, -10f, 0f, ch)
        }
        // The upper lip, round at the front, and its teeth: two rows ringing the mouth
        p(Shapes.BLOB, 0f, -0.14f, 0.9f, 0.5f, 0.13f, 0.72f, gum, Mat.HIDE, 0.6f)
        for (sd in sides) for (k in 0 until 10) {
            val z = 0.35f + k * 0.11f
            val x = sd * (0.44f - (k * k) * 0.0035f)
            pr(Shapes.CONE, x, -0.22f, z, 0f, 180f, 0f, 0.03f, 0.12f + (if (k >= 8) 0.05f else 0f), 0.03f, tooth, Mat.HIDE, 0.9f)
            if (fine && k % 2 == 0) pr(Shapes.CONE, x * 0.78f, -0.2f, z + 0.05f, 0f, 180f, 0f, 0.025f, 0.08f, 0.025f, tooth, Mat.HIDE, 0.9f)
        }
        if (m.headBroken) {
            // Torn open across the brow
            p(Shapes.BOX, 0.12f, 0.5f, 0.6f, 0.06f, 0.04f, 0.5f, flesh, Mat.HIDE, 0.7f); p(Shapes.BOX, -0.18f, 0.42f, 0.9f, 0.05f, 0.04f, 0.4f, flesh, Mat.HIDE, 0.7f)
            p(Shapes.BOX, 0f, 0.46f, 0.3f, 0.3f, 0.04f, 0.06f, flesh, Mat.HIDE, 0.7f)
        }
        // Lightning in its throat: when it's about to spit, or always a little when supercharged
        val spitting = m.state == WState.MOVE && (m.move == Vorrun.BOLT || m.move == Vorrun.BOLT3 || m.move == Vorrun.HOP_BOLT || m.move == Vorrun.SHOCK)
        val throat = max(ch * 0.6f, wp.jaw * (if (spitting) 1.3f else 0.15f))
        if (throat > 0.05f && !dead) glow(Shapes.BALL, 0f, -0.12f, 0.85f, 0.26f, 0.13f, 0.45f, 0.8f * throat, 1.2f * throat, 1.9f * throat)
    }

    private fun tailSegment(i: Int, ch: Float) {
        val R = WyvernRig; val sp = Species.VORRUN_RIG
        val len = sp.tailLen[i]; val r = sp.tailR[i] * 1.12f
        val r2 = (if (i + 1 < R.TAIL_N) sp.tailR[i + 1] else sp.tailR[i]) * 1.12f
        tube(r, r2, len, pale)
        p(Shapes.BLOB, 0f, -r * 0.4f, len * 0.5f, r * 0.8f, r * 0.56f, len * 0.62f, paleLt, Mat.HIDE, 0.5f)
        if (i % 2 == 0) p(Shapes.BLOB, 0f, 0f, len * 0.5f, r * 1.05f, r * 1.01f, 0.04f, fold, Mat.HIDE, 0.4f)
        if (i % 3 == 1) vein(r * 0.6f, r * 0.5f, len * 0.5f, len * 0.4f, 0f, 0f, 40f, ch)
        if (i == R.TAIL_N - 1) {
            // The end: blunt and swollen, a ridged pad on its tip
            p(Shapes.BLOB, 0f, 0f, len * 0.95f, r * 1.5f, r * 1.3f, r * 1.4f, pale, Mat.EARTH, 0.6f)
            p(Shapes.CYL, 0f, 0f, len * 0.95f + r * 1.25f, r * 1.1f, 0.12f, r * 1.1f, paleDk, Mat.HIDE, 0.5f)
            for (k in 0 until 3) p(Shapes.BLOB, 0f, 0f, len * 0.95f + r * 1.32f, r * (0.95f - k * 0.28f), r * (0.95f - k * 0.28f), 0.04f, if (k % 2 == 0) fold else mouthC, Mat.HIDE, 0.5f)
        }
    }

    /** One bone's length of a smooth body: a tapered tube along +z with a ball at its joint, so bones join seamlessly. */
    internal fun tube(r0: Float, r1: Float, len: Float, c: FloatArray) {
        p(Shapes.BLOB, 0f, 0f, 0f, r0 * 1.06f, r0, r0 * 1.0f, c, Mat.EARTH, 0.55f)
        val steps = 3
        for (k in 0 until steps) {
            val u0 = k.toFloat() / steps; val r = r0 + (r1 - r0) * (u0 + 0.5f / steps)
            st.push(); st.tr(0f, 0f, len * u0); st.rx(90f); st.sc(r * 1.06f, len / steps * 1.02f, r)
            put(Shapes.CYL, c, Mat.EARTH, 0.55f, r * 2f, len / steps, r * 2f)
            st.pop()
        }
    }

    private fun leg(f: FloatArray, b: Int) {
        st.load(f, b * 16)
        p(Shapes.BLOB, 0f, -0.42f, 0.05f, 0.74f, 0.78f, 0.82f, pale, Mat.EARTH, 0.55f)
        p(Shapes.BLOB, 0f, -0.68f, 0.24f, 0.48f, 0.42f, 0.44f, paleDk, Mat.EARTH, 0.5f)
        for (k in 0 until 3) p(Shapes.BLOB, 0f, -0.18f - k * 0.26f, 0.08f, 0.76f, 0.05f, 0.82f, fold, Mat.HIDE, 0.4f)
        st.load(f, (b + 1) * 16)
        p(Shapes.BLOB, 0f, -0.45f, 0f, 0.5f, 0.6f, 0.52f, pale, Mat.EARTH, 0.55f)
        for (k in 0 until 3) p(Shapes.BLOB, 0f, -0.2f - k * 0.22f, 0f, 0.51f, 0.045f, 0.53f, fold, Mat.HIDE, 0.4f)
        st.load(f, (b + 2) * 16)
        p(Shapes.BLOB, 0f, -0.26f, 0f, 0.36f, 0.34f, 0.38f, paleDk, Mat.EARTH, 0.5f)
        st.load(f, (b + 3) * 16)
        p(Shapes.BLOB, 0f, -0.08f, 0.15f, 0.45f, 0.17f, 0.42f, paleDk, Mat.EARTH, 0.5f)
        for (k in -1..1) {
            st.push(); st.ry(k * 22f)
            p(Shapes.BLOB, 0f, -0.1f, 0.55f, 0.16f, 0.15f, 0.48f, pale, Mat.EARTH, 0.55f)
            pr(Shapes.CONE, 0f, -0.1f, 0.98f, 0f, 105f, 0f, 0.08f, 0.38f, 0.08f, claw, Mat.HIDE, 0.7f)
            st.pop()
        }
    }

    private fun wing(g: Hunt, side: Int, torn: Boolean, ch: Float) {
        val R = WyvernRig
        val f = g.rig.f
        val base = if (side == 0) R.WING_L else R.WING_R
        // Bones under pale pale, a stubby thumb claw, three long fingers
        st.load(f, base * 16)
        val sp = g.rig.spec
        p(Shapes.BLOB, sp.arm * 0.5f, 0f, 0f, sp.arm * 0.58f, 0.38f, 0.42f, pale, Mat.EARTH, 0.55f)
        st.load(f, (base + 1) * 16)
        p(Shapes.BLOB, sp.fore * 0.5f, 0f, 0f, sp.fore * 0.55f, 0.27f, 0.29f, pale, Mat.EARTH, 0.55f)
        st.load(f, (base + 2) * 16)
        p(Shapes.BLOB, 0f, 0f, 0f, 0.3f, 0.26f, 0.3f, paleDk, Mat.EARTH, 0.5f)
        pr(Shapes.CONE, 0.05f, 0f, 0.15f, 0f, 75f, 0f, 0.09f, 0.4f, 0.09f, claw, Mat.HIDE, 0.7f)
        for (k in 0 until 3) {
            st.load(f, (base + 3 + k) * 16)
            val L = sp.finger[k]
            pr(Shapes.BOX, L * 0.5f, 0f, 0f, 0f, 0f, 0f, L, 0.11f - k * 0.02f, 0.11f - k * 0.02f, paleDk, Mat.EARTH, 0.5f)
            p(Shapes.BALL, L * 0.33f, 0f, 0f, 0.1f, 0.1f, 0.1f, paleDk, Mat.EARTH, 0.5f)
        }
        // Thin pale membranes, the veins dark through them (torn: ragged)
        val w = g.rig.wingPts
        val o = side * 8 * 3
        fun px(i: Int) = w[o + i * 3]
        fun py(i: Int) = w[o + i * 3 + 1]
        fun pz(i: Int) = w[o + i * 3 + 2]
        val S = 0; val E = 1; val W = 2; val T0 = 3; val T1 = 4; val T2 = 5; val F = 6; val H = 7
        if (!torn) tri(px(W), py(W), pz(W), px(T0), py(T0), pz(T0), px(T1), py(T1), pz(T1), membrane)
        else {
            val mx = (px(T0) + px(T1)) / 2; val my = (py(T0) + py(T1)) / 2; val mz = (pz(T0) + pz(T1)) / 2
            val cx = px(W) + (mx - px(W)) * 0.55f; val cy = py(W) + (my - py(W)) * 0.55f; val cz = pz(W) + (mz - pz(W)) * 0.55f
            tri(px(W), py(W), pz(W), px(T0), py(T0), pz(T0), cx, cy, cz, membrane)
            tri(px(W), py(W), pz(W), cx, cy, cz, px(T1), py(T1), pz(T1), membraneDk)
        }
        tri(px(W), py(W), pz(W), px(T1), py(T1), pz(T1), px(T2), py(T2), pz(T2), membraneDk)
        tri(px(W), py(W), pz(W), px(T2), py(T2), pz(T2), px(E), py(E), pz(E), membrane)
        tri(px(E), py(E), pz(E), px(T2), py(T2), pz(T2), px(F), py(F), pz(F), if (torn) membraneDk else membrane)
        tri(px(S), py(S), pz(S), px(E), py(E), pz(E), px(F), py(F), pz(F), membraneDk)
        tri(px(S), py(S), pz(S), px(F), py(F), pz(F), px(H), py(H), pz(H), membraneDk)
        tri(px(S), py(S), pz(S), px(W), py(W), pz(W), px(E), py(E), pz(E), membrane)
        for ((a, b) in arrayOf(T0 to T1, T1 to T2, T2 to F)) {
            val mx = (px(a) + px(b)) * 0.5f; val my = (py(a) + py(b)) * 0.5f; val mz = (pz(a) + pz(b)) * 0.5f
            val sx = if (b == F) px(E) else px(W); val sy = if (b == F) py(E) else py(W); val sz = if (b == F) pz(E) else pz(W)
            val dx = mx - sx; val dy = my - sy; val dz = mz - sz
            val l = sqrt(dx * dx + dy * dy + dz * dz)
            if (l < 0.2f) continue
            st.reset()
            st.tr((sx + mx) / 2, (sy + my) / 2, (sz + mz) / 2)
            st.ry(deg(atan2(dx, dz))); st.rx(-deg(atan2(dy, sqrt(dx * dx + dz * dz))))
            val k = ch * (0.8f + 0.2f * sin(g.time * 13f + side * 2f))
            if (k > 0.05f) glow(Shapes.BOX, 0f, 0f, 0f, 0.05f, 0.05f, l * 0.85f, 0.5f * k, 0.8f * k, 1.4f * k)
            else p(Shapes.BOX, 0f, 0f, 0f, 0.05f, 0.05f, l * 0.85f, veinC, Mat.HIDE, 0.3f)
        }
    }

    // ------------------------------------------------------------------ the severed tail, the lightning

    /** The severed tail, lying where it fell (twitching for a few seconds). */
    fun drawTail(s: Sink, g: Hunt) {
        sink = s
        val tp = g.tail ?: return
        val R = WyvernRig
        val sp = g.rig.spec
        val from = g.species.tailCutAt
        er = 0f; eg = 0f; eb = 0f; alpha = 1f
        st.reset()
        st.tr(tp.x, 0.34f, tp.z); st.ry(deg(tp.yaw))
        st.rz(-25f)
        st.sc(sp.scale, sp.scale, sp.scale)
        val wig = if (tp.t < 4f) (1f - tp.t / 4f) else 0f
        p(Shapes.BLOB, 0f, 0f, 0f, sp.tailR[from] * 1.15f, sp.tailR[from] * 1.05f, 0.06f, flesh, Mat.HIDE, 0.6f)
        for (i in from until R.TAIL_N) {
            tailPiece(g, i)
            st.tr(0f, 0f, sp.tailLen[i])
            st.ry(sin(g.time * 9f + i) * 14f * wig + 6f)
            st.rx(-2f)
        }
    }

    /** One joint of the monster's tail (for the severed tail). */
    private fun tailPiece(g: Hunt, i: Int) {
        when (g.species.id) {
            Species.KAELOS -> kaelosTail(g.rig.spec, i)
            Species.RUKKA -> rukkaTail(g.rig.spec, i)
            Species.BRAMOK -> bramokTail(g.rig.spec, i)
            else -> tailSegment(i, 0f)
        }
    }

    private val boltRnd = java.util.Random()

    /** What monsters spit and throw (lightning and ice rolling over the stones, fireballs, mud) and burning ground. */
    fun drawStorm(s: Sink, g: Hunt) {
        sink = s
        alpha = 1f
        val t = g.time
        for (o in g.shots) {
            er = 0f; eg = 0f; eb = 0f
            when (o.kind) {
                Shot.ORB, Shot.ICE -> {
                    val ice = o.kind == Shot.ICE
                    // A streak along the ground behind it: it runs straight, it doesn't follow you
                    val v = sqrt(o.vx * o.vx + o.vz * o.vz).coerceAtLeast(0.1f)
                    for (k in 1..4) {
                        val back = k * 0.55f
                        st.reset(); st.tr(o.x - o.vx / v * back, 0.06f, o.z - o.vz / v * back)
                        alpha = 0.32f * (1f - k / 5f)
                        if (ice) glow(Shapes.DISC, 0f, 0f, 0f, 0.6f - k * 0.08f, 1f, 0.6f - k * 0.08f, 0.6f, 0.85f, 1.2f)
                        else glow(Shapes.DISC, 0f, 0f, 0f, 0.55f - k * 0.08f, 1f, 0.55f - k * 0.08f, 0.4f, 0.7f, 1.5f)
                    }
                    alpha = 1f
                    st.reset(); st.tr(o.x, o.y, o.z)
                    if (ice) {
                        // A tumbling ball of ice, frost smoking off it
                        st.ry(t * 300f); st.rx(t * 410f)
                        p(Shapes.BLOB, 0f, 0f, 0f, 0.55f, 0.5f, 0.55f, iceC, Mat.METAL, 1.5f)
                        for (k in 0 until 5) pr(Shapes.CONE, 0f, 0f, 0f, k * 72f, 40f + k * 25f, 0f, 0.12f, 0.75f, 0.12f, iceLt, Mat.METAL, 1.6f)
                    } else {
                        glow(Shapes.BALL, 0f, 0f, 0f, 0.32f, 0.32f, 0.32f, 1.6f, 1.9f, 2.4f)
                        alpha = 0.5f
                        val pulse = 1f + 0.18f * sin(t * 47f + o.x)
                        glow(Shapes.BALL, 0f, 0f, 0f, 0.7f * pulse, 0.7f * pulse, 0.7f * pulse, 0.45f, 0.75f, 1.6f)
                        alpha = 1f
                        // Arcs flickering round it
                        boltRnd.setSeed((t * 30f).toLong() * 31 + (o.x * 7f).toLong())
                        for (k in 0 until 4) {
                            st.push(); st.ry(boltRnd.nextFloat() * 360f); st.rx(boltRnd.nextFloat() * 360f)
                            glow(Shapes.BOX, 0f, 0f, 0.55f, 0.03f, 0.03f, 0.6f + boltRnd.nextFloat() * 0.4f, 1.0f, 1.3f, 1.9f)
                            st.pop()
                        }
                    }
                }
                Shot.FIRE -> {
                    // A ball of flame with a bright core, flickering
                    st.reset(); st.tr(o.x, o.y, o.z)
                    val f = 1f + 0.15f * sin(t * 39f + o.z)
                    glow(Shapes.BALL, 0f, 0f, 0f, 0.38f * f, 0.38f * f, 0.38f * f, 2.2f, 1.6f, 0.6f)
                    alpha = 0.55f
                    glow(Shapes.BALL, 0f, 0f, 0f, 0.75f * f, 0.7f * f, 0.75f * f, 1.8f, 0.7f, 0.15f)
                    alpha = 1f
                }
                else -> {
                    // A clod of mud and stone
                    st.reset(); st.tr(o.x, o.y, o.z); st.ry(t * 200f)
                    p(Shapes.BLOB, 0f, 0f, 0f, 0.6f, 0.5f, 0.55f, mudC, Mat.EARTH, 0.2f)
                    p(Shapes.BLOB, 0.25f, 0.2f, 0f, 0.3f, 0.25f, 0.3f, mudDk, Mat.EARTH, 0.2f)
                }
            }
        }
        for (pa in g.patches) {
            st.reset(); st.tr(pa.x, 0.03f, pa.z)
            val left = (1f - pa.t / pa.life).coerceIn(0f, 1f)
            er = 0f; eg = 0f; eb = 0f
            alpha = 0.5f * left + 0.15f
            p(Shapes.DISC, 0f, 0f, 0f, pa.r, 1f, pa.r, rgb(0x16120F), Mat.PLAIN, 0f)
            alpha = 0.45f * left * (0.7f + 0.3f * sin(t * 23f + pa.x))
            if (pa.kind == Shot.FIRE) glow(Shapes.DISC, 0f, 0.01f, 0f, pa.r * 0.8f, 1f, pa.r * 0.8f, 1.6f, 0.6f, 0.1f)
            else glow(Shapes.DISC, 0f, 0.01f, 0f, pa.r * 0.8f, 1f, pa.r * 0.8f, 0.5f, 0.8f, 1.2f)
            alpha = 1f
        }
    }

    private val iceC = rgb(0xCFEFFF); private val iceLt = rgb(0xF2FBFF); private val mudC = rgb(0x5A4632); private val mudDk = rgb(0x3E3022)

    private val crow = rgb(0x16120F)
    private val ironC = rgb(0x2A2622)

    /** The braziers' and the campfire's burning hearts (flickering), and crows wheeling over the towers in the dusk. */
    fun drawLife(s: Sink, g: Hunt) {
        sink = s
        alpha = 1f; er = 0f; eg = 0f; eb = 0f
        val t = g.time
        for (i in 0..Land.BRAZIERS.size) {
            val camp = i == Land.BRAZIERS.size
            val bx = if (camp) Land.CAMP[0] + 3f else Land.BRAZIERS[i][0]
            val bz = if (camp) Land.CAMP[1] + 1.5f else Land.BRAZIERS[i][1]
            val by = if (camp) 0.25f else 1.62f
            val f = 0.8f + 0.2f * sin(t * 11f + i * 1.7f) * sin(t * 7.3f + i)
            st.reset(); st.tr(bx, by, bz)
            glow(Shapes.BLOB, 0f, 0f, 0f, 0.3f * f, 0.2f * f, 0.3f * f, 1.9f * f, 0.9f * f, 0.25f * f)
            alpha = 0.6f
            glow(Shapes.CONE, 0f, 0.05f, 0f, 0.26f, 0.7f * f, 0.26f, 1.6f, 0.55f, 0.1f)
            alpha = 1f
        }
        for (i in 0 until 9) {
            val a = t * (0.14f + (i % 3) * 0.03f) + i * 0.7f
            val r = 20f + (i * 13) % 26
            val cx = if (i % 2 == 0) 0f else -22f; val cz = if (i % 2 == 0) 46f else 30f
            st.reset(); st.tr(cx + sin(a) * r, 24f + (i * 7) % 12 + sin(t * 0.5f + i) * 2f, cz + cos(a) * r); st.ry(deg(a) + 90f); st.rz(-12f)
            val flap = sin(t * 7f + i * 2f) * 34f
            p(Shapes.BOX, 0f, 0f, 0f, 0.14f, 0.12f, 0.46f, crow, Mat.PLAIN, 0f)
            p(Shapes.CONE, 0f, 0f, 0.26f, 0.05f, 0.12f, 0.05f, ironC, Mat.PLAIN, 0f)
            for (sd in sides) { st.push(); st.rz(sd * flap); p(Shapes.BOX, sd * 0.42f, 0f, 0f, 0.8f, 0.03f, 0.26f, crow, Mat.PLAIN, 0f); st.pop() }
        }
    }
}
