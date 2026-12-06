package com.wildmark.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Drawing the hunting grounds as a hunter's map: the land (areas and passes, with the cliffs as a dark edge), the
 * camp, the hunter and the monsters. Used by the full map and by the minimap in the corner of the hunt.
 *
 * World to screen: north (+z) is up and the hunter's right when facing north (-x) is right, exactly as the 3D view
 * shows it; the minimap also turns with the camera, so up on it is always the way the camera looks.
 */
object MapArt {
    /** Where the map is looked at from: screen point (cx, cy) shows world point (wx, wz); [k] pixels a metre; turned by [yaw]. */
    class View2(var cx: Float = 0f, var cy: Float = 0f, var wx: Float = 0f, var wz: Float = 0f, var k: Float = 1f, var yaw: Float = 0f) {
        fun sx(x: Float, z: Float): Float { val dx = x - wx; val dz = z - wz; return cx + (-dx * cos(yaw) + dz * sin(yaw)) * k }
        fun sy(x: Float, z: Float): Float { val dx = x - wx; val dz = z - wz; return cy - (dx * sin(yaw) + dz * cos(yaw)) * k }
        /** Sets [c] up so drawing at world (x, z) lands where [sx] / [sy] say. */
        fun apply(c: Canvas) {
            c.translate(cx, cy); c.scale(-k, -k); c.rotate(Math.toDegrees(yaw.toDouble()).toFloat()); c.translate(-wx, -wz)
        }
    }

    const val PARCHMENT = 0xFFC9B28A.toInt()
    const val CLIFF = 0xFF4A3424.toInt()

    /** The land: every area and pass, first wider in the cliffs' colour, then in the land's colour (so the union has an edge). */
    fun land(c: Canvas, v: View2, paint: Paint, edge: Float, landColor: Int = PARCHMENT, cliffColor: Int = CLIFF) {
        c.save()
        v.apply(c)
        paint.strokeCap = Paint.Cap.ROUND
        for (pass in 0..1) {
            val grow = if (pass == 0) edge else 0f
            paint.color = if (pass == 0) cliffColor else landColor
            for (s in Atlas.SHAPES) {
                if (s.x0 == s.x1 && s.z0 == s.z1) {
                    paint.style = Paint.Style.FILL
                    c.drawCircle(s.x0, s.z0, s.r + grow, paint)
                } else {
                    paint.style = Paint.Style.STROKE; paint.strokeWidth = (s.r + grow) * 2f
                    c.drawLine(s.x0, s.z0, s.x1, s.z1, paint)
                }
            }
        }
        // Each area's own tint, faintly, so they read as different places
        paint.style = Paint.Style.FILL
        for (a in Atlas.AREAS) {
            paint.color = AREA_TINT[a.kind]
            c.drawCircle(a.x, a.z, a.r * 0.92f, paint)
        }
        c.restore()
        paint.style = Paint.Style.FILL
    }

    private val AREA_TINT = intArrayOf(
        0x22806A5A, // the courtyard's stone
        0x2266A040, // the meadow's grass
        0x33305A28, // the wood
        0x33506048, // the fen
        0x229AA060, // the highlands
        0x33B8D8F0, // the hollow's ice
        0x33A04020) // the peak's ash and fire

    /** The camp: a little tent. */
    fun tent(c: Canvas, x: Float, y: Float, s: Float, paint: Paint) {
        val p = Path()
        p.moveTo(x, y - s); p.lineTo(x + s, y + s * 0.7f); p.lineTo(x - s, y + s * 0.7f); p.close()
        paint.style = Paint.Style.FILL; paint.color = 0xFF3A6A9A.toInt(); c.drawPath(p, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = s * 0.18f; paint.color = 0xFFF2E6C8.toInt(); c.drawPath(p, paint)
        paint.style = Paint.Style.FILL
    }

    /** The hunter: an arrow pointing the way it faces (screen angle [ang], 0 = up). */
    fun hunter(c: Canvas, x: Float, y: Float, ang: Float, s: Float, paint: Paint) {
        val p = Path()
        val fx = sin(ang); val fy = -cos(ang)
        p.moveTo(x + fx * s, y + fy * s)
        p.lineTo(x - fx * s * 0.7f + fy * s * 0.75f, y - fy * s * 0.7f - fx * s * 0.75f)
        p.lineTo(x - fx * s * 0.3f, y - fy * s * 0.3f)
        p.lineTo(x - fx * s * 0.7f - fy * s * 0.75f, y - fy * s * 0.7f + fx * s * 0.75f)
        p.close()
        paint.style = Paint.Style.FILL; paint.color = 0xFFFFF4D8.toInt(); c.drawPath(p, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = s * 0.16f; paint.color = 0xFF2A1A10.toInt(); c.drawPath(p, paint)
        paint.style = Paint.Style.FILL
    }

    /**
     * A monster: a disc in its colour with its initial; the quest's monster ringed in gold. Asleep it shows "z", slain
     * a cross; limping, a small mark.
     */
    fun beast(c: Canvas, x: Float, y: Float, s: Float, kind: Int, target: Boolean, doing: Int, paint: Paint, text: Paint, pulse: Float) {
        val sp = Species.byId(kind)
        if (target && doing != HudState.BEAST_DEAD) {
            paint.style = Paint.Style.STROKE; paint.color = 0xFFFFD27A.toInt(); paint.strokeWidth = s * 0.22f
            c.drawCircle(x, y, s * (1.35f + 0.15f * pulse), paint)
        }
        paint.style = Paint.Style.FILL
        paint.color = if (doing == HudState.BEAST_DEAD) 0xFF6A5A50.toInt() else (sp.titleColor or 0xFF000000.toInt())
        c.drawCircle(x, y, s, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = s * 0.16f; paint.color = 0xFF1A100A.toInt()
        c.drawCircle(x, y, s, paint)
        paint.style = Paint.Style.FILL
        text.textSize = s * 1.25f; text.color = 0xFF1A100A.toInt(); text.textAlign = Paint.Align.CENTER
        c.drawText(sp.name.substring(0, 1), x, y + s * 0.45f, text)
        when (doing) {
            HudState.BEAST_DEAD -> {
                paint.style = Paint.Style.STROKE; paint.strokeWidth = s * 0.25f; paint.color = 0xFFE8D8C8.toInt()
                c.drawLine(x - s * 0.7f, y - s * 0.7f, x + s * 0.7f, y + s * 0.7f, paint)
                c.drawLine(x - s * 0.7f, y + s * 0.7f, x + s * 0.7f, y - s * 0.7f, paint)
                paint.style = Paint.Style.FILL
            }
            HudState.BEAST_SLEEPING -> { text.textSize = s * 1.1f; text.color = 0xFFB8D8FF.toInt(); c.drawText("z", x + s * 1.2f, y - s * 0.9f, text) }
            HudState.BEAST_LIMPING -> { paint.color = 0xFFE8C88A.toInt(); c.drawCircle(x + s * 1.05f, y - s * 0.95f, s * 0.35f, paint) }
        }
    }

    fun doingWords(doing: Int): String = when (doing) {
        HudState.BEAST_FIGHTING -> "after you"; HudState.BEAST_LIMPING -> "limping"; HudState.BEAST_SLEEPING -> "asleep"
        HudState.BEAST_DEAD -> "slain"; else -> "roaming"
    }

    /** The middle of the land and how far it reaches (for fitting the whole map on screen). */
    val BOUNDS: FloatArray = run {
        var x0 = 1e9f; var x1 = -1e9f; var z0 = 1e9f; var z1 = -1e9f
        for (s in Atlas.SHAPES) {
            x0 = min(x0, min(s.x0, s.x1) - s.r); x1 = max(x1, max(s.x0, s.x1) + s.r)
            z0 = min(z0, min(s.z0, s.z1) - s.r); z1 = max(z1, max(s.z0, s.z1) + s.r)
        }
        floatArrayOf(x0, z0, x1, z1)
    }
}

/**
 * The full map (opened from the minimap or the pause menu; the hunt waits meanwhile): the whole land with its numbered
 * areas, the camp, where you are and which way you face, and every monster loose in it, the quest's ringed in gold.
 * Beside it, the monsters and what each is doing. Its own Back button closes it (touching the map does nothing).
 */
@SuppressLint("ViewConstructor")
class MapView(context: Context, private val renderer: GameRenderer) : View(context) {
    /** [str] shortened with an ellipsis to fit [width] in the text paint's current size. */
    private fun fit(str: String, width: Float): String {
        if (text.measureText(str) <= width) return str
        var n = str.length
        while (n > 1 && text.measureText(str.substring(0, n) + "…") > width) n--
        return str.substring(0, n) + "…"
    }

    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }
    private val serif = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD) }
    private val v = MapArt.View2()
    private val rect = RectF()
    private val s = HudState()
    /** Room kept clear on the right for the list of monsters and the Back button (worked out from the width). */
    private var sideWidth = 0f
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD); style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }

    /** Takes a fresh look at the hunt (call when the map opens). */
    fun refresh() {
        val h = renderer.hud
        synchronized(h) {
            s.hunterX = h.hunterX; s.hunterZ = h.hunterZ; s.hunterYaw = h.hunterYaw; s.area = h.area; s.beastN = h.beastN
            for (i in 0 until h.beastN) {
                s.beastX[i] = h.beastX[i]; s.beastZ[i] = h.beastZ[i]; s.beastKind[i] = h.beastKind[i]
                s.beastTarget[i] = h.beastTarget[i]; s.beastDoing[i] = h.beastDoing[i]; s.beastName[i] = h.beastName[i]
            }
        }
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val hh = height.toFloat()
        sideWidth = min(260 * d, w * 0.36f)
        c.drawColor(Color.argb(235, 18, 11, 8))
        val b = MapArt.BOUNDS
        val mapW = w - sideWidth - 24 * d; val mapH = hh - 24 * d
        val k = min(mapW / (b[2] - b[0]), mapH / (b[3] - b[1]))
        v.cx = 12 * d + mapW / 2; v.cy = 12 * d + mapH / 2
        v.wx = (b[0] + b[2]) / 2; v.wz = (b[1] + b[3]) / 2; v.k = k; v.yaw = 0f
        MapArt.land(c, v, paint, 3.5f)
        // Each area's number, and its name under it
        for (a in Atlas.AREAS) {
            val x = v.sx(a.x, a.z); val y = v.sy(a.x, a.z)
            val here = a.kind == s.area
            paint.color = if (here) 0xFFF2C66A.toInt() else 0xCC2A1A10.toInt()
            c.drawCircle(x, y, 13 * d, paint)
            text.textAlign = Paint.Align.CENTER; text.textSize = 14f * d
            text.color = if (here) 0xFF2A1A10.toInt() else 0xFFF2E6C8.toInt()
            c.drawText(a.no.toString(), x, y + 5 * d, text)
            // (a dark edge round the letters, so the name reads over the land, the cliffs or the dark)
            serif.textAlign = Paint.Align.CENTER; serif.textSize = 12f * d; serif.color = 0xFFF5E6C8.toInt()
            halo.textAlign = Paint.Align.CENTER; halo.textSize = 12f * d; halo.color = 0xE6140C08.toInt(); halo.strokeWidth = 3f * d
            c.drawText(a.name, x, y + 29 * d, halo)
            c.drawText(a.name, x, y + 29 * d, serif)
        }
        val campX = v.sx(Land.CAMP[0], Land.CAMP[1]); val campY = v.sy(Land.CAMP[0], Land.CAMP[1])
        MapArt.tent(c, campX, campY + 6 * d, 7 * d, paint)
        text.textSize = 10f * d; text.color = 0xFF2A1A10.toInt(); c.drawText("CAMP", campX, campY + 22 * d, text)
        for (i in 0 until s.beastN) {
            MapArt.beast(c, v.sx(s.beastX[i], s.beastZ[i]), v.sy(s.beastX[i], s.beastZ[i]), 8 * d, s.beastKind[i], s.beastTarget[i], s.beastDoing[i], paint, text, 0.5f)
        }
        // The hunter: north-up, so the arrow points the way it faces as seen from above (-x is to the right)
        MapArt.hunter(c, v.sx(s.hunterX, s.hunterZ), v.sy(s.hunterX, s.hunterZ), -s.hunterYaw, 10 * d, paint)

        // Beside the map: the monsters and what they're doing
        if (sideWidth > 0f) {
            val x0 = w - sideWidth
            var y = 26 * d
            serif.textAlign = Paint.Align.LEFT; serif.textSize = 20f * d; serif.color = 0xFFF5E1C8.toInt()
            c.drawText("Map", x0, y + 4 * d, serif)
            y += 26 * d
            text.textAlign = Paint.Align.LEFT
            val here = Atlas.AREAS.firstOrNull { it.kind == s.area }
            if (here != null) {
                text.textSize = 11f * d; text.color = 0xFFC9A08C.toInt(); c.drawText("YOU'RE IN", x0, y, text); y += 16 * d
                text.textSize = 13f * d; text.color = 0xFFF2C66A.toInt(); c.drawText(fit("${here.no} · ${here.name}", sideWidth - 12 * d), x0, y, text); y += 24 * d
            }
            text.textSize = 11f * d; text.color = 0xFFC9A08C.toInt(); c.drawText("MONSTERS", x0, y, text); y += 8 * d
            for (i in 0 until s.beastN) {
                y += 26 * d
                MapArt.beast(c, x0 + 9 * d, y - 4 * d, 8 * d, s.beastKind[i], s.beastTarget[i], s.beastDoing[i], paint, text, 0.5f)
                text.textAlign = Paint.Align.LEFT; text.textSize = 13f * d; text.color = 0xFFF2E6C8.toInt()
                val sp = Species.byId(s.beastKind[i])
                val area = Atlas.AREAS.firstOrNull { it.kind == Atlas.areaAt(s.beastX[i], s.beastZ[i]) }
                c.drawText(sp.display, x0 + 26 * d, y - 6 * d, text)
                if (s.beastTarget[i]) {
                    val nw = text.measureText(sp.display)
                    text.textSize = 10f * d; text.color = 0xFFFFD27A.toInt(); c.drawText("QUEST", x0 + 32 * d + nw, y - 6 * d, text)
                }
                text.textSize = 11f * d; text.color = 0xFFC9A08C.toInt()
                c.drawText(fit(MapArt.doingWords(s.beastDoing[i]) + (if (area != null) " · area ${area.no}" else ""), sideWidth - 32 * d), x0 + 26 * d, y + 8 * d, text)
                y += 10 * d
            }
        }
    }
}
