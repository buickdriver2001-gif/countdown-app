package com.gamehub.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

/**
 * Lightweight CRT finish for NEXUS terminal surfaces.
 * Static scanlines only: no animation loop, so covered/idle screens remain battery friendly.
 */
object TerminalFx {
    fun drawScanlines(c: Canvas, width: Float, height: Float, density: Float, strength: Int = 18) {
        val p = scanPaint
        p.color = Color.argb(strength.coerceIn(0, 40), 75, 255, 125)
        p.strokeWidth = (0.65f * density).coerceAtLeast(0.5f)
        val step = (4f * density).coerceAtLeast(3f)
        var y = 1f * density
        while (y < height) {
            c.drawLine(0f, y, width, y, p)
            y += step
        }
        p.color = Color.argb((strength * 0.45f).toInt().coerceIn(0, 20), 30, 125, 58)
        val edge = 9f * density
        c.drawLine(edge, 0f, edge, height, p)
        c.drawLine(width - edge, 0f, width - edge, height, p)
    }

    private val scanPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    class Overlay(context: Context) : View(context) {
        private val density = resources.displayMetrics.density
        init {
            isClickable = false
            isFocusable = false
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            setWillNotDraw(false)
        }
        override fun onDraw(canvas: Canvas) {
            drawScanlines(canvas, width.toFloat(), height.toFloat(), density)
        }
    }
}
