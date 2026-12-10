package com.wanderstar.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

/**
 * The galaxy from above: every one of its star systems, the one you're in, how far the hyperdrive reaches and
 * the systems you've been to. Drag to look round, pinch to zoom, tap a star to see it and jump there.
 */
@SuppressLint("ViewConstructor")
class MapView(context: Context, private val onJump: (Int) -> Unit, private val onClose: () -> Unit) : View(context) {
    private val d = resources.displayMetrics.density
    /** Where you are, which systems you've visited, and whether the ship can jump right now (set when opened). */
    var here = 0
    var visited: Set<Int> = emptySet()
    var canJump = false
    var whyNot = ""
    /** The hyperdrive's reach (light years) and systems your missions send you to. */
    var range = Galaxy.JUMP_RANGE
    var goals: Set<Int> = emptySet()
    private var selected = -1
    // View: galaxy point at the screen's middle, and pixels per light year
    private var cx = 0f; private var cz = 0f; private var scale = 1f

    private val pts = Array(6) { FloatArray(0) }
    private val starPaint = Array(6) { Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND } }
    private val starRGB = intArrayOf(Color.rgb(255, 232, 190), Color.rgb(255, 190, 120), Color.rgb(255, 140, 100),
        Color.rgb(240, 245, 255), Color.rgb(170, 200, 255), Color.rgb(160, 255, 185))
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 13 * d; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    private val title = Paint(text).apply { textSize = 19 * d; typeface = Typeface.create("sans-serif", Typeface.BOLD) }
    private val small = Paint(text).apply { textSize = 11.5f * d; alpha = 200 }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f * d; color = Color.WHITE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val closeRect = RectF(); private val jumpRect = RectF()

    init {
        for (k in 0 until 6) starPaint[k].color = starRGB[k]
        for (k in 0 until 6) {
            val n = (0 until Galaxy.COUNT).count { Galaxy.starKind(it) == k }
            pts[k] = FloatArray(n * 2)
        }
        setBackgroundColor(Color.argb(250, 4, 6, 14))
    }

    /** Opens centred on where you are, zoomed so the hyperdrive's reach fills a good part of the screen. */
    fun open(at: Int, seen: Set<Int>, jumpOk: Boolean, reason: String) {
        here = at; visited = seen; canJump = jumpOk; whyNot = reason; selected = -1
        cx = Galaxy.x[at]; cz = Galaxy.z[at]
        scale = if (height > 0) height * 0.34f / range else 2f
        invalidate()
    }

    private fun sx(i: Int) = width / 2f + (Galaxy.x[i] - cx) * scale
    private fun sy(i: Int) = height / 2f + (Galaxy.z[i] - cz) * scale

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        // All the stars, a batch per colour
        val counts = IntArray(6)
        for (i in 0 until Galaxy.COUNT) {
            val k = Galaxy.starKind(i)
            val x = sx(i); val y = sy(i)
            if (x < -4 || y < -4 || x > w + 4 || y > h + 4) continue
            pts[k][counts[k] * 2] = x; pts[k][counts[k] * 2 + 1] = y; counts[k]++
        }
        val dot = (1.2f + scale * 0.35f).coerceIn(1.4f * d, 5f * d)
        for (k in 0 until 6) {
            starPaint[k].strokeWidth = dot
            starPaint[k].alpha = 200
            c.drawPoints(pts[k], 0, counts[k] * 2, starPaint[k])
        }
        // The jump's reach round where you are
        val hx = sx(here); val hy = sy(here)
        ring.alpha = 70
        c.drawCircle(hx, hy, range * scale, ring)
        // Where you've been
        ring.alpha = 140; ring.strokeWidth = 1.2f * d
        for (v in visited) if (v != here) c.drawCircle(sx(v), sy(v), dot + 3 * d, ring)
        // Where missions lead (gold)
        ring.color = Color.rgb(255, 200, 80); ring.alpha = 230
        for (gs in goals) if (gs != here) c.drawCircle(sx(gs), sy(gs), dot + 9 * d, ring)
        ring.color = Color.WHITE
        // You
        ring.alpha = 255; ring.strokeWidth = 2f * d
        c.drawCircle(hx, hy, dot + 6 * d, ring)
        small.alpha = 230
        c.drawText("You are here", hx + dot + 10 * d, hy + 4 * d, small)
        // The chosen star
        if (selected >= 0) {
            ring.color = Color.rgb(120, 200, 255)
            c.drawCircle(sx(selected), sy(selected), dot + 7 * d, ring)
            ring.color = Color.WHITE
        }
        ring.strokeWidth = 1.5f * d
        // Heading
        c.drawText("Galaxy", 18 * d, 32 * d, title)
        small.alpha = 190
        c.drawText("${"%,d".format(Galaxy.COUNT)} star systems · ${"%,d".format(Galaxy.worldCount)} worlds · ${visited.size} visited", 18 * d, 50 * d, small)
        c.drawText("Drag to look round, pinch to zoom, tap a star", 18 * d, h - 16 * d, small)
        // Close button
        closeRect.set(w - 96 * d, 14 * d, w - 14 * d, 50 * d)
        fill.color = Color.argb(200, 30, 40, 60); c.drawRoundRect(closeRect, 10 * d, 10 * d, fill)
        ring.alpha = 160; c.drawRoundRect(closeRect, 10 * d, 10 * d, ring)
        text.textAlign = Paint.Align.CENTER
        c.drawText("Close", closeRect.centerX(), closeRect.centerY() + 5 * d, text)
        text.textAlign = Paint.Align.LEFT
        if (selected >= 0) card(c, w, h)
    }

    private fun card(c: Canvas, w: Float, h: Float) {
        val s = selected
        val cw = 250 * d; val ch = 172 * d
        val r = RectF(w - cw - 16 * d, h - ch - 16 * d, w - 16 * d, h - 16 * d)
        fill.color = Color.argb(225, 14, 20, 34); c.drawRoundRect(r, 14 * d, 14 * d, fill)
        ring.alpha = 110; c.drawRoundRect(r, 14 * d, 14 * d, ring)
        var y = r.top + 30 * d
        c.drawText(Galaxy.name(s), r.left + 16 * d, y, title); y += 22 * d
        val dist = Galaxy.distance(here, s)
        small.alpha = 210
        c.drawText("${Galaxy.STAR_NAMES[Galaxy.starKind(s)]} · ${Galaxy.planetCount(s)} planets${if (s in visited) " · visited" else ""}${if (s in goals) " · mission" else ""}", r.left + 16 * d, y, small); y += 17 * d
        c.drawText(if (s == here) "You are here" else "${dist.toInt()} light years away", r.left + 16 * d, y, small)
        val inReach = s != here && dist <= range
        jumpRect.set(r.left + 16 * d, r.bottom - 58 * d, r.right - 16 * d, r.bottom - 16 * d)
        val ok = inReach && canJump
        fill.color = if (ok) Color.rgb(60, 130, 220) else Color.argb(160, 50, 56, 70)
        c.drawRoundRect(jumpRect, 12 * d, 12 * d, fill)
        text.textAlign = Paint.Align.CENTER
        val msg = when {
            s == here -> "This system"
            !inReach -> "Out of the hyperdrive's reach"
            !canJump -> whyNot
            else -> "Jump here"
        }
        text.alpha = if (ok) 255 else 170
        c.drawText(msg, jumpRect.centerX(), jumpRect.centerY() + 5 * d, text)
        text.alpha = 255; text.textAlign = Paint.Align.LEFT
    }

    // ---- Touch: drag, pinch, tap ----

    private var downX = 0f; private var downY = 0f; private var lastX = 0f; private var lastY = 0f
    private var moved = false
    private var pinchDist = 0f

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; lastX = e.x; lastY = e.y; moved = false }
            MotionEvent.ACTION_POINTER_DOWN -> if (e.pointerCount == 2) { pinchDist = spread(e); moved = true }
            MotionEvent.ACTION_MOVE -> {
                if (e.pointerCount >= 2) {
                    val sp = spread(e)
                    if (pinchDist > 0) scale = (scale * sp / pinchDist).coerceIn(0.12f, 40f)
                    pinchDist = sp
                } else {
                    val dx = e.x - lastX; val dy = e.y - lastY
                    if (hypot(e.x - downX, e.y - downY) > 10 * d) moved = true
                    if (moved) { cx -= dx / scale; cz -= dy / scale }
                }
                lastX = e.x; lastY = e.y
                invalidate()
            }
            MotionEvent.ACTION_POINTER_UP -> { pinchDist = 0f; val k = if (e.actionIndex == 0) 1 else 0; lastX = e.getX(k); lastY = e.getY(k) }
            MotionEvent.ACTION_UP -> if (!moved) tap(e.x, e.y)
        }
        return true
    }

    private fun spread(e: MotionEvent) = hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1))

    private fun tap(x: Float, y: Float) {
        if (closeRect.contains(x, y)) { onClose(); return }
        if (selected >= 0 && jumpRect.contains(x, y)) {
            if (selected != here && Galaxy.distance(here, selected) <= range && canJump) onJump(selected)
            return
        }
        // The nearest star to the tap, if it's close enough
        var best = -1; var bd = 26 * d
        for (i in 0 until Galaxy.COUNT) {
            val dd = hypot(sx(i) - x, sy(i) - y)
            if (dd < bd) { bd = dd; best = i }
        }
        selected = best
        invalidate()
    }
}
