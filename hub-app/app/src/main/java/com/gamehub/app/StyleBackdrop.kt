package com.gamehub.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.max

/**
 * The background that goes with each home style, shared by the home screen, Recent Apps, the cover that shows
 * while apps open and close, and the lock screen (Settings → Lock screen → Background → Same as home screen), so
 * everything matches the style you've picked:
 *  - "archive": a soft gray room, lit from above, with a faint horizon
 *  - "dash": dark slate with a faint green-white light from above (the Dashboard style)
 *  - "desk": deep blue into teal with soft blooms of light (the Desktop style)
 *  - "nexus": NEXUS's own deep blue (List, Data grid and Tiles), with its world of glass towers where there's room
 */
object StyleBackdrop {
    /** Which background the home style in Settings goes with. */
    fun kind(c: Context): String = when (c.getSharedPreferences("hub", Context.MODE_PRIVATE).getString("homeStyle", "ps2")) {
        "archive" -> "archive"; "dash" -> "dash"; "desk" -> "desk"; "terminal" -> "terminal"; else -> "nexus"
    }

    /** True for the light background (white words on it need a little shade behind them to read well). */
    fun light(kind: String) = kind == "archive"

    /** [kind]'s background, [w] × [h] ("nexus": the plain deep blue; the world, if wanted, is drawn on top). */
    fun bitmap(w: Int, h: Int, d: Float, kind: String): Bitmap {
        val b = Bitmap.createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        draw(Canvas(b), w.toFloat(), h.toFloat(), d, kind)
        return b
    }

    fun draw(c: Canvas, w: Float, h: Float, d: Float, kind: String) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        when (kind) {
            "terminal" -> matrixRain(c, w, h, d, p)
            "archive" -> grayRoom(c, w, h, d, p)
            "dash" -> slateRoom(c, w, h, p)
            "desk" -> deskWallpaper(c, w, h, p)
            else -> nexusBlue(c, w, h, p)
        }
        p.shader = null
    }

    /** Subtle falling phosphor glyphs over a near-black green field. */
    private fun matrixRain(c: Canvas, w: Float, h: Float, d: Float, p: Paint) {
        p.shader = LinearGradient(0f, 0f, 0f, h,
            intArrayOf(Color.rgb(0, 5, 2), Color.rgb(0, 12, 4), Color.BLACK), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w * 0.5f, h * 0.42f, max(w, h) * 0.72f,
            intArrayOf(Color.argb(30, 0, 110, 38), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = null
        p.typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.NORMAL)
        p.textSize = 9f * d
        p.textAlign = Paint.Align.CENTER
        val glyphs = "01アイウエオカキクケコ<>[]{}"
        var x = 13f * d
        var col = 0
        while (x < w) {
            var y = -((col * 37) % 91) * d
            p.color = Color.argb(24 + (col * 7 % 20), 45, 205, 88)
            while (y < h) {
                val index = kotlin.math.abs(col * 11 + (y / (17f * d)).toInt() * 7) % glyphs.length
                c.drawText(glyphs[index].toString(), x, y, p)
                y += (17f + (col % 3) * 4f) * d
            }
            x += 27f * d
            col++
        }
        p.textAlign = Paint.Align.LEFT
    }

    /** NEXUS's own: deep blue, a soft glow in the middle, darker round the edges. */
    private fun nexusBlue(c: Canvas, w: Float, h: Float, p: Paint) {
        p.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(Color.rgb(2, 3, 10), Color.rgb(6, 12, 34), Color.rgb(1, 2, 6)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w / 2, h * 0.45f, w * 0.9f, intArrayOf(Color.argb(80, 40, 90, 220), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w / 2, h * 0.45f, max(w, h) * 0.75f, intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(170, 0, 0, 4)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
    }

    /** The archive's room: a soft gray, lit from above the middle, with a faint horizon and a darker floor. */
    fun grayRoom(c: Canvas, w: Float, h: Float, d: Float, p: Paint) {
        p.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(Color.rgb(98, 102, 110), Color.rgb(82, 86, 94), Color.rgb(60, 63, 70), Color.rgb(36, 38, 43)),
            floatArrayOf(0f, 0.4f, 0.66f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w / 2, h * 0.3f, w * 0.95f, intArrayOf(Color.argb(70, 235, 238, 245), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        val hy = h * 0.66f
        p.shader = LinearGradient(0f, hy, 0f, h, intArrayOf(Color.TRANSPARENT, Color.argb(70, 0, 0, 0)), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, hy, w, h, p)
        p.shader = LinearGradient(0f, 0f, w, 0f, intArrayOf(Color.TRANSPARENT, Color.argb(46, 255, 255, 255), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, hy - 0.75f * d, w, hy + 0.75f * d, p)
        p.shader = RadialGradient(w / 2, h * 0.45f, max(w, h) * 0.78f, intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(130, 14, 15, 18)),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = null
    }

    /** The dashboard's room: dark slate with a faint green-white light from above. */
    fun slateRoom(c: Canvas, w: Float, h: Float, p: Paint) {
        p.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(Color.rgb(36, 44, 46), Color.rgb(20, 28, 30), Color.rgb(8, 12, 13)), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w / 2, h * 0.18f, w * 1.0f, intArrayOf(Color.argb(60, 190, 235, 200), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w / 2, h * 0.5f, max(w, h) * 0.8f, intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(120, 0, 0, 0)),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = null
    }

    /** The desktop's wallpaper: deep blue into teal, with two soft blooms of light (an original design). */
    fun deskWallpaper(c: Canvas, w: Float, h: Float, p: Paint) {
        p.shader = LinearGradient(0f, 0f, w * 0.4f, h, intArrayOf(Color.rgb(10, 34, 82), Color.rgb(16, 66, 124), Color.rgb(6, 26, 58)), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w * 0.68f, h * 0.46f, w * 0.95f, intArrayOf(Color.argb(130, 80, 170, 255), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w * 0.22f, h * 0.7f, w * 0.75f, intArrayOf(Color.argb(90, 120, 90, 255), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = LinearGradient(0f, h * 0.2f, w, h * 0.55f, intArrayOf(Color.TRANSPARENT, Color.argb(36, 255, 255, 255), Color.TRANSPARENT), floatArrayOf(0.2f, 0.5f, 0.8f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = null
    }
}
