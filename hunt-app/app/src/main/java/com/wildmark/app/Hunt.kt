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
    val roll = AtomicInteger(); val item = AtomicInteger(); val lock = AtomicInteger(); val unlock = AtomicInteger()
    val grapple = AtomicInteger()
    /** Buttons held down (charging a cut, holding up a guard, siege fire). */
    @Volatile var attackHeld = false
    @Volatile var specialHeld = false
    @Volatile var guardHeld = false
    fun addDrag(d: Float) { while (true) { val v = drag.get(); if (drag.compareAndSet(v, v + d)) return } }
    fun takeDrag(): Float = drag.getAndSet(0f)
    fun clear() { attack.set(0); spirit.set(0); counter.set(0); roll.set(0); item.set(0); lock.set(0); unlock.set(0); grapple.set(0); takeDrag(); moveX = 0f; moveY = 0f
        attackHeld = false; specialHeld = false; guardHeld = false }
}

fun wrapAngle(a: Float): Float {
    var v = a
    while (v > PI) v -= (2 * PI).toFloat()
    while (v < -PI) v += (2 * PI).toFloat()
    return v
}

internal fun ease(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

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
    /** The camp's tent, the quest board, the item box (a supply crate), the smith's forge and anvil, and where she stands at it. */
    val TENT = floatArrayOf(CAMP[0] - 4.5f, CAMP[1] - 2.2f)
    val BOARD = floatArrayOf(CAMP[0] + 1.8f, CAMP[1] - 4.6f)
    val CRATE = floatArrayOf(CAMP[0] + 4.6f, CAMP[1] - 2.4f)
    val FORGE = floatArrayOf(CAMP[0] - 8.6f, CAMP[1] - 3.9f)
    val ANVIL = floatArrayOf(CAMP[0] - 7.4f, CAMP[1] - 1.5f)
    val SMITH = floatArrayOf(CAMP[0] - 7.4f, CAMP[1] - 2.22f)
    /**
     * The camp's other corners: the grill over the campfire; the trader's stall and where he stands behind it; the
     * courier cat's barrel (by the supply crate); the challenge board against the gatehouse; the training yard with
     * its practice post.
     */
    val GRILL = floatArrayOf(CAMP[0] + 3f, CAMP[1] + 1.5f)
    val STALL = floatArrayOf(CAMP[0] + 9.0f, CAMP[1] + 0.5f)
    val TRADER = floatArrayOf(CAMP[0] + 9.95f, CAMP[1] + 0.5f)
    val CAT = floatArrayOf(CAMP[0] + 6.0f, CAMP[1] - 2.0f)
    val CHALLENGE = floatArrayOf(CAMP[0] + 8.6f, CAMP[1] - 4.6f)
    val YARD = floatArrayOf(CAMP[0] - 15f, CAMP[1] + 7f)
    /** Things in camp you walk round, not through: x, z, radius. */
    val PROPS = arrayOf(floatArrayOf(FORGE[0], FORGE[1], 1.3f), floatArrayOf(ANVIL[0], ANVIL[1], 0.55f), floatArrayOf(SMITH[0], SMITH[1], 0.35f),
        floatArrayOf(CAMP[0] - 9.2f, CAMP[1] - 1.8f, 0.55f),
        floatArrayOf(BOARD[0], BOARD[1], 0.9f), floatArrayOf(CRATE[0], CRATE[1], 0.85f), floatArrayOf(CRATE[0] + 1.4f, CRATE[1] + 0.4f, 0.45f),
        floatArrayOf(GRILL[0], GRILL[1], 0.8f), floatArrayOf(STALL[0], STALL[1] - 0.8f, 0.7f), floatArrayOf(STALL[0], STALL[1] + 0.8f, 0.7f),
        floatArrayOf(TRADER[0], TRADER[1], 0.4f), floatArrayOf(CHALLENGE[0], CHALLENGE[1], 0.9f), floatArrayOf(YARD[0], YARD[1], 0.62f))
    /** Braziers burning round the courtyard: x, z (set either side of the gate and the keep door, not in front of them). */
    val BRAZIERS = Array(8) { i -> val a = ((i + 0.5) / 8.0 * 2 * PI).toFloat(); floatArrayOf(sin(a) * 41.5f, cos(a) * 41.5f) }
}

enum class HState { IDLE, SWING, COUNTER, ROLL, DRINK, FLINCH, KNOCK, EARS, STAGGER, CARVE, FAINT, GRAPPLE, GUARD, CHARGE }

/** One cut of the long sword: when it lands, how hard, how far it reaches and how wide (radians either side). */
class Swing(val len: Float, val hit0: Float, val hit1: Float, val mv: Float, val reach: Float, val arc: Float, val hMin: Float, val hMax: Float,
            val step: Float, val chain: Float, val gain: Float, val cost: Float,
            val hit2a: Float = -1f, val hit2b: Float = -1f, val mv2: Float = 0f,
            val hit3a: Float = -1f, val hit3b: Float = -1f, val mv3: Float = 0f)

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
    /** Seconds since a cut last landed (the spirit gauge drains after a while). */
    var sinceCut = 99f
    var faints = 0
    /** This roll has already slipped through a blow. */
    var dodged = false
    /** Still untouchable for a moment after a perfect dodge (seconds). */
    var dodgeGrace = 0f
    /** Which way the fade slash hops (a unit vector on the ground). */
    var fadeX = 0f; var fadeZ = 0f
    /** The spirit level the helm breaker spent (it hits harder the higher it was). */
    var helmLevel = 0
    /**
     * The grappling line: charges ready (up to [GRAPPLES], refilling over time); how high off the ground the hunter is
     * flying; the flight (dash, recovery, or a strike at the locked part), how long it takes, where it goes from and
     * to, and the point the line is hooked on; whether ATTACK was pressed in the air (a plunging cut as you land).
     */
    var grapples = GRAPPLES.toFloat()
    var air = 0f
    var grappleKind = 0; var grappleLen = 0.6f
    var gFromX = 0f; var gFromZ = 0f; var gToX = 0f; var gToZ = 0f; var gArc = 2f
    var hookX = 0f; var hookY = 0f; var hookZ = 0f
    var airCut = false
    /** Burning, chilled (slowed), poisoned: seconds left of each, and the clock for their ticks. */
    var burnT = 0f; var frostT = 0f; var poisonT = 0f; var statusTick = 0f
    /** Health and stamina caps for this hunt (a meal raises them). */
    var maxHp = MAX_HP; var maxStamina = MAX_STAMINA
    /** The weapon in hand, if it isn't the long sword: its gauges, shells, phials, notes, beetle, ammunition... */
    val k = KitState()

    companion object {
        /** Grappling-line charges, and how many seconds each takes to come back. */
        const val GRAPPLES = 2; const val GRAPPLE_REFILL = 8f
        const val G_DASH = 0; const val G_RECOVER = 1; const val G_STRIKE = 2
        const val MAX_HP = 150f
        const val MAX_STAMINA = 100f
        const val POTIONS = 10
        const val RADIUS = 0.45f
        /** Running speed, sword sheathed and drawn (metres a second). */
        const val RUN = 7.6f
        const val RUN_DRAWN = 5.2f
        /** A roll: how long, how much of it nothing can touch you, how early a dodge counts as perfect, its stamina. */
        const val ROLL_LEN = 0.5f
        const val ROLL_SAFE = 0.38f
        const val PERFECT = 0.24f
        const val ROLL_COST = 16f
        // What a blow can leave on you
        const val ST_NONE = 0; const val ST_SHOCK = 1; const val ST_BURN = 2; const val ST_FROST = 3; const val ST_POISON = 4
        // The long sword's cuts
        const val DRAW = 0; const val OVER = 1; const val THRUST = 2; const val RISE = 3
        const val S1 = 4; const val S2 = 5; const val S3 = 6; const val ROUND = 7; const val CUT_BACK = 8; const val COUNTER_CUT = 9
        const val FADE = 10; const val SP_THRUST = 11; const val HELM = 12
        val SWINGS = arrayOf(
            Swing(0.60f, 0.27f, 0.37f, 26f, 3.1f, 0.8f, 0f, 3.5f, 1.3f, 0.38f, 10f, 0f),        // draw slash
            Swing(0.56f, 0.22f, 0.32f, 26f, 3.0f, 0.65f, 0f, 3.5f, 0.7f, 0.34f, 10f, 0f),       // overhead slash
            Swing(0.45f, 0.13f, 0.22f, 18f, 3.4f, 0.4f, 0.5f, 2.4f, 1.0f, 0.27f, 8f, 0f),       // thrust
            Swing(0.56f, 0.19f, 0.30f, 22f, 2.9f, 0.6f, 0.3f, 3.9f, 0.4f, 0.34f, 9f, 0f),       // rising slash
            Swing(0.56f, 0.20f, 0.29f, 30f, 3.1f, 1.3f, 0.2f, 3.3f, 0.9f, 0.34f, 0f, 16f),      // spirit blade I
            Swing(0.56f, 0.20f, 0.29f, 32f, 3.1f, 1.3f, 0.2f, 3.3f, 0.9f, 0.34f, 0f, 16f),      // spirit blade II
            Swing(0.72f, 0.16f, 0.24f, 18f, 3.0f, 1.2f, 0.2f, 3.3f, 0.7f, 0.45f, 0f, 16f, 0.33f, 0.40f, 24f), // spirit blade III
            Swing(0.95f, 0.31f, 0.47f, 44f, 3.3f, 3.3f, 0.2f, 3.1f, 1.2f, 0.76f, 0f, 20f),      // spirit roundslash
            Swing(0.50f, 0.15f, 0.22f, 16f, 2.8f, 0.9f, 0.2f, 3.0f, 0.3f, 0.36f, 6f, 0f),       // the counter's cut when nothing came
            Swing(0.90f, 0.16f, 0.30f, 58f, 4.6f, 2.0f, 0f, 4.6f, 2.6f, 0.55f, 0f, 0f),         // counter cut
            Swing(0.62f, 0.16f, 0.28f, 24f, 3.0f, 0.9f, 0f, 3.6f, 0f, 0.42f, 9f, 0f),           // fade slash (hops back)
            Swing(0.70f, 0.20f, 0.30f, 30f, 3.6f, 0.45f, 0.4f, 3.2f, 2.2f, 0.42f, 0f, 0f),      // spirit thrust
            Swing(1.55f, 0.62f, 0.70f, 34f, 3.2f, 1.0f, 0f, 6.5f, 1.6f, 1.25f, 0f, 0f, 0.78f, 0.86f, 34f, 0.94f, 1.02f, 40f)) // helm breaker
    }
}

enum class WState { AMBIENT, ROAR, IDLE, MOVE, FLINCH, TOPPLE, DAZED, LIMP, SLEEP, DEAD }

class Monster(val maxHp: Float = 11500f) {
    var x = 4f; var y = 0f; var z = 14f; var yaw = PI.toFloat() * 0.8f
    var hp = maxHp
    var state = WState.AMBIENT; var t = 0f
    var move = -1; var side = 1f
    var cooldown = 1f
    var noticed = false
    var enraged = false; var rageT = 0f; var rageDmg = 0f
    var tired = false; var tiredT = 0f; var fightT = 0f
    /** Seconds until it may make its big move again (a leap, a flight). */
    var bigCd = 25f
    /** Sniffing the air between blows (it's blind: it finds you by smell), seconds left. */
    var sniffT = 0f
    var tick = 0f
    var hitMask = 0
    var walkPhase = 0f; var walkAmt = 0f; var turnRate = 0f
    /** How fast it's turning (radians a second): it eases into and out of turns, heavy as it is. */
    var yawVel = 0f; var turning = false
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
    /** Blunt blows to the head build toward a stun ([koCount] stuns so far: each takes more). */
    var ko = 0f; var koCount = 0
    val wingTorn = BooleanArray(2)

    companion object {
        const val HEAD = 0; const val NECK = 1; const val BODY = 2; const val WING_L = 3; const val WING_R = 4; const val LEGS = 5; const val TAIL = 6
        const val PARTS = 7
    }
}

class Spark(var x: Float, var y: Float, var z: Float, var vx: Float, var vy: Float, var vz: Float, var life: Float, val kind: Int) {
    val maxLife = life
}

class DmgNum(val x: Float, val y: Float, val z: Float, val value: Int, val weak: Boolean) { var t = 0f }
/**
 * Something a monster spits or throws: a ball of lightning or ice rolling along the ground in a straight line, a
 * fireball flying in a slight arc (it bursts where it lands and leaves the stones burning), a clod of mud lobbed high.
 */
class Shot(val kind: Int, var x: Float, var y: Float, var z: Float, var vx: Float, var vy: Float, var vz: Float, val life: Float,
           val dmg: Float, val radius: Float) {
    var t = 0f
    /** The monster that threw it. */
    var owner: Beast? = null
    companion object { const val ORB = 0; const val FIRE = 1; const val ICE = 2; const val MUD = 3 }
}

/** Ground left burning (or frozen) where a fireball (or ice) burst. */
class Patch(val kind: Int, val x: Float, val z: Float, val r: Float, val life: Float) { var t = 0f; var tick = 0f; var owner: Beast? = null }
class Note(val text: String, val color: Int) { var t = 0f }
/** A meal's boost under way: what it is, how strong, and how long it has left (of how long it lasts). */
class ActiveBuff(val kind: Int, val amount: Float, var left: Float, val total: Float)
/** What the hunter brings from camp: the tent's upgrades (bought with gold). */
class Loadout(val bonusHp: Float = 0f, val plating: Float = 0f, val speed: Float = 0f, val wind: Float = 0f)
class TailPiece(val x: Float, val z: Float, val yaw: Float) { var t = 0f; var carved = false }

/**
 * One monster loose in the land: its kind, its body and how it's doing, its skeleton and poses, the spheres a blade
 * can strike, its severed tail, how many carves are left on it, and where it's going.
 */
class Beast(val species: Species, val target: Boolean) {
    val mon = Monster(species.maxHp)
    val rig = WyvernRig().also { it.spec = species.rig }
    val pose = WPose()
    internal val want = WPose()
    var hsCount = 0
    val hsX = FloatArray(32); val hsY = FloatArray(32); val hsZ = FloatArray(32); val hsR = FloatArray(32); val hsP = IntArray(32)
    var tail: TailPiece? = null
    var carvesLeft = 3
    /** The area it's in (or was last), and the points it's walking through to get to another. */
    var area = Atlas.home(species.id)
    val route = ArrayList<FloatArray>()
    /** Seconds the hunter has been out of its reach while it was fighting (it gives up after a while). */
    var lostT = 0f
    /** Seconds after losing you before it'll notice you again (unless you strike it). */
    var calmT = 0f
    /** Where it's wandering to (in area [goalArea]), and whether it has somewhere to go; seconds until it roams on to another area. */
    var goalX = 0f; var goalZ = 0f; var goalArea = 0; var hasGoal = false
    var roamT = 60f
    /** The point it's heading for right now on its way (worked out a few times a second), and when to look again. */
    var steerX = 0f; var steerZ = 0f; var steerT = 0f
    /** The way it worked out (from area [routeFrom] to [routeTo]). */
    var routeFrom = -1; var routeTo = -1
    /** Shouldered by another monster it should make way for (in a narrow pass, say): this frame, and since when (-1 not). */
    var bumped = false; var bumpSince = -1f
    /** Close enough to the hunter to be worked out in full (skeleton and hit spheres) this frame. */
    var near = true
    /** Its first roar has shown its name card. */
    var introShown = false
    /** How far its body reaches from where it stands: it's kept that far inside the land. */
    val bulk = when (species.id) { Species.RUKKA -> 1.6f; Species.URSAK -> 2.2f; Species.VORRUN -> 2.6f; else -> 3.0f }
}

/**
 * The whole hunt: one hunter, the monsters loose in the land round the ruined castle. No Android code, so it can be checked and played by a test
 * hunter anywhere. The phone calls [update] once a frame and draws what it finds here.
 */
class Hunt(seed: Int = 1) {
    val rnd = Random(seed)
    val input = Input()
    var hunter = Hunter()
    /** The monsters loose in the land this hunt; the one the quest is for; the one being worked on right now. */
    val beasts = ArrayList<Beast>()
    var target = Beast(Vorrun, true)
    private var cur = target
    /** Works on beast [b] from now on: [mon], [rig], [pose], [species], the hit spheres and so on are its. */
    fun use(b: Beast) { cur = b }
    /** The beast being worked on right now (to put it back after working on another). */
    val current: Beast get() = cur
    val mon: Monster get() = cur.mon
    val rig: WyvernRig get() = cur.rig
    val pose: WPose get() = cur.pose
    private val want: WPose get() = cur.want
    /** The beast the hunter is dealing with: the one locked on, or else the nearest that's after you (or the quest's). */
    fun focus(): Beast {
        lockBeast?.let { if (locked) return it }
        var best: Beast? = null; var bd = 1e9f
        for (b in beasts) {
            if (b.mon.state == WState.DEAD && b !== target) continue
            val d = Atlas.dist(b.mon.x, b.mon.z, hunter.x, hunter.z) - (if (b.mon.noticed) 25f else 0f)
            if (d < bd) { bd = d; best = b }
        }
        return best ?: target
    }
    var time = 0f
    var mode = MODE_TITLE
    var questT = 0f
    var result = 0
    var resultT = 0f
    @Volatile var paused = false

    val sparks = ArrayList<Spark>()
    val nums = ArrayList<DmgNum>()
    val shots = ArrayList<Shot>()
    val patches = ArrayList<Patch>()
    /** The kind of beast being worked on; the weapon in your hands, the meal you ate (-1 none). */
    val species: Species get() = cur.species
    var weapon: WeaponDef = Gear.STARTERS[0]
    var meal = -1
    /** The tent's upgrades taken on this hunt; the meal's boosts still going; what this hunt has done so far. */
    var loadout = Loadout()
    val buffs = ArrayList<ActiveBuff>()
    var stats = HuntStats()
    /** How strong boost [kind] is right now (0 when it isn't going). */
    fun buff(kind: Int): Float { for (b in buffs) if (b.kind == kind) return b.amount; return 0f }
    /** Once it's enraged: seconds to the next flash of far lightning. */
    private var skyFlashT = 6f
    val notes = ArrayList<Note>()
    var tail: TailPiece?
        get() = cur.tail
        set(v) { cur.tail = v }
    /** The big name card when a monster first roars (seconds shown, -1 = not showing), and which monster. */
    var introCard = -1f
    var introBeast: Beast? = null
    var carvesLeft: Int
        get() = cur.carvesLeft
        set(v) { cur.carvesLeft = v }
    /** The beast whose body (or tail) the hunter is carving; or the small creature. */
    private var carveBeast: Beast? = null
    private var carveCritter: Critter? = null
    /** What the carve under way is on (fixed as it starts, so it can't change under the knife). */
    private var carvingBeast: Beast? = null
    private var carvingCritter: Critter? = null
    /** The small creatures of the land. */
    val critters = CritterLife(this)
    /** Small creatures slain this hunt, by kind (for the challenge board). */
    val critterKills = IntArray(Critters.KINDS.size)
    val rewards = ArrayList<String>()
    /** Arrows and bolts in flight from the hunter's bow or crossbow. */
    val bolts = ArrayList<Bolt>()
    /** A short slowing of time: hits bite (hit-stop), counters and the final blow linger. */
    private var stopT = 0f; private var slowT = 0f; private var slowK = 1f
    var flash = 0f
    var counterFlash = 0f
    /** Damage taken, by what dealt it (Vorrun's move + 1, 0 = no move; 13 burning, 14 burning ground, 15 roar or other). For testing. */
    val dmgBy = FloatArray(16)

    // Camera
    var camYaw = 0f
    var locked = false
    /** The part the camera and your cuts are locked on (one of Monster's parts; -1 when not locked), and on which beast. */
    var lockPart = -1
    var lockBeast: Beast? = null
    /** Where the locked part is this frame (the middle of its hit spheres). */
    var lockX = 0f; var lockY = 0f; var lockZ = 0f
    /** Seconds since the locked part changed (the mark shows the part's name for a moment). */
    var lockSince = 9f
    /** A dodge just in time: the blue-white flash, fading. */
    var dodgeFlash = 0f
    var camX = 0f; var camY = 3f; var camZ = -56f
    var lookX = 0f; var lookY = 1.5f; var lookZ = -48f
    var shake = 0f

    // Hit spheres on the beast being worked on (worked out from its skeleton every frame)
    val hsN get() = hsCount
    internal var hsCount: Int
        get() = cur.hsCount
        set(v) { cur.hsCount = v }
    val hsX: FloatArray get() = cur.hsX
    val hsY: FloatArray get() = cur.hsY
    val hsZ: FloatArray get() = cur.hsZ
    val hsR: FloatArray get() = cur.hsR
    val hsP: IntArray get() = cur.hsP
    /** The area the hunter is in (-1 between them, which can't happen: the land is all areas and passes). */
    var hunterArea = Atlas.COURTYARD
    internal val tmp3 = FloatArray(3)

    // Events for sounds and vibration: kind, then where
    private val evKind = IntArray(128); private val evPos = FloatArray(128 * 3)
    private var evHead = 0; private var evTail = 0

    companion object {
        const val MODE_TITLE = 0; const val MODE_HUNT = 1; const val MODE_DONE = 2
        /** At camp between hunts: the camera on one corner of it ([campView]), the hunter walking to it. */
        const val MODE_CAMP = 3
        /** In the training yard by the camp: cutting at the practice post, nothing to fear. */
        const val MODE_TRAIN = 4
        const val VIEW_CAMP = 0; const val VIEW_BOARD = 1; const val VIEW_TENT = 2; const val VIEW_FORGE = 3; const val VIEW_BOX = 4
        const val VIEW_GRILL = 5; const val VIEW_TRADER = 6; const val VIEW_CAT = 7; const val VIEW_CHALLENGE = 8
        /** For each view: where the hunter stands and faces, where the camera is and what it looks at (x, z, yaw, cx, cy, cz, lx, ly, lz). */
        private val VIEWS = arrayOf(
            floatArrayOf(0.8f, 0.2f, 0.4f, 4.0f, 3.0f, 8.0f, -4.0f, 1.0f, -6.0f),
            floatArrayOf(1.0f, -3.3f, 2.77f, 3.0f, 1.75f, -0.6f, 1.4f, 1.45f, -4.6f),
            floatArrayOf(-2.4f, -0.5f, -2.86f, 1.5f, 1.7f, 0.5f, -6.0f, 1.0f, -3.0f),
            floatArrayOf(-9.9f, -0.9f, 2.06f, -10.5f, 1.8f, 2.0f, -8.0f, 1.15f, -2.3f),
            floatArrayOf(3.2f, -1.9f, 1.89f, 3.6f, 1.8f, 1.6f, 4.6f, 0.8f, -2.4f),
            // The grill, the trader, the courier cat, the challenge board
            floatArrayOf(1.6f, 2.6f, 2.24f, 1.0f, 1.6f, 5.5f, 2.0f, 0.7f, 2.5f),
            floatArrayOf(7.6f, 1.6f, 2.01f, 5.0f, 1.7f, 6.0f, 9.5f, 1.2f, -0.5f),
            floatArrayOf(5.0f, -0.6f, 2.52f, 5.0f, 1.4f, 2.0f, 5.5f, 0.9f, -5.0f),
            floatArrayOf(8.2f, -2.8f, 2.92f, 9.5f, 1.75f, 0.0f, 7.0f, 1.45f, -7.0f))
        /** The camp's menus sit on the left of the screen: each view turns a little left, so what it shows is on the right. */
        private const val VIEW_SHIFT = 0.42f
        /** The smith's hammer: one blow every so many seconds. */
        const val SMITH_BEAT = 1.35f
        /** Which way round the training yard its way in is (toward camp). */
        val YARD_GAP = (3.5 / 10.0 * 2 * PI).toFloat()
        const val RESULT_NONE = 0; const val RESULT_WON = 1; const val RESULT_FAILED = 2
        const val MAX_FAINTS = 3
        // Event kinds
        const val E_SWING = 0; const val E_HIT = 1; const val E_HIT_WEAK = 2; const val E_COUNTER = 3; const val E_ROLL = 4
        const val E_STOMP = 5; const val E_ROAR = 6; const val E_BITE = 7; const val E_WING = 8; const val E_FIRE = 9
        const val E_BOOM = 10; const val E_HURT = 11; const val E_KNOCK = 12; const val E_DRINK = 13; const val E_BREAK = 14
        const val E_TAILCUT = 15; const val E_TOPPLE = 16; const val E_CARVE = 17; const val E_COMPLETE = 18; const val E_FAILED = 19
        const val E_FAINT = 20; const val E_LEVEL = 21; const val E_SHEATHE = 22; const val E_DRAW = 23; const val E_CRASH = 24
        const val E_SHOCK = 25; const val E_GROWL = 26; const val E_COUGH = 27; const val E_STEP = 28; const val E_SPIN = 29
        const val E_CHARGE = 30; const val E_THUNDER = 31; const val E_LAND = 32
        /** A perfect dodge. */
        const val E_DODGE = 33
        /** A fireball or clod bursting where it lands; fire breath; ice cracking; a shield blocking; a shield bash;
         *  a charged cut reaching its next level; demon mode. */
        const val E_BURST = 34; const val E_FLAME = 35; const val E_ICE = 36; const val E_GUARD = 37; const val E_BASH = 38
        const val E_CHARGE_UP = 39; const val E_DEMON = 40
        /** The smith's hammer on the anvil; a weapon forged. */
        const val E_ANVIL = 41; const val E_FORGED = 42
        const val EVENTS = 43
        // Particle kinds
        const val P_SPARK = 0; const val P_EMBER = 1; const val P_DUST = 2; const val P_SMOKE = 3; const val P_ASH = 4
        const val P_DROP = 5; const val P_FLAME = 6; const val P_LEAF = 7; const val P_HEAL = 8; const val P_STAR = 9; const val P_ZZZ = 10
        const val P_MIST = 11; const val P_BLOOD = 12; const val P_ZAP = 13; const val P_POISON = 14; const val P_SNOW = 15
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

    // ------------------------------------------------------------------ camp

    var campView = VIEW_CAMP
    /** The smith: time into her hammering, blows left on a weapon she's forging, how far she's turned to talk (0..1). */
    var smithT = 0f; var smithForging = 0; var smithTalk = 0f
    /** The trader and the courier cat turning to talk (0 .. 1) while you're at their corner of camp; when each last spoke. */
    var traderTalk = 0f; var catTalk = 0f
    var traderSpoke = -9f; var catSpoke = -9f
    /** The practice post: lit up a moment when struck, rocking back and forth, and which way it faces. */
    var dummyHurt = 0f; var dummyRock = 0f; var dummyRockV = 0f; var dummyYaw = 1.9f
    /** Her latest blow on the anvil (the time), for the glow on the metal. */
    var smithStruck = -9f

    /** Back to camp from the title or after a hunt: the hunter by the fire, the camera on the whole camp. */
    fun toCamp(sp: Species = target.species, w: WeaponDef = weapon) {
        weapon = w
        hunter = Hunter()
        // (no monsters at camp: a quiet one stands in for the "current" beast, never drawn)
        beasts.clear(); target = Beast(sp, true); use(target); lockBeast = null; introBeast = null
        critters.list.clear()
        mon.x = 0f; mon.z = 60f
        sparks.clear(); nums.clear(); shots.clear(); patches.clear(); bolts.clear(); notes.clear(); rewards.clear()
        introCard = -1f; hsCount = 0
        mode = MODE_CAMP; result = RESULT_NONE; resultT = 0f; paused = false; unlock()
        input.clear(); clearBuffers()
        campView = VIEW_CAMP
        val v = VIEWS[VIEW_CAMP]
        hunter.x = Land.CAMP[0] + v[0]; hunter.z = Land.CAMP[1] + v[1]; hunter.yaw = v[2]
        updateCamp(0f)
        stopT = 0f; slowT = 0f
    }

    /** Into the training yard with weapon [w]: the hunter at its way in, facing the practice post. */
    fun toTraining(w: WeaponDef = weapon) {
        weapon = w
        hunter = Hunter()
        beasts.clear(); target = Beast(target.species, true); use(target); lockBeast = null; introBeast = null
        critters.list.clear()
        mon.x = 0f; mon.z = 60f
        sparks.clear(); nums.clear(); shots.clear(); patches.clear(); bolts.clear(); notes.clear(); rewards.clear(); buffs.clear()
        introCard = -1f; hsCount = 0
        mode = MODE_TRAIN; result = RESULT_NONE; resultT = 0f; paused = false; unlock()
        input.clear(); clearBuffers()
        val a = YARD_GAP
        hunter.x = Land.YARD[0] + sin(a) * 4.2f; hunter.z = Land.YARD[1] + cos(a) * 4.2f
        hunter.yaw = atan2(Land.YARD[0] - hunter.x, Land.YARD[1] - hunter.z)
        camYaw = hunter.yaw
        camX = hunter.x - sin(camYaw) * 7f; camZ = hunter.z - cos(camYaw) * 7f; camY = 3f
        stopT = 0f; slowT = 0f
        note("Training yard: cut at the practice post as long as you like", 0xFFF2E6C8.toInt())
    }

    /** The practice post rocking and settling after a blow. */
    private fun updateDummy(dt: Float) {
        dummyHurt = max(0f, dummyHurt - dt * 4f)
        dummyRockV += (-dummyRock * 60f - dummyRockV * 6f) * dt
        dummyRock += dummyRockV * dt
    }

    /** The practice post is struck: how hard (shown), and a rock from the blow. */
    private fun hitDummy(dmg: Float, y: Float, weak: Boolean) {
        nums.add(DmgNum(Land.YARD[0], y + 0.4f, Land.YARD[1], dmg.toInt().coerceAtLeast(1), weak))
        dummyHurt = 1f; dummyRockV += min(3f, dmg * 0.04f)
        // (it swings round a little to face whoever hits it)
        dummyYaw += wrapAngle(atan2(hunter.x - Land.YARD[0], hunter.z - Land.YARD[1]) - dummyYaw) * 0.3f
    }

    /** Turns the camera to one corner of camp; the hunter walks over. */
    fun showCamp(view: Int) { if (view in VIEWS.indices) campView = view }

    /** The smith forges a weapon: a few more blows, then she turns back. */
    fun smithForge() { smithForging = 4 }

    /** Changes weapon (at camp, or in the tent during a hunt). */
    fun equip(w: WeaponDef) {
        weapon = w
        hunter.k.reset()
        if (hunter.state == HState.IDLE || hunter.state == HState.GUARD || hunter.state == HState.CHARGE) { hunter.state = HState.IDLE; hunter.drawn = false }
    }

    /** Close enough to the tent to use it, during a hunt (and not in the middle of anything). */
    fun nearTent(): Boolean {
        if (mode != MODE_HUNT || result != RESULT_NONE || paused) return false
        val h = hunter
        if (h.state != HState.IDLE && h.state != HState.DRINK) return false
        val dx = h.x - (Land.TENT[0] + 2.2f); val dz = h.z - Land.TENT[1]
        return dx * dx + dz * dz < 3.4f * 3.4f
    }

    /** A rest in the tent: health and stamina back, ailments gone, potions topped up from the supplies. */
    fun restAtTent() {
        val h = hunter
        h.hp = h.maxHp; h.red = h.maxHp; h.stamina = h.maxStamina; h.healLeft = 0f
        h.burnT = 0f; h.frostT = 0f; h.poisonT = 0f; h.shockT = 0f
        h.potions = Hunter.POTIONS
    }

    /** A meal in the tent during a hunt (only one meal a hunt). */
    fun eatMeal(no: Int): Boolean {
        val r = Economy.RECIPES.getOrNull(no) ?: return false
        if (meal >= 0) return false
        meal = no
        applyMeal(r)
        return true
    }

    private fun updateCamp(dt: Float) {
        val h = hunter
        val v = VIEWS[campView]
        // The hunter walks to where this view wants them, then turns to face it
        val tx = Land.CAMP[0] + v[0]; val tz = Land.CAMP[1] + v[1]
        val dx = tx - h.x; val dz = tz - h.z
        val d = sqrt(dx * dx + dz * dz)
        // (close enough is close enough: a prop in the way mustn't leave the hunter treading on the spot)
        val sp = if (d > 0.2f) min(5.2f, 0.6f + d * 2.2f) else 0f
        val wvx = if (sp > 0f) dx / d * sp else 0f; val wvz = if (sp > 0f) dz / d * sp else 0f
        val kk = min(1f, dt * 8f)
        h.vx += (wvx - h.vx) * kk; h.vz += (wvz - h.vz) * kk
        h.x += h.vx * dt; h.z += h.vz * dt
        for (pr in Land.PROPS) push(h, pr[0], pr[1], pr[2] + Hunter.RADIUS, true)
        h.speedNow = sqrt(h.vx * h.vx + h.vz * h.vz)
        val face = if (h.speedNow > 0.5f) atan2(h.vx, h.vz) else v[2]
        h.yaw += wrapAngle(face - h.yaw) * min(1f, dt * 7f)
        val prevPhase = h.walkPhase
        h.walkPhase += h.speedNow * dt * 1.9f
        if ((prevPhase / PI.toFloat()).toInt() != (h.walkPhase / PI.toFloat()).toInt() && h.speedNow > 1f) event(E_STEP, h.x, 0f, h.z)
        h.t += dt
        // The camera glides to this view
        val k = if (dt <= 0f) 1f else 1f - exp(-dt * 3.2f)
        var wx = Land.CAMP[0] + v[6]; val wy = v[7]; var wz = Land.CAMP[1] + v[8]
        val cx = Land.CAMP[0] + v[3]; val cz = Land.CAMP[1] + v[5]
        val fx = wx - cx; val fz = wz - cz; val fd = sqrt(fx * fx + fz * fz).coerceAtLeast(0.01f)
        // (screen right is (-fz, fx); the look point moves the other way)
        wx += fz / fd * VIEW_SHIFT * fd; wz -= fx / fd * VIEW_SHIFT * fd
        camX += (cx - camX) * k; camY += (v[4] - camY) * k; camZ += (cz - camZ) * k
        lookX += (wx - lookX) * k; lookY += (wy - lookY) * k; lookZ += (wz - lookZ) * k
        camYaw = atan2(lookX - camX, lookZ - camZ)
    }

    /** The smith at her anvil: hammering, or turned to talk while you're at the forge. */
    private fun updateSmith(dt: Float) {
        val talk = mode == MODE_CAMP && campView == VIEW_FORGE && smithForging == 0
        smithTalk += ((if (talk) 1f else 0f) - smithTalk) * min(1f, dt * 3.5f)
        if (smithTalk > 0.5f && smithForging == 0) return
        val before = smithT
        smithT += dt
        // The blow lands just past the middle of each beat
        if (((before / SMITH_BEAT) + 0.45f).toInt() != ((smithT / SMITH_BEAT) + 0.45f).toInt()) {
            smithStruck = time
            if (smithForging > 0) smithForging--
            val ax = Land.ANVIL[0]; val az = Land.ANVIL[1]
            val cdx = camX - ax; val cdz = camZ - az
            if (cdx * cdx + cdz * cdz < 22f * 22f) event(E_ANVIL, ax, 0.9f, az)
            if (cdx * cdx + cdz * cdz < 40f * 40f) repeat(12) {
                val a = rnd.nextFloat() * 6.283f; val s = 1.5f + rnd.nextFloat() * 2.5f
                sparks.add(Spark(ax, 0.95f, az + 0.1f, sin(a) * s, 1.2f + rnd.nextFloat() * 2.5f, cos(a) * s, 0.25f + rnd.nextFloat() * 0.3f, P_SPARK))
            }
        }
    }

    /** A meal's boosts start (and last [Economy.MEAL_TIME] seconds of the hunt). */
    private fun applyMeal(r: Recipe) {
        val h = hunter
        for ((k, v) in r.buffs) {
            buffs.removeAll { it.kind == k }
            buffs.add(ActiveBuff(k, v, Economy.MEAL_TIME, Economy.MEAL_TIME))
            if (k == Economy.B_HEALTH) { h.maxHp += v; h.hp += v; h.red = max(h.red, h.hp) }
            if (k == Economy.B_STAMINA) { h.maxStamina += v; h.stamina = h.maxStamina }
        }
    }

    /** The boosts wearing off as the hunt goes on (health and stamina boosts take their extra away with them). */
    private fun updateBuffs(dt: Float) {
        val it = buffs.iterator()
        val h = hunter
        while (it.hasNext()) {
            val b = it.next()
            b.left -= dt
            if (b.left > 0f) continue
            it.remove()
            if (b.kind == Economy.B_HEALTH) { h.maxHp -= b.amount; h.hp = min(h.hp, h.maxHp); h.red = min(h.red, h.maxHp) }
            if (b.kind == Economy.B_STAMINA) { h.maxStamina -= b.amount; h.stamina = min(h.stamina, h.maxStamina) }
            note("${Economy.BUFFS[b.kind].name} has worn off", 0xFFC9BDB4.toInt())
        }
    }

    fun startHunt(sp: Species = target.species, w: WeaponDef = weapon, mealNo: Int = -1, kit: Loadout = loadout) {
        weapon = w; meal = mealNo; loadout = kit
        hunter = Hunter()
        hunter.maxHp += kit.bonusHp; hunter.hp = hunter.maxHp; hunter.red = hunter.maxHp
        buffs.clear(); stats = HuntStats(); stats.target = sp.id
        spawnBeasts(sp)
        Economy.RECIPES.getOrNull(mealNo)?.let { applyMeal(it) }
        sparks.clear(); nums.clear(); shots.clear(); patches.clear(); bolts.clear(); notes.clear(); rewards.clear(); skyFlashT = 6f
        introCard = -1f; introBeast = null; carveBeast = null; carveCritter = null; hunterArea = Atlas.COURTYARD
        critters.start(); critterKills.fill(0)
        mode = MODE_HUNT; questT = 0f; result = RESULT_NONE; resultT = 0f
        camYaw = 0f; unlock(); dodgeFlash = 0f
        camX = hunter.x; camY = 3f; camZ = hunter.z - 7f
        input.clear(); clearBuffers()
        paused = false
        stopT = 0f; slowT = 0f
        use(target)
        // Where to start looking
        val a = Atlas.AREAS[target.area]
        note("Quest: ${target.species.display}, last seen in area ${a.no}, ${a.name}", 0xFFF2C66A.toInt())
    }

    /**
     * The monsters for a hunt: the quest's, in its own part of the land, and two others roaming elsewhere (never
     * starting in the courtyard by the camp unless the quest is for the beast that lives there).
     */
    private fun spawnBeasts(sp: Species) {
        beasts.clear(); lockBeast = null
        target = Beast(sp, true)
        beasts.add(target)
        val others = Species.ALL.filter { it.id != sp.id }.shuffled(java.util.Random(rnd.nextLong()))
        for (o in others.take(2)) beasts.add(Beast(o, false))
        for (b in beasts) {
            val m = b.mon
            var a = Atlas.home(b.species.id)
            if (a == Atlas.COURTYARD && !b.target) a = if (rnd.nextBoolean()) Atlas.MARSH else Atlas.HIGHLANDS
            if (b.target && b.species.id == Species.VORRUN) { m.x = 4f; m.z = 14f; m.yaw = PI.toFloat() * 0.8f }
            else { val p = Atlas.spotIn(a, rnd, b.bulk + 1f); m.x = p[0]; m.z = p[1]; m.yaw = rnd.nextFloat() * 6.283f }
            b.area = a
            m.wanderT = rnd.nextFloat() * 4f
        }
    }

    /** Back to the title screen: a fresh valley, a monster wandering the courtyard, the camera circling. */
    fun toTitle(sp: Species = target.species) {
        hunter = Hunter()
        beasts.clear(); target = Beast(sp, true); beasts.add(target); use(target); lockBeast = null; introBeast = null
        critters.list.clear()
        sparks.clear(); nums.clear(); shots.clear(); patches.clear(); bolts.clear(); notes.clear()
        introCard = -1f
        mode = MODE_TITLE; result = RESULT_NONE; resultT = 0f; paused = false; unlock()
        input.clear(); clearBuffers()
    }

    // ------------------------------------------------------------------ main step

    fun update(dtIn: Float) {
        val raw = min(dtIn, 1f / 20f)
        if (paused && (mode == MODE_HUNT || mode == MODE_TRAIN)) { updateCamera(0f); return }
        // Hit-stop and slow motion
        var k = 1f
        if (stopT > 0f) { stopT -= raw; k = 0.08f }
        else if (slowT > 0f) { slowT -= raw; k = slowK }
        val dt = raw * k
        time += dt
        flash = max(0f, flash - raw * 3f)
        counterFlash = max(0f, counterFlash - raw * 2.5f)
        updateSmith(dt)
        // The trader and the cat turn to you when you come to their corner of camp
        val atTrader = mode == MODE_CAMP && campView == VIEW_TRADER
        val atCat = mode == MODE_CAMP && campView == VIEW_CAT
        if (atTrader && traderTalk < 0.05f) traderSpoke = time
        if (atCat && catTalk < 0.05f) catSpoke = time
        traderTalk += ((if (atTrader) 1f else 0f) - traderTalk) * min(1f, dt * 3.5f)
        catTalk += ((if (atCat) 1f else 0f) - catTalk) * min(1f, dt * 3.5f)
        if (mode == MODE_CAMP) {
            updateCamp(raw)
            updateParticles(dt)
            return
        }
        if (mode == MODE_TITLE) {
            camYaw += raw * 0.06f
            for (b in beasts) { use(b); monsterAmbient(dt); poseAndRig(dt) }
            use(target)
            updateParticles(dt)
            updateCamera(raw)
            return
        }
        if (mode == MODE_TRAIN) updateDummy(dt)
        // How long the hunt has taken (no time limit: the land is yours to roam); the meal's boosts wearing off
        if (mode == MODE_HUNT && result == RESULT_NONE) questT += dt
        if (mode == MODE_HUNT) { updateBuffs(dt); stats.time = questT; stats.faints = hunter.faints }
        if (mode == MODE_HUNT) Atlas.areaFirm(hunter.x, hunter.z, hunterArea).let {
            // Into a new area: its number and name (as on the map)
            if (it >= 0 && it != hunterArea) {
                hunterArea = it
                val a = Atlas.AREAS[it]
                note("Area ${a.no} · ${a.name}", 0xFFF2E6C8.toInt())
            }
        }
        updateHunter(dt)
        updateBolts(dt)
        for (b in beasts) { use(b); updateBeast(dt) }
        if (mode == MODE_HUNT) critters.update(dt)
        collide()
        updateStorm(dt)
        updateParticles(dt)
        updateCamera(raw)
        for (n in nums) n.t += raw
        nums.removeAll { it.t > 1.1f }
        for (n in notes) n.t += raw
        notes.removeAll { it.t > 3.2f }
        if (introCard >= 0f) { introCard += raw; if (introCard > 4.2f) introCard = -1f }
        for (b in beasts) b.tail?.let { it.t += dt }
        if (result != RESULT_NONE) resultT += raw
        use(focus())
    }

    /**
     * One monster's step: in full when it's near the hunter (or after you), otherwise only its wandering (no skeleton,
     * no hit spheres: nothing far off can touch you).
     */
    private fun updateBeast(dt: Float) {
        val b = cur; val m = mon
        val d = Atlas.dist(m.x, m.z, hunter.x, hunter.z)
        b.near = d < 140f || (m.state != WState.AMBIENT && m.state != WState.SLEEP && d < 170f)
        Atlas.areaAt(m.x, m.z).let { if (it >= 0) b.area = it }
        // Blocked by another monster for a while (two can't pass in the narrow breaches): it turns back to let it by
        if (!b.bumped) b.bumpSince = -1f else if (b.bumpSince < 0f) b.bumpSince = time
        b.bumped = false
        if (b.bumpSince >= 0f && time - b.bumpSince > 2.5f && m.state == WState.AMBIENT) {
            b.bumpSince = -1f
            keep[0] = m.x - sin(m.yaw) * 14f; keep[1] = m.z - cos(m.yaw) * 14f
            Atlas.keepIn(keep, b.bulk + 1f, true)
            b.goalX = keep[0]; b.goalZ = keep[1]; b.goalArea = Atlas.areaAt(keep[0], keep[1]).coerceAtLeast(0)
            b.hasGoal = true; b.steerT = 0f; b.roamT = 0f; m.sniff = 0f
        }
        if (!b.near) {
            hsCount = 0
            if (m.state == WState.AMBIENT) { monsterAmbient(dt); return }
            if (m.state != WState.LIMP && m.state != WState.SLEEP && m.state != WState.DEAD) loseTrack(false)
        }
        updateMonster(dt)
        if (b.near) poseAndRig(dt)
    }

    private fun fail() {
        if (result != RESULT_NONE) return
        result = RESULT_FAILED; resultT = 0f
        event(E_FAILED, hunter.x, 1f, hunter.z)
    }

    // ------------------------------------------------------------------ hunter

    private var bufAttack = 0f; private var bufSpirit = 0f; private var bufCounter = 0f; private var bufRoll = 0f; private var bufItem = 0f
    private var bufGrapple = 0f
    /** Forgets presses still waiting to be acted on (a fresh start: a hunt, the camp, the training yard). */
    private fun clearBuffers() { bufAttack = 0f; bufSpirit = 0f; bufCounter = 0f; bufRoll = 0f; bufItem = 0f; bufGrapple = 0f }
    /** The stick pulled back, away from where the hunter faces (attack then is the fade slash). */
    private var backStick = false
    internal val backStickNow: Boolean get() = backStick
    /** Everything that makes blows hit harder (a meal, a red extract, a battle hymn), and blows taken hurt less. */
    internal fun attackBoost(): Float = 1f + buff(Economy.B_ATTACK) + buff(Economy.B_RED) + buff(Economy.B_SONG_ATK)
    internal fun defenseBoost(): Float = min(0.6f, buff(Economy.B_DEFENSE) + buff(Economy.B_ORANGE) + buff(Economy.B_SONG_DEF))

    private fun useStamina(h: Hunter, a: Float): Boolean {
        if (h.stamina <= 0f) return false
        h.stamina = max(-15f, h.stamina - a); h.staminaDelay = 0.45f
        return true
    }

    val invulnerable: Boolean get() {
        val h = hunter
        if (h.dodgeGrace > 0f) return true
        return when (h.state) {
            HState.ROLL -> h.t <= Hunter.ROLL_SAFE
            HState.COUNTER -> h.t in 0.04f..0.5f
            HState.SWING -> if (weapon.type == Gear.LONG_SWORD) h.swing == Hunter.COUNTER_CUT || h.swing == Hunter.HELM && h.t in 0.08f..0.58f
                else Arms.of(weapon.type)?.moves?.getOrNull(h.swing)?.let { m -> (m.has(Arms.F_STEP) || m.has(Arms.F_BACK)) && h.t < 0.28f } ?: false
            HState.KNOCK -> h.t > 0.35f
            HState.GRAPPLE -> h.grappleKind == Hunter.G_RECOVER || h.t < h.grappleLen * 0.7f
            HState.FAINT, HState.CARVE -> true
            else -> false
        }
    }

    /** Within reach to carve: a slain monster's body (1), or a severed tail (2); 0 nothing. Which beast: [carveBeast]. */
    fun carveTarget(): Int {
        val h = hunter
        carveCritter = null
        for (b in beasts) {
            val m = b.mon
            if (m.state == WState.DEAD && b.carvesLeft > 0) {
                for (i in 0 until b.hsCount) if (b.hsP[i] == Monster.BODY || b.hsP[i] == Monster.NECK) {
                    val dx = b.hsX[i] - h.x; val dz = b.hsZ[i] - h.z
                    if (dx * dx + dz * dz < (b.hsR[i] + 2.2f) * (b.hsR[i] + 2.2f)) { carveBeast = b; return 1 }
                }
            }
            val tp = b.tail
            if (tp != null && !tp.carved) {
                val dx = tp.x - h.x; val dz = tp.z - h.z
                if (dx * dx + dz * dz < 2.6f * 2.6f) { carveBeast = b; return 2 }
            }
        }
        critters.carvable()?.let { carveCritter = it; return 3 }
        return 0
    }

    /** How many carves are left on what's in reach ([kind] from [carveTarget]: 1 a body, 2 a tail, 3 a small creature). */
    fun carvesLeftHere(kind: Int): Int = when (kind) {
        1 -> carveBeast?.carvesLeft ?: 0
        2 -> 1
        3 -> carveCritter?.carvesLeft ?: 0
        else -> 0
    }

    /**
     * The nearest thing still to be carved (a slain monster, a severed tail, a fallen small creature) within [range]
     * metres: where to put a marker over it (x, y, z in [out]), and how far it is ([out][3]). False if there's none.
     */
    fun carveSpot(out: FloatArray, range: Float = 45f): Boolean {
        val h = hunter
        var best = range
        var found = false
        for (b in beasts) {
            if (b.mon.state == WState.DEAD && b.carvesLeft > 0) {
                for (i in 0 until b.hsCount) if (b.hsP[i] == Monster.BODY) {
                    val d = Atlas.dist(b.hsX[i], b.hsZ[i], h.x, h.z)
                    if (d < best) { best = d; found = true; out[0] = b.hsX[i]; out[1] = b.hsY[i] + b.hsR[i] + 1.1f; out[2] = b.hsZ[i] }
                }
            }
            val tp = b.tail
            if (tp != null && !tp.carved) {
                val d = Atlas.dist(tp.x, tp.z, h.x, h.z)
                if (d < best) { best = d; found = true; out[0] = tp.x; out[1] = 1.6f; out[2] = tp.z }
            }
        }
        for (c in critters.list) {
            if (c.state != Critter.DEAD || c.carvesLeft <= 0) continue
            val d = Atlas.dist(c.x, c.z, h.x, h.z)
            if (d < best) { best = d; found = true; out[0] = c.x; out[1] = c.kind.height + 0.9f; out[2] = c.z }
        }
        out[3] = best
        return found
    }

    /** Carves left in all (for the test hunter): bodies not yet fully carved, tails not yet carved. */
    fun carvesLeftAll(): Int = beasts.sumOf { b -> (if (b.mon.state == WState.DEAD) b.carvesLeft else 0) + (if (b.tail != null && !b.tail!!.carved) 1 else 0) }

    /** A small creature's bite or kick reaches the hunter. */
    internal fun hurtHunterBy(dmg: Float, fromX: Float, fromZ: Float) { hurtHunter(dmg, fromX, fromZ, false) }

    /** A small creature has fallen (counted for the challenge board). */
    internal fun critterSlain(c: Critter) {
        critterKills[c.kind.id]++
        stats.smallSlain[c.kind.id]++
        event(E_LAND, c.x, 0f, c.z)
    }

    // ---- lock-on: the camera and your cuts follow one part of Vorrun

    private val LOCK_ORDER = intArrayOf(Monster.HEAD, Monster.NECK, Monster.BODY, Monster.WING_L, Monster.LEGS, Monster.TAIL)

    /**
     * LOCK: on the nearest monster's head first, then each press the next part along (head, neck, body, a wing, legs,
     * tail); after its tail, on to the next monster nearby if there is one.
     */
    fun cycleLock() {
        if (mode != MODE_HUNT) return
        val h = hunter
        fun d(b: Beast) = Atlas.dist(b.mon.x, b.mon.z, h.x, h.z)
        val standing = beasts.filter { it.mon.state != WState.DEAD && it.near && it.hsCount > 0 && d(it) < 50f }.sortedBy { d(it) }
        if (standing.isEmpty()) { unlock(); return }
        var b = lockBeast
        if (!locked || b == null || b !in standing) { b = standing[0]; locked = false }
        else if (lockPart == Monster.TAIL && standing.size > 1) {
            // Past the tail: the next monster along
            b = standing[(standing.indexOf(b) + 1) % standing.size]; locked = false
        }
        lockBeast = b
        use(b)
        val now = if (lockPart == Monster.WING_R) Monster.WING_L else lockPart
        val i = LOCK_ORDER.indexOf(now)
        var next = if (!locked || i < 0) Monster.HEAD else LOCK_ORDER[(i + 1) % LOCK_ORDER.size]
        if (next == Monster.WING_L) {
            // Whichever wing is nearer
            var dl = 1e9f; var dr = 1e9f
            for (k in 0 until hsCount) {
                val dx = hsX[k] - hunter.x; val dz = hsZ[k] - hunter.z; val d = dx * dx + dz * dz
                if (hsP[k] == Monster.WING_L) dl = min(dl, d) else if (hsP[k] == Monster.WING_R) dr = min(dr, d)
            }
            next = if (dr < dl) Monster.WING_R else Monster.WING_L
        }
        locked = true; lockPart = next; lockSince = 0f
        updateLockPoint()
    }

    fun unlock() { locked = false; lockPart = -1; lockBeast = null }

    /** Is the locked part a weak point right now (the head, the tail's pad, the neck while it's stretched)? */
    fun lockWeak(): Boolean {
        val b = lockBeast ?: return false
        if (!locked) return false
        val was = cur; use(b)
        val w = hitzone(lockPart) >= 0.6f
        use(was)
        return w
    }
    /** What the locked part is called on the mark (with the monster's name when there's more than one about). */
    fun lockName(): String {
        val b = lockBeast ?: return ""
        return if (lockPart in 0 until Monster.PARTS) b.species.partNames[lockPart] else ""
    }

    /** How well a blade bites this part right now. */
    fun hitzone(part: Int): Float = species.hitzoneNow(this, part.coerceIn(0, Monster.PARTS - 1))

    /** Where the locked part is: the middle of its hit spheres (the nearer leg; the end of the tail, where the pad is). */
    private fun updateLockPoint() {
        if (!locked) return
        val b = lockBeast
        if (b == null || b.mon.state == WState.DEAD || !b.near || Atlas.dist(b.mon.x, b.mon.z, hunter.x, hunter.z) > 60f) { unlock(); return }
        use(b)
        if (hsCount == 0) return
        val h = hunter
        var sx = 0f; var sy = 0f; var sz = 0f; var n = 0
        when (lockPart) {
            Monster.LEGS -> {
                var best = -1; var bd = 1e9f
                for (i in 0 until hsCount) if (hsP[i] == Monster.LEGS) { val dx = hsX[i] - h.x; val dz = hsZ[i] - h.z; val d = dx * dx + dz * dz + hsY[i] * hsY[i]; if (d < bd) { bd = d; best = i } }
                if (best >= 0) { sx = hsX[best]; sy = hsY[best]; sz = hsZ[best]; n = 1 }
            }
            Monster.TAIL -> {
                var last = 0
                for (i in 0 until hsCount) if (hsP[i] == Monster.TAIL) last = i
                for (i in max(0, last - 2)..last) if (hsP[i] == Monster.TAIL) { sx += hsX[i]; sy += hsY[i]; sz += hsZ[i]; n++ }
            }
            else -> for (i in 0 until hsCount) if (hsP[i] == lockPart) { sx += hsX[i]; sy += hsY[i]; sz += hsZ[i]; n++ }
        }
        if (n == 0) { rig.at(WyvernRig.CHEST, 0f, 0f, 0f, tmp3); lockX = tmp3[0]; lockY = tmp3[1]; lockZ = tmp3[2]; return }
        lockX = sx / n; lockY = sy / n; lockZ = sz / n
    }

    private fun updateHunter(dt: Float) {
        val h = hunter
        h.t += dt
        h.sinceAttack += dt
        h.sinceHit += dt
        h.sinceCut += dt
        h.hurtFlash = max(0f, h.hurtFlash - dt * 3f)
        if (h.dodgeGrace > 0f) h.dodgeGrace -= dt
        dodgeFlash = max(0f, dodgeFlash - dt * 2.2f)
        lockSince += dt
        if (input.attack.getAndSet(0) > 0) bufAttack = 0.35f
        if (input.spirit.getAndSet(0) > 0) bufSpirit = 0.35f
        if (input.counter.getAndSet(0) > 0) bufCounter = 0.3f
        if (input.roll.getAndSet(0) > 0) bufRoll = 0.3f
        if (input.item.getAndSet(0) > 0) bufItem = 0.3f
        if (input.grapple.getAndSet(0) > 0) bufGrapple = 0.3f
        if (input.lock.getAndSet(0) > 0) cycleLock()
        if (input.unlock.getAndSet(0) > 0) unlock()
        bufAttack -= dt; bufSpirit -= dt; bufCounter -= dt; bufRoll -= dt; bufItem -= dt; bufGrapple -= dt
        // The weapon's own gauges (shells, phials, the switch gauge, fury, the beetle...)
        val kit = Arms.of(weapon.type)
        if (kit != null) kitTick(h, dt)
        // The grappling line's charges come back over time; off the ground only while flying on it (or vaulting)
        if (h.state != HState.GRAPPLE) {
            h.grapples = min(Hunter.GRAPPLES.toFloat(), h.grapples + dt / Hunter.GRAPPLE_REFILL)
            if (!h.vaulting) h.air = max(0f, h.air - dt * 9f)
        }
        updateLockPoint()
        // Everything below deals with the monster the hunter is facing up to
        use(focus())

        // Stamina, the recoverable (red) part of health, potions taking effect, the spirit gauge and level wearing off
        if (h.staminaDelay > 0f) h.staminaDelay -= dt
        else if (h.state != HState.ROLL && h.state != HState.COUNTER && !h.k.fury && h.state != HState.GUARD) h.stamina = min(h.maxStamina, h.stamina + 38f * dt * (if (h.frostT > 0f) 0.5f else 1f) * (1f + loadout.wind + buff(Economy.B_REGEN)))
        if (h.sinceHit > 2f && h.hp < h.red && h.state != HState.FAINT) h.hp = min(h.red, h.hp + 1.6f * dt)
        if (h.healLeft > 0f) {
            val a = min(h.healLeft, 40f * dt)
            h.healLeft -= a; h.hp = min(h.maxHp, h.hp + a); h.red = max(h.red, h.hp)
        }
        // Wading into the lava pool on the Ember Peak sets you alight
        if (h.state != HState.FAINT && hunterArea == Atlas.PEAK && !invulnerable &&
            Atlas.dist(h.x, h.z, Atlas.LAVA[0], Atlas.LAVA[1]) < Atlas.LAVA[2] - 0.3f && buff(Economy.B_FIRE_RES) <= 0f) h.burnT = max(h.burnT, 3f)
        // Burning, chilled, poisoned: burning and poison wear you down; a chill slows you and your stamina
        if (h.state != HState.FAINT && (h.burnT > 0f || h.poisonT > 0f || h.frostT > 0f)) {
            h.burnT = max(0f, h.burnT - dt); h.poisonT = max(0f, h.poisonT - dt); h.frostT = max(0f, h.frostT - dt)
            h.statusTick -= dt
            if (h.statusTick <= 0f) {
                h.statusTick = 0.5f
                val tick = (if (h.burnT > 0f) 1.5f else 0f) + (if (h.poisonT > 0f) 1.8f else 0f)
                if (tick > 0f && result == RESULT_NONE) { h.hp -= tick; h.red = max(h.red, h.hp); h.sinceHit = 0f; if (h.hp <= 0f) faint() }
            }
            if (h.burnT > 0f && rnd.nextFloat() < dt * 18f) sparks.add(Spark(h.x + (rnd.nextFloat() - 0.5f) * 0.5f, 0.4f + rnd.nextFloat() * 1.2f, h.z + (rnd.nextFloat() - 0.5f) * 0.5f, 0f, 1.4f, 0f, 0.5f, P_FLAME))
            if (h.frostT > 0f && rnd.nextFloat() < dt * 10f) sparks.add(Spark(h.x + (rnd.nextFloat() - 0.5f) * 0.6f, 0.3f + rnd.nextFloat() * 1.4f, h.z + (rnd.nextFloat() - 0.5f) * 0.6f, 0f, -0.3f, 0f, 0.7f, P_MIST))
            if (h.poisonT > 0f && rnd.nextFloat() < dt * 8f) sparks.add(Spark(h.x + (rnd.nextFloat() - 0.5f) * 0.5f, 1.6f + rnd.nextFloat() * 0.4f, h.z + (rnd.nextFloat() - 0.5f) * 0.5f, 0f, 0.5f, 0f, 0.8f, P_POISON))
        }
        if (h.shockT > 0f && h.state != HState.FAINT) {
            h.shockT -= dt
            if (rnd.nextFloat() < dt * 45f) sparks.add(Spark(h.x + (rnd.nextFloat() - 0.5f) * 0.7f, 0.3f + rnd.nextFloat() * 1.5f, h.z + (rnd.nextFloat() - 0.5f) * 0.7f, (rnd.nextFloat() - 0.5f) * 3f, (rnd.nextFloat() - 0.5f) * 3f, (rnd.nextFloat() - 0.5f) * 3f, 0.15f, P_ZAP))
        }
        if (h.level > 0) { h.levelT -= dt; if (h.levelT <= 0f) { h.level--; h.levelT = if (h.level > 0) 50f else 0f } }
        // The gauge drains slowly once you stop landing cuts
        if (h.sinceCut > 5f && h.state != HState.SWING && h.spirit > 0f) h.spirit = max(0f, h.spirit - 3f * dt)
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
        // Where to aim: the locked part, or Vorrun itself
        val monYaw = if (locked) atan2(lockX - h.x, lockZ - h.z) else atan2(toX, toZ)
        val nearMon = dist < 14f && m.state != WState.DEAD
        // A bow or crossbow aims where the camera looks (or at the part locked on)
        val aimYaw = if (kit != null && Gear.ranged(weapon.type) && !locked) camYaw else monYaw
        backStick = stick > 0.5f && (wx * sin(h.yaw) + wz * cos(h.yaw)) / max(stick, 0.001f) < -0.55f

        val free = h.state == HState.IDLE
        if (free) {
            val carve = carveTarget()
            when {
                bufRoll > 0f && useStamina(h, Hunter.ROLL_COST) -> startRoll(h, wx, wz, stick)
                bufGrapple > 0f && h.grapples >= 1f -> startGrapple(h, wx, wz, stick)
                // Carving: a press carves once; holding ATTACK keeps carving while there's anything left
                (bufAttack > 0f || input.attackHeld) && carve > 0 -> {
                    bufAttack = 0f; h.state = HState.CARVE; h.t = 0f; h.swing = carve
                    val cb = carveBeast ?: target
                    val cc = carveCritter
                    carvingBeast = cb; carvingCritter = if (carve == 3) cc else null
                    faceTo(h, if (carve == 3 && cc != null) atan2(cc.x - h.x, cc.z - h.z) else if (carve == 1) atan2(cb.mon.x - h.x, cb.mon.z - h.z) else cb.tail?.let { atan2(it.x - h.x, it.z - h.z) } ?: h.yaw)
                }
                kit != null && bufCounter > 0f -> kitPress(h, 2, aimYaw, nearMon, wx, wz, stick)
                kit != null && bufSpirit > 0f -> kitPress(h, 1, aimYaw, nearMon, wx, wz, stick)
                kit != null && bufAttack > 0f -> kitPress(h, 0, aimYaw, nearMon, wx, wz, stick)
                kit == null && bufCounter > 0f && useStamina(h, 15f) -> startCounter(h, monYaw, nearMon)
                kit == null && bufSpirit > 0f -> startSwing(h, Hunter.S1, monYaw, nearMon, wx, wz, stick)
                kit == null && bufAttack > 0f -> startSwing(h, if (!h.drawn) Hunter.DRAW else if (backStick) Hunter.FADE else Hunter.OVER, monYaw, nearMon, wx, wz, stick)
                bufItem > 0f && h.potions > 0 && h.hp < h.maxHp -> {
                    bufItem = 0f; h.state = HState.DRINK; h.t = 0f; h.potions--
                    // (the sword and shield can drink with the sword out; anything else is put away first)
                    if (weapon.type != Gear.SWORD_SHIELD) {
                        if (h.drawn) event(E_SHEATHE, h.x, 1f, h.z)
                        h.drawn = false
                    }
                }
            }
        }
        // Put the sword away after a while without using it (you run faster with it sheathed)
        if (h.drawn && h.state == HState.IDLE && h.sinceAttack > 6f) { h.drawn = false; event(E_SHEATHE, h.x, 1f, h.z) }

        var speed = 0f
        when (h.state) {
            HState.IDLE -> {
                speed = (if (h.drawn) (kit?.speed ?: Hunter.RUN_DRAWN) * (if (h.k.fury) 1.07f else 1f) else Hunter.RUN) * stick * speedBoost()
                if (stick > 0.05f) {
                    val wantYaw = if (locked && h.drawn) monYaw else atan2(wx, wz)
                    h.yaw += wrapAngle(wantYaw - h.yaw) * min(1f, dt * 18f)
                } else if (locked) h.yaw += wrapAngle(monYaw - h.yaw) * min(1f, dt * 10f)
            }
            HState.SWING -> if (kit == null) updateSwing(h, dt, monYaw, nearMon, wx, wz, stick) else {
                val pA = bufAttack > 0f; val pB = bufSpirit > 0f; val pC = bufCounter > 0f; val pR = bufRoll > 0f
                val next = kitSwing(h, dt, aimYaw, nearMon, wx, wz, stick, backStick, pA, pB, pC, pR)
                if (next != Arms.NONE) kitGo(h, next, if (pC) 2 else if (pB) 1 else 0, aimYaw, nearMon, wx, wz, stick)
            }
            HState.GUARD -> {
                val next = kitGuarding(h, dt, input.guardHeld, aimYaw, nearMon, wx, wz, stick, bufAttack > 0f, bufSpirit > 0f, bufRoll > 0f)
                if (next != Arms.NONE) kitGo(h, next, if (bufSpirit > 0f) 1 else 0, aimYaw, nearMon, wx, wz, stick)
                h.vx *= 1f - min(1f, dt * 6f); h.vz *= 1f - min(1f, dt * 6f)
            }
            HState.CHARGE -> {
                val held = if (h.k.chargeBtn == 0) input.attackHeld else input.specialHeld
                val next = kitCharging(h, dt, held, aimYaw, wx, wz, stick)
                if (next >= 0) { bufAttack = 0f; bufSpirit = 0f; kitStart(h, next, aimYaw, nearMon, wx, wz, stick, fromCharge = true) }
            }
            HState.COUNTER -> {
                // Stepping back into the stance: a moment where its blow is turned into your cut
                if (h.t < 0.3f) { h.x -= sin(h.yaw) * 2.2f * dt; h.z -= cos(h.yaw) * 2.2f * dt }
                if (h.t >= 0.52f) { h.state = HState.SWING; h.swing = Hunter.CUT_BACK; h.t = 0f; h.hits = 0 }
            }
            HState.ROLL -> {
                val k = (1f - h.t / Hunter.ROLL_LEN).coerceAtLeast(0f)
                val sp = 11.5f * sqrt(k)
                h.vx = sin(h.yaw) * sp; h.vz = cos(h.yaw) * sp
                when {
                    // Straight into another roll: the cover carries on with no gap between them
                    h.t >= 0.3f && bufRoll > 0f && useStamina(h, Hunter.ROLL_COST) -> startRoll(h, wx, wz, stick)
                    // Or out of the roll into a cut
                    kit != null && h.t >= 0.36f && (bufAttack > 0f || bufSpirit > 0f || bufCounter > 0f) && carveTarget() == 0 ->
                        kitPress(h, if (bufCounter > 0f) 2 else if (bufSpirit > 0f) 1 else 0, aimYaw, nearMon, wx, wz, stick)
                    h.t >= 0.36f && h.drawn && bufSpirit > 0f -> startSwing(h, Hunter.S1, monYaw, nearMon, wx, wz, stick)
                    h.t >= 0.36f && bufAttack > 0f && carveTarget() == 0 -> startSwing(h, if (h.drawn) Hunter.OVER else Hunter.DRAW, monYaw, nearMon, wx, wz, stick)
                    h.t >= 0.36f && bufCounter > 0f && useStamina(h, 15f) -> startCounter(h, monYaw, nearMon)
                    h.t >= Hunter.ROLL_LEN -> { h.state = HState.IDLE; h.t = 0f }
                }
            }
            HState.DRINK -> {
                speed = 1.6f * stick
                if (stick > 0.05f) h.yaw += wrapAngle(atan2(wx, wz) - h.yaw) * min(1f, dt * 6f)
                if (h.t > 0.5f && h.t - dt <= 0.5f) {
                    h.healLeft += 60f * (1f + buff(Economy.B_HEAL)); event(E_DRINK, h.x, 1f, h.z)
                    repeat(16) { sparks.add(Spark(h.x, 0.6f + rnd.nextFloat(), h.z, (rnd.nextFloat() - 0.5f) * 1.4f, 1f + rnd.nextFloat() * 1.6f, (rnd.nextFloat() - 0.5f) * 1.4f, 1f, P_HEAL)) }
                }
                if (h.t >= 1.15f) { h.state = HState.IDLE; h.t = 0f }
            }
            HState.FLINCH, HState.STAGGER, HState.EARS -> {
                h.vx *= 1f - min(1f, dt * 6f); h.vz *= 1f - min(1f, dt * 6f)
                if (h.t >= h.stunLen) { h.state = HState.IDLE; h.t = 0f }
            }
            HState.KNOCK -> {
                // Thrown, down on the ground, then up again (ROLL gets you up sooner)
                h.vx *= 1f - min(1f, dt * (if (h.t < 0.45f) 1.5f else 8f)); h.vz *= 1f - min(1f, dt * (if (h.t < 0.45f) 1.5f else 8f))
                if (h.t < 0.9f && bufGrapple > 0f && h.grapples >= 1f) startRecovery(h)
                else if (h.t > 0.7f && bufRoll > 0f) { bufRoll = 0f; startRoll(h, wx, wz, stick) }
                else if (h.t >= h.stunLen) { h.state = HState.IDLE; h.t = 0f }
            }
            HState.GRAPPLE -> updateGrapple(h, dt)
            HState.CARVE -> {
                if (h.t > 0.75f && h.t - dt <= 0.75f) {
                    event(E_CARVE, h.x, 0.8f, h.z)
                    repeat(8) { sparks.add(Spark(h.x + sin(h.yaw) * 0.9f, 0.6f, h.z + cos(h.yaw) * 0.9f, (rnd.nextFloat() - 0.5f) * 2f, rnd.nextFloat() * 2f, (rnd.nextFloat() - 0.5f) * 2f, 0.5f, P_BLOOD)) }
                    val cb = carvingBeast ?: target
                    val cc = carvingCritter
                    val tp = cb.tail
                    val item = when {
                        h.swing == 3 -> if (cc != null && cc.carvesLeft > 0) { cc.carvesLeft--; pickWeighted(cc.kind.drops, rnd) } else null
                        h.swing == 1 -> if (cb.carvesLeft > 0) { cb.carvesLeft--; pickWeighted(cb.species.carves, rnd) } else null
                        else -> if (tp != null && !tp.carved) { tp.carved = true; pickWeighted(cb.species.tailCarves, rnd) } else null
                    }
                    if (item != null) {
                        rewards.add(item)
                        stats.carves++; stats.items.add(item)
                        note("Carved: $item", 0xFFF0C878.toInt())
                    }
                }
                if (h.t >= 1.2f) { h.state = HState.IDLE; h.t = 0f }
            }
            HState.FAINT -> {}
        }
        if (h.state == HState.IDLE || h.state == HState.DRINK) {
            val tx = if (stick > 0.05f) wx / max(stick, 0.001f) * speed else 0f
            val tz = if (stick > 0.05f) wz / max(stick, 0.001f) * speed else 0f
            val kk = min(1f, dt * 15f)
            h.vx += (tx - h.vx) * kk; h.vz += (tz - h.vz) * kk
        } else if (h.state == HState.SWING || h.state == HState.COUNTER || h.state == HState.CARVE) {
            h.vx *= 1f - min(1f, dt * 10f); h.vz *= 1f - min(1f, dt * 10f)
        } else if (h.state == HState.GRAPPLE) {
            h.vx = 0f; h.vz = 0f
        }
        h.x += h.vx * dt; h.z += h.vz * dt
        h.speedNow = sqrt(h.vx * h.vx + h.vz * h.vz)
        val prevPhase = h.walkPhase
        h.walkPhase += h.speedNow * dt * 1.9f
        if ((prevPhase / PI.toFloat()).toInt() != (h.walkPhase / PI.toFloat()).toInt() && h.speedNow > 1f) {
            event(E_STEP, h.x, 0f, h.z)
            if (h.speedNow > 5f) sparks.add(Spark(h.x, 0.05f, h.z, (rnd.nextFloat() - 0.5f) * 0.6f, 0.4f, (rnd.nextFloat() - 0.5f) * 0.6f, 0.7f, P_DUST))
        }
    }

    private fun faceTo(h: Hunter, yaw: Float) { h.yaw = yaw }

    /**
     * Out with the grappling line: locked on a part within reach, it pulls you in to strike at it; otherwise it zips
     * you through the air the way the stick points (or the way you face), ready for a plunging cut as you land.
     */
    private fun startGrapple(h: Hunter, wx: Float, wz: Float, stick: Float) {
        bufGrapple = 0f
        h.grapples -= 1f
        h.gFromX = h.x; h.gFromZ = h.z
        // What the line goes to: the part locked on, or in the training yard the practice post when it's ahead of you
        var tx = lockX; var ty = lockY; var tz = lockZ
        var aim = locked
        if (mode == MODE_TRAIN) {
            tx = Land.YARD[0]; ty = 2.6f; tz = Land.YARD[1]
            val face = if (stick > 0.15f) atan2(wx, wz) else h.yaw
            aim = abs(wrapAngle(atan2(tx - h.x, tz - h.z) - face)) < 1.05f
        }
        val ld = Atlas.dist(tx, tz, h.x, h.z)
        if (aim && ld in 3f..16f) {
            h.grappleKind = Hunter.G_STRIKE
            val ux = (tx - h.x) / ld; val uz = (tz - h.z) / ld
            h.gToX = tx - ux * 2.2f; h.gToZ = tz - uz * 2.2f
            h.grappleLen = 0.25f + ld * 0.025f; h.gArc = 0.8f + min(2.2f, ty * 0.35f)
            h.hookX = tx; h.hookY = ty; h.hookZ = tz
            h.yaw = atan2(ux, uz)
        } else {
            h.grappleKind = Hunter.G_DASH
            val yaw = if (stick > 0.15f) atan2(wx, wz) else h.yaw
            h.yaw = yaw
            h.gToX = h.x + sin(yaw) * 9f; h.gToZ = h.z + cos(yaw) * 9f
            h.grappleLen = 0.6f; h.gArc = 2.2f
            h.hookX = h.x + sin(yaw) * 14f; h.hookY = 5f; h.hookZ = h.z + cos(yaw) * 14f
        }
        h.state = HState.GRAPPLE; h.t = 0f; h.airCut = false
        if (!h.drawn && h.grappleKind == Hunter.G_STRIKE) { event(E_DRAW, h.x, 1f, h.z); h.drawn = true }
        event(E_ROLL, h.x, 1f, h.z)
    }

    /** Thrown by a blow: the line pulls you out of it, back on your feet a few steps away. */
    private fun startRecovery(h: Hunter) {
        bufGrapple = 0f
        h.grapples -= 1f
        h.grappleKind = Hunter.G_RECOVER
        h.gFromX = h.x; h.gFromZ = h.z
        // (on along the way you were thrown, a little way: out of the monster's reach)
        val vl = sqrt(h.vx * h.vx + h.vz * h.vz)
        val ux = if (vl > 0.1f) h.vx / vl else -sin(h.yaw); val uz = if (vl > 0.1f) h.vz / vl else -cos(h.yaw)
        h.gToX = h.x + ux * 4f; h.gToZ = h.z + uz * 4f
        h.grappleLen = 0.45f; h.gArc = 1.2f
        h.hookX = h.gToX + ux * 5f; h.hookY = 4f; h.hookZ = h.gToZ + uz * 5f
        h.state = HState.GRAPPLE; h.t = 0f; h.airCut = false
        h.yaw = atan2(-ux, -uz) // (facing back toward the fight)
        note("Recovered with the line", 0xFFBFE8FF.toInt())
        event(E_ROLL, h.x, 1f, h.z)
    }

    private fun updateGrapple(h: Hunter, dt: Float) {
        val k = (h.t / h.grappleLen).coerceIn(0f, 1f)
        // Along the line (fast at first, easing in at the end), up in an arc
        val e = 1f - (1f - k) * (1f - k)
        val nx = h.gFromX + (h.gToX - h.gFromX) * e; val nz = h.gFromZ + (h.gToZ - h.gFromZ) * e
        if (dt > 0f) { h.vx = (nx - h.x) / dt; h.vz = (nz - h.z) / dt }
        h.x = nx; h.z = nz
        h.air = 4f * h.gArc * k * (1f - k)
        if (h.grappleKind == Hunter.G_DASH && bufAttack > 0f && k > 0.15f) { bufAttack = 0f; h.airCut = true }
        if (k >= 1f) {
            h.vx = 0f; h.vz = 0f
            when {
                // Pulled in to the part: straight into a plunging cut
                (h.grappleKind == Hunter.G_STRIKE || h.airCut) && (weapon.type == Gear.LONG_SWORD || Arms.plunge(weapon.type) >= 0) -> {
                    if (!h.drawn) { event(E_DRAW, h.x, 1f, h.z); h.drawn = true }
                    if (locked) h.yaw = atan2(lockX - h.x, lockZ - h.z)
                    else if (mode == MODE_TRAIN) h.yaw = atan2(Land.YARD[0] - h.x, Land.YARD[1] - h.z)
                    if (weapon.type == Gear.LONG_SWORD) {
                        h.state = HState.SWING; h.swing = Hunter.HELM; h.t = 0.3f; h.hits = 0; h.helmLevel = max(1, h.level)
                    } else {
                        // Another weapon comes down in its own heaviest blow
                        kitStart(h, Arms.plunge(weapon.type), h.yaw, true, 0f, 0f, 0f)
                    }
                    h.sinceAttack = 0f
                }
                else -> { h.state = HState.IDLE; h.t = 0f }
            }
            h.air = 0f
        }
    }

    private fun startRoll(h: Hunter, wx: Float, wz: Float, stick: Float) {
        bufRoll = 0f
        h.yaw = if (stick > 0.15f) atan2(wx, wz) else h.yaw
        h.state = HState.ROLL; h.t = 0f; h.dodged = false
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
        bufAttack = 0f; bufSpirit = 0f
        if (id == Hunter.DRAW) event(E_DRAW, h.x, 1f, h.z)
        h.drawn = true; h.sinceAttack = 0f
        h.state = HState.SWING; h.swing = id; h.t = 0f; h.hits = 0
        if (id == Hunter.FADE) {
            // Facing Vorrun, hopping back (or back and to the side the stick leans) as the blade comes down
            if (locked || near) h.yaw = monYaw
            val bx = -sin(h.yaw); val bz = -cos(h.yaw)
            val side = if (stick > 0.3f) ((wx * cos(h.yaw) - wz * sin(h.yaw)) / max(stick, 0.001f)).coerceIn(-1f, 1f) else 0f
            val a = side * 0.9f
            h.fadeX = bx * cos(a) + bz * sin(a); h.fadeZ = -bx * sin(a) + bz * cos(a)
        } else {
            h.yaw = when {
                locked || near -> if (stick > 0.3f && !locked) atan2(wx, wz) * 0.3f + monYaw * 0.7f else monYaw
                stick > 0.2f -> atan2(wx, wz)
                else -> h.yaw
            }
            if (near && !locked && stick > 0.3f) {
                // Aim toward the stick if it points somewhere other than at it
                val a = atan2(wx, wz)
                if (abs(wrapAngle(a - monYaw)) > 1.2f) h.yaw = a
            }
        }
        if (id == Hunter.HELM) {
            // The helm breaker spends a spirit level, and hits harder the higher the level it spends
            h.helmLevel = h.level
            h.level = max(0, h.level - 1); h.levelT = if (h.level > 0) 50f else 0f
        }
        val sw = Hunter.SWINGS[id]
        if (sw.cost > 0f) h.spirit = max(0f, h.spirit - sw.cost * (if (h.spirit >= sw.cost) 1f else 0f))
        event(E_SWING, h.x, 1.2f, h.z)
    }

    /** What ATTACK does next, after cut [cur] (the long sword's chain: overhead, thrust, rising slash, and back round). */
    private fun attackAfter(h: Hunter, cur: Int, back: Boolean): Int = when {
        cur == Hunter.HELM -> -1
        back && h.drawn -> Hunter.FADE
        cur == Hunter.ROUND || cur == Hunter.COUNTER_CUT -> if (h.level >= 1) Hunter.SP_THRUST else Hunter.OVER
        cur == Hunter.SP_THRUST -> if (h.hits and 1 != 0 && h.level >= 1) Hunter.HELM else Hunter.OVER
        cur == Hunter.THRUST -> Hunter.RISE
        cur == Hunter.RISE -> Hunter.OVER
        else -> Hunter.THRUST
    }

    /** What SPIRIT does next: spirit blade I, II, III, then the roundslash (which raises the level when it lands). */
    private fun spiritAfter(cur: Int): Int = when (cur) {
        Hunter.S1 -> Hunter.S2; Hunter.S2 -> Hunter.S3; Hunter.S3 -> Hunter.ROUND
        Hunter.COUNTER_CUT -> Hunter.ROUND
        Hunter.HELM -> -1
        else -> Hunter.S1
    }

    /** For the buttons' hints: what ATTACK would do now (a cut's number; -1 nothing in particular). */
    fun attackHint(): Int {
        val h = hunter
        return when (h.state) {
            HState.IDLE -> if (!h.drawn) -1 else if (backStick) Hunter.FADE else Hunter.OVER
            HState.SWING -> attackAfter(h, h.swing, backStick)
            HState.ROLL -> if (h.drawn) Hunter.OVER else -1
            else -> -1
        }
    }

    /** For the buttons' hints: what SPIRIT would do now. */
    fun spiritHint(): Int {
        val h = hunter
        return when (h.state) {
            HState.SWING -> spiritAfter(h.swing)
            HState.IDLE, HState.ROLL -> Hunter.S1
            else -> -1
        }
    }

    private fun updateSwing(h: Hunter, dt: Float, monYaw: Float, near: Boolean, wx: Float, wz: Float, stick: Float) {
        val sw = Hunter.SWINGS[h.swing]
        // Steps into the cut (the fade slash hops away instead)
        if (h.swing == Hunter.FADE) {
            val hop = sw.hit1 + 0.08f
            if (h.t < hop) { val sp = 2.8f / hop; h.x += h.fadeX * sp * dt; h.z += h.fadeZ * sp * dt }
        } else if (h.t < sw.hit1) { val sp = sw.step / max(0.1f, sw.hit1); h.x += sin(h.yaw) * sp * dt; h.z += cos(h.yaw) * sp * dt }
        if (h.hits and 1 == 0 && h.t >= sw.hit0 && h.t <= sw.hit1) { if (swingHit(h, sw, sw.mv)) h.hits = h.hits or 1 }
        if (sw.hit2a >= 0f && h.hits and 2 == 0 && h.t >= sw.hit2a && h.t <= sw.hit2b) { if (swingHit(h, sw, sw.mv2)) h.hits = h.hits or 2 }
        if (sw.hit3a >= 0f && h.hits and 8 == 0 && h.t >= sw.hit3a && h.t <= sw.hit3b) { if (swingHit(h, sw, sw.mv3)) h.hits = h.hits or 8 }
        if (h.swing == Hunter.HELM && h.t >= 0.6f && h.t - dt < 0.6f) { event(E_LAND, h.x, 0f, h.z); shake = max(shake, 0.3f) }
        // What comes next: the next cut, a spirit cut, the counter, or a roll out of it
        if (h.t >= sw.chain) {
            val next = when {
                bufRoll > 0f -> -2
                bufCounter > 0f -> -3
                bufSpirit > 0f -> spiritAfter(h.swing)
                bufAttack > 0f -> attackAfter(h, h.swing, backStick)
                else -> -1
            }
            when {
                next == -2 && useStamina(h, Hunter.ROLL_COST) -> startRoll(h, wx, wz, stick)
                next == -3 && useStamina(h, 15f) -> startCounter(h, monYaw, near)
                next >= 0 -> startSwing(h, next, monYaw, near, wx, wz, stick)
            }
        }
        if (h.state == HState.SWING && h.t >= sw.len) { h.state = HState.IDLE; h.t = 0f }
    }

    /** A press of ATTACK (0), SPECIAL (1) or the third button (2) with a weapon other than the long sword. */
    private fun kitPress(h: Hunter, btn: Int, aimYaw: Float, near: Boolean, wx: Float, wz: Float, stick: Float) {
        val p = kitPick(h, btn, if (h.state == HState.SWING) h.swing else -1, backStick)
        kitGo(h, p, btn, aimYaw, near, wx, wz, stick)
    }

    /** Does what a press picked: a move, the guard, a charge, a roll (-10). */
    private fun kitGo(h: Hunter, p: Int, btn: Int, aimYaw: Float, near: Boolean, wx: Float, wz: Float, stick: Float) {
        bufAttack = 0f; bufSpirit = 0f; bufCounter = 0f
        when {
            p == -10 -> if (useStamina(h, Hunter.ROLL_COST)) startRoll(h, wx, wz, stick)
            p == Arms.GUARD -> {
                if (!h.drawn) event(E_DRAW, h.x, 1f, h.z)
                h.drawn = true; h.sinceAttack = 0f
                h.state = HState.GUARD; h.t = 0f
                if (locked || near) h.yaw = aimYaw
            }
            p == Arms.CHARGE -> kitCharge(h, btn, aimYaw)
            p >= 0 -> kitStart(h, p, aimYaw, near, wx, wz, stick)
        }
    }

    /** How much faster the hunter moves: the tent's upgrade, a swift tune, a white extract. */
    internal fun speedBoost(): Float = 1f + loadout.speed + buff(Economy.B_SPEED) + buff(Economy.B_WHITE)

    /** An arrow or bolt into the practice post. */
    internal fun trainingHit(dmg: Float, y: Float, weak: Boolean) {
        hitDummy(dmg, y, weak)
        event(if (weak) E_HIT_WEAK else E_HIT, Land.YARD[0], y, Land.YARD[1])
        repeat(6) { sparks.add(Spark(Land.YARD[0], y, Land.YARD[1], (rnd.nextFloat() - 0.5f) * 4f, rnd.nextFloat() * 3f, (rnd.nextFloat() - 0.5f) * 4f, 0.3f, P_SPARK)) }
    }

    /** An arrow or bolt into a monster's part (the monster dealt with is set first). */
    internal fun boltDamage(dmg: Float, part: Int, x: Float, y: Float, z: Float, weak: Boolean) {
        damageMonster(dmg, part, x, y, z, weak)
        event(if (weak) E_HIT_WEAK else E_HIT, x, y, z)
        repeat(if (weak) 8 else 5) { sparks.add(Spark(x, y, z, (rnd.nextFloat() - 0.5f) * 5f, rnd.nextFloat() * 3f, (rnd.nextFloat() - 0.5f) * 5f, 0.3f, P_SPARK)) }
        hunter.sinceCut = 0f
    }

    /** The vault staff's beetle nips a part (a small blow). */
    internal fun damageBug(part: Int, x: Float, y: Float, z: Float) {
        if (mon.state == WState.DEAD) return
        damageMonster(7f * 1.8f * (weapon.attack / 100f), part, x, y, z, false)
    }

    /** The blade meets Vorrun: finds the part it bites (the locked one, when it can), and how hard. True if it hit anything. */
    /**
     * For the other weapons too: [kitMul] multiplies the blow (a charge, fury...), [blunt] blows to the head build a
     * stun, [heavy] blows bite with a longer hit-stop, [sweet] is the height the blow aims at (-1: the usual), and a
     * [fixed] amount (shells, blasts) ignores how hard the hide is.
     */
    internal fun swingHit(h: Hunter, sw: Swing, mv: Float, kitMul: Float = 1f, blunt: Boolean = false, heavy: Boolean = false,
                          sweet: Float = -1f, fixed: Float = -1f): Boolean {
        // (the long sword's spirit, levels and helm breaker only count for the long sword)
        val ls = weapon.type == Gear.LONG_SWORD
        val fx = sin(h.yaw); val fz = cos(h.yaw)
        val sweetX = h.x + fx * 2.1f; val sweetZ = h.z + fz * 2.1f
        val sweetY = if (sweet >= 0f) sweet else if (ls && h.swing == Hunter.HELM) 3.2f else 1.6f
        if (mode == MODE_TRAIN) {
            // The practice post: its body (a sack) and its head (a board, the "weak point")
            var hit = false
            for ((y, r, weak) in listOf(Triple(2.73f, 0.45f, true), Triple(1.75f, 0.68f, false))) {
                val dx = Land.YARD[0] - h.x; val dz = Land.YARD[1] - h.z
                val d = sqrt(dx * dx + dz * dz)
                if (d - r > sw.reach || y - r > sw.hMax || y + r < sw.hMin) continue
                if (sw.arc < 3f && d > r && abs(wrapAngle(atan2(dx, dz) - h.yaw)) - atan2(r, d) > sw.arc) continue
                val w = weapon
                var dmg = if (fixed >= 0f) fixed else mv * 1.8f * (if (weak) 1.0f else 0.75f) * (w.attack / 100f) * attackBoost() * kitMul
                h.sinceCut = 0f
                if (ls) {
                    dmg *= when (h.level) { 1 -> 1.05f; 2 -> 1.1f; 3 -> 1.2f; else -> 1f }
                    if (h.swing == Hunter.HELM) dmg *= 1f + 0.3f * h.helmLevel
                    val sw0 = Hunter.SWINGS[h.swing]
                    if (sw0.gain > 0f) h.spirit = min(100f, h.spirit + sw0.gain * (1f + h.level * 0.1f))
                    if (h.swing == Hunter.ROUND && h.spirit > 0f) {
                        if (h.level < 3) { h.level++; event(E_LEVEL, h.x, 1.5f, h.z); note(arrayOf("", "Spirit level: white", "Spirit level: yellow", "Spirit level: red")[h.level], arrayOf(0, 0xFFFFFFFF.toInt(), 0xFFFFD84A.toInt(), 0xFFFF5A3A.toInt())[h.level]) }
                        h.levelT = 50f
                    }
                }
                hitDummy(dmg, y, weak)
                stopT = if (heavy) 0.08f else if (weak) 0.06f else 0.045f
                event(if (weak) E_HIT_WEAK else E_HIT, Land.YARD[0], y, Land.YARD[1])
                repeat(if (weak) 12 else 8) { sparks.add(Spark(Land.YARD[0], y, Land.YARD[1], (rnd.nextFloat() - 0.5f) * 6f, rnd.nextFloat() * 4f, (rnd.nextFloat() - 0.5f) * 6f, 0.3f + rnd.nextFloat() * 0.3f, P_SPARK)) }
                repeat(5) { sparks.add(Spark(Land.YARD[0], y, Land.YARD[1], (rnd.nextFloat() - 0.5f) * 3f, rnd.nextFloat() * 2f, (rnd.nextFloat() - 0.5f) * 3f, 1.2f, P_DUST)) }
                shake = max(shake, 0.06f)
                hit = true
                break
            }
            return hit
        }
        var best = -1; var bestD = 1e9f; var bestB: Beast? = null
        // Whichever monster the blade meets (the locked part of the locked one first, when it can)
        for (b in beasts) {
            if (b.mon.state == WState.DEAD || b.hsCount == 0 || !b.near) continue
            for (i in 0 until b.hsCount) {
                val dx = b.hsX[i] - h.x; val dz = b.hsZ[i] - h.z
                val d = sqrt(dx * dx + dz * dz)
                if (d - b.hsR[i] > sw.reach) continue
                if (b.hsY[i] - b.hsR[i] > sw.hMax || b.hsY[i] + b.hsR[i] < sw.hMin) continue
                if (sw.arc < 3f && d > b.hsR[i]) {
                    val ang = abs(wrapAngle(atan2(dx, dz) - h.yaw))
                    val slack = atan2(b.hsR[i], d)
                    if (ang - slack > sw.arc) continue
                }
                val sx = b.hsX[i] - sweetX; val sz = b.hsZ[i] - sweetZ; val sy = b.hsY[i] - sweetY
                var score = sx * sx + sz * sz + sy * sy * 0.5f - b.hsR[i] * b.hsR[i]
                if (locked && b === lockBeast && b.hsP[i] == lockPart) score -= 8f
                if (score < bestD) { bestD = score; best = i; bestB = b }
            }
        }
        // A small creature in the blade's way
        var bestC: Critter? = null
        for (c in critters.list) {
            if (c.state == Critter.DEAD) continue
            val dx = c.x - h.x; val dz = c.z - h.z
            val d = sqrt(dx * dx + dz * dz)
            val cy = c.kind.height * 0.5f; val cr = c.kind.radius + 0.25f
            if (d - cr > sw.reach) continue
            if (cy - cr > sw.hMax || c.kind.height < sw.hMin) continue
            if (sw.arc < 3f && d > cr && abs(wrapAngle(atan2(dx, dz) - h.yaw)) - atan2(cr, d) > sw.arc) continue
            val sx = c.x - sweetX; val sz = c.z - sweetZ; val sy = cy - sweetY
            val score = sx * sx + sz * sz + sy * sy * 0.5f - cr * cr + (if (locked) 6f else 0f)
            if (score < bestD) { bestD = score; bestC = c }
        }
        if (bestC != null) {
            val c = bestC
            val w = weapon
            var dmg = if (fixed >= 0f) fixed else mv * 1.8f * (w.attack / 100f) * attackBoost() * kitMul
            h.sinceCut = 0f
            if (ls) {
                dmg *= when (h.level) { 1 -> 1.05f; 2 -> 1.1f; 3 -> 1.2f; else -> 1f }
                val sw0 = Hunter.SWINGS[h.swing]
                if (sw0.gain > 0f) h.spirit = min(100f, h.spirit + sw0.gain * 0.5f)
            }
            critters.hit(c, dmg)
            stopT = 0.04f
            val cy = c.kind.height * 0.6f
            event(E_HIT, c.x, cy, c.z)
            repeat(8) { sparks.add(Spark(c.x, cy, c.z, (rnd.nextFloat() - 0.5f) * 6f, rnd.nextFloat() * 4f, (rnd.nextFloat() - 0.5f) * 6f, 0.3f + rnd.nextFloat() * 0.3f, P_SPARK)) }
            repeat(4) { sparks.add(Spark(c.x, cy, c.z, (rnd.nextFloat() - 0.5f) * 3f, rnd.nextFloat() * 2f, (rnd.nextFloat() - 0.5f) * 3f, 0.6f, P_BLOOD)) }
            shake = max(shake, 0.06f)
            return true
        }
        if (best < 0 || bestB == null) return false
        use(bestB)
        val m = mon
        val part = hsP[best]
        val zone = hitzone(part)
        // The weapon's strength, and its element against what this monster is weak to (more on soft parts)
        val w = weapon
        var dmg: Float
        if (fixed >= 0f) dmg = fixed
        else {
            dmg = mv * 1.8f * zone * (w.attack / 100f) * attackBoost() * kitMul
            if (w.element != Gear.NONE) dmg += w.elemValue * 0.11f * species.weak[w.element] * (0.5f + zone)
        }
        if (ls) {
            dmg *= when (h.level) { 1 -> 1.05f; 2 -> 1.1f; 3 -> 1.2f; else -> 1f }
            if (h.swing == Hunter.HELM) dmg *= 1f + 0.3f * h.helmLevel
            if (sw.cost > 0f && h.spirit <= 0f) dmg *= 0.75f
        }
        if (m.state == WState.TOPPLE || m.state == WState.DAZED) dmg *= 1.1f
        val sleeping = m.state == WState.SLEEP
        if (sleeping) dmg *= 2f
        h.sinceCut = 0f
        // Spirit: plain cuts fill the gauge; the roundslash, landing with spirit in it, raises the blade's level
        if (ls) {
            val sw0 = Hunter.SWINGS[h.swing]
            if (sw0.gain > 0f) h.spirit = min(100f, h.spirit + sw0.gain * (1f + h.level * 0.1f))
            if (h.swing == Hunter.ROUND && h.spirit > 0f) {
                if (h.level < 3) { h.level++; event(E_LEVEL, h.x, 1.5f, h.z); note(arrayOf("", "Spirit level: white", "Spirit level: yellow", "Spirit level: red")[h.level], arrayOf(0, 0xFFFFFFFF.toInt(), 0xFFFFD84A.toInt(), 0xFFFF5A3A.toInt())[h.level]) }
                h.levelT = 50f
            }
        }
        val weak = zone >= 0.6f
        val hx = hsX[best]; val hy = hsY[best]; val hz = hsZ[best]
        damageMonster(dmg, part, hx, hy, hz, weak)
        // Blunt blows to the head: enough of them and it's stunned (each stun takes more)
        if (blunt && part == Monster.HEAD && m.state != WState.DEAD) {
            m.ko += dmg
            if (m.ko >= 260f + 160f * m.koCount && m.state != WState.TOPPLE) {
                m.ko = 0f; m.koCount++
                note("${species.display} is stunned!", 0xFFFFE08A.toInt())
                topple(5f)
                repeat(12) { sparks.add(Spark(m.x, hy + 1f, m.z, (rnd.nextFloat() - 0.5f) * 2f, rnd.nextFloat() * 1.5f, (rnd.nextFloat() - 0.5f) * 2f, 1.2f, P_STAR)) }
            }
        }
        // Hit-stop: a bigger bite for heavier cuts
        stopT = if (heavy || ls && (h.swing == Hunter.ROUND || h.swing == Hunter.COUNTER_CUT || h.swing == Hunter.HELM)) 0.09f else if (weak) 0.06f else 0.045f
        event(if (weak) E_HIT_WEAK else E_HIT, hsX[best], hsY[best], hsZ[best])
        val n = if (weak) 14 else 9
        repeat(n) {
            sparks.add(Spark(hsX[best], hsY[best], hsZ[best], (rnd.nextFloat() - 0.5f) * 7f, rnd.nextFloat() * 5f, (rnd.nextFloat() - 0.5f) * 7f, 0.3f + rnd.nextFloat() * 0.3f, P_SPARK))
        }
        repeat(if (weak) 6 else 3) { sparks.add(Spark(hsX[best], hsY[best], hsZ[best], (rnd.nextFloat() - 0.5f) * 3f, rnd.nextFloat() * 2f, (rnd.nextFloat() - 0.5f) * 3f, 0.6f, P_BLOOD)) }
        shake = max(shake, if (weak) 0.14f else 0.08f)
        return true
    }

    private fun faint() {
        val h = hunter
        if (h.state == HState.FAINT) return
        h.hp = 0f; h.state = HState.FAINT; h.t = 0f; h.shockT = 0f; h.healLeft = 0f
        unlock()
        event(E_FAINT, h.x, 1f, h.z)
    }

    private fun updateFaint(dt: Float) {
        val h = hunter
        h.vx *= 0.9f; h.vz *= 0.9f
        h.x += h.vx * dt; h.z += h.vz * dt
        if (h.t > 3.2f && h.t - dt <= 3.2f) {
            if (result == RESULT_NONE) {
                h.faints++
                if (h.faints >= MAX_FAINTS) { fail(); return }
                note("Fainted (${h.faints}/$MAX_FAINTS): carried back to camp", 0xFFFF8A6A.toInt())
            } else note("Fainted: carried back to camp", 0xFFFF8A6A.toInt())
            val was = cur
            for (b in beasts) { use(b); loseTrack(false) }
            use(was)
            shots.clear()
            // Back at camp, rested
            h.x = Land.CAMP[0]; h.z = Land.CAMP[1] + 2f; h.yaw = 0f; h.vx = 0f; h.vz = 0f
            h.hp = h.maxHp; h.red = h.maxHp; h.stamina = h.maxStamina; h.burnT = 0f; h.frostT = 0f; h.poisonT = 0f
            h.state = HState.IDLE; h.t = 0f; h.drawn = false
            camYaw = 0f
        }
    }

    /** One of Vorrun's blows reaches the hunter. [heavy] throws you down; [shock] paralyses you for a moment. */
    internal fun hurtHunter(dmg0: Float, fromX: Float, fromZ: Float, heavy: Boolean, status: Int = Hunter.ST_NONE): Boolean {
        val shock = status == Hunter.ST_SHOCK
        val h = hunter
        if (h.state == HState.FAINT || result != RESULT_NONE && result != RESULT_WON) return false
        if (h.state == HState.COUNTER && h.t in 0.04f..0.5f) { counterSuccess(fromX, fromZ); return false }
        if (h.state == HState.ROLL && h.t <= Hunter.ROLL_SAFE) { dodged(h); return false }
        if (invulnerable) return false
        // Held up a guard in time (from in front): blocked, a little gets through
        if (weapon.type != Gear.LONG_SWORD && kitBlocks(h, dmg0 * (if (mon.enraged) 1.1f else 1f), fromX, fromZ, heavy)) return false
        val dmg = dmg0 * (if (mon.enraged) 1.1f else 1f) * (1f - defenseBoost()) * (1f - loadout.plating)
        dmgBy[(mon.move + 1).coerceIn(0, 13)] += dmg
        h.hp -= dmg; h.red = min(h.maxHp, h.hp + dmg * 0.6f)
        when (status) {
            Hunter.ST_BURN -> if (buff(Economy.B_FIRE_RES) <= 0f) h.burnT = 4f
            Hunter.ST_FROST -> if (buff(Economy.B_ICE_RES) <= 0f) h.frostT = 6f
            Hunter.ST_POISON -> if (buff(Economy.B_POISON_RES) <= 0f) h.poisonT = 9f
        }
        h.hurtFlash = 1f; h.sinceHit = 0f
        shake = max(shake, if (heavy) 0.45f else 0.25f)
        val dx = h.x - fromX; val dz = h.z - fromZ
        val l = sqrt(dx * dx + dz * dz).coerceAtLeast(0.01f)
        repeat(8) { sparks.add(Spark(h.x, 1.1f, h.z, (rnd.nextFloat() - 0.5f) * 4f, rnd.nextFloat() * 3f, (rnd.nextFloat() - 0.5f) * 4f, 0.45f, if (shock) P_ZAP else P_SPARK)) }
        if (h.hp <= 0f) { h.vx = dx / l * 6f; h.vz = dz / l * 6f; faint(); return true }
        val shocked = shock && buff(Economy.B_SHOCK_RES) <= 0f
        if (shocked) h.shockT = if (heavy) 0.5f else 0.9f
        if (heavy) {
            h.state = HState.KNOCK; h.t = 0f; h.stunLen = 1.4f
            h.vx = dx / l * 8.5f; h.vz = dz / l * 8.5f; h.yaw = atan2(-dx, -dz)
            event(E_KNOCK, h.x, 0.5f, h.z)
        } else if (shocked) {
            // Paralysed: locked rigid as the current runs through you
            h.state = HState.STAGGER; h.t = 0f; h.stunLen = 0.9f
            h.vx = dx / l * 2.5f; h.vz = dz / l * 2.5f
            event(E_HURT, h.x, 1f, h.z)
        } else {
            h.state = HState.FLINCH; h.t = 0f; h.stunLen = 0.45f
            h.vx = dx / l * 5f; h.vz = dz / l * 5f
            event(E_HURT, h.x, 1f, h.z)
        }
        return true
    }

    /**
     * A blow passed through the hunter mid-roll. Rolled just as it came (early in the roll): a perfect dodge, time
     * slows a moment, the blade's spirit rises, and you stay untouchable a little longer to follow up.
     */
    private fun dodged(h: Hunter) {
        if (h.dodged) return
        h.dodged = true
        if (h.t > Hunter.PERFECT) return
        stats.dodges++
        h.dodgeGrace = 0.35f
        slowT = 0.3f; slowK = 0.35f
        dodgeFlash = 1f
        h.spirit = min(100f, h.spirit + 20f); h.sinceCut = 0f
        h.stamina = min(h.maxStamina, h.stamina + 10f)
        event(E_DODGE, h.x, 1f, h.z)
        note("Perfect dodge", 0xFFBFE8FF.toInt())
        repeat(18) { val a = rnd.nextFloat() * 6.283f; sparks.add(Spark(h.x, 0.4f + rnd.nextFloat(), h.z, sin(a) * 3f, rnd.nextFloat() * 1.5f, cos(a) * 3f, 0.35f, P_ZAP)) }
    }

    /** The counter caught its blow: your blade flashes back into it, the spirit gauge fills, time slows a moment. */
    private fun counterSuccess(fromX: Float, fromZ: Float) {
        val h = hunter
        h.countered = true
        stats.counters++
        h.state = HState.SWING; h.swing = Hunter.COUNTER_CUT; h.t = 0f; h.hits = 0
        h.yaw = if (locked) atan2(lockX - h.x, lockZ - h.z) else atan2(fromX - h.x, fromZ - h.z)
        h.spirit = 100f; h.sinceCut = 0f
        slowT = 0.35f; slowK = 0.3f
        counterFlash = 1f
        event(E_COUNTER, h.x, 1.3f, h.z)
        note("Counter!", 0xFFBFE8FF.toInt())
        repeat(24) { sparks.add(Spark(h.x + sin(h.yaw) * 0.8f, 1.3f, h.z + cos(h.yaw) * 0.8f, (rnd.nextFloat() - 0.5f) * 8f, rnd.nextFloat() * 5f, (rnd.nextFloat() - 0.5f) * 8f, 0.4f, P_SPARK)) }
    }

    // ------------------------------------------------------------------ Vorrun

    internal fun rate(): Float = (if (mon.enraged) 1.1f else 1f) * (if (mon.tired) 0.8f else 1f)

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
            note("${species.display} wakes in a fury!", 0xFFFF9A6A.toInt())
            m.enraged = true; m.rageT = 60f
            startRoar(); return
        }
        // Breaks
        val sp = species
        if (part == Monster.HEAD && !m.headBroken && m.partDmg[part] >= sp.headBreak) {
            m.headBroken = true; stats.breaks++; breakPart(part, x, y, z); topple(3.2f); return
        }
        if ((part == Monster.WING_L || part == Monster.WING_R) && !m.wingTorn[part - Monster.WING_L] && m.partDmg[part] >= sp.wingBreak) {
            m.wingTorn[part - Monster.WING_L] = true; stats.breaks++; breakPart(part, x, y, z); flinch(); return
        }
        if (part == Monster.TAIL && sp.canCutTail && !m.tailCut && m.partDmg[part] >= sp.tailBreak) { severTail(); return }
        if (part == Monster.LEGS && m.partDmg[part] >= m.legTopple) {
            m.partDmg[part] = 0f; m.legTopple *= 1.25f
            note("${sp.display} stumbles and falls!", 0xFFF0D890.toInt()); topple(4.5f); return
        }
        // Enough damage in one place makes it flinch
        val fl = if (part == Monster.HEAD) 230f else 330f
        if (m.flinchDmg[part] >= fl) { m.flinchDmg[part] = 0f; flinch() }
        // Angered
        if (!m.enraged && m.rageDmg > 950f && (m.state == WState.IDLE || m.state == WState.MOVE && m.t > MOVE_END_SAFE)) {
            m.enraged = true; m.rageT = 55f; m.rageDmg = 0f; m.tired = false
            note(species.rageText, 0xFFFF9A6A.toInt())
            event(E_GROWL, m.x, 3f, m.z)
            startRoar()
        }
    }

    private val MOVE_END_SAFE = 99f

    private fun breakPart(part: Int, x: Float, y: Float, z: Float) {
        note(species.breakText(part), 0xFFFFD27A.toInt())
        event(E_BREAK, x, y, z)
        val got = species.breakReward(part, rnd)
        rewards.add(got); stats.items.add(got)
        repeat(30) { sparks.add(Spark(x, y, z, (rnd.nextFloat() - 0.5f) * 8f, rnd.nextFloat() * 6f, (rnd.nextFloat() - 0.5f) * 8f, 0.7f, P_SPARK)) }
        flash = 0.5f
    }

    private fun severTail() {
        val m = mon
        m.tailCut = true
        stats.tails++
        rig.at(WyvernRig.TAIL0 + species.tailCutAt, 0f, 0f, 0f, tmp3)
        val yaw = m.yaw + PI.toFloat() + rig.tailYawNow[3] * M4.DEG
        tail = TailPiece(tmp3[0], tmp3[2], yaw)
        note("Tail severed!", 0xFFFFD27A.toInt())
        event(E_TAILCUT, tmp3[0], tmp3[1], tmp3[2])
        repeat(40) { sparks.add(Spark(tmp3[0], tmp3[1], tmp3[2], (rnd.nextFloat() - 0.5f) * 6f, rnd.nextFloat() * 5f, (rnd.nextFloat() - 0.5f) * 6f, 0.8f, P_BLOOD)) }
        flash = 0.6f
        topple(2.8f)
    }

    internal fun flinch() {
        val m = mon
        if (m.state == WState.TOPPLE || m.state == WState.DAZED || m.state == WState.SLEEP || m.state == WState.DEAD) return
        if (m.state == WState.MOVE && species.airborne(m)) { note("${species.display} crashes to the ground!", 0xFFF0D890.toInt()); m.move = -1; topple(4.5f); return }
        m.state = WState.FLINCH; m.t = 0f; m.move = -1; m.y = 0f
        event(E_GROWL, m.x, 3f, m.z)
    }

    internal fun topple(len: Float) {
        val m = mon
        if (m.state == WState.DEAD) return
        m.state = WState.TOPPLE; m.t = 0f; m.move = -1; m.downLen = len
        event(E_TOPPLE, m.x, 1f, m.z)
        shake = max(shake, 0.5f)
    }

    private fun kill() {
        val b = cur; val m = mon
        m.hp = 0f
        m.state = WState.DEAD; m.t = 0f; m.move = -1; m.y = 0f
        shots.removeAll { it.owner === b }; patches.removeAll { it.owner === b }
        slowT = 1.4f; slowK = 0.35f
        stats.slain[species.id.coerceIn(0, stats.slain.size - 1)]++
        if (b.target && result == RESULT_NONE) {
            result = RESULT_WON; resultT = 0f
            stats.won = true
            event(E_COMPLETE, m.x, 2f, m.z)
            note("Quest complete!", 0xFFFFE08A.toInt())
        } else {
            event(E_TOPPLE, m.x, 0f, m.z); shake = max(shake, 0.5f)
            note("${species.display} slain: hold ATTACK by it to carve", 0xFFFFE08A.toInt())
        }
        if (lockBeast === b) unlock()
    }

    private fun notice() {
        val b = cur; val m = mon
        if (m.noticed) return
        m.noticed = true; b.lostT = 0f; b.hasGoal = false
        startRoar()
        // Its name card the first time it finds you
        if (!b.introShown) { b.introShown = true; introCard = 0f; introBeast = b }
    }

    /** The beast being worked on gives up on the hunter (out of reach too long, or you fainted) and goes back to roaming. */
    private fun loseTrack(say: Boolean) {
        val b = cur; val m = mon
        if (m.state == WState.DEAD || m.state == WState.SLEEP || m.state == WState.LIMP) return
        m.noticed = false; m.state = WState.AMBIENT; m.t = 0f; m.move = -1; m.y = 0f; m.sniffT = 0f
        b.lostT = 0f; b.calmT = 10f; b.hasGoal = false; m.wanderT = 2f + rnd.nextFloat() * 2f; m.sniff = 2.5f
        if (lockBeast === b) unlock()
        if (say) note("${species.display} has lost track of you", 0xFFB8D8FF.toInt())
    }

    /** Is (x, z) inside the camp, where no monster follows? */
    private fun inCamp(x: Float, z: Float): Boolean = Atlas.dist(x, z, Land.CAMP[0], Land.CAMP[1]) < 13f

    /** Can a beast of [b]'s size walk in a straight line from (x0, z0) to (x1, z1)? */
    private fun clearWay(b: Beast, x0: Float, z0: Float, x1: Float, z1: Float): Boolean {
        val l = Atlas.dist(x0, z0, x1, z1)
        val n = (l / 2.5f).toInt() + 1
        val margin = b.bulk + 0.4f
        for (i in 1..n) {
            val t = i.toFloat() / n
            if (Atlas.room(x0 + (x1 - x0) * t, z0 + (z1 - z0) * t, margin, true) < 0f) return false
        }
        return true
    }

    /**
     * Works out where beast [b] heads next on its way to (gx, gz) in area [ga]: straight there when it can walk it,
     * otherwise the furthest point along its way (through the passes) that it can walk straight to. Into
     * [Beast.steerX] / [Beast.steerZ]; looked at again a couple of times a second.
     */
    private fun steer(b: Beast, gx: Float, gz: Float, ga: Int, dt: Float) {
        b.steerT -= dt
        if (b.steerT > 0f) return
        b.steerT = 0.4f + rnd.nextFloat() * 0.25f
        val m = b.mon
        // Squeezed into a corner where a pass meets an area: first back out into the open
        if (Atlas.room(m.x, m.z, b.bulk, true) < -0.05f) {
            keep[0] = m.x; keep[1] = m.z
            Atlas.keepIn(keep, b.bulk + 1.5f, true)
            b.steerX = keep[0]; b.steerZ = keep[1]; b.steerT = 0.25f
            return
        }
        if (clearWay(b, m.x, m.z, gx, gz)) { b.steerX = gx; b.steerZ = gz; avoidObstacle(b); return }
        // (worked out from the clearing it's in or nearest: in a pass, that's where it's coming from or going to)
        val from = Atlas.nearestDisc(m.x, m.z)
        if (b.routeFrom != from || b.routeTo != ga) {
            b.route.clear(); b.route.addAll(Atlas.route(from, ga)); b.routeFrom = from; b.routeTo = ga
        }
        // Candidates in order along the way: the passes, the middle of the area it's going to, then the goal
        val ar = Atlas.AREAS[ga.coerceIn(0, Atlas.AREAS.size - 1)]
        var px = gx; var pz = gz; var found = false
        if (clearWay(b, m.x, m.z, ar.x, ar.z)) { px = ar.x; pz = ar.z; found = true }
        else for (i in b.route.indices.reversed()) {
            val q = b.route[i]
            if (clearWay(b, m.x, m.z, q[0], q[1])) { px = q[0]; pz = q[1]; found = true; break }
        }
        if (!found) {
            // Nowhere on the way in plain sight (pressed against an edge): step in toward the open first
            keep[0] = m.x; keep[1] = m.z
            Atlas.keepIn(keep, b.bulk + 2.5f, true)
            if (Atlas.dist(keep[0], keep[1], m.x, m.z) > 0.3f) { px = keep[0]; pz = keep[1]; b.steerT = 0.3f }
            else if (b.route.isNotEmpty()) { px = b.route[0][0]; pz = b.route[0][1] }
        }
        b.steerX = px; b.steerZ = pz
        avoidObstacle(b)
    }

    /** A tree or rock right in the way to the steering point: head round it instead (on the nearer side). */
    private fun avoidObstacle(b: Beast) {
        val m = b.mon
        val dx = b.steerX - m.x; val dz = b.steerZ - m.z
        val l = sqrt(dx * dx + dz * dz)
        if (l < 0.5f) return
        val ux = dx / l; val uz = dz / l
        var best: FloatArray? = null; var bestT = 1e9f
        for (o in Atlas.OBSTACLES) {
            val ox = o[0] - m.x; val oz = o[1] - m.z
            val t = ox * ux + oz * uz
            if (t < 0f || t > l + o[2]) continue
            val side = abs(ox * uz - oz * ux)
            if (side < o[2] + b.bulk * 0.8f && t < bestT) { bestT = t; best = o }
        }
        val o = best ?: return
        // Round the side the line passes nearer to
        val ox = o[0] - m.x; val oz = o[1] - m.z
        val cross = ox * uz - oz * ux
        val px = uz; val pz = -ux // (perpendicular)
        val sgn = if (cross > 0f) -1f else 1f
        val r = o[2] + b.bulk + 1.2f
        b.steerX = o[0] + px * r * sgn; b.steerZ = o[1] + pz * r * sgn
    }

    /** Somewhere new for beast [b] to wander to: in the area it's in, or now and then another (often its home). */
    private fun pickGoal(b: Beast) {
        var a = b.area
        if (b.roamT <= 0f) {
            b.roamT = (if (b.target) 110f else 70f) + rnd.nextFloat() * 80f
            val home = Atlas.home(b.species.id)
            val near = Atlas.neighbours(b.area)
            a = if (b.area != home && rnd.nextFloat() < 0.55f) home else if (near.isNotEmpty()) near[rnd.nextInt(near.size)] else b.area
            // (the others keep out of the courtyard by the camp for the first couple of minutes)
            if (a == Atlas.COURTYARD && home != Atlas.COURTYARD && questT < 120f) a = b.area
        }
        val p = Atlas.spotIn(a, rnd, b.bulk + 1f, floatArrayOf(Land.CAMP[0], Land.CAMP[1], 17f))
        b.goalX = p[0]; b.goalZ = p[1]; b.goalArea = a; b.hasGoal = true; b.steerT = 0f
    }

    private fun startRoar() {
        val m = mon
        m.state = WState.ROAR; m.t = 0f; m.move = -1; m.hitMask = 0; m.y = 0f; m.sniffT = 0f
    }

    private fun monsterAmbient(dt: Float) {
        val b = cur; val m = mon
        m.t += dt
        m.wanderT -= dt
        if (b.calmT > 0f) b.calmT -= dt
        if (mode != MODE_TITLE) {
            // Out in the land: wanders its area, now and then roams on to another
            b.roamT -= dt
            if (!b.hasGoal && m.wanderT <= 0f) pickGoal(b)
            if (m.sniff > 0f) { m.sniff -= dt; m.walkAmt += (0f - m.walkAmt) * min(1f, dt * 3f); return }
            if (!b.hasGoal) { m.walkAmt += (0f - m.walkAmt) * min(1f, dt * 3f); return }
            if (Atlas.dist(m.x, m.z, b.goalX, b.goalZ) < 2.5f) {
                b.hasGoal = false; m.wanderT = 3f + rnd.nextFloat() * 6f; m.sniff = if (rnd.nextFloat() < 0.5f) 3f else 0f
                return
            }
            steer(b, b.goalX, b.goalZ, b.goalArea, dt)
            turnToward(atan2(b.steerX - m.x, b.steerZ - m.z), 40f, dt)
            walk(if (b.goalArea != b.area) 2.2f else 1.4f, dt)
            return
        }
        if (m.wanderT <= 0f) {
            val a = rnd.nextFloat() * 6.283f; val r = 4f + rnd.nextFloat() * 20f
            m.tx = sin(a) * r; m.tz = cos(a) * r + 6f
            m.wanderT = 7f + rnd.nextFloat() * 6f
            m.sniff = if (rnd.nextFloat() < 0.6f) 3f else 0f
        }
        if (m.sniff > 0f) { m.sniff -= dt; m.walkAmt += (0f - m.walkAmt) * min(1f, dt * 3f); return }
        val dx = m.tx - m.x; val dz = m.tz - m.z
        val d = sqrt(dx * dx + dz * dz)
        if (d > 2f) {
            turnToward(atan2(dx, dz), 40f, dt)
            walk(1.4f, dt)
        } else m.walkAmt += (0f - m.walkAmt) * min(1f, dt * 3f)
    }

    internal fun turnToward(yaw: Float, degPerSec: Float, dt: Float) {
        val m = mon
        if (dt <= 0f) return
        val d = wrapAngle(yaw - m.yaw)
        val maxV = degPerSec * M4.DEG * rate()
        // Heavy: it gathers speed into a turn and slows as it comes round, never snapping
        val wantV = (d * 5f).coerceIn(-maxV, maxV)
        m.yawVel += (wantV - m.yawVel) * min(1f, dt * 9f)
        var turned = m.yawVel * dt
        if (abs(turned) > abs(d)) { turned = d; m.yawVel = d / dt * 0.5f }
        m.yaw = wrapAngle(m.yaw + turned)
        m.turning = true
        m.turnRate += (turned / dt - m.turnRate) * min(1f, dt * 8f)
    }

    internal fun walk(speed: Float, dt: Float) {
        val m = mon
        val v = speed * rate()
        m.x += sin(m.yaw) * v * dt; m.z += cos(m.yaw) * v * dt
        m.walkAmt += (min(1.5f, v / 3.6f) - m.walkAmt) * min(1f, dt * 4f)
        val prev = m.walkPhase
        m.walkPhase += v * dt * 0.8f
        if ((prev / PI.toFloat()).toInt() != (m.walkPhase / PI.toFloat()).toInt()) footstep()
    }

    internal fun footstep() {
        val m = mon
        val d = Atlas.dist(m.x, m.z, hunter.x, hunter.z)
        if (d > 70f && mode == MODE_HUNT) return
        event(E_STOMP, m.x, 0f, m.z)
        if (m.walkAmt > 0.8f && d < 30f) shake = max(shake, 0.05f * m.walkAmt)
        repeat(4) { sparks.add(Spark(m.x + (rnd.nextFloat() - 0.5f) * 2f, 0.1f, m.z + (rnd.nextFloat() - 0.5f) * 2f, (rnd.nextFloat() - 0.5f) * 1.5f, 0.5f + rnd.nextFloat(), (rnd.nextFloat() - 0.5f) * 1.5f, 1.1f, P_DUST)) }
    }

    private fun updateMonster(dt: Float) {
        val m = mon
        val h = hunter
        m.hurtFlash = max(0f, m.hurtFlash - dt * 4f)
        m.turnRate *= 1f - min(1f, dt * 4f)
        if (!m.turning) m.yawVel *= 1f - min(1f, dt * 10f)
        m.turning = false
        if (m.state != WState.DEAD && m.state != WState.AMBIENT) {
            m.fightT += dt
            if (m.bigCd > 0f) m.bigCd -= dt
            if (m.enraged) { m.rageT -= dt; if (m.rageT <= 0f) { m.enraged = false; m.rageDmg = 0f } }
            if (m.tired) { m.tiredT -= dt; if (m.tiredT <= 0f) { m.tired = false; m.fightT = 0f } }
            else if (!m.enraged && m.fightT > 170f) { m.tired = true; m.tiredT = 40f; note("${species.display} is tired", 0xFFB8D8FF.toInt()) }
        }
        val dx = h.x - m.x; val dz = h.z - m.z
        val dist = sqrt(dx * dx + dz * dz)
        val toH = atan2(dx, dz)
        val rel = wrapAngle(toH - m.yaw)
        // Its element showing through it (sparks, smoke, frost), drool when it's tired
        if (m.state != WState.DEAD && mode == MODE_HUNT && cur.near && dist < 90f) species.ambient(this, dt)
        // While it's supercharged the sky answers: far lightning now and then
        if (m.enraged && m.state != WState.DEAD && result == RESULT_NONE && mode == MODE_HUNT && dist < 70f) {
            skyFlashT -= dt
            if (skyFlashT <= 0f) { skyFlashT = 7f + rnd.nextFloat() * 9f; flash = max(flash, 0.22f); event(E_THUNDER, camX, 20f, camZ) }
        }
        m.t += dt * (if (m.state == WState.MOVE) rate() else 1f)
        when (m.state) {
            WState.AMBIENT -> {
                monsterAmbient(dt)
                val front = abs(rel) < 1.2f
                if (mode == MODE_HUNT && h.state != HState.FAINT && cur.calmT <= 0f && !inCamp(h.x, h.z)) {
                    if (dist < 9f || dist < 24f && front) notice()
                    // Another monster fighting the hunter close by draws it in
                    else if (dist < 40f && beasts.any { o -> o !== cur && o.mon.noticed && o.mon.state != WState.DEAD && o.mon.state != WState.LIMP &&
                                o.mon.state != WState.SLEEP && Atlas.dist(o.mon.x, o.mon.z, m.x, m.z) < 35f }) notice()
                }
            }
            WState.ROAR -> {
                if (m.t < 0.6f) turnToward(toH, 70f, dt)
                m.walkAmt *= 1f - min(1f, dt * 5f)
                if (m.t > 0.75f && m.hitMask and 1 == 0) {
                    m.hitMask = m.hitMask or 1
                    event(E_ROAR, m.x, 4f, m.z)
                    shake = max(shake, 0.6f)
                    // Too close and you can only cover your ears (unless you rolled through it)
                    if (dist < 16f && !invulnerable && h.state != HState.FAINT && h.state != HState.KNOCK && buff(Economy.B_EARS) <= 0f &&
                        !(h.state == HState.GUARD && Arms.of(weapon.type)?.guard?.let { it > 0f } == true)) {
                        h.state = HState.EARS; h.t = 0f; h.stunLen = 1.2f
                    } else if (h.state == HState.ROLL && dist < 16f) dodged(h)
                    repeat(30) { val a = rnd.nextFloat() * 6.283f; sparks.add(Spark(m.x + sin(a) * 3f, 0.2f, m.z + cos(a) * 3f, sin(a) * 6f, 0.4f, cos(a) * 6f, 0.9f, P_DUST)) }
                }
                if (m.t > 2.8f) toIdle(0.6f)
            }
            WState.IDLE -> {
                if (h.state == HState.FAINT) { m.walkAmt *= 1f - min(1f, dt * 3f); return }
                // Weak and hurt: limps away to its nest to sleep
                if (m.hp < m.maxHp * 0.18f && m.limp == 0f) {
                    m.limp = 1f; m.state = WState.LIMP; m.t = 0f
                    note("${species.display} is limping...", 0xFFD8C8A8.toInt())
                    return
                }
                m.cooldown -= dt * rate()
                if (m.sniffT > 0f) {
                    // Blind, it lifts its head and sniffs for you: an opening
                    m.sniffT -= dt
                    m.walkAmt += (0f - m.walkAmt) * min(1f, dt * 4f)
                    return
                }
                // Out of its reach (far off, in the camp, or where it can't follow) too long: it gives up
                val b = cur
                val reachable = Atlas.room(h.x, h.z, 0f, true) > -1.5f && !inCamp(h.x, h.z)
                if (dist > 45f || !reachable) b.lostT += dt else b.lostT = max(0f, b.lostT - dt * 2f)
                if (b.lostT > (if (dist > 90f) 3f else 12f)) { loseTrack(dist < 120f); return }
                if (dist > 18f && !clearWay(b, m.x, m.z, h.x, h.z)) {
                    // Can't come straight at you: round by the way through the passes
                    steer(b, h.x, h.z, hunterArea, dt)
                    turnToward(atan2(b.steerX - m.x, b.steerZ - m.z), 55f, dt)
                    walk(4.6f, dt)
                    return
                }
                turnToward(toH, 55f, dt)
                if (dist > 22f) walk(4.6f, dt)
                else if (dist > 10f && abs(rel) < 1f) walk(2.6f, dt)
                else m.walkAmt += (0f - m.walkAmt) * min(1f, dt * 4f)
                if (m.cooldown <= 0f && reachable) species.chooseMove(this, dist, rel)
            }
            WState.MOVE -> updateMove(dt, dist, toH)
            WState.FLINCH -> { m.walkAmt *= 0.9f; if (m.t > 1.1f) toIdle(0.5f) }
            WState.TOPPLE -> {
                m.y = max(0f, m.y - dt * 9f)
                if (m.t > 0.4f && m.t - dt <= 0.4f) { shake = max(shake, 0.5f); footstep() }
                if (m.t > m.downLen + 1.1f) toIdle(0.6f)
            }
            WState.DAZED -> {
                if (rnd.nextFloat() < dt * 6f) { rig.at(WyvernRig.HEAD, 0f, 0.8f, 0.5f, tmp3); sparks.add(Spark(tmp3[0], tmp3[1], tmp3[2], (rnd.nextFloat() - 0.5f), 0.5f, (rnd.nextFloat() - 0.5f), 1f, P_STAR)) }
                if (m.t > m.downLen + 0.9f) toIdle(0.6f)
            }
            WState.LIMP -> {
                val b = cur
                val nest = Atlas.nest(species.id)
                val nx = nest[0] - m.x; val nz = nest[1] - m.z
                val nd = sqrt(nx * nx + nz * nz)
                if (nd < 2.5f) {
                    m.state = WState.SLEEP; m.t = 0f; m.nestHeal = m.maxHp * 0.06f
                    note("${species.display} has fallen asleep ${Atlas.nestWords(species.id)}", 0xFFB8D8FF.toInt())
                    return
                }
                steer(b, nest[0], nest[1], Atlas.areaAt(nest[0], nest[1]).coerceAtLeast(0), dt)
                turnToward(atan2(b.steerX - m.x, b.steerZ - m.z), 50f, dt)
                // (quicker when you're far behind, so the chase across the land doesn't drag)
                walk(if (dist > 40f) 3.4f else 2.2f, dt)
                // Struck while limping: sometimes it turns and fights
                if (m.hurtFlash > 0.95f && rnd.nextFloat() < 0.25f) { m.limp = 0.5f; toIdle(0.4f); m.enraged = true; m.rageT = 30f }
            }
            WState.SLEEP -> {
                m.walkAmt *= 0.9f
                if (m.nestHeal > 0f) { val a = min(m.nestHeal, 18f * dt); m.nestHeal -= a; m.hp = min(m.maxHp, m.hp + a) }
                if (cur.near && rnd.nextFloat() < dt * 0.9f) { rig.at(WyvernRig.HEAD, 0f, 1f, 0.8f, tmp3); sparks.add(Spark(tmp3[0], tmp3[1], tmp3[2], 0.2f, 0.6f, 0f, 2.2f, P_ZZZ)) }
            }
            WState.DEAD -> { m.walkAmt = 0f; m.y = max(0f, m.y - dt * 9f) }
        }
    }

    /** Between blows: a pause (longer when calm), now and then spent sniffing the air. */
    internal fun toIdle(cool: Float = -1f) {
        val m = mon
        m.state = WState.IDLE; m.t = 0f; m.move = -1; m.y = 0f
        m.cooldown = if (cool >= 0f) cool else (if (m.enraged) 0.6f else 1.0f) + rnd.nextFloat() * (if (m.enraged) 0.7f else 1.2f)
        m.sniffT = 0f
        if (cool < 0f && !m.enraged && rnd.nextFloat() < 0.3f) { m.sniffT = 1.5f; m.cooldown += 0.6f }
    }

    /** Starts move [mv]; the species sets up the rest (its target, which side, a sound) and may change it. */
    internal fun startMove(mv: Int) {
        val m = mon
        m.state = WState.MOVE; m.move = mv; m.t = 0f; m.hitMask = 0; m.shots = 0; m.trip = false
        m.fromX = m.x; m.fromZ = m.z
        m.lastMove = mv
        val h = hunter
        m.tx = h.x; m.tz = h.z; m.ty = 0f
        m.tick = 0f
        species.onStartMove(this, mv)
    }

    /** Picks one of [w]'s moves by weight (not the same one twice running, unless it's a turn: [turn]). */
    internal fun pickMove(w: FloatArray, turn: Int, fallback: Int) {
        val m = mon
        if (m.lastMove >= 0 && m.lastMove < w.size && m.lastMove != turn) w[m.lastMove] *= 0.25f
        val total = w.sum()
        if (total <= 0f) { toIdle(0.5f); return }
        var r = rnd.nextFloat() * total
        for (i in w.indices) { if (r < w[i]) { startMove(i); return }; r -= w[i] }
        startMove(fallback)
    }

    /** Something spat or thrown. */
    internal fun shoot(sh: Shot) { sh.owner = cur; shots.add(sh) }
    /** Ground left burning or frozen by the monster being worked on. */
    internal fun patch(pa: Patch) { pa.owner = cur; patches.add(pa) }

    /**
     * Something a charging monster is about to run into, within [reach] of its front: a column, a tree, a rock (its
     * x, z, radius, height, kind), or the cliff or castle wall at the edge of the land (kind -1, at the point it hits);
     * null when the way is clear.
     */
    internal fun obstacleAhead(reach: Float): FloatArray? {
        val m = mon
        if (m.y > 2f) return null
        for (o in Atlas.OBSTACLES) {
            val tx = o[0] - m.x; val tz = o[1] - m.z
            if (tx * tx + tz * tz < (o[2] + reach) * (o[2] + reach) && abs(wrapAngle(atan2(tx, tz) - m.yaw)) < 0.8f) return o
        }
        val fx = m.x + sin(m.yaw) * (reach + 0.8f); val fz = m.z + cos(m.yaw) * (reach + 0.8f)
        if (Atlas.room(fx, fz, 0f, true) < -0.6f && Atlas.room(m.x, m.z, 0f, true) > -0.5f) return floatArrayOf(fx, fz, 1f, 8f, -1f)
        return null
    }

    /** What [o] (from [obstacleAhead]) is called: "a column", "a tree", "the cliff"... */
    internal fun obstacleName(o: FloatArray): String = when (o[4].toInt()) {
        Atlas.OB_COLUMN -> "a column"
        Atlas.OB_TREE, Atlas.OB_OAK -> "a tree"
        Atlas.OB_DEAD_TREE -> "a dead tree"
        Atlas.OB_STONE -> "a standing stone"
        Atlas.OB_SPIRE -> "a spire of ice"
        Atlas.OB_BASALT -> "a column of rock"
        Atlas.OB_TOWER -> "a tower of rock"
        else -> if (Atlas.areaAt(o[0], o[1]) == Atlas.COURTYARD || Atlas.dist(o[0], o[1], 0f, 0f) < 50f) "the castle wall" else "the cliff"
    }

    /** A few sparks (of [kind]) crawling on the surface of a sphere (one of its hit spheres, so they follow the body). */
    internal fun crawl(x: Float, y: Float, z: Float, r: Float, n: Int, kind: Int) {
        repeat(n) {
            val a = rnd.nextFloat() * 6.283f; val e = (rnd.nextFloat() - 0.5f) * 3.1f
            val px = x + cos(e) * sin(a) * r; val py = y + sin(e) * r; val pz = z + cos(e) * cos(a) * r
            sparks.add(Spark(px, py, pz, (rnd.nextFloat() - 0.5f) * 2.5f, (rnd.nextFloat() - 0.5f) * 2.5f, (rnd.nextFloat() - 0.5f) * 2.5f, 0.18f + rnd.nextFloat() * 0.15f, kind))
        }
    }

    internal fun zapAt(x: Float, y: Float, z: Float, r: Float, n: Int) = crawl(x, y, z, r, n, P_ZAP)

    /** A blow from the parts in [mask] (one bit per part), landing once per move ([bit]). */
    internal fun bodyHit(mask: Int, dmg: Float, heavy: Boolean, bit: Int, status: Int = Hunter.ST_NONE): Boolean {
        val m = mon
        if (m.hitMask and bit != 0) return false
        val h = hunter
        for (i in 0 until hsCount) {
            if ((1 shl hsP[i]) and mask == 0) continue
            val dx = h.x - hsX[i]; val dz = h.z - hsZ[i]
            val rr = hsR[i] + Hunter.RADIUS + 0.1f
            if (dx * dx + dz * dz > rr * rr) continue
            if (hsY[i] - hsR[i] > 2.0f || hsY[i] + hsR[i] < 0f) continue
            m.hitMask = m.hitMask or bit
            hurtHunter(dmg, m.x, m.z, heavy, status)
            return true
        }
        return false
    }

    /** Where the middle of its body is, on the ground (a discharge spreads from here). */
    internal fun bodyCentre() { rig.at(WyvernRig.PELVIS, 0f, 0f, 1.4f, tmp3) }

    /** Lands from a jump: a thump of dust, and a blow to anyone under it. */
    internal fun landHit(radius: Float, dmg: Float, ahead: Float) {
        val m = mon; val h = hunter
        footstep(); event(E_LAND, m.x, 0f, m.z); shake = max(shake, 0.5f)
        val fx = m.x + sin(m.yaw) * ahead; val fz = m.z + cos(m.yaw) * ahead
        val hx = h.x - fx; val hz = h.z - fz
        if (hx * hx + hz * hz < radius * radius) hurtHunter(dmg, fx, fz, true)
        repeat(34) { val a = rnd.nextFloat() * 6.283f; sparks.add(Spark(fx + sin(a) * 2f, 0.1f, fz + cos(a) * 2f, sin(a) * 5.5f, 0.8f, cos(a) * 5.5f, 1.1f, P_DUST)) }
    }

    /** A blast of something (fire, frost) spreading from a point: hurts within [radius]. */
    internal fun blast(x: Float, z: Float, radius: Float, dmg: Float, heavy: Boolean, status: Int, bit: Int): Boolean {
        val m = mon
        if (bit != 0 && m.hitMask and bit != 0) return false
        if (bit != 0) m.hitMask = m.hitMask or bit
        val dx = hunter.x - x; val dz = hunter.z - z
        return dx * dx + dz * dz < radius * radius && hurtHunter(dmg, x, z, heavy, status)
    }

    private fun updateMove(dt: Float, dist: Float, toH: Float) {
        val m = mon
        species.updateMove(this, dt, dist, toH)
        if (m.state == WState.MOVE && m.move >= 0 && m.t >= species.moveLen[m.move]) { m.y = 0f; toIdle() }
    }

    /** Dust thrown up round its feet (a hop, a flap of its wings). */
    internal fun dust(stagger: Float) {
        val m = mon
        repeat(30) { val a = rnd.nextFloat() * 6.283f; sparks.add(Spark(m.x + sin(a) * 2f, 0.15f, m.z + cos(a) * 2f, sin(a) * 8f, 0.5f, cos(a) * 8f, 1f, P_DUST)) }
    }

    // ------------------------------------------------------------------ what it spits and throws

    private fun updateStorm(dt: Float) {
        updateShots(dt)
        use(focus())
    }

    private fun updateShots(dt: Float) {
        val h = hunter
        val it = shots.iterator()
        while (it.hasNext()) {
            val o = it.next()
            o.t += dt
            o.x += o.vx * dt; o.z += o.vz * dt
            val flying = o.kind == Shot.FIRE || o.kind == Shot.MUD
            if (flying) { o.vy -= (if (o.kind == Shot.MUD) 14f else 3f) * dt; o.y += o.vy * dt }
            val trail = when (o.kind) { Shot.ORB -> P_ZAP; Shot.FIRE -> P_FLAME; Shot.ICE -> P_MIST; else -> P_DUST }
            if (rnd.nextFloat() < dt * 50f) sparks.add(Spark(o.x, o.y, o.z, (rnd.nextFloat() - 0.5f) * 3f, (rnd.nextFloat() - 0.3f) * 2.5f, (rnd.nextFloat() - 0.5f) * 3f, 0.25f, trail))
            val dx = h.x - o.x; val dz = h.z - o.z
            var gone = o.t > o.life || Atlas.room(o.x, o.z, -1f) < 0f
            for (tr in Atlas.OBSTACLES) {
                if (abs(tr[0] - o.x) > tr[2] + 0.5f || abs(tr[1] - o.z) > tr[2] + 0.5f) continue
                val cx = o.x - tr[0]; val cz = o.z - tr[1]
                if (cx * cx + cz * cz < (tr[2] + 0.4f) * (tr[2] + 0.4f) && o.y < tr[3]) gone = true
            }
            o.owner?.let { use(it) }
            val landed = flying && o.y <= 0.35f
            val status = when (o.kind) { Shot.ORB -> Hunter.ST_SHOCK; Shot.FIRE -> Hunter.ST_BURN; Shot.ICE -> Hunter.ST_FROST; else -> Hunter.ST_NONE }
            var hit = false
            val near = dx * dx + dz * dz < o.radius * o.radius && abs(o.y - 1f) < 1.6f
            if (!gone && near) hit = hurtHunter(o.dmg, o.x, o.z, o.kind == Shot.MUD, status)
            if (landed && !hit) {
                // Bursts where it lands: catches you if you're close
                val r = if (o.kind == Shot.MUD) 2.4f else 2.0f
                if (dx * dx + dz * dz < r * r) hit = hurtHunter(o.dmg * 0.7f, o.x, o.z, false, status)
                if (o.kind == Shot.FIRE) patches.add(Patch(Shot.FIRE, o.x, o.z, 1.6f, 3.5f).also { it.owner = o.owner })
            }
            if (hit || gone || landed) {
                it.remove()
                if (hit || landed) { event(if (o.kind == Shot.ORB) E_BOOM else E_BURST, o.x, o.y, o.z); shake = max(shake, 0.3f) }
                val kind = when (o.kind) { Shot.ORB -> P_ZAP; Shot.FIRE -> P_FLAME; Shot.ICE -> P_MIST; else -> P_DUST }
                repeat(if (hit || landed) 40 else 18) {
                    val a = rnd.nextFloat() * 6.283f; val sp = 1f + rnd.nextFloat() * 5f
                    sparks.add(Spark(o.x, max(0.2f, o.y), o.z, sin(a) * sp, (rnd.nextFloat() - 0.2f) * 4f, cos(a) * sp, 0.3f + rnd.nextFloat() * 0.3f, kind))
                }
            }
        }
        val pit = patches.iterator()
        while (pit.hasNext()) {
            val pa = pit.next()
            pa.t += dt; pa.tick -= dt
            if (rnd.nextFloat() < dt * 22f * (1f - pa.t / pa.life)) {
                val a = rnd.nextFloat() * 6.283f; val r = rnd.nextFloat() * pa.r
                sparks.add(Spark(pa.x + sin(a) * r, 0.1f, pa.z + cos(a) * r, 0f, 1f + rnd.nextFloat(), 0f, 0.5f, if (pa.kind == Shot.FIRE) P_FLAME else P_MIST))
            }
            val hx = h.x - pa.x; val hz = h.z - pa.z
            if (pa.tick <= 0f && hx * hx + hz * hz < pa.r * pa.r && !invulnerable && h.state != HState.FAINT && result == RESULT_NONE) {
                pa.tick = 0.6f
                h.hp -= if (pa.kind == Shot.FIRE) 2f else 1.5f; h.red = max(h.red, h.hp); h.hurtFlash = 0.5f; h.sinceHit = 0f
                if (pa.kind == Shot.FIRE) h.burnT = max(h.burnT, 2f) else h.frostT = max(h.frostT, 4f)
                if (h.hp <= 0f) faint()
            }
            if (pa.t > pa.life) pit.remove()
        }
    }

    // ------------------------------------------------------------------ pose and hit spheres

    private fun poseAndRig(dt: Float) {
        val m = mon
        val h = hunter
        targetPose(dt)
        val snappy = m.state == WState.MOVE || m.state == WState.FLINCH || m.state == WState.TOPPLE
        pose.blendToward(want, 1f - exp(-dt * (if (snappy) 13f else 6f)))
        val dx = h.x - m.x; val dz = h.z - m.z
        val rel = wrapAngle(atan2(dx, dz) - m.yaw) / M4.DEG
        val d = sqrt(dx * dx + dz * dz)
        val lookPitch = (atan2(3.6f - 1.4f, max(2f, d)) / M4.DEG) * 0.8f
        rig.evaluate(m.x, m.y, m.z, m.yaw, pose, m.walkPhase, m.walkAmt, time, dt, m.turnRate, rel, lookPitch, m.limp, m.tailCut)
        buildSpheres()
    }

    /** A hit sphere on bone [frame] at local (x, y, z), radius [r] (in the skeleton's units), belonging to [part]. */
    internal fun sphere(frame: Int, x: Float, y: Float, z: Float, r: Float, part: Int) {
        if (hsCount >= hsX.size) return
        rig.at(frame, x, y, z, tmp3)
        hsX[hsCount] = tmp3[0]; hsY[hsCount] = tmp3[1]; hsZ[hsCount] = tmp3[2]; hsR[hsCount] = r * rig.spec.scale; hsP[hsCount] = part
        hsCount++
    }

    private fun buildSpheres() {
        hsCount = 0
        species.buildSpheres(this)
    }

    /** What Vorrun's body is doing right now: the pose its skeleton moves toward. */
    private fun targetPose(dt: Float) {
        val m = mon
        val q = want
        q.reset()
        val time = time
        val breathe = sin(time * 1.15f)
        // At rest: hunched, the head carried low and forward, the neck swaying a little as it "looks" (it's blind)
        q.chestPitch = breathe * 1.5f
        q.wingOpen = 0.04f + 0.02f * breathe
        q.jaw = if (m.enraged) 0.12f + 0.06f * sin(time * 3f) else if (m.tired) 0.28f else 0.03f + 0.03f * max(0f, sin(time * 0.7f))
        q.neckPitch = 4f * m.walkAmt
        q.neckYaw = sin(time * 0.55f) * 7f
        q.headPitch = 6f + sin(time * 0.9f) * 3f
        val t = m.t
        when (m.state) {
            WState.AMBIENT -> {
                if (m.sniff > 0f) sniffPose(q, ease(min(m.sniff, 3f - m.sniff) / 0.6f))
                q.look *= 0.3f
            }
            WState.ROAR -> {
                // Rears up, the neck straining up and out, and shrieks
                val up = ease(t / 0.65f); val roar = ease((t - 0.65f) / 0.2f) * (1f - ease((t - 2.1f) / 0.6f))
                q.bodyPitch = -12f * up * (1f - roar * 0.5f); q.neckPitch = -34f * up * (1f - roar) - 10f * roar; q.headPitch = -24f * up * (1f - roar) - 30f * roar
                q.stretch = 0.25f * roar
                q.jaw = 0.25f * up + 0.75f * roar; q.wingOpen = 0.3f * roar + 0.05f * up; q.wingFwd = 0.15f * up + 0.25f * roar
                q.shake = 5f * roar; q.crouch = 0.15f * up + 0.25f * roar; q.tailPitch = 10f * roar
            }
            WState.IDLE -> if (m.sniffT > 0f) sniffPose(q, ease(min(1.5f - m.sniffT, m.sniffT) / 0.35f))
            WState.MOVE -> movePose(q, t)
            WState.FLINCH -> {
                val k = ease(t / 0.12f) * (1f - ease((t - 0.3f) / 0.75f))
                q.neckPitch = -35f * k; q.headPitch = -30f * k; q.crouch = 0.25f * k; q.jaw = 0.7f * k; q.bodyPitch = -6f * k
                q.wingOpen = 0.25f * k; q.tailPitch = 12f * k; q.look = 1f - k; q.shake = 2f * k
            }
            WState.TOPPLE -> {
                val down = ease(t / 0.45f) * (1f - ease((t - m.downLen) / 1.1f))
                q.bodyRoll = 80f * down; q.crouch = 1.45f * down; q.neckPitch = 22f * down; q.jaw = 0.4f * down + 0.2f * down * sin(time * 6f)
                q.legL = sin(time * 7f) * 30f * down; q.legR = sin(time * 7f + 2f) * 30f * down; q.kneeL = 25f * down; q.kneeR = 25f * down
                q.wingOpen = 0.35f * down; q.wingFlap = sin(time * 5f) * 12f * down; q.look = 1f - down; q.tailPitch = -8f * down
            }
            WState.DAZED -> {
                val down = ease(t / 0.35f) * (1f - ease((t - m.downLen) / 0.9f))
                q.crouch = 1.2f * down; q.bodyPitch = 12f * down; q.neckPitch = 50f * down; q.headPitch = 18f * down; q.jaw = 0.3f * down
                q.wingOpen = 0.45f * down; q.wingFlap = -18f * down; q.shake = 1.2f * down; q.look = 1f - down; q.tailPitch = -6f * down
                q.kneeL = 40f * down; q.kneeR = 40f * down
            }
            WState.LIMP -> { q.neckPitch = 18f; q.headPitch = 10f; q.tailPitch = -8f; q.jaw = 0.18f + 0.06f * sin(time * 4f); q.look = 0.3f }
            WState.SLEEP -> {
                val k = ease(t / 1.5f)
                q.crouch = 1.5f * k; q.bodyPitch = 5f * k; q.neckPitch = 55f * k; q.neckYaw = 75f * k; q.headPitch = 20f * k
                q.tailYaw = 110f * k; q.wingOpen = 0.08f; q.look = 1f - k; q.kneeL = 50f * k; q.kneeR = 50f * k
                q.chestPitch = sin(time * 0.8f) * 2f; q.jaw = 0f
            }
            WState.DEAD -> {
                val k = ease(t / 1.6f)
                q.bodyRoll = 84f * k; q.crouch = 1.5f * k; q.neckPitch = 30f * k; q.jaw = 0.55f * k; q.look = 0f
                q.wingOpen = 0.4f * k; q.tailPitch = -10f * k; q.legL = 18f * k; q.kneeL = 30f * k; q.kneeR = 15f * k
                if (t < 1.4f) q.shake = 2f * (1f - k)
            }
        }
        if (m.tired && m.state == WState.IDLE) { q.neckPitch += 14f; q.headPitch += 6f; q.tailPitch -= 6f }
        species.restPose(this, q)
    }

    /** Head up, nose twitching: sniffing the air for the hunter (it has no eyes). */
    private fun sniffPose(q: WPose, k: Float) {
        q.neckPitch = -30f * k + q.neckPitch * (1f - k); q.headPitch = -22f * k + sin(time * 15f) * 4f * k + q.headPitch * (1f - k)
        q.neckYaw = q.neckYaw * (1f - k) + sin(time * 1.7f) * 22f * k
        q.stretch = 0.15f * k; q.jaw = max(q.jaw, 0.12f * k); q.look = 1f - k
    }

    private fun movePose(q: WPose, t: Float) = species.movePose(this, q, t)

    // ------------------------------------------------------------------ the courtyard

    private val keep = FloatArray(2)

    private fun collide() {
        val h = hunter
        // The hunter can't stand inside a monster (unless it's in the air)
        for (b in beasts) {
            if (!b.near) continue
            for (i in 0 until b.hsCount) {
                if (b.hsP[i] != Monster.BODY && b.hsP[i] != Monster.LEGS) continue
                if (b.hsY[i] - b.hsR[i] > 1.8f) continue
                val dx = h.x - b.hsX[i]; val dz = h.z - b.hsZ[i]
                val d = sqrt(dx * dx + dz * dz); val mn = b.hsR[i] * 0.85f + Hunter.RADIUS
                if (d < mn && d > 0.001f) { h.x = b.hsX[i] + dx / d * mn; h.z = b.hsZ[i] + dz / d * mn }
            }
        }
        for (c in critters.list) {
            if (c.state == Critter.DEAD) continue
            val dx = h.x - c.x; val dz = h.z - c.z
            val mn = c.kind.radius + Hunter.RADIUS
            if (abs(dx) > mn || abs(dz) > mn) continue
            val d = sqrt(dx * dx + dz * dz)
            if (d < mn && d > 0.001f) { h.x = c.x + dx / d * mn; h.z = c.z + dz / d * mn }
        }
        // Columns, trees and rocks; the braziers and the camp's things; the edge of the land (cliffs, the castle walls)
        for (o in Atlas.OBSTACLES) {
            if (abs(o[0] - h.x) > o[2] + 2f || abs(o[1] - h.z) > o[2] + 2f) continue
            push(h, o[0], o[1], o[2] + Hunter.RADIUS, true)
        }
        if (Atlas.dist(h.x, h.z, 0f, 0f) < 50f) {
            for (br in Land.BRAZIERS) push(h, br[0], br[1], 0.7f + Hunter.RADIUS, true)
            for (pr in Land.PROPS) push(h, pr[0], pr[1], pr[2] + Hunter.RADIUS, true)
        }
        keep[0] = h.x; keep[1] = h.z
        if (Atlas.keepIn(keep, Hunter.RADIUS, false)) { h.x = keep[0]; h.z = keep[1] }
        if (mode == MODE_TRAIN) {
            val dx = h.x - Land.YARD[0]; val dz = h.z - Land.YARD[1]; val d = sqrt(dx * dx + dz * dz)
            if (d > 5.0f) { h.x = Land.YARD[0] + dx / d * 5.0f; h.z = Land.YARD[1] + dz / d * 5.0f }
            push(h, Land.YARD[0], Land.YARD[1], 0.62f + Hunter.RADIUS, true)
        }
        for ((k, b) in beasts.withIndex()) {
            use(b)
            val m = mon
            if (m.state == WState.DEAD) continue
            if (m.y < 4f) for (o in Atlas.OBSTACLES) {
                val r = o[2] + b.bulk * 0.85f
                if (abs(o[0] - m.x) > r || abs(o[1] - m.z) > r) continue
                val ox = m.x - o[0]; val oz = m.z - o[1]
                if (ox * ox + oz * oz >= r * r) continue
                push(null, o[0], o[1], r, false)
                // ...and slips round it rather than pressing on into it head first
                if (m.state == WState.AMBIENT || m.state == WState.LIMP || m.state == WState.IDLE) {
                    val l = sqrt(ox * ox + oz * oz).coerceAtLeast(0.01f)
                    val tx = oz / l; val tz = -ox / l
                    val sgn = if (tx * sin(m.yaw) + tz * cos(m.yaw) >= 0f) 1f else -1f
                    m.x += tx * sgn * 0.04f; m.z += tz * sgn * 0.04f
                }
            }
            // The camp is safe: no monster comes into it
            push(null, Land.CAMP[0], Land.CAMP[1], 12f, false)
            // Monsters shoulder each other aside
            for (j in k + 1 until beasts.size) {
                val o = beasts[j].mon
                if (o.state == WState.DEAD) continue
                val dx = m.x - o.x; val dz = m.z - o.z; val dd = sqrt(dx * dx + dz * dz)
                val mn = (b.bulk + beasts[j].bulk) * 0.9f
                if (dd < mn + 0.6f && m.state == WState.AMBIENT && o.state == WState.AMBIENT) {
                    // Too close to get by: one gives way (never the quest's monster; else the smaller)
                    val ob = beasts[j]
                    val yielder = if (b.target) ob else if (ob.target) b else if (b.bulk <= ob.bulk) b else ob
                    yielder.bumped = true
                }
                if (dd < mn && dd > 0.001f) {
                    val e = (mn - dd) * 0.5f
                    m.x += dx / dd * e; m.z += dz / dd * e; o.x -= dx / dd * e; o.z -= dz / dd * e
                    // Meeting head on (in a pass, say): each keeps to its right and they get by each other
                    for (q in arrayOf(m, o)) if (q.state == WState.AMBIENT || q.state == WState.LIMP) {
                        q.x -= cos(q.yaw) * 0.05f; q.z += sin(q.yaw) * 0.05f
                    }

                }
            }
            keep[0] = m.x; keep[1] = m.z
            if (Atlas.keepIn(keep, b.bulk, true)) { m.x = keep[0]; m.z = keep[1] }
        }
        use(focus())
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
                P_SNOW -> { s.vx = 0.4f + sin(s.life * 2f + s.z) * 0.5f; if (s.y < 0.05f) { s.y = 0.05f; s.vy = 0f; s.vx = 0f } }
            }
        }
        // Embers and ash drifting through the dusk, the braziers' and the campfire's flames
        if (sparks.size < 800) {
            val cx0 = if (mode == MODE_TITLE) camX * 0.5f else hunter.x
            val cz0 = if (mode == MODE_TITLE) camZ * 0.5f else hunter.z
            // Each part of the land has its own air: embers and ash near the burning city, leaves in the wood, mist
            // over the fen, snow in the hollow, sparks and ash on the volcano
            val area = if (mode == MODE_TITLE) Atlas.COURTYARD else hunterArea
            val rateK = when (area) { Atlas.FOREST -> 10f; Atlas.MARSH -> 8f; Atlas.FROST -> 30f; Atlas.PEAK -> 22f; Atlas.HIGHLANDS -> 6f; else -> 14f }
            if (rnd.nextFloat() < dt * rateK) {
                val a = rnd.nextFloat() * 6.283f; val r = rnd.nextFloat() * 30f
                val cx = cx0 + sin(a) * r; val cz = cz0 + cos(a) * r
                when (area) {
                    Atlas.FOREST -> sparks.add(Spark(cx, 4f + rnd.nextFloat() * 8f, cz, 0f, -0.9f, 0f, 9f + rnd.nextFloat() * 4f, P_LEAF))
                    Atlas.MARSH -> sparks.add(Spark(cx, 0.2f + rnd.nextFloat() * 0.8f, cz, 0.3f, 0.05f, 0.1f, 4f + rnd.nextFloat() * 3f, P_MIST))
                    Atlas.FROST -> sparks.add(Spark(cx, 6f + rnd.nextFloat() * 8f, cz, 0.4f, -1.1f - rnd.nextFloat() * 0.5f, 0.15f, 10f + rnd.nextFloat() * 4f, P_SNOW))
                    Atlas.HIGHLANDS -> sparks.add(Spark(cx, 0.5f + rnd.nextFloat() * 3f, cz, 2.2f + rnd.nextFloat(), 0.1f, 0.6f, 5f + rnd.nextFloat() * 3f, P_LEAF))
                    else -> {
                        if (rnd.nextFloat() < (if (area == Atlas.PEAK) 0.6f else 0.4f)) sparks.add(Spark(cx, 0.3f + rnd.nextFloat() * 3f, cz, 0.6f + rnd.nextFloat() * 0.6f, 0.3f + rnd.nextFloat() * 0.5f, (rnd.nextFloat() - 0.5f) * 0.4f, 4f + rnd.nextFloat() * 3f, P_EMBER))
                        else sparks.add(Spark(cx, 3f + rnd.nextFloat() * 6f, cz, 0.5f, -0.25f, 0.2f, 6f + rnd.nextFloat() * 4f, P_ASH))
                    }
                }
            }
            if (Atlas.dist(cx0, cz0, 0f, 0f) < 90f) for (b in Land.BRAZIERS) if (rnd.nextFloat() < dt * 6f) sparks.add(Spark(b[0] + (rnd.nextFloat() - 0.5f) * 0.5f, 1.75f, b[1] + (rnd.nextFloat() - 0.5f) * 0.5f, (rnd.nextFloat() - 0.5f) * 0.3f, 1.2f + rnd.nextFloat(), (rnd.nextFloat() - 0.5f) * 0.3f, 0.7f, P_FLAME))
            if (rnd.nextFloat() < dt * 9f) sparks.add(Spark(Land.CAMP[0] + 3f + (rnd.nextFloat() - 0.5f) * 0.5f, 0.3f, Land.CAMP[1] + 1.5f + (rnd.nextFloat() - 0.5f) * 0.5f, (rnd.nextFloat() - 0.5f) * 0.3f, 1.3f + rnd.nextFloat(), (rnd.nextFloat() - 0.5f) * 0.3f, 0.8f, P_FLAME))
            // The forge's coals, and smoke from its chimney
            if (rnd.nextFloat() < dt * 7f) sparks.add(Spark(Land.FORGE[0] + (rnd.nextFloat() - 0.5f) * 0.7f, 1.0f, Land.FORGE[1] + 0.35f + (rnd.nextFloat() - 0.5f) * 0.4f, (rnd.nextFloat() - 0.5f) * 0.2f, 0.9f + rnd.nextFloat() * 0.6f, (rnd.nextFloat() - 0.5f) * 0.2f, 0.6f, P_FLAME))
            if (rnd.nextFloat() < dt * 2.5f) sparks.add(Spark(Land.FORGE[0] + (rnd.nextFloat() - 0.5f) * 0.3f, 3.6f, Land.FORGE[1] - 0.3f, 0.25f, 0.7f, 0.1f, 3.5f, P_SMOKE))
        }
    }

    private fun updateCamera(dt: Float) {
        val h = hunter; val m = mon
        val title = mode == MODE_TITLE
        if (!title) {
            val drag = input.takeDrag()
            if (locked) {
                val want = atan2(lockX - h.x, lockZ - h.z)
                camYaw += wrapAngle(want - camYaw) * min(1f, dt * 5f)
            } else camYaw = wrapAngle(camYaw + drag)
        }
        val fx = sin(camYaw); val fz = cos(camYaw)
        // A little further back near the monster you're facing, so it fits on screen
        val near = if (!title && m.state != WState.DEAD) {
            val dx = m.x - h.x; val dz = m.z - h.z
            (1f - (sqrt(dx * dx + dz * dz) - 8f) / 24f).coerceIn(0f, 1f)
        } else 0f
        val dist = if (title) 40f else 7.6f + 2.8f * near
        var height = if (title) 16f else 3.0f + 1.4f * near + (if (m.y > 2f && locked) 1.6f else 0f) + (if (hunter.state == HState.SWING && hunter.swing == Hunter.HELM) 1.2f else 0f)
        val cx0 = if (title) 0f else h.x
        val cz0 = if (title) 2f else h.z
        var tx = cx0 - fx * dist; var tz = cz0 - fz * dist
        // Never back into the walls, a column, a tower or a statue: the camera comes in closer behind the hunter
        // (where whatever is in the way begins), rises a little and looks down a little more
        var squeeze = 0f
        if (!title) {
            // How far back the line from the hunter stays over open land (not into a cliff or the castle walls)
            var d = dist
            run {
                var t = 0.5f
                while (t <= dist) {
                    if (Atlas.cameraRoom(cx0 - fx * t, cz0 - fz * t) < 0f) { d = t - 0.5f; break }
                    t += 0.5f
                }
            }
            for (c in World.CAMERA_BLOCKS) {
                if (abs(c[0] - cx0) > dist + c[2] || abs(c[1] - cz0) > dist + c[2]) continue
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
            run {
                var back = d
                while (back > 0.3f && Atlas.cameraRoom(cx0 - fx * back, cz0 - fz * back) < 0f) back -= 0.25f
                tx = cx0 - fx * back; tz = cz0 - fz * back
            }
            for (c in World.CAMERA_BLOCKS) {
                if (abs(c[0] - tx) > c[2] || abs(c[1] - tz) > c[2]) continue
                var bx = tx - c[0]; var bz = tz - c[1]; var bd = sqrt(bx * bx + bz * bz)
                if (bd < 0.01f) { bx = fz; bz = -fx; bd = 1f } // dead centre: step aside
                if (bd < c[2]) { tx = c[0] + bx / bd * c[2]; tz = c[1] + bz / bd * c[2] }
            }
            val back = sqrt((tx - cx0) * (tx - cx0) + (tz - cz0) * (tz - cz0))
            squeeze = (dist - back).coerceAtLeast(0f)
            height += min(1.5f, squeeze * 0.2f)
            // Never inside a monster: where the camera would be within a body, neck, tail or legs, it rises over them
            run {
                var need = 0f
                for (b in beasts) {
                    if (!b.near) continue
                    for (i in 0 until b.hsCount) {
                        if (b.hsP[i] == Monster.WING_L || b.hsP[i] == Monster.WING_R) continue
                        val ex = tx - b.hsX[i]; val ez = tz - b.hsZ[i]
                        val rr = b.hsR[i] + 0.7f
                        val dh2 = ex * ex + ez * ez
                        if (dh2 < rr * rr) need = max(need, b.hsY[i] + sqrt(rr * rr - dh2))
                    }
                }
                if (need > height) height = min(need, height + 6f)
            }
        }
        val k = if (dt <= 0f) 0f else min(1f, dt * 8f)
        camX += (tx - camX) * k; camZ += (tz - camZ) * k; camY += (height - camY) * k
        val ahead = (2.5f - squeeze * 0.25f).coerceAtLeast(0.8f) // (so the hunter stays in the picture)
        var lx = cx0 + fx * ahead; var lz = cz0 + fz * ahead; var ly = if (title) 6f else 1.7f + 0.9f * near
        if (locked && !title) { lx = h.x * 0.55f + lockX * 0.45f; lz = h.z * 0.55f + lockZ * 0.45f; ly = 1.6f + lockY * 0.3f + 0.6f * near }
        lookX += (lx - lookX) * k; lookY += (ly - lookY) * k; lookZ += (lz - lookZ) * k
        shake = max(0f, shake - dt * 1.5f)
    }

    // ------------------------------------------------------------------ for the test hunter

    /** Seconds until the monster's current blow reaches you, roughly (99 when nothing is coming). For the test hunter. */
    fun threat(): Float {
        val m = mon
        val r = rate()
        var best = 99f
        if (m.state == WState.ROAR && m.hitMask and 1 == 0) best = 0.75f - m.t
        if (m.state == WState.MOVE) {
            val t = m.t
            val hit = species.hitTime(this, t)
            if (hit >= 0f && hit > t - 0.05f) best = (hit - t) / r
            val at = species.shotTime(this)
            if (at >= 0f) best = min(best, (at - t) / r + mouthDist() / 9f)
        }
        for (o in shots) {
            val dx = hunter.x - o.x; val dz = hunter.z - o.z
            val v = sqrt(o.vx * o.vx + o.vz * o.vz).coerceAtLeast(0.1f)
            // Only if you're standing in its line
            val along = (dx * o.vx + dz * o.vz) / v
            val across = abs(dx * o.vz - dz * o.vx) / v
            if (along > 0f && across < 1.6f) best = min(best, along / v)
        }
        for (pa in patches) { val dx = hunter.x - pa.x; val dz = hunter.z - pa.z; if (dx * dx + dz * dz < (pa.r + 0.5f) * (pa.r + 0.5f)) best = min(best, 0.2f) }
        return best
    }

    fun distTo(): Float { val dx = mon.x - hunter.x; val dz = mon.z - hunter.z; return sqrt(dx * dx + dz * dz) }

    /** How far the fire has to travel: from Vorrun's mouth, less the blast's reach. */
    fun mouthDist(): Float {
        val dx = rig.mouth[0] - hunter.x; val dz = rig.mouth[2] - hunter.z
        return (sqrt(dx * dx + dz * dz) - 2f).coerceAtLeast(0f)
    }
}
