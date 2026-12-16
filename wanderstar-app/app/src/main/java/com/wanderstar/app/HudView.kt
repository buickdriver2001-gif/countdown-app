package com.wanderstar.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** A copy of what the screen shows, taken on the drawing thread each frame and read by the HUD. */
class HudState {
    var mode = Game.Mode.LANDED
    /** The flying camera's on free look. */
    var freeLook = false
    /** Dying: how far the death screen's come in (0: not dying), its title and the line under it. */
    var deathShown = 0f
    var deathTitle = ""
    var deathLine = ""
    var systemName = ""
    var planetName = ""
    var planetKind = ""
    var weather = ""
    var speed = 0.0
    var altitude = 0.0
    var inAir = false
    var canLand = false
    var canDock = false
    /** The corvette: you can dock in its bay, its helm is yours, or you can call it in. */
    var canBoard = false
    var aboardCv = false
    var canCall = false
    /** Out in space, EXIT climbs out on the tether. */
    var canExit = false
    var spacewalk = false
    var tetherM = 0.0
    var credits = 0
    var cargoUsed = 0
    var cargoCap = 0
    var goal = ""
    var canPulse = false
    /** SUPER PULSE will actually start if tapped. The button is hidden otherwise. */
    var canSuper = false
    var pulsing = false
    var nearShip = false
    /** The button for the place you're standing at ("": none). */
    var placeAct = ""
    var toolBuild = false
    /** The course to another star: on, its name, light years left, seconds left cruising, how strongly cruising, where on screen. */
    var courseOn = false
    var courseName = ""
    var courseLy = 0.0
    var courseEta = 0.0
    var cruise = 0f
    var courseProgress = 0f
    var cMark = FloatArray(5)
    /** The fight: your shield and hull (0..1), flashes when hit, pirates on screen (5 numbers each) with their
     *  shield and hull, which one's locked (-1: none), its lead point, whether your sight's on it, and where your nose points. */
    /** What each marker stands for (a planet's index, or [Game.NAV_STATION]); the pulse drive's target; missile reload (0 ready .. 1). */
    val code = IntArray(16)
    var nav = -1
    var missile = 0f
    var chasing = false
    var shield = 1f
    var hull = 1f
    var shieldHit = 0f
    var hurt = 0f
    var pirates = 0
    /** Wanted: 0..5 stars (fractions fill in), a battleship tracking you, and the battleship here (its mark, turrets left, reactor open). */
    var wanted = 0f
    var hunted = false
    val bsm = FloatArray(5)
    var bsOn = false
    var bsTurrets = 0
    var bsExposed = false
    /** Something's locked on to. */
    var lockOn = false
    /** Survival: hazard protection, life support, health (0..1), what's wearing you down, launch fuel; the scanner's recharge (0 ready .. 1). */
    var hazard = 1f; var life = 1f; var health = 1f; var hazardName = ""; var launchFuel = 1f; var scanCd = 0f
    /** Seconds since the last scan. World markers show while this is under 12. */
    var scanAge = 99f
    /** The analysis visor, while a scan is still showing. */
    var survey = ""
    var surveyNote = ""
    var surveyOn = false
    /** The ship's tank (0..1); a fuel cab can be called; the cab's state (-1 none, else [FuelCab.Phase] ordinal), seconds till it's alongside, how full the fill. */
    var shipFuel = 1f; var fuelRate = 0f; var cabCall = false; var cabPhase = -1; var cabEta = 0f; var cabFill = 0f
    /** A called battleship: -1 none, 0 still jumping in, 1 closing. Seconds until it holds. */
    var cvCall = -1; var cvEta = -1f
    /** Close enough to another pilot to open the trade screen. The mystery scan is still waiting. */
    var canTrade = false
    var mysteryScan = false
    /** The nearest world (for the flight readout out of the air), and how far you are from the star. */
    var nearName = ""
    var starDist = 0.0
    var cabHeld = false
    /** The super pulse is on. */
    var superOn = false
    val pm = FloatArray(20)
    val pShield = FloatArray(4)
    val pHull = FloatArray(4)
    var locked = -1
    var leadOn = false
    val lead = FloatArray(5)
    var onTarget = false
    val nose = FloatArray(5)
    var fuel = 1.0
    var found = 0
    var heat = 0f
    var system = 0
    var warpBlocked = ""
    var visited: Set<Int> = emptySet()
    var count = 0
    val names = arrayOfNulls<String>(16)
    val mx = FloatArray(16); val my = FloatArray(16); val dist = FloatArray(16)
    /** How big the world looks, as a fraction of the screen's height (0 for markers that aren't worlds). */
    val span = FloatArray(16)
    val ax = FloatArray(16); val ay = FloatArray(16)      // which way each planet is across the screen
    val kind = arrayOfNulls<String>(16)

    fun copyFrom(o: HudState) {
        mode = o.mode; freeLook = o.freeLook; deathShown = o.deathShown; deathTitle = o.deathTitle; deathLine = o.deathLine; systemName = o.systemName; planetName = o.planetName; planetKind = o.planetKind; weather = o.weather
        speed = o.speed; altitude = o.altitude; inAir = o.inAir; canLand = o.canLand; canPulse = o.canPulse; canSuper = o.canSuper
        canDock = o.canDock; canBoard = o.canBoard; aboardCv = o.aboardCv; canCall = o.canCall; canExit = o.canExit; spacewalk = o.spacewalk; tetherM = o.tetherM; courseOn = o.courseOn; courseName = o.courseName; courseLy = o.courseLy; courseEta = o.courseEta; cruise = o.cruise; courseProgress = o.courseProgress
        System.arraycopy(o.cMark, 0, cMark, 0, 5); credits = o.credits; cargoUsed = o.cargoUsed; cargoCap = o.cargoCap; goal = o.goal
        pulsing = o.pulsing; nearShip = o.nearShip; placeAct = o.placeAct; toolBuild = o.toolBuild; fuel = o.fuel; found = o.found; heat = o.heat; count = o.count
        system = o.system; warpBlocked = o.warpBlocked; visited = o.visited
        System.arraycopy(o.code, 0, code, 0, 16); nav = o.nav; missile = o.missile; chasing = o.chasing
        shield = o.shield; hull = o.hull; shieldHit = o.shieldHit; hurt = o.hurt; pirates = o.pirates; locked = o.locked; leadOn = o.leadOn; onTarget = o.onTarget
        System.arraycopy(o.pm, 0, pm, 0, 20); System.arraycopy(o.pShield, 0, pShield, 0, 4); System.arraycopy(o.pHull, 0, pHull, 0, 4)
        System.arraycopy(o.lead, 0, lead, 0, 5); System.arraycopy(o.nose, 0, nose, 0, 5)
        wanted = o.wanted; hunted = o.hunted; System.arraycopy(o.bsm, 0, bsm, 0, 5); bsOn = o.bsOn; bsTurrets = o.bsTurrets; bsExposed = o.bsExposed; lockOn = o.lockOn
        hazard = o.hazard; life = o.life; health = o.health; hazardName = o.hazardName; launchFuel = o.launchFuel; scanCd = o.scanCd; scanAge = o.scanAge
        survey = o.survey; surveyNote = o.surveyNote; surveyOn = o.surveyOn
        shipFuel = o.shipFuel; fuelRate = o.fuelRate; cabCall = o.cabCall; cabPhase = o.cabPhase; cabEta = o.cabEta; cabFill = o.cabFill; cvCall = o.cvCall; cvEta = o.cvEta; nearName = o.nearName; starDist = o.starDist; cabHeld = o.cabHeld; superOn = o.superOn
        canTrade = o.canTrade; mysteryScan = o.mysteryScan
        for (i in 0 until count) { names[i] = o.names[i]; mx[i] = o.mx[i]; my[i] = o.my[i]; dist[i] = o.dist[i]; span[i] = o.span[i]; kind[i] = o.kind[i]; ax[i] = o.ax[i]; ay[i] = o.ay[i] }
    }
}

/**
 * The controls and readouts over the game: a thumbstick that appears wherever the left thumb lands, dragging
 * anywhere else on the right to look round, and a few round buttons on the right that change with what you're
 * doing (flying, landed, on foot). Planet markers, where you are and how fast, and a small feed of messages down the left.
 */
@SuppressLint("ViewConstructor")
class HudView(context: Context, private val input: Input, private val actions: (String) -> Unit) : View(context) {
    private val d = resources.displayMetrics.density
    /** Speeds and distances as the player likes them (see [Units]). */
    private fun speedText(mps: Double) = Units.speed(mps)
    private fun distText(m: Double) = Units.dist(m)
    val state = HudState()
    private val shown = HudState()
    /** A world you tapped, so its marker is up. -2: none. Tracking is separate (the gold target). */
    private var peek = -2
    private var peekSys = -1
    private val mysteryR = RectF()
    @Volatile var hidden = false
    /** Turns look-drag pixels into how far the view turns (settings). */
    @Volatile var lookSpeed = 1f
    @Volatile var invertPitch = false
    /** The thumbstick's reach (dp; settings). */
    @Volatile var stickR = 58f
    /** Your own arrangement (settings): the stick on the right and the buttons on the left, the buttons' size. */
    var stickRight = false
        set(v) { field = v; place() }
    var buttonScale = 1f
        set(v) { field = v; place() }
    /** Buttons you've moved: spot -> where (fractions across and down the screen). */
    private val custom = HashMap<String, FloatArray>()
    /** Arranging the buttons (from the settings): drag them about, then DONE. */
    var editing = false; private set
    /** Called when you tap DONE while arranging. */
    var onEditDone: (() -> Unit)? = null
    private var dragSpot: String? = null; private var dragId = -1; private var dragDx = 0f; private var dragDy = 0f
    private val doneRect = RectF(); private val resetRect = RectF()
    // Where and when each finger came down (to tell a tap on a marker from a drag)
    private val downAt = HashMap<Int, FloatArray>()

    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 13 * d; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); setShadowLayer(3 * d, 0f, 0f, Color.argb(160, 0, 0, 0)) }
    private val small = Paint(text).apply { textSize = 11 * d; alpha = 210 }
    private val big = Paint(text).apply { textSize = 17 * d; typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD); letterSpacing = 0.16f }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 10.5f * d; textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD); letterSpacing = 0.12f }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.6f * d; color = Color.WHITE }
    /** The interface's accent: a cool cyan, with a soft glow. */
    private val CYAN = Color.rgb(110, 228, 255)
    private val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f * d; color = CYAN; setShadowLayer(4 * d, 0f, 0f, Color.argb(150, 80, 200, 255)) }
    private val mono = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(200, 240, 255); textSize = 10.5f * d; typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD); letterSpacing = 0.14f; setShadowLayer(3 * d, 0f, 0f, Color.argb(160, 0, 0, 0)) }
    private val path = android.graphics.Path()

    private class Btn(val id: String, var label: String, val hold: Boolean, var x: Float = 0f, var y: Float = 0f, var r: Float = 0f, var on: Boolean = true)
    private val buttons = ArrayList<Btn>()
    private var layoutSig = ""
    private val held = HashMap<Int, Btn>()           // pointer -> button it's holding
    private var stickId = -1; private var stickX = 0f; private var stickY = 0f; private var stickDx = 0f; private var stickDy = 0f
    private var lookId = -1; private var lookLastX = 0f; private var lookLastY = 0f

    /** Kept so the rest of the game can report events. Nothing is drawn: the feed covered the scan button. */
    fun message(@Suppress("UNUSED_PARAMETER") m: String) {}

    private fun layoutButtons() {
        val s = shown
        val want = ArrayList<Btn>()
        // (dying: no buttons at all, and any held let go)
        if (s.deathShown > 0f) {} else when (s.mode) {
            Game.Mode.FLY -> {
                want.add(Btn("fire", "FIRE", true))
                want.add(Btn("missile", "MISSILE", false))
                if (s.pirates > 0 || s.bsOn || s.lockOn) want.add(Btn("lock", if (s.lockOn) "UNLOCK" else "LOCK", false))
                want.add(Btn("boost", "BOOST", true)); want.add(Btn("brake", "BRAKE", true))
                if (s.canPulse || s.pulsing) want.add(Btn("pulse", if (s.pulsing) "STOP\nPULSE" else "PULSE", false))
                // A course set to another star (or galaxy): one tap lines up and crosses the light years
                if (s.canSuper || s.superOn) want.add(Btn("superpulse", if (s.superOn) "STOP\nSUPER" else "SUPER\nPULSE", false))
                if (s.canLand) want.add(Btn("land", "LAND", false))
                if (s.canTrade) want.add(Btn("trade", "TRADE", false))
                if (s.canDock) want.add(Btn("dock", "DOCK", false))
                if (s.aboardCv) want.add(Btn("cvlaunch", "LAUNCH", false))
                else if (s.canBoard) want.add(Btn("cvdock", "BOARD", false))
                else if (s.canCall) want.add(Btn("cvcall", "CALL\nBATTLESHIP", false))
                if (s.cabCall) want.add(Btn("cab", "FUEL\nCAB", false))
                want.add(Btn("scan", "SCAN", false))
                want.add(Btn("cam", if (s.freeLook) "FREE\nLOOK" else "CAM", false))
            }
            Game.Mode.DOCKED -> { want.add(Btn("station", "STATION", false)); want.add(Btn("undock", "UNDOCK", false)) }
            Game.Mode.LANDED -> {
                want.add(Btn("takeoff", "TAKE\nOFF", false)); want.add(Btn("exit", "GET\nOUT", false))
                if (s.shipFuel < 0.97f) want.add(Btn("refuel", "REFUEL", false))
            }
            Game.Mode.WALK -> {
                if (s.spacewalk) {
                    want.add(Btn("jet", "THRUST", true))
                    want.add(Btn("run", "FAST", true))
                    if (s.nearShip) want.add(Btn("board", "BOARD", false))
                } else {
                    want.add(Btn("fire", if (s.toolBuild) "BUILD" else "DIG", true))
                    want.add(Btn("jet", "JETPACK", true)); want.add(Btn("run", "RUN", true))
                    want.add(Btn("swap", if (s.toolBuild) "SWITCH\nTO DIG" else "SWITCH\nTO BUILD", false))
                    if (s.nearShip) want.add(Btn("board", "BOARD", false))
                    if (s.placeAct.isNotEmpty()) want.add(Btn("place", s.placeAct, false))
                    if (s.canTrade) want.add(Btn("trade", "TRADE", false))
                    want.add(Btn("scan", "SCAN", false))
                }
            }
            else -> {}
        }
        if (s.deathShown <= 0f) { want.add(Btn("map", "MAP", false)); want.add(Btn("pause", "MENU", false)) }
        val sig = want.joinToString { it.id + it.label }
        if (sig == layoutSig) return
        layoutSig = sig
        // A button still wanted keeps its place (and stays held if it is); one no longer wanted lets go
        for ((k, b) in want.withIndex()) {
            val old = buttons.firstOrNull { it.id == b.id }
            if (old != null) { old.label = b.label; want[k] = old }
        }
        val gone = held.entries.filter { it.value !in want }
        for (g in gone) { if (g.value.hold) setHeld(g.value.id, false); held.remove(g.key) }
        buttons.clear(); buttons.addAll(want)
        place()
    }

    private fun place() {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f) return
        val r = 33 * d * buttonScale
        // Each button has its spot (one for flying, one on foot and so on, sharing places); the main action first
        val taken = BooleanArray(SPOTS)
        for (b in buttons) {
            if (b.id in TOP) continue
            var k = SPOT_OF[b.id] ?: 5
            if (k !in 0 until SPOTS) k = 5
            if (taken[k]) {
                var free = -1
                for (step in 1..SPOTS) {
                    val i = (k + step) % SPOTS
                    if (!taken[i]) { free = i; break }
                }
                if (free >= 0) k = free
            }
            taken[k] = true
            val p = spotPos("s$k", w, h)
            b.x = p[0]; b.y = p[1]; b.r = if (k == 0) r * 1.12f else r * 0.92f
        }
        for (id in TOP) buttons.firstOrNull { it.id == id }?.let { val p = spotPos(id, w, h); it.x = p[0]; it.y = p[1]; it.r = 19 * d }
        keepClear(w, h)
    }

    /** A short screen stacks the upper buttons on CAM, MAP and MENU. Drop them, then step them left until they clear. */
    private fun keepClear(w: Float, h: Float) {
        val gap = 8f * d
        val ceiling = 56f * d
        fun overlaps(a: Btn, b: Btn) = hypot(a.x - b.x, a.y - b.y) < a.r + b.r + gap
        for (b in buttons) {
            if (b.id in TOP) continue
            if (b.y - b.r < ceiling) b.y = ceiling + b.r
        }
        repeat(buttons.size) {
            var moved = false
            for (a in buttons) {
                if (a.id in TOP) continue
                for (b in buttons) {
                    if (a === b || !overlaps(a, b)) continue
                    val need = a.r + b.r + gap
                    if (b.id in TOP) a.y = b.y + need
                    else if (a.y <= b.y) a.x = b.x - need
                    moved = true
                }
            }
            if (!moved) return@repeat
        }
        for (b in buttons) {
            if (b.id in TOP) continue
            b.x = b.x.coerceIn(b.r, max(b.r, w - b.r))
            b.y = b.y.coerceIn(ceiling + b.r, max(b.r, h - b.r))
        }
    }

    /** Where a spot is: where you put it, or its usual place (both mirrored if the stick's on the right). */
    private fun spotPos(key: String, w: Float, h: Float): FloatArray {
        val top = key in TOP
        val r = if (top) 19 * d else 33 * d * buttonScale * (if (key == "s0") 1.12f else 0.92f)
        val c = custom[key]
        var x: Float; var y: Float
        if (c != null) { x = c[0] * w; y = c[1] * h }
        else when (key) {
            "map" -> { x = w - 78 * d; y = 30 * d }
            "pause" -> { x = w - 30 * d; y = 30 * d }
            "cam" -> { x = w - 126 * d; y = 30 * d }
            else -> { val sp = DEFAULT_SPOTS[key.removePrefix("s").toIntOrNull()?.coerceIn(0, SPOTS - 1) ?: 0]; x = w - sp[0] * d; y = h - sp[1] * d }
        }
        if (stickRight && !top) x = w - x
        return floatArrayOf(x.coerceIn(r, max(r, w - r)), y.coerceIn(r, max(r, h - r)))
    }

    /** The arrangement as text for saving ("" when everything's in its usual place). */
    fun layoutText(): String = custom.entries.joinToString(";") { "${it.key}:${"%.4f".format(java.util.Locale.US, it.value[0])},${"%.4f".format(java.util.Locale.US, it.value[1])}" }

    /** Restores a saved arrangement (anything unreadable is left in its usual place). */
    fun loadLayout(t: String) {
        custom.clear()
        for (part in t.split(';')) {
            val kv = part.split(':'); if (kv.size != 2) continue
            val xy = kv[1].split(','); if (xy.size != 2) continue
            val x = xy[0].toFloatOrNull() ?: continue; val y = xy[1].toFloatOrNull() ?: continue
            if (kv[0] !in EDIT_SPOTS || x.isNaN() || y.isNaN()) continue
            custom[kv[0]] = floatArrayOf(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
        }
        place()
    }

    fun startEditing() { releaseAll(); dragSpot = null; dragId = -1; editing = true; invalidate() }
    fun stopEditing() { editing = false; dragSpot = null; dragId = -1; place(); invalidate() }

    /** The arranging screen: every spot, labelled with the buttons that use it, to drag about. */
    private fun drawEditor(c: Canvas, w: Float, h: Float) {
        fill.color = Color.argb(120, 0, 6, 14); c.drawRect(0f, 0f, w, h, fill)
        // Where the stick goes
        val sx = if (stickRight) w - 90 * d else 90 * d
        line.alpha = 70; c.drawCircle(sx, h - 90 * d, stickR * d, line)
        small.alpha = 160; small.textAlign = Paint.Align.CENTER
        c.drawText("STICK AREA", sx, h - 90 * d + 4 * d, small); small.textAlign = Paint.Align.LEFT
        for (key in EDIT_SPOTS) {
            val p = spotPos(key, w, h)
            val top = key in TOP
            val r = if (top) 19 * d else 33 * d * buttonScale * (if (key == "s0") 1.12f else 0.92f)
            hexagon(p[0], p[1], r)
            val drag = key == dragSpot
            fill.color = if (drag) Color.argb(170, 60, 170, 230) else Color.argb(120, 4, 14, 28)
            c.drawPath(path, fill)
            accent.alpha = 255; c.drawPath(path, accent)
            val lines = SPOT_NAMES[key]!!.split('\n')
            label.textSize = (if (top) 8.5f else 9f) * d
            for ((li, ln) in lines.withIndex()) c.drawText(ln, p[0], p[1] + label.textSize * (0.36f + (li - (lines.size - 1) / 2f) * 1.1f), label)
        }
        // The heading and its two buttons, top middle
        val cx = w / 2
        big.textAlign = Paint.Align.CENTER; big.textSize = 15 * d
        c.drawText("ARRANGE BUTTONS", cx, 34 * d, big)
        big.textAlign = Paint.Align.LEFT; big.textSize = 17 * d
        mono.textAlign = Paint.Align.CENTER; mono.textSize = 10 * d; mono.alpha = 220
        c.drawText("DRAG A BUTTON TO MOVE IT  ·  EACH SPOT HOLDS A FLYING BUTTON AND AN ON-FOOT ONE", cx, 54 * d, mono)
        mono.textAlign = Paint.Align.LEFT
        resetRect.set(cx - 128 * d, 66 * d, cx - 8 * d, 100 * d)
        doneRect.set(cx + 8 * d, 66 * d, cx + 128 * d, 100 * d)
        for ((rr, t) in listOf(resetRect to "RESET", doneRect to "DONE")) {
            fill.color = if (t == "DONE") Color.argb(220, 30, 120, 170) else Color.argb(170, 8, 20, 38); c.drawRect(rr, fill)
            accent.alpha = 230; c.drawRect(rr, accent)
            label.textSize = 12 * d; c.drawText(t, rr.centerX(), rr.centerY() + 4 * d, label)
        }
    }

    private fun editTouch(e: MotionEvent) {
        val i = e.actionIndex
        val w = width.toFloat(); val h = height.toFloat()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (dragId >= 0) return
                val x = e.getX(i); val y = e.getY(i)
                if (doneRect.contains(x, y)) { stopEditing(); onEditDone?.invoke(); return }
                if (resetRect.contains(x, y)) { custom.clear(); place(); return }
                var best: String? = null; var bd = 44 * d
                for (key in EDIT_SPOTS) { val p = spotPos(key, w, h); val dd = hypot(x - p[0], y - p[1]); if (dd < bd) { bd = dd; best = key } }
                if (best != null) {
                    val p = spotPos(best, w, h)
                    dragSpot = best; dragId = e.getPointerId(i); dragDx = p[0] - x; dragDy = p[1] - y
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val key = dragSpot ?: return
                val pi = e.findPointerIndex(dragId); if (pi < 0) return
                var x = e.getX(pi) + dragDx; val y = e.getY(pi) + dragDy
                // (kept as if the stick were on the left, so swapping sides mirrors it too)
                if (stickRight && key !in TOP) x = w - x
                custom[key] = floatArrayOf((x / w).coerceIn(0f, 1f), (y / h).coerceIn(0f, 1f))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                if (e.actionMasked == MotionEvent.ACTION_CANCEL || e.getPointerId(i) == dragId) { dragSpot = null; dragId = -1; place() }
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { place() }

    override fun onDraw(c: Canvas) {
        // The latest copy of the game's state (written on the drawing thread)
        synchronized(state) { shown.copyFrom(state) }
        layoutButtons()
        if (editing) { drawEditor(c, width.toFloat(), height.toFloat()); postInvalidateOnAnimation(); return }
        if (hidden) { postInvalidateOnAnimation(); return }
        val s = shown
        val w = width.toFloat(); val h = height.toFloat()
        if (s.deathShown > 0.001f) { deathScreen(c, s, w, h); postInvalidateOnAnimation(); return }
        // Markers stay hidden until a scan, except the one you're tracking: that one stays, on screen or as an arrow.
        if (s.system != peekSys) { peek = -2; peekSys = s.system }
        val markCount = if (s.mode == Game.Mode.DOCKED) 0 else s.count
        for (i in 0 until markCount) {
            if (!markShown(s, i)) continue
            val x = s.mx[i] * w; val y = s.my[i] * h
            val targeted = s.code[i] == s.nav && s.nav >= 0
            if (x.isNaN() || x < 0 || x > w || y < 0 || y > h) {
                if (targeted || s.names[i] == "Your ship" || s.names[i] == "Wormhole" || s.names[i] == "Leviathan" || (s.mode == Game.Mode.FLY && !s.inAir) || (s.mode == Game.Mode.WALK && s.names[i] == SHIP_MARK)) {
                    if (targeted) accent.color = Color.rgb(255, 205, 110)
                    edgeArrow(c, w, h, s.ax[i], s.ay[i], (if (targeted) "TARGET · " else "") + (s.names[i] ?: ""))
                    accent.color = CYAN
                }
                continue
            }
            if (targeted) accent.color = Color.rgb(255, 205, 110)
            accent.alpha = 230
            brackets(c, x, y, if (targeted) 14 * d else 10 * d)
            if (targeted) {
                mono.textSize = 9 * d; mono.alpha = 240; mono.color = Color.rgb(255, 205, 110)
                c.drawText("TARGET", x + 16 * d, y - 16 * d, mono); mono.color = Color.rgb(200, 240, 255)
                accent.color = CYAN
            }
            val dist = distText(s.dist[i].toDouble())
            mono.alpha = 235; mono.textSize = 11 * d
            var nameY = y - 2 * d
            var kindY = y + 10 * d
            if (overGauges(x + 40 * d, nameY, w, h)) {
                nameY = h - 122 * d
                kindY = nameY + 12 * d
            }
            c.drawText((s.names[i] ?: "").uppercase(), x + 16 * d, nameY, mono)
            mono.alpha = 170; mono.textSize = 9.5f * d
            c.drawText("${(s.kind[i] ?: "").uppercase()} · $dist", x + 16 * d, kindY, mono)
        }
        // The course to another star
        if (s.courseOn && (s.mode == Game.Mode.FLY) && !s.inAir) {
            val x = s.cMark[0] * w; val y = s.cMark[1] * h
            val label = "${s.courseName.uppercase()} · ${lyShort(s.courseLy)}"
            if (x.isNaN() || x < 0 || x > w || y < 0 || y > h) edgeArrow(c, w, h, s.cMark[3], s.cMark[4], "COURSE · " + s.courseName)
            else {
                accent.color = Color.rgb(255, 205, 110); accent.alpha = 230
                brackets(c, x, y, 13 * d)
                accent.color = CYAN
                mono.alpha = 240; mono.textSize = 11 * d
                c.drawText("COURSE  $label", x + 18 * d, y + 4 * d, mono)
            }
        }
        // Where you are: a panel top left with a lit edge
        fill.color = Color.argb(70, 4, 12, 24)
        val panelH = if (s.goal.isNotEmpty()) 100 * d else 84 * d
        path.reset(); path.moveTo(8 * d, 8 * d); path.lineTo(250 * d, 8 * d); path.lineTo(236 * d, 8 * d + panelH); path.lineTo(8 * d, 8 * d + panelH); path.close()
        c.drawPath(path, fill)
        accent.alpha = 220
        c.drawLine(8 * d, 10 * d, 8 * d, 6 * d + panelH, accent)
        c.drawLine(8 * d, 8 * d, 60 * d, 8 * d, accent)
        var ty = 27 * d
        c.drawText((if (s.planetName.isNotEmpty()) s.planetName else s.systemName).uppercase(), 16 * d, ty, big); ty += 16 * d
        mono.alpha = 200; mono.textSize = 10 * d
        c.drawText((if (s.planetName.isNotEmpty()) "${s.planetKind} · ${s.systemName}" else "Star system").uppercase(), 16 * d, ty, mono); ty += 14 * d
        if (s.mode == Game.Mode.WALK && s.weather.isNotEmpty()) c.drawText(s.weather.uppercase(), 16 * d, ty, mono)
        else c.drawText("FOUND ${s.found} WORLDS", 16 * d, ty, mono)
        ty += 14 * d
        mono.alpha = 220
        c.drawText("%,d CR   ·   CARGO %d/%d".format(s.credits, s.cargoUsed, s.cargoCap), 16 * d, ty, mono)
        if (s.goal.isNotEmpty()) { ty += 15 * d; mono.color = Color.rgb(255, 210, 120); c.drawText("◆ ${s.goal.uppercase()}", 16 * d, ty, mono); mono.color = Color.rgb(200, 240, 255) }
        if (s.surveyOn && s.survey.isNotEmpty()) {
            val x = 8 * d
            val top = 8 * d + panelH + 8 * d
            val pw = 242 * d
            val ph = 54 * d
            fill.color = Color.argb(160, 4, 22, 18)
            c.drawRect(x, top, x + pw, top + ph, fill)
            val green = Color.rgb(130, 255, 196)
            accent.color = green; accent.alpha = 230
            c.drawLine(x, top, x + 16 * d, top, accent)
            c.drawLine(x, top, x, top + 14 * d, accent)
            c.drawLine(x + pw, top + ph, x + pw - 16 * d, top + ph, accent)
            c.drawLine(x + pw, top + ph, x + pw, top + ph - 14 * d, accent)
            mono.color = green; mono.alpha = 230; mono.textSize = 9 * d
            c.drawText("ANALYSIS", x + 10 * d, top + 14 * d, mono)
            mono.color = Color.WHITE; mono.textSize = 11 * d
            c.drawText(s.survey, x + 10 * d, top + 30 * d, mono)
            mono.color = Color.rgb(255, 214, 120); mono.textSize = 10 * d
            c.drawText(s.surveyNote, x + 10 * d, top + 44 * d, mono)
            accent.color = CYAN
            mono.color = Color.rgb(200, 240, 255)
        }
        // Flight readout, bottom middle: speed and height in brackets; the cruise's progress when crossing to a star
        if (s.mode == Game.Mode.FLY || s.mode == Game.Mode.WARP) {
            val cx = w / 2; val by = h - 26 * d
            val sp = speedText(s.speed)
            // Height in the air (or low over an airless world); out in space, the nearest world and how far off it is
            val dist = distText(s.altitude)
            val where = when {
                s.inAir || s.altitude < 3000 -> "HEIGHT $dist"
                s.nearName.isNotEmpty() -> "${s.nearName.uppercase()} $dist"
                else -> ""
            }
            val fromStar = if (s.inAir || s.altitude < 3000) "" else "STAR ${distText(s.starDist)}"
            val txt = if (s.superOn && s.courseOn) "SUPER PULSE  ·  ${lyShort(s.courseLy)} TO ${s.courseName.uppercase()}  ·  %d:%02d".format((s.courseEta / 60).toInt(), (s.courseEta % 60).toInt())
                else if (s.cruise > 0.05f) "CRUISE  ·  ${lyShort(s.courseLy)} TO ${s.courseName.uppercase()}  ·  %d:%02d".format((s.courseEta / 60).toInt(), (s.courseEta % 60).toInt())
                else "SPEED $sp" + (if (where.isNotEmpty()) "      $where" else "") + (if (fromStar.isNotEmpty()) "      $fromStar" else "") + (if (s.superOn) "      SUPER PULSE" else if (s.pulsing) "      PULSE DRIVE ON" else "")
            mono.textSize = 11 * d; mono.alpha = 235
            mono.textAlign = Paint.Align.CENTER
            val tw = mono.measureText(txt) / 2 + 16 * d
            fill.color = Color.argb(70, 4, 12, 24)
            c.drawRect(cx - tw, by - 15 * d, cx + tw, by + 7 * d, fill)
            accent.alpha = 200
            c.drawLine(cx - tw, by - 15 * d, cx - tw, by + 7 * d, accent); c.drawLine(cx - tw, by - 15 * d, cx - tw + 8 * d, by - 15 * d, accent)
            c.drawLine(cx + tw, by - 15 * d, cx + tw, by + 7 * d, accent); c.drawLine(cx + tw, by + 7 * d, cx + tw - 8 * d, by + 7 * d, accent)
            c.drawText(txt, cx, by, mono)
            mono.textAlign = Paint.Align.LEFT
            if (s.cruise > 0.05f) {
                val pw = tw * 2 - 16 * d
                fill.color = Color.argb(90, 80, 200, 255)
                c.drawRect(cx - pw / 2, by + 11 * d, cx - pw / 2 + pw * s.courseProgress.coerceIn(0f, 1f), by + 13 * d, fill)
            }
        }
        // Middle: a small dot on foot, to aim the tool
        if (s.mode == Game.Mode.WALK) {
            fill.color = Color.argb(170, 170, 240, 255); c.drawCircle(w / 2, h / 2, 2.2f * d, fill)
            accent.alpha = 110; c.drawCircle(w / 2, h / 2, 8 * d, accent)
            if (s.spacewalk) {
                mono.textAlign = Paint.Align.CENTER
                mono.textSize = 11 * d
                mono.color = if (s.tetherM > 92.0) Color.rgb(255, 170, 90) else Color.rgb(140, 220, 255)
                mono.alpha = 230
                c.drawText("TETHER ${s.tetherM.toInt()} / 100 m", w / 2, h - 28 * d, mono)
                mono.textAlign = Paint.Align.LEFT
                mono.color = Color.rgb(205, 240, 255)
                mono.alpha = 255
            }
        }
        if (s.mode == Game.Mode.FLY || s.mode == Game.Mode.WALK || s.mode == Game.Mode.LANDED) mysteryButton(c, s, w, h)
        else mysteryR.setEmpty()
        // Thumbstick
        if (stickId >= 0) {
            line.alpha = 90; c.drawCircle(stickX, stickY, stickR * d, line)
            fill.color = Color.argb(110, 255, 255, 255); c.drawCircle(stickX + stickDx, stickY + stickDy, 22 * d, fill)
        } else if (s.mode != Game.Mode.WARP) {
            small.alpha = 90
            val hint = if (s.mode == Game.Mode.WALK) "move" else if (s.mode == Game.Mode.FLY) "steer" else ""
            c.drawText(hint, if (stickRight) w - 34 * d - small.measureText(hint) else 34 * d, h - 30 * d, small)
        }
        if (s.mode == Game.Mode.FLY) combatHud(c, s, w, h)
        if (s.wanted > 0.05f || s.hunted || s.bsOn) wantedHud(c, s, w, h)
        if (s.mode == Game.Mode.WALK || s.mode == Game.Mode.LANDED) survivalHud(c, s, w, h)

        // Buttons: hexagons with a lit edge (filled when held)
        for (b in buttons) {
            val down = held.values.contains(b)
            hexagon(b.x, b.y, b.r)
            // (CAM lit while it's on free look)
            fill.color = if (down) Color.argb(160, 60, 170, 230) else if (b.id == "cam" && s.freeLook) Color.argb(120, 40, 130, 190) else Color.argb(80, 4, 14, 28)
            c.drawPath(path, fill)
            accent.alpha = if (down) 255 else 170
            c.drawPath(path, accent)
            hexagon(b.x, b.y, b.r * 0.82f)
            line.alpha = 40; line.strokeWidth = 1f * d
            c.drawPath(path, line)
            line.strokeWidth = 1.6f * d
            label.textSize = (if (b.r < 22 * d) 9.5f else 10.5f) * d
            if (b.id == "missile" && s.missile > 0.001f) {
                // Reloading: dimmed, with the time left sweeping round
                fill.color = Color.argb(150, 0, 0, 0); c.drawPath(path, fill)
                accent.alpha = 255
                c.drawArc(RectF(b.x - b.r * 0.7f, b.y - b.r * 0.7f, b.x + b.r * 0.7f, b.y + b.r * 0.7f), -90f, -360f * s.missile, false, accent)
            }
            val lines = b.label.split('\n')
            val base = (if (b.r < 22 * d) 8.5f else 10.5f) * d
            val maxW = b.r * 1.55f
            for ((li, ln) in lines.withIndex()) {
                label.letterSpacing = if (ln.length > 6) 0.02f else 0.12f
                label.textSize = base
                while (label.measureText(ln) > maxW && label.textSize > 6.5f * d) label.textSize *= 0.92f
                c.drawText(ln, b.x, b.y + label.textSize * (0.36f + (li - (lines.size - 1) / 2f) * 1.05f), label)
            }
            label.letterSpacing = 0.12f
        }
        // Jetpack fuel
        if (s.mode == Game.Mode.WALK) {
            val jb = buttons.firstOrNull { it.id == "jet" }
            val jx = jb?.x ?: (w - 62 * d); val jy = (jb?.y ?: (h - 70 * d)) - (jb?.r ?: 33 * d) - 12 * d
            val bw = 46 * d
            fill.color = Color.argb(80, 0, 0, 0); c.drawRoundRect(RectF(jx - bw / 2, jy, jx + bw / 2, jy + 5 * d), 3 * d, 3 * d, fill)
            fill.color = Color.argb(200, 120, 200, 255); c.drawRoundRect(RectF(jx - bw / 2, jy, jx - bw / 2 + bw * s.fuel.toFloat(), jy + 5 * d), 3 * d, 3 * d, fill)
        }
        postInvalidateOnAnimation()
    }

    private val deathBig = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD); letterSpacing = 0.14f
        setShadowLayer(10 * d, 0f, 0f, Color.argb(200, 0, 0, 0))
    }
    private val deathSmall = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); letterSpacing = 0.08f
        setShadowLayer(4 * d, 0f, 0f, Color.argb(200, 0, 0, 0))
    }

    /** Dying: nothing but a dark band across the middle, the title settling into it, and a line underneath. */
    private fun deathScreen(c: Canvas, s: HudState, w: Float, h: Float) {
        val a = s.deathShown
        val cy = h * 0.46f
        fill.color = Color.argb((150 * a).toInt(), 0, 0, 0)
        c.drawRect(0f, cy - 44 * d, w, cy + 40 * d, fill)
        // (the title arrives a moment later, settling from a little larger)
        val t = ((a - 0.25f) / 0.75f).coerceIn(0f, 1f)
        if (t > 0f) {
            deathBig.textSize = 40 * d * (1.12f - 0.12f * t) * kotlin.math.min(1f, w / (520 * d))
            deathBig.color = Color.argb((255 * t).toInt(), 205, 32, 28)
            c.drawText(s.deathTitle, w / 2, cy + 6 * d, deathBig)
            deathSmall.textSize = 13 * d
            deathSmall.color = Color.argb((225 * t).toInt(), 225, 225, 225)
            c.drawText(s.deathLine, w / 2, cy + 30 * d, deathSmall)
        }
    }

    private fun edgeArrow(c: Canvas, w: Float, h: Float, dx: Float, dy: Float, name: String) {
        // On an oval just inside the screen's edge: a double chevron pointing outward.
        // The bottom is kept above the fuel, shield and hull, and the right side stays clear of the buttons.
        val topInset = 64f * d
        val botInset = if (shown.mode == Game.Mode.FLY || shown.mode == Game.Mode.WARP) 118f * d else 52f * d
        val leftInset = 40f * d
        val rightInset = 150f * d
        val ix = if (dx >= 0f) rightInset else leftInset
        val iy = if (dy >= 0f) botInset else topInset
        var x = w / 2 + dx * (w / 2 - ix)
        var y = h / 2 + dy * (h / 2 - iy)
        val gaugeTop = h - 112f * d
        if (overGauges(x, y, w, h)) y = gaugeTop
        y = clearWanted(x, y, w)
        val sz = 8 * d
        accent.alpha = 210
        for (k in 0..1) {
            val o = k * 6 * d
            val px = x + dx * o; val py = y + dy * o
            path.reset()
            path.moveTo(px - dx * sz * 0.6f - dy * sz * 0.8f, py - dy * sz * 0.6f + dx * sz * 0.8f)
            path.lineTo(px + dx * sz * 0.5f, py + dy * sz * 0.5f)
            path.lineTo(px - dx * sz * 0.6f + dy * sz * 0.8f, py - dy * sz * 0.6f - dx * sz * 0.8f)
            c.drawPath(path, accent)
        }
        mono.alpha = 200; mono.textSize = 9.5f * d
        mono.textAlign = Paint.Align.CENTER
        var lx = x - dx * 26 * d
        var ly = y - dy * 18 * d + 4 * d
        if (overGauges(lx, ly, w, h)) ly = gaugeTop - 6 * d
        ly = clearWanted(lx, ly, w)
        c.drawText(name.uppercase(), lx, ly, mono)
        mono.textAlign = Paint.Align.LEFT
    }

    /** The wanted stars sit top middle. Marks must not be written through them. */
    private fun clearWanted(x: Float, y: Float, w: Float): Float {
        val on = shown.wanted > 0.05f || shown.hunted || shown.bsOn
        if (!on) return y
        val bottom = 78f * d
        return if (y < bottom && x > w / 2 - 170f * d && x < w / 2 + 170f * d) bottom else y
    }

    /** The fuel, shield and hull sit in the bottom middle. Marks must not be written through them. */
    private fun overGauges(x: Float, y: Float, w: Float, h: Float): Boolean {
        if (shown.mode != Game.Mode.FLY && shown.mode != Game.Mode.WARP) return false
        return y > h - 108f * d && x > w / 2 - 250f * d && x < w / 2 + 190f * d
    }

    private val RED = Color.rgb(255, 90, 70)

    /** Shield and hull bars, pirates' markers and health, the lock and its lead ring, the nose sight, and hit flashes. */
    /** Top middle: how wanted you are (five stars), and the battleship: its marker, or the warning that one's tracking you. */
    private fun wantedHud(c: Canvas, s: HudState, w: Float, h: Float) {
        val cx = w / 2; val y = 26 * d
        val full = s.wanted.toInt(); val part = s.wanted - full
        mono.textSize = 9 * d; mono.alpha = 230; mono.color = RED; mono.textAlign = Paint.Align.CENTER
        c.drawText("WANTED", cx, y - 9 * d, mono)
        for (k in 0 until Combat.MAX_STARS) {
            val sx = cx + (k - 2) * 19 * d
            star(sx, y + 4 * d, 7.5f * d)
            if (k < full) { fill.color = Color.rgb(255, 90, 70); c.drawPath(path, fill) }
            else if (k == full && part > 0.02f) { fill.color = Color.argb((60 + 150 * part).toInt(), 255, 90, 70); c.drawPath(path, fill) }
            line.alpha = 170; line.color = Color.rgb(255, 140, 120); line.strokeWidth = 1.2f * d; c.drawPath(path, line)
            line.color = Color.WHITE; line.strokeWidth = 1.6f * d
        }
        val note = when {
            s.bsOn && s.bsExposed -> "BATTLESHIP: REACTOR SHIELD DOWN, HIT ITS CORE"
            s.bsOn -> "BATTLESHIP: ${s.bsTurrets} TURRETS LEFT"
            s.hunted -> "A BATTLESHIP IS TRACKING YOU"
            else -> ""
        }
        if (note.isNotEmpty()) c.drawText(note, cx, y + 24 * d, mono)
        mono.textAlign = Paint.Align.LEFT; mono.color = Color.rgb(200, 240, 255)
        // The battleship itself: a big red frame round it, or an arrow at the edge
        if (s.bsOn && s.mode == Game.Mode.FLY) {
            val x = s.bsm[0] * w; val yy = s.bsm[1] * h
            val km = s.bsm[2] / 1000f
            if (x.isNaN() || x < 0 || x > w || yy < 0 || yy > h) { accent.color = RED; edgeArrow(c, w, h, s.bsm[3], s.bsm[4], "BATTLESHIP"); accent.color = CYAN }
            else {
                accent.color = RED; accent.alpha = 230
                brackets(c, x, yy, 26 * d)
                accent.color = CYAN
                mono.textSize = 9.5f * d; mono.color = RED; mono.alpha = 240
                c.drawText("BATTLESHIP · ${if (km >= 10) "${km.toInt()} KM" else "%.1f KM".format(km)}", x + 32 * d, yy - 18 * d, mono)
                mono.color = Color.rgb(200, 240, 255)
            }
        }
    }

    /** On foot: hazard protection, life support and (when hurt) health along the bottom; landed: the launch fuel. */
    private fun survivalHud(c: Canvas, s: HudState, w: Float, h: Float) {
        val bw = 150 * d; val bx = w / 2 - bw / 2
        var y = h - 30 * d
        fun bar(v: Float, col: Int, name: String) {
            fill.color = Color.argb(110, 4, 12, 24); c.drawRect(bx, y, bx + bw, y + 5 * d, fill)
            fill.color = if (v < 0.25f) RED else col; c.drawRect(bx, y, bx + bw * v.coerceIn(0f, 1f), y + 5 * d, fill)
            mono.textSize = 8.5f * d; mono.alpha = 220
            mono.textAlign = Paint.Align.RIGHT; c.drawText(name, bx - 6 * d, y + 5 * d, mono); mono.textAlign = Paint.Align.LEFT
            y -= 11 * d
        }
        if (s.mode == Game.Mode.LANDED) {
            bar(s.shipFuel, if (s.shipFuel < 0.15f) RED else Color.argb(230, 255, 214, 90), "FUEL")
            bar(s.launchFuel, Color.argb(230, 255, 190, 90), "LAUNCH FUEL")
            return
        }
        bar(s.life, Color.argb(230, 120, 230, 160), "LIFE SUPPORT")
        bar(s.hazard, Color.argb(230, 110, 200, 255), if (s.hazardName.isEmpty()) "HAZARD PROTECTION" else s.hazardName.uppercase())
        if (s.health < 0.999f) bar(s.health, Color.argb(230, 255, 120, 110), "HEALTH")
    }

    /** A five-pointed star round (x, y) into [path]. */
    private fun star(x: Float, y: Float, r: Float) {
        path.reset()
        for (k in 0 until 10) {
            val a = -Math.PI / 2 + k * Math.PI / 5
            val rr = if (k % 2 == 0) r else r * 0.45f
            val px = x + (kotlin.math.cos(a) * rr).toFloat(); val py = y + (kotlin.math.sin(a) * rr).toFloat()
            if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
    }

    private fun combatHud(c: Canvas, s: HudState, w: Float, h: Float) {
        // Your shield and hull, above the readout
        val bw = 150 * d; val bx = w / 2 - bw / 2; val by = h - 58 * d
        fun bar(y: Float, v: Float, col: Int, name: String) {
            fill.color = Color.argb(110, 4, 12, 24); c.drawRect(bx, y, bx + bw, y + 5 * d, fill)
            fill.color = col; c.drawRect(bx, y, bx + bw * v.coerceIn(0f, 1f), y + 5 * d, fill)
            mono.textSize = 8.5f * d; mono.alpha = 210
            mono.textAlign = Paint.Align.RIGHT; c.drawText(name, bx - 6 * d, y + 5 * d, mono); mono.textAlign = Paint.Align.LEFT
        }
        // Fuel: a taller bar, with how much is left and how fast it's going written across its middle
        val fy = by - 22 * d; val fh = 10 * d
        fill.color = Color.argb(140, 4, 12, 24); c.drawRect(bx, fy, bx + bw, fy + fh, fill)
        fill.color = if (s.shipFuel < 0.15f) RED else Color.argb(230, 255, 214, 90)
        c.drawRect(bx, fy, bx + bw * s.shipFuel.coerceIn(0f, 1f), fy + fh, fill)
        mono.textSize = 8.5f * d; mono.alpha = 210
        mono.textAlign = Paint.Align.RIGHT
        c.drawText(if (s.shipFuel <= 0f) (if (s.aboardCv) "BATTLESHIP · EMPTY" else "FUEL · EMPTY") else if (s.aboardCv) "BATTLESHIP FUEL" else "FUEL", bx - 6 * d, fy + fh - 2 * d, mono)
        mono.textAlign = Paint.Align.CENTER
        val pctLeft = (s.shipFuel * 100f).coerceIn(0f, 100f)
        val perMin = s.fuelRate * 6000f
        val rate = when {
            perMin <= 0f -> "IDLE"
            perMin < 0.1f -> "-%.2f%%/MIN".format(perMin)
            else -> "-%.1f%%/MIN".format(perMin)
        }
        val label = "${if (pctLeft >= 10f) pctLeft.toInt().toString() else "%.1f".format(pctLeft)}%  ·  $rate"
        mono.textSize = 7.5f * d
        val monoCol = mono.color
        // (dark under the letters so they read on the yellow and on the dark part alike)
        mono.style = Paint.Style.STROKE; mono.strokeWidth = 2.2f * d; mono.color = Color.argb(220, 6, 10, 20)
        c.drawText(label, bx + bw / 2, fy + fh - 2.3f * d, mono)
        mono.style = Paint.Style.FILL; mono.color = Color.WHITE; mono.alpha = 240
        c.drawText(label, bx + bw / 2, fy + fh - 2.3f * d, mono)
        mono.color = monoCol
        mono.textAlign = Paint.Align.LEFT
        bar(by - 9 * d, s.shield, Color.argb(230, 100, 210, 255), "SHIELD")
        bar(by, s.hull, if (s.hull < 0.3f) RED else Color.argb(230, 255, 170, 80), "HULL")
        // The fuel cab: on its way, alongside and filling, or done
        if (s.cabPhase >= 0) {
            val line = when {
                s.cabHeld -> "FUEL CAB · WAITING FOR THE FIGHT TO END"
                else -> when (s.cabPhase) {
                0 -> "FUEL CAB · JUMPING IN"
                1 -> "FUEL CAB · ALONGSIDE IN %d:%02d".format(s.cabEta.toInt() / 60, s.cabEta.toInt() % 60)
                2 -> "FUEL CAB · CONNECTING · HOLD STILL"
                3 -> "REFUELLING · ${(s.cabFill * 100).toInt()}% · HOLD STILL"
                4 -> "FUEL CAB · STOWING THE HOSE"
                else -> "FUEL CAB · LEAVING · SAFE TRAVELS"
                }
            }
            mono.textSize = 10 * d; mono.alpha = 240; mono.color = Color.rgb(255, 214, 90)
            mono.textAlign = Paint.Align.CENTER; c.drawText(line, w / 2, by - 28 * d, mono); mono.textAlign = Paint.Align.LEFT
            mono.color = Color.rgb(200, 240, 255)
        }
        if (s.cvCall >= 0) {
            val sec = s.cvEta.toInt().coerceAtLeast(0)
            val line = if (s.cvCall == 0) "BATTLESHIP · JUMPING IN" else "BATTLESHIP · ARRIVING IN %d:%02d".format(sec / 60, sec % 60)
            mono.textSize = 10 * d; mono.alpha = 240; mono.color = Color.rgb(255, 196, 120)
            mono.textAlign = Paint.Align.CENTER
            c.drawText(line, w / 2, by - (if (s.cabPhase >= 0) 42 else 28) * d, mono)
            mono.textAlign = Paint.Align.LEFT
            mono.color = Color.rgb(200, 240, 255)
        }
        // Pirates: red brackets with their shield and hull under them; arrows at the edge for those off screen
        for (k in 0 until min(s.pirates, 4)) {
            val o = k * 5
            val x = s.pm[o] * w; val y = s.pm[o + 1] * h
            if (x.isNaN() || x < 0 || x > w || y < 0 || y > h) { redArrow(c, w, h, s.pm[o + 3], s.pm[o + 4]); continue }
            accent.color = RED; accent.alpha = 230
            brackets(c, x, y, if (k == s.locked) 16 * d else 11 * d)
            accent.color = CYAN
            val hw = 22 * d
            fill.color = Color.argb(120, 0, 0, 0); c.drawRect(x - hw, y + 18 * d, x + hw, y + 24 * d, fill)
            fill.color = Color.argb(220, 100, 210, 255); c.drawRect(x - hw, y + 18 * d, x - hw + hw * 2 * s.pShield[k].coerceIn(0f, 1f), y + 20.5f * d, fill)
            fill.color = RED; c.drawRect(x - hw, y + 21.5f * d, x - hw + hw * 2 * s.pHull[k].coerceIn(0f, 1f), y + 24 * d, fill)
            mono.textSize = 9 * d; mono.alpha = 220; mono.color = Color.rgb(255, 170, 150)
            val dist = s.pm[o + 2]
            val dt = distText(dist.toDouble())
            c.drawText(if (k == s.locked) (if (s.chasing) "LOCKED · CHASING · $dt" else "LOCKED · $dt") else "PIRATE · $dt (TAP TO LOCK)", x + 20 * d, y - 8 * d, mono)
            mono.color = Color.rgb(200, 240, 255)
        }
        // The lead ring: aim your sight into it (it turns green when your shots will hit)
        if (s.leadOn) {
            val lx = s.lead[0] * w; val ly = s.lead[1] * h
            if (!lx.isNaN()) {
                accent.color = if (s.onTarget) Color.rgb(120, 255, 140) else RED; accent.alpha = 240
                c.drawCircle(lx, ly, 13 * d, accent)
                c.drawLine(lx - 18 * d, ly, lx - 13 * d, ly, accent); c.drawLine(lx + 13 * d, ly, lx + 18 * d, ly, accent)
                accent.color = CYAN
            }
        }
        // Hit flashes round the edges: blue on the shield, red on the hull
        if (s.shieldHit > 0.02f) edgeFlash(c, w, h, Color.argb((s.shieldHit * 90).toInt(), 90, 200, 255))
        if (s.hurt > 0.02f) edgeFlash(c, w, h, Color.argb((s.hurt * 140).toInt(), 255, 40, 30))
    }

    private fun edgeFlash(c: Canvas, w: Float, h: Float, col: Int) {
        val t = 40 * d
        fill.shader = android.graphics.LinearGradient(0f, 0f, t, 0f, col, Color.TRANSPARENT, android.graphics.Shader.TileMode.CLAMP); c.drawRect(0f, 0f, t, h, fill)
        fill.shader = android.graphics.LinearGradient(w, 0f, w - t, 0f, col, Color.TRANSPARENT, android.graphics.Shader.TileMode.CLAMP); c.drawRect(w - t, 0f, w, h, fill)
        fill.shader = android.graphics.LinearGradient(0f, 0f, 0f, t, col, Color.TRANSPARENT, android.graphics.Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, t, fill)
        fill.shader = android.graphics.LinearGradient(0f, h, 0f, h - t, col, Color.TRANSPARENT, android.graphics.Shader.TileMode.CLAMP); c.drawRect(0f, h - t, w, h, fill)
        fill.shader = null
    }

    private fun redArrow(c: Canvas, w: Float, h: Float, dx: Float, dy: Float) {
        accent.color = RED
        edgeArrow(c, w, h, dx, dy, "PIRATE")
        accent.color = CYAN
    }

    private fun lyShort(ly: Double) = if (ly >= 1e6) "%.1f MILLION LY".format(ly / 1e6) else "%.1f LY".format(ly)

    /** Four corner brackets round a point. */
    private fun brackets(c: Canvas, x: Float, y: Float, r: Float) {
        val k = r * 0.5f
        for (sx in intArrayOf(-1, 1)) for (sy in intArrayOf(-1, 1)) {
            c.drawLine(x + sx * r, y + sy * r, x + sx * (r - k), y + sy * r, accent)
            c.drawLine(x + sx * r, y + sy * r, x + sx * r, y + sy * (r - k), accent)
        }
        fill.color = Color.argb(200, 150, 235, 255); c.drawCircle(x, y, 1.5f * d, fill)
    }

    private fun diamond(c: Canvas, x: Float, y: Float, r: Float) {
        path.reset(); path.moveTo(x, y - r); path.lineTo(x + r, y); path.lineTo(x, y + r); path.lineTo(x - r, y); path.close()
        c.drawPath(path, accent)
        path.reset(); path.moveTo(x, y - r * 0.4f); path.lineTo(x + r * 0.4f, y); path.lineTo(x, y + r * 0.4f); path.lineTo(x - r * 0.4f, y); path.close()
        fill.color = Color.argb(200, 150, 235, 255); c.drawPath(path, fill)
    }

    /** Puts a hexagon (flat top and bottom) round (x, y) into [path]. */
    private fun hexagon(x: Float, y: Float, r: Float) {
        path.reset()
        for (k in 0 until 6) {
            val a = (k * 60.0) * Math.PI / 180.0
            val px = x + (r * kotlin.math.cos(a)).toFloat(); val py = y + (r * kotlin.math.sin(a)).toFloat()
            if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (editing) { editTouch(e); invalidate(); return true }
        val i = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val id = e.getPointerId(i); val x = e.getX(i); val y = e.getY(i)
                if (shown.mysteryScan && mysteryR.contains(x, y)) { actions("mystery"); invalidate(); return true }
                val b = buttons.firstOrNull { hypot(x - it.x, y - it.y) < it.r * 1.18f }
                if (b != null) {
                    held[id] = b
                    if (b.hold) setHeld(b.id, true)
                } else if ((if (stickRight) x > width * 0.58f else x < width * 0.42f) && stickId < 0) {
                    stickId = id; stickX = x; stickY = y; stickDx = 0f; stickDy = 0f
                    downAt[id] = floatArrayOf(x, y, SystemClock.uptimeMillis().toFloat())
                } else if (lookId < 0) {
                    lookId = id; lookLastX = x; lookLastY = y; input.looking = true
                    downAt[id] = floatArrayOf(x, y, SystemClock.uptimeMillis().toFloat())
                }
            }
            MotionEvent.ACTION_MOVE -> {
                for (k in 0 until e.pointerCount) {
                    val id = e.getPointerId(k); val x = e.getX(k); val y = e.getY(k)
                    if (id == stickId) {
                        var dx = x - stickX; var dy = y - stickY
                        val l = hypot(dx, dy); val max = stickR * d
                        if (l > max) { dx *= max / l; dy *= max / l }
                        stickDx = dx; stickDy = dy
                        input.mx = dx / max
                        input.my = (if (invertPitch && shown.mode == Game.Mode.FLY) dy else -dy) / max
                    } else if (id == lookId) {
                        input.addLook((x - lookLastX) * lookSpeed, (y - lookLastY) * lookSpeed)
                        lookLastX = x; lookLastY = y
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                val all = e.actionMasked == MotionEvent.ACTION_CANCEL
                val ids = if (all) (0 until e.pointerCount).map { e.getPointerId(it) } else listOf(e.getPointerId(i))
                for (id in ids) {
                    held.remove(id)?.let { b ->
                        if (b.hold) setHeld(b.id, false)
                        else if (!all) {
                            val x = e.getX(e.findPointerIndex(id)); val y = e.getY(e.findPointerIndex(id))
                            if (hypot(x - b.x, y - b.y) < b.r * 1.5f) actions(b.id)
                        }
                    }
                    // A quick tap that barely moved: on a marker, it picks that target
                    val down = downAt.remove(id)
                    if (down != null && !all && (id == stickId || id == lookId)) {
                        val pi = e.findPointerIndex(id)
                        if (pi >= 0) {
                            val x = e.getX(pi); val y = e.getY(pi)
                            if (hypot(x - down[0], y - down[1]) < 14 * d && SystemClock.uptimeMillis() - down[2] < 350) markerTap(x, y)
                        }
                    }
                    if (id == stickId) { stickId = -1; input.mx = 0f; input.my = 0f }
                    if (id == lookId) { lookId = -1; input.looking = false }
                }
                if (e.actionMasked == MotionEvent.ACTION_UP || all) releaseAll()
            }
        }
        invalidate()
        return true
    }

    /** One wide button, left side, until the player presses it. */
    private fun mysteryButton(c: Canvas, s: HudState, w: Float, h: Float) {
        if (!s.mysteryScan) { mysteryR.setEmpty(); return }
        val bw = min(300f * d, w * 0.62f)
        val bh = 46f * d
        val left = 12f * d
        val top = h * 0.36f
        mysteryR.set(left, top, left + bw, top + bh)
        fill.color = Color.argb(210, 12, 28, 36)
        c.drawRoundRect(mysteryR, 8f * d, 8f * d, fill)
        accent.color = Color.rgb(120, 255, 210)
        accent.alpha = 230
        accent.style = Paint.Style.STROKE
        c.drawRoundRect(mysteryR, 8f * d, 8f * d, accent)
        accent.style = Paint.Style.STROKE
        mono.textAlign = Paint.Align.CENTER
        mono.color = Color.rgb(190, 255, 230)
        mono.alpha = 255
        mono.textSize = 11f * d
        c.drawText("FIND A FAR LEVIATHAN", mysteryR.centerX(), mysteryR.centerY() + 4f * d, mono)
        mono.textAlign = Paint.Align.LEFT
        mono.color = Color.rgb(205, 240, 255)
        accent.color = CYAN
    }

    /** A world, or the station: hidden until a scan, unless you're tracking it. */
    private fun worldMark(s: HudState, i: Int): Boolean {
        val c = s.code[i]
        return c == Game.NAV_STATION || c in 0 until Game.NAV_STATION || c == Game.NAV_HOLE || c in Game.NAV_GIANT until Game.NAV_GIANT + 8
    }

    /** A scan is still showing the worlds. */
    private fun scanned(s: HudState) = s.scanAge < 12f

    /** Shown because a scan is up, or because you're tracking it. Animals and crystals are only added during a scan. */
    private fun markShown(s: HudState, i: Int) = (s.nav >= 0 && s.code[i] == s.nav) || !worldMark(s, i) || scanned(s)

    /** A tap at (x, y): a pirate there is locked on to; a planet or the station there becomes the target (tap again to clear). */
    private fun markerTap(x: Float, y: Float) {
        val s = shown
        if (s.mode != Game.Mode.FLY && s.mode != Game.Mode.WALK && s.mode != Game.Mode.LANDED) return
        val w = width.toFloat(); val h = height.toFloat()
        val reach = 38 * d
        for (k in 0 until min(s.pirates, 4)) {
            val px = s.pm[k * 5] * w; val py = s.pm[k * 5 + 1] * h
            if (!px.isNaN() && hypot(px - x, py - y) < reach) { actions("lock:$k"); return }
        }
        var best = -1; var bd = reach
        for (i in 0 until s.count) {
            if (!markShown(s, i)) continue
            // On foot only the scanned animals can be tapped (to analyse them)
            if ((s.mode == Game.Mode.WALK || s.mode == Game.Mode.LANDED) && s.code[i] < Game.NAV_FAUNA) continue
            val mx = s.mx[i] * w; val my = s.my[i] * h
            if (mx.isNaN()) continue
            val dd = hypot(mx - x, my - y)
            if (dd < bd) { bd = dd; best = i }
        }
        if (best >= 0) {
            actions("nav:${s.code[best]}")
            return
        }
    }

    private fun setHeld(id: String, on: Boolean) {
        when (id) {
            "boost", "run" -> input.boost = on
            "brake" -> input.brake = on
            "jet" -> input.jet = on
            "fire" -> input.fire = on
        }
    }

    /** Lets go of everything (when a menu opens over the game, or the last finger lifts). */
    fun releaseAll() {
        for (b in held.values) if (b.hold) setHeld(b.id, false)
        held.clear()
        stickId = -1; lookId = -1
        input.mx = 0f; input.my = 0f; input.boost = false; input.brake = false; input.jet = false; input.looking = false
    }

    companion object {
        /** How many places there are for the main buttons. */
        const val SPOTS = 11
        /** Each spot's usual place: dp in from the right edge and up from the bottom. */
        /** The scanner's mark on your ship. */
        const val SHIP_MARK = "Your ship"
        private val DEFAULT_SPOTS = arrayOf(
            floatArrayOf(62f, 70f), floatArrayOf(148f, 52f), floatArrayOf(70f, 158f), floatArrayOf(160f, 138f),
            floatArrayOf(236f, 60f), floatArrayOf(246f, 146f), floatArrayOf(152f, 226f),
            floatArrayOf(68f, 252f), floatArrayOf(152f, 318f), floatArrayOf(250f, 318f), floatArrayOf(68f, 318f))
        /** Which spot each button uses (buttons that never show at the same time share one). */
        private val SPOT_OF = mapOf(
            "fire" to 0, "takeoff" to 0, "station" to 0,
            "missile" to 1, "jet" to 1, "exit" to 1, "undock" to 1,
            "boost" to 2, "run" to 2,
            "brake" to 3, "swap" to 3,
            "pulse" to 4, "land" to 4, "board" to 4,
            "scan" to 5, "superpulse" to 5,
            "eva" to 6, "place" to 6,
            "lock" to 8,
            "cvdock" to 7, "cvlaunch" to 7, "cvcall" to 7,
            "dock" to 9, "cab" to 9,
            "refuel" to 2)
        private val EDIT_SPOTS = listOf("s0", "s1", "s2", "s3", "s4", "s5", "s6", "s7", "s8", "s9", "s10", "map", "pause", "cam")
        /** The small buttons along the top. */
        private val TOP = listOf("map", "pause", "cam")
        /** What the arranging screen calls each spot. */
        private val SPOT_NAMES = mapOf(
            "s0" to "FIRE\nDIG", "s1" to "MISSILE\nJETPACK", "s2" to "BOOST\nRUN\nREFUEL", "s3" to "BRAKE\nSWITCH",
            "s4" to "PULSE\nLAND\nBOARD", "s5" to "SCAN\nSUPER PULSE", "s6" to "EXIT",
            "s7" to "YOUR SHIP\nBOARD\nLAUNCH", "s8" to "LOCK", "s9" to "DOCK\nFUEL CAB", "s10" to "EXTRA",
            "map" to "MAP", "pause" to "MENU", "cam" to "CAM")
    }
}
