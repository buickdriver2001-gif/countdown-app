package com.wildmark.app

import com.wildmark.app.Hunt.Companion.E_BOOM
import com.wildmark.app.Hunt.Companion.E_CHARGE_UP
import com.wildmark.app.Hunt.Companion.E_DEMON
import com.wildmark.app.Hunt.Companion.E_DRAW
import com.wildmark.app.Hunt.Companion.E_GUARD
import com.wildmark.app.Hunt.Companion.E_HIT
import com.wildmark.app.Hunt.Companion.E_LAND
import com.wildmark.app.Hunt.Companion.E_LEVEL
import com.wildmark.app.Hunt.Companion.E_ROAR
import com.wildmark.app.Hunt.Companion.E_ROLL
import com.wildmark.app.Hunt.Companion.E_SHEATHE
import com.wildmark.app.Hunt.Companion.E_SWING
import com.wildmark.app.Hunt.Companion.E_WING
import com.wildmark.app.Hunt.Companion.MODE_TRAIN
import com.wildmark.app.Hunt.Companion.P_EMBER
import com.wildmark.app.Hunt.Companion.P_FLAME
import com.wildmark.app.Hunt.Companion.P_SMOKE
import com.wildmark.app.Hunt.Companion.P_SPARK
import com.wildmark.app.Hunt.Companion.P_STAR
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One move of a weapon other than the long sword (which keeps its own cuts in [Hunter.SWINGS]): how long it takes,
 * when its blows land and how hard, how far and wide they reach, the step it takes, from when the next press is
 * taken, how it looks ([anim]) and anything special it does ([flags]).
 */
class Move(
    val name: String, val len: Float,
    val hits: FloatArray, val mvs: FloatArray,
    val reach: Float, val arc: Float, val hMin: Float, val hMax: Float,
    val step: Float, val chain: Float,
    val anim: Int, val dir: Float = 1f, val flags: Int = 0, val cost: Float = 0f, val sweetY: Float = 1.6f, val note: Int = 0,
) {
    /** The same reach and timing as a long sword cut, for finding what the blow meets. */
    val sw = Swing(len, if (hits.isNotEmpty()) hits[0] else -1f, if (hits.size > 1) hits[1] else -1f, if (mvs.isNotEmpty()) mvs[0] else 0f,
        reach, arc, hMin, hMax, step, chain, 0f, 0f)
    /** When the main blow lands, as a share of the move (the animation strikes then). */
    val impact: Float = if (hits.isNotEmpty()) hits[0] / len else 0.3f
    val impactEnd: Float = if (hits.size > 1) hits[1] / len else 0.4f
    fun has(f: Int) = flags and f != 0
}

/** What a weapon type is like: its moves, how fast you move with it out, and how well it guards (0: it can't). */
class Kit(val type: Int, val moves: Array<Move>, val speed: Float, val guard: Float, val guardWalk: Float)

/** The state of the weapon in hand (gauges, shells, phials, notes, the beetle, ammunition...). */
class KitState {
    var ready = false
    // Charging (great sword, hammer, bow, cannon lance, siege fire): how long held, the level reached, which button, into what
    var charge = 0f; var level = 0; var chargeBtn = 0; var chargeNext = 0
    /** The charge level the last release was made at (how hard it hits). */
    var hitLevel = 0
    // Dual blades
    var fury = false
    // Cannon lance
    var shells = 5; var blastCd = 0f
    // Shift axe
    var sword = false; var switchG = 1f; var amp = 0f; var ampT = 0f
    // Bulwark blade
    var axe = false; var energy = 0f; var phials = 0
    // War horn: the last notes played, and the songs ready to perform
    val notes = IntArray(3); var noteN = 0
    val songs = IntArray(3); var songN = 0
    // Vault staff: in the air, the beetle
    var airV = 0f; var flying = false; var airCuts = 0; var driftX = 0f; var driftZ = 0f
    var bug = 0; var bugX = 0f; var bugY = 0f; var bugZ = 0f; var bugTX = 0f; var bugTY = 0f; var bugTZ = 0f; var bugT = 0f
    var bugPart = -1; var bugBeast: Beast? = null; var bugGot = -1
    // Bow and crossbows
    var ammo = 0; var ammoType = 0; var siege = 100f; var siegeT = 0f
    var carry = 0; var carryT = 99f
    // Lance (a block just made: a counter-thrust can follow), sidesteps, thrust counts
    var blockT = 99f; var stepX = 0f; var stepZ = 0f
    fun reset() { ready = false; charge = 0f; level = 0; fury = false; sword = false; axe = false; flying = false; bug = 0; noteN = 0; songN = 0; energy = 0f; phials = 0; airV = 0f }
}

/** A bolt, arrow or pellet in flight from the hunter's bow or crossbow. */
class Bolt(var x: Float, var y: Float, var z: Float, var vx: Float, var vy: Float, var vz: Float, var life: Float,
           val mv: Float, val kind: Int, var pierce: Int, val elem: Float, val gravity: Float) {
    val hit = HashSet<Int>()
    companion object { const val ARROW = 0; const val SHOT = 1; const val PELLET = 2; const val PIERCE = 3; const val POWER = 4; const val ELEMENT = 5; const val SIEGE = 6 }
}

object Arms {
    // How each move looks
    const val A_CHOP = 0; const val A_SWEEP = 1; const val A_UPSWING = 2; const val A_POKE = 3; const val A_POKE_HIGH = 4
    const val A_SPIN = 5; const val A_BASH = 6; const val A_LEAP = 7; const val A_DUAL = 8; const val A_DANCE = 9
    const val A_RELEASE = 10; const val A_TRUE = 11; const val A_PLAY = 12; const val A_FIRE = 13; const val A_BLAST = 14
    const val A_RELOAD = 15; const val A_MORPH = 16; const val A_DISCHARGE = 17; const val A_HOP = 18; const val A_VAULT = 19
    const val A_AIR = 20; const val A_POINT = 21; const val A_SHOOT = 22; const val A_POWER = 23; const val A_GUN = 24
    const val A_FALL = 25; const val A_WHIRL = 26; const val A_FURY = 27

    // What's special about a move
    const val F_BLUNT = 1; const val F_SHELL = 2; const val F_RELOAD = 4; const val F_BLAST = 8; const val F_MORPH = 16
    const val F_DISCHARGE = 32; const val F_PHIAL = 64; const val F_BURST = 128; const val F_VAULT = 256; const val F_AIR = 512
    const val F_BEETLE = 1024; const val F_PERFORM = 2048; const val F_SHOT = 4096; const val F_POWER = 8192; const val F_GUN = 16384
    const val F_STEP = 32768; const val F_AMMO = 65536; const val F_GUARDPT = 131072; const val F_HEAVY = 262144; const val F_BACK = 524288
    const val F_FURY = 1048576

    // What a button press asks for, besides a move
    const val NONE = -1; const val GUARD = -2; const val CHARGE = -3

    private fun f(vararg v: Float) = v
    private fun windows(start: Float, gap: Float, n: Int, w: Float = 0.06f): FloatArray = FloatArray(n * 2) { i -> start + (i / 2) * gap + (if (i % 2 == 1) w else 0f) }

    // ------------------------------------------------------------------ the kits

    val GS = Kit(Gear.GREAT_SWORD, arrayOf(
        Move("DRAW SLASH", 1.0f, f(0.42f, 0.54f), f(48f), 3.6f, 0.7f, 0f, 4.2f, 0.6f, 0.8f, A_CHOP, flags = F_HEAVY),
        Move("CHARGED SLASH", 0.95f, f(0.10f, 0.22f), f(48f), 3.6f, 0.7f, 0f, 4.2f, 0.5f, 0.6f, A_RELEASE, flags = F_HEAVY),
        Move("STRONG CHARGE", 1.05f, f(0.12f, 0.26f), f(64f), 3.6f, 0.9f, 0f, 4.2f, 0.6f, 0.7f, A_RELEASE, dir = -1f, flags = F_HEAVY),
        Move("TRUE CHARGE", 1.6f, f(0.14f, 0.24f, 0.5f, 0.64f), f(36f, 94f), 3.8f, 0.9f, 0f, 4.4f, 0.9f, 1.3f, A_TRUE, flags = F_HEAVY),
        Move("WIDE SLASH", 1.0f, f(0.36f, 0.5f), f(52f), 3.6f, 1.6f, 0f, 3.6f, 0.4f, 0.8f, A_SWEEP, flags = F_HEAVY),
    ), speed = 3.9f, guard = 0.22f, guardWalk = 0.9f)

    val SNS = Kit(Gear.SWORD_SHIELD, arrayOf(
        Move("CHOP", 0.42f, f(0.12f, 0.2f), f(14f), 2.5f, 0.7f, 0f, 3.3f, 0.4f, 0.24f, A_CHOP),
        Move("SIDE SLASH", 0.42f, f(0.12f, 0.2f), f(13f), 2.5f, 1.0f, 0f, 3.0f, 0.3f, 0.24f, A_SWEEP),
        Move("RETURN STROKE", 0.45f, f(0.13f, 0.21f), f(15f), 2.5f, 1.0f, 0f, 3.2f, 0.3f, 0.26f, A_SWEEP, dir = -1f),
        Move("ROUNDSLASH", 0.7f, f(0.25f, 0.38f), f(24f), 2.6f, 2.4f, 0f, 3.0f, 0.4f, 0.5f, A_SPIN),
        Move("SHIELD BASH", 0.55f, f(0.15f, 0.25f), f(18f), 2.1f, 0.6f, 0.3f, 2.8f, 0.6f, 0.36f, A_BASH, flags = F_BLUNT),
        Move("HARD BASH", 0.8f, f(0.25f, 0.37f), f(30f), 2.2f, 0.6f, 0.6f, 3.8f, 0.4f, 0.55f, A_UPSWING, flags = F_BLUNT or F_HEAVY, sweetY = 2.6f),
        Move("BACKSTEP", 0.42f, f(), f(), 0f, 0f, 0f, 0f, -2.6f, 0.18f, A_HOP, flags = F_BACK),
        Move("RUSH I", 0.55f, f(0.12f, 0.2f, 0.28f, 0.36f), f(26f, 16f), 2.6f, 1.0f, 0f, 3.3f, 0.6f, 0.38f, A_SWEEP),
        Move("RUSH II", 0.6f, f(0.12f, 0.2f, 0.3f, 0.38f), f(28f, 18f), 2.6f, 1.0f, 0f, 3.3f, 0.5f, 0.42f, A_SWEEP, dir = -1f),
        Move("RUSH III", 0.95f, f(0.32f, 0.46f), f(50f), 2.8f, 0.8f, 0f, 4.2f, 1.4f, 0.72f, A_LEAP, flags = F_HEAVY),
    ), speed = 5.6f, guard = 0.25f, guardWalk = 2.2f)

    val DB = Kit(Gear.DUAL_BLADES, arrayOf(
        Move("DOUBLE SLASH", 0.42f, f(0.1f, 0.16f, 0.2f, 0.26f), f(8f, 8f), 2.3f, 0.9f, 0f, 3.0f, 0.35f, 0.28f, A_DUAL),
        Move("RETURN STROKE", 0.45f, f(0.1f, 0.16f, 0.22f, 0.28f), f(9f, 9f), 2.3f, 0.9f, 0f, 3.0f, 0.3f, 0.3f, A_DUAL, dir = -1f),
        Move("CIRCLE SLASH", 0.55f, f(0.14f, 0.22f, 0.28f, 0.36f), f(12f, 12f), 2.4f, 2.2f, 0f, 3.0f, 0.3f, 0.4f, A_SPIN),
        Move("LUNGE", 0.55f, f(0.16f, 0.26f), f(16f), 2.5f, 0.6f, 0.3f, 2.8f, 2.2f, 0.4f, A_POKE),
        Move("FURY FANGS", 0.48f, f(0.07f, 0.12f, 0.15f, 0.2f, 0.23f, 0.28f), f(8f, 8f, 8f), 2.3f, 1.0f, 0f, 3.0f, 0.4f, 0.3f, A_DUAL),
        Move("SIXFOLD SLASH", 0.58f, f(0.08f, 0.13f, 0.16f, 0.21f, 0.26f, 0.31f, 0.36f, 0.41f), f(7f, 7f, 7f, 9f), 2.3f, 1.0f, 0f, 3.0f, 0.3f, 0.42f, A_DUAL, dir = -1f),
        Move("BLADE DANCE", 1.6f, windows(0.2f, 0.17f, 7), f(9f, 9f, 9f, 9f, 9f, 9f, 12f), 2.6f, 3.3f, 0f, 3.4f, 0.8f, 1.3f, A_DANCE, cost = 18f),
        Move("FURY", 0.4f, f(), f(), 0f, 0f, 0f, 0f, 0f, 0.3f, A_FURY, flags = F_FURY),
    ), speed = 6.2f, guard = 0f, guardWalk = 0f)

    val HAMMER = Kit(Gear.HAMMER, arrayOf(
        Move("OVERHEAD", 0.7f, f(0.24f, 0.32f), f(42f), 2.6f, 0.7f, 0f, 3.6f, 0.5f, 0.5f, A_CHOP, flags = F_BLUNT),
        Move("OVERHEAD II", 0.7f, f(0.24f, 0.32f), f(44f), 2.6f, 0.7f, 0f, 3.6f, 0.4f, 0.5f, A_CHOP, dir = -1f, flags = F_BLUNT),
        Move("UPSWING", 1.0f, f(0.36f, 0.48f), f(90f), 2.6f, 0.7f, 0.4f, 4.4f, 0.5f, 0.8f, A_UPSWING, flags = F_BLUNT or F_HEAVY, sweetY = 2.6f),
        Move("SIDE BLOW", 0.6f, f(0.12f, 0.22f), f(32f), 2.6f, 1.1f, 0f, 3.4f, 0.6f, 0.45f, A_SWEEP, flags = F_BLUNT),
        Move("CHARGED UPSWING", 0.85f, f(0.15f, 0.27f), f(76f), 2.6f, 0.8f, 0.4f, 4.4f, 0.8f, 0.6f, A_UPSWING, flags = F_BLUNT or F_HEAVY, sweetY = 2.6f),
        Move("BIG SLAM", 1.25f, f(0.25f, 0.35f, 0.58f, 0.7f), f(40f, 110f), 2.8f, 0.9f, 0f, 4.6f, 1.2f, 0.95f, A_LEAP, flags = F_BLUNT or F_HEAVY),
        Move("SPIN", 1.8f, f(0.25f, 0.32f, 0.45f, 0.52f, 0.65f, 0.72f, 0.85f, 0.92f, 1.05f, 1.12f, 1.45f, 1.6f), f(12f, 12f, 12f, 12f, 12f, 65f),
            2.6f, 3.3f, 0f, 3.6f, 2.6f, 1.6f, A_WHIRL, flags = F_BLUNT, cost = 15f),
    ), speed = 4.6f, guard = 0f, guardWalk = 0f)

    val HORN = Kit(Gear.WAR_HORN, arrayOf(
        Move("NOTE 1", 0.6f, f(0.18f, 0.28f), f(26f), 2.7f, 1.0f, 0f, 3.4f, 0.4f, 0.4f, A_SWEEP, flags = F_BLUNT, note = 1),
        Move("NOTE 2", 0.6f, f(0.18f, 0.28f), f(26f), 2.7f, 1.0f, 0f, 3.4f, 0.4f, 0.4f, A_SWEEP, dir = -1f, flags = F_BLUNT, note = 2),
        Move("NOTE 3", 0.85f, f(0.3f, 0.4f), f(34f), 2.7f, 0.7f, 0f, 3.8f, 0.4f, 0.6f, A_CHOP, flags = F_BLUNT, sweetY = 2.2f, note = 3),
        Move("PERFORM", 1.7f, f(0.95f, 1.05f), f(40f), 4.2f, 3.3f, 0f, 4.0f, 0f, 1.45f, A_PLAY, flags = F_PERFORM or F_BLUNT or F_HEAVY),
    ), speed = 5.0f, guard = 0f, guardWalk = 0f)

    val LANCE = Kit(Gear.LANCE, arrayOf(
        Move("THRUST", 0.45f, f(0.12f, 0.2f), f(22f), 3.6f, 0.35f, 0.3f, 3.0f, 0.25f, 0.3f, A_POKE),
        Move("THRUST II", 0.45f, f(0.12f, 0.2f), f(22f), 3.6f, 0.35f, 0.3f, 3.0f, 0.25f, 0.3f, A_POKE, dir = -1f),
        Move("THRUST III", 0.6f, f(0.14f, 0.22f), f(28f), 3.7f, 0.35f, 0.3f, 3.0f, 0.35f, 0.42f, A_POKE, flags = F_HEAVY),
        Move("HIGH THRUST", 0.5f, f(0.14f, 0.22f), f(24f), 3.6f, 0.35f, 1.2f, 4.8f, 0.2f, 0.32f, A_POKE_HIGH, sweetY = 3.0f),
        Move("GUARD THRUST", 0.5f, f(0.14f, 0.22f), f(24f), 3.4f, 0.4f, 0.3f, 3.0f, 0.2f, 0.32f, A_POKE),
        Move("COUNTER THRUST", 0.7f, f(0.12f, 0.24f), f(52f), 3.8f, 0.5f, 0.3f, 3.6f, 0.4f, 0.5f, A_POKE, flags = F_HEAVY),
    ), speed = 3.7f, guard = 0.06f, guardWalk = 1.8f)

    val CANNON = Kit(Gear.CANNON_LANCE, arrayOf(
        Move("THRUST", 0.5f, f(0.14f, 0.22f), f(24f), 3.4f, 0.4f, 0.3f, 3.0f, 0.25f, 0.34f, A_POKE),
        Move("THRUST II", 0.5f, f(0.14f, 0.22f), f(18f), 3.4f, 0.4f, 0.3f, 3.0f, 0.25f, 0.34f, A_POKE, dir = -1f),
        Move("UPWARD SLASH", 0.7f, f(0.2f, 0.32f), f(28f), 3.2f, 0.8f, 0.4f, 4.2f, 0.3f, 0.5f, A_UPSWING, sweetY = 2.6f),
        Move("SHELL", 0.55f, f(0.14f, 0.2f), f(0f), 3.6f, 0.7f, 0f, 3.8f, 0f, 0.32f, A_FIRE, flags = F_SHELL),
        Move("CHARGED SHELL", 0.7f, f(0.1f, 0.16f), f(0f), 3.6f, 0.7f, 0f, 3.8f, 0f, 0.45f, A_FIRE, flags = F_SHELL or F_HEAVY),
        Move("RELOAD", 0.8f, f(), f(), 0f, 0f, 0f, 0f, 0f, 0.7f, A_RELOAD, flags = F_RELOAD),
        Move("GREAT BLAST", 2.2f, f(1.55f, 1.65f), f(0f), 4.2f, 0.6f, 0f, 4.2f, 0f, 2.0f, A_BLAST, flags = F_BLAST or F_HEAVY),
    ), speed = 3.7f, guard = 0.08f, guardWalk = 1.8f)

    val AXE = Kit(Gear.SHIFT_AXE, arrayOf(
        Move("OVERHEAD", 0.75f, f(0.26f, 0.36f), f(40f), 3.2f, 0.7f, 0f, 3.8f, 0.5f, 0.55f, A_CHOP),
        Move("SIDE SLASH", 0.65f, f(0.2f, 0.3f), f(32f), 3.2f, 1.2f, 0f, 3.4f, 0.4f, 0.45f, A_SWEEP),
        Move("WILD SWING", 0.55f, f(0.15f, 0.25f), f(22f), 3.2f, 1.2f, 0f, 3.4f, 0.4f, 0.3f, A_SWEEP, cost = 8f),
        Move("TO SWORD", 0.7f, f(0.25f, 0.35f), f(30f), 3.0f, 0.8f, 0f, 3.6f, 0.4f, 0.5f, A_MORPH, flags = F_MORPH),
        Move("OVERHEAD", 0.5f, f(0.14f, 0.22f), f(30f), 2.9f, 0.7f, 0f, 3.6f, 0.4f, 0.34f, A_CHOP),
        Move("DOUBLE SLASH", 0.6f, f(0.12f, 0.18f, 0.3f, 0.36f), f(24f, 26f), 2.9f, 1.0f, 0f, 3.4f, 0.3f, 0.42f, A_SWEEP, dir = -1f),
        Move("RISING FLURRY", 0.65f, f(0.14f, 0.2f, 0.32f, 0.4f), f(26f, 28f), 2.9f, 0.9f, 0.3f, 4.0f, 0.3f, 0.46f, A_UPSWING),
        Move("DISCHARGE", 2.2f, f(0.4f, 0.46f, 0.56f, 0.62f, 0.72f, 0.78f, 0.88f, 0.94f, 1.04f, 1.1f, 1.2f, 1.26f, 1.72f, 1.84f), f(12f, 12f, 12f, 12f, 12f, 12f, 70f),
            3.0f, 0.6f, 0.3f, 3.4f, 0.9f, 2.0f, A_DISCHARGE, flags = F_DISCHARGE or F_HEAVY),
        Move("TO AXE", 0.75f, f(0.28f, 0.38f), f(36f), 3.2f, 0.8f, 0f, 3.8f, 0.4f, 0.55f, A_MORPH, dir = -1f, flags = F_MORPH),
    ), speed = 4.8f, guard = 0f, guardWalk = 0f)

    val BULWARK = Kit(Gear.BULWARK, arrayOf(
        Move("WEAK SLASH", 0.45f, f(0.12f, 0.2f), f(14f), 2.6f, 0.8f, 0f, 3.3f, 0.4f, 0.28f, A_CHOP),
        Move("RETURN STROKE", 0.5f, f(0.13f, 0.21f), f(16f), 2.6f, 1.0f, 0f, 3.2f, 0.3f, 0.32f, A_SWEEP),
        Move("ROUNDSLASH", 0.65f, f(0.2f, 0.32f), f(20f), 2.7f, 2.2f, 0f, 3.2f, 0.3f, 0.46f, A_SPIN),
        Move("TO AXE", 0.8f, f(0.3f, 0.42f), f(30f), 3.2f, 0.8f, 0f, 3.8f, 0.4f, 0.6f, A_MORPH, flags = F_MORPH),
        Move("RISING SLASH", 0.7f, f(0.24f, 0.36f), f(26f), 3.2f, 0.8f, 0.3f, 4.2f, 0.4f, 0.5f, A_UPSWING, sweetY = 2.4f),
        Move("BLAST I", 0.7f, f(0.24f, 0.34f), f(24f), 3.2f, 1.0f, 0f, 3.6f, 0.4f, 0.5f, A_SWEEP, flags = F_PHIAL),
        Move("BLAST II", 0.9f, f(0.24f, 0.34f, 0.48f, 0.58f), f(22f, 26f), 3.2f, 1.0f, 0f, 3.6f, 0.4f, 0.7f, A_SWEEP, dir = -1f, flags = F_PHIAL),
        Move("BURST", 1.8f, f(1.1f, 1.25f), f(40f), 3.4f, 0.7f, 0f, 4.4f, 0.6f, 1.6f, A_LEAP, flags = F_BURST or F_HEAVY),
        Move("TO SWORD", 0.6f, f(), f(), 0f, 0f, 0f, 0f, 0f, 0.4f, A_MORPH, dir = -1f, flags = F_MORPH or F_GUARDPT),
    ), speed = 4.6f, guard = 0.15f, guardWalk = 1.6f)

    val STAFF = Kit(Gear.VAULT_STAFF, arrayOf(
        Move("RISING SLASH", 0.5f, f(0.12f, 0.2f), f(16f), 2.9f, 0.8f, 0f, 3.8f, 0.4f, 0.32f, A_UPSWING),
        Move("DOUBLE SLASH", 0.55f, f(0.12f, 0.18f, 0.26f, 0.32f), f(13f, 13f), 2.9f, 1.0f, 0f, 3.4f, 0.3f, 0.38f, A_SWEEP),
        Move("REAPING SPIN", 0.75f, f(0.2f, 0.32f, 0.4f, 0.5f), f(20f, 18f), 3.0f, 3.0f, 0f, 3.4f, 0.4f, 0.55f, A_SPIN),
        Move("VAULT", 0.9f, f(), f(), 0f, 0f, 0f, 0f, 0f, 0.25f, A_VAULT, flags = F_VAULT, cost = 15f),
        Move("AERIAL SLASH", 0.5f, f(0.08f, 0.2f), f(22f), 3.0f, 1.0f, 0f, 8f, 0f, 0.28f, A_AIR, flags = F_AIR, sweetY = -1f),
        Move("BEETLE", 0.45f, f(), f(), 0f, 0f, 0f, 0f, 0f, 0.2f, A_POINT, flags = F_BEETLE),
        Move("FALL", 5f, f(), f(), 0f, 0f, 0f, 0f, 0f, 0.1f, A_FALL, flags = F_AIR),
    ), speed = 5.6f, guard = 0f, guardWalk = 0f)

    val BOWK = Kit(Gear.BOW, arrayOf(
        Move("SHOT", 0.38f, f(0.04f, 0.06f), f(0f), 0f, 0f, 0f, 0f, 0f, 0.2f, A_SHOOT, flags = F_SHOT),
        Move("POWER SHOT", 1.05f, f(0.55f, 0.57f), f(0f), 0f, 0f, 0f, 0f, 0f, 0.85f, A_POWER, flags = F_POWER, cost = 25f),
        Move("CHARGE STEP", 0.45f, f(), f(), 0f, 0f, 0f, 0f, 0f, 0.3f, A_HOP, flags = F_STEP, cost = 12f),
    ), speed = 5.2f, guard = 0f, guardWalk = 0f)

    val LIGHT = Kit(Gear.LIGHT_XBOW, arrayOf(
        Move("FIRE", 0.28f, f(0.04f, 0.06f), f(0f), 0f, 0f, 0f, 0f, 0f, 0.18f, A_GUN, flags = F_GUN),
        Move("RELOAD", 0.8f, f(), f(), 0f, 0f, 0f, 0f, 0f, 0.75f, A_RELOAD, flags = F_RELOAD),
        Move("SWITCH AMMO", 0.7f, f(), f(), 0f, 0f, 0f, 0f, 0f, 0.65f, A_RELOAD, flags = F_AMMO or F_RELOAD),
    ), speed = 5.4f, guard = 0f, guardWalk = 0f)

    val HEAVY = Kit(Gear.HEAVY_XBOW, arrayOf(
        Move("FIRE", 0.5f, f(0.05f, 0.07f), f(0f), 0f, 0f, 0f, 0f, 0f, 0.4f, A_GUN, flags = F_GUN or F_HEAVY),
        Move("RELOAD", 1.3f, f(), f(), 0f, 0f, 0f, 0f, 0f, 1.2f, A_RELOAD, flags = F_RELOAD),
    ), speed = 3.4f, guard = 0f, guardWalk = 0f)

    /** The kit for weapon type [type] (null for the long sword, which has its own cuts). */
    fun of(type: Int): Kit? = when (type) {
        Gear.GREAT_SWORD -> GS; Gear.SWORD_SHIELD -> SNS; Gear.DUAL_BLADES -> DB; Gear.HAMMER -> HAMMER; Gear.WAR_HORN -> HORN
        Gear.LANCE -> LANCE; Gear.CANNON_LANCE -> CANNON; Gear.SHIFT_AXE -> AXE; Gear.BULWARK -> BULWARK; Gear.VAULT_STAFF -> STAFF
        Gear.BOW -> BOWK; Gear.LIGHT_XBOW -> LIGHT; Gear.HEAVY_XBOW -> HEAVY
        else -> null
    }

    // ---- the war horn's songs: the notes that make each, its name, what it does
    class Song(val notes: IntArray, val name: String, val buff: Int, val amount: Float)
    const val SONG_HEAL = -1
    val SONGS = listOf(
        Song(intArrayOf(1, 2, 1), "Battle hymn", Economy.B_SONG_ATK, 0.1f),
        Song(intArrayOf(2, 2, 3), "Iron hymn", Economy.B_SONG_DEF, 0.15f),
        Song(intArrayOf(3, 1, 2), "Healing air", SONG_HEAL, 45f),
        Song(intArrayOf(2, 3, 2), "Steady ears", Economy.B_EARS, 1f),
        Song(intArrayOf(1, 1), "Swift tune", Economy.B_SPEED, 0.15f),
    )
    const val SONG_TIME = 120f

    // ---- the vault staff's beetle: which extract each part gives
    const val RED = 0; const val WHITE = 1; const val ORANGE = 2
    val EXTRACT_NAME = arrayOf("Red extract: attack up", "White extract: speed up", "Orange extract: defense up")
    fun extractOf(part: Int): Int = when (part) {
        Monster.HEAD, Monster.NECK -> RED
        Monster.WING_L, Monster.WING_R, Monster.BODY -> WHITE
        else -> ORANGE
    }
    const val EXTRACT_TIME = 60f

    // ---- the crossbows' ammunition
    val AMMO_NAME = arrayOf("NORMAL", "PIERCE", "SPREAD", "ELEMENT")
    fun magazine(type: Int, ammo: Int): Int = if (type == Gear.HEAVY_XBOW) 4 else when (ammo) { 1 -> 4; 2 -> 3; 3 -> 4; else -> 6 }
    fun ammoTypes(w: WeaponDef): Int = if (w.type == Gear.HEAVY_XBOW) 1 else if (w.element != Gear.NONE) 4 else 3

    /** The blow a weapon comes down in at the end of a grappling-line strike (-1: bows and crossbows just land). */
    fun plunge(type: Int): Int = when (type) {
        Gear.GREAT_SWORD -> 0; Gear.SWORD_SHIELD -> 9; Gear.DUAL_BLADES -> 2; Gear.HAMMER -> 5; Gear.WAR_HORN -> 2
        Gear.LANCE -> 5; Gear.CANNON_LANCE -> 2; Gear.SHIFT_AXE -> 0; Gear.BULWARK -> 2; Gear.VAULT_STAFF -> 2
        else -> -1
    }

    /** How much harder a charged release hits, by the level it was let go at. */
    fun chargeMul(type: Int, level: Int): Float = when (type) {
        Gear.GREAT_SWORD -> floatArrayOf(1f, 1.3f, 1.7f, 2.2f)[level.coerceIn(0, 3)]
        Gear.HAMMER -> floatArrayOf(1f, 1.15f, 1f, 1f)[level.coerceIn(0, 3)]
        else -> 1f
    }

    /** When each charge level is reached (seconds held). */
    fun chargeAt(type: Int): FloatArray = when (type) {
        Gear.GREAT_SWORD -> floatArrayOf(0.5f, 1.0f, 1.5f)
        Gear.HAMMER -> floatArrayOf(0.45f, 0.9f, 1.35f)
        Gear.BOW -> floatArrayOf(0.3f, 0.65f, 1.0f)
        Gear.CANNON_LANCE -> floatArrayOf(0.7f, 2.0f, 99f)
        else -> floatArrayOf(0.5f, 1.0f, 1.5f)
    }
}

// ====================================================================== the hunter with one of these weapons

/** Set everything up for the weapon in hand (shells loaded, magazine full...). */
internal fun Hunt.kitReady(h: Hunter) {
    val k = h.k
    if (k.ready) return
    k.ready = true
    k.shells = 5; k.ammoType = 0; k.ammo = Arms.magazine(weapon.type, 0); k.siege = 100f; k.switchG = 1f; k.sword = false; k.axe = false
    k.bugX = h.x; k.bugY = 1.4f; k.bugZ = h.z
}

/** The weapon's gauges and timers, every step (whatever the hunter is doing). */
internal fun Hunt.kitTick(h: Hunter, dt: Float) {
    val k = h.k
    kitReady(h)
    val type = weapon.type
    k.blockT += dt; k.carryT += dt
    // (put away, the shift axe folds back to an axe and the bulwark blade parts into sword and shield again)
    if (!h.drawn && h.state != HState.SWING) { k.sword = false; k.axe = false }
    // (knocked out of the air: down to earth the usual way)
    if (k.flying && h.state != HState.SWING) { k.flying = false; k.airV = 0f }
    if (k.blastCd > 0f) k.blastCd = max(0f, k.blastCd - dt)
    when (type) {
        Gear.DUAL_BLADES -> if (k.fury) {
            // Fury drains stamina; it ends when the stamina's gone (or the blades are put away)
            h.stamina -= 7f * dt; h.staminaDelay = 0.3f
            if (h.stamina <= 0f || !h.drawn) { k.fury = false; h.stamina = max(h.stamina, 0f); note("Fury fades", 0xFFC9BDB4.toInt()) }
        }
        Gear.SHIFT_AXE -> {
            if (k.sword) k.switchG = max(0f, k.switchG - 0.012f * dt) else k.switchG = min(1f, k.switchG + 0.06f * dt)
            if (k.ampT > 0f) k.ampT = max(0f, k.ampT - dt)
        }
        Gear.HEAVY_XBOW -> if (!(h.state == HState.CHARGE && k.chargeBtn == 1)) k.siege = min(100f, k.siege + 6f * dt)
    }
    updateBeetle(h, dt)
}

/** Whether the hunter is off the ground on the vault staff (gravity, not the usual settling). */
internal val Hunter.vaulting: Boolean get() = k.flying

/** Picks what a press of ATTACK (0), SPECIAL (1) or the third button (2) does now, from [cur] (-1: standing). */
internal fun Hunt.kitPick(h: Hunter, btn: Int, cur: Int, back: Boolean): Int {
    val k = h.k
    val type = weapon.type
    val drawn = h.drawn
    return when (type) {
        Gear.GREAT_SWORD -> when (btn) {
            0 -> if (!drawn) 0 else { k.chargeNext = when (cur) { 1, 4, 0 -> if (cur == 0) 1 else 2; 2 -> 3; 3 -> 1; else -> 1 }; Arms.CHARGE }
            1 -> 4
            else -> Arms.GUARD
        }
        Gear.SWORD_SHIELD -> when (btn) {
            0 -> when {
                back && drawn && cur != 6 -> 6
                cur == 6 -> 7; cur == 7 -> 8; cur == 8 -> 9
                cur == 0 -> 1; cur == 1 -> 2; cur == 2 -> 3
                else -> 0
            }
            1 -> when (cur) { 4 -> 5; 6 -> 7; 7 -> 8; 8 -> 9; else -> 4 }
            else -> Arms.GUARD
        }
        Gear.DUAL_BLADES -> when (btn) {
            0 -> if (k.fury) (if (cur == 4) 5 else 4) else when (cur) { 0 -> 1; 1 -> 2; else -> 0 }
            1 -> if (k.fury) (if (h.stamina > 0f) 6 else 4) else 3
            else -> 7
        }
        Gear.HAMMER -> when (btn) {
            0 -> when (cur) { 0 -> 1; 1 -> 2; 3, 4, 5 -> 1; else -> 0 }
            1 -> Arms.CHARGE.also { k.chargeNext = 3 }
            else -> 6
        }
        Gear.WAR_HORN -> when (btn) { 0 -> 0; 1 -> 1; else -> if (k.songN > 0) 3 else 2 }
        Gear.LANCE -> when (btn) {
            0 -> when (cur) { 0 -> 1; 1 -> 2; 4, 5 -> 1; else -> 0 }
            1 -> 3
            else -> Arms.GUARD
        }
        Gear.CANNON_LANCE -> when (btn) {
            0 -> when (cur) { 0 -> 1; 1 -> 2; else -> 0 }
            1 -> if (k.shells <= 0) 5 else Arms.CHARGE.also { k.chargeNext = 3 }
            else -> Arms.GUARD
        }
        Gear.SHIFT_AXE -> when (btn) {
            0 -> if (k.sword) when (cur) { 4 -> 5; 5 -> 6; else -> 4 } else when (cur) { 0 -> 1; else -> 0 }
            1 -> if (k.sword) (if (k.switchG >= 0.3f) 7 else 8) else 2
            else -> if (k.sword) 8 else if (k.switchG >= 0.3f) 3 else Arms.NONE
        }
        Gear.BULWARK -> when (btn) {
            0 -> if (k.axe) when (cur) { 4 -> 5; 5 -> 6; else -> 4 } else when (cur) { 0 -> 1; 1 -> 2; else -> 0 }
            1 -> if (k.axe) 7 else 3
            else -> if (k.axe) 8 else Arms.GUARD
        }
        Gear.VAULT_STAFF -> when (btn) {
            0 -> if (k.flying) (if (k.airCuts < 3) 4 else Arms.NONE) else when (cur) { 0 -> 1; 1 -> 2; else -> 0 }
            1 -> if (k.flying) Arms.NONE else 3
            else -> if (k.flying || k.bug != 0) Arms.NONE else 5
        }
        Gear.BOW -> when (btn) { 0 -> Arms.CHARGE.also { k.chargeNext = 0 }; 1 -> 1; else -> 2 }
        Gear.LIGHT_XBOW -> when (btn) {
            0 -> if (k.ammo > 0) 0 else 1
            1 -> if (Arms.ammoTypes(weapon) > 1) 2 else Arms.NONE
            else -> if (k.ammo < Arms.magazine(type, k.ammoType)) 1 else Arms.NONE
        }
        Gear.HEAVY_XBOW -> when (btn) {
            0 -> if (k.ammo > 0) 0 else 1
            1 -> if (k.siege > 5f) Arms.CHARGE.also { k.chargeNext = -1 } else Arms.NONE
            else -> if (k.ammo < Arms.magazine(type, 0)) 1 else Arms.NONE
        }
        else -> Arms.NONE
    }
}

/** Starts move [id] of the weapon in hand (turning toward the monster, or the way the stick points). */
internal fun Hunt.kitStart(h: Hunter, id: Int, aimYaw: Float, near: Boolean, wx: Float, wz: Float, stick: Float, fromCharge: Boolean = false) {
    val kit = Arms.of(weapon.type) ?: return
    val mv = kit.moves.getOrNull(id) ?: return
    val k = h.k
    if (mv.cost > 0f && h.stamina <= 0f) return
    // (only a release out of a charge hits at its charge's level)
    if (!fromCharge) k.hitLevel = 0
    if (!h.drawn) event(E_DRAW, h.x, 1f, h.z)
    h.drawn = true; h.sinceAttack = 0f
    h.state = HState.SWING; h.swing = id; h.t = 0f; h.hits = 0
    if (mv.cost > 0f) { h.stamina = max(-15f, h.stamina - mv.cost); h.staminaDelay = 0.45f }
    val ranged = Gear.ranged(weapon.type)
    // Which way to face: at the monster when close (or locked on), the stick's way otherwise; a bow or crossbow faces where it aims
    if (!mv.has(Arms.F_STEP) && !mv.has(Arms.F_BACK) && !mv.has(Arms.F_AIR)) {
        h.yaw = when {
            ranged -> aimYaw
            locked || near -> if (stick > 0.3f && !locked && abs(wrapAngle(atan2(wx, wz) - aimYaw)) > 1.2f) atan2(wx, wz) else aimYaw
            stick > 0.2f -> atan2(wx, wz)
            else -> h.yaw
        }
    }
    // What starting it does
    when {
        mv.has(Arms.F_FURY) -> {
            k.fury = !k.fury
            if (k.fury) { event(E_DEMON, h.x, 1.2f, h.z); note("Fury!", 0xFFFF6A5A.toInt()) }
        }
        mv.has(Arms.F_MORPH) -> {
            event(E_GUARD, h.x, 1.2f, h.z)
            when (weapon.type) {
                Gear.SHIFT_AXE -> k.sword = id == 3
                Gear.BULWARK -> {
                    if (id == 3) {
                        // Into the axe: the energy built up loads the phials
                        val add = (k.energy / 20f).toInt()
                        k.phials = min(5, k.phials + add); k.energy = 0f; k.axe = true
                        if (add > 0) note("Phials loaded: ${k.phials}", 0xFFFFD27A.toInt())
                    } else k.axe = false
                }
            }
        }
        mv.has(Arms.F_DISCHARGE) -> k.switchG = max(0f, k.switchG - 0.3f)
        mv.has(Arms.F_VAULT) -> {
            k.flying = true; k.airV = 10.5f; k.airCuts = 0
            val fx = if (stick > 0.2f) wx / stick else sin(h.yaw); val fz = if (stick > 0.2f) wz / stick else cos(h.yaw)
            k.driftX = fx * 4.5f; k.driftZ = fz * 4.5f
            if (stick > 0.2f) h.yaw = atan2(fx, fz)
            event(E_ROLL, h.x, 0.5f, h.z)
        }
        mv.has(Arms.F_AIR) && id == 4 -> {
            k.airCuts++; k.airV = max(k.airV, 4.5f)
            if (locked) h.yaw = aimYaw
        }
        mv.has(Arms.F_BEETLE) -> launchBeetle(h)
        mv.has(Arms.F_STEP) -> {
            // A quick hop to the side (the way the stick points; to the right if it's let go), and the next arrow charges up a level
            var sx = -cos(h.yaw); var sz = sin(h.yaw)
            if (stick > 0.3f) { sx = wx / stick; sz = wz / stick }
            k.stepX = sx; k.stepZ = sz
            k.carry = min(3, max(k.carry, k.hitLevel) + 1); k.carryT = 0f
            event(E_ROLL, h.x, 0.3f, h.z)
        }
        mv.note > 0 -> playNote(h, mv.note)
        mv.has(Arms.F_RELOAD) && mv.has(Arms.F_AMMO) -> {
            k.ammoType = (k.ammoType + 1) % Arms.ammoTypes(weapon)
            note("Ammo: ${Arms.AMMO_NAME[k.ammoType].lowercase()}", 0xFFF2E6C8.toInt())
        }
    }
    if (!ranged && mv.hits.isNotEmpty()) event(E_SWING, h.x, 1.2f, h.z)
}

/** A move under way: its step, its blows, what can follow it. */
internal fun Hunt.kitSwing(h: Hunter, dt: Float, aimYaw: Float, near: Boolean, wx: Float, wz: Float, stick: Float, back: Boolean,
                           pressA: Boolean, pressB: Boolean, pressC: Boolean, pressRoll: Boolean): Int {
    val kit = Arms.of(weapon.type) ?: return Arms.NONE
    val mv = kit.moves.getOrNull(h.swing) ?: run { h.state = HState.IDLE; h.t = 0f; return Arms.NONE }
    val k = h.k
    val prevT = h.t - dt
    // Steps: forward into the blow, back for a backstep, sideways for a charge step
    when {
        mv.has(Arms.F_STEP) -> if (h.t < 0.3f) { val sp = 2.8f / 0.3f; h.x += k.stepX * sp * dt; h.z += k.stepZ * sp * dt }
        mv.has(Arms.F_BACK) -> if (h.t < 0.3f) { val sp = 2.6f / 0.3f; h.x -= sin(h.yaw) * sp * dt; h.z -= cos(h.yaw) * sp * dt }
        mv.step != 0f && mv.hits.size >= 2 -> if (h.t < mv.hits[1]) { val sp = mv.step / max(0.1f, mv.hits[1]); h.x += sin(h.yaw) * sp * dt; h.z += cos(h.yaw) * sp * dt }
    }
    // In the air on the vault staff: up, drifting on, and down again
    if (k.flying) {
        k.airV -= 24f * dt
        h.air = max(0f, h.air + k.airV * dt)
        val drift = if (mv.has(Arms.F_VAULT)) 1f else 0.35f
        h.x += k.driftX * drift * dt; h.z += k.driftZ * drift * dt
        if (h.air <= 0f && k.airV < 0f) {
            // Landed
            k.flying = false; h.air = 0f
            event(E_LAND, h.x, 0f, h.z)
            h.state = HState.IDLE; h.t = 0f
            return Arms.NONE
        }
    }
    // The blows (each window once)
    var w = 0
    while (w * 2 + 1 < mv.hits.size) {
        val a = mv.hits[w * 2]; val b = mv.hits[w * 2 + 1]
        val bit = 1 shl w
        if (h.hits and bit == 0 && h.t >= a && (h.t <= b || prevT < a)) {
            if (kitBlow(h, mv, w)) h.hits = h.hits or bit
            else if (h.t > b - dt) h.hits = h.hits or bit // (the window passed with nothing in reach: don't try again)
            if (mv.has(Arms.F_SHELL) || mv.has(Arms.F_BLAST) || mv.has(Arms.F_GUN) || mv.has(Arms.F_SHOT) || mv.has(Arms.F_POWER) || mv.has(Arms.F_PERFORM) || mv.has(Arms.F_BURST)) h.hits = h.hits or bit
        }
        w++
    }
    // A move that changes things does so as it ends (once the next press could be taken: nothing can skip it)
    if (h.t >= mv.chain && prevT < mv.chain) kitMoveDone(h, mv)
    // What can follow
    if (h.t >= mv.chain) {
        val next = when {
            pressRoll && !k.flying -> -10
            pressC -> kitPick(h, 2, h.swing, back)
            pressB -> kitPick(h, 1, h.swing, back)
            pressA -> kitPick(h, 0, h.swing, back)
            else -> Arms.NONE
        }
        if (next != Arms.NONE) return next
    }
    if (h.state == HState.SWING && h.t >= mv.len) {
        if (k.flying) { h.swing = 6; h.t = 0f; h.hits = 0 } // (still in the air: falling)
        else { h.state = HState.IDLE; h.t = 0f }
    }
    return Arms.NONE
}

/** The end of a move: the shift axe or bulwark blade turns back after its big finish, crossbows reload. */
private fun Hunt.kitMoveDone(h: Hunter, mv: Move) {
    val k = h.k
    when {
        mv.has(Arms.F_DISCHARGE) -> { k.sword = false; event(E_GUARD, h.x, 1.2f, h.z) }
        mv.has(Arms.F_BURST) -> { k.axe = false; event(E_GUARD, h.x, 1.2f, h.z) }
        mv.has(Arms.F_RELOAD) -> {
            if (weapon.type == Gear.CANNON_LANCE) k.shells = 5 else k.ammo = Arms.magazine(weapon.type, k.ammoType)
            event(E_SHEATHE, h.x, 1f, h.z)
        }
    }
}

/** Blow [w] of move [mv] lands now: a cut, a shell, a shot, a song... True if it met anything. */
private fun Hunt.kitBlow(h: Hunter, mv: Move, w: Int): Boolean {
    val k = h.k
    val type = weapon.type
    return when {
        mv.has(Arms.F_SHELL) -> {
            if (k.shells <= 0) return false
            k.shells--
            val fixed = (20f + weapon.attack * 0.08f) * (if (mv.has(Arms.F_HEAVY)) 1.7f else 1f)
            shellBurst(h, 1f)
            swingHit(h, mv.sw, 0f, fixed = fixed)
        }
        mv.has(Arms.F_BLAST) -> {
            k.blastCd = 60f
            shellBurst(h, 2.6f)
            val got = swingHit(h, mv.sw, 0f, fixed = 140f + weapon.attack * 0.6f)
            // The kick of it throws you back
            h.vx = -sin(h.yaw) * 7f; h.vz = -cos(h.yaw) * 7f
            shake = max(shake, 0.5f)
            got
        }
        mv.has(Arms.F_SHOT) -> { fireArrows(h, k.hitLevel); true }
        mv.has(Arms.F_POWER) -> { fireBolt(h, Bolt.POWER, 40f, 4, weapon.elemValue * 0.5f, 72f, 0f, 0f); true }
        mv.has(Arms.F_GUN) -> { fireGun(h); true }
        mv.has(Arms.F_PERFORM) -> { perform(h); swingHit(h, mv.sw, mv.mvs[0], blunt = true, kitMul = 1f) }
        mv.has(Arms.F_BURST) -> {
            // Every phial at once
            val n = k.phials; k.phials = 0
            val got = swingHit(h, mv.sw, mv.mvs[0], kitMul = 1f, heavy = true)
            if (n > 0) {
                shellBurst(h, 1.4f + n * 0.3f)
                if (got) swingHit(h, mv.sw, 0f, fixed = (30f + weapon.attack * 0.12f) * n)
                note("Burst: $n phial${if (n == 1) "" else "s"}", 0xFFFFD27A.toInt())
            }
            got
        }
        else -> {
            val mvv = mv.mvs.getOrElse(w) { mv.mvs.lastOrNull() ?: 0f }
            var mul = 1f
            if (k.hitLevel > 0 && (type == Gear.GREAT_SWORD || type == Gear.HAMMER) && mv.anim != Arms.A_SPIN) mul *= Arms.chargeMul(type, k.hitLevel)
            if (type == Gear.DUAL_BLADES && k.fury) mul *= 1.12f
            if (type == Gear.SHIFT_AXE && k.sword && k.ampT > 0f) mul *= 1.15f
            val got = swingHit(h, mv.sw, mvv, kitMul = mul, blunt = mv.has(Arms.F_BLUNT), heavy = mv.has(Arms.F_HEAVY),
                sweet = if (mv.sweetY < 0f) h.air + 1.4f else mv.sweetY)
            if (got) kitLanded(h, mv, w)
            got
        }
    }.also { if (it) h.sinceCut = 0f }
}

/** After a blow lands: gauges fill (switch, amp, energy), phials burst, the vault staff bounces. */
private fun Hunt.kitLanded(h: Hunter, mv: Move, w: Int) {
    val k = h.k
    when (weapon.type) {
        Gear.SHIFT_AXE -> if (k.sword) {
            k.switchG = max(0f, k.switchG - 0.03f)
            if (k.ampT <= 0f) { k.amp += 0.07f; if (k.amp >= 1f) { k.amp = 0f; k.ampT = 45f; note("Amped!", 0xFFFFD27A.toInt()); event(E_LEVEL, h.x, 1.5f, h.z) } }
        } else k.switchG = min(1f, k.switchG + 0.04f)
        Gear.BULWARK -> if (!k.axe) k.energy = min(100f, k.energy + 12f)
            else if (mv.has(Arms.F_PHIAL) && w == 0 && k.phials > 0) {
                k.phials--
                shellBurst(h, 0.9f)
                swingHit(h, mv.sw, 0f, fixed = 16f + weapon.attack * 0.06f)
            }
        Gear.VAULT_STAFF -> if (k.flying) k.airV = max(k.airV, 6f)
    }
}

/** A burst of flame and smoke at the weapon's end (shells, blasts, phials). */
private fun Hunt.shellBurst(h: Hunter, size: Float) {
    val x = h.x + sin(h.yaw) * 2.6f; val z = h.z + cos(h.yaw) * 2.6f; val y = 1.3f + h.air
    event(E_BOOM, x, y, z)
    repeat((10 * size).toInt()) {
        sparks.add(Spark(x, y, z, (rnd.nextFloat() - 0.5f) * 6f * size, rnd.nextFloat() * 3f * size, (rnd.nextFloat() - 0.5f) * 6f * size, 0.35f + rnd.nextFloat() * 0.3f, P_FLAME))
    }
    repeat((6 * size).toInt()) { sparks.add(Spark(x, y, z, (rnd.nextFloat() - 0.5f) * 2f, 1f + rnd.nextFloat() * 1.5f, (rnd.nextFloat() - 0.5f) * 2f, 1f, P_SMOKE)) }
    shake = max(shake, 0.12f * size)
}

// ---- charging

/** Starts holding a charge (into [Hunter.k]'s chargeNext). */
internal fun Hunt.kitCharge(h: Hunter, btn: Int, aimYaw: Float) {
    val k = h.k
    if (!h.drawn) event(E_DRAW, h.x, 1f, h.z)
    h.drawn = true; h.sinceAttack = 0f
    h.state = HState.CHARGE; h.t = 0f
    k.chargeBtn = btn; k.charge = 0f; k.level = 0
    // A bow's next shot starts at a higher charge straight after the last
    if (weapon.type == Gear.BOW && k.carryT < 1.4f) k.level = k.carry
    if (Gear.ranged(weapon.type) || locked) h.yaw = aimYaw
}

/** Holding a charge: levels rising, then let go (or held to the end) into the release. */
internal fun Hunt.kitCharging(h: Hunter, dt: Float, held: Boolean, aimYaw: Float, wx: Float, wz: Float, stick: Float): Int {
    val k = h.k
    val type = weapon.type
    k.charge += dt
    // Turning (and for some, walking) while charging
    val walk = when (type) { Gear.HAMMER -> 2.4f; Gear.BOW -> 2.0f; Gear.HEAVY_XBOW -> 1.0f; else -> 0f }
    if (walk > 0f && stick > 0.1f) { h.x += wx * walk * dt; h.z += wz * walk * dt }
    val face = if (Gear.ranged(type) || locked) aimYaw else if (stick > 0.2f) atan2(wx, wz) else h.yaw
    h.yaw += wrapAngle(face - h.yaw) * min(1f, dt * (if (type == Gear.GREAT_SWORD) 3f else 8f))
    if (type == Gear.HEAVY_XBOW) {
        // Siege fire: a stream of bolts while held and the gauge lasts
        k.siege -= 14f * dt
        k.siegeT -= dt
        if (k.siegeT <= 0f && k.siege > 0f) { k.siegeT = 0.11f; fireBolt(h, Bolt.SIEGE, 9f, 0, 0f, 80f, (rnd.nextFloat() - 0.5f) * 0.05f, (rnd.nextFloat() - 0.5f) * 0.03f) }
        if (!held || k.siege <= 0f) { k.siege = max(0f, k.siege); h.state = HState.IDLE; h.t = 0f }
        return Arms.NONE
    }
    val at = Arms.chargeAt(type)
    val maxLevel = if (type == Gear.CANNON_LANCE) (if (k.blastCd <= 0f && k.shells >= 1) 2 else 1) else 3
    while (k.level < maxLevel && k.charge >= at[k.level]) {
        k.level++
        event(E_CHARGE_UP, h.x, 1.4f, h.z)
        repeat(10) { sparks.add(Spark(h.x, 1.4f + h.air, h.z, (rnd.nextFloat() - 0.5f) * 2.5f, rnd.nextFloat() * 2.5f, (rnd.nextFloat() - 0.5f) * 2.5f, 0.35f, if (k.level >= 3) P_EMBER else P_STAR)) }
    }
    // Held too long (the great sword and hammer let fly on their own; the bow can wait)
    val auto = when (type) { Gear.GREAT_SWORD -> 2.1f; Gear.HAMMER -> 2.2f; Gear.CANNON_LANCE -> 2.6f; else -> 99f }
    if (held && k.charge < auto) return Arms.NONE
    // Let go: which move, at what level
    k.hitLevel = k.level
    return when (type) {
        Gear.GREAT_SWORD -> k.chargeNext
        Gear.HAMMER -> when (k.level) { 0, 1 -> 3; 2 -> 4; else -> 5 }
        Gear.BOW -> 0
        Gear.CANNON_LANCE -> when (k.level) { 0 -> 3; 1 -> 4; else -> 6 }
        else -> 0
    }
}

// ---- guarding

/** Holding up the guard: slow steps, facing the fight; ATTACK or SPECIAL from it. */
internal fun Hunt.kitGuarding(h: Hunter, dt: Float, held: Boolean, aimYaw: Float, near: Boolean, wx: Float, wz: Float, stick: Float,
                              pressA: Boolean, pressB: Boolean, pressRoll: Boolean): Int {
    val kit = Arms.of(weapon.type) ?: return Arms.NONE
    val k = h.k
    if (stick > 0.1f) { h.x += wx * kit.guardWalk * dt; h.z += wz * kit.guardWalk * dt }
    val face = if (locked || near) aimYaw else if (stick > 0.2f) atan2(wx, wz) else h.yaw
    h.yaw += wrapAngle(face - h.yaw) * min(1f, dt * 6f)
    if (pressRoll) return -10
    if (pressA) return when (weapon.type) {
        Gear.LANCE -> if (k.blockT < 0.9f) 5 else 4
        Gear.SWORD_SHIELD -> 1
        Gear.CANNON_LANCE -> 0
        Gear.BULWARK -> 0
        else -> Arms.NONE
    }
    if (pressB) return when (weapon.type) {
        Gear.CANNON_LANCE -> if (k.shells < 5) 5 else Arms.NONE
        Gear.BULWARK -> 3
        Gear.SWORD_SHIELD -> 4
        Gear.GREAT_SWORD -> 4
        Gear.LANCE -> 3
        else -> Arms.NONE
    }
    if (!held) { h.state = HState.IDLE; h.t = 0f }
    return Arms.NONE
}

/**
 * A blow comes at a hunter guarding (or in a move that guards, like the bulwark blade turning back into a sword):
 * blocked if it comes from in front. Returns true if it was blocked (a little damage still gets through).
 */
internal fun Hunt.kitBlocks(h: Hunter, dmg: Float, fromX: Float, fromZ: Float, heavy: Boolean): Boolean {
    val kit = Arms.of(weapon.type) ?: return false
    val guardPt = h.state == HState.SWING && kit.moves.getOrNull(h.swing)?.has(Arms.F_GUARDPT) == true && h.t < 0.3f
    if (!(h.state == HState.GUARD && kit.guard > 0f) && !guardPt) return false
    val ang = abs(wrapAngle(atan2(fromX - h.x, fromZ - h.z) - h.yaw))
    if (ang > 1.35f) return false
    val k = h.k
    val factor = if (guardPt) 0.1f else kit.guard
    val chip = dmg * factor * (1f - loadout.plating)
    h.hp = max(1f, h.hp - chip); h.red = max(h.red, h.hp)
    h.stamina -= max(6f, dmg * 0.35f) * (if (weapon.type == Gear.LANCE || weapon.type == Gear.CANNON_LANCE) 0.6f else 1f)
    h.staminaDelay = 0.5f
    k.blockT = 0f
    val dx = h.x - fromX; val dz = h.z - fromZ; val l = sqrt(dx * dx + dz * dz).coerceAtLeast(0.01f)
    val push = (if (heavy) 5f else 2.5f) * (if (weapon.type == Gear.LANCE || weapon.type == Gear.CANNON_LANCE) 0.6f else 1f)
    h.vx = dx / l * push; h.vz = dz / l * push
    event(E_GUARD, h.x, 1.2f, h.z)
    shake = max(shake, if (heavy) 0.25f else 0.12f)
    repeat(10) { sparks.add(Spark(h.x + sin(h.yaw) * 0.6f, 1.2f, h.z + cos(h.yaw) * 0.6f, (rnd.nextFloat() - 0.5f) * 5f, rnd.nextFloat() * 3f, (rnd.nextFloat() - 0.5f) * 5f, 0.3f, P_SPARK)) }
    if (h.stamina <= 0f) {
        // The guard is broken
        h.stamina = 0f
        h.state = HState.STAGGER; h.t = 0f; h.stunLen = 0.8f
        note("Guard broken!", 0xFFFF9A6A.toInt())
    } else if (h.state == HState.GUARD) h.t = 0f
    return true
}

// ---- the war horn

private fun Hunt.playNote(h: Hunter, n: Int) {
    val k = h.k
    if (k.noteN < 3) { k.notes[k.noteN] = n; k.noteN++ } else { k.notes[0] = k.notes[1]; k.notes[1] = k.notes[2]; k.notes[2] = n }
    for ((i, s) in Arms.SONGS.withIndex()) {
        if (k.noteN < s.notes.size) continue
        var ok = true
        for (j in s.notes.indices) if (k.notes[k.noteN - s.notes.size + j] != s.notes[j]) { ok = false; break }
        if (!ok) continue
        k.noteN = 0
        if ((0 until k.songN).none { k.songs[it] == i }) {
            if (k.songN < 3) { k.songs[k.songN] = i; k.songN++ } else { k.songs[0] = k.songs[1]; k.songs[1] = k.songs[2]; k.songs[2] = i }
            note("Song ready: ${s.name}", 0xFFB8E0FF.toInt())
            event(E_CHARGE_UP, h.x, 1.6f, h.z)
        }
        break
    }
}

/** The songs ready are played: their boosts for the hunter, a ring of sound. */
private fun Hunt.perform(h: Hunter) {
    val k = h.k
    val names = ArrayList<String>()
    for (i in 0 until k.songN) {
        val s = Arms.SONGS[k.songs[i]]
        names.add(s.name)
        if (s.buff == Arms.SONG_HEAL) { h.healLeft += s.amount; h.red = h.maxHp }
        else addBuff(s.buff, s.amount, Arms.SONG_TIME)
    }
    k.songN = 0
    if (names.isNotEmpty()) note(names.joinToString(", "), 0xFFB8E0FF.toInt())
    event(E_ROAR, h.x, 1.5f, h.z)
    repeat(28) { i -> val a = i / 28f * 6.283f; sparks.add(Spark(h.x, 1.4f, h.z, sin(a) * 6f, 0.5f, cos(a) * 6f, 0.5f, P_STAR)) }
}

/** A boost from a song or an extract (replacing the same one if it's already going). */
internal fun Hunt.addBuff(kind: Int, amount: Float, time: Float) {
    buffs.removeAll { it.kind == kind }
    buffs.add(ActiveBuff(kind, amount, time, time))
}

// ---- the vault staff's beetle

private fun Hunt.launchBeetle(h: Hunter) {
    val k = h.k
    k.bug = 1; k.bugT = 0f; k.bugGot = -1; k.bugBeast = null; k.bugPart = -1
    k.bugX = h.x - cos(h.yaw) * 0.3f; k.bugY = 1.3f; k.bugZ = h.z + sin(h.yaw) * 0.3f
    if (locked && lockBeast != null) { k.bugTX = lockX; k.bugTY = lockY; k.bugTZ = lockZ; k.bugBeast = lockBeast; k.bugPart = lockPart }
    else {
        // Toward the nearest part of whatever monster is ahead, or nine metres on
        k.bugTX = h.x + sin(h.yaw) * 9f; k.bugTY = 1.6f; k.bugTZ = h.z + cos(h.yaw) * 9f
        var best = 14f
        for (b in beasts) {
            if (b.mon.state == WState.DEAD || !b.near) continue
            for (i in 0 until b.hsCount) {
                val dx = b.hsX[i] - h.x; val dz = b.hsZ[i] - h.z; val d = sqrt(dx * dx + dz * dz)
                if (d > best || abs(wrapAngle(atan2(dx, dz) - h.yaw)) > 0.6f) continue
                best = d; k.bugTX = b.hsX[i]; k.bugTY = b.hsY[i]; k.bugTZ = b.hsZ[i]; k.bugBeast = b; k.bugPart = b.hsP[i]
            }
        }
    }
    event(E_WING, h.x, 1.3f, h.z)
}

private fun Hunt.updateBeetle(h: Hunter, dt: Float) {
    val k = h.k
    if (weapon.type != Gear.VAULT_STAFF) { k.bug = 0; return }
    val homeX = h.x + cos(h.yaw) * 0.35f; val homeY = h.air + 1.25f; val homeZ = h.z - sin(h.yaw) * 0.35f
    when (k.bug) {
        0 -> { k.bugX = homeX; k.bugY = homeY; k.bugZ = homeZ }
        1 -> {
            k.bugT += dt
            // (it follows the part as the monster moves)
            val b = k.bugBeast
            if (b != null) for (i in 0 until b.hsCount) if (b.hsP[i] == k.bugPart) { k.bugTX = b.hsX[i]; k.bugTY = b.hsY[i]; k.bugTZ = b.hsZ[i]; break }
            val dx = k.bugTX - k.bugX; val dy = k.bugTY - k.bugY; val dz = k.bugTZ - k.bugZ
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            val step = 17f * dt
            if (d <= step + 0.4f || k.bugT > 2.5f) {
                // Arrived: a nip at the part, and its extract
                if (b != null && b.mon.state != WState.DEAD && k.bugPart >= 0 && d < 1.5f) {
                    val was = current
                    use(b)
                    damageBug(k.bugPart, k.bugTX, k.bugTY, k.bugTZ)
                    use(was)
                    k.bugGot = Arms.extractOf(k.bugPart)
                    repeat(8) { sparks.add(Spark(k.bugX, k.bugY, k.bugZ, (rnd.nextFloat() - 0.5f) * 3f, rnd.nextFloat() * 2f, (rnd.nextFloat() - 0.5f) * 3f, 0.4f, P_STAR)) }
                }
                k.bug = 2
            } else { k.bugX += dx / d * step; k.bugY += dy / d * step; k.bugZ += dz / d * step }
        }
        else -> {
            val dx = homeX - k.bugX; val dy = homeY - k.bugY; val dz = homeZ - k.bugZ
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            val step = 19f * dt
            if (d <= step + 0.2f) {
                k.bug = 0
                if (k.bugGot >= 0) giveExtract(k.bugGot)
            } else { k.bugX += dx / d * step; k.bugY += dy / d * step; k.bugZ += dz / d * step }
        }
    }
}

/** An extract brought back: its boost (all three at once last longer and give a little more). */
private fun Hunt.giveExtract(e: Int) {
    val kind = when (e) { Arms.RED -> Economy.B_RED; Arms.WHITE -> Economy.B_WHITE; else -> Economy.B_ORANGE }
    val base = when (e) { Arms.RED -> 0.08f; Arms.WHITE -> 0.15f; else -> 0.12f }
    addBuff(kind, base, Arms.EXTRACT_TIME)
    val all = buff(Economy.B_RED) > 0f && buff(Economy.B_WHITE) > 0f && buff(Economy.B_ORANGE) > 0f
    if (all) {
        for ((kk, b) in listOf(Economy.B_RED to 0.13f, Economy.B_WHITE to 0.2f, Economy.B_ORANGE to 0.17f)) addBuff(kk, b, Arms.EXTRACT_TIME * 1.5f)
        note("Triple extract!", 0xFFFFE08A.toInt())
    } else note(Arms.EXTRACT_NAME[e], when (e) { Arms.RED -> 0xFFFF8A6A.toInt(); Arms.WHITE -> 0xFFF2F2F2.toInt(); else -> 0xFFFFB84A.toInt() })
    event(E_LEVEL, hunter.x, 1.5f, hunter.z)
}

// ---- bows and crossbows

/** Where a shot goes: the part locked on, else the monster ahead (a little help aiming), else straight on. */
private fun Hunt.aimPoint(h: Hunter, out: FloatArray) {
    if (locked) { out[0] = lockX; out[1] = lockY; out[2] = lockZ; return }
    var best = 70f; var found = false
    for (b in beasts) {
        if (b.mon.state == WState.DEAD || !b.near) continue
        for (i in 0 until b.hsCount) {
            val dx = b.hsX[i] - h.x; val dz = b.hsZ[i] - h.z; val d = sqrt(dx * dx + dz * dz)
            if (d > best || abs(wrapAngle(atan2(dx, dz) - h.yaw)) > 0.3f) continue
            best = d; found = true; out[0] = b.hsX[i]; out[1] = b.hsY[i]; out[2] = b.hsZ[i]
        }
    }
    for (c in critters.list) {
        if (c.state == Critter.DEAD) continue
        val dx = c.x - h.x; val dz = c.z - h.z; val d = sqrt(dx * dx + dz * dz)
        if (d > best || abs(wrapAngle(atan2(dx, dz) - h.yaw)) > 0.3f) continue
        best = d; found = true; out[0] = c.x; out[1] = c.kind.height * 0.55f; out[2] = c.z
    }
    if (mode == MODE_TRAIN) { out[0] = Land.YARD[0]; out[1] = 2.0f; out[2] = Land.YARD[1]; return }
    if (!found) { out[0] = h.x + sin(h.yaw) * 40f; out[1] = 1.5f; out[2] = h.z + cos(h.yaw) * 40f }
}

private val aimTmp = FloatArray(3)

/** Fires one bolt toward the aim point (turned by [yawOff] and [pitchOff]). */
internal fun Hunt.fireBolt(h: Hunter, kind: Int, mv: Float, pierce: Int, elem: Float, speed: Float, yawOff: Float, pitchOff: Float) {
    val sx = h.x + sin(h.yaw) * 0.6f; val sy = h.air + 1.45f; val sz = h.z + cos(h.yaw) * 0.6f
    aimPoint(h, aimTmp)
    val dx = aimTmp[0] - sx; val dy = aimTmp[1] - sy; val dz = aimTmp[2] - sz
    val horiz = sqrt(dx * dx + dz * dz).coerceAtLeast(0.01f)
    val yaw = atan2(dx, dz) + yawOff; val pitch = atan2(dy, horiz) + pitchOff
    val grav = if (kind == Bolt.ARROW || kind == Bolt.POWER) 3f else 0f
    // (a touch higher to make up for the fall over the distance)
    val lift = if (grav > 0f) grav * (horiz / speed) * 0.5f / speed else 0f
    val cp = cos(pitch + lift)
    bolts.add(Bolt(sx, sy, sz, sin(yaw) * cp * speed, sin(pitch + lift) * speed, cos(yaw) * cp * speed,
        if (kind == Bolt.PELLET) 0.22f else 1.6f, mv, kind, pierce, elem, grav))
}

private fun Hunt.fireArrows(h: Hunter, level: Int) {
    val n = when (level) { 0 -> 1; 1 -> 2; 2 -> 3; else -> 4 }
    val mv = when (level) { 0 -> 10f; 1 -> 9f; 2 -> 9f; else -> 9.5f }
    for (i in 0 until n) fireBolt(h, Bolt.ARROW, mv, 0, weapon.elemValue * 0.45f, 60f, (i - (n - 1) / 2f) * 0.07f, 0f)
    h.k.carry = min(3, level + 1); h.k.carryT = 0f
    h.stamina = max(-15f, h.stamina - 4f); h.staminaDelay = 0.3f
    event(E_WING, h.x, 1.4f, h.z)
}

private fun Hunt.fireGun(h: Hunter) {
    val k = h.k
    if (k.ammo <= 0) return
    k.ammo--
    val heavy = weapon.type == Gear.HEAVY_XBOW
    when {
        heavy -> fireBolt(h, Bolt.SHOT, 30f, 0, 0f, 85f, 0f, 0f)
        k.ammoType == 1 -> fireBolt(h, Bolt.PIERCE, 7f, 3, 0f, 85f, 0f, 0f)
        k.ammoType == 2 -> for (i in 0 until 5) fireBolt(h, Bolt.PELLET, 5f, 0, 0f, 60f, (i - 2) * 0.09f, (rnd.nextFloat() - 0.5f) * 0.06f)
        k.ammoType == 3 -> fireBolt(h, Bolt.ELEMENT, 6f, 0, weapon.elemValue * 1.1f, 80f, 0f, 0f)
        else -> fireBolt(h, Bolt.SHOT, 13f, 0, 0f, 85f, 0f, 0f)
    }
    event(E_BOOM, h.x + sin(h.yaw) * 0.9f, 1.4f, h.z + cos(h.yaw) * 0.9f)
    val x = h.x + sin(h.yaw) * 1.1f; val z = h.z + cos(h.yaw) * 1.1f
    repeat(5) { sparks.add(Spark(x, 1.45f, z, sin(h.yaw) * 3f + (rnd.nextFloat() - 0.5f), rnd.nextFloat(), cos(h.yaw) * 3f + (rnd.nextFloat() - 0.5f), 0.25f, P_EMBER)) }
    sparks.add(Spark(x, 1.45f, z, 0f, 0.8f, 0f, 0.8f, P_SMOKE))
    shake = max(shake, if (heavy) 0.12f else 0.05f)
}

/** Bolts and arrows in flight: on along their way until they hit something (or fly too far). */
internal fun Hunt.updateBolts(dt: Float) {
    if (bolts.isEmpty()) return
    val it = bolts.iterator()
    val was = current
    while (it.hasNext()) {
        val b = it.next()
        b.life -= dt
        if (b.life <= 0f) { it.remove(); continue }
        val x0 = b.x; val y0 = b.y; val z0 = b.z
        b.vy -= b.gravity * dt
        b.x += b.vx * dt; b.y += b.vy * dt; b.z += b.vz * dt
        if (b.y < 0f) { it.remove(); continue }
        if (boltHits(b, x0, y0, z0)) it.remove()
    }
    use(was)
}

/** What a bolt flying from (x0,y0,z0) to where it is now meets. True when it's spent. */
private fun Hunt.boltHits(b: Bolt, x0: Float, y0: Float, z0: Float): Boolean {
    val sx = b.x - x0; val sy = b.y - y0; val sz = b.z - z0
    val len2 = sx * sx + sy * sy + sz * sz
    fun along(px: Float, py: Float, pz: Float, r: Float): Boolean {
        val t = if (len2 > 1e-6f) (((px - x0) * sx + (py - y0) * sy + (pz - z0) * sz) / len2).coerceIn(0f, 1f) else 0f
        val cx = x0 + sx * t - px; val cy = y0 + sy * t - py; val cz = z0 + sz * t - pz
        return cx * cx + cy * cy + cz * cz <= r * r
    }
    if (mode == MODE_TRAIN) {
        if (along(Land.YARD[0], 2.73f, Land.YARD[1], 0.5f) || along(Land.YARD[0], 1.75f, Land.YARD[1], 0.72f)) {
            val weakHit = along(Land.YARD[0], 2.73f, Land.YARD[1], 0.5f)
            val dmg = b.mv * 1.8f * (if (weakHit) 1f else 0.75f) * (weapon.attack / 100f) * attackBoost()
            trainingHit(dmg, if (weakHit) 2.73f else 1.75f, weakHit)
            return true
        }
        return false
    }
    // A monster's part
    for ((bi, beast) in beasts.withIndex()) {
        if (beast.mon.state == WState.DEAD || !beast.near || beast.hsCount == 0) continue
        for (i in 0 until beast.hsCount) {
            val key = bi * 64 + i
            if (key in b.hit) continue
            if (!along(beast.hsX[i], beast.hsY[i], beast.hsZ[i], beast.hsR[i] + (if (b.kind == Bolt.PELLET) 0.25f else 0.1f))) continue
            b.hit.add(key)
            use(beast)
            val part = beast.hsP[i]
            val zone = hitzone(part)
            var dmg = b.mv * 1.8f * zone * (weapon.attack / 100f) * attackBoost()
            if (b.elem > 0f && weapon.element != Gear.NONE) dmg += b.elem * 0.11f * species.weak[weapon.element] * (0.5f + zone)
            if (mon.state == WState.SLEEP) dmg *= 2f
            boltDamage(dmg, part, beast.hsX[i], beast.hsY[i], beast.hsZ[i], zone >= 0.6f)
            if (b.pierce <= 0) return true
            b.pierce--
        }
    }
    // A small creature
    for (c in critters.list) {
        if (c.state == Critter.DEAD) continue
        if (!along(c.x, c.kind.height * 0.5f, c.z, c.kind.radius + 0.2f)) continue
        critters.hit(c, b.mv * 1.8f * (weapon.attack / 100f) * attackBoost())
        event(E_HIT, c.x, c.kind.height * 0.6f, c.z)
        repeat(4) { sparks.add(Spark(c.x, c.kind.height * 0.6f, c.z, (rnd.nextFloat() - 0.5f) * 4f, rnd.nextFloat() * 3f, (rnd.nextFloat() - 0.5f) * 4f, 0.3f, P_SPARK)) }
        return true
    }
    return false
}

// ---- for the buttons and the gauge on screen

/** What each button would do now, and the weapon's own gauge, for the screen. */
internal fun Hunt.kitHud(out: HudState) {
    val kit = Arms.of(weapon.type)
    if (kit == null) { out.atkName = null; out.spName = null; out.thirdName = null; out.gauge = -1f; out.pips = 0; out.tag = ""; out.hornN = 0; return }
    val h = hunter
    val k = h.k
    val cur = if (h.state == HState.SWING) h.swing else -1
    fun name(btn: Int): String? {
        if (h.state == HState.CHARGE) {
            if (btn == k.chargeBtn) return when (weapon.type) {
                Gear.HEAVY_XBOW -> "SIEGE FIRE"
                Gear.BOW -> "LEVEL ${k.level + 1}"
                Gear.CANNON_LANCE -> arrayOf("SHELL", "CHARGED", "GREAT BLAST")[k.level.coerceIn(0, 2)]
                else -> if (k.level == 0) "CHARGE" else "CHARGE ${arrayOf("", "I", "II", "III")[k.level]}"
            }
            return null
        }
        if (h.state == HState.GUARD) return when (btn) {
            0 -> when (weapon.type) { Gear.LANCE -> if (k.blockT < 0.9f) "COUNTER THRUST" else "GUARD THRUST"; Gear.SWORD_SHIELD -> "SIDE SLASH"; Gear.CANNON_LANCE -> "THRUST"; Gear.BULWARK -> "WEAK SLASH"; else -> null }
            1 -> when (weapon.type) { Gear.CANNON_LANCE -> if (k.shells < 5) "RELOAD" else null; Gear.BULWARK -> "TO AXE"; Gear.SWORD_SHIELD -> "SHIELD BASH"; Gear.GREAT_SWORD -> "WIDE SLASH"; Gear.LANCE -> "HIGH THRUST"; else -> null }
            else -> "GUARD"
        }
        val back = backStickNow
        val p = kitPick(h, btn, cur, back)
        return when (p) {
            Arms.GUARD -> "GUARD"
            Arms.CHARGE -> when (weapon.type) {
                Gear.GREAT_SWORD -> when (k.chargeNext) { 2 -> "STRONG CHARGE"; 3 -> "TRUE CHARGE"; else -> "CHARGE" }
                Gear.HAMMER -> "CHARGE"
                Gear.BOW -> "SHOOT"
                Gear.CANNON_LANCE -> "SHELL"
                Gear.HEAVY_XBOW -> "SIEGE FIRE"
                else -> "CHARGE"
            }
            Arms.NONE -> when {
                weapon.type == Gear.SHIFT_AXE && btn == 2 && !k.sword -> "LOW GAUGE"
                else -> null
            }
            else -> kit.moves.getOrNull(p)?.name?.let { n ->
                when {
                    weapon.type == Gear.DUAL_BLADES && p == 7 -> if (k.fury) "CALM" else "FURY"
                    weapon.type == Gear.LIGHT_XBOW && p == 2 -> "AMMO: ${Arms.AMMO_NAME[(k.ammoType + 1) % Arms.ammoTypes(weapon)]}"
                    weapon.type == Gear.WAR_HORN && p == 3 -> "PERFORM"
                    else -> n
                }
            }
        }
    }
    out.atkName = name(0) ?: ""; out.spName = name(1) ?: ""; out.thirdName = name(2) ?: ""
    out.gauge = -1f; out.pips = 0; out.pipMax = 0; out.tag = ""; out.hornN = 0
    when (weapon.type) {
        Gear.GREAT_SWORD, Gear.HAMMER -> if (h.state == HState.CHARGE) { out.pips = k.level; out.pipMax = 3; out.pipColor = if (k.level >= 3) 0xFFFF6A3A.toInt() else 0xFFFFD24A.toInt(); out.gaugeName = "CHARGE" }
        Gear.DUAL_BLADES -> if (k.fury) { out.tag = "FURY"; out.tagColor = 0xFFFF6A5A.toInt() }
        Gear.WAR_HORN -> {
            out.hornN = k.noteN; for (i in 0 until k.noteN) out.hornNotes[i] = k.notes[i]
            out.pips = k.songN; out.pipMax = 3; out.pipColor = 0xFFB8E0FF.toInt(); out.gaugeName = "SONGS"
        }
        Gear.CANNON_LANCE -> {
            out.pips = k.shells; out.pipMax = 5; out.pipColor = 0xFFFFB84A.toInt(); out.gaugeName = "SHELLS"
            if (k.blastCd <= 0f) { out.tag = "BLAST READY"; out.tagColor = 0xFFFF8A3A.toInt() }
        }
        Gear.SHIFT_AXE -> {
            out.gauge = k.switchG; out.gaugeName = if (k.sword) "SWORD" else "AXE"; out.gaugeColor = if (k.switchG >= 0.3f) 0xFF6AB8FF.toInt() else 0xFF8A8A9A.toInt()
            if (k.ampT > 0f) { out.tag = "AMPED"; out.tagColor = 0xFFFFD27A.toInt() } else { out.pips = (k.amp * 5).toInt(); out.pipMax = 5; out.pipColor = 0xFFFFD27A.toInt() }
        }
        Gear.BULWARK -> {
            out.gauge = k.energy / 100f; out.gaugeName = if (k.axe) "AXE" else "SWORD"; out.gaugeColor = 0xFFFFB84A.toInt()
            out.pips = k.phials; out.pipMax = 5; out.pipColor = 0xFFFF6A3A.toInt()
        }
        Gear.VAULT_STAFF -> {
            out.gaugeName = "EXTRACTS"
            out.pips = (if (buff(Economy.B_RED) > 0f) 1 else 0) + (if (buff(Economy.B_WHITE) > 0f) 1 else 0) + (if (buff(Economy.B_ORANGE) > 0f) 1 else 0)
            out.pipMax = 3; out.pipColor = 0xFFFFE08A.toInt()
        }
        Gear.BOW -> { out.gaugeName = "CHARGE"; out.pips = if (h.state == HState.CHARGE) k.level + 1 else 0; out.pipMax = 4; out.pipColor = 0xFFFFD24A.toInt() }
        Gear.LIGHT_XBOW, Gear.HEAVY_XBOW -> {
            out.pips = k.ammo; out.pipMax = Arms.magazine(weapon.type, k.ammoType); out.pipColor = 0xFFE6DCC8.toInt()
            out.gaugeName = if (weapon.type == Gear.HEAVY_XBOW) "AMMO" else Arms.AMMO_NAME[k.ammoType]
            if (weapon.type == Gear.HEAVY_XBOW) { out.gauge = k.siege / 100f; out.gaugeColor = 0xFFFF8A4A.toInt() }
        }
    }
}
