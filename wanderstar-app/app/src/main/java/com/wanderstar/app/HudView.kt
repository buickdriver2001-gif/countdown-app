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
import kotlin.math.min

/** A copy of what the screen shows, taken on the drawing thread each frame and read by the HUD. */
class HudState {
    var mode = Game.Mode.LANDED
    var systemName = ""
    var planetName = ""
    var planetKind = ""
    var weather = ""
    var speed = 0.0
    var altitude = 0.0
    var inAir = false
    var canLand = false
    var canDock = false
    var credits = 0
    var cargoUsed = 0
    var cargoCap = 0
    var goal = ""
    var canPulse = false
    var pulsing = false
    var nearShip = false
    var toolBuild = false
    var fuel = 1.0
    var found = 0
    var heat = 0f
    var system = 0
    var warpBlocked = ""
    var visited: Set<Int> = emptySet()
    var count = 0
    val names = arrayOfNulls<String>(16)
    val mx = FloatArray(16); val my = FloatArray(16); val dist = FloatArray(16)
    val ax = FloatArray(16); val ay = FloatArray(16)      // which way each planet is across the screen
    val kind = arrayOfNulls<String>(16)

    fun copyFrom(o: HudState) {
        mode = o.mode; systemName = o.systemName; planetName = o.planetName; planetKind = o.planetKind; weather = o.weather
        speed = o.speed; altitude = o.altitude; inAir = o.inAir; canLand = o.canLand; canPulse = o.canPulse
        canDock = o.canDock; credits = o.credits; cargoUsed = o.cargoUsed; cargoCap = o.cargoCap; goal = o.goal
        pulsing = o.pulsing; nearShip = o.nearShip; toolBuild = o.toolBuild; fuel = o.fuel; found = o.found; heat = o.heat; count = o.count
        system = o.system; warpBlocked = o.warpBlocked; visited = o.visited
        for (i in 0 until count) { names[i] = o.names[i]; mx[i] = o.mx[i]; my[i] = o.my[i]; dist[i] = o.dist[i]; kind[i] = o.kind[i]; ax[i] = o.ax[i]; ay[i] = o.ay[i] }
    }
}

/**
 * The controls and readouts over the game: a thumbstick that appears wherever the left thumb lands, dragging
 * anywhere else on the right to look round, and a few round buttons on the right that change with what you're
 * doing (flying, landed, on foot). Planet markers, where you are and how fast, and short messages up top.
 */
@SuppressLint("ViewConstructor")
class HudView(context: Context, private val input: Input, private val actions: (String) -> Unit) : View(context) {
    private val d = resources.displayMetrics.density
    val state = HudState()
    private val shown = HudState()
    @Volatile var hidden = false
    /** Turns look-drag pixels into how far the view turns (settings). */
    @Volatile var lookSpeed = 1f
    @Volatile var invertPitch = false

    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 13 * d; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); setShadowLayer(3 * d, 0f, 0f, Color.argb(160, 0, 0, 0)) }
    private val small = Paint(text).apply { textSize = 11 * d; alpha = 210 }
    private val big = Paint(text).apply { textSize = 17 * d; typeface = Typeface.create("sans-serif", Typeface.BOLD); letterSpacing = 0.08f }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 10.5f * d; textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-medium", Typeface.BOLD); letterSpacing = 0.06f }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.6f * d; color = Color.WHITE }

    private class Btn(val id: String, var label: String, val hold: Boolean, var x: Float = 0f, var y: Float = 0f, var r: Float = 0f, var on: Boolean = true)
    private val buttons = ArrayList<Btn>()
    private var layoutSig = ""
    private val held = HashMap<Int, Btn>()           // pointer -> button it's holding
    private var stickId = -1; private var stickX = 0f; private var stickY = 0f; private var stickDx = 0f; private var stickDy = 0f
    private var lookId = -1; private var lookLastX = 0f; private var lookLastY = 0f

    private val messages = ArrayList<Pair<String, Long>>()

    fun message(m: String) {
        if (m.isBlank()) return
        synchronized(messages) {
            messages.add(m to SystemClock.uptimeMillis())
            while (messages.size > 3) messages.removeAt(0)
        }
    }


    private fun layoutButtons() {
        val s = shown
        val want = ArrayList<Btn>()
        when (s.mode) {
            Game.Mode.FLY -> {
                want.add(Btn("boost", "BOOST", true)); want.add(Btn("brake", "BRAKE", true))
                if (s.canPulse || s.pulsing) want.add(Btn("pulse", if (s.pulsing) "STOP" else "PULSE", false))
                if (s.canLand) want.add(Btn("land", "LAND", false))
                if (s.canDock) want.add(Btn("dock", "DOCK", false))
            }
            Game.Mode.DOCKED -> { want.add(Btn("station", "STATION", false)); want.add(Btn("undock", "UNDOCK", false)) }
            Game.Mode.LANDED -> { want.add(Btn("takeoff", "TAKE OFF", false)); want.add(Btn("exit", "GET OUT", false)) }
            Game.Mode.WALK -> {
                want.add(Btn("fire", if (s.toolBuild) "BUILD" else "DIG", true))
                want.add(Btn("jet", "JETPACK", true)); want.add(Btn("run", "RUN", true))
                want.add(Btn("swap", "SWAP", false))
                if (s.nearShip) want.add(Btn("board", "BOARD", false))
            }
            else -> {}
        }
        want.add(Btn("map", "MAP", false))
        want.add(Btn("pause", "II", false))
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
        val r = 33 * d
        // The main action bottom right, the rest in an arc above and to its left
        val main = buttons.filter { it.id != "map" && it.id != "pause" }
        val spots = arrayOf(floatArrayOf(w - 62 * d, h - 70 * d), floatArrayOf(w - 148 * d, h - 52 * d), floatArrayOf(w - 70 * d, h - 158 * d), floatArrayOf(w - 160 * d, h - 138 * d), floatArrayOf(w - 236 * d, h - 60 * d))
        for ((i, b) in main.withIndex()) {
            val sp = spots[min(i, spots.size - 1)]
            b.x = sp[0]; b.y = sp[1]; b.r = if (i == 0) r * 1.12f else r * 0.92f
        }
        buttons.firstOrNull { it.id == "pause" }?.let { it.x = w - 30 * d; it.y = 30 * d; it.r = 19 * d }
        buttons.firstOrNull { it.id == "map" }?.let { it.x = w - 78 * d; it.y = 30 * d; it.r = 19 * d }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { place() }

    override fun onDraw(c: Canvas) {
        // The latest copy of the game's state (written on the drawing thread)
        synchronized(state) { shown.copyFrom(state) }
        layoutButtons()
        if (hidden) { postInvalidateOnAnimation(); return }
        val s = shown
        val w = width.toFloat(); val h = height.toFloat()
        // Planet markers (and, out in space, arrows at the edge toward those off screen)
        for (i in 0 until s.count) {
            val x = s.mx[i] * w; val y = s.my[i] * h
            if (x.isNaN() || x < 0 || x > w || y < 0 || y > h) {
                if (s.mode == Game.Mode.FLY && !s.inAir) edgeArrow(c, w, h, s.ax[i], s.ay[i], s.names[i] ?: "")
                continue
            }
            line.alpha = 170
            c.drawCircle(x, y, 9 * d, line)
            val km = s.dist[i] / 1000f
            val dist = if (km >= 10) "${km.toInt()} km" else "%.1f km".format(km)
            small.alpha = 220
            c.drawText(s.names[i] ?: "", x + 14 * d, y - 2 * d, small)
            small.alpha = 160
            c.drawText("${s.kind[i]} · $dist", x + 14 * d, y + 11 * d, small)
        }
        // Where you are
        var ty = 24 * d
        text.alpha = 235
        c.drawText(if (s.planetName.isNotEmpty()) s.planetName else s.systemName, 16 * d, ty, big); ty += 17 * d
        small.alpha = 200
        c.drawText(if (s.planetName.isNotEmpty()) "${s.planetKind} · ${s.systemName}" else "Star system", 16 * d, ty, small); ty += 15 * d
        val sp = if (s.speed >= 1000) "%.1f km/s".format(s.speed / 1000) else "${s.speed.toInt()} m/s"
        val alt = when {
            s.altitude > 100_000 -> ""
            s.altitude > 10_000 -> " · ${(s.altitude / 1000).toInt()} km up"
            s.mode == Game.Mode.WALK -> ""
            else -> " · ${s.altitude.toInt()} m up"
        }
        if (s.mode == Game.Mode.FLY || s.mode == Game.Mode.WARP) c.drawText("$sp$alt", 16 * d, ty, small)
        else if (s.mode == Game.Mode.WALK && s.weather.isNotEmpty()) c.drawText(s.weather, 16 * d, ty, small)
        // Money, cargo and the current goal
        ty += 15 * d
        small.alpha = 185
        c.drawText("%,d cr · cargo %d/%d".format(s.credits, s.cargoUsed, s.cargoCap), 16 * d, ty, small)
        if (s.goal.isNotEmpty()) { ty += 15 * d; c.drawText("◆ ${s.goal}", 16 * d, ty, small) }
        // Middle: a fine sight
        line.alpha = 120
        if (s.mode == Game.Mode.FLY) {
            val cx = w / 2; val cy = h / 2
            c.drawLine(cx - 12 * d, cy, cx - 5 * d, cy, line); c.drawLine(cx + 5 * d, cy, cx + 12 * d, cy, line)
            c.drawLine(cx, cy - 12 * d, cx, cy - 5 * d, line); c.drawLine(cx, cy + 5 * d, cx, cy + 12 * d, line)
        } else if (s.mode == Game.Mode.WALK) {
            fill.color = Color.argb(150, 255, 255, 255); c.drawCircle(w / 2, h / 2, 2.2f * d, fill)
        }
        // Messages
        val now = SystemClock.uptimeMillis()
        synchronized(messages) {
            messages.removeAll { now - it.second > 4200 }
            big.textAlign = Paint.Align.CENTER
            big.textSize = 14 * d
            // Long ones go below the corner text (where you are, money, goal) rather than across it
            val wide = messages.any { big.measureText(it.first) / 2 > w / 2 - 200 * d }
            var my = (if (wide) 128 else 58) * d
            for ((m, t0) in messages) {
                val age = (now - t0) / 1000f
                big.alpha = (255 * min(1f, min(age * 4f, (4.2f - age) * 2f))).toInt().coerceIn(0, 255)
                big.textSize = 14 * d
                c.drawText(m, w / 2, my, big)
                my += 20 * d
            }
            big.textAlign = Paint.Align.LEFT; big.textSize = 17 * d; big.alpha = 255
        }
        // Thumbstick
        if (stickId >= 0) {
            line.alpha = 90; c.drawCircle(stickX, stickY, 58 * d, line)
            fill.color = Color.argb(110, 255, 255, 255); c.drawCircle(stickX + stickDx, stickY + stickDy, 22 * d, fill)
        } else if (s.mode != Game.Mode.WARP) {
            small.alpha = 90
            c.drawText(if (s.mode == Game.Mode.WALK) "move" else if (s.mode == Game.Mode.FLY) "steer" else "", 34 * d, h - 30 * d, small)
        }
        // Buttons
        for (b in buttons) {
            val down = held.values.contains(b)
            fill.color = if (down) Color.argb(150, 120, 190, 255) else Color.argb(70, 10, 16, 30)
            c.drawCircle(b.x, b.y, b.r, fill)
            line.alpha = if (down) 230 else 150
            c.drawCircle(b.x, b.y, b.r, line)
            label.textSize = (if (b.r < 22 * d) 10f else 10.5f) * d
            c.drawText(b.label, b.x, b.y + label.textSize * 0.36f, label)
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

    private val arrow = android.graphics.Path()

    private fun edgeArrow(c: Canvas, w: Float, h: Float, dx: Float, dy: Float, name: String) {
        // On an oval just inside the screen's edge, pointing outward
        val x = w / 2 + dx * (w / 2 - 70 * d); val y = h / 2 + dy * (h / 2 - 46 * d)
        arrow.reset()
        val s = 9 * d
        arrow.moveTo(x + dx * s, y + dy * s)
        arrow.lineTo(x - dx * s * 0.6f - dy * s * 0.7f, y - dy * s * 0.6f + dx * s * 0.7f)
        arrow.lineTo(x - dx * s * 0.6f + dy * s * 0.7f, y - dy * s * 0.6f - dx * s * 0.7f)
        arrow.close()
        fill.color = Color.argb(170, 255, 255, 255)
        c.drawPath(arrow, fill)
        small.alpha = 170
        small.textAlign = Paint.Align.CENTER
        c.drawText(name, x - dx * 22 * d, y - dy * 22 * d + 4 * d, small)
        small.textAlign = Paint.Align.LEFT
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val id = e.getPointerId(i); val x = e.getX(i); val y = e.getY(i)
                val b = buttons.firstOrNull { hypot(x - it.x, y - it.y) < it.r * 1.18f }
                if (b != null) {
                    held[id] = b
                    if (b.hold) setHeld(b.id, true)
                } else if (x < width * 0.42f && stickId < 0) {
                    stickId = id; stickX = x; stickY = y; stickDx = 0f; stickDy = 0f
                } else if (lookId < 0) {
                    lookId = id; lookLastX = x; lookLastY = y; input.looking = true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                for (k in 0 until e.pointerCount) {
                    val id = e.getPointerId(k); val x = e.getX(k); val y = e.getY(k)
                    if (id == stickId) {
                        var dx = x - stickX; var dy = y - stickY
                        val l = hypot(dx, dy); val max = 58 * d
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
                    if (id == stickId) { stickId = -1; input.mx = 0f; input.my = 0f }
                    if (id == lookId) { lookId = -1; input.looking = false }
                }
                if (e.actionMasked == MotionEvent.ACTION_UP || all) releaseAll()
            }
        }
        invalidate()
        return true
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
}
