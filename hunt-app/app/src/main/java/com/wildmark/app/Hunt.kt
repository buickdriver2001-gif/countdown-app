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
    private val drag = java.util.concurrent.atomic.AtomicReference(0f)
    val attack = AtomicInteger(); val spirit = AtomicInteger(); val counter = AtomicInteger()
    val roll = AtomicInteger(); val item = AtomicInteger(); val lock = AtomicInteger()
    fun addDrag(d: Float) { while (true) { val v = drag.get(); if (drag.compareAndSet(v, v + d)) return } }
    fun takeDrag(): Float = drag.getAndSet(0f)
    fun clear() { attack.set(0); spirit.set(0); counter.set(0); roll.set(0); item.set(0); lock.set(0); takeDrag(); moveX = 0f; moveY = 0f }
}

fun wrapAngle(a: Float): Float {
    var v = a
    while (v > PI) v -= (2 * PI).toFloat()
    while (v < -PI) v += (2 * PI).toFloat()
    return v
}

private fun ease(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

/** The hunting ground: where the trees stand, the camp, the nest and the pond. */
object Land {
    const val R = 56f
    val CAMP = floatArrayOf(0f, -49f)
    val NEST = floatArrayOf(-9f, 47f)
    val POND = floatArrayOf(33f, 8f, 9.5f)
    /** Trees you can't pass through: x, z, trunk radius, height. */
    val TREES = arrayOf(
        floatArrayOf(-23f, 13f, 1.5f, 19f), floatArrayOf(19f, -23f, 1.3f, 17f), floatArrayOf(-31f, -19f, 1.6f, 21f),
        floatArrayOf(22f, 30f, 1.4f, 18f), floatArrayOf(-12f, -33f, 1.1f, 15f), floatArrayOf(10f, 39f, 1.2f, 16f),
        floatArrayOf(-40f, 22f, 1.3f, 18f), floatArrayOf(39f, -24f, 1.2f, 16f))
}

enum class HState { IDLE, SWING, COUNTER, ROLL, DRINK, FLINCH, KNOCK, EARS, STAGGER, CARVE, FAINT }

/** One cut of the long sword: when it lands, how hard, how far it reaches and how wide (radians either side). */
class Swing(val len: Float, val hit0: Float, val hit1: Float, val mv: Float, val reach: Float, val arc: Float, val hMin: Float, val hMax: Float,
            val step: Float, val chain: Float, val gain: Float, val cost: Float,
            val hit2a: Float = -1f, val hit2b: Float = -1f, val mv2: Float = 0f)

class Hunter {
    var x = Land.CAMP[0]; var z = Land.CAMP[1]; var yaw = 0f
    var vx = 0f; var vz = 0f
    var hp = MAX_HP; var red = MAX_HP
    var stamina = MAX_STAMINA; var staminaDelay = 0f
    var potions = POTIONS
    var state = HState.IDLE; var t = 0f
    var swing = 0
    var hits = 0                // which hits of the current swing have landed (bit mask)
    var drawn = false
    var sinceAttack = 99f
    var spirit = 0f; var level = 0; var levelT = 0f
    var burnT = 0f
    var healLeft = 0f
    var walkPhase = 0f; var speedNow = 0f
    var hurtFlash = 0f
    var countered = false
    var stunLen = 0.5f
    var sinceHit = 99f
    var faints = 0

    companion object {
        const val MAX_HP = 150f
        const val MAX_STAMINA = 100f
        const val POTIONS = 10
        const val RADIUS = 0.45f
        // The long sword's cuts
        const val DRAW = 0; const val OVER = 1; const val THRUST = 2; const val RISE = 3
        const val S1 = 4; const val S2 = 5; const val S3 = 6; const val ROUND = 7; const val CUT_BACK = 8; const val COUNTER_CUT = 9
        val SWINGS = arrayOf(
            Swing(0.66f, 0.30f, 0.40f, 26f, 3.1f, 0.8f, 0f, 3.5f, 1.3f, 0.42f, 10f, 0f),        // draw slash
            Swing(0.62f, 0.25f, 0.35f, 26f, 3.0f, 0.65f, 0f, 3.5f, 0.7f, 0.38f, 10f, 0f),       // overhead slash
            Swing(0.50f, 0.15f, 0.24f, 18f, 3.4f, 0.4f, 0.5f, 2.4f, 1.0f, 0.30f, 8f, 0f),       // thrust
            Swing(0.62f, 0.21f, 0.33f, 22f, 2.9f, 0.6f, 0.3f, 3.9f, 0.4f, 0.38f, 9f, 0f),       // rising slash
            Swing(0.62f, 0.22f, 0.32f, 30f, 3.1f, 1.3f, 0.2f, 3.3f, 0.9f, 0.38f, 0f, 16f),      // spirit slash I
            Swing(0.62f, 0.22f, 0.32f, 32f, 3.1f, 1.3f, 0.2f, 3.3f, 0.9f, 0.38f, 0f, 16f),      // spirit slash II
            Swing(0.80f, 0.18f, 0.26f, 18f, 3.0f, 1.2f, 0.2f, 3.3f, 0.7f, 0.50f, 0f, 16f, 0.36f, 0.44f, 24f), // spirit slash III
            Swing(1.05f, 0.34f, 0.52f, 44f, 3.3f, 3.3f, 0.2f, 3.1f, 1.2f, 0.85f, 0f, 20f),      // spirit roundslash
            Swing(0.55f, 0.16f, 0.24f, 16f, 2.8f, 0.9f, 0.2f, 3.0f, 0.3f, 0.40f, 6f, 0f),       // the counter's cut when nothing came
            Swing(0.95f, 0.16f, 0.30f, 58f, 4.6f, 2.0f, 0f, 4.6f, 2.6f, 0.62f, 0f, 0f))         // counter cut
    }
}

enum class WState { AMBIENT, ROAR, IDLE, MOVE, FLINCH, TOPPLE, DAZED, LIMP, SLEEP, DEAD }

class Monster {
    var x = 6f; var y = 0f; var z = 12f; var yaw = PI.toFloat() * 0.8f
    var hp = MAX_HP
    var state = WState.AMBIENT; var t = 0f
    var move = -1; var side = 1f
    var cooldown = 1f
    var noticed = false
    var enraged = false; var rageT = 0f; var rageDmg = 0f
    var tired = false; var tiredT = 0f; var fightT = 0f
    var flyCd = 25f
    var hitMask = 0
    var walkPhase = 0f; var walkAmt = 0f; var turnRate = 0f
    var limp = 0f
    var hurtFlash = 0f
    var tx = 0f; var tz = 0f; var ty = 0f
    var fromX = 0f; var fromZ = 0f
    var shots = 0
    var trip = false
    var downLen = 4.5f
    var lastMove = -1
    var wanderT = 0f
    var sniff = 0f
    var turnTo = 0f
    var nestHeal = 0f
    // Damage taken by each part, toward flinches and breaks
    val partDmg = FloatArray(PARTS)
    val flinchDmg = FloatArray(PARTS)
    var legTopple = 480f
    var headBroken = false; var tailCut = false
    val wingTorn = BooleanArray(2)

    companion object {
        const val MAX_HP = 9500f
        const val NAME = "KAELOS"
        const val TITLE = "THE EMBER WYVERN"
        const val HEAD = 0; const val NECK = 1; const val BODY = 2; const val WING_L = 3; const val WING_R = 4; const val LEGS = 5; const val TAIL = 6
        const val PARTS = 7
        /** How well a blade bites each part (1 = fully). */
        val HITZONE = floatArrayOf(0.8f, 0.5f, 0.4f, 0.45f, 0.45f, 0.45f, 0.6f)
        // Moves
        const val BITE = 0; const val BITE2 = 1; const val SPIN = 2; const val CHARGE = 3; const val FIRE = 4; const val FIRE3 = 5
        const val HOP_FIRE = 6; const val HIP = 7; const val POUNCE = 8; const val FLY = 9; const val FIZZLE = 10; const val TURN = 11
        val MOVE_LEN = floatArrayOf(1.25f, 1.9f, 2.3f, 3.7f, 1.9f, 3.1f, 2.0f, 1.4f, 1.8f, 7.6f, 2.4f, 0.9f)
    }
}

class Spark(var x: Float, var y: Float, var z: Float, var vx: Float, var vy: Float, var vz: Float, var life: Float, val kind: Int) {
    val maxLife = life
}

class DmgNum(val x: Float, val y: Float, val z: Float, val value: Int, val weak: Boolean) { var t = 0f }
class Fireball(var x: Float, var y: Float, var z: Float, var vx: Float, var vy: Float, var vz: Float) { var alive = true; var t = 0f }
class FirePatch(val x: Float, val z: Float) { var t = 0f; var tick = 0f }
class Note(val text: String, val color: Int) { var t = 0f }
class TailPiece(val x: Float, val z: Float, val yaw: Float) { var t = 0f; var carved = false }

/**
 * The whole hunt: one hunter, one wyvern, one valley. No Android code, so it can be checked and played by a test
 * hunter anywhere. The phone calls [update] once a frame and draws what it finds here.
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
    var questT = 0f
    var result = 0
    var resultT = 0f
    @Volatile var paused = false

    val sparks = ArrayList<Spark>()
    val nums = ArrayList<DmgNum>()
    val fireballs = ArrayList<Fireball>()
    val fires = ArrayList<FirePatch>()
    val notes = ArrayList<Note>()
    var tail: TailPiece? = null
    /** The big name card when Kaelos first roars (seconds shown, -1 = not showing). */
    var introCard = -1f
    var carvesLeft = 3
    val rewards = ArrayList<String>()
    /** A short slowing of time: hits bite (hit-stop), counters and the final blow linger. */
    private var stopT = 0f; private var slowT = 0f; private var slowK = 1f
    var flash = 0f
    var counterFlash = 0f
    /** Damage taken, by what dealt it (Kaelos's move + 1, 0 = no move; 13 burning, 14 burning ground, 15 roar or other). For testing. */
    val dmgBy = FloatArray(16)

    // Camera
    var camYaw = 0f
    var locked = false
    var camX = 0f; var camY = 3f; var camZ = -56f
    var lookX = 0f; var lookY = 1.5f; var lookZ = -48f
    var shake = 0f

    // Hit spheres on Kaelos (worked out from the skeleton every frame)
    val hsN get() = hsCount
    private var hsCount = 0
    val hsX = FloatArray(32); val hsY = FloatArray(32); val hsZ = FloatArray(32); val hsR = FloatArray(32); val hsP = IntArray(32)
    private val tmp3 = FloatArray(3)

    // Events for sounds and vibration: kind, then where
    private val evKind = IntArray(128); private val evPos = FloatArray(128 * 3)
    private var evHead = 0; private var evTail = 0

    companion object {
        const val MODE_TITLE = 0; const val MODE_HUNT = 1; const val MODE_DONE = 2
        const val RESULT_NONE = 0; const val RESULT_WON = 1; const val RESULT_FAILED = 2
        const val QUEST_TIME = 1800f
        const val MAX_FAINTS = 3
        // Event kinds
        const val E_SWING = 0; const val E_HIT = 1; const val E_HIT_WEAK = 2; const val E_COUNTER = 3; const val E_ROLL = 4
        const val E_STOMP = 5; const val E_ROAR = 6; const val E_BITE = 7; const val E_WING = 8; const val E_FIRE = 9
        const val E_BOOM = 10; const val E_HURT = 11; const val E_KNOCK = 12; const val E_DRINK = 13; const val E_BREAK = 14
        const val E_TAILCUT = 15; const val E_TOPPLE = 16; const val E_CARVE = 17; const val E_COMPLETE = 18; const val E_FAILED = 19
        const val E_FAINT = 20; const val E_LEVEL = 21; const val E_SHEATHE = 22; const val E_DRAW = 23; const val E_CRASH = 24
        const val E_SPLASH = 25; const val E_GROWL = 26; const val E_COUGH = 27; const val E_STEP = 28; const val E_SPIN = 29
        const val EVENTS = 30
        // Particle kinds
        const val P_SPARK = 0; const val P_EMBER = 1; const val P_DUST = 2; const val P_SMOKE = 3; const val P_POLLEN = 4
        const val P_DROP = 5; const val P_FLAME = 6; const val P_LEAF = 7; const val P_HEAL = 8; const val P_STAR = 9; const val P_ZZZ = 10
        const val P_MIST = 11; const val P_BLOOD = 12
    }

    fun event(kind: Int, x: Float, y: Float, z: Float) {
        val n = (evHead + 1) % evKind.size
        if (n == evTail) return
        evKind[evHead] = kind; evPos[evHead * 3] = x; evPos[evHead * 3 + 1] = y; evPos[evHead * 3 + 2] = z
        evHead = n
    }

    /** Takes the next event (kind, position into [pos]), or -1 when there are none. */
    fun nextEvent(pos: FloatArray): Int {
        if (evTail == evHead) return -1
        val k = evKind[evTail]
        pos[0] = evPos[evTail * 3]; pos[1] = evPos[evTail * 3 + 1]; pos[2] = evPos[evTail * 3 + 2]
        evTail = (evTail + 1) % evKind.size
        return k
    }

    fun note(text: String, color: Int = 0xFFF2E6C8.toInt()) { notes.add(Note(text, color)); if (notes.size > 4) notes.removeAt(0) }

    fun startHunt() {
        hunter = Hunter()
        mon = Monster()
        sparks.clear(); nums.clear(); fireballs.clear(); fires.clear(); notes.clear(); rewards.clear()
        tail = null; introCard = -1f; carvesLeft = 3
        mode = MODE_HUNT; questT = 0f; result = RESULT_NONE; resultT = 0f
        camYaw = 0f; locked = false
        camX = hunter.x; camY = 3f; camZ = hunter.z - 7f
        input.clear()
        paused = false
        stopT = 0f; slowT = 0f
        pose.reset(); want.reset()
        for (i in 0 until WyvernRig.TAIL_N) { rig.tailYawNow[i] = 0f; rig.tailPitchNow[i] = 0f }
    }

    /** Back to the title screen: a fresh valley, Kaelos wandering, the camera circling. */
    fun toTitle() {
        hunter = Hunter(); mon = Monster()
        sparks.clear(); nums.clear(); fireballs.clear(); fires.clear(); notes.clear()
        tail = null; introCard = -1f
        mode = MODE_TITLE; result = RESULT_NONE; resultT = 0f; paused = false; locked = false
        input.clear()
    }

    // ------------------------------------------------------------------ main step

    fun update(dtIn: Float) {
        val raw = min(dtIn, 1f / 20f)
        if (paused && mode == MODE_HUNT) { updateCamera(0f); return }
        // Hit-stop and slow motion
        var k = 1f
        if (stopT > 0f) { stopT -= raw; k = 0.08f }
        else if (slowT > 0f) { slowT -= raw; k = slowK }
        val dt = raw * k
        time += dt
        flash = max(0f, flash - raw * 3f)
        counterFlash = max(0f, counterFlash - raw * 2.5f)
        if (mode == MODE_TITLE) {
            camYaw += raw * 0.06f
            monsterAmbient(dt)
            poseAndRig(dt)
            updateParticles(dt)
            updateCamera(raw)
            return
        }
        if (mode == MODE_HUNT && result == RESULT_NONE) {
            questT += dt
            if (questT >= QUEST_TIME) fail()
        }
        updateHunter(dt)
        updateMonster(dt)
        poseAndRig(dt)
        collide()
        updateFire(dt)
        updateParticles(dt)
        updateCamera(raw)
        for (n in nums) n.t += raw
        nums.removeAll { it.t > 1.1f }
        for (n in notes) n.t += raw
        notes.removeAll { it.t > 3.2f }
        if (introCard >= 0f) { introCard += raw; if (introCard > 4.2f) introCard = -1f }
        tail?.let { it.t += dt }
        if (result != RESULT_NONE) resultT += raw
    }

    private fun fail() {
        if (result != RESULT_NONE) return
        result = RESULT_FAILED; resultT = 0f
        event(E_FAILED, hunter.x, 1f, hunter.z)
    }

    // ------------------------------------------------------------------ hunter

    private var bufAttack = 0f; private var bufSpirit = 0f; private var bufCounter = 0f; private var bufRoll = 0f; private var bufItem = 0f

    private fun useStamina(h: Hunter, a: Float): Boolean {
        if (h.stamina <= 0f) return false
        h.stamina = max(-15f, h.stamina - a); h.staminaDelay = 0.55f
        return true
    }

    val invulnerable: Boolean get() {
        val h = hunter
        return when (h.state) {
            HState.ROLL -> h.t in 0.04f..0.42f
            HState.COUNTER -> h.t in 0.04f..0.5f
            HState.SWING -> h.swing == Hunter.COUNTER_CUT
            HState.KNOCK -> h.t > 0.35f
            HState.FAINT, HState.CARVE -> true
            else -> false
        }
    }

    /** Within reach to carve: Kaelos's body, or the severed tail. */
    fun carveTarget(): Int {
        val h = hunter
        if (mon.state == WState.DEAD && carvesLeft > 0) {
            for (i in 0 until hsCount) if (hsP[i] == Monster.BODY || hsP[i] == Monster.NECK) {
                val dx = hsX[i] - h.x; val dz = hsZ[i] - h.z
                if (dx * dx + dz * dz < (hsR[i] + 2.2f) * (hsR[i] + 2.2f)) return 1
            }
        }
        val tp = tail
        if (tp != null && !tp.carved) {
            val dx = tp.x - h.x; val dz = tp.z - h.z
            if (dx * dx + dz * dz < 2.6f * 2.6f) return 2
        }
        return 0
    }

    private fun updateHunter(dt: Float) {
        val h = hunter
        h.t += dt
        h.sinceAttack += dt
        h.sinceHit += dt
        h.hurtFlash = max(0f, h.hurtFlash - dt * 3f)
        if (input.attack.getAndSet(0) > 0) bufAttack = 0.35f
        if (input.spirit.getAndSet(0) > 0) bufSpirit = 0.35f
        if (input.counter.getAndSet(0) > 0) bufCounter = 0.3f
        if (input.roll.getAndSet(0) > 0) bufRoll = 0.3f
        if (input.item.getAndSet(0) > 0) bufItem = 0.3f
        if (input.lock.getAndSet(0) > 0) locked = !locked && mon.state != WState.DEAD
        bufAttack -= dt; bufSpirit -= dt; bufCounter -= dt; bufRoll -= dt; bufItem -= dt
        if (mon.state == WState.DEAD) locked = false

        // Stamina, the recoverable (red) part of health, burning, potions taking effect, spirit level wearing off
        if (h.staminaDelay > 0f) h.staminaDelay -= dt
        else if (h.state != HState.ROLL && h.state != HState.COUNTER) h.stamina = min(Hunter.MAX_STAMINA, h.stamina + 32f * dt)
        if (h.sinceHit > 2f && h.hp < h.red && h.state != HState.FAINT) h.hp = min(h.red, h.hp + 1.6f * dt)
        if (h.healLeft > 0f) {
            val a = min(h.healLeft, 40f * dt)
            h.healLeft -= a; h.hp = min(Hunter.MAX_HP, h.hp + a); h.red = max(h.red, h.hp)
        }
        if (h.burnT > 0f && h.state != HState.FAINT) {
            h.burnT -= dt
            h.hp -= 1.8f * dt; h.red = max(h.hp, h.red - 1.0f * dt); dmgBy[13] += 1.8f * dt
            if (rnd.nextFloat() < dt * 22f) sparks.add(Spark(h.x + (rnd.nextFloat() - 0.5f) * 0.5f, 0.4f + rnd.nextFloat() * 1.2f, h.z + (rnd.nextFloat() - 0.5f) * 0.5f, 0f, 1.2f, 0f, 0.5f, P_FLAME))
            if (h.hp <= 0f) faint()
        }
        if (h.level > 0) { h.levelT -= dt; if (h.levelT <= 0f) { h.level--; h.levelT = if (h.level > 0) 50f else 0f } }
        if (h.state == HState.FAINT) { updateFaint(dt); return }

        // Stick, turned to match the camera
        val fx = sin(camYaw); val fz = cos(camYaw)
        val rx = -fz; val rz = fx
        var mx = input.moveX; var my = input.moveY
        val ml = sqrt(mx * mx + my * my)
        if (ml > 1f) { mx /= ml; my /= ml }
        val wx = rx * mx + fx * my; val wz = rz * mx + fz * my
        val stick = min(1f, ml)
        val m = mon
        val toX = m.x - h.x; val toZ = m.z - h.z
        val dist = sqrt(toX * toX + toZ * toZ)
        val monYaw = atan2(toX, toZ)
        val nearMon = dist < 14f && m.state != WState.DEAD

        val free = h.state == HState.IDLE
        if (free) {
            val carve = carveTarget()
            when {
                bufRoll > 0f && useStamina(h, 22f) -> startRoll(h, wx, wz, stick)
                bufAttack > 0f && carve > 0 -> { bufAttack = 0f; h.state = HState.CARVE; h.t = 0f; h.swing = carve; faceTo(h, if (carve == 1) atan2(m.x - h.x, m.z - h.z) else atan2(tail!!.x - h.x, tail!!.z - h.z)) }
                bufCounter > 0f && useStamina(h, 15f) -> startCounter(h, monYaw, nearMon)
                bufSpirit > 0f -> startSwing(h, Hunter.S1, monYaw, nearMon, wx, wz, stick)
                bufAttack > 0f -> startSwing(h, if (h.drawn) Hunter.OVER else Hunter.DRAW, monYaw, nearMon, wx, wz, stick)
                bufItem > 0f && h.potions > 0 && h.hp < Hunter.MAX_HP -> {
                    bufItem = 0f; h.state = HState.DRINK; h.t = 0f; h.potions--
                    if (h.drawn) event(E_SHEATHE, h.x, 1f, h.z)
                    h.drawn = false
                }
            }
        }
        // Put the sword away after a while without using it (you run faster with it sheathed)
        if (h.drawn && h.state == HState.IDLE && h.sinceAttack > 6f) { h.drawn = false; event(E_SHEATHE, h.x, 1f, h.z) }

        var speed = 0f
        when (h.state) {
            HState.IDLE -> {
                speed = (if (h.drawn) 4.0f else 6.2f) * stick
                if (stick > 0.05f) {
                    val wantYaw = if (locked && h.drawn) monYaw else atan2(wx, wz)
                    h.yaw += wrapAngle(wantYaw - h.yaw) * min(1f, dt * 13f)
                } else if (locked) h.yaw += wrapAngle(monYaw - h.yaw) * min(1f, dt * 8f)
            }
            HState.SWING -> updateSwing(h, dt, monYaw, nearMon, wx, wz, stick)
            HState.COUNTER -> {
                // Stepping back into the stance: a moment where her blow is turned into your cut
                if (h.t < 0.3f) { h.x -= sin(h.yaw) * 2.2f * dt; h.z -= cos(h.yaw) * 2.2f * dt }
                if (h.t >= 0.52f) { h.state = HState.SWING; h.swing = Hunter.CUT_BACK; h.t = 0f; h.hits = 0 }
            }
            HState.ROLL -> {
                val k = (1f - h.t / 0.6f).coerceAtLeast(0f)
                val sp = 9.2f * sqrt(k)
                h.vx = sin(h.yaw) * sp; h.vz = cos(h.yaw) * sp
                if (h.t >= 0.6f) { h.state = HState.IDLE; h.t = 0f }
            }
            HState.DRINK -> {
                speed = 1.4f * stick
                if (stick > 0.05f) h.yaw += wrapAngle(atan2(wx, wz) - h.yaw) * min(1f, dt * 6f)
                if (h.t > 0.55f && h.t - dt <= 0.55f) {
                    h.healLeft += 60f; event(E_DRINK, h.x, 1f, h.z)
                    repeat(16) { sparks.add(Spark(h.x, 0.6f + rnd.nextFloat(), h.z, (rnd.nextFloat() - 0.5f) * 1.4f, 1f + rnd.nextFloat() * 1.6f, (rnd.nextFloat() - 0.5f) * 1.4f, 1f, P_HEAL)) }
                }
                if (h.t >= 1.3f) { h.state = HState.IDLE; h.t = 0f }
            }
            HState.FLINCH, HState.STAGGER, HState.EARS -> {
                h.vx *= 1f - min(1f, dt * 6f); h.vz *= 1f - min(1f, dt * 6f)
                if (h.t >= h.stunLen) { h.state = HState.IDLE; h.t = 0f }
            }
            HState.KNOCK -> {
                // Thrown, down on the ground, then up again (ROLL gets you up sooner)
                h.vx *= 1f - min(1f, dt * (if (h.t < 0.45f) 1.5f else 8f)); h.vz *= 1f - min(1f, dt * (if (h.t < 0.45f) 1.5f else 8f))
                if (h.t > 0.75f && bufRoll > 0f) { bufRoll = 0f; startRoll(h, wx, wz, stick) }
                else if (h.t >= h.stunLen) { h.state = HState.IDLE; h.t = 0f }
            }
            HState.CARVE -> {
                if (h.t > 0.75f && h.t - dt <= 0.75f) {
                    event(E_CARVE, h.x, 0.8f, h.z)
                    repeat(8) { sparks.add(Spark(h.x + sin(h.yaw) * 0.9f, 0.6f, h.z + cos(h.yaw) * 0.9f, (rnd.nextFloat() - 0.5f) * 2f, rnd.nextFloat() * 2f, (rnd.nextFloat() - 0.5f) * 2f, 0.5f, P_BLOOD)) }
                    val item = if (h.swing == 1) { carvesLeft--; roll(BODY_TABLE) } else { tail?.carved = true; roll(TAIL_TABLE) }
                    rewards.add(item)
                    note("Carved: $item", 0xFFF0C878.toInt())
                }
                if (h.t >= 1.2f) { h.state = HState.IDLE; h.t = 0f }
            }
            HState.FAINT -> {}
        }
        if (h.state == HState.IDLE || h.state == HState.DRINK) {
            val tx = if (stick > 0.05f) wx / max(stick, 0.001f) * speed else 0f
            val tz = if (stick > 0.05f) wz / max(stick, 0.001f) * speed else 0f
            val kk = min(1f, dt * 11f)
            h.vx += (tx - h.vx) * kk; h.vz += (tz - h.vz) * kk
        } else if (h.state == HState.SWING || h.state == HState.COUNTER || h.state == HState.CARVE) {
            h.vx *= 1f - min(1f, dt * 10f); h.vz *= 1f - min(1f, dt * 10f)
        }
        // Wading through the pond is slower
        val px = h.x - Land.POND[0]; val pz = h.z - Land.POND[1]
        val inPond = px * px + pz * pz < Land.POND[2] * Land.POND[2]
        val wade = if (inPond) 0.7f else 1f
        h.x += h.vx * dt * wade; h.z += h.vz * dt * wade
        h.speedNow = sqrt(h.vx * h.vx + h.vz * h.vz) * wade
        val prevPhase = h.walkPhase
        h.walkPhase += h.speedNow * dt * 2.1f
        if ((prevPhase / PI.toFloat()).toInt() != (h.walkPhase / PI.toFloat()).toInt() && h.speedNow > 1f) {
            event(if (inPond) E_SPLASH else E_STEP, h.x, 0f, h.z)
            if (inPond) repeat(3) { sparks.add(Spark(h.x, 0.1f, h.z, (rnd.nextFloat() - 0.5f) * 2f, 1.5f + rnd.nextFloat() * 1.5f, (rnd.nextFloat() - 0.5f) * 2f, 0.6f, P_DROP)) }
            else if (h.speedNow > 5f) sparks.add(Spark(h.x, 0.05f, h.z, (rnd.nextFloat() - 0.5f) * 0.6f, 0.4f, (rnd.nextFloat() - 0.5f) * 0.6f, 0.7f, P_DUST))
        }
    }

    private fun faceTo(h: Hunter, yaw: Float) { h.yaw = yaw }

    private fun startRoll(h: Hunter, wx: Float, wz: Float, stick: Float) {
        bufRoll = 0f
        h.yaw = if (stick > 0.15f) atan2(wx, wz) else h.yaw
        h.state = HState.ROLL; h.t = 0f
        event(E_ROLL, h.x, 0.3f, h.z)
        // Rolling puts out flames (three rolls from fully burning)
        if (h.burnT > 0f) { h.burnT -= 2.2f; if (h.burnT <= 0f) note("The flames are out") }
    }

    private fun startCounter(h: Hunter, monYaw: Float, near: Boolean) {
        bufCounter = 0f
        if (near) h.yaw = monYaw
        if (!h.drawn) event(E_DRAW, h.x, 1f, h.z)
        h.drawn = true; h.sinceAttack = 0f
        h.state = HState.COUNTER; h.t = 0f; h.countered = false
    }

    private fun startSwing(h: Hunter, id: Int, monYaw: Float, near: Boolean, wx: Float, wz: Float, stick: Float) {
        if (id == Hunter.S1 || id == Hunter.OVER || id == Hunter.DRAW) { bufAttack = 0f; bufSpirit = 0f }
        if (id == Hunter.DRAW) event(E_DRAW, h.x, 1f, h.z)
        h.drawn = true; h.sinceAttack = 0f
        h.state = HState.SWING; h.swing = id; h.t = 0f; h.hits = 0
        h.yaw = when {
            locked || near -> if (stick > 0.3f && !locked) atan2(wx, wz) * 0.3f + monYaw * 0.7f else monYaw
            stick > 0.2f -> atan2(wx, wz)
            else -> h.yaw
        }
        if (near && !locked && stick > 0.3f) {
            // Aim toward the stick if it points somewhere other than at her
            val a = atan2(wx, wz)
            if (abs(wrapAngle(a - monYaw)) > 1.2f) h.yaw = a
        }
        val sw = Hunter.SWINGS[id]
        if (sw.cost > 0f) h.spirit = max(0f, h.spirit - sw.cost * (if (h.spirit >= sw.cost) 1f else 0f))
        event(E_SWING, h.x, 1.2f, h.z)
    }

    private fun updateSwing(h: Hunter, dt: Float, monYaw: Float, near: Boolean, wx: Float, wz: Float, stick: Float) {
        val sw = Hunter.SWINGS[h.swing]
        // Steps into the cut
        if (h.t < sw.hit1) { val sp = sw.step / max(0.1f, sw.hit1); h.x += sin(h.yaw) * sp * dt; h.z += cos(h.yaw) * sp * dt }
        if (h.swing == Hunter.ROUND && h.t in 0.3f..0.55f) h.yaw += 0f
        if (h.hits and 1 == 0 && h.t >= sw.hit0 && h.t <= sw.hit1) { if (swingHit(h, sw, sw.mv)) h.hits = h.hits or 1 }
        if (sw.hit2a >= 0f && h.hits and 2 == 0 && h.t >= sw.hit2a && h.t <= sw.hit2b) { if (swingHit(h, sw, sw.mv2)) h.hits = h.hits or 2 }
        if (h.t > sw.hit1 + 0.02f && h.hits and 1 == 0) h.hits = h.hits or 4
        // What comes next: the next cut, a spirit cut, the counter, or a roll out of it
        if (h.t >= sw.chain) {
            val next = when {
                bufRoll > 0f -> -2
                bufCounter > 0f -> -3
                bufSpirit > 0f -> when (h.swing) { Hunter.S1 -> Hunter.S2; Hunter.S2 -> Hunter.S3; Hunter.S3 -> Hunter.ROUND; Hunter.ROUND -> -1; else -> Hunter.S1 }
                bufAttack > 0f -> when (h.swing) { Hunter.DRAW -> Hunter.THRUST; Hunter.OVER -> Hunter.THRUST; Hunter.THRUST -> Hunter.RISE; Hunter.RISE -> Hunter.OVER
                    Hunter.ROUND -> -1; else -> Hunter.OVER }
                else -> -1
            }
            when {
                next == -2 && useStamina(h, 22f) -> startRoll(h, wx, wz, stick)
                next == -3 && useStamina(h, 15f) -> startCounter(h, monYaw, near)
                next >= 0 -> startSwing(h, next, monYaw, near, wx, wz, stick)
            }
        }
        if (h.state == HState.SWING && h.t >= sw.len) { h.state = HState.IDLE; h.t = 0f }
    }

    /** The blade meets Kaelos: finds the part it bites, and how hard. True if it hit anything. */
    private fun swingHit(h: Hunter, sw: Swing, mv: Float): Boolean {
        val m = mon
        if (m.state == WState.DEAD || hsCount == 0) return false
        val fx = sin(h.yaw); val fz = cos(h.yaw)
        val sweetX = h.x + fx * 2.1f; val sweetZ = h.z + fz * 2.1f
        var best = -1; var bestD = 1e9f
        for (i in 0 until hsCount) {
            val dx = hsX[i] - h.x; val dz = hsZ[i] - h.z
            val d = sqrt(dx * dx + dz * dz)
            if (d - hsR[i] > sw.reach) continue
            if (hsY[i] - hsR[i] > sw.hMax || hsY[i] + hsR[i] < sw.hMin) continue
            if (sw.arc < 3f && d > hsR[i]) {
                val ang = abs(wrapAngle(atan2(dx, dz) - h.yaw))
                val slack = atan2(hsR[i], d)
                if (ang - slack > sw.arc) continue
            }
            val sx = hsX[i] - sweetX; val sz = hsZ[i] - sweetZ; val sy = hsY[i] - 1.6f
            val score = sx * sx + sz * sz + sy * sy * 0.5f - hsR[i] * hsR[i]
            if (score < bestD) { bestD = score; best = i }
        }
        if (best < 0) return false
        val part = hsP[best]
        var dmg = mv * 1.8f * Monster.HITZONE[part]
        dmg *= when (h.level) { 1 -> 1.05f; 2 -> 1.1f; 3 -> 1.2f; else -> 1f }
        if (sw.cost > 0f && h.spirit <= 0f && h.swing != Hunter.COUNTER_CUT) dmg *= 0.75f
        if (m.state == WState.TOPPLE || m.state == WState.DAZED) dmg *= 1.1f
        val sleeping = m.state == WState.SLEEP
        if (sleeping) dmg *= 2f
        // Spirit: plain cuts fill it, the roundslash raises the blade's level
        val sw0 = Hunter.SWINGS[h.swing]
        if (sw0.gain > 0f) h.spirit = min(100f, h.spirit + sw0.gain * (1f + h.level * 0.1f))
        if (h.swing == Hunter.ROUND && h.spirit > 0f || h.swing == Hunter.COUNTER_CUT) {
            if (h.level < 3) { h.level++; event(E_LEVEL, h.x, 1.5f, h.z); note(arrayOf("", "Spirit level: white", "Spirit level: yellow", "Spirit level: red")[h.level], arrayOf(0, 0xFFFFFFFF.toInt(), 0xFFFFD84A.toInt(), 0xFFFF5A3A.toInt())[h.level]) }
            h.levelT = 50f
        }
        val weak = Monster.HITZONE[part] >= 0.6f
        damageMonster(dmg, part, hsX[best], hsY[best], hsZ[best], weak)
        // Hit-stop: a bigger bite for heavier cuts
        stopT = if (h.swing == Hunter.ROUND || h.swing == Hunter.COUNTER_CUT) 0.09f else if (weak) 0.06f else 0.045f
        event(if (weak) E_HIT_WEAK else E_HIT, hsX[best], hsY[best], hsZ[best])
        val n = if (weak) 14 else 9
        repeat(n) {
            sparks.add(Spark(hsX[best], hsY[best], hsZ[best], (rnd.nextFloat() - 0.5f) * 7f, rnd.nextFloat() * 5f, (rnd.nextFloat() - 0.5f) * 7f, 0.3f + rnd.nextFloat() * 0.3f, P_SPARK))
        }
        repeat(if (weak) 6 else 3) { sparks.add(Spark(hsX[best], hsY[best], hsZ[best], (rnd.nextFloat() - 0.5f) * 3f, rnd.nextFloat() * 2f, (rnd.nextFloat() - 0.5f) * 3f, 0.6f, P_BLOOD)) }
        shake = max(shake, if (weak) 0.14f else 0.08f)
        return true
    }

    private val BODY_TABLE = listOf("Kaelos Scale" to 30, "Kaelos Shell" to 26, "Ember Sac" to 16, "Kaelos Fang" to 14, "Kaelos Webbing" to 10, "Kaelos Plate" to 4)
    private val TAIL_TABLE = listOf("Kaelos Tail" to 50, "Kaelos Scale" to 25, "Ember Sac" to 15, "Kaelos Plate" to 10)

    private fun roll(table: List<Pair<String, Int>>): String {
        var r = rnd.nextInt(table.sumOf { it.second })
        for ((n, w) in table) { if (r < w) return n; r -= w }
        return table[0].first
    }

    private fun faint() {
        val h = hunter
        if (h.state == HState.FAINT) return
        h.hp = 0f; h.state = HState.FAINT; h.t = 0f; h.burnT = 0f; h.healLeft = 0f
        locked = false
        event(E_FAINT, h.x, 1f, h.z)
    }

    private fun updateFaint(dt: Float) {
        val h = hunter
        h.vx *= 0.9f; h.vz *= 0.9f
        h.x += h.vx * dt; h.z += h.vz * dt
        if (h.t > 3.2f && h.t - dt <= 3.2f) {
            h.faints++
            if (h.faints >= MAX_FAINTS) { fail(); return }
            note("Fainted (${h.faints}/$MAX_FAINTS): carried back to camp", 0xFFFF8A6A.toInt())
            // Back at camp, rested
            h.x = Land.CAMP[0]; h.z = Land.CAMP[1] + 2f; h.yaw = 0f; h.vx = 0f; h.vz = 0f
            h.hp = Hunter.MAX_HP; h.red = Hunter.MAX_HP; h.stamina = Hunter.MAX_STAMINA
            h.state = HState.IDLE; h.t = 0f; h.drawn = false
            camYaw = 0f
        }
    }

    /** One of Kaelos's blows reaches the hunter. [heavy] throws you down; [burn] sets you alight. */
    private fun hurtHunter(dmg0: Float, fromX: Float, fromZ: Float, heavy: Boolean, burn: Boolean = false): Boolean {
        val h = hunter
        if (h.state == HState.FAINT || result != RESULT_NONE && result != RESULT_WON) return false
        if (h.state == HState.COUNTER && h.t in 0.04f..0.5f) { counterSuccess(fromX, fromZ); return false }
        if (invulnerable) return false
        val dmg = dmg0 * 0.85f * (if (mon.enraged) 1.15f else 1f)
        dmgBy[if (burn) (Monster.FIRE + 1) else (mon.move + 1).coerceIn(0, 12)] += dmg
        h.hp -= dmg; h.red = min(Hunter.MAX_HP, h.hp + dmg * 0.6f)
        h.hurtFlash = 1f; h.sinceHit = 0f
        shake = max(shake, if (heavy) 0.45f else 0.25f)
        val dx = h.x - fromX; val dz = h.z - fromZ
        val l = sqrt(dx * dx + dz * dz).coerceAtLeast(0.01f)
        if (burn) { h.burnT = 4f; note("You're on fire! Roll to put it out", 0xFFFF8A4A.toInt()) }
        repeat(8) { sparks.add(Spark(h.x, 1.1f, h.z, (rnd.nextFloat() - 0.5f) * 4f, rnd.nextFloat() * 3f, (rnd.nextFloat() - 0.5f) * 4f, 0.45f, P_SPARK)) }
        if (h.hp <= 0f) { h.vx = dx / l * 6f; h.vz = dz / l * 6f; faint(); return true }
        if (heavy) {
            h.state = HState.KNOCK; h.t = 0f; h.stunLen = 1.55f
            h.vx = dx / l * 8.5f; h.vz = dz / l * 8.5f; h.yaw = atan2(-dx, -dz)
            event(E_KNOCK, h.x, 0.5f, h.z)
        } else {
            h.state = HState.FLINCH; h.t = 0f; h.stunLen = 0.5f
            h.vx = dx / l * 5f; h.vz = dz / l * 5f
            event(E_HURT, h.x, 1f, h.z)
        }
        return true
    }

    /** The counter caught her blow: your blade flashes back into her, the spirit gauge fills, time slows a moment. */
    private fun counterSuccess(fromX: Float, fromZ: Float) {
        val h = hunter
        h.countered = true
        h.state = HState.SWING; h.swing = Hunter.COUNTER_CUT; h.t = 0f; h.hits = 0
        h.yaw = atan2(mon.x - h.x, mon.z - h.z)
        h.spirit = 100f
        slowT = 0.35f; slowK = 0.3f
        counterFlash = 1f
        event(E_COUNTER, h.x, 1.3f, h.z)
        note("Counter!", 0xFFBFE8FF.toInt())
        repeat(24) { sparks.add(Spark(h.x + sin(h.yaw) * 0.8f, 1.3f, h.z + cos(h.yaw) * 0.8f, (rnd.nextFloat() - 0.5f) * 8f, rnd.nextFloat() * 5f, (rnd.nextFloat() - 0.5f) * 8f, 0.4f, P_SPARK)) }
    }

    // ------------------------------------------------------------------ Kaelos

    private fun rate(): Float = (if (mon.enraged) 1.18f else 1f) * (if (mon.tired) 0.82f else 1f)

    private fun damageMonster(dmg: Float, part: Int, x: Float, y: Float, z: Float, weak: Boolean) {
        val m = mon
        val wasSleeping = m.state == WState.SLEEP
        m.hp -= dmg
        m.hurtFlash = 1f
        nums.add(DmgNum(x, y + 0.4f, z, dmg.toInt().coerceAtLeast(1), weak))
        m.partDmg[part] += dmg; m.flinchDmg[part] += dmg
        if (!m.enraged) m.rageDmg += dmg
        if (!m.noticed) notice()
        if (m.hp <= 0f) { kill(); return }
        if (wasSleeping) {
            note("Kaelos wakes in a fury!", 0xFFFF7A4A.toInt())
            m.enraged = true; m.rageT = 60f
            startRoar(); return
        }
        // Breaks
        if (part == Monster.HEAD && !m.headBroken && m.partDmg[part] >= 450f) {
            m.headBroken = true; breakPart("Head broken!", x, y, z); topple(3.2f); return
        }
        if ((part == Monster.WING_L || part == Monster.WING_R) && !m.wingTorn[part - Monster.WING_L] && m.partDmg[part] >= 380f) {
            m.wingTorn[part - Monster.WING_L] = true; breakPart(if (part == Monster.WING_L) "Left wing torn!" else "Right wing torn!", x, y, z); flinch(); return
        }
        if (part == Monster.TAIL && !m.tailCut && m.partDmg[part] >= 520f) { severTail(); return }
        if (part == Monster.LEGS && m.partDmg[part] >= m.legTopple) {
            m.partDmg[part] = 0f; m.legTopple *= 1.25f
            note("Kaelos stumbles and falls!", 0xFFF0D890.toInt()); topple(4.5f); return
        }
        // Enough damage in one place makes it flinch
        val fl = if (part == Monster.HEAD) 230f else 330f
        if (m.flinchDmg[part] >= fl) { m.flinchDmg[part] = 0f; flinch() }
        // Angered
        if (!m.enraged && m.rageDmg > 950f && (m.state == WState.IDLE || m.state == WState.MOVE && m.t > MOVE_END_SAFE)) {
            m.enraged = true; m.rageT = 55f; m.rageDmg = 0f; m.tired = false
            note("Kaelos is enraged!", 0xFFFF6A3A.toInt())
            event(E_GROWL, m.x, 3f, m.z)
            startRoar()
        }
    }

    private val MOVE_END_SAFE = 99f

    private fun breakPart(text: String, x: Float, y: Float, z: Float) {
        note(text, 0xFFFFD27A.toInt())
        event(E_BREAK, x, y, z)
        rewards.add(when { text.startsWith("Head") -> "Kaelos Horn"; text.contains("wing") -> "Kaelos Wing"; else -> "Kaelos Scale" })
        repeat(30) { sparks.add(Spark(x, y, z, (rnd.nextFloat() - 0.5f) * 8f, rnd.nextFloat() * 6f, (rnd.nextFloat() - 0.5f) * 8f, 0.7f, P_SPARK)) }
        flash = 0.5f
    }

    private fun severTail() {
        val m = mon
        m.tailCut = true
        rig.at(WyvernRig.TAIL0 + 5, 0f, 0f, 0f, tmp3)
        val yaw = m.yaw + PI.toFloat() + rig.tailYawNow[3] * M4.DEG
        tail = TailPiece(tmp3[0], tmp3[2], yaw)
        note("Tail severed!", 0xFFFFD27A.toInt())
        event(E_TAILCUT, tmp3[0], tmp3[1], tmp3[2])
        repeat(40) { sparks.add(Spark(tmp3[0], tmp3[1], tmp3[2], (rnd.nextFloat() - 0.5f) * 6f, rnd.nextFloat() * 5f, (rnd.nextFloat() - 0.5f) * 6f, 0.8f, P_BLOOD)) }
        flash = 0.6f
        topple(2.8f)
    }

    private fun flinch() {
        val m = mon
        if (m.state == WState.TOPPLE || m.state == WState.DAZED || m.state == WState.SLEEP || m.state == WState.DEAD) return
        if (m.move == Monster.FLY && m.y > 1.5f) { flyFall(); return }
        m.state = WState.FLINCH; m.t = 0f; m.move = -1
        event(E_GROWL, m.x, 3f, m.z)
    }

    private fun flyFall() {
        val m = mon
        note("Kaelos crashes to the ground!", 0xFFF0D890.toInt())
        m.move = -1
        topple(4.5f)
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
        m.state = WState.DEAD; m.t = 0f; m.move = -1; m.y = 0f
        fireballs.clear()
        slowT = 1.4f; slowK = 0.35f
        result = RESULT_WON; resultT = 0f
        event(E_COMPLETE, m.x, 2f, m.z)
        note("Quest complete!", 0xFFFFE08A.toInt())
        locked = false
    }

    private fun notice() {
        val m = mon
        if (m.noticed) return
        m.noticed = true
        startRoar()
        introCard = 0f
    }

    private fun startRoar() {
        val m = mon
        m.state = WState.ROAR; m.t = 0f; m.move = -1; m.hitMask = 0
    }

    private fun monsterAmbient(dt: Float) {
        val m = mon
        m.t += dt
        m.wanderT -= dt
        if (m.wanderT <= 0f) {
            val a = rnd.nextFloat() * 6.283f; val r = 6f + rnd.nextFloat() * 22f
            m.tx = sin(a) * r + 4f; m.tz = cos(a) * r + 10f
            m.wanderT = 7f + rnd.nextFloat() * 6f
            m.sniff = if (rnd.nextFloat() < 0.5f) 3f else 0f
        }
        if (m.sniff > 0f) { m.sniff -= dt; m.walkAmt += (0f - m.walkAmt) * min(1f, dt * 3f); return }
        val dx = m.tx - m.x; val dz = m.tz - m.z
        val d = sqrt(dx * dx + dz * dz)
        if (d > 2f) {
            turnToward(atan2(dx, dz), 50f, dt)
            walk(1.7f, dt)
        } else m.walkAmt += (0f - m.walkAmt) * min(1f, dt * 3f)
    }

    private fun turnToward(yaw: Float, degPerSec: Float, dt: Float) {
        val m = mon
        val d = wrapAngle(yaw - m.yaw)
        val step = (degPerSec * M4.DEG * dt * rate())
        val turned = d.coerceIn(-step, step)
        m.yaw = wrapAngle(m.yaw + turned)
        m.turnRate += (turned / max(dt, 1e-4f) - m.turnRate) * min(1f, dt * 8f)
    }

    private fun walk(speed: Float, dt: Float) {
        val m = mon
        val v = speed * rate()
        m.x += sin(m.yaw) * v * dt; m.z += cos(m.yaw) * v * dt
        m.walkAmt += (min(1.5f, v / 4f) - m.walkAmt) * min(1f, dt * 4f)
        val prev = m.walkPhase
        m.walkPhase += v * dt * 0.62f
        if ((prev / PI.toFloat()).toInt() != (m.walkPhase / PI.toFloat()).toInt()) footstep()
    }

    private fun footstep() {
        val m = mon
        event(E_STOMP, m.x, 0f, m.z)
        if (m.walkAmt > 0.8f) shake = max(shake, 0.06f * m.walkAmt)
        repeat(4) { sparks.add(Spark(m.x + (rnd.nextFloat() - 0.5f) * 2f, 0.1f, m.z + (rnd.nextFloat() - 0.5f) * 2f, (rnd.nextFloat() - 0.5f) * 1.5f, 0.5f + rnd.nextFloat(), (rnd.nextFloat() - 0.5f) * 1.5f, 1.1f, P_DUST)) }
    }

    private fun updateMonster(dt: Float) {
        val m = mon
        val h = hunter
        m.hurtFlash = max(0f, m.hurtFlash - dt * 4f)
        m.turnRate *= 1f - min(1f, dt * 4f)
        if (m.state != WState.DEAD && m.state != WState.AMBIENT) {
            m.fightT += dt
            if (m.flyCd > 0f) m.flyCd -= dt
            if (m.enraged) { m.rageT -= dt; if (m.rageT <= 0f) { m.enraged = false; m.rageDmg = 0f } }
            if (m.tired) { m.tiredT -= dt; if (m.tiredT <= 0f) { m.tired = false; m.fightT = 0f } }
            else if (!m.enraged && m.fightT > 170f) { m.tired = true; m.tiredT = 40f; note("Kaelos is tired", 0xFFB8D8FF.toInt()) }
        }
        val dx = h.x - m.x; val dz = h.z - m.z
        val dist = sqrt(dx * dx + dz * dz)
        val toH = atan2(dx, dz)
        val rel = wrapAngle(toH - m.yaw)
        // Breath: smoke and embers when enraged, drool when tired
        if (m.state != WState.DEAD) {
            if (m.enraged && rnd.nextFloat() < dt * 10f) sparks.add(Spark(rig.mouth[0], rig.mouth[1], rig.mouth[2], (rnd.nextFloat() - 0.5f) * 0.6f, 0.8f + rnd.nextFloat(), (rnd.nextFloat() - 0.5f) * 0.6f, 1.4f, if (rnd.nextFloat() < 0.6f) P_SMOKE else P_EMBER))
            if (m.tired && rnd.nextFloat() < dt * 4f) sparks.add(Spark(rig.mouth[0], rig.mouth[1] - 0.2f, rig.mouth[2], 0f, -0.5f, 0f, 1.2f, P_DROP))
        }
        m.t += dt * (if (m.state == WState.MOVE) rate() else 1f)
        when (m.state) {
            WState.AMBIENT -> {
                monsterAmbient(dt)
                val front = abs(rel) < 1.2f
                if (h.state != HState.FAINT && (dist < 9f || dist < 24f && front)) notice()
            }
            WState.ROAR -> {
                if (m.t < 0.5f) turnToward(toH, 90f, dt)
                m.walkAmt *= 1f - min(1f, dt * 5f)
                if (m.t > 0.55f && m.hitMask and 1 == 0) {
                    m.hitMask = m.hitMask or 1
                    event(E_ROAR, m.x, 4f, m.z)
                    shake = max(shake, 0.6f)
                    // Too close and you can only cover your ears (unless you rolled through it)
                    if (dist < 18f && !invulnerable && h.state != HState.FAINT && h.state != HState.KNOCK) {
                        h.state = HState.EARS; h.t = 0f; h.stunLen = 1.35f
                    }
                    repeat(30) { val a = rnd.nextFloat() * 6.283f; sparks.add(Spark(m.x + sin(a) * 3f, 0.2f, m.z + cos(a) * 3f, sin(a) * 6f, 0.4f, cos(a) * 6f, 0.9f, P_DUST)) }
                }
                if (m.t > 2.5f) toIdle(0.4f)
            }
            WState.IDLE -> {
                if (h.state == HState.FAINT) { m.walkAmt *= 1f - min(1f, dt * 3f); return }
                // Weak and hurt: limps away to its nest to sleep
                if (m.hp < Monster.MAX_HP * 0.18f && m.limp == 0f) {
                    m.limp = 1f; m.state = WState.LIMP; m.t = 0f
                    note("Kaelos is limping...", 0xFFD8C8A8.toInt())
                    return
                }
                turnToward(toH, 80f, dt)
                m.cooldown -= dt * rate()
                if (dist > 22f) walk(6.2f, dt)
                else if (dist > 10f && abs(rel) < 1f) walk(3.4f, dt)
                else m.walkAmt += (0f - m.walkAmt) * min(1f, dt * 4f)
                if (m.cooldown <= 0f) chooseMove(dist, rel)
            }
            WState.MOVE -> updateMove(dt, dist, toH, rel)
            WState.FLINCH -> { m.walkAmt *= 0.9f; if (m.t > 0.95f) toIdle(0.2f) }
            WState.TOPPLE -> {
                m.y = max(0f, m.y - dt * 9f)
                if (m.t > 0.4f && m.t - dt <= 0.4f) { shake = max(shake, 0.5f); footstep() }
                if (m.t > m.downLen + 1.1f) toIdle(0.3f)
            }
            WState.DAZED -> {
                if (rnd.nextFloat() < dt * 6f) { rig.at(WyvernRig.HEAD, 0f, 0.8f, 0.5f, tmp3); sparks.add(Spark(tmp3[0], tmp3[1], tmp3[2], (rnd.nextFloat() - 0.5f), 0.5f, (rnd.nextFloat() - 0.5f), 1f, P_STAR)) }
                if (m.t > m.downLen + 0.9f) toIdle(0.3f)
            }
            WState.LIMP -> {
                val nx = Land.NEST[0] - m.x; val nz = Land.NEST[1] - m.z
                val nd = sqrt(nx * nx + nz * nz)
                if (nd < 2.5f) { m.state = WState.SLEEP; m.t = 0f; m.nestHeal = Monster.MAX_HP * 0.06f; note("Kaelos has fallen asleep in its nest", 0xFFB8D8FF.toInt()); return }
                turnToward(atan2(nx, nz), 60f, dt)
                walk(2.3f, dt)
                // Struck while limping: sometimes it turns and fights
                if (m.hurtFlash > 0.95f && rnd.nextFloat() < 0.25f) { m.limp = 0.5f; toIdle(0.2f); m.enraged = true; m.rageT = 30f }
            }
            WState.SLEEP -> {
                m.walkAmt *= 0.9f
                if (m.nestHeal > 0f) { val a = min(m.nestHeal, 18f * dt); m.nestHeal -= a; m.hp = min(Monster.MAX_HP, m.hp + a) }
                if (rnd.nextFloat() < dt * 0.9f) { rig.at(WyvernRig.HEAD, 0f, 1f, 0.8f, tmp3); sparks.add(Spark(tmp3[0], tmp3[1], tmp3[2], 0.2f, 0.6f, 0f, 2.2f, P_ZZZ)) }
            }
            WState.DEAD -> { m.walkAmt = 0f; m.y = max(0f, m.y - dt * 9f) }
        }
        if (m.state == WState.LIMP && m.limp == 0.5f) m.limp = 0.5f
    }

    private fun toIdle(cool: Float = -1f) {
        val m = mon
        m.state = WState.IDLE; m.t = 0f; m.move = -1
        m.cooldown = if (cool >= 0f) cool else (if (m.enraged) 0.25f else 0.55f) + rnd.nextFloat() * (if (m.enraged) 0.4f else 0.9f)
    }

    private fun startMove(mv: Int) {
        val m = mon
        m.state = WState.MOVE; m.move = mv; m.t = 0f; m.hitMask = 0; m.shots = 0; m.trip = false
        m.fromX = m.x; m.fromZ = m.z
        m.lastMove = mv
        val h = hunter
        m.tx = h.x; m.tz = h.z
        when (mv) {
            Monster.SPIN -> m.turnTo = m.yaw
            Monster.HIP -> m.side = if (wrapAngle(atan2(h.x - m.x, h.z - m.z) - m.yaw) > 0f) 1f else -1f
            Monster.FLY -> { m.flyCd = 38f; m.shots = if (rnd.nextFloat() < 0.5f) 0 else 1 }
            Monster.CHARGE -> m.trip = rnd.nextFloat() < 0.3f
        }
        if (mv == Monster.FIRE && m.tired) m.move = Monster.FIZZLE
    }

    private fun chooseMove(dist: Float, rel: Float) {
        val m = mon
        val ar = abs(rel)
        val w = FloatArray(12)
        val rage = m.enraged
        if (ar > 2.1f && dist < 11f) {
            w[Monster.SPIN] = 3f; w[Monster.TURN] = 1.5f; w[Monster.HIP] = 0.4f
        } else if (ar > 1.0f && dist < 7f) {
            w[Monster.HIP] = 2.5f; w[Monster.SPIN] = 1.6f; w[Monster.TURN] = 1.2f
        } else if (dist < 7.5f) {
            w[Monster.BITE] = 2.4f; w[Monster.BITE2] = if (rage) 2f else 0.6f; w[Monster.HOP_FIRE] = 1.2f
            w[Monster.SPIN] = 0.9f; w[Monster.HIP] = 0.5f; w[Monster.FIRE] = 0f
        } else if (dist < 19f) {
            w[Monster.FIRE] = 1.5f; w[Monster.FIRE3] = if (rage) 1.6f else 0.2f; w[Monster.CHARGE] = 2.2f; w[Monster.POUNCE] = 1.8f
        } else {
            w[Monster.CHARGE] = 2.6f; w[Monster.FIRE] = 1.5f; w[Monster.FIRE3] = if (rage) 1.2f else 0f; w[Monster.POUNCE] = 0.6f
        }
        if (ar > 0.7f && dist >= 7f) { w[Monster.TURN] += 1.6f; w[Monster.CHARGE] *= 0.4f; w[Monster.FIRE] *= 0.5f; w[Monster.FIRE3] *= 0.3f; w[Monster.POUNCE] *= 0.4f }
        if (m.flyCd <= 0f && !m.tired && m.fightT > 30f) w[Monster.FLY] = if (dist > 8f) 1.4f else 0.8f
        if (m.tired) { w[Monster.FIRE3] = 0f; w[Monster.FLY] = 0f }
        // Not the same thing twice running (turning aside)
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
        // Aimed to come down on the target spot
        val vy = (0.5f - sy) / t + 4.9f * t
        fireballs.add(Fireball(sx, sy, sz, dx / hd * speed, vy, dz / hd * speed))
        event(E_FIRE, sx, sy, sz)
    }

    /** Hits with the parts in [mask] (bits of Monster.HEAD etc., plus 1 shl 8 for the feet) while they overlap the hunter. */
    private fun bodyHit(mask: Int, dmg: Float, heavy: Boolean, bit: Int, burn: Boolean = false): Boolean {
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
            hurtHunter(dmg, m.x, m.z, heavy, burn)
            return true
        }
        return false
    }

    private fun updateMove(dt: Float, dist: Float, toH: Float, rel: Float) {
        val m = mon
        val h = hunter
        val t = m.t
        val len = Monster.MOVE_LEN[m.move]
        when (m.move) {
            Monster.BITE, Monster.BITE2 -> {
                val bites = if (m.move == Monster.BITE2) 2 else 1
                for (b in 0 until bites) {
                    val o = b * 0.55f
                    if (t in o..o + 0.45f) turnToward(toH, 70f, dt)
                    if (t in o + 0.45f..o + 0.65f) { m.x += sin(m.yaw) * 6f * dt; m.z += cos(m.yaw) * 6f * dt }
                    if (t in o + 0.5f..o + 0.72f) {
                        if (t - dt < o + 0.5f) event(E_BITE, rig.mouth[0], rig.mouth[1], rig.mouth[2])
                        bodyHit(1 shl Monster.HEAD or (1 shl Monster.NECK), 22f, false, 1 shl b)
                    }
                }
            }
            Monster.SPIN -> {
                if (t < 0.7f) m.yaw = wrapAngle(m.yaw - dt * 0.7f)
                if (t in 0.75f..1.35f) {
                    val k = ease((t - 0.75f) / 0.6f)
                    m.yaw = wrapAngle(m.turnTo - 0.49f + k * 2f * PI.toFloat())
                    m.turnRate = 9f
                    if (t - dt < 0.75f) event(E_SPIN, m.x, 1.5f, m.z)
                    bodyHit(1 shl Monster.TAIL or (1 shl Monster.BODY), 28f, true, 1)
                }
                if (t > 1.35f && t < 1.6f) { m.turnRate *= 0.8f }
            }
            Monster.CHARGE -> {
                if (t < 0.7f) { turnToward(toH, 90f, dt); m.walkAmt *= 0.95f }
                else if (t < 2.9f) {
                    if (t < 1.4f) turnToward(toH, 45f, dt)
                    walk(13f, dt)
                    if (bodyHit(1 shl Monster.HEAD or (1 shl Monster.BODY) or (1 shl Monster.LEGS) or (1 shl Monster.NECK), 30f, true, 1)) {}
                    // Straight into a tree: dazed
                    for (tr in Land.TREES) {
                        val tx = tr[0] - m.x; val tz = tr[1] - m.z
                        if (tx * tx + tz * tz < (tr[2] + 2.3f) * (tr[2] + 2.3f) && abs(wrapAngle(atan2(tx, tz) - m.yaw)) < 0.8f) {
                            m.state = WState.DAZED; m.t = 0f; m.move = -1; m.downLen = 2.6f
                            event(E_CRASH, m.x, 3f, m.z); shake = max(shake, 0.7f)
                            note("Kaelos crashed into a tree!", 0xFFF0D890.toInt())
                            repeat(30) { sparks.add(Spark(tr[0] + (rnd.nextFloat() - 0.5f) * 6f, 8f + rnd.nextFloat() * 6f, tr[1] + (rnd.nextFloat() - 0.5f) * 6f, (rnd.nextFloat() - 0.5f), -1f, (rnd.nextFloat() - 0.5f), 4f, P_LEAF)) }
                            return
                        }
                    }
                } else {
                    if (m.trip && t < 3.0f) {
                        m.state = WState.DAZED; m.t = 0f; m.move = -1; m.downLen = 1.8f
                        event(E_TOPPLE, m.x, 1f, m.z)
                        repeat(20) { sparks.add(Spark(m.x + (rnd.nextFloat() - 0.5f) * 4f, 0.2f, m.z + (rnd.nextFloat() - 0.5f) * 4f, (rnd.nextFloat() - 0.5f) * 3f, 1f, (rnd.nextFloat() - 0.5f) * 3f, 1.2f, P_DUST)) }
                        return
                    }
                    // Skids to a stop, turning back toward you
                    val v = 13f * (1f - ease((t - 2.9f) / 0.7f))
                    m.x += sin(m.yaw) * v * dt; m.z += cos(m.yaw) * v * dt
                    turnToward(toH, 120f, dt)
                    m.walkAmt *= 0.95f
                    if (rnd.nextFloat() < dt * 20f) sparks.add(Spark(m.x, 0.1f, m.z, (rnd.nextFloat() - 0.5f) * 2f, 0.8f, (rnd.nextFloat() - 0.5f) * 2f, 1f, P_DUST))
                }
            }
            Monster.FIRE, Monster.FIZZLE -> {
                if (t < 0.85f) turnToward(toH, 80f, dt)
                m.walkAmt *= 0.9f
                if (t >= 0.95f && m.shots == 0) {
                    m.shots = 1
                    if (m.move == Monster.FIRE) {
                        // Leads a moving target a little
                        spawnFireball(h.x + h.vx * 0.4f, h.z + h.vz * 0.4f, 21f)
                    } else {
                        event(E_COUGH, rig.mouth[0], rig.mouth[1], rig.mouth[2])
                        repeat(16) { sparks.add(Spark(rig.mouth[0], rig.mouth[1], rig.mouth[2], (rnd.nextFloat() - 0.5f) * 1.5f, rnd.nextFloat() * 1.2f, (rnd.nextFloat() - 0.5f) * 1.5f, 1.6f, P_SMOKE)) }
                    }
                }
            }
            Monster.FIRE3 -> {
                if (t < 0.85f) turnToward(toH, 90f, dt)
                val times = floatArrayOf(0.95f, 1.6f, 2.25f)
                if (m.shots < 3 && t >= times[m.shots]) {
                    val off = floatArrayOf(-0.32f, 0f, 0.32f)[m.shots]
                    spawnFireball(h.x, h.z, 22f, off)
                    m.shots++
                }
            }
            Monster.HOP_FIRE -> {
                if (t in 0.25f..0.75f) {
                    val k = (t - 0.25f) / 0.5f
                    m.x -= sin(m.yaw) * 14f * dt; m.z -= cos(m.yaw) * 14f * dt
                    m.y = sin(k * PI.toFloat()) * 1.6f
                    if (t - dt < 0.25f) { event(E_WING, m.x, 3f, m.z); wingGust(6f, 0f) }
                } else m.y = max(0f, m.y - dt * 6f)
                if (t > 0.75f && t - dt <= 0.75f) footstep()
                if (t < 1f) turnToward(toH, 60f, dt)
                if (t >= 1.05f && m.shots == 0) { m.shots = 1; if (m.tired) event(E_COUGH, rig.mouth[0], rig.mouth[1], rig.mouth[2]) else spawnFireball(h.x, h.z, 24f) }
            }
            Monster.HIP -> {
                if (t in 0.45f..0.65f) {
                    val lx = cos(m.yaw); val lz = -sin(m.yaw)
                    m.x += lx * m.side * 16f * dt; m.z += lz * m.side * 16f * dt
                    bodyHit(1 shl Monster.BODY or (1 shl Monster.LEGS) or (1 shl Monster.TAIL), 22f, true, 1)
                }
                if (t > 0.66f && t - dt <= 0.66f) footstep()
            }
            Monster.POUNCE -> {
                if (t < 0.55f) {
                    turnToward(toH, 90f, dt)
                    val ax = h.x - m.x; val az = h.z - m.z
                    val ad = sqrt(ax * ax + az * az).coerceAtLeast(0.1f)
                    val go = min(ad - 2.5f, 12f).coerceAtLeast(0f)
                    m.tx = m.x + ax / ad * go; m.tz = m.z + az / ad * go
                    m.fromX = m.x; m.fromZ = m.z
                } else if (t < 1.0f) {
                    val k = (t - 0.55f) / 0.45f
                    m.x = m.fromX + (m.tx - m.fromX) * k; m.z = m.fromZ + (m.tz - m.fromZ) * k
                    m.y = sin(k * PI.toFloat()) * 2.6f
                    if (t - dt < 0.55f) { event(E_WING, m.x, 3f, m.z) }
                } else {
                    m.y = 0f
                    if (m.hitMask and 1 == 0) {
                        m.hitMask = m.hitMask or 1
                        footstep(); shake = max(shake, 0.4f)
                        val fx = m.x + sin(m.yaw) * 1.2f; val fz = m.z + cos(m.yaw) * 1.2f
                        val hx = h.x - fx; val hz = h.z - fz
                        if (hx * hx + hz * hz < 3.4f * 3.4f) hurtHunter(26f, fx, fz, true)
                        repeat(24) { val a = rnd.nextFloat() * 6.283f; sparks.add(Spark(fx + sin(a) * 2f, 0.1f, fz + cos(a) * 2f, sin(a) * 4f, 0.8f, cos(a) * 4f, 1f, P_DUST)) }
                    }
                }
            }
            Monster.FLY -> updateFly(dt, toH)
            Monster.TURN -> {
                turnToward(toH, 260f, dt)
                m.y = sin((t / 0.9f).coerceIn(0f, 1f) * PI.toFloat()) * 0.5f
                if (t > 0.85f && t - dt <= 0.85f) footstep()
            }
        }
        if (m.state == WState.MOVE && m.t >= len) { m.y = 0f; toIdle() }
    }

    private fun wingGust(radius: Float, stagger: Float) {
        val m = mon; val h = hunter
        repeat(26) { val a = rnd.nextFloat() * 6.283f; sparks.add(Spark(m.x + sin(a) * 2f, 0.15f, m.z + cos(a) * 2f, sin(a) * 7f, 0.5f, cos(a) * 7f, 1f, P_DUST)) }
        if (stagger <= 0f) return
        val dx = h.x - m.x; val dz = h.z - m.z
        if (dx * dx + dz * dz < radius * radius && !invulnerable && (h.state == HState.IDLE || h.state == HState.SWING || h.state == HState.DRINK)) {
            h.state = HState.STAGGER; h.t = 0f; h.stunLen = stagger
            val l = sqrt(dx * dx + dz * dz).coerceAtLeast(0.1f)
            h.vx = dx / l * 3f; h.vz = dz / l * 3f
        }
    }

    /** Up into the air: either fire from above, or a dive with its talons. Then down again. */
    private fun updateFly(dt: Float, toH: Float) {
        val m = mon; val h = hunter
        val t = m.t
        val flapPeriod = 0.62f
        if ((t / flapPeriod).toInt() != ((t - dt) / flapPeriod).toInt()) event(E_WING, m.x, m.y + 3f, m.z)
        when {
            t < 1.3f -> {
                turnToward(toH, 60f, dt)
                if (t > 0.4f) m.y = min(6f, m.y + dt * 7f)
                if (t > 0.6f && t - dt <= 0.6f) wingGust(8f, 0.8f)
            }
            t < 5.6f -> {
                // Hovering: drifts to keep its distance and faces you
                m.y += (6f + sin(t * 2.4f) * 0.3f - m.y) * min(1f, dt * 3f)
                turnToward(toH, 70f, dt)
                val dx = h.x - m.x; val dz = h.z - m.z; val d = sqrt(dx * dx + dz * dz)
                if (m.shots == 0) {
                    if (d < 9f) { m.x -= sin(m.yaw) * 2.5f * dt; m.z -= cos(m.yaw) * 2.5f * dt }
                    if ((t >= 2.2f && m.hitMask and 2 == 0) || (t >= 3.6f && m.hitMask and 4 == 0)) {
                        m.hitMask = m.hitMask or (if (t < 3.6f) 2 else 4)
                        spawnFireball(h.x, h.z, 24f)
                    }
                } else {
                    // Talon dive: rises, then strikes down at where you stood
                    if (t < 2.4f) { m.tx = h.x; m.tz = h.z; m.fromX = m.x; m.fromZ = m.z }
                    else if (t < 3.1f) {
                        val k = ease((t - 2.4f) / 0.7f)
                        m.x = m.fromX + (m.tx - m.fromX) * k; m.z = m.fromZ + (m.tz - m.fromZ) * k
                        m.y = 6f - 4.6f * sin(k * PI.toFloat() * 0.5f)
                        bodyHit(1 shl Monster.LEGS, 32f, true, 8)
                    } else if (t < 3.8f) {
                        m.y += (5.5f - m.y) * min(1f, dt * 3f)
                    }
                }
            }
            else -> {
                // Landing
                m.y = max(0f, m.y - dt * 4.2f)
                if (m.y <= 0f && m.hitMask and 16 == 0) { m.hitMask = m.hitMask or 16; footstep(); wingGust(7f, 0.6f) }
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
                repeat(36) {
                    val a = rnd.nextFloat() * 6.283f; val s = rnd.nextFloat() * 6f
                    sparks.add(Spark(f.x, max(0.3f, f.y), f.z, sin(a) * s, 1f + rnd.nextFloat() * 5f, cos(a) * s, 0.6f + rnd.nextFloat() * 0.4f, if (it2(rnd)) P_FLAME else P_EMBER))
                }
                repeat(10) { sparks.add(Spark(f.x, 0.6f, f.z, (rnd.nextFloat() - 0.5f) * 2f, 1f + rnd.nextFloat(), (rnd.nextFloat() - 0.5f) * 2f, 2f, P_SMOKE)) }
                val hx = h.x - f.x; val hz = h.z - f.z
                if (hx * hx + hz * hz < 1.9f * 1.9f) hurtHunter(26f, f.x, f.z, true, burn = true)
                fires.add(FirePatch(f.x, f.z))
            }
        }
        val pit = fires.iterator()
        while (pit.hasNext()) {
            val p = pit.next()
            p.t += dt; p.tick -= dt
            if (rnd.nextFloat() < dt * 30f * (1f - p.t / 4f)) {
                val a = rnd.nextFloat() * 6.283f; val r = rnd.nextFloat() * 2f
                sparks.add(Spark(p.x + sin(a) * r, 0.1f, p.z + cos(a) * r, 0f, 1.5f + rnd.nextFloat(), 0f, 0.55f, P_FLAME))
            }
            val hx = h.x - p.x; val hz = h.z - p.z
            if (p.tick <= 0f && hx * hx + hz * hz < 1.8f * 1.8f && !invulnerable && h.state != HState.FAINT) {
                p.tick = 0.6f
                h.hp -= 2f; dmgBy[14] += 2f; h.red = max(h.hp, h.red - 1f); h.hurtFlash = 0.5f; h.sinceHit = 0f
                if (h.burnT < 2f) h.burnT = 2f
                if (h.hp <= 0f) faint()
            }
            if (p.t > 4f) pit.remove()
        }
    }

    private fun it2(r: Random) = r.nextFloat() < 0.65f

    // ------------------------------------------------------------------ pose and hit spheres

    private fun poseAndRig(dt: Float) {
        val m = mon
        val h = hunter
        targetPose(dt)
        val snappy = m.state == WState.MOVE || m.state == WState.FLINCH || m.state == WState.TOPPLE
        pose.blendToward(want, 1f - exp(-dt * (if (snappy) 16f else 8f)))
        val dx = h.x - m.x; val dz = h.z - m.z
        val rel = wrapAngle(atan2(dx, dz) - m.yaw) / M4.DEG
        val d = sqrt(dx * dx + dz * dz)
        val lookPitch = (atan2(3.6f - 1.4f, max(2f, d)) / M4.DEG) * 0.8f
        rig.evaluate(m.x, m.y, m.z, m.yaw, pose, m.walkPhase, m.walkAmt, time, dt, m.turnRate, rel, lookPitch, m.limp, m.tailCut)
        buildSpheres()
    }

    private fun sphere(frame: Int, x: Float, y: Float, z: Float, r: Float, part: Int) {
        if (hsCount >= hsX.size) return
        rig.at(frame, x, y, z, tmp3)
        hsX[hsCount] = tmp3[0]; hsY[hsCount] = tmp3[1]; hsZ[hsCount] = tmp3[2]; hsR[hsCount] = r; hsP[hsCount] = part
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

    /** What Kaelos's body is doing right now: the pose its skeleton moves toward. */
    private fun targetPose(dt: Float) {
        val m = mon
        val q = want
        q.reset()
        val time = time
        val breathe = sin(time * 1.15f)
        q.chestPitch = breathe * 1.5f
        q.wingOpen = 0.03f + 0.02f * breathe
        q.jaw = if (m.enraged) 0.12f + 0.06f * sin(time * 3f) else if (m.tired) 0.28f else 0.02f
        q.neckPitch = 4f * m.walkAmt
        val t = m.t
        when (m.state) {
            WState.AMBIENT -> {
                if (m.sniff > 0f) { val k = ease(min(m.sniff, 3f - m.sniff) / 0.6f); q.neckPitch = 55f * k; q.headPitch = 25f * k; q.look = 1f - k }
                q.look *= 0.3f
            }
            WState.ROAR -> {
                val up = ease(t / 0.5f); val roar = ease((t - 0.45f) / 0.2f) * (1f - ease((t - 1.9f) / 0.5f))
                q.bodyPitch = -8f * up * (1f - roar); q.neckPitch = -30f * up * (1f - roar) + 22f * roar; q.headPitch = -20f * up * (1f - roar) - 12f * roar
                q.jaw = 0.25f * up + 0.75f * roar; q.wingOpen = 0.55f * roar + 0.1f * up; q.wingFwd = 0.2f * up + 0.35f * roar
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
            WState.DAZED -> {
                val down = ease(t / 0.35f) * (1f - ease((t - m.downLen) / 0.9f))
                q.crouch = 1.6f * down; q.bodyPitch = 12f * down; q.neckPitch = 50f * down; q.headPitch = 18f * down; q.jaw = 0.3f * down
                q.wingOpen = 0.6f * down; q.wingFlap = -18f * down; q.shake = 1.2f * down; q.look = 1f - down; q.tailPitch = -6f * down
                q.kneeL = 40f * down; q.kneeR = 40f * down
            }
            WState.LIMP -> { q.neckPitch = 18f; q.headPitch = 10f; q.tailPitch = -8f; q.jaw = 0.18f + 0.06f * sin(time * 4f); q.look = 0.3f }
            WState.SLEEP -> {
                val k = ease(t / 1.5f)
                q.crouch = 2.0f * k; q.bodyPitch = 5f * k; q.neckPitch = 55f * k; q.neckYaw = 75f * k; q.headPitch = 20f * k
                q.tailYaw = 110f * k; q.wingOpen = 0.12f; q.look = 1f - k; q.kneeL = 50f * k; q.kneeR = 50f * k
                q.chestPitch = sin(time * 0.8f) * 2f; q.jaw = 0f
            }
            WState.DEAD -> {
                val k = ease(t / 1.6f)
                q.bodyRoll = 84f * k; q.crouch = 2.0f * k; q.neckPitch = 30f * k; q.jaw = 0.55f * k; q.look = 0f
                q.wingOpen = 0.5f * k; q.tailPitch = -10f * k; q.legL = 18f * k; q.kneeL = 30f * k; q.kneeR = 15f * k
                if (t < 1.4f) q.shake = 2f * (1f - k)
            }
        }
        if (m.tired && m.state == WState.IDLE) { q.neckPitch += 14f; q.headPitch += 6f; q.tailPitch -= 6f }
    }

    private fun movePose(q: WPose, t: Float) {
        val m = mon
        when (m.move) {
            Monster.BITE, Monster.BITE2 -> {
                val bites = if (m.move == Monster.BITE2) 2 else 1
                var best = 0f; var pull = 0f
                for (b in 0 until bites) {
                    val o = b * 0.55f
                    pull = max(pull, ease((t - o) / 0.4f) * (1f - ease((t - o - 0.45f) / 0.08f)))
                    best = max(best, ease((t - o - 0.45f) / 0.1f) * (1f - ease((t - o - 0.75f) / 0.4f)))
                }
                q.neckPitch = -18f * pull + 42f * best; q.headPitch = -10f * pull + 12f * best
                q.jaw = 0.35f * pull + (if (best > 0.1f && best < 0.8f) 1f else 0.2f) * best
                q.chestPitch = 8f * best; q.bodyPitch = 6f * best; q.crouch = 0.2f * pull + 0.35f * best
            }
            Monster.SPIN -> {
                val coil = ease(t / 0.7f) * (1f - ease((t - 0.75f) / 0.1f))
                val spin = ease((t - 0.7f) / 0.1f) * (1f - ease((t - 1.35f) / 0.5f))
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
            Monster.FIRE, Monster.FIZZLE, Monster.FIRE3 -> {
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
                if (m.move == Monster.FIZZLE) {
                    val droop = ease((t - 1.0f) / 0.3f)
                    q.neckPitch += 60f * droop; q.headPitch += 30f * droop; q.crouch = 0.45f * droop; q.shake = 2.5f * droop * (1f - ease((t - 2f) / 0.4f)); q.look = 1f - droop
                }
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
                val up = if (m.t < 5.6f) 1f else 1f - ease((m.t - 5.6f) / 1.6f)
                q.wingOpen = up; q.wingFlap = sin(m.t * 10.1f) * 38f * up
                q.crouch = if (m.t < 0.6f) 0.7f * ease(m.t / 0.4f) else -0.2f * up
                q.legL = 18f * up; q.legR = 18f * up; q.kneeL = 30f * up; q.kneeR = 30f * up; q.tailPitch = -14f * up; q.neckPitch = 12f * up
                if (m.shots == 1 && m.t in 2.2f..3.3f) {
                    val dive = ease((m.t - 2.3f) / 0.2f) * (1f - ease((m.t - 3.0f) / 0.3f))
                    q.bodyPitch = -25f * dive; q.legL = 45f * dive + 18f * (1f - dive); q.legR = 45f * dive + 18f * (1f - dive); q.jaw = 0.5f * dive
                }
                if (m.shots == 0) {
                    for (o in floatArrayOf(2.2f, 3.6f)) {
                        val r = ease((m.t - o + 0.5f) / 0.45f) * (1f - ease((m.t - o) / 0.4f))
                        q.neckPitch -= 30f * r; q.jaw = max(q.jaw, r)
                    }
                }
            }
            Monster.TURN -> { val k = sin((t / 0.9f).coerceIn(0f, 1f) * PI.toFloat()); q.crouch = 0.4f * k; q.wingOpen = 0.3f * k; q.tailPitch = 8f * k }
        }
    }

    // ------------------------------------------------------------------ world

    private fun collide() {
        val h = hunter; val m = mon
        // The hunter can't stand inside Kaelos (unless it's in the air)
        if (m.state != WState.DEAD || true) {
            for (i in 0 until hsCount) {
                if (hsP[i] != Monster.BODY && hsP[i] != Monster.LEGS) continue
                if (hsY[i] - hsR[i] > 1.8f) continue
                val dx = h.x - hsX[i]; val dz = h.z - hsZ[i]
                val d = sqrt(dx * dx + dz * dz); val mn = hsR[i] * 0.85f + Hunter.RADIUS
                if (d < mn && d > 0.001f) { h.x = hsX[i] + dx / d * mn; h.z = hsZ[i] + dz / d * mn }
            }
        }
        for (tr in Land.TREES) {
            push(h, tr[0], tr[1], tr[2] + Hunter.RADIUS, true)
            if (m.y < 4f) push(null, tr[0], tr[1], tr[2] + 1.6f, false)
        }
        val d = sqrt(h.x * h.x + h.z * h.z)
        if (d > Land.R - 2f) { h.x *= (Land.R - 2f) / d; h.z *= (Land.R - 2f) / d }
        val md = sqrt(m.x * m.x + m.z * m.z)
        if (md > Land.R - 5f) { m.x *= (Land.R - 5f) / md; m.z *= (Land.R - 5f) / md }
    }

    private fun push(h: Hunter?, x: Float, z: Float, r: Float, hunter: Boolean) {
        if (hunter && h != null) {
            val dx = h.x - x; val dz = h.z - z; val d = sqrt(dx * dx + dz * dz)
            if (d < r && d > 0.001f) { h.x = x + dx / d * r; h.z = z + dz / d * r }
        } else {
            val m = mon
            val dx = m.x - x; val dz = m.z - z; val d = sqrt(dx * dx + dz * dz)
            if (d < r && d > 0.001f) { m.x = x + dx / d * r; m.z = z + dz / d * r }
        }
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
                P_FLAME -> { s.vy += 1.5f * dt }
                P_LEAF -> { s.vx = sin(s.life * 3f + s.x) * 0.8f; s.vy = -0.9f; if (s.y < 0.05f) { s.y = 0.05f; s.vy = 0f; s.vx = 0f } }
                P_POLLEN -> { s.vx += sin(time * 0.7f + s.z) * 0.05f * dt; s.vy = sin(time + s.x) * 0.08f }
                P_HEAL, P_STAR, P_ZZZ -> {}
                P_MIST -> { s.vy *= 0.99f }
            }
        }
        // Pollen drifting in the sunlight, and mist off the waterfall
        if (sparks.size < 700) {
            if (rnd.nextFloat() < dt * 10f) {
                val a = rnd.nextFloat() * 6.283f; val r = rnd.nextFloat() * 30f
                val cx = hunter.x + sin(a) * r; val cz = hunter.z + cos(a) * r
                sparks.add(Spark(cx, 0.5f + rnd.nextFloat() * 4f, cz, (rnd.nextFloat() - 0.5f) * 0.3f, 0f, (rnd.nextFloat() - 0.5f) * 0.3f, 5f + rnd.nextFloat() * 4f, P_POLLEN))
            }
            if (rnd.nextFloat() < dt * 8f) sparks.add(Spark(47f + rnd.nextFloat() * 2f, 0.5f + rnd.nextFloat() * 2f, 10f + (rnd.nextFloat() - 0.5f) * 5f, -(0.5f + rnd.nextFloat()), 0.4f, (rnd.nextFloat() - 0.5f) * 0.6f, 3f, P_MIST))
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
        // A little further back near Kaelos, so it fits on screen
        val near = if (!title && m.state != WState.DEAD) {
            val dx = m.x - h.x; val dz = m.z - h.z
            (1f - (sqrt(dx * dx + dz * dz) - 6f) / 20f).coerceIn(0f, 1f)
        } else 0f
        var dist = if (title) 38f else 7.2f + 2.2f * near
        val height = if (title) 15f else 2.9f + 1.0f * near + (if (m.y > 2f && locked) 1.2f else 0f)
        val cx0 = if (title) 4f else h.x
        val cz0 = if (title) 6f else h.z
        for (i in 0 until 10) {
            val tx = cx0 - fx * dist; val tz = cz0 - fz * dist
            if (title || tx * tx + tz * tz < (Land.R + 2f) * (Land.R + 2f)) break
            dist *= 0.88f
        }
        val tx = cx0 - fx * dist; val tz = cz0 - fz * dist
        val k = if (dt <= 0f) 0f else min(1f, dt * 8f)
        camX += (tx - camX) * k; camZ += (tz - camZ) * k; camY += (height - camY) * k
        var lx = cx0 + fx * 2.5f; var lz = cz0 + fz * 2.5f; var ly = if (title) 2.5f else 1.6f + 0.6f * near
        if (locked && !title) { lx = h.x * 0.55f + m.x * 0.45f; lz = h.z * 0.55f + m.z * 0.45f; ly = 1.8f + m.y * 0.4f + 0.5f * near }
        lookX += (lx - lookX) * k; lookY += (ly - lookY) * k; lookZ += (lz - lookZ) * k
        shake = max(0f, shake - dt * 1.5f)
    }

    // ------------------------------------------------------------------ for the test hunter

    /** Seconds until Kaelos's current blow reaches you, roughly (99 when nothing is coming). */
    fun threat(): Float {
        val m = mon
        val r = (if (m.enraged) 1.18f else 1f) * (if (m.tired) 0.82f else 1f)
        var best = 99f
        if (m.state == WState.ROAR && m.hitMask and 1 == 0) best = (0.55f - m.t)
        if (m.state == WState.MOVE) {
            val t = m.t
            val hit = when (m.move) {
                Monster.BITE -> 0.5f; Monster.BITE2 -> if (t < 0.75f) 0.5f else 1.05f
                Monster.SPIN -> 0.8f; Monster.CHARGE -> if (t < 0.7f) 0.7f + distTo() / 13f - 0.5f else -1f
                Monster.HIP -> 0.45f; Monster.POUNCE -> 1.0f
                Monster.FLY -> if (m.shots == 1 && t < 3.0f) 2.6f else if (m.shots == 0 && t < 2.2f) 2.2f + distTo() / 24f else if (m.shots == 0 && t < 3.6f) 3.6f + distTo() / 24f else if (t < 0.6f) 0.6f else -1f
                Monster.FIRE -> if (m.shots == 0) 0.95f + mouthDist() / 21f else -1f
                Monster.FIRE3 -> if (m.shots < 3) floatArrayOf(0.95f, 1.6f, 2.25f)[m.shots] + mouthDist() / 22f else -1f
                Monster.HOP_FIRE -> if (m.shots == 0) 1.05f + (mouthDist() + 7f) / 24f else -1f
                else -> -1f
            }
            if (hit >= 0f && hit > t - 0.05f) best = (hit - t) / r
            if (m.move == Monster.CHARGE && t in 0.7f..2.9f && distTo() < 7f) best = min(best, 0.15f)
        }
        for (f in fireballs) {
            val dx = hunter.x - f.x; val dz = hunter.z - f.z
            val d = sqrt(dx * dx + dz * dz); val v = sqrt(f.vx * f.vx + f.vz * f.vz).coerceAtLeast(1f)
            best = min(best, d / v)
        }
        return best
    }

    fun distTo(): Float { val dx = mon.x - hunter.x; val dz = mon.z - hunter.z; return sqrt(dx * dx + dz * dz) }

    /** How far the fire has to travel: from Kaelos's mouth, less the blast's reach. */
    private fun mouthDist(): Float {
        val dx = rig.mouth[0] - hunter.x; val dz = rig.mouth[2] - hunter.z
        return (sqrt(dx * dx + dz * dz) - 2f).coerceAtLeast(0f)
    }
}
