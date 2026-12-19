package com.gamehub.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import kotlin.math.roundToInt

/**
 * Lightweight CRT finish for NEXUS terminal surfaces.
 * A tiny repeating bitmap draws scanlines in one pass, with no animation loop.
 */
object TerminalFx {
    private val scanPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var scanShader: Shader? = null
    private var shaderDensity = 0f

    fun drawScanlines(c: Canvas, width: Float, height: Float, density: Float, strength: Int = 18) {
        if (shaderDensity != density || scanShader == null) {
            val period = (4f * density).roundToInt().coerceAtLeast(3)
            val bitmap = Bitmap.createBitmap(2, period, Bitmap.Config.ARGB_8888)
            val pixel = Color.argb(22, 75, 255, 125)
            for (x in 0..1) bitmap.setPixel(x, 0, pixel)
            scanShader = BitmapShader(bitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            shaderDensity = density
        }
        scanPaint.shader = scanShader
        scanPaint.alpha = (strength * 255 / 22).coerceIn(0, 255)
        c.drawRect(0f, 0f, width, height, scanPaint)
        scanPaint.shader = null

        edgePaint.color = Color.argb((strength * 0.45f).toInt().coerceIn(0, 20), 30, 125, 58)
        edgePaint.strokeWidth = (0.7f * density).coerceAtLeast(0.5f)
        val edge = 9f * density
        c.drawLine(edge, 0f, edge, height, edgePaint)
        c.drawLine(width - edge, 0f, width - edge, height, edgePaint)
    }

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
