package com.wildmark.app

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** How a monster holds itself this moment (angles in degrees, distances in metres). */
class WPose {
    var crouch = 0f        // pelvis lowered
    var bodyPitch = 0f     // whole body tips nose-down (+) or rears up (-)
    var bodyRoll = 0f      // whole body tips onto its side (+ = onto its right)
    var chestPitch = 0f    // chest relative to the hips (+ down)
    var neckPitch = 0f     // extra bend spread down the neck (+ down)
    var neckYaw = 0f       // extra turn spread down the neck (+ to its left)
    var headPitch = 0f     // (+ down)
    var jaw = 0f           // 0 shut .. 1 wide open
    var tailPitch = 0f     // whole tail raised (+) or dropped
    var tailYaw = 0f       // tail curled to one side
    var wingOpen = 0f      // 0 folded along the body .. 1 spread wide (four-legged: front legs spread apart)
    var wingFlap = 0f      // arms raised (+) or beaten down (-) (four-legged: front legs raised forward)
    var wingFwd = 0f       // arms swept forward (roars, buffets) (four-legged: front legs reaching forward)
    var legL = 0f; var legR = 0f       // thighs swing forward (+)
    var kneeL = 0f; var kneeR = 0f     // extra bend at the knees
    var look = 1f          // how much the head follows the hunter
    var shake = 0f         // head shaking (roars)
    var stretch = 0f       // the neck drawn out long (0 normal .. 1 at full stretch)
    var armL = 0f; var armR = 0f       // four-legged: one front leg raised (a swipe), 0..1

    fun blendToward(o: WPose, k: Float) {
        fun l(a: Float, b: Float) = a + (b - a) * k
        crouch = l(crouch, o.crouch); bodyPitch = l(bodyPitch, o.bodyPitch); bodyRoll = l(bodyRoll, o.bodyRoll)
        chestPitch = l(chestPitch, o.chestPitch); neckPitch = l(neckPitch, o.neckPitch); neckYaw = l(neckYaw, o.neckYaw)
        headPitch = l(headPitch, o.headPitch); jaw = l(jaw, o.jaw); tailPitch = l(tailPitch, o.tailPitch); tailYaw = l(tailYaw, o.tailYaw)
        wingOpen = l(wingOpen, o.wingOpen); wingFlap = l(wingFlap, o.wingFlap); wingFwd = l(wingFwd, o.wingFwd)
        legL = l(legL, o.legL); legR = l(legR, o.legR); kneeL = l(kneeL, o.kneeL); kneeR = l(kneeR, o.kneeR)
        look = l(look, o.look); shake = l(shake, o.shake); stretch = l(stretch, o.stretch); armL = l(armL, o.armL); armR = l(armR, o.armR)
    }

    fun copyFrom(o: WPose) = blendToward(o, 1f)

    fun reset() {
        crouch = 0f; bodyPitch = 0f; bodyRoll = 0f; chestPitch = 0f; neckPitch = 0f; neckYaw = 0f; headPitch = 0f; jaw = 0f
        tailPitch = 0f; tailYaw = 0f; wingOpen = 0f; wingFlap = 0f; wingFwd = 0f; legL = 0f; legR = 0f; kneeL = 0f; kneeR = 0f
        look = 1f; shake = 0f; stretch = 0f; armL = 0f; armR = 0f
    }
}

/**
 * A monster's build: how long each bone is and how it carries itself. Each species has its own (a heavy pale cave
 * wyvern, a long-legged bird wyvern, a great fire wyvern, a wingless brute, a four-legged beast).
 */
class RigSpec(
    val pelvisH: Float,
    val neckLen: Float,
    /** How much longer the neck gets at full stretch (1 + this, times its length). */
    val stretch: Float,
    /** The neck's rest bend at each of its four joints. */
    val neckBase: FloatArray,
    val tailLen: FloatArray,
    val tailR: FloatArray,
    val thigh: Float, val shin: Float, val meta: Float,
    val arm: Float, val fore: Float, val finger: FloatArray,
    /** The whole beast is built at this size. */
    val scale: Float,
    val chestY: Float = 0.18f, val chestZ: Float = 2.3f,
    val neckY: Float = 0.22f, val neckZ: Float = 1.0f,
    val mouthY: Float = -0.08f, val mouthZ: Float = 2.25f,
    val tailY: Float = 0.12f, val tailZ: Float = -0.75f,
    val tailPitch0: Float = 10f, val tailPitchN: Float = 3.2f,
    val legX: Float = 0.85f, val legY: Float = -0.25f, val legZ: Float = 0.1f,
    val legSwing: Float = 24f, val legLift: Float = 30f,
    /** How much the hips roll and sway with each step, and the chest leans against it. */
    val waddle: Float = 3f, val sway: Float = 0f, val counter: Float = 0f,
    /** Four-legged: the "wing" bones are front legs instead (arm = upper leg, fore = lower leg, hand = paw). */
    val quad: Boolean = false,
    val shoulderX: Float = 0.72f, val shoulderY: Float = 0.58f, val shoulderZ: Float = 0.35f,
)

/**
 * A monster's skeleton: hips, chest, a four-part neck, head and jaw, a ten-part tail, two hind legs, and two wings
 * (arm, forearm, three fingers) or, for a four-legged beast, two front legs. Each bone is a matrix (local +z along
 * neck and tail, -y down the legs, +x out along the left wing; the right side is the left mirrored). The tail lags
 * and swings on its own, so it trails through turns. Proportions come from the [spec].
 */
class WyvernRig {
    var spec: RigSpec = Species.VORRUN_RIG
    val f = FloatArray(16 * FRAMES)
    /** Each neck bone's length this frame (it stretches for the long bite). */
    var neckLen = spec.neckLen
    /** Each tail joint's current bend (degrees), springing toward where the body wants it. */
    val tailYawNow = FloatArray(TAIL_N)
    val tailPitchNow = FloatArray(TAIL_N)
    private var lookYaw = 0f
    private var lookPitch = 0f
    private val tmp = MStack()
    /** World positions: per wing (0 left, 1 right) the shoulder, elbow, wrist, three finger tips, flank, hip. */
    val wingPts = FloatArray(2 * 8 * 3)
    /** World position of the mouth (its spit starts here). */
    val mouth = FloatArray(3)

    companion object {
        const val ROOT = 0; const val PELVIS = 1; const val CHEST = 2; const val NECK0 = 3; const val NECK_N = 4
        const val HEAD = 7; const val JAW = 8; const val TAIL0 = 9; const val TAIL_N = 10
        // Legs: hip (thigh), knee (shin), ankle (foot bone), toes; left then right
        const val LEG_L = 19; const val LEG_R = 23
        // Wings: arm, forearm, hand, three fingers; left then right (four-legged: upper leg, lower leg, paw, claws)
        const val WING_L = 27; const val WING_R = 33
        const val FRAMES = 39
    }

    private fun save(i: Int) = System.arraycopy(tmp.m, tmp.off, f, i * 16, 16)

    /**
     * Works out every bone. [walk] is the stride phase and [walkAmt] how hard it's walking (0..1.5); [turn] how fast
     * it's turning (radians a second, for the tail); [lookYawT]/[lookPitchT] where the head wants to look (degrees,
     * relative to the body); [limp] makes one leg drag.
     */
    fun evaluate(x: Float, y: Float, z: Float, yawRad: Float, p: WPose, walk: Float, walkAmt: Float, time: Float, dt: Float,
                 turn: Float, lookYawT: Float, lookPitchT: Float, limp: Float, tailCut: Boolean) {
        val sp = spec
        val s = tmp
        val wk = min(1.5f, walkAmt)
        val sn = sin(walk); val cs = cos(walk)
        // The head turns toward what it watches, smoothly, never past what a neck can do
        val ky = 1f - exp(-dt * 6f)
        lookYaw += ((lookYawT * p.look).coerceIn(-70f, 70f) - lookYaw) * ky
        lookPitch += ((lookPitchT * p.look).coerceIn(-25f, 35f) - lookPitch) * ky
        // Root
        s.reset()
        s.tr(x, y, z); s.ry(yawRad / M4.DEG); s.sc(sp.scale, sp.scale, sp.scale)
        s.rx(p.bodyPitch); s.rz(-p.bodyRoll)
        save(ROOT)
        // Hips: rolling (and swaying) from side to side with each step, more when limping; bobbing twice a stride
        val bob = 0.12f * wk * abs(sn) - 0.045f * wk
        s.push()
        s.tr(sn * sp.sway * wk, sp.pelvisH - p.crouch + bob, 0f)
        s.rz(sn * (sp.waddle + 6f * limp) * wk)
        save(PELVIS)
        // Chest and neck
        s.push()
        s.rx(p.chestPitch + 2f * wk * cs)
        s.rz(-sn * sp.counter * wk)
        s.tr(0f, sp.chestY, sp.chestZ)
        save(CHEST)
        s.push()
        s.tr(0f, sp.neckY, sp.neckZ)
        val shake = p.shake * sin(time * 38f)
        neckLen = sp.neckLen * (1f + p.stretch * sp.stretch)
        for (i in 0 until NECK_N) {
            s.ry((lookYaw + p.neckYaw) / NECK_N + shake * 0.6f - sn * sp.counter * 0.6f * wk)
            s.rx(sp.neckBase[i] + (p.neckPitch - lookPitch * 0.6f) / NECK_N + 2f * wk * sn)
            save(NECK0 + i)
            s.tr(0f, 0f, neckLen)
        }
        // Head: levels itself against the neck's bend, then its own tilt
        val neckSum = sp.neckBase.sum() + p.neckPitch - lookPitch * 0.6f
        s.rx(-neckSum + p.headPitch - lookPitch * 0.4f + shake * 1.2f)
        save(HEAD)
        M4.point(s.m, s.off, 0f, sp.mouthY, sp.mouthZ, mouth)
        s.push()
        s.tr(0f, -0.2f, 0.25f)
        s.rx(p.jaw * 38f)
        save(JAW)
        s.pop()
        s.pop() // chest
        s.pop() // pelvis level
        // Tail: each joint springs toward its target (wagging gently, swinging out through turns), the tip lagging most
        s.push()
        s.tr(0f, sp.tailY, sp.tailZ)
        s.ry(180f)
        for (i in 0 until TAIL_N) {
            val u = i / (TAIL_N - 1f)
            val wag = sin(time * 1.25f - i * 0.55f) * (2.2f + 3f * u) * (1f - 0.5f * min(1f, wk))
            val swing = (turn * (6f + 10f * u)).coerceIn(-14f, 14f)
            val ty = wag + swing - p.tailYaw / TAIL_N * 1.6f
            val tp = (if (i == 0) sp.tailPitch0 else sp.tailPitchN) - p.tailPitch / TAIL_N * 1.5f + sin(time * 0.9f - i * 0.4f) * 0.8f
            val k = 1f - exp(-dt * (9f - 5f * u))
            tailYawNow[i] += (ty - tailYawNow[i]) * k
            tailPitchNow[i] += (tp - tailPitchNow[i]) * k
            s.ry(tailYawNow[i])
            s.rx(tailPitchNow[i])
            save(TAIL0 + i)
            s.tr(0f, 0f, sp.tailLen[i])
        }
        s.pop()
        // Hind legs
        for (side in 0..1) {
            val sg = if (side == 0) 1f else -1f
            val ph = if (side == 0) walk else walk + 3.14159f
            val swing = sin(ph) * sp.legSwing * wk
            val lift = max(0f, cos(ph)) * sp.legLift * wk
            val limpK = if (side == 1) limp else 0f
            val leg = if (side == 0) p.legL else p.legR
            val knee = if (side == 0) p.kneeL else p.kneeR
            val base = if (side == 0) LEG_L else LEG_R
            s.push()
            s.tr(sg * sp.legX, sp.legY, sp.legZ)
            s.rx(-(30f + swing * (1f - limpK * 0.6f) + leg))
            save(base)
            s.tr(0f, -sp.thigh, 0f)
            s.rx(70f + lift + knee + limpK * 12f)
            save(base + 1)
            s.tr(0f, -sp.shin, 0f)
            s.rx(-(40f + lift * 0.4f + knee * 0.5f))
            save(base + 2)
            s.tr(0f, -sp.meta, 0f)
            // Toes stay level with the ground
            s.rx((30f + swing + leg) - (70f + lift + knee + limpK * 12f) + (40f + lift * 0.4f + knee * 0.5f) - lift * 0.5f)
            save(base + 3)
            s.pop()
        }
        s.pop() // root
        if (sp.quad) { frontLegs(p, walk, wk); return }
        // Wings (built for the left, mirrored for the right)
        val w = p.wingOpen
        fun lerp(a: Float, b: Float) = a + (b - a) * w
        for (side in 0..1) {
            val base = if (side == 0) WING_L else WING_R
            s.load(f, CHEST * 16)
            s.tr(if (side == 0) sp.shoulderX else -sp.shoulderX, sp.shoulderY, sp.shoulderZ)
            if (side == 1) s.sc(-1f, 1f, 1f)
            s.ry(lerp(62f, 8f) - p.wingFwd * 45f)
            s.rz(lerp(16f, 12f) + p.wingFlap)
            save(base)
            point(base, 0f, 0f, 0f, side, 0)
            s.tr(sp.arm, 0f, 0f)
            s.ry(lerp(-150f, -12f) + p.wingFwd * 20f)
            s.rz(lerp(-22f, -2f) + p.wingFlap * 0.35f)
            save(base + 1)
            point(base + 1, 0f, 0f, 0f, side, 1)
            s.tr(sp.fore, 0f, 0f)
            save(base + 2)
            point(base + 2, 0f, 0f, 0f, side, 2)
            for (k in 0 until 3) {
                s.push()
                s.ry(lerp(-158f + k * 7f, 22f + k * 26f))
                s.rz(lerp(-6f - k * 5f, -6f - k * 4f) - p.wingFlap * 0.45f)
                save(base + 3 + k)
                point(base + 3 + k, sp.finger[k], 0f, 0f, side, 3 + k)
                s.pop()
            }
            // Where the membrane meets the body: the flank behind the hips, and the top of the thigh
            M4.point(f, PELVIS * 16, if (side == 0) 0.9f else -0.9f, 0.35f, -0.6f, wingPts, (side * 8 + 6) * 3)
            M4.point(f, PELVIS * 16, if (side == 0) 0.8f else -0.8f, 0.6f, 0.9f, wingPts, (side * 8 + 7) * 3)
        }
    }

    /**
     * A four-legged beast's front legs, on the wing bones: shoulder to elbow (arm), elbow to wrist (fore), the paw
     * (hand), its claws (fingers, at the paw). They step opposite the hind legs on the same side; one can be raised for
     * a swipe ([WPose.armL]/[WPose.armR]) and both reach forward or rise for a slam ([WPose.wingFwd]/[WPose.wingFlap]).
     */
    private fun frontLegs(p: WPose, walk: Float, wk: Float) {
        val sp = spec
        val s = tmp
        for (side in 0..1) {
            val sg = if (side == 0) 1f else -1f
            val base = if (side == 0) WING_L else WING_R
            val ph = if (side == 0) walk + 3.14159f else walk
            val swing = sin(ph) * sp.legSwing * wk
            val lift = max(0f, cos(ph)) * sp.legLift * wk
            val raise = (if (side == 0) p.armL else p.armR)
            s.load(f, CHEST * 16)
            s.tr(sg * sp.shoulderX * (1f + 0.3f * p.wingOpen), sp.shoulderY, sp.shoulderZ)
            s.rz(sg * 18f * p.wingOpen)
            val shoulder = swing + p.wingFwd * 50f + p.wingFlap * 70f + raise * 95f
            val elbow = lift * 0.9f - raise * 25f + p.wingFlap * 20f
            s.rx(-shoulder)
            save(base)
            s.tr(0f, -sp.arm, 0f)
            s.rx(elbow)
            save(base + 1)
            s.tr(0f, -sp.fore, 0f)
            // The paw kept flat to the ground (curled a little as it lifts, claws out when raised)
            s.rx(shoulder - elbow + lift * 0.3f - raise * 30f)
            save(base + 2)
            for (k in 0 until 3) save(base + 3 + k)
        }
    }

    private fun point(frame: Int, x: Float, y: Float, z: Float, side: Int, idx: Int) =
        M4.point(f, frame * 16, x, y, z, wingPts, (side * 8 + idx) * 3)

    /** World position of local point (x, y, z) on bone [frame]. */
    fun at(frame: Int, x: Float, y: Float, z: Float, out: FloatArray, oo: Int = 0) = M4.point(f, frame * 16, x, y, z, out, oo)
}
