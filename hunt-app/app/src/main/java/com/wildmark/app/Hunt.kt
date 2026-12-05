package com.wildmark.app

import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Touch input: written by the screen's thread, read by the game's. */
class Input {
    @Volatile var moveX = 0f
    @Volatile var moveY = 0f
    /** The shield is up while the BLOCK button is held. */
    @Volatile var blockHeld = false
    private val drag = java.util.concurrent.atomic.AtomicReference(0f)
    val attack = AtomicInteger(); val heavy = AtomicInteger(); val roll = AtomicInteger(); val heal = AtomicInteger(); val lock = AtomicInteger()
    fun addDrag(d: Float) { while (true) { val v = drag.get(); if (drag.compareAndSet(v, v + d)) return } }
    fun takeDrag(): Float = drag.getAndSet(0f)
    fun clear() { attack.set(0); heavy.set(0); roll.set(0); heal.set(0); lock.set(0); takeDrag(); moveX = 0f; moveY = 0f; blockHeld = false }
}

fun wrapAngle(a: Float): Float {
    var v = a
    while (v > PI) v -= (2 * PI).toFloat()
    while (v < -PI) v += (2 * PI).toFloat()
    return v
}

private fun ease(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

/** The ruined courtyard: its size, where the knight comes in, the broken columns and the braziers. */
object Land {
    const val R = 44f
    val START = floatArrayOf(0f, -28f)
    /** Columns you can't pass through: x, z, radius, height (a dragon charging into one is dazed). */
    val TREES = run {
        val list = ArrayList<FloatArray>()
        for (i in 0 until 10) {
            if (i == 5) continue // (the way in from the gate stays open)
            val a = (i / 10.0 * 2 * PI + PI / 10).toFloat()
            list.add(floatArrayOf(sin(a) * 34f, cos(a) * 34f, 1.35f, if (i % 3 == 1) 4.5f else 11f))
        }
        list.toTypedArray()
    }
    /** Braziers burning round the courtyard (their fire lights the fight): x, z. */
    val BRAZIERS = Array(8) { i -> val a = (i / 8.0 * 2 * PI).toFloat(); floatArrayOf(sin(a) * 41.5f, cos(a) * 41.5f) }
}

enum class HState { IDLE, SWING, ROLL, DRINK, BLOCK, FLINCH, KNOCK, EARS, STAGGER, DEAD }

/** One swing of the sword: when it lands, how hard, how far it reaches and how wide (radians either side), and its cost. */
class Swing(val len: Float, val hit0: Float, val hit1: Float, val mv: Float, val reach: Float, val arc: Float, val hMin: Float, val hMax: Float,
            val step: Float, val chain: Float, val cost: Float)

class Hunter {
    var x = Land.START[0]; var z = Land.START[1]; var yaw = 0f
    var vx = 0f; var vz = 0f
    var hp = MAX_HP
    var stamina = MAX_STAMINA; var staminaDelay = 0f
    var flasks = FLASKS
    var state = HState.IDLE; var t = 0f
    var swing = 0
    var hits = 0
    var healLeft = 0f
    var walkPhase = 0f; var speedNow = 0f
    var hurtFlash = 0f
    var stunLen = 0.5f
    /** Pushed back behind the shield by a blow (seconds left). */
    var blockStun = 0f

    companion object {
        const val MAX_HP = 160f
        const val MAX_STAMINA = 100f
        const val FLASKS = 6
        const val FLASK_HEAL = 58f
        const val RADIUS = 0.45f
        const val LIGHT1 = 0; const val LIGHT2 = 1; const val LIGHT3 = 2; const val HEAVY = 3
        val SWINGS = arrayOf(
            Swing(0.62f, 0.22f, 0.32f, 30f, 2.7f, 1.1f, 0.2f, 2.8f, 0.7f, 0.38f, 16f),   // slash, right to left
            Swing(0.62f, 0.22f, 0.32f, 30f, 2.7f, 1.1f, 0.2f, 2.8f, 0.7f, 0.38f, 16f),   // slash back, left to right
            Swing(0.82f, 0.32f, 0.42f, 42f, 2.9f, 0.6f, 0f, 3.6f, 0.9f, 0.55f, 20f),     // overhead finisher
            Swing(1.1f, 0.52f, 0.66f, 78f, 3.1f, 0.75f, 0f, 4.0f, 1.3f, 0.85f, 32f))     // heavy: a leaping smash
    }
}

enum class WState { INTRO, ROAR, IDLE, MOVE, FLINCH, TOPPLE, DEAD }

class Monster {
    var x = 0f; var y = 30f; var z = 34f; var yaw = PI.toFloat()
    var hp = MAX_HP
    var state = WState.INTRO; var t = 0f
    var move = -1; var side = 1f
    var cooldown = 1f
    var phase2 = false
    var hitMask = 0
    var walkPhase = 0f; var walkAmt = 0f; var turnRate = 0f
    var hurtFlash = 0f
    var tx = 0f; var tz = 0f
    var fromX = 0f; var fromZ = 0f
    var shots = 0
    var trip = false
    var downLen = 4f
    var lastMove = -1
    var turnTo = 0f
    var flyCd = 18f
    var tick = 0f
    var sub = 0
    val partDmg = FloatArray(PARTS)
    val flinchDmg = FloatArray(PARTS)
    var legTopple = 380f
    var headBroken = false; var tailCut = false
    val wingTorn = BooleanArray(2)

    val enraged get() = phase2

    companion object {
        const val MAX_HP = 4000f
        const val NAME = "Kaelos"
        const val TITLE = "the Ember Dragon"
        const val HEAD = 0; const val NECK = 1; const val BODY = 2; const val WING_L = 3; const val WING_R = 4; const val LEGS = 5; const val TAIL = 6
        const val PARTS = 7
        /** How well the sword bites each part. */
        val HITZONE = floatArrayOf(1.25f, 0.9f, 0.72f, 0.8f, 0.85f, 0.85f, 1.0f)
        const val BITE = 0; const val BITE2 = 1; const val SPIN = 2; const val CHARGE = 3; const val FIRE = 4; const val FIRE3 = 5
        const val HOP_FIRE = 6; const val HIP = 7; const val POUNCE = 8; const val FLY = 9; const val BREATH = 10; const val TURN = 11
        const val MOVES = 12
        val MOVE_LEN = floatArrayOf(1.3f, 2.0f, 2.4f, 3.7f, 2.0f, 3.1f, 2.1f, 1.45f, 1.9f, 8.2f, 3.6f, 0.9f)
    }
}

class Spark(var x: Float, var y: Float, var z: Float, var vx: Float, var vy: Float, var vz: Float, var life: Float, val kind: Int) {
    val maxLife = life
}

class Fireball(var x: Float, var y: Float, var z: Float, var vx: Float, var vy: Float, var vz: Float) { var t = 0f }
class FirePatch(val x: Float, val z: Float, val life: Float = 4f) { var t = 0f; var tick = 0f }
class Note(val text: String, val color: Int) { var t = 0f }
class TailPiece(val x: Float, val z: Float, val yaw: Float) { var t = 0f }

/**
 * The fight: one knight, one dragon, a ruined castle courtyard at dusk. No Android code, so it can be checked and
 * played by a test knight anywhere. The phone calls [update] once a frame and draws what it finds here.
 */
class Hunt(seed: Int = 1) {
    val rnd = Random(seed)
    val input = Input()
    var hunter = Hunter()
    var mon = Monster()
    val rig = WyvernRig()
    val pose = WPose()
    private val want = WPose()
    var time = 0f
    var mode = MODE_TITLE
    var fightT = 0f
    var result = 0
    var resultT = 0f
    @Volatile var paused = false

    val sparks = ArrayList<Spark>()
    val fireballs = ArrayList<Fireball>()
    val fires = ArrayList<FirePatch>()
    val notes = ArrayList<Note>()
    var tail: TailPiece? = null
    /** The dragon's name across the screen as it first roars (seconds shown, -1 = not showing). */
    var introCard = -1f
    /** The boss bar shows from the first roar on. */
    var barShown = false
    /** Damage dealt in the last few seconds (shown by the boss bar), and how long since the last blow landed. */
    var comboDmg = 0f; var comboT = 9f
    private var stopT = 0f; private var slowT = 0f; private var slowK = 1f
    var flash = 0f
    val dmgBy = FloatArray(16)

    // Camera
    var camYaw = 0f
    var locked = false
    var camX = 0f; var camY = 3f; var camZ = -40f
    var lookX = 0f; var lookY = 1.5f; var lookZ = -30f
    var shake = 0f

    // Hit spheres on the dragon (from the skeleton, every frame)
    val hsN get() = hsCount
    private var hsCount = 0
    val hsX = FloatArray(32); val hsY = FloatArray(32); val hsZ = FloatArray(32); val hsR = FloatArray(32); val hsP = IntArray(32)
    private val tmp3 = FloatArray(3)

    private val evKind = IntArray(128); private val evPos = FloatArray(128 * 3)
    private var evHead = 0; private var evTail = 0

    companion object {
        const val MODE_TITLE = 0; const val MODE_HUNT = 1
        const val RESULT_NONE = 0; const val RESULT_WON = 1; const val RESULT_FAILED = 2
        // Event kinds (sounds and vibration)
        const val E_SWING = 0; const val E_HIT = 1; const val E_HIT_WEAK = 2; const val E_BLOCK = 3; const val E_ROLL = 4
        const val E_STOMP = 5; const val E_ROAR = 6; const val E_BITE = 7; const val E_WING = 8; const val E_FIRE = 9
        const val E_BOOM = 10; const val E_HURT = 11; const val E_KNOCK = 12; const val E_DRINK = 13; const val E_BREAK = 14
        const val E_TAILCUT = 15; const val E_TOPPLE = 16; const val E_GUARDBREAK = 17; const val E_COMPLETE = 18; const val E_FAILED = 19
        const val E_DIE = 20; const val E_PHASE = 21; const val E_HEAVY = 22; const val E_LAND = 23; const val E_CRASH = 24
        const val E_BREATH = 25; const val E_GROWL = 26; const val E_INHALE = 27; const val E_STEP = 28; const val E_SPIN = 29
        const val EVENTS = 30
        // Particle kinds
        const val P_SPARK = 0; const val P_EMBER = 1; const val P_DUST = 2; const val P_SMOKE = 3; const val P_ASH = 4
        const val P_DROP = 5; const val P_FLAME = 6; const val P_LEAF = 7; const val P_HEAL = 8; const val P_STAR = 9
        const val P_BLOOD = 12
    }

    fun event(kind: Int, x: Float, y: Float, z: Float) {
        val n = (evHead + 1) % evKind.size
        if (n == evTail) return
        evKind[evHead] = kind; evPos[evHead * 3] = x; evPos[evHead * 3 + 1] = y; evPos[evHead * 3 + 2] = z
        evHead = n
    }

    fun nextEvent(pos: FloatArray): Int {
        if (evTail == evHead) return -1
        val k = evKind[evTail]
        pos[0] = evPos[evTail * 3]; pos[1] = evPos[evTail * 3 + 1]; pos[2] = evPos[evTail * 3 + 2]
        evTail = (evTail + 1) % evKind.size
        return k
    }

    fun note(text: String, color: Int = 0xFFF2E6C8.toInt()) { notes.add(Note(text, color)); if (notes.size > 3) notes.removeAt(0) }

    fun startHunt() {
        hunter = Hunter()
        mon = Monster()
        sparks.clear(); fireballs.clear(); fires.clear(); notes.clear()
        tail = null; introCard = -1f; barShown = false; comboDmg = 0f; comboT = 9f
        mode = MODE_HUNT; fightT = 0f; result = RESULT_NONE; resultT = 0f
        camYaw = 0f; locked = false
        camX = hunter.x; camY = 3f; camZ = hunter.z - 7f
        input.clear()
        paused = false
        stopT = 0f; slowT = 0f
        pose.reset(); want.reset()
        for (i in 0 until WyvernRig.TAIL_N) { rig.tailYawNow[i] = 0f; rig.tailPitchNow[i] = 0f }
        for (i in dmgBy.indices) dmgBy[i] = 0f
    }

    /** Back to the title: the dragon wheeling high over the castle. */
    fun toTitle() {
        hunter = Hunter(); mon = Monster()
        sparks.clear(); fireballs.clear(); fires.clear(); notes.clear()
        tail = null; introCard = -1f; barShown = false
        mode = MODE_TITLE; result = RESULT_NONE; resultT = 0f; paused = false; locked = false
        input.clear()
    }

    // ------------------------------------------------------------------ main step

    fun update(dtIn: Float) {
        val raw = min(dtIn, 1f / 20f)
        if (paused && mode == MODE_HUNT) { updateCamera(0f); return }
        var k = 1f
        if (stopT > 0f) { stopT -= raw; k = 0.08f }
        else if (slowT > 0f) { slowT -= raw; k = slowK }
        val dt = raw * k
        time += dt
        flash = max(0f, flash - raw * 3f)
        if (mode == MODE_TITLE) {
            camYaw += raw * 0.05f
            titleDragon(dt)
            poseAndRig(dt)
            updateParticles(dt)
            updateCamera(raw)
            return
        }
        if (result == RESULT_NONE) fightT += dt
        updateHunter(dt)
        updateMonster(dt)
        poseAndRig(dt)
        collide()
        updateFire(dt)
        updateParticles(dt)
        updateCamera(raw)
        for (n in notes) n.t += raw
        notes.removeAll { it.t > 3.2f }
        if (introCard >= 0f) { introCard += raw; if (introCard > 4.5f) introCard = -1f }
        comboT += raw
        if (comboT > 2.5f) comboDmg = 0f
        tail?.let { it.t += dt }
        if (result != RESULT_NONE) resultT += raw
    }

    // ------------------------------------------------------------------ the knight

    private var bufAttack = 0f; private var bufHeavy = 0f; private var bufRoll = 0f; private var bufHeal = 0f

    private fun useStamina(h: Hunter, a: Float): Boolean {
        if (h.stamina <= 0f) return false
        h.stamina = max(-20f, h.stamina - a); h.staminaDelay = 0.6f
        return true
    }

    val invulnerable: Boolean get() {
        val h = hunter
        return when (h.state) {
            HState.ROLL -> h.t in 0.04f..0.42f
            HState.KNOCK -> h.t > 0.3f
            HState.DEAD -> true
            else -> false
        } || mon.state == WState.INTRO
    }

    private fun updateHunter(dt: Float) {
        val h = hunter
        h.t += dt
        h.hurtFlash = max(0f, h.hurtFlash - dt * 3f)
        if (input.attack.getAndSet(0) > 0) bufAttack = 0.35f
        if (input.heavy.getAndSet(0) > 0) bufHeavy = 0.35f
        if (input.roll.getAndSet(0) > 0) bufRoll = 0.3f
        if (input.heal.getAndSet(0) > 0) bufHeal = 0.3f
        if (input.lock.getAndSet(0) > 0) locked = !locked && mon.state != WState.DEAD
        bufAttack -= dt; bufHeavy -= dt; bufRoll -= dt; bufHeal -= dt
        if (mon.state == WState.DEAD) locked = false

        if (h.staminaDelay > 0f) h.staminaDelay -= dt
        else if (h.state != HState.ROLL && h.state != HState.SWING)
            h.stamina = min(Hunter.MAX_STAMINA, h.stamina + (when (h.state) { HState.BLOCK -> 14f; HState.DRINK -> 16f; else -> 40f }) * dt)
        if (h.blockStun > 0f) h.blockStun -= dt
        if (h.healLeft > 0f) { val a = min(h.healLeft, 90f * dt); h.healLeft -= a; h.hp = min(Hunter.MAX_HP, h.hp + a) }
        if (h.state == HState.DEAD) {
            h.vx *= 0.9f; h.vz *= 0.9f; h.x += h.vx * dt; h.z += h.vz * dt
            if (h.t > 2.4f && result == RESULT_NONE) { result = RESULT_FAILED; resultT = 0f; event(E_FAILED, h.x, 1f, h.z) }
            return
        }

        val fx = sin(camYaw); val fz = cos(camYaw)
        val rx = -fz; val rz = fx
        var mx = input.moveX; var my = input.moveY
        val ml = sqrt(mx * mx + my * my)
        if (ml > 1f) { mx /= ml; my /= ml }
        val wx = rx * mx + fx * my; val wz = rz * mx + fz * my
        val stick = min(1f, ml)
        val m = mon
        val monYaw = atan2(m.x - h.x, m.z - h.z)
        val dist = distTo()
        val near = dist < 14f && m.state != WState.DEAD

        // Free to act: standing, or behind the shield once a blow's push-back is over
        val free = h.state == HState.IDLE || (h.state == HState.BLOCK && h.blockStun <= 0f)
        if (free) {
            when {
                bufRoll > 0f && useStamina(h, 22f) -> startRoll(h, wx, wz, stick)
                bufHeavy > 0f && useStamina(h, Hunter.SWINGS[Hunter.HEAVY].cost) -> startSwing(h, Hunter.HEAVY, monYaw, near, wx, wz, stick)
                bufAttack > 0f && useStamina(h, Hunter.SWINGS[Hunter.LIGHT1].cost) -> startSwing(h, Hunter.LIGHT1, monYaw, near, wx, wz, stick)
                bufHeal > 0f && h.flasks > 0 -> { bufHeal = 0f; h.state = HState.DRINK; h.t = 0f; h.flasks-- }
            }
        }
        if (h.state == HState.IDLE && input.blockHeld && h.stamina > 0f) { h.state = HState.BLOCK; h.t = 0f; h.blockStun = 0f }
        else if (h.state == HState.BLOCK && !input.blockHeld && h.blockStun <= 0f) { h.state = HState.IDLE; h.t = 0f }

        var speed = 0f
        when (h.state) {
            HState.IDLE -> {
                speed = 5.4f * stick
                if (stick > 0.05f) {
                    val wantYaw = if (locked) monYaw else atan2(wx, wz)
                    h.yaw += wrapAngle(wantYaw - h.yaw) * min(1f, dt * 13f)
                } else if (locked) h.yaw += wrapAngle(monYaw - h.yaw) * min(1f, dt * 8f)
            }
            HState.BLOCK -> {
                if (h.blockStun > 0f) { h.vx *= 1f - min(1f, dt * 6f); h.vz *= 1f - min(1f, dt * 6f) }
                else {
                    speed = 2.2f * stick
                    if (locked) h.yaw += wrapAngle(monYaw - h.yaw) * min(1f, dt * 9f)
                    else if (stick > 0.05f) h.yaw += wrapAngle(atan2(wx, wz) - h.yaw) * min(1f, dt * 6f)
                }
            }
            HState.SWING -> updateSwing(h, dt, monYaw, near, wx, wz, stick)
            HState.ROLL -> {
                val k = (1f - h.t / 0.6f).coerceAtLeast(0f)
                val sp = 9.4f * sqrt(k)
                h.vx = sin(h.yaw) * sp; h.vz = cos(h.yaw) * sp
                if (h.t >= 0.6f) { h.state = HState.IDLE; h.t = 0f }
            }
            HState.DRINK -> {
                speed = 1.3f * stick
                if (stick > 0.05f) h.yaw += wrapAngle(atan2(wx, wz) - h.yaw) * min(1f, dt * 5f)
                if (h.t > 0.62f && h.t - dt <= 0.62f) {
                    h.healLeft += Hunter.FLASK_HEAL; event(E_DRINK, h.x, 1f, h.z)
                    repeat(18) { sparks.add(Spark(h.x, 0.6f + rnd.nextFloat(), h.z, (rnd.nextFloat() - 0.5f) * 1.4f, 1f + rnd.nextFloat() * 1.6f, (rnd.nextFloat() - 0.5f) * 1.4f, 1f, P_HEAL)) }
                }
                if (h.t >= 1.35f) { h.state = HState.IDLE; h.t = 0f }
            }
            HState.FLINCH, HState.STAGGER, HState.EARS -> {
                h.vx *= 1f - min(1f, dt * 6f); h.vz *= 1f - min(1f, dt * 6f)
                if (h.t >= h.stunLen) { h.state = HState.IDLE; h.t = 0f }
            }
            HState.KNOCK -> {
                val drag = if (h.t < 0.45f) 1.5f else 8f
                h.vx *= 1f - min(1f, dt * drag); h.vz *= 1f - min(1f, dt * drag)
                if (h.t > 0.75f && bufRoll > 0f && useStamina(h, 22f)) startRoll(h, wx, wz, stick)
                else if (h.t >= h.stunLen) { h.state = HState.IDLE; h.t = 0f }
            }
            HState.DEAD -> {}
        }
        if (h.state == HState.IDLE || h.state == HState.DRINK || h.state == HState.BLOCK && h.blockStun <= 0f) {
            val tx = if (stick > 0.05f) wx / max(stick, 0.001f) * speed else 0f
            val tz = if (stick > 0.05f) wz / max(stick, 0.001f) * speed else 0f
            val kk = min(1f, dt * 11f)
            h.vx += (tx - h.vx) * kk; h.vz += (tz - h.vz) * kk
        } else if (h.state == HState.SWING) {
            h.vx *= 1f - min(1f, dt * 10f); h.vz *= 1f - min(1f, dt * 10f)
        }
        h.x += h.vx * dt; h.z += h.vz * dt
        h.speedNow = sqrt(h.vx * h.vx + h.vz * h.vz)
        val prevPhase = h.walkPhase
        h.walkPhase += h.speedNow * dt * 2.2f
        if ((prevPhase / PI.toFloat()).toInt() != (h.walkPhase / PI.toFloat()).toInt() && h.speedNow > 1f) {
            event(E_STEP, h.x, 0f, h.z)
            if (h.speedNow > 4f && rnd.nextFloat() < 0.5f) sparks.add(Spark(h.x, 0.05f, h.z, (rnd.nextFloat() - 0.5f) * 0.6f, 0.4f, (rnd.nextFloat() - 0.5f) * 0.6f, 0.7f, P_DUST))
        }
    }

    private fun startRoll(h: Hunter, wx: Float, wz: Float, stick: Float) {
        bufRoll = 0f
        h.yaw = if (stick > 0.15f) atan2(wx, wz) else h.yaw
        h.state = HState.ROLL; h.t = 0f
        event(E_ROLL, h.x, 0.3f, h.z)
    }

    private fun startSwing(h: Hunter, id: Int, monYaw: Float, near: Boolean, wx: Float, wz: Float, stick: Float) {
        if (id == Hunter.HEAVY) bufHeavy = 0f else bufAttack = 0f
        h.state = HState.SWING; h.swing = id; h.t = 0f; h.hits = 0
        h.yaw = when {
            locked || near -> monYaw
            stick > 0.2f -> atan2(wx, wz)
            else -> h.yaw
        }
        // Pushing the stick well away from the dragon swings that way instead
        if (near && !locked && stick > 0.3f) { val a = atan2(wx, wz); if (abs(wrapAngle(a - monYaw)) > 1.2f) h.yaw = a }
        event(if (id == Hunter.HEAVY) E_HEAVY else E_SWING, h.x, 1.2f, h.z)
    }

    private fun updateSwing(h: Hunter, dt: Float, monYaw: Float, near: Boolean, wx: Float, wz: Float, stick: Float) {
        val sw = Hunter.SWINGS[h.swing]
        if (h.t < sw.hit1) { val sp = sw.step / max(0.1f, sw.hit1); h.x += sin(h.yaw) * sp * dt; h.z += cos(h.yaw) * sp * dt }
        if (h.hits and 1 == 0 && h.t >= sw.hit0 && h.t <= sw.hit1) { if (swingHit(h, sw)) h.hits = h.hits or 1 }
        // The heavy smash lands with a burst of dust and sparks whether it hits or not
        if (h.swing == Hunter.HEAVY && h.t >= sw.hit0 && h.t - dt < sw.hit0) {
            val px = h.x + sin(h.yaw) * 1.6f; val pz = h.z + cos(h.yaw) * 1.6f
            repeat(16) { val a = rnd.nextFloat() * 6.283f; sparks.add(Spark(px, 0.1f, pz, sin(a) * 3f, 0.6f + rnd.nextFloat(), cos(a) * 3f, 0.9f, P_DUST)) }
            repeat(10) { sparks.add(Spark(px, 0.1f, pz, (rnd.nextFloat() - 0.5f) * 5f, 2f + rnd.nextFloat() * 3f, (rnd.nextFloat() - 0.5f) * 5f, 0.4f, P_SPARK)) }
            shake = max(shake, 0.14f)
            event(E_STOMP, px, 0f, pz)
        }
        if (h.t >= sw.chain) {
            when {
                bufRoll > 0f && useStamina(h, 22f) -> startRoll(h, wx, wz, stick)
                bufHeavy > 0f && useStamina(h, Hunter.SWINGS[Hunter.HEAVY].cost) -> startSwing(h, Hunter.HEAVY, monYaw, near, wx, wz, stick)
                bufAttack > 0f && h.swing < Hunter.LIGHT3 && useStamina(h, Hunter.SWINGS[h.swing + 1].cost) -> startSwing(h, h.swing + 1, monYaw, near, wx, wz, stick)
                bufAttack > 0f && h.swing >= Hunter.LIGHT3 && useStamina(h, Hunter.SWINGS[Hunter.LIGHT1].cost) -> startSwing(h, Hunter.LIGHT1, monYaw, near, wx, wz, stick)
            }
        }
        if (h.state == HState.SWING && h.t >= sw.len) { h.state = HState.IDLE; h.t = 0f }
    }

    /** The blade meets the dragon: finds the part it bites, and how hard. True if it hit anything. */
    private fun swingHit(h: Hunter, sw: Swing): Boolean {
        val m = mon
        if (m.state == WState.DEAD || m.state == WState.INTRO || hsCount == 0) return false
        val sweetX = h.x + sin(h.yaw) * 1.9f; val sweetZ = h.z + cos(h.yaw) * 1.9f
        var best = -1; var bestD = 1e9f
        for (i in 0 until hsCount) {
            val dx = hsX[i] - h.x; val dz = hsZ[i] - h.z
            val d = sqrt(dx * dx + dz * dz)
            if (d - hsR[i] > sw.reach) continue
            if (hsY[i] - hsR[i] > sw.hMax || hsY[i] + hsR[i] < sw.hMin) continue
            if (d > hsR[i]) {
                val ang = abs(wrapAngle(atan2(dx, dz) - h.yaw))
                if (ang - atan2(hsR[i], d) > sw.arc) continue
            }
            val sx = hsX[i] - sweetX; val sz = hsZ[i] - sweetZ; val sy = hsY[i] - 1.5f
            val score = sx * sx + sz * sz + sy * sy * 0.5f - hsR[i] * hsR[i]
            if (score < bestD) { bestD = score; best = i }
        }
        if (best < 0) return false
        val part = hsP[best]
        var dmg = sw.mv * Monster.HITZONE[part]
        if (m.state == WState.TOPPLE) dmg *= 1.3f
        val weak = part == Monster.HEAD || m.state == WState.TOPPLE
        damageMonster(dmg, part, hsX[best], hsY[best], hsZ[best])
        stopT = if (h.swing == Hunter.HEAVY) 0.085f else if (weak) 0.06f else 0.045f
        event(if (weak || h.swing == Hunter.HEAVY) E_HIT_WEAK else E_HIT, hsX[best], hsY[best], hsZ[best])
        repeat(if (weak) 14 else 9) { sparks.add(Spark(hsX[best], hsY[best], hsZ[best], (rnd.nextFloat() - 0.5f) * 7f, rnd.nextFloat() * 5f, (rnd.nextFloat() - 0.5f) * 7f, 0.3f + rnd.nextFloat() * 0.3f, P_SPARK)) }
        repeat(if (weak) 7 else 4) { sparks.add(Spark(hsX[best], hsY[best], hsZ[best], (rnd.nextFloat() - 0.5f) * 3f, rnd.nextFloat() * 2f, (rnd.nextFloat() - 0.5f) * 3f, 0.6f, P_BLOOD)) }
        shake = max(shake, if (h.swing == Hunter.HEAVY) 0.18f else 0.09f)
        return true
    }

    /** One of the dragon's blows reaches the knight. [heavy] throws you down; [fire] partly burns through the shield. */
    private fun hurtHunter(dmg0: Float, fromX: Float, fromZ: Float, heavy: Boolean, fire: Boolean = false): Boolean {
        val h = hunter
        if (h.state == HState.DEAD || result != RESULT_NONE) return false
        if (invulnerable) return false
        val dmg = dmg0 * (if (mon.phase2) 1.15f else 1f)
        dmgBy[(mon.move + 1).coerceIn(0, 12)] += dmg
        // Behind the shield, and facing the blow?
        if (h.state == HState.BLOCK && facing(h, fromX, fromZ)) { blocked(h, dmg, fromX, fromZ, heavy, fire); return true }
        h.hp -= dmg
        h.hurtFlash = 1f
        shake = max(shake, if (heavy) 0.45f else 0.25f)
        val dx = h.x - fromX; val dz = h.z - fromZ
        val l = sqrt(dx * dx + dz * dz).coerceAtLeast(0.01f)
        repeat(8) { sparks.add(Spark(h.x, 1.1f, h.z, (rnd.nextFloat() - 0.5f) * 4f, rnd.nextFloat() * 3f, (rnd.nextFloat() - 0.5f) * 4f, 0.45f, P_BLOOD)) }
        if (h.hp <= 0f) { die(dx / l, dz / l); return true }
        if (heavy) {
            h.state = HState.KNOCK; h.t = 0f; h.stunLen = 1.5f
            h.vx = dx / l * 8.5f; h.vz = dz / l * 8.5f; h.yaw = atan2(-dx, -dz)
            event(E_KNOCK, h.x, 0.5f, h.z)
        } else {
            h.state = HState.FLINCH; h.t = 0f; h.stunLen = 0.5f
            h.vx = dx / l * 5f; h.vz = dz / l * 5f
            event(E_HURT, h.x, 1f, h.z)
        }
        return true
    }

    private fun facing(h: Hunter, fromX: Float, fromZ: Float): Boolean {
        val dx = fromX - h.x; val dz = fromZ - h.z
        if (dx * dx + dz * dz < 0.36f) return true
        return abs(wrapAngle(atan2(dx, dz) - h.yaw)) < 1.6f
    }

    /** A blow caught on the shield: it costs stamina and a little health; with no stamina left the guard breaks. */
    private fun blocked(h: Hunter, dmg: Float, fromX: Float, fromZ: Float, heavy: Boolean, fire: Boolean) {
        h.stamina -= dmg * (if (heavy) 1.9f else 1.4f)
        h.staminaDelay = 0.9f
        val broke = h.stamina <= 0f
        if (broke) h.stamina = max(-20f, h.stamina)
        h.hp -= dmg * (if (broke) 0.5f else if (fire) 0.35f else 0.12f)
        h.hurtFlash = if (broke) 0.8f else 0.25f
        val dx = h.x - fromX; val dz = h.z - fromZ
        val l = sqrt(dx * dx + dz * dz).coerceAtLeast(0.01f)
        val push = if (broke) 6f else if (heavy) 5f else 3.4f
        h.vx = dx / l * push; h.vz = dz / l * push
        val sx = h.x + sin(h.yaw) * 0.5f; val sz = h.z + cos(h.yaw) * 0.5f
        repeat(if (broke) 22 else 14) { sparks.add(Spark(sx, 1.15f + rnd.nextFloat() * 0.4f, sz, (rnd.nextFloat() - 0.5f) * 5f + sin(h.yaw) * 2f, 1f + rnd.nextFloat() * 3f, (rnd.nextFloat() - 0.5f) * 5f + cos(h.yaw) * 2f, 0.35f, P_SPARK)) }
        shake = max(shake, if (broke) 0.4f else 0.22f)
        if (h.hp <= 0f) { die(dx / l, dz / l); return }
        if (broke) {
            event(E_GUARDBREAK, h.x, 1.2f, h.z)
            h.state = HState.STAGGER; h.t = 0f; h.stunLen = 1.1f; h.blockStun = 0f
        } else {
            event(E_BLOCK, h.x, 1.2f, h.z)
            h.blockStun = if (heavy) 0.55f else 0.3f
        }
    }

    private fun die(dx: Float, dz: Float) {
        val h = hunter
        h.hp = 0f; h.state = HState.DEAD; h.t = 0f; h.healLeft = 0f
        h.vx = dx * 5f; h.vz = dz * 5f
        locked = false
        event(E_DIE, h.x, 1f, h.z)
    }

    // ------------------------------------------------------------------ the dragon

    private fun rate(): Float = if (mon.phase2) 1.15f else 1f

    private fun damageMonster(dmg: Float, part: Int, x: Float, y: Float, z: Float) {
        val m = mon
        m.hp -= dmg
        m.hurtFlash = 1f
        comboDmg += dmg; comboT = 0f
        m.partDmg[part] += dmg; m.flinchDmg[part] += dmg
        if (m.hp <= 0f) { kill(); return }
        if (part == Monster.HEAD && !m.headBroken && m.partDmg[part] >= 420f) {
            m.headBroken = true; breakPart("Its horns shatter!", x, y, z); topple(3f); return
        }
        if ((part == Monster.WING_L || part == Monster.WING_R) && !m.wingTorn[part - Monster.WING_L] && m.partDmg[part] >= 360f) {
            m.wingTorn[part - Monster.WING_L] = true; breakPart("A wing tears!", x, y, z); flinch(); return
        }
        if (part == Monster.TAIL && !m.tailCut && m.partDmg[part] >= 450f) { severTail(); return }
        if (part == Monster.LEGS && m.partDmg[part] >= m.legTopple) {
            m.partDmg[part] = 0f; m.legTopple *= 1.3f
            note("The dragon staggers!", 0xFFF0D890.toInt()); topple(4f); return
        }
        val fl = if (part == Monster.HEAD) 200f else 300f
        if (m.flinchDmg[part] >= fl) { m.flinchDmg[part] = 0f; flinch() }
        // Half its life gone: it roars, and fights on wreathed in embers
        if (!m.phase2 && m.hp < Monster.MAX_HP * 0.5f && m.state != WState.TOPPLE) {
            m.phase2 = true
            note("Kaelos is enraged!", 0xFFFF6A3A.toInt())
            event(E_PHASE, m.x, 3f, m.z)
            startRoar()
        }
    }

    private fun breakPart(text: String, x: Float, y: Float, z: Float) {
        note(text, 0xFFFFD27A.toInt())
        event(E_BREAK, x, y, z)
        repeat(30) { sparks.add(Spark(x, y, z, (rnd.nextFloat() - 0.5f) * 8f, rnd.nextFloat() * 6f, (rnd.nextFloat() - 0.5f) * 8f, 0.7f, P_SPARK)) }
        flash = 0.5f
    }

    private fun severTail() {
        val m = mon
        m.tailCut = true
        rig.at(WyvernRig.TAIL0 + 5, 0f, 0f, 0f, tmp3)
        tail = TailPiece(tmp3[0], tmp3[2], m.yaw + PI.toFloat() + rig.tailYawNow[3] * M4.DEG)
        note("The tail is severed!", 0xFFFFD27A.toInt())
        event(E_TAILCUT, tmp3[0], tmp3[1], tmp3[2])
        repeat(40) { sparks.add(Spark(tmp3[0], tmp3[1], tmp3[2], (rnd.nextFloat() - 0.5f) * 6f, rnd.nextFloat() * 5f, (rnd.nextFloat() - 0.5f) * 6f, 0.8f, P_BLOOD)) }
        flash = 0.6f
        topple(2.6f)
    }

    private fun flinch() {
        val m = mon
        if (m.state == WState.TOPPLE || m.state == WState.DEAD || m.state == WState.INTRO) return
        if (m.move == Monster.FLY && m.y > 1.5f) { note("The dragon crashes to the ground!", 0xFFF0D890.toInt()); topple(4f); return }
        m.state = WState.FLINCH; m.t = 0f; m.move = -1
        event(E_GROWL, m.x, 3f, m.z)
    }

    private fun topple(len: Float) {
        val m = mon
        if (m.state == WState.DEAD) return
        m.state = WState.TOPPLE; m.t = 0f; m.move = -1; m.downLen = len
        event(E_TOPPLE, m.x, 1f, m.z)
        shake = max(shake, 0.5f)
    }

    private fun kill() {
        val m = mon
        m.hp = 0f
        m.state = WState.DEAD; m.t = 0f; m.move = -1
        fireballs.clear()
        slowT = 1.6f; slowK = 0.3f
        result = RESULT_WON; resultT = 0f
        event(E_COMPLETE, m.x, 2f, m.z)
        locked = false
    }

    private fun startRoar() {
        val m = mon
        m.state = WState.ROAR; m.t = 0f; m.move = -1; m.hitMask = 0
    }

    /** On the title screen: the dragon wheels high over the castle. */
    private fun titleDragon(dt: Float) {
        val m = mon
        m.state = WState.MOVE; m.move = Monster.FLY; m.sub = 3
        m.t += dt
        val a = time * 0.16f
        m.x = sin(a) * 26f; m.z = cos(a) * 26f + 4f; m.y = 16f + sin(time * 0.5f) * 2f
        m.yaw = a + PI.toFloat() / 2f
        m.turnRate = 0.16f
    }

    private fun turnToward(yaw: Float, degPerSec: Float, dt: Float) {
        val m = mon
        val d = wrapAngle(yaw - m.yaw)
        val step = degPerSec * M4.DEG * dt * rate()
        val turned = d.coerceIn(-step, step)
        m.yaw = wrapAngle(m.yaw + turned)
        m.turnRate += (turned / max(dt, 1e-4f) - m.turnRate) * min(1f, dt * 8f)
    }

    private fun walk(speed: Float, dt: Float) {
        val m = mon
        val v = speed * rate()
        m.x += sin(m.yaw) * v * dt; m.z += cos(m.yaw) * v * dt
        m.walkAmt += (min(1.5f, v / 6f) - m.walkAmt) * min(1f, dt * 4f)
        val prev = m.walkPhase
        m.walkPhase += v * dt * 0.4f
        if ((prev / PI.toFloat()).toInt() != (m.walkPhase / PI.toFloat()).toInt()) footstep()
    }

    private fun footstep() {
        val m = mon
        event(E_STOMP, m.x, 0f, m.z)
        if (m.walkAmt > 0.6f) shake = max(shake, 0.08f * m.walkAmt)
        repeat(5) { sparks.add(Spark(m.x + (rnd.nextFloat() - 0.5f) * 3f, 0.1f, m.z + (rnd.nextFloat() - 0.5f) * 3f, (rnd.nextFloat() - 0.5f) * 1.5f, 0.5f + rnd.nextFloat(), (rnd.nextFloat() - 0.5f) * 1.5f, 1.2f, P_DUST)) }
    }

    private fun updateMonster(dt: Float) {
        val m = mon
        val h = hunter
        m.hurtFlash = max(0f, m.hurtFlash - dt * 4f)
        m.turnRate *= 1f - min(1f, dt * 4f)
        if (m.flyCd > 0f) m.flyCd -= dt
        val dx = h.x - m.x; val dz = h.z - m.z
        val dist = sqrt(dx * dx + dz * dz)
        val toH = atan2(dx, dz)
        val rel = wrapAngle(toH - m.yaw)
        // Smoke curling from its jaws, embers drifting off its body; far more once it's enraged
        if (m.state != WState.DEAD) {
            val k = if (m.phase2) 1f else 0.25f
            if (rnd.nextFloat() < dt * 10f * k) sparks.add(Spark(rig.mouth[0], rig.mouth[1], rig.mouth[2], (rnd.nextFloat() - 0.5f) * 0.6f, 0.8f + rnd.nextFloat(), (rnd.nextFloat() - 0.5f) * 0.6f, 1.4f, if (rnd.nextFloat() < 0.6f) P_SMOKE else P_EMBER))
            if (rnd.nextFloat() < dt * 16f * k && hsCount > 4) { val i = rnd.nextInt(hsCount); sparks.add(Spark(hsX[i], hsY[i], hsZ[i], (rnd.nextFloat() - 0.5f) * 0.5f, 1f + rnd.nextFloat(), (rnd.nextFloat() - 0.5f) * 0.5f, 1.5f, P_EMBER)) }
        }
        m.t += dt * (if (m.state == WState.MOVE) rate() else 1f)
        when (m.state) {
            WState.INTRO -> {
                // Down out of the dusk sky into the courtyard, wings beating, then a roar
                val land = 3.6f
                val k = ease(m.t / land)
                m.x = 0f; m.z = 34f - 32f * k; m.y = 30f * (1f - k) * (1f - k)
                m.yaw = PI.toFloat()
                if ((m.t / 0.6f).toInt() != ((m.t - dt) / 0.6f).toInt() && m.t < land) event(E_WING, m.x, m.y + 3f, m.z)
                if (m.t >= land) {
                    m.y = 0f
                    event(E_LAND, m.x, 0f, m.z); shake = max(shake, 0.8f)
                    repeat(60) { val a = rnd.nextFloat() * 6.283f; sparks.add(Spark(m.x + sin(a) * 3f, 0.2f, m.z + cos(a) * 3f, sin(a) * 8f, 0.6f, cos(a) * 8f, 1.4f, P_DUST)) }
                    startRoar()
                    introCard = 0f
                }
            }
            WState.ROAR -> {
                if (m.t < 0.5f) turnToward(toH, 90f, dt)
                m.walkAmt *= 1f - min(1f, dt * 5f)
                m.y = max(0f, m.y - dt * 8f)
                if (m.t > 0.55f && m.hitMask and 1 == 0) {
                    m.hitMask = m.hitMask or 1
                    barShown = true
                    event(E_ROAR, m.x, 4f, m.z)
                    shake = max(shake, 0.7f)
                    if (dist < 16f && !invulnerable && h.state != HState.DEAD && h.state != HState.KNOCK && h.state != HState.BLOCK) {
                        h.state = HState.EARS; h.t = 0f; h.stunLen = 1.3f
                    }
                    repeat(40) { val a = rnd.nextFloat() * 6.283f; sparks.add(Spark(m.x + sin(a) * 3f, 0.2f, m.z + cos(a) * 3f, sin(a) * 7f, 0.4f, cos(a) * 7f, 1f, P_DUST)) }
                }
                if (m.t > 2.5f) toIdle(0.3f)
            }
            WState.IDLE -> {
                if (h.state == HState.DEAD) { m.walkAmt *= 1f - min(1f, dt * 3f); return }
                turnToward(toH, 80f, dt)
                m.cooldown -= dt * rate()
                if (dist > 22f) walk(7.5f, dt)
                else if (dist > 12f && abs(rel) < 1f) walk(4.2f, dt)
                else m.walkAmt += (0f - m.walkAmt) * min(1f, dt * 4f)
                if (rnd.nextFloat() < dt * 0.12f) event(E_GROWL, m.x, 3f, m.z)
                if (m.cooldown <= 0f) chooseMove(dist, rel)
            }
            WState.MOVE -> updateMove(dt, dist, toH)
            WState.FLINCH -> { m.walkAmt *= 0.9f; if (m.t > 0.95f) toIdle(0.2f) }
            WState.TOPPLE -> {
                m.y = max(0f, m.y - dt * 9f)
                if (m.t > 0.4f && m.t - dt <= 0.4f) { shake = max(shake, 0.5f); footstep() }
                if (m.t > m.downLen + 1.1f) toIdle(0.3f)
            }
            WState.DEAD -> { m.walkAmt = 0f; m.y = max(0f, m.y - dt * 9f) }
        }
    }

    private fun toIdle(cool: Float = -1f) {
        val m = mon
        m.state = WState.IDLE; m.t = 0f; m.move = -1; m.y = max(0f, m.y)
        m.cooldown = if (cool >= 0f) cool else (if (m.phase2) 0.35f else 0.6f) + rnd.nextFloat() * (if (m.phase2) 0.5f else 0.9f)
    }

    private fun startMove(mv: Int) {
        val m = mon
        val h = hunter
        m.state = WState.MOVE; m.move = mv; m.t = 0f; m.hitMask = 0; m.shots = 0; m.trip = false; m.tick = 0f
        m.fromX = m.x; m.fromZ = m.z
        m.lastMove = mv
        m.tx = h.x; m.tz = h.z
        when (mv) {
            Monster.SPIN -> m.turnTo = m.yaw
            Monster.HIP -> m.side = if (wrapAngle(atan2(h.x - m.x, h.z - m.z) - m.yaw) > 0f) 1f else -1f
            Monster.FLY -> {
                m.flyCd = if (m.phase2) 24f else 34f
                // 0: fire from above, 1: a dive with its talons, 2: a run across the courtyard breathing fire
                m.sub = if (m.phase2) rnd.nextInt(3) else rnd.nextInt(2)
            }
            Monster.CHARGE -> m.trip = rnd.nextFloat() < 0.3f
            Monster.BREATH -> { m.side = if (rnd.nextBoolean()) 1f else -1f; event(E_INHALE, rig.mouth[0], rig.mouth[1], rig.mouth[2]) }
        }
    }

    private fun chooseMove(dist: Float, rel: Float) {
        val m = mon
        val ar = abs(rel)
        val w = FloatArray(Monster.MOVES)
        val p2 = m.phase2
        if (ar > 2.1f && dist < 13f) {
            w[Monster.SPIN] = 3f; w[Monster.TURN] = 1.5f; w[Monster.HIP] = 0.4f
        } else if (ar > 1.0f && dist < 9f) {
            w[Monster.HIP] = 2.5f; w[Monster.SPIN] = 1.6f; w[Monster.TURN] = 1.2f
        } else if (dist < 9.5f) {
            w[Monster.BITE] = 2.2f; w[Monster.BITE2] = if (p2) 2f else 0.6f; w[Monster.HOP_FIRE] = 1.1f
            w[Monster.SPIN] = 0.9f; w[Monster.HIP] = 0.5f; w[Monster.BREATH] = if (p2) 1.3f else 0.7f
        } else if (dist < 21f) {
            w[Monster.FIRE] = 1.4f; w[Monster.FIRE3] = if (p2) 1.5f else 0.2f; w[Monster.CHARGE] = 2.1f; w[Monster.POUNCE] = 1.7f
            w[Monster.BREATH] = if (p2) 1.6f else 1f
        } else {
            w[Monster.CHARGE] = 2.6f; w[Monster.FIRE] = 1.4f; w[Monster.FIRE3] = if (p2) 1.2f else 0f; w[Monster.POUNCE] = 0.6f
        }
        if (ar > 0.7f && dist >= 9.5f) { w[Monster.TURN] += 1.6f; w[Monster.CHARGE] *= 0.4f; w[Monster.FIRE] *= 0.5f; w[Monster.FIRE3] *= 0.3f; w[Monster.POUNCE] *= 0.4f; w[Monster.BREATH] *= 0.3f }
        if (m.flyCd <= 0f && fightT > 25f) w[Monster.FLY] = if (dist > 8f) 1.5f else 0.9f
        if (m.lastMove >= 0 && m.lastMove != Monster.TURN) w[m.lastMove] *= 0.25f
        val total = w.sum()
        if (total <= 0f) { toIdle(0.3f); return }
        var r = rnd.nextFloat() * total
        for (i in w.indices) { if (r < w[i]) { startMove(i); return }; r -= w[i] }
        startMove(Monster.BITE)
    }

    private fun spawnFireball(aimX: Float, aimZ: Float, speed: Float, yawOffset: Float = 0f) {
        val sx = rig.mouth[0]; val sy = rig.mouth[1]; val sz = rig.mouth[2]
        var dx = aimX - sx; var dz = aimZ - sz
        if (yawOffset != 0f) {
            val c = cos(yawOffset); val s = sin(yawOffset)
            val nx = dx * c + dz * s; val nz = -dx * s + dz * c; dx = nx; dz = nz
        }
        val hd = sqrt(dx * dx + dz * dz).coerceAtLeast(0.5f)
        val t = hd / speed
        val vy = (0.5f - sy) / t + 4.9f * t
        fireballs.add(Fireball(sx, sy, sz, dx / hd * speed, vy, dz / hd * speed))
        event(E_FIRE, sx, sy, sz)
    }

    private fun bodyHit(mask: Int, dmg: Float, heavy: Boolean, bit: Int): Boolean {
        val m = mon
        if (m.hitMask and bit != 0) return false
        val h = hunter
        for (i in 0 until hsCount) {
            if ((1 shl hsP[i]) and mask == 0) continue
            val dx = h.x - hsX[i]; val dz = h.z - hsZ[i]
            val rr = hsR[i] + Hunter.RADIUS + 0.15f
            if (dx * dx + dz * dz > rr * rr) continue
            if (hsY[i] - hsR[i] > 2.0f || hsY[i] + hsR[i] < 0f) continue
            m.hitMask = m.hitMask or bit
            hurtHunter(dmg, m.x, m.z, heavy)
            return true
        }
        return false
    }

    /** The fire breath this moment: from the mouth along where the head points, a cone that sets the ground alight. */
    private fun breathHits(range: Float, halfAngle: Float, dmg: Float, dt: Float) {
        val m = mon; val h = hunter
        m.tick -= dt
        val mx = rig.mouth[0]; val mz = rig.mouth[2]
        rig.at(WyvernRig.HEAD, 0f, -0.1f, 3.4f, tmp3)
        val aimYaw = atan2(tmp3[0] - mx, tmp3[2] - mz)
        repeat(6) {
            val a = aimYaw + (rnd.nextFloat() - 0.5f) * halfAngle * 1.6f
            val sp = 12f + rnd.nextFloat() * 8f
            sparks.add(Spark(mx, rig.mouth[1], mz, sin(a) * sp, -2f - rnd.nextFloat() * 2f, cos(a) * sp, 0.55f + rnd.nextFloat() * 0.2f, P_FLAME))
        }
        if (rnd.nextFloat() < dt * 8f) sparks.add(Spark(mx, rig.mouth[1], mz, sin(aimYaw) * 4f, 1.5f, cos(aimYaw) * 4f, 1.6f, P_SMOKE))
        if (rnd.nextFloat() < dt * 4f) {
            val d = 4f + rnd.nextFloat() * (range - 4f)
            fires.add(FirePatch(mx + sin(aimYaw) * d, mz + cos(aimYaw) * d, 2.4f))
        }
        val dx = h.x - mx; val dz = h.z - mz
        val d = sqrt(dx * dx + dz * dz)
        if (d < range && abs(wrapAngle(atan2(dx, dz) - aimYaw)) < halfAngle + atan2(0.6f, max(d, 0.5f)) && m.tick <= 0f) {
            if (burn(dmg, mx, mz)) m.tick = 0.22f
        }
    }

    /** A burning tick (breath, burning ground): no knockdown, a short flinch only from standing. */
    private fun burn(dmg0: Float, fromX: Float, fromZ: Float): Boolean {
        val h = hunter
        if (h.state == HState.DEAD || invulnerable || result != RESULT_NONE) return false
        val dmg = dmg0 * (if (mon.phase2) 1.15f else 1f)
        dmgBy[(mon.move + 1).coerceIn(0, 12)] += dmg
        if (h.state == HState.BLOCK && facing(h, fromX, fromZ)) {
            h.stamina -= dmg * 1.2f; h.staminaDelay = 0.9f
            h.hp -= dmg * 0.35f; h.hurtFlash = 0.3f
            if (h.stamina <= 0f) { h.stamina = -10f; event(E_GUARDBREAK, h.x, 1f, h.z); h.state = HState.STAGGER; h.t = 0f; h.stunLen = 1f }
        } else {
            h.hp -= dmg; h.hurtFlash = 0.7f
            if (h.state == HState.IDLE || h.state == HState.DRINK) { h.state = HState.FLINCH; h.t = 0f; h.stunLen = 0.3f }
        }
        if (h.hp <= 0f) {
            val dx = h.x - fromX; val dz = h.z - fromZ; val l = sqrt(dx * dx + dz * dz).coerceAtLeast(0.01f)
            die(dx / l, dz / l)
        }
        return true
    }

    private fun updateMove(dt: Float, dist: Float, toH: Float) {
        val m = mon
        val h = hunter
        val t = m.t
        when (m.move) {
            Monster.BITE, Monster.BITE2 -> {
                val bites = if (m.move == Monster.BITE2) 2 else 1
                for (b in 0 until bites) {
                    val o = b * 0.55f
                    if (t in o..o + 0.48f) turnToward(toH, 70f, dt)
                    if (t in o + 0.48f..o + 0.68f) { m.x += sin(m.yaw) * 7f * dt; m.z += cos(m.yaw) * 7f * dt }
                    if (t in o + 0.52f..o + 0.74f) {
                        if (t - dt < o + 0.52f) event(E_BITE, rig.mouth[0], rig.mouth[1], rig.mouth[2])
                        bodyHit(1 shl Monster.HEAD or (1 shl Monster.NECK), 26f, false, 1 shl b)
                    }
                }
            }
            Monster.SPIN -> {
                if (t < 0.75f) m.yaw = wrapAngle(m.yaw - dt * 0.7f)
                if (t in 0.8f..1.4f) {
                    val k = ease((t - 0.8f) / 0.6f)
                    m.yaw = wrapAngle(m.turnTo - 0.52f + k * 2f * PI.toFloat())
                    m.turnRate = 9f
                    if (t - dt < 0.8f) event(E_SPIN, m.x, 1.5f, m.z)
                    bodyHit(1 shl Monster.TAIL or (1 shl Monster.BODY), 34f, true, 1)
                }
            }
            Monster.CHARGE -> {
                if (t < 0.7f) { turnToward(toH, 90f, dt); m.walkAmt *= 0.95f }
                else if (t < 2.9f) {
                    if (t < 1.4f) turnToward(toH, 45f, dt)
                    walk(14f, dt)
                    bodyHit(1 shl Monster.HEAD or (1 shl Monster.BODY) or (1 shl Monster.LEGS) or (1 shl Monster.NECK), 38f, true, 1)
                    for (tr in Land.TREES) {
                        val tx = tr[0] - m.x; val tz = tr[1] - m.z
                        if (tx * tx + tz * tz < (tr[2] + 3.2f) * (tr[2] + 3.2f) && abs(wrapAngle(atan2(tx, tz) - m.yaw)) < 0.8f) {
                            m.state = WState.TOPPLE; m.t = 0f; m.move = -1; m.downLen = 2.6f
                            event(E_CRASH, m.x, 3f, m.z); shake = max(shake, 0.7f)
                            note("The dragon crashes into a column!", 0xFFF0D890.toInt())
                            repeat(40) { sparks.add(Spark(tr[0] + (rnd.nextFloat() - 0.5f) * 3f, 2f + rnd.nextFloat() * 6f, tr[1] + (rnd.nextFloat() - 0.5f) * 3f, (rnd.nextFloat() - 0.5f) * 3f, rnd.nextFloat() * 2f, (rnd.nextFloat() - 0.5f) * 3f, 2f, P_DUST)) }
                            return
                        }
                    }
                } else {
                    if (m.trip && t < 3.0f) {
                        topple(1.8f)
                        repeat(20) { sparks.add(Spark(m.x + (rnd.nextFloat() - 0.5f) * 4f, 0.2f, m.z + (rnd.nextFloat() - 0.5f) * 4f, (rnd.nextFloat() - 0.5f) * 3f, 1f, (rnd.nextFloat() - 0.5f) * 3f, 1.2f, P_DUST)) }
                        return
                    }
                    val v = 14f * (1f - ease((t - 2.9f) / 0.7f))
                    m.x += sin(m.yaw) * v * dt; m.z += cos(m.yaw) * v * dt
                    turnToward(toH, 120f, dt)
                    m.walkAmt *= 0.95f
                    if (rnd.nextFloat() < dt * 20f) sparks.add(Spark(m.x, 0.1f, m.z, (rnd.nextFloat() - 0.5f) * 2f, 0.8f, (rnd.nextFloat() - 0.5f) * 2f, 1f, P_DUST))
                }
            }
            Monster.FIRE -> {
                if (t < 0.85f) turnToward(toH, 80f, dt)
                m.walkAmt *= 0.9f
                if (t >= 0.95f && m.shots == 0) { m.shots = 1; spawnFireball(h.x + h.vx * 0.4f, h.z + h.vz * 0.4f, 21f) }
            }
            Monster.FIRE3 -> {
                if (t < 0.85f) turnToward(toH, 90f, dt)
                val times = floatArrayOf(0.95f, 1.6f, 2.25f)
                if (m.shots < 3 && t >= times[m.shots]) { spawnFireball(h.x, h.z, 22f, floatArrayOf(-0.32f, 0f, 0.32f)[m.shots]); m.shots++ }
            }
            Monster.HOP_FIRE -> {
                if (t in 0.25f..0.75f) {
                    val k = (t - 0.25f) / 0.5f
                    m.x -= sin(m.yaw) * 15f * dt; m.z -= cos(m.yaw) * 15f * dt
                    m.y = sin(k * PI.toFloat()) * 2.2f
                    if (t - dt < 0.25f) { event(E_WING, m.x, 3f, m.z); gust(0f) }
                } else m.y = max(0f, m.y - dt * 6f)
                if (t > 0.75f && t - dt <= 0.75f) footstep()
                if (t < 1f) turnToward(toH, 60f, dt)
                if (t >= 1.05f && m.shots == 0) { m.shots = 1; spawnFireball(h.x, h.z, 23f) }
            }
            Monster.HIP -> {
                if (t in 0.45f..0.65f) {
                    val lx = cos(m.yaw); val lz = -sin(m.yaw)
                    m.x += lx * m.side * 17f * dt; m.z += lz * m.side * 17f * dt
                    bodyHit(1 shl Monster.BODY or (1 shl Monster.LEGS) or (1 shl Monster.TAIL), 26f, true, 1)
                }
                if (t > 0.66f && t - dt <= 0.66f) footstep()
            }
            Monster.POUNCE -> {
                if (t < 0.55f) {
                    turnToward(toH, 90f, dt)
                    val ax = h.x - m.x; val az = h.z - m.z
                    val ad = sqrt(ax * ax + az * az).coerceAtLeast(0.1f)
                    val go = min(ad - 3.5f, 14f).coerceAtLeast(0f)
                    m.tx = m.x + ax / ad * go; m.tz = m.z + az / ad * go
                    m.fromX = m.x; m.fromZ = m.z
                } else if (t < 1.0f) {
                    val k = (t - 0.55f) / 0.45f
                    m.x = m.fromX + (m.tx - m.fromX) * k; m.z = m.fromZ + (m.tz - m.fromZ) * k
                    m.y = sin(k * PI.toFloat()) * 3.5f
                    if (t - dt < 0.55f) event(E_WING, m.x, 3f, m.z)
                } else {
                    m.y = 0f
                    if (m.hitMask and 1 == 0) {
                        m.hitMask = m.hitMask or 1
                        footstep(); event(E_LAND, m.x, 0f, m.z); shake = max(shake, 0.45f)
                        val fx = m.x + sin(m.yaw) * 2f; val fz = m.z + cos(m.yaw) * 2f
                        val hx = h.x - fx; val hz = h.z - fz
                        if (hx * hx + hz * hz < 4.3f * 4.3f) hurtHunter(32f, fx, fz, true)
                        repeat(30) { val a = rnd.nextFloat() * 6.283f; sparks.add(Spark(fx + sin(a) * 2f, 0.1f, fz + cos(a) * 2f, sin(a) * 5f, 0.8f, cos(a) * 5f, 1.1f, P_DUST)) }
                    }
                }
            }
            Monster.BREATH -> {
                // Rears back drawing breath (its chest glowing), then sweeps fire across the ground in front of it
                m.walkAmt *= 0.9f
                if (t < 0.85f) turnToward(toH, 90f, dt)
                if (t in 0.95f..2.75f) {
                    if (t - dt < 0.95f) event(E_BREATH, rig.mouth[0], rig.mouth[1], rig.mouth[2])
                    breathHits(14f, 0.2f, 9f, dt)
                }
            }
            Monster.FLY -> updateFly(dt, toH)
            Monster.TURN -> {
                turnToward(toH, 260f, dt)
                m.y = sin((t / 0.9f).coerceIn(0f, 1f) * PI.toFloat()) * 0.6f
                if (t > 0.85f && t - dt <= 0.85f) footstep()
            }
        }
        if (m.state == WState.MOVE && m.t >= Monster.MOVE_LEN[m.move]) { m.y = 0f; toIdle() }
    }

    private fun gust(stagger: Float) {
        val m = mon; val h = hunter
        repeat(30) { val a = rnd.nextFloat() * 6.283f; sparks.add(Spark(m.x + sin(a) * 2f, 0.15f, m.z + cos(a) * 2f, sin(a) * 8f, 0.5f, cos(a) * 8f, 1f, P_DUST)) }
        if (stagger <= 0f) return
        val dx = h.x - m.x; val dz = h.z - m.z
        if (dx * dx + dz * dz < 10f * 10f && !invulnerable && (h.state == HState.IDLE || h.state == HState.SWING || h.state == HState.DRINK)) {
            h.state = HState.STAGGER; h.t = 0f; h.stunLen = stagger
            val l = sqrt(dx * dx + dz * dz).coerceAtLeast(0.1f)
            h.vx = dx / l * 3f; h.vz = dz / l * 3f
        }
    }

    /** Into the air: fire from above, a dive with its talons, or a run across the courtyard breathing fire. Then down. */
    private fun updateFly(dt: Float, toH: Float) {
        val m = mon; val h = hunter
        val t = m.t
        if ((t / 0.62f).toInt() != ((t - dt) / 0.62f).toInt()) event(E_WING, m.x, m.y + 3f, m.z)
        when {
            t < 1.3f -> {
                turnToward(toH, 60f, dt)
                if (t > 0.4f) m.y = min(7f, m.y + dt * 7f)
                if (t > 0.6f && t - dt <= 0.6f) gust(0.8f)
            }
            t < 6.2f -> when (m.sub) {
                0 -> {
                    m.y += (7.5f + sin(t * 2.4f) * 0.3f - m.y) * min(1f, dt * 3f)
                    turnToward(toH, 70f, dt)
                    if (distTo() < 11f) { m.x -= sin(m.yaw) * 2.5f * dt; m.z -= cos(m.yaw) * 2.5f * dt }
                    for ((i, at) in floatArrayOf(2.2f, 3.5f, 4.8f).withIndex()) if (t >= at && m.hitMask and (2 shl i) == 0) { m.hitMask = m.hitMask or (2 shl i); spawnFireball(h.x, h.z, 23f) }
                }
                1 -> {
                    if (t < 2.4f) { m.y += (7.5f - m.y) * min(1f, dt * 3f); turnToward(toH, 70f, dt); m.tx = h.x; m.tz = h.z; m.fromX = m.x; m.fromZ = m.z }
                    else if (t < 3.1f) {
                        val k = ease((t - 2.4f) / 0.7f)
                        m.x = m.fromX + (m.tx - m.fromX) * k; m.z = m.fromZ + (m.tz - m.fromZ) * k
                        m.y = 7.5f - 6f * sin(k * PI.toFloat() * 0.5f)
                        bodyHit(1 shl Monster.LEGS, 36f, true, 8)
                    } else m.y += (6f - m.y) * min(1f, dt * 3f)
                }
                else -> {
                    // A strafing run: from where it hangs, straight over you to the far side, fire pouring down
                    if (t < 2.2f) {
                        m.y += (8.5f - m.y) * min(1f, dt * 3f); turnToward(toH, 80f, dt)
                        val ax = h.x - m.x; val az = h.z - m.z; val ad = sqrt(ax * ax + az * az).coerceAtLeast(0.1f)
                        m.fromX = m.x; m.fromZ = m.z; m.tx = h.x + ax / ad * 16f; m.tz = h.z + az / ad * 16f
                        if (t > 1.6f && m.hitMask and 2 == 0) { m.hitMask = m.hitMask or 2; event(E_INHALE, rig.mouth[0], rig.mouth[1], rig.mouth[2]) }
                    } else if (t < 4.6f) {
                        val k = ease((t - 2.2f) / 2.4f)
                        m.x = m.fromX + (m.tx - m.fromX) * k; m.z = m.fromZ + (m.tz - m.fromZ) * k
                        m.y = 8.5f
                        if (m.hitMask and 4 == 0) { m.hitMask = m.hitMask or 4; event(E_BREATH, rig.mouth[0], rig.mouth[1], rig.mouth[2]) }
                        // Fire straight down ahead of it
                        val gx = m.x + sin(m.yaw) * 5f; val gz = m.z + cos(m.yaw) * 5f
                        repeat(5) { sparks.add(Spark(rig.mouth[0], rig.mouth[1], rig.mouth[2], (gx - rig.mouth[0]) * 1.4f + (rnd.nextFloat() - 0.5f) * 3f, -11f - rnd.nextFloat() * 4f, (gz - rig.mouth[2]) * 1.4f + (rnd.nextFloat() - 0.5f) * 3f, 0.6f, P_FLAME)) }
                        if (rnd.nextFloat() < dt * 7f) fires.add(FirePatch(gx, gz, 3f))
                        m.tick -= dt
                        val hx = h.x - gx; val hz = h.z - gz
                        if (hx * hx + hz * hz < 2.6f * 2.6f && m.tick <= 0f) { if (burn(12f, gx, gz)) m.tick = 0.25f }
                    } else { m.y += (6f - m.y) * min(1f, dt * 2f); turnToward(toH, 90f, dt) }
                }
            }
            else -> {
                m.y = max(0f, m.y - dt * 4.5f)
                if (m.y <= 0f && m.hitMask and 16 == 0) { m.hitMask = m.hitMask or 16; footstep(); event(E_LAND, m.x, 0f, m.z); gust(0.6f) }
            }
        }
    }

    // ------------------------------------------------------------------ fire

    private fun updateFire(dt: Float) {
        val h = hunter
        val it = fireballs.iterator()
        while (it.hasNext()) {
            val f = it.next()
            f.t += dt
            f.x += f.vx * dt; f.y += f.vy * dt; f.z += f.vz * dt
            f.vy -= 9.8f * dt
            if (rnd.nextFloat() < dt * 60f) sparks.add(Spark(f.x, f.y, f.z, (rnd.nextFloat() - 0.5f), (rnd.nextFloat() - 0.2f), (rnd.nextFloat() - 0.5f), 0.5f, P_FLAME))
            if (rnd.nextFloat() < dt * 25f) sparks.add(Spark(f.x, f.y, f.z, 0f, 0.6f, 0f, 1.3f, P_SMOKE))
            val dx = h.x - f.x; val dz = h.z - f.z
            val near = dx * dx + dz * dz < 0.9f * 0.9f && f.y < 2.0f
            if (f.y <= 0.3f || near || f.t > 4f) {
                it.remove()
                event(E_BOOM, f.x, max(0.3f, f.y), f.z)
                shake = max(shake, 0.35f)
                repeat(40) {
                    val a = rnd.nextFloat() * 6.283f; val s = rnd.nextFloat() * 6f
                    sparks.add(Spark(f.x, max(0.3f, f.y), f.z, sin(a) * s, 1f + rnd.nextFloat() * 5f, cos(a) * s, 0.6f + rnd.nextFloat() * 0.4f, if (rnd.nextFloat() < 0.65f) P_FLAME else P_EMBER))
                }
                repeat(10) { sparks.add(Spark(f.x, 0.6f, f.z, (rnd.nextFloat() - 0.5f) * 2f, 1f + rnd.nextFloat(), (rnd.nextFloat() - 0.5f) * 2f, 2f, P_SMOKE)) }
                val hx = h.x - f.x; val hz = h.z - f.z
                if (hx * hx + hz * hz < 2.1f * 2.1f) hurtHunter(30f, f.x, f.z, true, fire = true)
                fires.add(FirePatch(f.x, f.z))
            }
        }
        val pit = fires.iterator()
        while (pit.hasNext()) {
            val p = pit.next()
            p.t += dt; p.tick -= dt
            if (rnd.nextFloat() < dt * 26f * (1f - p.t / p.life)) {
                val a = rnd.nextFloat() * 6.283f; val r = rnd.nextFloat() * 1.8f
                sparks.add(Spark(p.x + sin(a) * r, 0.1f, p.z + cos(a) * r, 0f, 1.5f + rnd.nextFloat(), 0f, 0.55f, P_FLAME))
            }
            val hx = h.x - p.x; val hz = h.z - p.z
            if (p.tick <= 0f && hx * hx + hz * hz < 1.7f * 1.7f) { p.tick = 0.5f; burn(3f, p.x, p.z) }
            if (p.t > p.life) pit.remove()
        }
    }

    // ------------------------------------------------------------------ pose and hit spheres

    private fun poseAndRig(dt: Float) {
        val m = mon
        val h = hunter
        targetPose()
        val snappy = m.state == WState.MOVE || m.state == WState.FLINCH || m.state == WState.TOPPLE
        pose.blendToward(want, 1f - exp(-dt * (if (snappy) 16f else 8f)))
        val dx = h.x - m.x; val dz = h.z - m.z
        val rel = if (mode == MODE_TITLE) 0f else wrapAngle(atan2(dx, dz) - m.yaw) / M4.DEG
        val d = sqrt(dx * dx + dz * dz)
        val lookPitch = if (mode == MODE_TITLE) 0f else (atan2(5.9f - 1.4f, max(2f, d)) / M4.DEG) * 0.8f
        rig.evaluate(m.x, m.y, m.z, m.yaw, pose, m.walkPhase, m.walkAmt, time, dt, m.turnRate, rel, lookPitch, 0f, m.tailCut)
        buildSpheres()
    }

    private fun sphere(frame: Int, x: Float, y: Float, z: Float, r: Float, part: Int) {
        if (hsCount >= hsX.size) return
        rig.at(frame, x, y, z, tmp3)
        hsX[hsCount] = tmp3[0]; hsY[hsCount] = tmp3[1]; hsZ[hsCount] = tmp3[2]; hsR[hsCount] = r * WyvernRig.SCALE; hsP[hsCount] = part
        hsCount++
    }

    private fun buildSpheres() {
        hsCount = 0
        val R = WyvernRig
        sphere(R.HEAD, 0f, 0.05f, 1.05f, 1.0f, Monster.HEAD)
        sphere(R.NECK0 + 1, 0f, 0f, 0.4f, 0.72f, Monster.NECK)
        sphere(R.NECK0 + 3, 0f, 0f, 0.4f, 0.66f, Monster.NECK)
        sphere(R.CHEST, 0f, -0.1f, 0.2f, 1.45f, Monster.BODY)
        sphere(R.PELVIS, 0f, 0.1f, 0.7f, 1.45f, Monster.BODY)
        for (b in intArrayOf(R.LEG_L, R.LEG_R)) {
            sphere(b, 0f, -0.7f, 0f, 0.78f, Monster.LEGS)
            sphere(b + 1, 0f, -0.6f, 0f, 0.55f, Monster.LEGS)
            sphere(b + 3, 0f, 0f, 0.35f, 0.5f, Monster.LEGS)
        }
        for ((side, b) in intArrayOf(R.WING_L, R.WING_R).withIndex()) {
            val part = if (side == 0) Monster.WING_L else Monster.WING_R
            sphere(b, R.ARM * 0.5f, 0f, 0f, 0.6f, part)
            sphere(b + 1, R.FORE * 0.5f, 0f, 0f, 0.6f, part)
            sphere(b + 4, R.FINGER[1] * 0.6f, 0f, 0f, 0.7f, part)
        }
        val tailN = if (mon.tailCut) 5 else WyvernRig.TAIL_N
        for (i in 1 until tailN) sphere(R.TAIL0 + i, 0f, 0f, R.TAIL_LEN[i] * 0.5f, R.TAIL_R[i] + 0.12f, Monster.TAIL)
    }

    /** What the dragon's body is doing right now: the pose its skeleton moves toward. */
    private fun targetPose() {
        val m = mon
        val q = want
        q.reset()
        val breathe = sin(time * 1.15f)
        q.chestPitch = breathe * 1.5f
        q.wingOpen = 0.16f + 0.03f * breathe
        q.jaw = if (m.phase2) 0.12f + 0.06f * sin(time * 3f) else 0.02f
        q.neckPitch = 4f * m.walkAmt
        val t = m.t
        when (m.state) {
            WState.INTRO -> {
                q.wingOpen = 1f; q.wingFlap = sin(t * 10.1f) * 38f
                q.legL = 18f; q.legR = 18f; q.kneeL = 30f; q.kneeR = 30f; q.tailPitch = -14f; q.neckPitch = 12f
                val land = ease((t - 3.0f) / 0.6f)
                q.wingFlap *= 1f - land * 0.7f; q.crouch = 0.6f * land; q.legL *= 1f - land; q.legR *= 1f - land
            }
            WState.ROAR -> {
                val up = ease(t / 0.5f); val roar = ease((t - 0.45f) / 0.2f) * (1f - ease((t - 1.9f) / 0.5f))
                q.bodyPitch = -10f * up * (1f - roar); q.neckPitch = -32f * up * (1f - roar) + 22f * roar; q.headPitch = -20f * up * (1f - roar) - 12f * roar
                q.jaw = 0.25f * up + 0.75f * roar; q.wingOpen = 0.7f * roar + 0.1f * up; q.wingFwd = 0.2f * up + 0.35f * roar
                q.shake = 5f * roar; q.crouch = 0.2f * up + 0.35f * roar; q.tailPitch = 10f * roar
            }
            WState.IDLE -> {}
            WState.MOVE -> movePose(q, t)
            WState.FLINCH -> {
                val k = ease(t / 0.12f) * (1f - ease((t - 0.25f) / 0.65f))
                q.neckPitch = -35f * k; q.headPitch = -30f * k; q.crouch = 0.25f * k; q.jaw = 0.7f * k; q.bodyPitch = -6f * k
                q.wingOpen = 0.35f * k; q.tailPitch = 12f * k; q.look = 1f - k
            }
            WState.TOPPLE -> {
                val down = ease(t / 0.45f) * (1f - ease((t - m.downLen) / 1.1f))
                q.bodyRoll = 80f * down; q.crouch = 1.95f * down; q.neckPitch = 22f * down; q.jaw = 0.4f * down + 0.2f * down * sin(time * 6f)
                q.legL = sin(time * 7f) * 30f * down; q.legR = sin(time * 7f + 2f) * 30f * down; q.kneeL = 25f * down; q.kneeR = 25f * down
                q.wingOpen = 0.45f * down; q.wingFlap = sin(time * 5f) * 12f * down; q.look = 1f - down; q.tailPitch = -8f * down
            }
            WState.DEAD -> {
                val k = ease(t / 1.8f)
                q.bodyRoll = 84f * k; q.crouch = 2.0f * k; q.neckPitch = 30f * k; q.jaw = 0.55f * k; q.look = 0f
                q.wingOpen = 0.5f * k; q.tailPitch = -10f * k; q.legL = 18f * k; q.kneeL = 30f * k; q.kneeR = 15f * k
                if (t < 1.6f) q.shake = 2f * (1f - k)
            }
        }
    }

    private fun movePose(q: WPose, t: Float) {
        val m = mon
        when (m.move) {
            Monster.BITE, Monster.BITE2 -> {
                val bites = if (m.move == Monster.BITE2) 2 else 1
                var best = 0f; var pull = 0f
                for (b in 0 until bites) {
                    val o = b * 0.55f
                    pull = max(pull, ease((t - o) / 0.42f) * (1f - ease((t - o - 0.48f) / 0.08f)))
                    best = max(best, ease((t - o - 0.48f) / 0.1f) * (1f - ease((t - o - 0.78f) / 0.4f)))
                }
                q.neckPitch = -18f * pull + 42f * best; q.headPitch = -10f * pull + 12f * best
                q.jaw = 0.35f * pull + (if (best > 0.1f && best < 0.8f) 1f else 0.2f) * best
                q.chestPitch = 8f * best; q.bodyPitch = 6f * best; q.crouch = 0.2f * pull + 0.35f * best
            }
            Monster.SPIN -> {
                val coil = ease(t / 0.75f) * (1f - ease((t - 0.8f) / 0.1f))
                val spin = ease((t - 0.75f) / 0.1f) * (1f - ease((t - 1.4f) / 0.5f))
                q.crouch = 0.5f * coil + 0.55f * spin; q.tailYaw = -60f * coil + 35f * spin; q.tailPitch = 8f * coil - 6f * spin
                q.neckYaw = 25f * coil - 15f * spin; q.bodyRoll = 4f * coil - 6f * spin; q.wingOpen = 0.3f * spin; q.look = 1f - spin
            }
            Monster.CHARGE -> {
                val wind = ease(t / 0.7f); val run = if (t > 0.7f && t < 2.95f) 1f else 0f
                val stop = ease((t - 2.9f) / 0.5f)
                q.crouch = 0.4f * wind * (1f - stop); q.neckPitch = (25f * wind + 6f * run) * (1f - stop); q.headPitch = 12f * wind * (1f - stop)
                q.bodyPitch = (8f * wind + 4f * run) * (1f - stop); q.wingOpen = (0.25f * wind + 0.15f * run) * (1f - stop)
                q.wingFlap = sin(time * 10f) * 10f * run; q.jaw = 0.25f * run
            }
            Monster.FIRE, Monster.FIRE3 -> {
                val shots = if (m.move == Monster.FIRE3) 3 else 1
                var rear = 0f; var spit = 0f; var yaw = 0f
                for (s in 0 until shots) {
                    val o = s * 0.65f
                    val r = ease((t - o - 0.4f) / 0.5f) * (1f - ease((t - o - 0.92f) / 0.06f))
                    val sp = ease((t - o - 0.92f) / 0.06f) * (1f - ease((t - o - 1.2f) / (if (s == shots - 1) 0.6f else 0.25f)))
                    if (r > rear) rear = r
                    if (sp > spit) spit = sp
                    if (r > 0.01f || sp > 0.01f) yaw = if (shots == 3) floatArrayOf(-20f, 0f, 20f)[s] else 0f
                }
                q.bodyPitch = -10f * rear + 4f * spit; q.neckPitch = -45f * rear + 15f * spit; q.headPitch = -25f * rear
                q.jaw = 0.4f * rear + spit; q.wingOpen = 0.3f * rear + 0.2f * spit; q.wingFwd = 0.15f * rear; q.neckYaw = yaw
            }
            Monster.BREATH -> {
                val inhale = ease(t / 0.8f) * (1f - ease((t - 0.9f) / 0.1f))
                val fire = ease((t - 0.85f) / 0.12f) * (1f - ease((t - 2.75f) / 0.4f))
                val sweep = ((t - 0.95f) / 1.8f).coerceIn(0f, 1f)
                q.bodyPitch = -12f * inhale + 3f * fire; q.neckPitch = -40f * inhale + 22f * fire; q.headPitch = -22f * inhale + 6f * fire
                q.jaw = 0.3f * inhale + fire; q.wingOpen = 0.35f * inhale + 0.45f * fire; q.wingFwd = 0.2f * fire
                q.neckYaw = m.side * (-55f + 110f * sweep) * fire; q.look = 1f - fire; q.crouch = 0.3f * fire
                q.chestPitch = -4f * inhale
            }
            Monster.HOP_FIRE -> {
                val hop = if (t in 0.2f..0.8f) 1f else 0f
                val spit = ease((t - 0.95f) / 0.08f) * (1f - ease((t - 1.3f) / 0.6f))
                q.wingOpen = 0.85f * hop + 0.2f * spit; q.wingFlap = if (hop > 0f) 30f - 50f * ((t - 0.2f) / 0.6f) else 0f
                q.crouch = 0.3f * (1f - hop) * ease(t / 0.2f); q.neckPitch = 35f * spit - 10f * hop; q.headPitch = 18f * spit; q.jaw = spit
                q.legL = 20f * hop; q.legR = 20f * hop; q.kneeL = 25f * hop; q.kneeR = 25f * hop
            }
            Monster.HIP -> {
                val wind = ease(t / 0.42f) * (1f - ease((t - 0.45f) / 0.1f)); val hit = ease((t - 0.45f) / 0.1f) * (1f - ease((t - 0.7f) / 0.6f))
                q.bodyRoll = (-8f * wind + 16f * hit) * m.side; q.crouch = 0.3f * wind + 0.2f * hit; q.tailYaw = 25f * m.side * (wind - hit)
                q.neckYaw = 20f * m.side * hit; q.wingOpen = 0.25f * hit
            }
            Monster.POUNCE -> {
                val crouch = ease(t / 0.5f) * (1f - ease((t - 0.55f) / 0.08f))
                val air = if (t in 0.55f..1.0f) 1f else 0f
                val land = ease((t - 1.0f) / 0.06f) * (1f - ease((t - 1.15f) / 0.6f))
                q.crouch = 0.9f * crouch - 0.2f * air + 0.8f * land; q.bodyPitch = 10f * crouch - 6f * air + 8f * land
                q.wingOpen = 0.4f * crouch + 0.9f * air + 0.4f * land; q.wingFlap = -25f * air + 20f * crouch
                q.legL = -15f * air; q.legR = -15f * air; q.neckPitch = 15f * crouch + 25f * land; q.jaw = 0.6f * air
            }
            Monster.FLY -> {
                val title = mode == MODE_TITLE
                val up = if (m.t < 6.2f || title) 1f else 1f - ease((m.t - 6.2f) / 1.6f)
                q.wingOpen = up; q.wingFlap = sin(m.t * (if (title) 6f else 10.1f)) * (if (title) 26f else 38f) * up
                q.crouch = if (m.t < 0.6f && !title) 0.7f * ease(m.t / 0.4f) else -0.2f * up
                q.legL = 18f * up; q.legR = 18f * up; q.kneeL = 30f * up; q.kneeR = 30f * up; q.tailPitch = -14f * up; q.neckPitch = 12f * up
                if (m.sub == 1 && m.t in 2.2f..3.3f) {
                    val dive = ease((m.t - 2.3f) / 0.2f) * (1f - ease((m.t - 3.0f) / 0.3f))
                    q.bodyPitch = -25f * dive; q.legL = 45f * dive + 18f * (1f - dive); q.legR = 45f * dive + 18f * (1f - dive); q.jaw = 0.5f * dive
                }
                if (m.sub == 0) for (o in floatArrayOf(2.2f, 3.5f, 4.8f)) {
                    val r = ease((m.t - o + 0.5f) / 0.45f) * (1f - ease((m.t - o) / 0.4f))
                    q.neckPitch -= 30f * r; q.jaw = max(q.jaw, r)
                }
                if (m.sub == 2 && m.t in 1.6f..4.7f) {
                    val k = ease((m.t - 1.6f) / 0.5f) * (1f - ease((m.t - 4.6f) / 0.3f))
                    q.neckPitch += 45f * k; q.headPitch += 30f * k; q.jaw = max(q.jaw, k); q.bodyPitch = 8f * k
                }
            }
            Monster.TURN -> { val k = sin((t / 0.9f).coerceIn(0f, 1f) * PI.toFloat()); q.crouch = 0.4f * k; q.wingOpen = 0.3f * k; q.tailPitch = 8f * k }
        }
    }

    // ------------------------------------------------------------------ the courtyard

    private fun collide() {
        val h = hunter; val m = mon
        if (m.y < 1.5f) for (i in 0 until hsCount) {
            if (hsP[i] != Monster.BODY && hsP[i] != Monster.LEGS) continue
            if (hsY[i] - hsR[i] > 1.8f) continue
            val dx = h.x - hsX[i]; val dz = h.z - hsZ[i]
            val d = sqrt(dx * dx + dz * dz); val mn = hsR[i] * 0.85f + Hunter.RADIUS
            if (d < mn && d > 0.001f) { h.x = hsX[i] + dx / d * mn; h.z = hsZ[i] + dz / d * mn }
        }
        for (tr in Land.TREES) {
            push(h, tr[0], tr[1], tr[2] + Hunter.RADIUS)
            if (m.y < 4f && m.state != WState.INTRO) pushMon(tr[0], tr[1], tr[2] + 2.4f)
        }
        for (br in Land.BRAZIERS) push(h, br[0], br[1], 0.7f + Hunter.RADIUS)
        val d = sqrt(h.x * h.x + h.z * h.z)
        if (d > Land.R - 3.5f) { h.x *= (Land.R - 3.5f) / d; h.z *= (Land.R - 3.5f) / d }
        val md = sqrt(m.x * m.x + m.z * m.z)
        if (md > Land.R - 8f && m.state != WState.INTRO && mode == MODE_HUNT) { m.x *= (Land.R - 8f) / md; m.z *= (Land.R - 8f) / md }
    }

    private fun push(h: Hunter, x: Float, z: Float, r: Float) {
        val dx = h.x - x; val dz = h.z - z; val d = sqrt(dx * dx + dz * dz)
        if (d < r && d > 0.001f) { h.x = x + dx / d * r; h.z = z + dz / d * r }
    }

    private fun pushMon(x: Float, z: Float, r: Float) {
        val m = mon
        val dx = m.x - x; val dz = m.z - z; val d = sqrt(dx * dx + dz * dz)
        if (d < r && d > 0.001f) { m.x = x + dx / d * r; m.z = z + dz / d * r }
    }

    private fun updateParticles(dt: Float) {
        val it = sparks.iterator()
        while (it.hasNext()) {
            val s = it.next()
            s.life -= dt
            if (s.life <= 0f) { it.remove(); continue }
            s.x += s.vx * dt; s.y += s.vy * dt; s.z += s.vz * dt
            when (s.kind) {
                P_SPARK, P_BLOOD, P_DROP -> { s.vy -= 12f * dt; if (s.y < 0.03f) { s.y = 0.03f; s.vy = -s.vy * 0.25f; s.vx *= 0.5f; s.vz *= 0.5f } }
                P_EMBER -> { s.vy += 0.6f * dt; s.vx *= 0.98f; s.vz *= 0.98f }
                P_DUST -> { s.vx *= 1f - min(1f, dt * 2.5f); s.vz *= 1f - min(1f, dt * 2.5f); s.vy *= 1f - min(1f, dt * 2f) }
                P_SMOKE -> { s.vy += 0.3f * dt; s.vx *= 0.99f; s.vz *= 0.99f }
                P_FLAME -> { s.vy += 1.5f * dt; if (s.y < 0.05f) { s.y = 0.05f; s.vy = 0.5f; s.vx *= 0.7f; s.vz *= 0.7f } }
                P_ASH -> { s.vx += sin(time * 0.7f + s.z) * 0.08f * dt; s.vy = -0.25f + sin(time + s.x) * 0.1f }
                else -> {}
            }
        }
        // Embers and ash drifting on the wind through the dusk, and the braziers' flames
        if (sparks.size < 800) {
            val cx0 = if (mode == MODE_TITLE) camX * 0.5f else hunter.x
            val cz0 = if (mode == MODE_TITLE) camZ * 0.5f else hunter.z
            if (rnd.nextFloat() < dt * 14f) {
                val a = rnd.nextFloat() * 6.283f; val r = rnd.nextFloat() * 30f
                val cx = cx0 + sin(a) * r; val cz = cz0 + cos(a) * r
                if (rnd.nextFloat() < 0.4f) sparks.add(Spark(cx, 0.3f + rnd.nextFloat() * 3f, cz, 0.6f + rnd.nextFloat() * 0.6f, 0.3f + rnd.nextFloat() * 0.5f, (rnd.nextFloat() - 0.5f) * 0.4f, 4f + rnd.nextFloat() * 3f, P_EMBER))
                else sparks.add(Spark(cx, 3f + rnd.nextFloat() * 6f, cz, 0.5f, -0.25f, 0.2f, 6f + rnd.nextFloat() * 4f, P_ASH))
            }
            for (b in Land.BRAZIERS) if (rnd.nextFloat() < dt * 6f) sparks.add(Spark(b[0] + (rnd.nextFloat() - 0.5f) * 0.5f, 1.75f, b[1] + (rnd.nextFloat() - 0.5f) * 0.5f, (rnd.nextFloat() - 0.5f) * 0.3f, 1.2f + rnd.nextFloat(), (rnd.nextFloat() - 0.5f) * 0.3f, 0.7f, P_FLAME))
        }
    }

    private fun updateCamera(dt: Float) {
        val h = hunter; val m = mon
        val title = mode == MODE_TITLE
        if (!title) {
            val drag = input.takeDrag()
            if (locked) {
                val want = atan2(m.x - h.x, m.z - h.z)
                camYaw += wrapAngle(want - camYaw) * min(1f, dt * 5f)
            } else camYaw = wrapAngle(camYaw + drag)
        }
        val fx = sin(camYaw); val fz = cos(camYaw)
        val near = if (!title && m.state != WState.DEAD) ((1f - (distTo() - 8f) / 24f).coerceIn(0f, 1f)) else 0f
        val intro = !title && m.state == WState.INTRO
        val dist = if (title) 40f else 7.6f + 2.8f * near + (if (intro) 2.5f else 0f)
        var height = if (title) 16f else 3.0f + 1.4f * near + (if (m.y > 2f && locked) 1.6f else 0f) + (if (intro) 1.2f else 0f)
        val cx0 = if (title) 0f else h.x
        val cz0 = if (title) 2f else h.z
        var tx = cx0 - fx * dist; var tz = cz0 - fz * dist
        // Never back into the walls: slide round inside them, a little higher, looking down at the knight
        val camR = Land.R - 5.5f
        val cr = sqrt(tx * tx + tz * tz)
        if (!title && cr > camR) { tx *= camR / cr; tz *= camR / cr; height += min(3f, (cr - camR) * 0.5f) }
        val k = if (dt <= 0f) 0f else min(1f, dt * 8f)
        camX += (tx - camX) * k; camZ += (tz - camZ) * k; camY += (height - camY) * k
        var lx = cx0 + fx * 2.5f; var lz = cz0 + fz * 2.5f; var ly = if (title) 7f else 1.7f + 0.9f * near
        if (intro) { lx = m.x * 0.5f + h.x * 0.5f; lz = m.z * 0.5f + h.z * 0.5f; ly = 3.5f + m.y * 0.55f }
        else if (locked && !title) { lx = h.x * 0.55f + m.x * 0.45f; lz = h.z * 0.55f + m.z * 0.45f; ly = 2.1f + m.y * 0.45f + 0.8f * near }
        lookX += (lx - lookX) * k; lookY += (ly - lookY) * k; lookZ += (lz - lookZ) * k
        shake = max(0f, shake - dt * 1.5f)
    }

    // ------------------------------------------------------------------ for the test knight

    /** Seconds until the dragon's current blow reaches you, roughly (99 when nothing is coming). */
    fun threat(): Float {
        val m = mon
        val r = rate()
        var best = 99f
        if (m.state == WState.ROAR && m.hitMask and 1 == 0) best = 0.55f - m.t
        if (m.state == WState.MOVE) {
            val t = m.t
            val hit = when (m.move) {
                Monster.BITE -> 0.52f; Monster.BITE2 -> if (t < 0.78f) 0.52f else 1.07f
                Monster.SPIN -> 0.85f; Monster.CHARGE -> if (t < 0.7f) 0.7f + distTo() / 14f - 0.5f else -1f
                Monster.HIP -> 0.45f; Monster.POUNCE -> 1.0f
                Monster.BREATH -> if (t < 0.95f) 0.95f else -1f
                Monster.FLY -> if (m.sub == 1 && t < 3.0f) 2.6f else if (m.sub == 0) (floatArrayOf(2.2f, 3.5f, 4.8f).firstOrNull { it > t - 0.05f } ?: -1f) + mouthDist() / 23f else if (m.sub == 2 && t < 2.4f) 2.4f else if (t < 0.6f) 0.6f else -1f
                Monster.FIRE -> if (m.shots == 0) 0.95f + mouthDist() / 21f else -1f
                Monster.FIRE3 -> if (m.shots < 3) floatArrayOf(0.95f, 1.6f, 2.25f)[m.shots] + mouthDist() / 22f else -1f
                Monster.HOP_FIRE -> if (m.shots == 0) 1.05f + (mouthDist() + 7f) / 23f else -1f
                else -> -1f
            }
            if (hit >= 0f && hit > t - 0.05f) best = (hit - t) / r
            if (m.move == Monster.CHARGE && t in 0.7f..2.9f && distTo() < 9f) best = min(best, 0.15f)
        }
        for (f in fireballs) {
            val dx = hunter.x - f.x; val dz = hunter.z - f.z
            val d = sqrt(dx * dx + dz * dz); val v = sqrt(f.vx * f.vx + f.vz * f.vz).coerceAtLeast(1f)
            best = min(best, d / v)
        }
        return best
    }

    fun distTo(): Float { val dx = mon.x - hunter.x; val dz = mon.z - hunter.z; return sqrt(dx * dx + dz * dz) }

    fun mouthDist(): Float {
        val dx = rig.mouth[0] - hunter.x; val dz = rig.mouth[2] - hunter.z
        return (sqrt(dx * dx + dz * dz) - 2f).coerceAtLeast(0f)
    }
}
