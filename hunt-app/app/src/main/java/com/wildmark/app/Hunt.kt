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

/** The hunting ground, a ruined castle: its size, the camp by the gate, the lair by the keep doors, the columns, the braziers. */
object Land {
    const val R = 44f
    /** The camp, just inside the gatehouse: you start here, and come back here when you faint. */
    val CAMP = floatArrayOf(0f, -38.5f)
    /** Where the beast goes to sleep when it's badly hurt: before the keep's great door. */
    val NEST = floatArrayOf(0f, 37f)
    /** Columns you can't pass through: x, z, radius, height (a beast charging into one is dazed). */
    val TREES = run {
        val list = ArrayList<FloatArray>()
        for (i in 0 until 10) {
            if (i == 5) continue // (the way in from the gate stays open)
            val a = (i / 10.0 * 2 * PI + PI / 10).toFloat()
            list.add(floatArrayOf(sin(a) * 34f, cos(a) * 34f, 1.35f, if (i % 3 == 1) 4.5f else 11f))
        }
        list.toTypedArray()
    }
    /** Braziers burning round the courtyard: x, z (set either side of the gate and the keep door, not in front of them). */
    val BRAZIERS = Array(8) { i -> val a = ((i + 0.5) / 8.0 * 2 * PI).toFloat(); floatArrayOf(sin(a) * 41.5f, cos(a) * 41.5f) }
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
    /** Paralysed by a shock: lightning crackling over the armour (seconds left). */
    var shockT = 0f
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
    var x = 4f; var y = 0f; var z = 14f; var yaw = PI.toFloat() * 0.8f
    var hp = MAX_HP
    var state = WState.AMBIENT; var t = 0f
    var move = -1; var side = 1f
    var cooldown = 1f
    var noticed = false
    var enraged = false; var rageT = 0f; var rageDmg = 0f
    var tired = false; var tiredT = 0f; var fightT = 0f
    var flyCd = 25f
    var sub = 0
    var tick = 0f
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
        const val MAX_HP = 13500f
        const val NAME = "VORRUN"
        const val TITLE = "THE PALE THUNDER"
        const val HEAD = 0; const val NECK = 1; const val BODY = 2; const val WING_L = 3; const val WING_R = 4; const val LEGS = 5; const val TAIL = 6
        const val PARTS = 7
        /** How well a blade bites each part (1 = fully). */
        val HITZONE = floatArrayOf(0.8f, 0.5f, 0.4f, 0.45f, 0.45f, 0.45f, 0.6f)
        // Moves
        const val BITE = 0; const val STRETCH = 1; const val SPIN = 2; const val CHARGE = 3; const val BOLT = 4; const val BOLT3 = 5
        const val HOP_BOLT = 6; const val HIP = 7; const val POUNCE = 8; const val FLY = 9; const val SHOCK = 10; const val TURN = 11
        /** Tired, it tries to discharge or spit and only sputters. */
        const val FIZZLE = 12
        const val MOVES = 13
        val MOVE_LEN = floatArrayOf(1.3f, 1.9f, 2.4f, 3.7f, 2.0f, 2.2f, 2.1f, 1.45f, 1.9f, 8.2f, 3.2f, 0.9f, 2.6f)
    }
}

class Spark(var x: Float, var y: Float, var z: Float, var vx: Float, var vy: Float, var vz: Float, var life: Float, val kind: Int) {
    val maxLife = life
}

class DmgNum(val x: Float, val y: Float, val z: Float, val value: Int, val weak: Boolean) { var t = 0f }
/** A ball of lightning rolling along the ground. */
class Orb(var x: Float, var z: Float, val vx: Float, val vz: Float, val life: Float) { var t = 0f; val y = 0.75f }
/** A bolt called down from the sky: the ground crackles where it will fall, then it strikes. */
class Strike(val x: Float, val z: Float, val delay: Float) { var t = 0f; var struck = false }
/** Stones left charged where lightning struck. */
class Field(val x: Float, val z: Float, val life: Float) { var t = 0f; var tick = 0f }
class Note(val text: String, val color: Int) { var t = 0f }
class TailPiece(val x: Float, val z: Float, val yaw: Float) { var t = 0f; var carved = false }

/**
 * The whole hunt: one hunter, one pale beast, one ruined castle. No Android code, so it can be checked and played by a test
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
    val orbs = ArrayList<Orb>()
    val strikes = ArrayList<Strike>()
    val fields = ArrayList<Field>()
    /** Once it's enraged: seconds to the next flash of far lightning. */
    private var skyFlashT = 6f
    val notes = ArrayList<Note>()
    var tail: TailPiece? = null
    /** The big name card when Vorrun first roars (seconds shown, -1 = not showing). */
    var introCard = -1f
    var carvesLeft = 3
    val rewards = ArrayList<String>()
    /** A short slowing of time: hits bite (hit-stop), counters and the final blow linger. */
    private var stopT = 0f; private var slowT = 0f; private var slowK = 1f
    var flash = 0f
    var counterFlash = 0f
    /** Damage taken, by what dealt it (Vorrun's move + 1, 0 = no move; 13 burning, 14 burning ground, 15 roar or other). For testing. */
    val dmgBy = FloatArray(16)

    // Camera
    var camYaw = 0f
    var locked = false
    var camX = 0f; var camY = 3f; var camZ = -56f
    var lookX = 0f; var lookY = 1.5f; var lookZ = -48f
    var shake = 0f

    // Hit spheres on Vorrun (worked out from the skeleton every frame)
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
        const val E_SHOCK = 25; const val E_GROWL = 26; const val E_COUGH = 27; const val E_STEP = 28; const val E_SPIN = 29
        const val E_CHARGE = 30; const val E_THUNDER = 31; const val E_LAND = 32
        const val EVENTS = 33
        // Particle kinds
        const val P_SPARK = 0; const val P_EMBER = 1; const val P_DUST = 2; const val P_SMOKE = 3; const val P_ASH = 4
        const val P_DROP = 5; const val P_FLAME = 6; const val P_LEAF = 7; const val P_HEAL = 8; const val P_STAR = 9; const val P_ZZZ = 10
        const val P_MIST = 11; const val P_BLOOD = 12; const val P_ZAP = 13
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
        sparks.clear(); nums.clear(); orbs.clear(); strikes.clear(); fields.clear(); notes.clear(); rewards.clear(); skyFlashT = 6f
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

    /** Back to the title screen: a fresh valley, Vorrun wandering, the camera circling. */
    fun toTitle() {
        hunter = Hunter(); mon = Monster()
        sparks.clear(); nums.clear(); orbs.clear(); strikes.clear(); fields.clear(); notes.clear()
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
        updateStorm(dt)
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

    /** Within reach to carve: Vorrun's body, or the severed tail. */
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
        if (h.shockT > 0f && h.state != HState.FAINT) {
            h.shockT -= dt
            if (rnd.nextFloat() < dt * 45f) sparks.add(Spark(h.x + (rnd.nextFloat() - 0.5f) * 0.7f, 0.3f + rnd.nextFloat() * 1.5f, h.z + (rnd.nextFloat() - 0.5f) * 0.7f, (rnd.nextFloat() - 0.5f) * 3f, (rnd.nextFloat() - 0.5f) * 3f, (rnd.nextFloat() - 0.5f) * 3f, 0.15f, P_ZAP))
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
        h.x += h.vx * dt; h.z += h.vz * dt
        h.speedNow = sqrt(h.vx * h.vx + h.vz * h.vz)
        val prevPhase = h.walkPhase
        h.walkPhase += h.speedNow * dt * 2.1f
        if ((prevPhase / PI.toFloat()).toInt() != (h.walkPhase / PI.toFloat()).toInt() && h.speedNow > 1f) {
            event(E_STEP, h.x, 0f, h.z)
            if (h.speedNow > 5f) sparks.add(Spark(h.x, 0.05f, h.z, (rnd.nextFloat() - 0.5f) * 0.6f, 0.4f, (rnd.nextFloat() - 0.5f) * 0.6f, 0.7f, P_DUST))
        }
    }

    private fun faceTo(h: Hunter, yaw: Float) { h.yaw = yaw }

    private fun startRoll(h: Hunter, wx: Float, wz: Float, stick: Float) {
        bufRoll = 0f
        h.yaw = if (stick > 0.15f) atan2(wx, wz) else h.yaw
        h.state = HState.ROLL; h.t = 0f
        event(E_ROLL, h.x, 0.3f, h.z)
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

    /** The blade meets Vorrun: finds the part it bites, and how hard. True if it hit anything. */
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

    private val BODY_TABLE = listOf("Pale Hide" to 30, "Rubbery Skin" to 26, "Thunder Sac" to 16, "Vorrun Fang" to 14, "Pale Webbing" to 10, "Pale Tail Pad" to 4)
    private val TAIL_TABLE = listOf("Vorrun Tail" to 50, "Pale Hide" to 25, "Thunder Sac" to 15, "Pale Tail Pad" to 10)

    private fun roll(table: List<Pair<String, Int>>): String {
        var r = rnd.nextInt(table.sumOf { it.second })
        for ((n, w) in table) { if (r < w) return n; r -= w }
        return table[0].first
    }

    private fun faint() {
        val h = hunter
        if (h.state == HState.FAINT) return
        h.hp = 0f; h.state = HState.FAINT; h.t = 0f; h.shockT = 0f; h.healLeft = 0f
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

    /** One of Vorrun's blows reaches the hunter. [heavy] throws you down; [shock] paralyses you for a moment. */
    private fun hurtHunter(dmg0: Float, fromX: Float, fromZ: Float, heavy: Boolean, shock: Boolean = false): Boolean {
        val h = hunter
        if (h.state == HState.FAINT || result != RESULT_NONE && result != RESULT_WON) return false
        if (h.state == HState.COUNTER && h.t in 0.04f..0.5f) { counterSuccess(fromX, fromZ); return false }
        if (invulnerable) return false
        val dmg = dmg0 * (if (mon.enraged) 1.15f else 1f)
        dmgBy[(mon.move + 1).coerceIn(0, 13)] += dmg
        h.hp -= dmg; h.red = min(Hunter.MAX_HP, h.hp + dmg * 0.6f)
        h.hurtFlash = 1f; h.sinceHit = 0f
        shake = max(shake, if (heavy) 0.45f else 0.25f)
        val dx = h.x - fromX; val dz = h.z - fromZ
        val l = sqrt(dx * dx + dz * dz).coerceAtLeast(0.01f)
        repeat(8) { sparks.add(Spark(h.x, 1.1f, h.z, (rnd.nextFloat() - 0.5f) * 4f, rnd.nextFloat() * 3f, (rnd.nextFloat() - 0.5f) * 4f, 0.45f, if (shock) P_ZAP else P_SPARK)) }
        if (h.hp <= 0f) { h.vx = dx / l * 6f; h.vz = dz / l * 6f; faint(); return true }
        if (shock) h.shockT = if (heavy) 0.6f else 1.2f
        if (heavy) {
            h.state = HState.KNOCK; h.t = 0f; h.stunLen = 1.55f
            h.vx = dx / l * 8.5f; h.vz = dz / l * 8.5f; h.yaw = atan2(-dx, -dz)
            event(E_KNOCK, h.x, 0.5f, h.z)
        } else if (shock) {
            // Paralysed: locked rigid as the current runs through you
            h.state = HState.STAGGER; h.t = 0f; h.stunLen = 1.2f
            h.vx = dx / l * 2.5f; h.vz = dz / l * 2.5f
            event(E_HURT, h.x, 1f, h.z)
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

    // ------------------------------------------------------------------ Vorrun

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
            note("Vorrun wakes, crackling with fury!", 0xFF9AD8FF.toInt())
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
            note("Vorrun stumbles and falls!", 0xFFF0D890.toInt()); topple(4.5f); return
        }
        // Enough damage in one place makes it flinch
        val fl = if (part == Monster.HEAD) 230f else 330f
        if (m.flinchDmg[part] >= fl) { m.flinchDmg[part] = 0f; flinch() }
        // Angered
        if (!m.enraged && m.rageDmg > 950f && (m.state == WState.IDLE || m.state == WState.MOVE && m.t > MOVE_END_SAFE)) {
            m.enraged = true; m.rageT = 55f; m.rageDmg = 0f; m.tired = false
            note("Vorrun is supercharged!", 0xFF9AD8FF.toInt())
            event(E_GROWL, m.x, 3f, m.z)
            startRoar()
        }
    }

    private val MOVE_END_SAFE = 99f

    private fun breakPart(text: String, x: Float, y: Float, z: Float) {
        note(text, 0xFFFFD27A.toInt())
        event(E_BREAK, x, y, z)
        rewards.add(when { text.startsWith("Head") -> "Vorrun Fang"; text.contains("wing") -> "Vorrun Wing"; else -> "Pale Hide" })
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
        note("Vorrun crashes to the ground!", 0xFFF0D890.toInt())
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
        orbs.clear(); strikes.clear()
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
            val a = rnd.nextFloat() * 6.283f; val r = 4f + rnd.nextFloat() * 20f
            m.tx = sin(a) * r; m.tz = cos(a) * r + 6f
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
            else if (!m.enraged && m.fightT > 170f) { m.tired = true; m.tiredT = 40f; note("Vorrun is tired", 0xFFB8D8FF.toInt()) }
        }
        val dx = h.x - m.x; val dz = h.z - m.z
        val dist = sqrt(dx * dx + dz * dz)
        val toH = atan2(dx, dz)
        val rel = wrapAngle(toH - m.yaw)
        // Static crawling over its pale hide when it's supercharged; drool when it's tired
        if (m.state != WState.DEAD && mode == MODE_HUNT) {
            if (m.enraged && rnd.nextFloat() < dt * 24f && hsCount > 4) { val i = rnd.nextInt(hsCount); zapAt(hsX[i], hsY[i], hsZ[i], hsR[i], 3) }
            if (m.enraged && rnd.nextFloat() < dt * 6f) zapAt(rig.mouth[0], rig.mouth[1], rig.mouth[2], 0.4f, 2)
            if (m.tired && rnd.nextFloat() < dt * 4f) sparks.add(Spark(rig.mouth[0], rig.mouth[1] - 0.2f, rig.mouth[2], 0f, -0.5f, 0f, 1.2f, P_DROP))
        }
        // While it's supercharged the sky answers: far lightning now and then
        if (m.enraged && m.state != WState.DEAD && result == RESULT_NONE && mode == MODE_HUNT) {
            skyFlashT -= dt
            if (skyFlashT <= 0f) { skyFlashT = 7f + rnd.nextFloat() * 9f; flash = max(flash, 0.22f); event(E_THUNDER, camX, 20f, camZ) }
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
                    note("Vorrun is limping...", 0xFFD8C8A8.toInt())
                    return
                }
                turnToward(toH, 80f, dt)
                m.cooldown -= dt * rate()
                if (dist > 22f) walk(6.2f, dt)
                else if (dist > 10f && abs(rel) < 1f) walk(3.4f, dt)
                else m.walkAmt += (0f - m.walkAmt) * min(1f, dt * 4f)
                if (m.cooldown <= 0f) chooseMove(dist, rel)
            }
            WState.MOVE -> updateMove(dt, dist, toH)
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
                if (nd < 2.5f) { m.state = WState.SLEEP; m.t = 0f; m.nestHeal = Monster.MAX_HP * 0.06f; note("Vorrun has fallen asleep by the keep doors", 0xFFB8D8FF.toInt()); return }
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
            Monster.FLY -> {
                m.flyCd = if (m.enraged) 26f else 38f
                // 0: lightning called down from above, 1: a dive with its talons, 2 (supercharged): a plunge with a discharge
                m.sub = if (m.enraged) rnd.nextInt(3) else rnd.nextInt(2)
            }
            Monster.CHARGE -> m.trip = rnd.nextFloat() < 0.3f
            Monster.SHOCK -> event(E_CHARGE, m.x, 2f, m.z)
            Monster.BOLT, Monster.BOLT3 -> event(E_CHARGE, rig.mouth[0], rig.mouth[1], rig.mouth[2])
        }
        m.tick = 0f
        // Tired, its charge won't come: it only sputters
        if (m.tired && (mv == Monster.SHOCK || mv == Monster.BOLT || mv == Monster.BOLT3)) { m.move = Monster.FIZZLE; m.lastMove = Monster.FIZZLE }
    }

    private fun chooseMove(dist: Float, rel: Float) {
        val m = mon
        val ar = abs(rel)
        val w = FloatArray(Monster.MOVES)
        val rage = m.enraged
        if (ar > 2.1f && dist < 13f) {
            w[Monster.SPIN] = 3f; w[Monster.TURN] = 1.2f; w[Monster.HIP] = 0.4f; w[Monster.SHOCK] = if (rage) 2.6f else 1.8f
        } else if (ar > 1.0f && dist < 9f) {
            w[Monster.HIP] = 2.2f; w[Monster.SPIN] = 1.5f; w[Monster.TURN] = 1.1f; w[Monster.SHOCK] = if (rage) 1.8f else 1.1f
        } else if (dist < 9.5f) {
            w[Monster.BITE] = 2.2f; w[Monster.STRETCH] = 0.5f; w[Monster.HOP_BOLT] = 1.1f; w[Monster.SPIN] = 0.8f; w[Monster.HIP] = 0.5f
            w[Monster.SHOCK] = if (rage) 1.6f else 1.1f
        } else if (dist < 21f) {
            w[Monster.BOLT] = 1.3f; w[Monster.BOLT3] = if (rage) 1.6f else 0.8f; w[Monster.CHARGE] = 1.8f; w[Monster.POUNCE] = 1.4f
            w[Monster.STRETCH] = if (dist < 15f) 2.1f else 0.3f
        } else {
            w[Monster.CHARGE] = 2.6f; w[Monster.BOLT] = 1.4f; w[Monster.BOLT3] = if (rage) 1.2f else 0.5f; w[Monster.POUNCE] = 0.6f
        }
        if (ar > 0.7f && dist >= 9.5f) { w[Monster.TURN] += 1.6f; w[Monster.CHARGE] *= 0.4f; w[Monster.BOLT] *= 0.5f; w[Monster.BOLT3] *= 0.3f; w[Monster.POUNCE] *= 0.4f; w[Monster.STRETCH] *= 0.3f }
        if (m.flyCd <= 0f && !m.tired && m.fightT > 30f) w[Monster.FLY] = if (dist > 8f) 1.4f else 0.8f
        if (m.tired) { w[Monster.BOLT3] *= 0.3f; w[Monster.FLY] = 0f }
        // Not the same thing twice running (turning aside)
        if (m.lastMove >= 0 && m.lastMove != Monster.TURN) w[m.lastMove] *= 0.25f
        val total = w.sum()
        if (total <= 0f) { toIdle(0.3f); return }
        var r = rnd.nextFloat() * total
        for (i in w.indices) { if (r < w[i]) { startMove(i); return }; r -= w[i] }
        startMove(Monster.BITE)
    }

    /** A ball of lightning spat to the ground beneath its jaws, rolling out toward [aimX], [aimZ] (turned by [yawOffset]). */
    private fun spawnOrb(aimX: Float, aimZ: Float, yawOffset: Float = 0f) {
        val m = mon
        val sx = rig.mouth[0]; val sz = rig.mouth[2]
        var dx = aimX - sx; var dz = aimZ - sz
        if (yawOffset != 0f) {
            val c = cos(yawOffset); val s = sin(yawOffset)
            val nx = dx * c + dz * s; val nz = -dx * s + dz * c; dx = nx; dz = nz
        }
        val d = sqrt(dx * dx + dz * dz).coerceAtLeast(0.5f)
        val sp = if (m.enraged) 15f else 13f
        orbs.add(Orb(sx, sz, dx / d * sp, dz / d * sp, 2.6f))
        event(E_FIRE, sx, 1f, sz)
        // The spit: a crackling streak from its mouth down to where the orb lands
        for (k in 0 until 10) {
            val u = k / 9f
            sparks.add(Spark(sx, rig.mouth[1] * (1f - u) + 0.7f * u, sz, (rnd.nextFloat() - 0.5f) * 3f, (rnd.nextFloat() - 0.5f) * 3f, (rnd.nextFloat() - 0.5f) * 3f, 0.3f, P_ZAP))
        }
    }

    /** A few sparks crawling on the surface of a sphere (one of its hit spheres, so they follow the body). */
    private fun zapAt(x: Float, y: Float, z: Float, r: Float, n: Int) {
        repeat(n) {
            val a = rnd.nextFloat() * 6.283f; val e = (rnd.nextFloat() - 0.5f) * 3.1f
            val px = x + cos(e) * sin(a) * r; val py = y + sin(e) * r; val pz = z + cos(e) * cos(a) * r
            sparks.add(Spark(px, py, pz, (rnd.nextFloat() - 0.5f) * 2.5f, (rnd.nextFloat() - 0.5f) * 2.5f, (rnd.nextFloat() - 0.5f) * 2.5f, 0.18f + rnd.nextFloat() * 0.15f, P_ZAP))
        }
    }

    private fun bodyHit(mask: Int, dmg: Float, heavy: Boolean, bit: Int, shock: Boolean = false): Boolean {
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
            hurtHunter(dmg, m.x, m.z, heavy, shock)
            return true
        }
        return false
    }

    /** Where the middle of its body is, on the ground (the discharge spreads from here). */
    private fun bodyCentre() { rig.at(WyvernRig.PELVIS, 0f, 0f, 1.4f, tmp3) }

    /** The discharge: lightning bursts out from its whole body across the stones. Rolling through it, or distance, saves you. */
    private fun discharge(radius: Float, dmg: Float, bit: Int) {
        val m = mon; val h = hunter
        if (m.hitMask and bit != 0) return
        m.hitMask = m.hitMask or bit
        bodyCentre()
        val cx = tmp3[0]; val cz = tmp3[2]
        event(E_SHOCK, cx, 2f, cz)
        shake = max(shake, 0.55f); flash = max(flash, 0.3f)
        repeat(110) {
            val a = rnd.nextFloat() * 6.283f
            val sp = radius * (1.7f + rnd.nextFloat() * 0.5f)
            sparks.add(Spark(cx + sin(a) * 1.5f, 0.2f + rnd.nextFloat() * 0.5f, cz + cos(a) * 1.5f, sin(a) * sp, rnd.nextFloat() * 1.5f, cos(a) * sp, 0.42f + rnd.nextFloat() * 0.12f, P_ZAP))
        }
        for (i in 0 until hsCount) zapAt(hsX[i], hsY[i], hsZ[i], hsR[i], 6)
        val dx = h.x - cx; val dz = h.z - cz
        if (dx * dx + dz * dz < radius * radius) hurtHunter(dmg, cx, cz, false, shock = true)
    }

    /** A small shock (charged ground): no knockdown, a short jolt only from standing. */
    private fun zap(dmg0: Float, fromX: Float, fromZ: Float): Boolean {
        val h = hunter
        if (h.state == HState.FAINT || invulnerable || result != RESULT_NONE) return false
        if (h.state == HState.COUNTER && h.t in 0.04f..0.5f) return false
        val dmg = dmg0 * (if (mon.enraged) 1.15f else 1f)
        dmgBy[14] += dmg
        h.hp -= dmg; h.red = max(h.red, h.hp); h.hurtFlash = 0.7f; h.sinceHit = 0f
        h.shockT = max(h.shockT, 0.4f)
        if (h.state == HState.IDLE || h.state == HState.DRINK) { h.state = HState.FLINCH; h.t = 0f; h.stunLen = 0.3f }
        if (h.hp <= 0f) faint()
        return true
    }

    /** Calls a bolt down from the sky where the knight is heading: the ground crackles first, then it strikes. */
    private fun callStrike(delay: Float) {
        val h = hunter
        val x = (h.x + h.vx * 0.45f); val z = (h.z + h.vz * 0.45f)
        strikes.add(Strike(x, z, delay))
        event(E_CHARGE, x, 0.5f, z)
    }

    private fun updateMove(dt: Float, dist: Float, toH: Float) {
        val m = mon
        val h = hunter
        val t = m.t
        when (m.move) {
            Monster.BITE -> {
                if (t < 0.48f) turnToward(toH, 70f, dt)
                if (t in 0.48f..0.68f) { m.x += sin(m.yaw) * 7f * dt; m.z += cos(m.yaw) * 7f * dt }
                if (t in 0.52f..0.74f) {
                    if (t - dt < 0.52f) event(E_BITE, rig.mouth[0], rig.mouth[1], rig.mouth[2])
                    bodyHit(1 shl Monster.HEAD or (1 shl Monster.NECK), 26f, false, 1)
                }
            }
            Monster.STRETCH -> {
                // Draws its head back, then the neck shoots out to more than twice its length and snaps shut
                if (t < 0.68f) turnToward(toH, 80f, dt)
                if (t in 0.74f..1.0f) {
                    if (t - dt < 0.74f) event(E_BITE, rig.mouth[0], rig.mouth[1], rig.mouth[2])
                    bodyHit(1 shl Monster.HEAD, 30f, false, 1)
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
                            m.state = WState.DAZED; m.t = 0f; m.move = -1; m.downLen = 2.6f
                            event(E_CRASH, m.x, 3f, m.z); shake = max(shake, 0.7f)
                            note("Vorrun crashes into a column!", 0xFFF0D890.toInt())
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
            Monster.BOLT -> {
                if (t < 0.85f) turnToward(toH, 80f, dt)
                m.walkAmt *= 0.9f
                if (t < 0.95f && rnd.nextFloat() < dt * 30f) zapAt(rig.mouth[0], rig.mouth[1], rig.mouth[2], 0.5f, 1)
                if (t >= 0.95f && m.shots == 0) { m.shots = 1; spawnOrb(h.x + h.vx * 0.3f, h.z + h.vz * 0.3f) }
            }
            Monster.BOLT3 -> {
                // Three at once, fanned out across the courtyard
                if (t < 0.9f) turnToward(toH, 90f, dt)
                m.walkAmt *= 0.9f
                if (t < 1.0f && rnd.nextFloat() < dt * 40f) zapAt(rig.mouth[0], rig.mouth[1], rig.mouth[2], 0.6f, 1)
                if (t >= 1.0f && m.shots == 0) { m.shots = 1; for (o in floatArrayOf(-0.45f, 0f, 0.45f)) spawnOrb(h.x, h.z, o) }
            }
            Monster.HOP_BOLT -> {
                if (t in 0.25f..0.75f) {
                    val k = (t - 0.25f) / 0.5f
                    m.x -= sin(m.yaw) * 15f * dt; m.z -= cos(m.yaw) * 15f * dt
                    m.y = sin(k * PI.toFloat()) * 2.2f
                    if (t - dt < 0.25f) { event(E_WING, m.x, 3f, m.z); gust(0f) }
                } else m.y = max(0f, m.y - dt * 6f)
                if (t > 0.75f && t - dt <= 0.75f) footstep()
                if (t < 1f) turnToward(toH, 60f, dt)
                if (t >= 1.05f && m.shots == 0) { m.shots = 1; spawnOrb(h.x, h.z) }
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
            Monster.SHOCK -> {
                // Crouches as the charge builds, sparks crawling over it faster and faster; then it all bursts out at once
                // (supercharged, it bursts twice, the second wider)
                m.walkAmt *= 0.9f
                if (t < 0.4f) turnToward(toH, 60f, dt)
                val charging = t < 1.1f || (m.enraged && t in 1.5f..1.9f)
                if (charging && hsCount > 0) {
                    val k = if (t < 1.1f) t / 1.1f else (t - 1.5f) / 0.4f
                    if (rnd.nextFloat() < dt * (20f + 100f * k)) { val i = rnd.nextInt(hsCount); zapAt(hsX[i], hsY[i], hsZ[i], hsR[i], 2) }
                }
                if (t >= 1.1f) discharge(9f, 40f, 1)
                if (m.enraged && t >= 1.9f) discharge(11.5f, 34f, 2)
            }
            Monster.FIZZLE -> {
                // The charge builds... and sputters out. It stands there drooling, open to attack
                m.walkAmt *= 0.9f
                if (t < 1.0f && hsCount > 0 && rnd.nextFloat() < dt * 25f) { val i = rnd.nextInt(hsCount); zapAt(hsX[i], hsY[i], hsZ[i], hsR[i], 1) }
                if (t >= 1.1f && m.shots == 0) {
                    m.shots = 1
                    event(E_COUGH, rig.mouth[0], rig.mouth[1], rig.mouth[2])
                    zapAt(rig.mouth[0], rig.mouth[1], rig.mouth[2], 0.5f, 8)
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

    /**
     * Into the air: it shrieks and calls lightning down onto you, or dives with its talons, or (supercharged) climbs
     * high and drops straight onto you, discharging as it lands. Then down.
     */
    private fun updateFly(dt: Float, toH: Float) {
        val m = mon; val h = hunter
        val t = m.t
        if ((t / 0.62f).toInt() != ((t - dt) / 0.62f).toInt() && !(m.sub == 2 && t > 2.6f)) event(E_WING, m.x, m.y + 3f, m.z)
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
                    for ((i, at) in floatArrayOf(2.0f, 3.2f, 4.4f).withIndex()) if (t >= at && m.hitMask and (2 shl i) == 0) {
                        m.hitMask = m.hitMask or (2 shl i)
                        event(E_GROWL, m.x, m.y + 3f, m.z)
                        callStrike(0.85f)
                    }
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
                    // Climbs high, drifting over where you are, hangs there... and drops
                    if (t < 2.6f) {
                        m.y += (11f - m.y) * min(1f, dt * 2.5f)
                        turnToward(toH, 90f, dt)
                        val ax = h.x - m.x; val az = h.z - m.z
                        m.x += ax * min(1f, dt * 1.6f); m.z += az * min(1f, dt * 1.6f)
                        if (t > 1.8f && rnd.nextFloat() < dt * 60f && hsCount > 0) { val i = rnd.nextInt(hsCount); zapAt(hsX[i], hsY[i], hsZ[i], hsR[i], 2) }
                    } else if (m.y > 0f) {
                        m.y = max(0f, m.y - dt * 26f)
                        if (m.y <= 0f) {
                            footstep(); event(E_LAND, m.x, 0f, m.z); shake = max(shake, 0.8f)
                            discharge(8.5f, 36f, 32)
                        }
                    } else if (t > 4.0f) { toIdle(); return }
                }
            }
            else -> {
                m.y = max(0f, m.y - dt * 4.5f)
                if (m.y <= 0f && m.hitMask and 16 == 0) { m.hitMask = m.hitMask or 16; footstep(); event(E_LAND, m.x, 0f, m.z); gust(0.6f) }
            }
        }
    }

    // ------------------------------------------------------------------ lightning

    private fun updateStorm(dt: Float) {
        val h = hunter
        val it = orbs.iterator()
        while (it.hasNext()) {
            val o = it.next()
            o.t += dt
            o.x += o.vx * dt; o.z += o.vz * dt
            if (rnd.nextFloat() < dt * 50f) sparks.add(Spark(o.x, o.y, o.z, (rnd.nextFloat() - 0.5f) * 4f, (rnd.nextFloat() - 0.3f) * 3f, (rnd.nextFloat() - 0.5f) * 4f, 0.22f, P_ZAP))
            val dx = h.x - o.x; val dz = h.z - o.z
            var gone = o.t > o.life || o.x * o.x + o.z * o.z > (Land.R - 1f) * (Land.R - 1f)
            for (tr in Land.TREES) { val cx = o.x - tr[0]; val cz = o.z - tr[1]; if (cx * cx + cz * cz < (tr[2] + 0.4f) * (tr[2] + 0.4f)) gone = true }
            var hit = false
            if (!gone && dx * dx + dz * dz < 1.05f * 1.05f) hit = hurtHunter(28f, o.x, o.z, false, shock = true)
            if (hit || gone) {
                it.remove()
                if (hit) { event(E_BOOM, o.x, o.y, o.z); shake = max(shake, 0.3f) }
                repeat(if (hit) 40 else 18) {
                    val a = rnd.nextFloat() * 6.283f; val s = 1f + rnd.nextFloat() * 5f
                    sparks.add(Spark(o.x, o.y, o.z, sin(a) * s, (rnd.nextFloat() - 0.2f) * 4f, cos(a) * s, 0.3f + rnd.nextFloat() * 0.2f, P_ZAP))
                }
            }
        }
        val sit = strikes.iterator()
        while (sit.hasNext()) {
            val s = sit.next()
            s.t += dt
            if (!s.struck && rnd.nextFloat() < dt * 45f) {
                val a = rnd.nextFloat() * 6.283f; val r = 2.2f * sqrt(rnd.nextFloat())
                sparks.add(Spark(s.x + sin(a) * r, 0.05f, s.z + cos(a) * r, 0f, 1.2f + rnd.nextFloat() * 1.8f, 0f, 0.28f, P_ZAP))
            }
            if (!s.struck && s.t >= s.delay) {
                s.struck = true
                event(E_BOOM, s.x, 0.5f, s.z)
                shake = max(shake, 0.4f); flash = max(flash, 0.35f)
                repeat(60) { val a = rnd.nextFloat() * 6.283f; val sp = 2f + rnd.nextFloat() * 7f; sparks.add(Spark(s.x, 0.3f, s.z, sin(a) * sp, rnd.nextFloat() * 5f, cos(a) * sp, 0.35f + rnd.nextFloat() * 0.2f, P_ZAP)) }
                repeat(10) { sparks.add(Spark(s.x, 0.4f, s.z, (rnd.nextFloat() - 0.5f) * 2f, 1f + rnd.nextFloat(), (rnd.nextFloat() - 0.5f) * 2f, 1.6f, P_SMOKE)) }
                val dx = h.x - s.x; val dz = h.z - s.z
                if (dx * dx + dz * dz < 2.3f * 2.3f) hurtHunter(32f, s.x, s.z, true, shock = true)
                fields.add(Field(s.x, s.z, 1.6f))
            }
            if (s.t > s.delay + 0.4f) sit.remove()
        }
        val fit = fields.iterator()
        while (fit.hasNext()) {
            val p = fit.next()
            p.t += dt; p.tick -= dt
            if (rnd.nextFloat() < dt * 30f * (1f - p.t / p.life)) {
                val a = rnd.nextFloat() * 6.283f; val r = rnd.nextFloat() * 1.6f
                sparks.add(Spark(p.x + sin(a) * r, 0.05f, p.z + cos(a) * r, (rnd.nextFloat() - 0.5f) * 2f, 0.5f + rnd.nextFloat() * 1.5f, (rnd.nextFloat() - 0.5f) * 2f, 0.2f, P_ZAP))
            }
            val hx = h.x - p.x; val hz = h.z - p.z
            if (p.tick <= 0f && hx * hx + hz * hz < 1.6f * 1.6f) { p.tick = 0.5f; zap(3f, p.x, p.z) }
            if (p.t > p.life) fit.remove()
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
        val lookPitch = (atan2(5.9f - 1.4f, max(2f, d)) / M4.DEG) * 0.8f
        rig.evaluate(m.x, m.y, m.z, m.yaw, pose, m.walkPhase, m.walkAmt, time, dt, m.turnRate, rel, lookPitch, m.limp, m.tailCut)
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

    /** What Vorrun's body is doing right now: the pose its skeleton moves toward. */
    private fun targetPose(dt: Float) {
        val m = mon
        val q = want
        q.reset()
        val time = time
        val breathe = sin(time * 1.15f)
        q.chestPitch = breathe * 1.5f
        q.wingOpen = 0.12f + 0.03f * breathe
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
            Monster.BITE -> {
                val pull = ease(t / 0.42f) * (1f - ease((t - 0.48f) / 0.08f))
                val bite = ease((t - 0.48f) / 0.1f) * (1f - ease((t - 0.78f) / 0.4f))
                q.neckPitch = -18f * pull + 42f * bite; q.headPitch = -10f * pull + 12f * bite
                q.jaw = 0.35f * pull + (if (bite > 0.1f && bite < 0.8f) 1f else 0.2f) * bite
                q.chestPitch = 8f * bite; q.bodyPitch = 6f * bite; q.crouch = 0.2f * pull + 0.35f * bite
            }
            Monster.STRETCH -> {
                // The neck coils back, then shoots out low and long, jaws wide
                val coil = ease(t / 0.6f) * (1f - ease((t - 0.7f) / 0.06f))
                val out = ease((t - 0.68f) / 0.1f) * (1f - ease((t - 1.05f) / 0.55f))
                q.neckPitch = -42f * coil + 30f * out; q.headPitch = -16f * coil + 18f * out
                q.stretch = out; q.jaw = 0.5f * coil + (if (t < 0.98f) 1f else 0.3f) * out
                q.crouch = 0.3f * coil + 0.45f * out; q.bodyPitch = -8f * coil + 10f * out; q.chestPitch = 6f * out
                q.look = 1f - 0.4f * out; q.wingOpen = 0.2f * coil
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
            Monster.BOLT, Monster.BOLT3 -> {
                // Rears up, mouth crackling, then thrusts its head down and spits at the ground
                val at = if (m.move == Monster.BOLT3) 1.0f else 0.95f
                val rear = ease((t - 0.25f) / (at - 0.3f)) * (1f - ease((t - at) / 0.06f))
                val spit = ease((t - at) / 0.06f) * (1f - ease((t - at - 0.3f) / 0.6f))
                q.bodyPitch = -10f * rear + 6f * spit; q.neckPitch = -42f * rear + 40f * spit; q.headPitch = -22f * rear + 16f * spit
                q.jaw = 0.55f * rear + spit; q.wingOpen = 0.3f * rear + 0.3f * spit; q.wingFwd = 0.15f * rear; q.crouch = 0.4f * spit
                if (m.move == Monster.BOLT3) q.wingOpen += 0.3f * spit
            }
            Monster.SHOCK -> {
                val charge = ease(t / 0.9f) * (1f - ease((t - 2.6f) / 0.5f))
                var burst = ease((t - 1.08f) / 0.05f) * (1f - ease((t - 1.5f) / 0.4f))
                if (m.enraged) burst = max(burst, ease((t - 1.88f) / 0.05f) * (1f - ease((t - 2.3f) / 0.4f)))
                q.crouch = 0.8f * charge - 0.2f * burst; q.bodyPitch = 5f * charge - 4f * burst
                q.neckPitch = 24f * charge - 40f * burst; q.headPitch = 12f * charge - 22f * burst
                q.jaw = 0.25f * charge + burst; q.wingOpen = 0.25f * charge + 0.65f * burst; q.wingFwd = 0.1f * charge
                q.shake = 3f * charge * (1f - burst); q.look = 1f - charge; q.tailPitch = 12f * burst
                q.legL = 6f * charge; q.legR = 6f * charge; q.kneeL = 20f * charge; q.kneeR = 20f * charge
            }
            Monster.HOP_BOLT -> {
                val hop = if (t in 0.2f..0.8f) 1f else 0f
                val spit = ease((t - 0.95f) / 0.08f) * (1f - ease((t - 1.3f) / 0.6f))
                q.wingOpen = 0.85f * hop + 0.2f * spit; q.wingFlap = if (hop > 0f) 30f - 50f * ((t - 0.2f) / 0.6f) else 0f
                q.crouch = 0.3f * (1f - hop) * ease(t / 0.2f) + 0.3f * spit; q.neckPitch = 38f * spit - 10f * hop; q.headPitch = 18f * spit; q.jaw = spit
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
                val plunging = m.sub == 2 && m.t > 2.6f && !title
                val up = if (plunging) 0f else if (m.t < 6.2f || title) 1f else 1f - ease((m.t - 6.2f) / 1.6f)
                q.wingOpen = if (plunging) 0.55f else up; q.wingFlap = if (plunging) 40f else sin(m.t * (if (title) 6f else 10.1f)) * (if (title) 26f else 38f) * up
                q.crouch = if (m.t < 0.6f && !title) 0.7f * ease(m.t / 0.4f) else -0.2f * up
                q.legL = 18f * up; q.legR = 18f * up; q.kneeL = 30f * up; q.kneeR = 30f * up; q.tailPitch = -14f * up; q.neckPitch = 12f * up
                if (m.sub == 1 && m.t in 2.2f..3.3f) {
                    val dive = ease((m.t - 2.3f) / 0.2f) * (1f - ease((m.t - 3.0f) / 0.3f))
                    q.bodyPitch = -25f * dive; q.legL = 45f * dive + 18f * (1f - dive); q.legR = 45f * dive + 18f * (1f - dive); q.jaw = 0.5f * dive
                }
                if (m.sub == 0) for (o in floatArrayOf(2.0f, 3.2f, 4.4f)) {
                    // A shriek down at the knight with each bolt it calls
                    val r = ease((m.t - o + 0.4f) / 0.35f) * (1f - ease((m.t - o) / 0.5f))
                    q.neckPitch += 30f * r; q.headPitch += 15f * r; q.jaw = max(q.jaw, r); q.shake = max(q.shake, 3f * r)
                }
                if (plunging) {
                    val landed = m.y <= 0f
                    val k = if (landed) ease((m.t - 3.0f) / 0.3f) else 0f
                    q.crouch = 0.9f * (1f - k * 0.5f); q.legL = -20f; q.legR = -20f; q.jaw = 1f - 0.6f * k; q.neckPitch = -20f + 30f * k; q.tailPitch = 10f
                }
            }
            Monster.FIZZLE -> {
                val charge = ease(t / 0.9f) * (1f - ease((t - 1.1f) / 0.2f))
                val slump = ease((t - 1.1f) / 0.3f) * (1f - ease((t - 2.2f) / 0.4f))
                q.crouch = 0.7f * charge + 0.5f * slump; q.neckPitch = 24f * charge + 38f * slump; q.headPitch = 10f * charge + 14f * slump
                q.jaw = 0.25f * charge + 0.5f * slump; q.shake = 2.5f * charge + 1.2f * slump * sin(time * 9f); q.look = 1f - charge
                q.wingOpen = 0.2f * charge + 0.1f * slump; q.tailPitch = -6f * slump
            }
            Monster.TURN -> { val k = sin((t / 0.9f).coerceIn(0f, 1f) * PI.toFloat()); q.crouch = 0.4f * k; q.wingOpen = 0.3f * k; q.tailPitch = 8f * k }
        }
    }

    // ------------------------------------------------------------------ the courtyard

    private fun collide() {
        val h = hunter; val m = mon
        // The hunter can't stand inside Vorrun (unless it's in the air)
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
            if (m.y < 4f) push(null, tr[0], tr[1], tr[2] + 2.4f, false)
        }
        for (br in Land.BRAZIERS) push(h, br[0], br[1], 0.7f + Hunter.RADIUS, true)
        val d = sqrt(h.x * h.x + h.z * h.z)
        if (d > Land.R - 3f) { h.x *= (Land.R - 3f) / d; h.z *= (Land.R - 3f) / d }
        // The camp is safe: the beast won't come into it
        if (m.state != WState.DEAD) push(null, Land.CAMP[0], Land.CAMP[1], 11f, false)
        val md = sqrt(m.x * m.x + m.z * m.z)
        if (md > Land.R - 8f) { m.x *= (Land.R - 8f) / md; m.z *= (Land.R - 8f) / md }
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
                P_ASH -> { s.vx += sin(time * 0.7f + s.z) * 0.08f * dt; s.vy = -0.25f + sin(time + s.x) * 0.1f }
                P_ZAP -> { s.vx *= 1f - min(1f, dt * 5f); s.vy *= 1f - min(1f, dt * 5f); s.vz *= 1f - min(1f, dt * 5f) }
                P_HEAL, P_STAR, P_ZZZ -> {}
                P_MIST -> { s.vy *= 0.99f }
            }
        }
        // Embers and ash drifting through the dusk, the braziers' and the campfire's flames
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
            if (rnd.nextFloat() < dt * 9f) sparks.add(Spark(Land.CAMP[0] + 3f + (rnd.nextFloat() - 0.5f) * 0.5f, 0.3f, Land.CAMP[1] + 1.5f + (rnd.nextFloat() - 0.5f) * 0.5f, (rnd.nextFloat() - 0.5f) * 0.3f, 1.3f + rnd.nextFloat(), (rnd.nextFloat() - 0.5f) * 0.3f, 0.8f, P_FLAME))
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
        // A little further back near Vorrun, so it fits on screen
        val near = if (!title && m.state != WState.DEAD) {
            val dx = m.x - h.x; val dz = m.z - h.z
            (1f - (sqrt(dx * dx + dz * dz) - 8f) / 24f).coerceIn(0f, 1f)
        } else 0f
        val dist = if (title) 40f else 7.6f + 2.8f * near
        var height = if (title) 16f else 3.0f + 1.4f * near + (if (m.y > 2f && locked) 1.6f else 0f)
        val cx0 = if (title) 0f else h.x
        val cz0 = if (title) 2f else h.z
        var tx = cx0 - fx * dist; var tz = cz0 - fz * dist
        // Never back into the walls, a column, a tower or a statue: the camera comes in closer behind the hunter
        // (where whatever is in the way begins), rises a little and looks down a little more
        var squeeze = 0f
        if (!title) {
            val camR = World.CAMERA_R
            val pf = cx0 * fx + cz0 * fz
            val disc = pf * pf - (cx0 * cx0 + cz0 * cz0 - camR * camR)
            var d = min(dist, if (disc >= 0f) pf + sqrt(disc) else 0f)
            for (c in World.CAMERA_BLOCKS) {
                // Where the line back from the hunter first meets this circle, if it does before the camera
                val wx = cx0 - c[0]; val wz = cz0 - c[1]
                val wf = wx * fx + wz * fz
                val ww = wx * wx + wz * wz
                if (ww <= c[2] * c[2]) continue
                val q = wf * wf - ww + c[2] * c[2]
                if (q <= 0f) continue
                val hit = wf - sqrt(q)
                if (hit > 0f && hit < d) d = hit
            }
            d = d.coerceIn(2.4f, dist)
            tx = cx0 - fx * d; tz = cz0 - fz * d
            // Too close to back off any further: then just never inside anything
            val cr = sqrt(tx * tx + tz * tz)
            if (cr > camR) { tx *= camR / cr; tz *= camR / cr }
            for (c in World.CAMERA_BLOCKS) {
                var bx = tx - c[0]; var bz = tz - c[1]; var bd = sqrt(bx * bx + bz * bz)
                if (bd < 0.01f) { bx = fz; bz = -fx; bd = 1f } // dead centre: step aside
                if (bd < c[2]) { tx = c[0] + bx / bd * c[2]; tz = c[1] + bz / bd * c[2] }
            }
            val back = sqrt((tx - cx0) * (tx - cx0) + (tz - cz0) * (tz - cz0))
            squeeze = (dist - back).coerceAtLeast(0f)
            height += min(1.5f, squeeze * 0.2f)
        }
        val k = if (dt <= 0f) 0f else min(1f, dt * 8f)
        camX += (tx - camX) * k; camZ += (tz - camZ) * k; camY += (height - camY) * k
        val ahead = (2.5f - squeeze * 0.25f).coerceAtLeast(0.8f) // (so the hunter stays in the picture)
        var lx = cx0 + fx * ahead; var lz = cz0 + fz * ahead; var ly = if (title) 6f else 1.7f + 0.9f * near
        if (locked && !title) { lx = h.x * 0.55f + m.x * 0.45f; lz = h.z * 0.55f + m.z * 0.45f; ly = 2.1f + m.y * 0.45f + 0.8f * near }
        lookX += (lx - lookX) * k; lookY += (ly - lookY) * k; lookZ += (lz - lookZ) * k
        shake = max(0f, shake - dt * 1.5f)
    }

    // ------------------------------------------------------------------ for the test hunter

    /** Seconds until Vorrun's current blow reaches you, roughly (99 when nothing is coming). */
    fun threat(): Float {
        val m = mon
        val r = rate()
        var best = 99f
        if (m.state == WState.ROAR && m.hitMask and 1 == 0) best = 0.55f - m.t
        if (m.state == WState.MOVE) {
            val t = m.t
            bodyCentre()
            val bx = hunter.x - tmp3[0]; val bz = hunter.z - tmp3[2]
            val bodyD = sqrt(bx * bx + bz * bz)
            val hit = when (m.move) {
                Monster.BITE -> 0.52f; Monster.STRETCH -> 0.74f
                Monster.SPIN -> 0.85f; Monster.CHARGE -> if (t < 0.7f) 0.7f + distTo() / 14f - 0.5f else -1f
                Monster.HIP -> 0.45f; Monster.POUNCE -> 1.0f
                Monster.SHOCK -> if (t < 1.1f && bodyD < 10.5f) 1.1f else if (m.enraged && t < 1.9f && bodyD < 13f) 1.9f else -1f
                Monster.FLY -> if (m.sub == 1 && t < 3.0f) 2.6f else if (m.sub == 2 && t < 2.9f) 2.6f + m.y / 26f else if (t < 0.6f) 0.6f else -1f
                else -> -1f
            }
            if (hit >= 0f && hit > t - 0.05f) best = (hit - t) / r
            if (m.move == Monster.CHARGE && t in 0.7f..2.9f && distTo() < 9f) best = min(best, 0.15f)
            if ((m.move == Monster.BOLT || m.move == Monster.BOLT3 || m.move == Monster.HOP_BOLT) && m.shots == 0) {
                val at = when (m.move) { Monster.BOLT -> 0.95f; Monster.BOLT3 -> 1.0f; else -> 1.05f }
                best = min(best, (at - t) / r + mouthDist() / 12f)
            }
        }
        for (o in orbs) {
            val dx = hunter.x - o.x; val dz = hunter.z - o.z
            val v = sqrt(o.vx * o.vx + o.vz * o.vz)
            if ((dx * o.vx + dz * o.vz) / v > sqrt(dx * dx + dz * dz) * 0.85f) best = min(best, sqrt(dx * dx + dz * dz) / v)
        }
        for (s in strikes) {
            val dx = hunter.x - s.x; val dz = hunter.z - s.z
            if (!s.struck && dx * dx + dz * dz < 2.8f * 2.8f) best = min(best, s.delay - s.t)
        }
        return best
    }

    fun distTo(): Float { val dx = mon.x - hunter.x; val dz = mon.z - hunter.z; return sqrt(dx * dx + dz * dz) }

    /** How far the fire has to travel: from Vorrun's mouth, less the blast's reach. */
    fun mouthDist(): Float {
        val dx = rig.mouth[0] - hunter.x; val dz = rig.mouth[2] - hunter.z
        return (sqrt(dx * dx + dz * dz) - 2f).coerceAtLeast(0f)
    }
}
