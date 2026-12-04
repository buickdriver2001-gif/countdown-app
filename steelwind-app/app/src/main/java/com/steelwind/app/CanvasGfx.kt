package com.steelwind.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.SparseArray

/** The painter's drawing, done with the phone's Canvas. Nothing is created while drawing (shaders and tints are kept). */
class CanvasGfx : Gfx {
    var canvas: Canvas? = null
    var w = 0
    var h = 0

    private var col = Color.WHITE
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val serif = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
    private val sans = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val path = Path()
    private val rect = RectF()

    // A soft white spot, tinted for each glow
    private val glowBmp: Bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).also { b ->
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            64f, 64f, 64f, intArrayOf(Color.WHITE, 0x55FFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP
        )
        Canvas(b).drawCircle(64f, 64f, 64f, p)
    }
    private val glowPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val tints = SparseArray<PorterDuffColorFilter>()

    // The gradients in a frame (sky, mist, ground, shading), kept while they don't change
    private val gT = FloatArray(G)
    private val gB = FloatArray(G)
    private val gTop = IntArray(G)
    private val gBottom = IntArray(G)
    private val gHor = BooleanArray(G)
    private val gShader = arrayOfNulls<LinearGradient>(G)
    private var gNext = 0

    // Pictures kept off screen (the far scenery, drawn once), and the screen's canvas while one is being drawn
    private val layers = ArrayList<Bitmap?>()
    private var screen: Canvas? = null
    private val layerPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    override fun width() = w
    override fun height() = h

    override fun color(argb: Int) {
        col = argb
    }

    override fun fillRect(l: Float, t: Float, r: Float, b: Float) {
        val c = canvas ?: return
        fill.color = col
        c.drawRect(l, t, r, b, fill)
    }

    override fun fillCircle(x: Float, y: Float, r: Float) {
        val c = canvas ?: return
        if (r <= 0f) return
        fill.color = col
        c.drawCircle(x, y, r, fill)
    }

    override fun strokeCircle(x: Float, y: Float, r: Float, width: Float) {
        val c = canvas ?: return
        if (r <= 0f) return
        stroke.color = col
        stroke.strokeWidth = width
        c.drawCircle(x, y, r, stroke)
    }

    override fun line(x0: Float, y0: Float, x1: Float, y1: Float, width: Float) {
        val c = canvas ?: return
        stroke.color = col
        stroke.strokeWidth = width
        c.drawLine(x0, y0, x1, y1, stroke)
    }

    override fun poly(xy: FloatArray, n: Int) {
        val c = canvas ?: return
        if (n < 3) return
        path.rewind()
        path.moveTo(xy[0], xy[1])
        for (i in 1 until n) path.lineTo(xy[i * 2], xy[i * 2 + 1])
        path.close()
        fill.color = col
        c.drawPath(path, fill)
    }

    override fun polyline(xy: FloatArray, n: Int, width: Float) {
        val c = canvas ?: return
        if (n < 2) return
        path.rewind()
        path.moveTo(xy[0], xy[1])
        for (i in 1 until n) path.lineTo(xy[i * 2], xy[i * 2 + 1])
        stroke.color = col
        stroke.strokeWidth = width
        c.drawPath(path, stroke)
    }

    override fun roundRect(l: Float, t: Float, r: Float, b: Float, radius: Float) {
        val c = canvas ?: return
        if (r <= l || b <= t) return
        rect.set(l, t, r, b)
        fill.color = col
        c.drawRoundRect(rect, radius, radius, fill)
    }

    override fun vGradient(l: Float, t: Float, r: Float, b: Float, top: Int, bottom: Int) {
        if (b <= t) return
        gradient(l, t, r, b, t, b, top, bottom, false)
    }

    override fun hGradient(l: Float, t: Float, r: Float, b: Float, left: Int, right: Int) {
        if (r <= l) return
        gradient(l, t, r, b, l, r, left, right, true)
    }

    private fun gradient(l: Float, t: Float, r: Float, b: Float, from: Float, to: Float, c0: Int, c1: Int, hor: Boolean) {
        val c = canvas ?: return
        var sh: LinearGradient? = null
        for (i in 0 until G) {
            if (gShader[i] != null && gHor[i] == hor && gT[i] == from && gB[i] == to && gTop[i] == c0 && gBottom[i] == c1) { sh = gShader[i]; break }
        }
        if (sh == null) {
            sh = if (hor) LinearGradient(from, 0f, to, 0f, c0, c1, Shader.TileMode.CLAMP)
                else LinearGradient(0f, from, 0f, to, c0, c1, Shader.TileMode.CLAMP)
            val i = gNext
            gNext = (gNext + 1) % G
            gT[i] = from; gB[i] = to; gTop[i] = c0; gBottom[i] = c1; gHor[i] = hor; gShader[i] = sh
        }
        fill.color = Color.WHITE
        fill.shader = sh
        c.drawRect(l, t, r, b, fill)
        fill.shader = null
    }

    override fun beginLayer(w: Int, h: Int): Int {
        if (w <= 0 || h <= 0 || w > 4096 || h > 4096 || screen != null) return -1
        val bmp = try {
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        } catch (e: OutOfMemoryError) {
            return -1
        } catch (e: RuntimeException) {
            return -1
        }
        layers.add(bmp)
        screen = canvas
        canvas = Canvas(bmp)
        return layers.size - 1
    }

    override fun endLayer() {
        if (screen == null) return
        canvas = screen
        screen = null
    }

    override fun drawLayer(id: Int, x: Float, y: Float, scale: Float, alpha: Int) {
        val c = canvas ?: return
        val bmp = layers.getOrNull(id) ?: return
        if (bmp.isRecycled) return
        layerPaint.alpha = alpha.coerceIn(0, 255)
        rect.set(x, y, x + bmp.width * scale, y + bmp.height * scale)
        c.drawBitmap(bmp, null, rect, layerPaint)
    }

    override fun forgetLayers() {
        for (b in layers) b?.recycle()
        layers.clear()
    }

    override fun glow(x: Float, y: Float, r: Float, argb: Int) {
        val c = canvas ?: return
        if (r <= 1f) return
        val rgb = argb or 0xFF000000.toInt()
        var tint = tints.get(rgb)
        if (tint == null) {
            tint = PorterDuffColorFilter(rgb, PorterDuff.Mode.SRC_IN)
            tints.put(rgb, tint)
        }
        glowPaint.colorFilter = tint
        glowPaint.alpha = (argb ushr 24) and 0xFF
        rect.set(x - r, y - r, x + r, y + r)
        c.drawBitmap(glowBmp, null, rect, glowPaint)
    }

    private fun setText(size: Float, serifFace: Boolean, spacing: Float) {
        text.typeface = if (serifFace) serif else sans
        text.textSize = size.coerceAtLeast(1f)
        text.letterSpacing = spacing
    }

    override fun text(s: String, x: Float, y: Float, size: Float, align: Int, serifFace: Boolean, spacing: Float) {
        val c = canvas ?: return
        setText(size, serifFace, spacing)
        text.color = col
        text.textAlign = if (align < 0) Paint.Align.LEFT else if (align == 0) Paint.Align.CENTER else Paint.Align.RIGHT
        c.drawText(s, x, y, text)
    }

    override fun textWidth(s: String, size: Float, serifFace: Boolean, spacing: Float): Float {
        setText(size, serifFace, spacing)
        return text.measureText(s)
    }

    // Shapes kept from frame to frame (the mountains): built once, then only moved
    private val shapes = ArrayList<Path>()

    override fun keepShape(xy: FloatArray, n: Int): Int {
        val p = Path()
        if (n >= 3) {
            p.moveTo(xy[0], xy[1])
            for (i in 1 until n) p.lineTo(xy[i * 2], xy[i * 2 + 1])
            p.close()
        }
        shapes.add(p)
        return shapes.size - 1
    }

    override fun drawShape(id: Int, dx: Float, dy: Float) {
        val c = canvas ?: return
        val p = shapes.getOrNull(id) ?: return
        fill.color = col
        c.save()
        c.translate(dx, dy)
        c.drawPath(p, fill)
        c.restore()
    }

    override fun forgetShapes() {
        shapes.clear()
    }

    private companion object {
        const val G = 32
    }
}
