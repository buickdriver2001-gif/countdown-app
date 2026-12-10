package com.wanderstar.app

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

/** A panel or button shape for the menus: two opposite corners cut off, a translucent fill and a thin lit edge. */
class CutDrawable(private var fillColor: Int, private val edgeColor: Int, private val cut: Float, private val edge: Float) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = edge }
    private val path = Path()

    fun setColor(c: Int) { fillColor = c; invalidateSelf() }

    override fun draw(c: Canvas) {
        val b = bounds
        val h = edge / 2
        val l = b.left + h; val t = b.top + h; val r = b.right - h; val bt = b.bottom - h
        path.reset()
        path.moveTo(l + cut, t); path.lineTo(r, t); path.lineTo(r, bt - cut); path.lineTo(r - cut, bt)
        path.lineTo(l, bt); path.lineTo(l, t + cut); path.close()
        fill.color = fillColor; c.drawPath(path, fill)
        line.color = edgeColor; c.drawPath(path, line)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
