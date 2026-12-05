package com.wildmark.app

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** How the knight is posed this frame (angles in degrees; the shield's place is in the chest's own space). */
class Pose {
    var rootPitch = 0f; var rootRoll = 0f; var lift = 0f
    var lean = 0f; var twist = 0f; var sway = 0f; var headPitch = 0f; var headYaw = 0f
    var legL = 0f; var legR = 0f; var kneeL = 0f; var kneeR = 0f; var kneel = 0f
    var armRYaw = 0f; var armRPitch = 0f; var elbowR = 0f; var wristR = -90f; var wristRoll = 0f
    var hipYaw = 0f
    var shX = 0f; var shY = 0f; var shZ = 0f; var shYaw = 0f; var shPitch = 0f; var shRoll = 0f
    /** Where the left hand reaches instead of the shield's grip (0 = the grip, 1 = up to the visor, drinking). */
    var toFace = 0f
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
        wristRoll = l(wristRoll, o.wristRoll); hipYaw = l(hipYaw, o.hipYaw)
        shX = l(shX, o.shX); shY = l(shY, o.shY); shZ = l(shZ, o.shZ); shYaw = l(shYaw, o.shYaw); shPitch = l(shPitch, o.shPitch); shRoll = l(shRoll, o.shRoll)
        toFace = l(toFace, o.toFace)
    }
    fun copyFrom(o: Pose) { blendToward(o, 1f); rootPitch = o.rootPitch }
    fun reset() {
        rootPitch = 0f; rootRoll = 0f; lift = 0f; lean = 0f; twist = 0f; sway = 0f; headPitch = 0f; headYaw = 0f
        legL = 0f; legR = 0f; kneeL = 5f; kneeR = 5f; kneel = 0f
        armRYaw = -10f; armRPitch = -25f; elbowR = 35f; wristR = -22f; wristRoll = 0f; hipYaw = 0f
        shield(REST); toFace = 0f
    }
    /** The shield's place: x, y, z (from the waist), then yaw, pitch, roll. */
    fun shield(s: FloatArray, k: Float = 1f) {
        shX += (s[0] - shX) * k; shY += (s[1] - shY) * k; shZ += (s[2] - shZ) * k
        shYaw += (s[3] - shYaw) * k; shPitch += (s[4] - shPitch) * k; shRoll += (s[5] - shRoll) * k
    }
    companion object {
        /** Hanging at the left side, face turned outward. */
        val REST = floatArrayOf(0.4f, 0.17f, 0.08f, 80f, 0f, 0f)
        /** Held half-forward, ready (in a fight and while attacking). */
        val READY = floatArrayOf(0.3f, 0.3f, 0.28f, 42f, 4f, 0f)
        /** Up in front of the chest, covering to the eyes. */
        val GUARD = floatArrayOf(0.05f, 0.42f, 0.42f, -6f, 8f, 0f)
        /** Tucked in for a roll. */
        val TUCK = floatArrayOf(0.33f, 0.36f, 0.06f, 86f, 0f, 0f)
        /** Thrown wide when the guard breaks. */
        val WIDE = floatArrayOf(0.56f, 0.38f, -0.06f, 112f, -20f, 10f)
        /** Raised beside the face while drinking. */
        val RAISED = floatArrayOf(0.34f, 0.5f, 0.2f, 62f, 0f, -30f)
    }
}

/**
 * Draws everything that moves: the knight (plate over mail, a crested helm, a cape, a straight sword and a painted
 * heater shield), Kaelos (dark scales with ember cracks, horns, teeth, glowing eyes, veined wings, a spiked tail),
 * the fire, the braziers' flames and the crows. Everything goes to a [Sink], so the phone and the tests draw the same.
 */
class Models {
    private val st = MStack()
    private lateinit var sink: Sink
    private var er = 0f; private var eg = 0f; private var eb = 0f
    private var alpha = 1f
    private val pose = Pose()
    private val shown = Pose()
    private var poseInit = false
    private val v3 = FloatArray(3); private val w3 = FloatArray(3)
    private val triM = FloatArray(16)
    private var lastState = HState.IDLE
    private var sinceRoll = 9f
    /** Where the blade's base and tip are this frame (for the sword trail). */
    val blade = FloatArray(6)
    var bladeActive = false
    /** True while the blade swings with the heavy smash (a hotter trail). */
    var bladeHeavy = false

    // ------------------------------------------------------------------ drawing helpers

    private fun put(kind: Int, c: FloatArray, mat: Int, spec: Float, sx: Float, sy: Float, sz: Float) {
        sink.shape(kind, st.m, st.off, c[0], c[1], c[2], mat, spec, er, eg, eb, alpha, sx, sy, sz)
    }

    /** A shape centred at (x, y, z) in the current frame, sized (sx, sy, sz). */
    private fun p(kind: Int, x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float, c: FloatArray, mat: Int = Mat.HIDE, spec: Float = 0.15f) {
        st.push(); st.tr(x, y, z); st.sc(sx, sy, sz); put(kind, c, mat, spec, sx, sy, sz); st.pop()
    }

    /** The same, turned (yaw, pitch, roll in degrees) before sizing. */
    private fun pr(kind: Int, x: Float, y: Float, z: Float, ry: Float, rx: Float, rz: Float, sx: Float, sy: Float, sz: Float, c: FloatArray, mat: Int = Mat.HIDE, spec: Float = 0.15f) {
        st.push(); st.tr(x, y, z); st.ry(ry); st.rx(rx); st.rz(rz); st.sc(sx, sy, sz); put(kind, c, mat, spec, sx, sy, sz); st.pop()
    }

    /** Something glowing (eyes, embers): its own light on top. */
    private fun glow(kind: Int, x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float, r: Float, g: Float, b: Float) {
        val a = er; val bb = eg; val c = eb
        er = a + r; eg = bb + g; eb = c + b
        p(kind, x, y, z, sx, sy, sz, cBlack, Mat.PLAIN, 0f)
        er = a; eg = bb; eb = c
    }

    /** A triangle between three world points (wing membranes), seen from both sides. */
    private fun tri(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, cx: Float, cy: Float, cz: Float, c: FloatArray, spec: Float = 0.1f) {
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

    /** A bar from world point a to b (the left arm's bones), sized w × d across. */
    private fun bar(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, w: Float, d: Float, c: FloatArray, mat: Int, spec: Float, from: Float = 0f, to: Float = 1f) {
        val dx = bx - ax; val dy = by - ay; val dz = bz - az
        val l = sqrt(dx * dx + dy * dy + dz * dz)
        if (l < 1e-4f) return
        st.reset()
        st.tr(ax, ay, az)
        st.ry(deg(atan2(-dx, -dz))); st.rx(deg(acos((-dy / l).coerceIn(-1f, 1f))))
        p(Shapes.BOX, 0f, -l * (from + to) * 0.5f, 0f, w, l * (to - from), d, c, mat, spec)
    }

    // ------------------------------------------------------------------ colours (made once)

    private val cBlack = rgb(0x000000)
    // The knight
    private val steel = rgb(0x8E949C); private val steelDk = rgb(0x555B64); private val steelLt = rgb(0xC4CAD2)
    private val mail = rgb(0x5C6168); private val gold = rgb(0xC9A048); private val goldDk = rgb(0x8A6A2A)
    private val leather = rgb(0x4A3020); private val leatherDk = rgb(0x2E1E14)
    private val tabard = rgb(0x7A1C18); private val tabardDk = rgb(0x4E100E); private val field2 = rgb(0x22304A)
    private val cape = rgb(0xA42C24); private val capeIn = rgb(0x3A0E0C); private val plume = rgb(0xB82A20)
    private val wood = rgb(0x5A3E26); private val gripC = rgb(0x2A1A12)
    private val bladeC = rgb(0xD8DEE6); private val fuller = rgb(0x8C939C)
    private val flaskC = rgb(0xFFB04A); private val glass = rgb(0xE8D8B0)
    // Kaelos
    private val hide = rgb(0x3E2622); private val hideDk = rgb(0x261613); private val plate = rgb(0x1C1412); private val plateLt = rgb(0x6A4232)
    private val belly = rgb(0x8E4E2C); private val bellyDk = rgb(0x6A3620); private val horn = rgb(0xB0A08A); private val hornTip = rgb(0x1E1814)
    private val claw = rgb(0x18120F); private val membrane = rgb(0x5E1A14); private val membraneDk = rgb(0x3C100C); private val vein = rgb(0x2A0A08)
    private val mouthC = rgb(0x2A0806); private val tooth = rgb(0xE6DCC2); private val tongue = rgb(0x6A2222); private val flesh = rgb(0xA0383E)
    private val pupil = rgb(0x120806)

    // ------------------------------------------------------------------ the knight

    private fun deg(rad: Float) = rad * 180f / PI.toFloat()
    private fun ease(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    private fun lerp(a: Float, b: Float, k: Float) = a + (b - a) * k
    private fun snap(x: Float) = 1f - (1f - x.coerceIn(0f, 1f)).let { it * it * it }

    private fun gait(q: Pose, phase: Float, s: Float, stride: Float) {
        val sn = sin(phase); val cs = cos(phase)
        q.legL = sn * stride * s; q.legR = -sn * stride * s
        q.kneeL = 8f + s * (12f + 72f * max(0f, cs)); q.kneeR = 8f + s * (12f + 72f * max(0f, -cs))
        q.lift = -0.05f * s + 0.07f * s * abs(sn)
        q.lean = 10f * s; q.twist = -sn * 7f * s; q.sway = sn * 2f * s
        q.armRPitch = -25f - sn * 22f * s; q.elbowR = 35f + 25f * s
        q.headPitch = -q.lean * 0.5f
    }

    private fun hunterPose(g: Hunt, dt: Float) {
        val h = g.hunter
        val q = pose; q.reset()
        val s = min(1f, h.speedNow / 5.4f)
        val time = g.time
        gait(q, h.walkPhase * 0.85f, s, 44f)
        // In a fight (locked on): a guard stance, sword forward, shield ready
        if (g.locked && h.state != HState.ROLL) {
            q.armRPitch = -40f - sin(h.walkPhase * 0.85f) * 6f * s; q.armRYaw = 4f; q.elbowR = 55f; q.wristR = -12f
            q.shield(Pose.READY)
            if (s < 0.3f) { val k = 1f - s / 0.3f; q.kneeL += 16f * k; q.kneeR += 12f * k; q.legL += 14f * k; q.legR -= 12f * k; q.lift -= 0.05f * k; q.twist += 14f * k }
        }
        val still = 1f - s
        val breathe = sin(time * 2.1f) * still
        q.lift += breathe * 0.012f; q.lean += breathe * 1.2f
        q.rootRoll += sin(time * 0.7f) * 1.1f * still; q.headYaw += sin(time * 0.35f) * 8f * still
        if (lastState == HState.ROLL && h.state != HState.ROLL) sinceRoll = 0f else sinceRoll += dt
        lastState = h.state
        if (h.state == HState.IDLE && sinceRoll < 0.3f) {
            val k = 1f - ease(sinceRoll / 0.3f)
            q.kneeL += 45f * k; q.kneeR += 32f * k; q.legL += 22f * k; q.legR -= 10f * k; q.lift -= 0.16f * k; q.lean += 18f * k
        }
        val t = h.t
        when (h.state) {
            HState.SWING -> { q.shield(Pose.READY); swingPose(q, h.swing, t) }
            HState.BLOCK -> {
                // Shield up to the eyes, sword drawn back over its edge, braced; rocked back when a blow lands
                val k = ease(t / 0.1f)
                q.shield(Pose.GUARD, k)
                q.armRPitch = lerp(q.armRPitch, -78f, k); q.armRYaw = lerp(q.armRYaw, -22f, k); q.elbowR = lerp(q.elbowR, 70f, k); q.wristR = lerp(q.wristR, 58f, k)
                q.kneeL += 20f * k; q.kneeR += 14f * k; q.legL += 14f * k * (1f - s); q.legR -= 12f * k * (1f - s); q.lift -= 0.05f * k; q.lean += 6f * k
                q.headPitch += 6f * k; q.twist += 8f * k
                if (h.blockStun > 0f) { val b = (h.blockStun / 0.55f).coerceIn(0f, 1f); q.lean -= 14f * b; q.kneeL += 16f * b; q.kneeR += 22f * b; q.lift -= 0.05f * b; q.shZ -= 0.08f * b }
            }
            HState.ROLL -> {
                val k = t / 0.6f
                val rk = ((k - 0.04f) / 0.82f).coerceIn(0f, 1f)
                q.rootPitch = 360f * (rk * rk * (3f - 2f * rk))
                q.lift = -0.12f * ease(k / 0.1f) - 0.36f * sin(rk * PI.toFloat())
                q.legL = 80f; q.legR = 70f; q.kneeL = 120f; q.kneeR = 115f
                q.armRPitch = -70f; q.elbowR = 80f; q.wristR = -20f; q.lean = 30f; q.headPitch = 20f
                q.shield(Pose.TUCK)
            }
            HState.DRINK -> {
                // The flask up under the visor, head tipped back; a deep breath as the warmth comes
                val k = ease(t / 0.3f) * (1f - ease((t - 1.0f) / 0.3f))
                val gulp = ease((t - 0.3f) / 0.15f) * (1f - ease((t - 0.9f) / 0.2f))
                q.toFace = k
                q.shield(Pose.RAISED, k)
                q.headPitch = -22f * gulp; q.lean = -6f * gulp + 3f
                q.armRPitch = lerp(q.armRPitch, -18f, k); q.armRYaw = lerp(q.armRYaw, -18f, k); q.elbowR = lerp(q.elbowR, 25f, k); q.wristR = lerp(q.wristR, -60f, k)
                val sigh = ease((t - 1.0f) / 0.15f) * (1f - ease((t - 1.25f) / 0.1f))
                q.lift += 0.02f * sigh; q.lean -= 4f * sigh
            }
            HState.FLINCH -> {
                val hit = snap(t / 0.07f); val rec = ease((t - 0.12f) / (h.stunLen - 0.12f)); val k = hit * (1f - rec)
                val wob = sin(t * 18f) * 4f * k
                q.lean = -22f * k + wob; q.headPitch = -14f * k; q.armRPitch -= 25f * k
                q.legL = 16f * k; q.kneeL = 28f * k; q.kneeR = 18f * k; q.lift = -0.06f * k; q.rootRoll += wob * 0.6f; q.twist += 10f * k
            }
            HState.STAGGER -> {
                // Guard broken: shield flung wide, reeling
                val hit = snap(t / 0.08f); val rec = ease((t - 0.3f) / (h.stunLen - 0.3f)); val k = hit * (1f - rec)
                q.shield(Pose.WIDE, k)
                val wob = sin(t * 11f) * 5f * k
                q.lean = -26f * k + wob; q.headPitch = -18f * k; q.armRPitch = lerp(q.armRPitch, -95f, k); q.armRYaw = lerp(q.armRYaw, -70f, k); q.elbowR = lerp(q.elbowR, 15f, k)
                q.legL = 20f * k; q.kneeL = 30f * k; q.kneeR = 26f * k; q.lift = -0.08f * k; q.twist -= 16f * k; q.rootRoll += wob
            }
            HState.EARS -> {
                // Braced behind the shield against the roar, head down
                val k = ease(t / 0.12f) * (1f - ease((t - h.stunLen + 0.2f) / 0.2f))
                q.shield(Pose.GUARD, k); q.shY += 0.12f * k; q.shPitch += 10f * k
                q.armRPitch = lerp(q.armRPitch, -30f, k); q.elbowR = lerp(q.elbowR, 70f, k)
                q.lean = 16f * k; q.headPitch = 24f * k; q.kneeL = 34f * k; q.kneeR = 30f * k; q.lift = -0.1f * k; q.legL = 12f * k; q.legR = -14f * k
                q.rootRoll += sin(t * 30f) * 2f * k
            }
            HState.KNOCK -> {
                // Thrown flat on the back, then pushing up again
                val fall = ease(t / 0.35f); val up = ease((t - (h.stunLen - 0.55f)) / 0.55f)
                val k = fall * (1f - up)
                q.rootPitch = -88f * k; q.lift = -0.72f * k; q.armRPitch = -120f * k
                q.legL = 40f * k; q.kneeL = 50f * k; q.legR = 15f * k; q.kneeR = 20f * k; q.headPitch = -10f * k
                q.kneel = up * (1f - up) * 2f
            }
            HState.DEAD -> {
                // Down onto one knee, then forward onto the stones
                val knee = ease(t / 0.35f); val fall = ease((t - 0.7f) / 0.6f)
                q.kneel = knee * (1f - fall); q.lean = 20f * knee; q.headPitch = 25f * knee
                q.armRPitch = lerp(-10f, -150f, fall); q.elbowR = 20f; q.wristR = lerp(-40f, 0f, fall)
                q.rootPitch = 84f * fall; q.lift = -0.72f * fall; q.kneeL += 20f * fall; q.kneeR += 30f * fall
                q.shield(Pose.WIDE, fall)
            }
            HState.IDLE -> {}
        }
        if (!poseInit) shown.copyFrom(q)
        else shown.blendToward(q, 1f - exp(-dt * 24f))
        if (h.state == HState.ROLL) shown.rootPitch = q.rootPitch
        poseInit = true
    }

    /** The sword's cuts: wind-up, the snap through, follow-through, settle. */
    private fun swingPose(q: Pose, id: Int, t: Float) {
        val sw = Hunter.SWINGS[id]
        val k = t / sw.len
        when (id) {
            Hunter.LIGHT1, Hunter.LIGHT2 -> {
                // A broad slash: from high on one side across the body and down past the other
                val dir = if (id == Hunter.LIGHT1) -1f else 1f
                val w = ease(t / (sw.hit0 * 0.9f)); val c = snap((t - sw.hit0 * 0.85f) / 0.13f)
                q.armRPitch = lerp(lerp(q.armRPitch, -118f, w), -62f, c); q.elbowR = lerp(lerp(q.elbowR, 85f, w), 8f, c)
                q.wristR = lerp(lerp(-70f, -55f, w), -6f, c)
                q.armRYaw = lerp(lerp(q.armRYaw, 78f * dir, w), -72f * dir, c)
                q.twist = lerp(28f * dir * w, -30f * dir, c)
                q.lean = lerp(-2f, 16f, c); q.sway = lerp(5f * dir * w, -8f * dir, c)
                q.legL = lerp(10f, 26f, c); q.legR = lerp(-8f, -20f, c); q.kneeL = lerp(18f, 36f, c); q.kneeR = lerp(12f, 22f, c); q.lift = -0.07f * c
                q.headYaw = 10f * dir * (1f - c)
            }
            Hunter.LIGHT3 -> {
                // Overhead: blade lifted high, then brought straight down in front with a step
                val up = ease(t / (sw.hit0 * 0.9f)); val down = snap((t - sw.hit0 * 0.9f) / (sw.hit1 - sw.hit0 + 0.06f))
                q.armRPitch = lerp(lerp(-40f, -172f, up), -52f, down); q.elbowR = lerp(lerp(50f, 55f, up), 4f, down); q.wristR = lerp(lerp(-60f, -40f, up), -4f, down)
                q.armRYaw = lerp(10f, 4f, up)
                q.lean = lerp(-8f * up, 24f, down); q.lift = lerp(0.02f * up, -0.12f, down); q.headPitch = lerp(-8f * up, 8f, down)
                q.legL = lerp(10f, 34f, down); q.legR = lerp(-6f, -24f, down); q.kneeL = lerp(12f, 46f, down); q.kneeR = lerp(12f, 28f, down)
            }
            Hunter.HEAVY -> {
                // Crouch, leap with the sword raised far back, and bring it down with everything
                val crouch = ease(t / 0.24f) * (1f - ease((t - 0.26f) / 0.08f))
                val air = ease((t - 0.26f) / 0.1f) * (1f - ease((t - 0.48f) / 0.06f))
                val slam = snap((t - sw.hit0 + 0.06f) / 0.08f)
                val rec = ease((t - 0.8f) / 0.3f)
                val raise = max(ease(t / 0.3f), 0f) * (1f - slam)
                q.armRPitch = lerp(lerp(-30f, -195f, raise), -38f, slam); q.elbowR = lerp(lerp(40f, 72f, raise), 2f, slam); q.wristR = lerp(lerp(-60f, -66f, raise), 2f, slam)
                q.armRYaw = lerp(4f, 0f, raise)
                q.lift = -0.22f * crouch + 0.34f * air - 0.2f * slam * (1f - rec)
                q.kneeL = 70f * crouch + 30f * air + 62f * slam * (1f - rec); q.kneeR = 60f * crouch + 40f * air + 40f * slam * (1f - rec)
                q.legL = 18f * crouch + 14f * air + 40f * slam * (1f - rec); q.legR = -10f * crouch - 20f * air - 22f * slam * (1f - rec)
                q.lean = 22f * crouch - 12f * air + 36f * slam * (1f - rec); q.headPitch = -14f * air + 10f * slam
                q.shield(Pose.READY); q.shX += 0.1f * air; q.shYaw += 30f * air
            }
        }
        if (k > 0.72f && id != Hunter.HEAVY) { val r = ease((k - 0.72f) / 0.28f) * 0.6f; q.lean *= 1f - r; q.twist *= 1f - r }
    }

    fun drawHunter(s: Sink, g: Hunt, dt: Float) {
        sink = s
        val h = g.hunter
        hunterPose(g, dt)
        val q = shown
        val flash = h.hurtFlash
        er = flash * 0.6f; eg = flash * 0.1f; eb = flash * 0.08f
        if (h.healLeft > 0f) { val w = min(1f, h.healLeft / 30f); er += 0.25f * w; eg += 0.14f * w; eb += 0.02f * w }
        alpha = 1f
        st.reset()
        st.tr(h.x, 0f, h.z)
        st.ry(deg(h.yaw))
        bladeActive = h.state == HState.SWING
        bladeHeavy = h.state == HState.SWING && h.swing == Hunter.HEAVY
        body(q, h, g)
        er = 0f; eg = 0f; eb = 0f
    }

    private val sides = intArrayOf(-1, 1)
    private val chest = FloatArray(16)

    private fun body(q: Pose, h: Hunter, g: Hunt) {
        val time = g.time
        val wind = sin(time * 2.3f) * 4f + sin(time * 3.7f) * 2f
        st.tr(0f, 0.92f + q.lift - q.kneel * 0.42f, 0f)
        st.rx(q.rootPitch); st.rz(q.rootRoll)
        // ---- legs: mail, plate thighs, knee cops with side wings, greaves, sabatons
        st.push(); st.ry(q.hipYaw)
        for (side in sides) {
            st.push()
            st.tr(side * 0.12f, 0f, 0f)
            val right = side < 0
            val a = if (right) q.legR - q.kneel * 10f else q.legL + q.kneel * 80f
            st.rx(-a)
            p(Shapes.BOX, 0f, -0.23f, 0f, 0.17f, 0.48f, 0.19f, mail, Mat.EARTH, 0.7f)
            p(Shapes.BOX, 0f, -0.21f, 0.05f, 0.165f, 0.36f, 0.11f, steel, Mat.METAL, 1.5f)
            p(Shapes.BOX, 0f, -0.21f, 0.105f, 0.03f, 0.34f, 0.012f, steelLt, Mat.METAL, 1.8f)
            for (k in 0..1) p(Shapes.BOX, 0f, -0.05f - k * 0.07f, 0.04f, 0.18f, 0.03f, 0.13f, steelDk, Mat.METAL, 1.2f)
            st.push(); st.tr(0f, -0.47f, 0f)
            p(Shapes.BLOB, 0f, 0f, 0.06f, 0.085f, 0.085f, 0.075f, steel, Mat.METAL, 1.8f)
            pr(Shapes.BOX, -side * 0.075f, 0f, 0.02f, 0f, 0f, 0f, 0.025f, 0.13f, 0.11f, steelDk, Mat.METAL, 1.4f)
            val kneeA = (if (right) q.kneeR else q.kneeL) + q.kneel * (if (right) 85f else 80f)
            st.rx(kneeA)
            p(Shapes.BOX, 0f, -0.2f, 0f, 0.15f, 0.42f, 0.17f, steel, Mat.METAL, 1.5f)
            p(Shapes.BOX, 0f, -0.2f, 0.085f, 0.04f, 0.4f, 0.02f, steelLt, Mat.METAL, 1.9f)
            p(Shapes.BOX, 0f, -0.03f, 0f, 0.16f, 0.035f, 0.18f, steelDk, Mat.METAL, 1.2f)
            st.push(); st.tr(0f, -0.41f, 0f)
            st.rx((a - kneeA) * 0.8f)
            p(Shapes.BOX, 0f, -0.03f, 0.05f, 0.15f, 0.09f, 0.27f, steelDk, Mat.METAL, 1.3f)
            for (k in 0..2) pr(Shapes.BOX, 0f, 0.0f - k * 0.008f, 0.08f + k * 0.06f, 0f, 10f, 0f, 0.155f, 0.03f, 0.07f, steel, Mat.METAL, 1.6f)
            p(Shapes.BOX, 0f, -0.075f, 0.05f, 0.16f, 0.025f, 0.29f, leatherDk)
            st.pop(); st.pop(); st.pop()
        }
        // Mail skirt, the plated fauld over the hips, a tasset on each thigh
        p(Shapes.BOX, 0f, -0.12f, 0f, 0.42f, 0.2f, 0.28f, mail, Mat.EARTH, 0.7f)
        for (k in 0..2) p(Shapes.BOX, 0f, 0.0f - k * 0.065f, 0.005f, 0.45f + k * 0.012f, 0.06f, 0.31f + k * 0.012f, if (k == 1) steelDk else steel, Mat.METAL, 1.4f)
        for (side in sides) {
            val leg = if (side < 0) q.legR else q.legL
            pr(Shapes.BOX, side * 0.13f, -0.15f, 0.15f, 0f, -max(0f, leg) * 0.6f - 6f, 0f, 0.15f, 0.2f, 0.025f, steel, Mat.METAL, 1.5f)
            pr(Shapes.BOX, side * 0.13f, -0.25f, 0.155f, 0f, -max(0f, leg) * 0.6f - 6f, 0f, 0.15f, 0.02f, 0.028f, gold, Mat.METAL, 1.2f)
        }
        // The tabard's skirt, front and back, swinging with the stride and the wind
        val fwd = max(0f, max(q.legL, q.legR)); val back = max(0f, max(-q.legL, -q.legR))
        st.push(); st.tr(0f, -0.02f, 0.165f); st.rx(-fwd * 0.75f - wind * 0.3f)
        p(Shapes.BOX, 0f, -0.27f, 0f, 0.24f, 0.52f, 0.012f, tabard, Mat.HIDE, 0.05f)
        p(Shapes.BOX, 0f, -0.52f, 0.001f, 0.245f, 0.035f, 0.014f, gold, Mat.METAL, 0.8f)
        p(Shapes.BOX, 0f, -0.22f, 0.008f, 0.05f, 0.24f, 0.004f, gold, Mat.METAL, 0.8f)
        p(Shapes.BOX, 0f, -0.18f, 0.008f, 0.14f, 0.04f, 0.004f, gold, Mat.METAL, 0.8f)
        st.pop()
        st.push(); st.tr(0f, -0.02f, -0.155f); st.rx(back * 0.75f + h.speedNow * 3f + wind * 0.4f)
        p(Shapes.BOX, 0f, -0.27f, 0f, 0.24f, 0.52f, 0.012f, tabardDk, Mat.HIDE, 0.05f)
        p(Shapes.BOX, 0f, -0.52f, -0.001f, 0.245f, 0.035f, 0.014f, gold, Mat.METAL, 0.8f)
        st.pop()
        st.pop()
        // ---- upper body
        st.push()
        st.rx(q.lean); st.ry(q.twist); st.rz(q.sway)
        System.arraycopy(st.m, st.off, chest, 0, 16)
        p(Shapes.BOX, 0f, 0.07f, 0f, 0.43f, 0.08f, 0.29f, leatherDk)                       // belt
        p(Shapes.BOX, 0f, 0.07f, 0.148f, 0.07f, 0.06f, 0.02f, gold, Mat.METAL, 1.4f)        // buckle
        p(Shapes.BOX, 0.17f, 0.0f, 0.12f, 0.08f, 0.11f, 0.06f, leather)                     // pouch
        p(Shapes.BOX, -0.2f, -0.02f, 0.05f, 0.05f, 0.16f, 0.07f, leather)                   // the flask at the hip
        p(Shapes.BOX, 0f, 0.36f, 0f, 0.44f, 0.44f, 0.27f, mail, Mat.EARTH, 0.7f)            // mail shirt
        p(Shapes.BLOB, 0f, 0.39f, 0.03f, 0.235f, 0.23f, 0.16f, steel, Mat.METAL, 1.7f)      // breastplate
        p(Shapes.BLOB, 0f, 0.39f, -0.03f, 0.225f, 0.22f, 0.14f, steelDk, Mat.METAL, 1.3f)   // backplate
        p(Shapes.BOX, 0f, 0.42f, 0.186f, 0.02f, 0.3f, 0.016f, steelLt, Mat.METAL, 2f)       // the ridge down the front
        p(Shapes.BOX, 0f, 0.18f, 0.12f, 0.36f, 0.04f, 0.08f, gold, Mat.METAL, 1.2f)         // gilded lower edge
        for (k in 0..1) p(Shapes.BOX, 0f, 0.22f - k * 0.06f, 0.0f, 0.43f, 0.04f, 0.285f, steel, Mat.METAL, 1.4f)
        // A sash across the chest
        pr(Shapes.BOX, 0.02f, 0.4f, 0.16f, 0f, 0f, -34f, 0.06f, 0.5f, 0.02f, tabard, Mat.HIDE, 0.05f)
        p(Shapes.CYL, 0f, 0.58f, 0f, 0.105f, 0.12f, 0.1f, steel, Mat.METAL, 1.6f)           // gorget
        p(Shapes.CYL, 0f, 0.6f, 0f, 0.115f, 0.025f, 0.11f, gold, Mat.METAL, 1.2f)
        // Cape: from the shoulders, three lengths blowing back, its hem worn ragged
        st.push(); st.tr(0f, 0.6f, -0.17f)
        var ang = 8f + h.speedNow * 6f + wind * 0.7f - q.lean * 0.6f
        for (seg in 0 until 2) {
            st.rx(ang)
            val w = 0.44f + seg * 0.04f
            p(Shapes.BOX, 0f, -0.2f, 0f, w, 0.42f, 0.018f, cape, Mat.HIDE, 0.08f)
            p(Shapes.BOX, 0f, -0.2f, 0.011f, w - 0.02f, 0.41f, 0.004f, capeIn, Mat.HIDE, 0.02f)
            for (sd in sides) p(Shapes.BOX, sd * (w * 0.5f - 0.015f), -0.2f, -0.004f, 0.03f, 0.42f, 0.02f, gold, Mat.METAL, 0.8f)
            if (seg == 1) for (k in 0 until 5) p(Shapes.BOX, -w * 0.4f + k * w * 0.2f, -0.44f - (k * 37 % 5) * 0.02f, 0f, w * 0.17f, 0.06f + (k * 53 % 4) * 0.025f, 0.016f, cape, Mat.HIDE, 0.08f)
            st.tr(0f, -0.41f, 0f)
            ang = 5f + h.speedNow * 3f + wind * 0.5f + sin(time * 3.1f + seg) * 2f
        }
        st.pop()
        // Pauldrons: a dome and three lames each, with a raised guard by the neck and gilded edges
        for (side in sides) {
            p(Shapes.BLOB, side * 0.27f, 0.57f, 0f, 0.15f, 0.1f, 0.17f, steel, Mat.METAL, 1.8f)
            for (k in 0..2) pr(Shapes.BOX, side * (0.31f + k * 0.012f), 0.5f - k * 0.055f, 0f, 0f, 0f, side * (20f + k * 7f), 0.15f, 0.045f, 0.29f - k * 0.02f, if (k == 1) steelDk else steel, Mat.METAL, 1.5f)
            pr(Shapes.BOX, side * (0.36f + 0.03f), 0.38f, 0f, 0f, 0f, side * 34f, 0.13f, 0.02f, 0.26f, gold, Mat.METAL, 1.2f)
            p(Shapes.BOX, side * 0.19f, 0.66f, 0f, 0.025f, 0.08f, 0.24f, steel, Mat.METAL, 1.6f)
        }
        // ---- the helm: a rounded skull, a pointed visor with a dark slit and breaths, a red crest
        st.push(); st.tr(0f, 0.65f, 0f); st.ry(q.headYaw); st.rx(q.headPitch)
        p(Shapes.BLOB, 0f, 0.19f, -0.005f, 0.13f, 0.155f, 0.145f, steel, Mat.METAL, 1.8f)
        p(Shapes.BOX, 0f, 0.1f, -0.01f, 0.23f, 0.16f, 0.24f, steel, Mat.METAL, 1.6f)
        p(Shapes.BOX, 0f, 0.02f, 0f, 0.24f, 0.03f, 0.25f, gold, Mat.METAL, 1.2f)
        pr(Shapes.BOX, 0f, 0.14f, 0.125f, 0f, -6f, 0f, 0.2f, 0.17f, 0.04f, steelDk, Mat.METAL, 1.6f)
        for (sd in sides) pr(Shapes.BOX, sd * 0.055f, 0.13f, 0.15f, sd * 28f, -6f, 0f, 0.08f, 0.15f, 0.02f, steel, Mat.METAL, 1.7f)
        p(Shapes.BOX, 0f, 0.175f, 0.152f, 0.18f, 0.018f, 0.012f, cBlack, Mat.PLAIN, 0f)
        for (k in 0 until 3) for (j in 0..1) p(Shapes.BOX, -0.065f + j * 0.03f, 0.1f - k * 0.025f, 0.158f, 0.012f, 0.008f, 0.008f, cBlack, Mat.PLAIN, 0f)
        p(Shapes.BOX, 0f, 0.2f, 0.12f, 0.018f, 0.22f, 0.04f, steelLt, Mat.METAL, 2f)
        for (k in 0 until 7) pr(Shapes.BOX, 0f, 0.32f - k * k * 0.004f, 0.08f - k * 0.045f, 0f, k * 9f - 10f, 0f, 0.03f, 0.08f, 0.06f, plume, Mat.HIDE, 0.05f)
        st.push(); st.tr(0f, 0.2f, -0.2f); st.rx(25f + h.speedNow * 6f + wind)
        p(Shapes.BOX, 0f, -0.14f, 0f, 0.045f, 0.3f, 0.02f, plume, Mat.HIDE, 0.05f)
        st.pop()
        st.pop()
        // ---- right arm and the sword
        st.push(); st.tr(-0.3f, 0.52f, 0f)
        st.ry(q.armRYaw); st.rx(q.armRPitch)
        p(Shapes.BOX, 0f, -0.12f, 0f, 0.115f, 0.26f, 0.125f, mail, Mat.EARTH, 0.7f)
        p(Shapes.BOX, 0f, -0.14f, 0f, 0.125f, 0.18f, 0.135f, steel, Mat.METAL, 1.5f)
        st.push(); st.tr(0f, -0.25f, 0f)
        p(Shapes.BLOB, 0f, 0f, 0f, 0.07f, 0.065f, 0.07f, steel, Mat.METAL, 1.8f)
        pr(Shapes.BOX, 0f, 0f, -0.06f, 0f, 0f, 0f, 0.1f, 0.1f, 0.025f, steelDk, Mat.METAL, 1.4f)
        st.rx(-q.elbowR)
        p(Shapes.BOX, 0f, -0.11f, 0f, 0.105f, 0.22f, 0.115f, steel, Mat.METAL, 1.5f)
        p(Shapes.BOX, 0f, -0.2f, 0f, 0.125f, 0.04f, 0.135f, steelDk, Mat.METAL, 1.3f)
        st.push(); st.tr(0f, -0.24f, 0f); st.rx(q.wristR); st.ry(q.wristRoll)
        p(Shapes.BOX, 0f, -0.01f, 0f, 0.09f, 0.1f, 0.105f, steelDk, Mat.METAL, 1.3f)
        p(Shapes.BOX, 0f, 0.035f, 0f, 0.1f, 0.03f, 0.115f, steel, Mat.METAL, 1.5f)
        sword(true)
        st.pop(); st.pop(); st.pop()
        // ---- left arm (reaching for the shield's grip) and the shield
        st.load(chest, 0)
        st.push(); st.tr(q.shX, q.shY, q.shZ); st.ry(q.shYaw); st.rx(q.shPitch); st.rz(q.shRoll)
        shieldShape()
        st.point(0f, 0.02f, -0.085f, w3)
        st.pop()
        st.load(chest, 0)
        st.point(0.3f, 0.52f, 0f, v3)
        val sx = v3[0]; val sy = v3[1]; val sz = v3[2]
        // Drinking: the hand comes up under the visor instead
        st.point(0.04f, 0.76f, 0.2f, v3)
        val f = q.toFace
        val tx = w3[0] + (v3[0] - w3[0]) * f; val ty = w3[1] + (v3[1] - w3[1]) * f; val tz = w3[2] + (v3[2] - w3[2]) * f
        st.point(1.3f, -0.2f, -0.7f, v3)
        val polX = v3[0] - sx; val polY = v3[1] - sy; val polZ = v3[2] - sz
        leftArm(sx, sy, sz, tx, ty, tz, polX, polY, polZ, f > 0.5f && h.state == HState.DRINK && h.t < 1.0f)
        // The pauldron again over the top of the arm
        st.load(chest, 0)
        st.pop()
    }

    /** Two bones from the shoulder to the hand, the elbow bending out toward [pol]. */
    private fun leftArm(sx: Float, sy: Float, sz: Float, tx: Float, ty: Float, tz: Float, polX: Float, polY: Float, polZ: Float, flask: Boolean) {
        val a = 0.27f; val b = 0.3f
        var dx = tx - sx; var dy = ty - sy; var dz = tz - sz
        var d = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-4f)
        val ux = dx / d; val uy = dy / d; val uz = dz / d
        d = d.coerceIn(abs(a - b) + 0.01f, a + b - 0.005f)
        val along = (a * a - b * b + d * d) / (2 * d)
        val r = sqrt(max(0f, a * a - along * along))
        // The pole, made square to the shoulder-hand line
        val pd = polX * ux + polY * uy + polZ * uz
        var px = polX - ux * pd; var py = polY - uy * pd; var pz = polZ - uz * pd
        val pl = sqrt(px * px + py * py + pz * pz).coerceAtLeast(1e-4f)
        px /= pl; py /= pl; pz /= pl
        val ex = sx + ux * along + px * r; val ey = sy + uy * along + py * r; val ez = sz + uz * along + pz * r
        val hx = sx + ux * d; val hy = sy + uy * d; val hz = sz + uz * d
        bar(sx, sy, sz, ex, ey, ez, 0.115f, 0.125f, mail, Mat.EARTH, 0.7f)
        bar(sx, sy, sz, ex, ey, ez, 0.125f, 0.135f, steel, Mat.METAL, 1.5f, 0.15f, 0.85f)
        st.reset(); st.tr(ex, ey, ez)
        p(Shapes.BLOB, 0f, 0f, 0f, 0.07f, 0.07f, 0.07f, steel, Mat.METAL, 1.8f)
        bar(ex, ey, ez, hx, hy, hz, 0.105f, 0.115f, steel, Mat.METAL, 1.5f, 0f, 0.75f)
        bar(ex, ey, ez, hx, hy, hz, 0.125f, 0.135f, steelDk, Mat.METAL, 1.3f, 0.62f, 0.72f)
        bar(ex, ey, ez, hx, hy, hz, 0.09f, 0.11f, steelDk, Mat.METAL, 1.3f, 0.75f, 1.02f)
        if (flask) {
            // The flask: amber light behind glass
            st.reset(); st.tr(hx, hy, hz)
            p(Shapes.CYL, 0f, -0.02f, 0f, 0.045f, 0.13f, 0.045f, glass, Mat.PLAIN, 0.9f)
            val a0 = er; val b0 = eg; val c0 = eb
            er += 0.9f; eg += 0.5f; eb += 0.12f
            p(Shapes.CYL, 0f, -0.01f, 0f, 0.038f, 0.09f, 0.038f, flaskC, Mat.PLAIN, 0.2f)
            er = a0; eg = b0; eb = c0
        }
    }

    /** A heater shield, face toward +z: quartered crimson and blue, a gilded sunburst and sword, a steel rim, a boss. */
    private fun shieldShape() {
        val n = 10
        val top = 0.36f; val hgt = 0.8f
        for (i in 0 until n) {
            val u = (i + 0.5f) / n
            val y = top - u * hgt
            val wv = if (u < 0.45f) 0.6f else 0.6f * Math.pow((1.0 - ((u - 0.45) / 0.55).let { it * it }).coerceAtLeast(0.0), 0.7).toFloat()
            if (wv < 0.02f) continue
            val hs = hgt / n * 1.02f
            val upper = u < 0.42f
            p(Shapes.BOX, -wv * 0.25f, y, 0f, wv * 0.5f, hs, 0.045f, if (upper) tabard else field2, Mat.HIDE, 0.25f)
            p(Shapes.BOX, wv * 0.25f, y, 0f, wv * 0.5f, hs, 0.045f, if (upper) field2 else tabard, Mat.HIDE, 0.25f)
            for (sd in sides) p(Shapes.BOX, sd * (wv * 0.5f - 0.012f), y, 0.012f, 0.03f, hs, 0.05f, steel, Mat.METAL, 1.6f)
            p(Shapes.BOX, 0f, y, -0.03f, wv * 0.9f, hs, 0.02f, wood, Mat.EARTH, 0.1f)
        }
        p(Shapes.BOX, 0f, top, 0.012f, 0.62f, 0.035f, 0.055f, steel, Mat.METAL, 1.6f)
        // Gilded device: a sword point-down through a sunburst
        p(Shapes.BOX, 0f, -0.02f, 0.026f, 0.035f, 0.56f, 0.006f, gold, Mat.METAL, 1.4f)
        p(Shapes.BOX, 0f, 0.18f, 0.026f, 0.2f, 0.03f, 0.006f, gold, Mat.METAL, 1.4f)
        pr(Shapes.CYL, 0f, 0.07f, 0.024f, 0f, 90f, 0f, 0.1f, 0.006f, 0.1f, gold, Mat.METAL, 1.4f)
        for (k in 0 until 8) pr(Shapes.BOX, 0f, 0.07f, 0.025f, 0f, 0f, k * 45f + 22.5f, 0.022f, 0.3f, 0.005f, goldDk, Mat.METAL, 1.2f)
        p(Shapes.BLOB, 0f, 0.07f, 0.035f, 0.05f, 0.05f, 0.03f, steelLt, Mat.METAL, 2f)
        // Scars from claws and fire
        for (k in 0 until 3) pr(Shapes.BOX, -0.12f + k * 0.11f, 0.0f + k * 0.07f, 0.0235f, 0f, 0f, 35f + k * 8f, 0.012f, 0.18f, 0.004f, leatherDk, Mat.PLAIN, 0f)
        // Straps behind
        for (k in 0..1) p(Shapes.BOX, 0f, 0.12f - k * 0.2f, -0.05f, 0.34f, 0.04f, 0.02f, leather)
    }

    /** The straight sword: wheel pommel, wrapped grip, a crossguard with turned-down ends, a double-edged blade with a fuller. */
    private fun sword(capture: Boolean) {
        pr(Shapes.CYL, 0f, 0.11f, -0.012f, 0f, 90f, 0f, 0.035f, 0.024f, 0.035f, gold, Mat.METAL, 1.4f)    // pommel
        p(Shapes.BOX, 0f, 0.04f, 0f, 0.032f, 0.12f, 0.032f, gripC)                                         // grip
        for (k in 0 until 4) p(Shapes.BOX, 0f, 0.085f - k * 0.03f, 0f, 0.036f, 0.01f, 0.036f, leather, Mat.HIDE, 0.3f)
        p(Shapes.BOX, 0f, -0.035f, 0f, 0.04f, 0.03f, 0.22f, steelDk, Mat.METAL, 1.6f)                       // crossguard
        for (sd in sides) pr(Shapes.CONE, 0f, -0.035f, sd * 0.11f, 0f, sd * 120f, 0f, 0.018f, 0.05f, 0.018f, steelDk, Mat.METAL, 1.6f)
        p(Shapes.BOX, 0f, -0.06f, 0f, 0.026f, 0.025f, 0.07f, gold, Mat.METAL, 1.4f)                          // ricasso collar
        st.push(); st.tr(0f, -0.07f, 0f)
        p(Shapes.BOX, 0f, -0.4f, 0f, 0.012f, 0.8f, 0.058f, bladeC, Mat.METAL, 2.2f)
        p(Shapes.BOX, 0f, -0.34f, 0f, 0.014f, 0.6f, 0.014f, fuller, Mat.METAL, 1.6f)
        st.push(); st.tr(0f, -0.8f, 0f)
        for (sd in sides) pr(Shapes.BOX, 0f, -0.04f, sd * 0.014f, 0f, sd * 18f, 0f, 0.011f, 0.1f, 0.03f, bladeC, Mat.METAL, 2.2f)
        if (capture) st.point(0f, -0.1f, 0f, blade, 3)
        st.pop()
        st.pop()
        if (capture) st.point(0f, -0.15f, 0f, blade, 0)
    }

    // ------------------------------------------------------------------ Kaelos

    fun drawKaelos(s: Sink, g: Hunt) {
        sink = s
        val m = g.mon
        val rig = g.rig
        val wp = g.pose
        val f = rig.f
        val time = g.time
        val rage = if (m.enraged) 1f else 0f
        val dead = m.state == WState.DEAD
        er = m.hurtFlash * 0.45f + 0.05f * rage; eg = m.hurtFlash * 0.12f; eb = m.hurtFlash * 0.1f
        alpha = 1f
        val R = WyvernRig
        // ---- hips and belly
        st.load(f, R.PELVIS * 16)
        p(Shapes.BLOB, 0f, 0f, 0.15f, 1.18f, 1.2f, 1.75f, hide, Mat.EARTH, 0.25f)
        p(Shapes.BLOB, 0f, 0.05f, 1.35f, 1.2f, 1.22f, 1.4f, hide, Mat.EARTH, 0.25f)
        p(Shapes.BLOB, 0f, -0.42f, 0.55f, 0.9f, 0.78f, 1.45f, belly, Mat.HIDE, 0.2f)
        p(Shapes.BLOB, 0f, -0.45f, 1.5f, 0.92f, 0.8f, 1.2f, belly, Mat.HIDE, 0.2f)
        for (k in 0 until 4) p(Shapes.BOX, 0f, -1.08f + k * 0.02f, -0.3f + k * 0.42f, 1.1f - k * 0.05f, 0.08f, 0.36f, bellyDk, Mat.HIDE, 0.3f)
        for (k in 0 until 4) {
            pr(Shapes.BOX, 0f, 1.08f - k * 0.05f, 0.8f - k * 0.55f, 0f, -12f, 0f, 1.15f - k * 0.12f, 0.16f, 0.6f, plate, Mat.EARTH, 0.4f)
            pr(Shapes.CONE, 0f, 1.15f - k * 0.05f, 0.75f - k * 0.55f, 0f, -24f, 0f, 0.15f, 0.8f - k * 0.08f, 0.26f, plateLt, Mat.HIDE, 0.4f)
        }
        // ---- chest
        st.load(f, R.CHEST * 16)
        p(Shapes.BLOB, 0f, -0.08f, 0f, 1.24f, 1.3f, 1.6f, hide, Mat.EARTH, 0.25f)
        p(Shapes.BLOB, 0f, -0.55f, 0.35f, 0.96f, 0.85f, 1.3f, belly, Mat.HIDE, 0.2f)
        for (k in 0 until 4) p(Shapes.BOX, 0f, -1.2f + k * 0.04f, -0.6f + k * 0.42f, 1.0f - k * 0.08f, 0.08f, 0.36f, bellyDk, Mat.HIDE, 0.3f)
        for (k in 0 until 4) {
            pr(Shapes.BOX, 0f, 1.15f - k * 0.03f, 0.9f - k * 0.55f, 0f, -14f, 0f, 1.25f - k * 0.08f, 0.18f, 0.62f, plate, Mat.EARTH, 0.4f)
            pr(Shapes.CONE, 0f, 1.25f, 0.85f - k * 0.55f, 0f, -26f, 0f, 0.17f, 0.95f, 0.3f, plateLt, Mat.HIDE, 0.4f)
        }
        // Shoulder bulges where the wings join
        for (sd in sides) p(Shapes.BLOB, sd * 0.85f, 0.45f, 0.4f, 0.6f, 0.55f, 0.75f, hideDk, Mat.EARTH, 0.25f)
        // Ember cracks across the chest: a dull smoulder, blazing once it's enraged or drawing breath for fire
        if (!dead) {
            val inhale = inhaleGlow(m)
            val gl = (0.35f + 0.65f * rage) * (0.8f + 0.3f * sin(time * 7f)) + 1.4f * inhale
            for (k in 0 until 7) {
                st.push(); st.tr(((k * 37) % 9 - 4) * 0.15f, -0.45f + (k % 4) * 0.22f, 1.38f + (k % 2) * 0.04f); st.rz(k * 47f)
                glow(Shapes.BOX, 0f, 0f, 0f, 0.05f, 0.42f, 0.03f, 1.6f * gl, 0.55f * gl, 0.08f * gl)
                st.pop()
            }
            if (inhale > 0.02f) for (k in 0 until 4) glow(Shapes.BOX, 0f, -1.18f + k * 0.04f, -0.5f + k * 0.42f, 0.9f - k * 0.08f, 0.05f, 0.3f, 1.8f * inhale, 0.7f * inhale, 0.1f * inhale)
            // Cracks along the flanks
            for (sd in sides) for (k in 0 until 3) {
                st.push(); st.tr(sd * 1.25f, -0.2f + k * 0.3f, 0.5f - k * 0.4f); st.ry(sd * 90f); st.rz(30f + k * 50f)
                glow(Shapes.BOX, 0f, 0f, 0f, 0.04f, 0.36f, 0.03f, 1.3f * gl, 0.42f * gl, 0.06f * gl)
                st.pop()
            }
        }
        // ---- neck
        for (i in 0 until R.NECK_N) {
            st.load(f, (R.NECK0 + i) * 16)
            val r = 0.74f - i * 0.07f
            val r2 = 0.74f - (i + 1) * 0.07f
            tube(r, r2, R.NECK_LEN, hide)
            p(Shapes.BLOB, 0f, -r * 0.42f, R.NECK_LEN * 0.5f, r * 0.72f, r * 0.55f, R.NECK_LEN * 0.68f, belly, Mat.HIDE, 0.2f)
            pr(Shapes.BOX, 0f, r * 0.85f, R.NECK_LEN * 0.45f, 0f, -10f, 0f, r * 0.95f, 0.12f, R.NECK_LEN * 0.6f, plate, Mat.EARTH, 0.4f)
            pr(Shapes.CONE, 0f, r * 0.9f, R.NECK_LEN * 0.45f, 0f, -25f, 0f, 0.1f, 0.45f, 0.18f, plateLt, Mat.HIDE, 0.4f)
            if (!dead) { val gl = 0.3f + 0.7f * rage + 1.2f * inhaleGlow(m); glow(Shapes.BOX, 0f, -r * 0.5f, R.NECK_LEN * 0.5f, 0.06f, 0.03f, R.NECK_LEN * 0.5f, 1.2f * gl, 0.4f * gl, 0.05f * gl) }
        }
        // ---- head
        st.load(f, R.HEAD * 16)
        st.sc(1.28f, 1.28f, 1.28f)
        head(m, wp, time, rage, dead)
        // ---- jaw
        st.load(f, R.JAW * 16)
        st.sc(1.28f, 1.28f, 1.28f)
        p(Shapes.BLOB, 0f, -0.08f, 0.68f, 0.44f, 0.2f, 0.92f, hideDk, Mat.EARTH, 0.25f)
        p(Shapes.BLOB, 0f, -0.14f, 0.6f, 0.36f, 0.12f, 0.8f, belly, Mat.HIDE, 0.25f)
        p(Shapes.BOX, 0f, 0.04f, 0.7f, 0.5f, 0.05f, 1.2f, mouthC, Mat.PLAIN, 0f)
        p(Shapes.BOX, 0f, 0.08f, 0.6f, 0.24f, 0.05f, 0.8f, tongue, Mat.HIDE, 0.6f)
        for (sd in sides) for (k in 0 until 7) {
            val z = 0.2f + k * 0.2f
            pr(Shapes.CONE, sd * (0.31f - k * 0.025f), 0.04f, z, 0f, 0f, 0f, 0.035f, 0.12f + (if (k == 5) 0.06f else 0f), 0.035f, tooth, Mat.HIDE, 0.8f)
        }
        for (sd in sides) for (k in 0 until 3) pr(Shapes.CONE, sd * (0.4f - k * 0.04f), -0.15f, 0.2f + k * 0.3f, 0f, 20f, -sd * 60f, 0.05f, 0.22f, 0.05f, horn, Mat.HIDE, 0.4f)
        // ---- tail
        val tailN = if (m.tailCut) 5 else R.TAIL_N
        for (i in 0 until tailN) {
            st.load(f, (R.TAIL0 + i) * 16)
            tailSegment(i)
        }
        if (m.tailCut) {
            // The stump: raw where the blade went through
            st.load(f, (R.TAIL0 + 5) * 16)
            p(Shapes.BLOB, 0f, 0f, 0f, R.TAIL_R[5] * 1.05f, R.TAIL_R[5] * 0.95f, 0.06f, flesh, Mat.HIDE, 0.6f)
        }
        // ---- legs
        for (b in intArrayOf(R.LEG_L, R.LEG_R)) leg(f, b)
        // ---- wings
        for (side in 0..1) wing(g, side, m.wingTorn[side])
        er = 0f; eg = 0f; eb = 0f
    }

    private fun head(m: Monster, wp: WPose, time: Float, rage: Float, dead: Boolean) {
        // Skull, snout, cheekbones, brow ridges
        p(Shapes.BLOB, 0f, 0.12f, 0.45f, 0.5f, 0.48f, 0.95f, hide, Mat.EARTH, 0.25f)
        p(Shapes.BLOB, 0f, 0.0f, 1.22f, 0.37f, 0.32f, 0.78f, hide, Mat.EARTH, 0.25f)
        p(Shapes.BLOB, 0f, 0.22f, 1.25f, 0.3f, 0.16f, 0.55f, hideDk, Mat.EARTH, 0.3f)
        for (sd in sides) {
            p(Shapes.BLOB, sd * 0.35f, 0.02f, 0.62f, 0.17f, 0.2f, 0.45f, hideDk, Mat.EARTH, 0.3f)        // cheek
            pr(Shapes.BOX, sd * 0.3f, 0.36f, 0.85f, -sd * 10f, -8f, sd * 12f, 0.22f, 0.08f, 0.42f, plate, Mat.EARTH, 0.5f) // brow ridge
            // Eye: amber, glowing (brighter when it's about to strike or angry), with a slit pupil
            val gl = if (dead) 0f else 0.9f + 0.5f * rage
            glow(Shapes.BALL, sd * 0.36f, 0.22f, 0.92f, 0.085f, 0.07f, 0.085f, 1.2f * gl, 0.62f * gl, 0.1f * gl)
            p(Shapes.BOX, sd * 0.43f, 0.22f, 0.93f, 0.01f, 0.1f, 0.025f, pupil, Mat.PLAIN, 0f)
            p(Shapes.BOX, sd * 0.11f, 0.08f, 1.82f, 0.05f, 0.04f, 0.04f, pupil, Mat.PLAIN, 0f)          // nostril
        }
        // Upper teeth along the jaw line
        for (sd in sides) for (k in 0 until 8) {
            val z = 0.5f + k * 0.17f
            pr(Shapes.CONE, sd * (0.4f - k * 0.025f), -0.2f, z, 0f, 180f, 0f, 0.035f, 0.13f + (if (k == 1) 0.08f else 0f), 0.035f, tooth, Mat.HIDE, 0.8f)
        }
        // Horns: two great swept-back horns (snapped short when the head is broken), smaller ones behind
        for (sd in sides) {
            st.push(); st.tr(sd * 0.24f, 0.45f, 0.3f); st.ry(-sd * 9f); st.rx(-62f)
            val segs = if (m.headBroken) 1 else 3
            for (k in 0 until segs) {
                val r = 0.17f - k * 0.045f
                p(Shapes.CYL, 0f, 0f, 0f, r, 0.48f, r, if (k == 2) hornTip else horn, Mat.HIDE, 0.5f)
                for (ring in 0..1) p(Shapes.CYL, 0f, 0.12f + ring * 0.2f, 0f, r * 1.06f, 0.025f, r * 1.06f, mix(horn, hornTip, 0.4f), Mat.HIDE, 0.5f)
                st.tr(0f, 0.46f, 0f); st.rx(-16f)
            }
            if (m.headBroken) {
                // A jagged break
                pr(Shapes.CONE, 0.03f, 0f, 0f, 0f, 0f, 12f, 0.1f, 0.12f, 0.1f, hornTip, Mat.HIDE, 0.5f)
                pr(Shapes.CONE, -0.04f, 0f, 0.03f, 0f, 10f, -15f, 0.07f, 0.09f, 0.07f, horn, Mat.HIDE, 0.5f)
            } else p(Shapes.CONE, 0f, 0f, 0f, 0.075f, 0.32f, 0.075f, hornTip, Mat.HIDE, 0.6f)
            st.pop()
            for (k in 0 until 3) pr(Shapes.CONE, sd * (0.27f + k * 0.07f), 0.28f - k * 0.1f, 0.05f - k * 0.1f, -sd * 35f, -75f, 0f, 0.07f, 0.4f - k * 0.07f, 0.07f, horn, Mat.HIDE, 0.4f)
        }
        // Crest of plates down the back of the head
        for (k in 0 until 3) pr(Shapes.BOX, 0f, 0.55f - k * 0.08f, 0.15f - k * 0.25f, 0f, -30f, 0f, 0.08f, 0.32f, 0.3f, if (m.headBroken && k == 0) plateLt else plate, Mat.EARTH, 0.5f)
        if (m.headBroken) { p(Shapes.BOX, 0.12f, 0.5f, 0.6f, 0.02f, 0.03f, 0.4f, vein, Mat.PLAIN, 0f); p(Shapes.BOX, -0.18f, 0.42f, 0.9f, 0.02f, 0.03f, 0.3f, vein, Mat.PLAIN, 0f) }
        // Fire in its throat: when it's about to breathe, or always a little when angry
        val fiery = m.state == WState.MOVE && (m.move == Monster.FIRE || m.move == Monster.FIRE3 || m.move == Monster.HOP_FIRE || m.move == Monster.FLY || m.move == Monster.BREATH)
        val throat = max(max(rage * 0.35f, inhaleGlow(m)), wp.jaw * (if (fiery) 1.4f else 0.2f))
        if (throat > 0.05f && !dead) glow(Shapes.BALL, 0f, -0.12f, 1.0f, 0.22f, 0.12f, 0.5f, 1.8f * throat, 0.7f * throat, 0.1f * throat)
    }

    /** How brightly its chest burns as it draws breath for fire (0..1). */
    private fun inhaleGlow(m: Monster): Float {
        if (m.state != WState.MOVE) return 0f
        val t = m.t
        return when (m.move) {
            Monster.BREATH -> ease(t / 0.8f) * (1f - ease((t - 2.6f) / 0.4f))
            Monster.FIRE, Monster.FIRE3 -> ease((t - 0.3f) / 0.5f) * (1f - ease((t - (if (m.move == Monster.FIRE3) 2.4f else 1.1f)) / 0.3f)) * 0.7f
            Monster.FLY -> if (m.sub == 2) ease((m.t - 1.4f) / 0.7f) * (1f - ease((m.t - 4.5f) / 0.3f)) else 0f
            else -> 0f
        }
    }

    private fun tailSegment(i: Int) {
        val R = WyvernRig
        val len = R.TAIL_LEN[i]; val r = R.TAIL_R[i]
        val r2 = if (i + 1 < R.TAIL_N) R.TAIL_R[i + 1] else r * 0.85f
        tube(r, r2, len, hide)
        p(Shapes.BLOB, 0f, -r * 0.42f, len * 0.5f, r * 0.78f, r * 0.55f, len * 0.62f, belly, Mat.HIDE, 0.2f)
        p(Shapes.BOX, 0f, -r * 0.92f, len * 0.5f, r * 0.85f, 0.03f, len * 0.42f, bellyDk, Mat.HIDE, 0.3f)
        pr(Shapes.BOX, 0f, r * 0.88f, len * 0.45f, 0f, 8f, 0f, r * 1.1f, 0.1f, len * 0.6f, plate, Mat.EARTH, 0.4f)
        pr(Shapes.CONE, 0f, r * 0.9f, len * 0.5f, 0f, 30f, 0f, 0.06f + r * 0.12f, 0.2f + r * 0.5f, 0.1f + r * 0.15f, plateLt, Mat.HIDE, 0.4f)
        if (i == R.TAIL_N - 1) {
            // The tail tip: a club of bone plates and spikes
            p(Shapes.BLOB, 0f, 0f, len * 1.0f, 0.42f, 0.32f, 0.55f, plate, Mat.EARTH, 0.45f)
            for (sd in sides) for (k in 0 until 3) pr(Shapes.CONE, sd * 0.3f, 0.05f, len * 0.7f + k * 0.22f, 0f, 0f, -sd * 80f, 0.07f, 0.42f - k * 0.08f, 0.07f, horn, Mat.HIDE, 0.5f)
            pr(Shapes.CONE, 0f, 0f, len * 1.45f, 0f, 90f, 0f, 0.12f, 0.5f, 0.12f, hornTip, Mat.HIDE, 0.5f)
            pr(Shapes.CONE, 0f, 0.3f, len * 0.9f, 0f, 20f, 0f, 0.08f, 0.45f, 0.08f, horn, Mat.HIDE, 0.5f)
        }
    }

    /** One bone's length of a smooth body: a tapered tube along +z with a ball at its joint, so bones join seamlessly. */
    private fun tube(r0: Float, r1: Float, len: Float, c: FloatArray) {
        p(Shapes.BLOB, 0f, 0f, 0f, r0 * 1.06f, r0, r0 * 1.0f, c, Mat.EARTH, 0.25f)
        val steps = 3
        for (k in 0 until steps) {
            val u0 = k.toFloat() / steps; val r = r0 + (r1 - r0) * (u0 + 0.5f / steps)
            st.push(); st.tr(0f, 0f, len * u0); st.rx(90f); st.sc(r * 1.06f, len / steps * 1.02f, r)
            put(Shapes.CYL, c, Mat.EARTH, 0.25f, r * 2f, len / steps, r * 2f)
            st.pop()
        }
    }

    private fun leg(f: FloatArray, b: Int) {
        st.load(f, b * 16)
        p(Shapes.BLOB, 0f, -0.68f, 0.05f, 0.55f, 0.95f, 0.66f, hide, Mat.EARTH, 0.25f)
        p(Shapes.BLOB, 0f, -0.95f, 0.28f, 0.38f, 0.55f, 0.36f, hideDk, Mat.EARTH, 0.25f)
        for (k in 0 until 3) pr(Shapes.BOX, 0f, -0.35f - k * 0.38f, 0.55f, 0f, 8f, 0f, 0.5f, 0.26f, 0.12f, plate, Mat.EARTH, 0.4f)
        st.push(); st.tr(0f, -WyvernRig.THIGH, 0f)
        pr(Shapes.CONE, 0f, 0.05f, 0.25f, 0f, 70f, 0f, 0.14f, 0.45f, 0.14f, horn, Mat.HIDE, 0.4f)   // knee spike
        st.pop()
        st.load(f, (b + 1) * 16)
        p(Shapes.BLOB, 0f, -0.62f, 0f, 0.42f, 0.78f, 0.46f, hide, Mat.EARTH, 0.25f)
        for (k in 0 until 4) p(Shapes.BOX, 0f, -0.25f - k * 0.27f, 0.36f, 0.4f, 0.18f, 0.08f, plate, Mat.EARTH, 0.45f)
        st.load(f, (b + 2) * 16)
        p(Shapes.BLOB, 0f, -0.4f, 0f, 0.3f, 0.5f, 0.32f, hideDk, Mat.EARTH, 0.3f)
        for (k in 0 until 3) p(Shapes.BOX, 0f, -0.15f - k * 0.22f, 0.26f, 0.3f, 0.12f, 0.06f, plate, Mat.EARTH, 0.45f)
        pr(Shapes.CONE, 0f, -0.55f, -0.25f, 0f, -110f, 0f, 0.08f, 0.35f, 0.08f, claw, Mat.HIDE, 0.6f)      // dewclaw
        st.load(f, (b + 3) * 16)
        p(Shapes.BLOB, 0f, -0.08f, 0.15f, 0.42f, 0.16f, 0.4f, hideDk, Mat.EARTH, 0.3f)
        for (k in -1..1) {
            st.push(); st.ry(k * 22f)
            p(Shapes.BOX, 0f, -0.1f, 0.6f, 0.2f, 0.17f, 0.85f, hide, Mat.EARTH, 0.3f)
            for (j in 0..2) p(Shapes.BOX, 0f, -0.01f, 0.32f + j * 0.25f, 0.21f, 0.03f, 0.12f, plate, Mat.EARTH, 0.4f)
            pr(Shapes.CONE, 0f, -0.1f, 1.02f, 0f, 105f, 0f, 0.09f, 0.48f, 0.09f, claw, Mat.HIDE, 0.7f)
            st.pop()
        }
    }

    private fun wing(g: Hunt, side: Int, torn: Boolean) {
        val R = WyvernRig
        val f = g.rig.f
        val base = if (side == 0) R.WING_L else R.WING_R
        // Bones: arm, forearm, wrist with its thumb claw, three long fingers with claws at the tips
        st.load(f, base * 16)
        p(Shapes.BLOB, R.ARM * 0.5f, 0f, 0f, R.ARM * 0.58f, 0.36f, 0.4f, hide, Mat.EARTH, 0.25f)
        pr(Shapes.BOX, R.ARM * 0.5f, 0.3f, 0f, 0f, 0f, 0f, R.ARM * 0.7f, 0.1f, 0.28f, plate, Mat.EARTH, 0.4f)
        st.load(f, (base + 1) * 16)
        p(Shapes.BLOB, R.FORE * 0.5f, 0f, 0f, R.FORE * 0.55f, 0.26f, 0.28f, hide, Mat.EARTH, 0.25f)
        for (k in 0 until 3) pr(Shapes.CONE, 0.4f + k * 0.6f, 0.2f, 0f, 0f, 0f, -20f, 0.07f, 0.3f, 0.07f, plateLt, Mat.HIDE, 0.4f)
        st.load(f, (base + 2) * 16)
        p(Shapes.BLOB, 0f, 0f, 0f, 0.3f, 0.26f, 0.3f, hideDk, Mat.EARTH, 0.3f)
        pr(Shapes.CONE, 0.05f, 0f, 0.15f, 0f, 75f, 0f, 0.1f, 0.55f, 0.1f, claw, Mat.HIDE, 0.7f)           // thumb claw
        for (k in 0 until 3) {
            st.load(f, (base + 3 + k) * 16)
            val L = R.FINGER[k]
            pr(Shapes.BOX, L * 0.5f, 0f, 0f, 0f, 0f, 0f, L, 0.12f - k * 0.02f, 0.12f - k * 0.02f, hideDk, Mat.EARTH, 0.3f)
            p(Shapes.BALL, L * 0.33f, 0f, 0f, 0.1f, 0.1f, 0.1f, hideDk, Mat.EARTH, 0.3f)
            pr(Shapes.CONE, L, 0f, 0f, 0f, 0f, -90f, 0.05f, 0.25f, 0.05f, claw, Mat.HIDE, 0.7f)
        }
        // Membranes stretched between the fingers and back to the flank, with veins (torn: ragged holes)
        val w = g.rig.wingPts
        val o = side * 8 * 3
        fun px(i: Int) = w[o + i * 3]
        fun py(i: Int) = w[o + i * 3 + 1]
        fun pz(i: Int) = w[o + i * 3 + 2]
        val S = 0; val E = 1; val W = 2; val T0 = 3; val T1 = 4; val T2 = 5; val F = 6; val H = 7
        if (!torn) tri(px(W), py(W), pz(W), px(T0), py(T0), pz(T0), px(T1), py(T1), pz(T1), membrane)
        else {
            // A tear from the edge: two ragged pieces instead of one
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
        // Veins: thin ridges running out across each panel
        for ((a, b) in arrayOf(T0 to T1, T1 to T2, T2 to F)) {
            val mx = (px(a) + px(b)) * 0.5f; val my = (py(a) + py(b)) * 0.5f; val mz = (pz(a) + pz(b)) * 0.5f
            val sx = if (b == F) px(E) else px(W); val sy = if (b == F) py(E) else py(W); val sz = if (b == F) pz(E) else pz(W)
            val dx = mx - sx; val dy = my - sy; val dz = mz - sz
            val l = sqrt(dx * dx + dy * dy + dz * dz)
            if (l < 0.2f) continue
            st.reset()
            st.tr((sx + mx) / 2, (sy + my) / 2, (sz + mz) / 2)
            st.ry(deg(atan2(dx, dz))); st.rx(-deg(atan2(dy, sqrt(dx * dx + dz * dz))))
            if (g.mon.enraged && g.mon.state != WState.DEAD) {
                val gl = 0.7f + 0.3f * sin(g.time * 5f + side)
                glow(Shapes.BOX, 0f, 0f, 0f, 0.05f, 0.05f, l * 0.85f, 1.3f * gl, 0.4f * gl, 0.05f)
            } else p(Shapes.BOX, 0f, 0f, 0f, 0.05f, 0.05f, l * 0.85f, vein, Mat.HIDE, 0.2f)
        }
    }

    // ------------------------------------------------------------------ the severed tail, fire, life in the valley

    fun drawTail(s: Sink, g: Hunt) {
        sink = s
        val tp = g.tail ?: return
        val R = WyvernRig
        er = 0f; eg = 0f; eb = 0f; alpha = 1f
        st.reset()
        st.tr(tp.x, 0.32f, tp.z); st.ry(deg(tp.yaw))
        st.rz(-25f)
        val wig = if (tp.t < 4f) (1f - tp.t / 4f) else 0f
        p(Shapes.BLOB, 0f, 0f, 0f, R.TAIL_R[5] * 1.05f, R.TAIL_R[5] * 0.95f, 0.06f, flesh, Mat.HIDE, 0.6f)
        for (i in 5 until R.TAIL_N) {
            tailSegment(i)
            st.tr(0f, 0f, R.TAIL_LEN[i])
            st.ry(sin(g.time * 9f + i) * 14f * wig + 6f)
            st.rx(-2f)
        }
    }

    fun drawFire(s: Sink, g: Hunt) {
        sink = s
        alpha = 1f
        for (f in g.fireballs) {
            st.reset(); st.tr(f.x, f.y, f.z)
            er = 0f; eg = 0f; eb = 0f
            glow(Shapes.BALL, 0f, 0f, 0f, 0.42f, 0.42f, 0.42f, 2.2f, 1.6f, 0.7f)
            alpha = 0.55f
            val pulse = 1f + 0.12f * sin(g.time * 40f)
            glow(Shapes.BALL, 0f, 0f, 0f, 0.75f * pulse, 0.75f * pulse, 0.75f * pulse, 1.6f, 0.5f, 0.06f)
            alpha = 1f
        }
        for (fp in g.fires) {
            st.reset(); st.tr(fp.x, 0.03f, fp.z)
            val left = (1f - fp.t / fp.life).coerceIn(0f, 1f)
            alpha = (0.75f * left).coerceIn(0f, 1f) + 0.2f
            er = 0f; eg = 0f; eb = 0f
            p(Shapes.DISC, 0f, 0f, 0f, 2.3f, 1f, 2.3f, rgb(0x14100C), Mat.PLAIN, 0f)
            alpha = 0.5f * left
            glow(Shapes.DISC, 0f, 0.01f, 0f, 1.6f, 1f, 1.6f, 1.2f, 0.35f, 0.05f)
            alpha = 1f
        }
    }

    private val crow = rgb(0x16120F)
    private val ironC = rgb(0x2A2622)

    /** The braziers' burning hearts (flickering), and crows wheeling over the towers in the dusk. */
    fun drawLife(s: Sink, g: Hunt) {
        sink = s
        alpha = 1f; er = 0f; eg = 0f; eb = 0f
        val t = g.time
        for ((i, b) in Land.BRAZIERS.withIndex()) {
            val f = 0.8f + 0.2f * sin(t * 11f + i * 1.7f) * sin(t * 7.3f + i)
            st.reset(); st.tr(b[0], 1.62f, b[1])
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
