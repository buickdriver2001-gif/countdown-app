package com.palmline.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

/**
 * The touch controls over the city: a thumbstick that appears where your left thumb lands, dragging on the right to
 * look round, and RUN (hold) and JUMP buttons.
 */
@SuppressLint("ViewConstructor")
class Hud(context: Context, private val input: Input) : View(context) {
    private val d = resources.displayMetrics.density
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f * d; color = Color.argb(150, 255, 255, 255) }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 12 * d; textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD); letterSpacing = 0.1f; setShadowLayer(3 * d, 0f, 0f, Color.argb(160, 0, 0, 0)) }
    private val title = Paint(label).apply { textAlign = Paint.Align.LEFT; textSize = 15 * d; letterSpacing = 0.3f }
    private var stickId = -1; private var sx = 0f; private var sy = 0f; private var dx = 0f; private var dy = 0f
    private var lookId = -1; private var lx = 0f; private var ly = 0f
    private val held = HashMap<Int, String>()

    private fun runX() = width - 150 * d
    private fun runY() = height - 70 * d
    private fun jumpX() = width - 66 * d
    private fun jumpY() = height - 110 * d
    private val R get() = 34 * d

    override fun onDraw(c: Canvas) {
        c.drawText("PALMLINE", 18 * d, 32 * d, title)
        label.textAlign = Paint.Align.LEFT; label.alpha = 170; label.textSize = 10 * d
        c.drawText("EARLY BUILD  ·  ONE CITY BLOCK TO EXPLORE", 18 * d, 48 * d, label)
        label.textAlign = Paint.Align.CENTER; label.alpha = 255; label.textSize = 12 * d
        if (stickId >= 0) {
            c.drawCircle(sx, sy, 58 * d, ring)
            fill.color = Color.argb(120, 255, 255, 255); c.drawCircle(sx + dx, sy + dy, 24 * d, fill)
        } else {
            label.alpha = 110; c.drawText("move", 60 * d, height - 40 * d, label); label.alpha = 255
        }
        for ((id, x, y) in listOf(Triple("run", runX(), runY()), Triple("jump", jumpX(), jumpY()))) {
            val on = held.containsValue(id) || (id == "run" && input.run)
            fill.color = if (on) Color.argb(170, 255, 140, 80) else Color.argb(90, 20, 10, 30)
            c.drawCircle(x, y, R, fill)
            ring.color = if (on) Color.rgb(255, 190, 140) else Color.argb(170, 255, 255, 255)
            c.drawCircle(x, y, R, ring)
            c.drawText(id.uppercase(), x, y + 4 * d, label)
        }
        ring.color = Color.argb(150, 255, 255, 255)
        postInvalidateOnAnimation()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val id = e.getPointerId(i); val x = e.getX(i); val y = e.getY(i)
                when {
                    hypot(x - runX(), y - runY()) < R * 1.25f -> { held[id] = "run"; input.run = true }
                    hypot(x - jumpX(), y - jumpY()) < R * 1.25f -> { held[id] = "jump"; input.jump = true }
                    x < width * 0.45f && stickId < 0 -> { stickId = id; sx = x; sy = y; dx = 0f; dy = 0f }
                    lookId < 0 -> { lookId = id; lx = x; ly = y }
                }
            }
            MotionEvent.ACTION_MOVE -> for (k in 0 until e.pointerCount) {
                val id = e.getPointerId(k); val x = e.getX(k); val y = e.getY(k)
                if (id == stickId) {
                    var ddx = x - sx; var ddy = y - sy
                    val l = hypot(ddx, ddy); val max = 58 * d
                    if (l > max) { ddx *= max / l; ddy *= max / l }
                    dx = ddx; dy = ddy
                    input.mx = ddx / max; input.my = -ddy / max
                } else if (id == lookId) {
                    input.addLook(x - lx, y - ly); lx = x; ly = y
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                val all = e.actionMasked == MotionEvent.ACTION_CANCEL || e.actionMasked == MotionEvent.ACTION_UP
                val ids = if (all) (0 until e.pointerCount).map { e.getPointerId(it) } else listOf(e.getPointerId(i))
                for (id in ids) {
                    if (held.remove(id) == "run") input.run = false
                    if (id == stickId) { stickId = -1; input.mx = 0f; input.my = 0f }
                    if (id == lookId) lookId = -1
                }
            }
        }
        return true
    }
}
