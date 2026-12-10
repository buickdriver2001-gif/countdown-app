package com.wanderstar.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * The galaxy from above: its glowing arms and core behind every one of its star systems, the one you're in,
 * how far the hyperdrive reaches, where you've been, where missions and your course lead. Drag to look round,
 * pinch to zoom, tap a star to see its worlds, then jump there or set a course to fly there.
 */
@SuppressLint("ViewConstructor")
class MapView(context: Context, private val onJump: (Int) -> Unit, private val onClose: () -> Unit, private val onCourse: (Int) -> Unit) : View(context) {
    private val d = resources.displayMetrics.density
    /** Where you are, which systems you've visited, and whether the ship can jump right now (set when opened). */
    var here = 0
    var visited: Set<Int> = emptySet()
    var canJump = false
    var whyNot = ""
    /** The hyperdrive's reach (light years), systems your missions send you to, and your course (-1: none). */
    var range = Galaxy.JUMP_RANGE
    var goals: Set<Int> = emptySet()
    var course = -1
    private var selected = -1
    // View: galaxy point at the screen's middle, and pixels per light year
    private var cx = 0f; private var cz = 0f; private var scale = 1f

    private val pts = Array(6) { FloatArray(0) }
    private val starPaint = Array(6) { Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND } }
    private val starRGB = intArrayOf(Color.rgb(255, 232, 190), Color.rgb(255, 190, 120), Color.rgb(255, 140, 100),
        Color.rgb(240, 245, 255), Color.rgb(170, 200, 255), Color.rgb(160, 255, 185))
    private val CYAN = Color.rgb(110, 228, 255)
    private val GOLD = Color.rgb(255, 205, 110)
    private val mono = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(205, 240, 255); textSize = 11 * d; typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD); letterSpacing = 0.12f }
    private val title = Paint(mono).apply { color = Color.WHITE; textSize = 20 * d; letterSpacing = 0.2f }
    private val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(225, 235, 248); textSize = 12.5f * d; typeface = Typeface.create("sans-serif", Typeface.NORMAL) }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.4f * d; color = CYAN }
    private val dashed = Paint(ring).apply { pathEffect = DashPathEffect(floatArrayOf(7 * d, 6 * d), 0f) }
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f; color = Color.argb(26, 110, 228, 255) }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val path = Path()
    private val closeRect = RectF(); private val centreRect = RectF(); private val jumpRect = RectF(); private val courseRect = RectF()
    private val m = Matrix()

    init {
        for (k in 0 until 6) starPaint[k].color = starRGB[k]
        for (k in 0 until 6) {
            val n = (0 until Galaxy.COUNT).count { Galaxy.starKind(it) == k }
            pts[k] = FloatArray(n * 2)
        }
        setBackgroundColor(Color.rgb(2, 4, 10))
    }

    /** Opens centred on where you are, zoomed so the hyperdrive's reach fills a good part of the screen. */
    fun open(at: Int, seen: Set<Int>, jumpOk: Boolean, reason: String) {
        here = at; visited = seen; canJump = jumpOk; whyNot = reason; selected = if (course >= 0) course else -1
        cx = Galaxy.x[at]; cz = Galaxy.z[at]
        scale = if (height > 0) height * 0.3f / range else 2f
        invalidate()
    }

    private fun sx(i: Int) = width / 2f + (Galaxy.x[i] - cx) * scale
    private fun sy(i: Int) = height / 2f + (Galaxy.z[i] - cz) * scale

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        // The galaxy's glow: its arms and core, painted once
        val g = glow()
        m.reset()
        m.postScale(GLOW_EXTENT * 2 / GLOW_N * scale, GLOW_EXTENT * 2 / GLOW_N * scale)
        m.postTranslate(w / 2 + (-GLOW_EXTENT - cx) * scale, h / 2 + (-GLOW_EXTENT - cz) * scale)
        glowPaint.alpha = 255
        c.drawBitmap(g, m, glowPaint)
        // A faint grid, spaced to suit the zoom
        var step = 10f
        while (step * scale < 70 * d) step *= if (step.toString().startsWith("1")) 5f else 2f
        val gx0 = kotlin.math.floor((cx - w / 2 / scale) / step) * step
        val gz0 = kotlin.math.floor((cz - h / 2 / scale) / step) * step
        var gx = gx0
        while (gx < cx + w / 2 / scale) { val x = w / 2 + (gx - cx) * scale; c.drawLine(x, 0f, x, h, grid); gx += step }
        var gz = gz0
        while (gz < cz + h / 2 / scale) { val y = h / 2 + (gz - cz) * scale; c.drawLine(0f, y, w, y, grid); gz += step }

        // All the stars, a batch per colour; close up, each gets a soft halo
        val counts = IntArray(6)
        for (i in 0 until Galaxy.COUNT) {
            val k = Galaxy.starKind(i)
            val x = sx(i); val y = sy(i)
            if (x < -4 || y < -4 || x > w + 4 || y > h + 4) continue
            pts[k][counts[k] * 2] = x; pts[k][counts[k] * 2 + 1] = y; counts[k]++
        }
        val dot = (1.2f + scale * 0.35f).coerceIn(1.4f * d, 5f * d)
        if (scale > 2.2f) for (k in 0 until 6) {
            fill.color = starRGB[k]; fill.alpha = 34
            for (j in 0 until counts[k]) c.drawCircle(pts[k][j * 2], pts[k][j * 2 + 1], dot * 2.4f, fill)
        }
        for (k in 0 until 6) {
            starPaint[k].strokeWidth = dot * (if (k == Galaxy.STAR_BLUE) 1.35f else if (k == Galaxy.STAR_RED) 0.8f else 1f)
            starPaint[k].alpha = 230
            c.drawPoints(pts[k], 0, counts[k] * 2, starPaint[k])
        }
        // Names, when zoomed in far enough to read them (the nearest the middle first)
        if (scale > 4f) {
            var shownN = 0
            mono.textSize = 9.5f * d; mono.alpha = 150
            for (i in Galaxy.inReach(here, (w / scale * 0.6f).coerceAtMost(400f)).take(60)) {
                val x = sx(i); val y = sy(i)
                if (x < 0 || y < 0 || x > w || y > h) continue
                c.drawText(Galaxy.name(i).uppercase(), x + dot + 4 * d, y + 3 * d, mono)
                if (++shownN > 40) break
            }
        }
        val hx = sx(here); val hy = sy(here)
        // The hyperdrive's reach
        dashed.color = CYAN; dashed.alpha = 150
        c.drawCircle(hx, hy, range * scale, dashed)
        mono.textSize = 9.5f * d; mono.alpha = 190; mono.color = CYAN
        c.drawText("HYPERDRIVE ${range.toInt()} LY", hx + 6 * d, hy - range * scale - 6 * d, mono)
        mono.color = Color.rgb(205, 240, 255)
        // Where you've been
        ring.color = CYAN; ring.alpha = 130; ring.strokeWidth = 1.1f * d
        for (v in visited) if (v != here) c.drawCircle(sx(v), sy(v), dot + 3 * d, ring)
        // Where missions lead (gold diamonds)
        ring.color = GOLD; ring.alpha = 230
        for (gs in goals) if (gs != here) diamond(c, sx(gs), sy(gs), dot + 8 * d, ring)
        // Your course: a dashed gold line to its star
        if (course >= 0) {
            dashed.color = GOLD; dashed.alpha = 220
            c.drawLine(hx, hy, sx(course), sy(course), dashed)
            ring.color = GOLD; c.drawCircle(sx(course), sy(course), dot + 7 * d, ring)
        }
        // The chosen star, and the way to it
        if (selected >= 0 && selected != here && selected != course) {
            dashed.color = CYAN; dashed.alpha = 200
            c.drawLine(hx, hy, sx(selected), sy(selected), dashed)
            val mx = (hx + sx(selected)) / 2; val my = (hy + sy(selected)) / 2
            mono.alpha = 230; mono.textSize = 10 * d
            c.drawText("${Galaxy.distance(here, selected).toInt()} LY", mx + 6 * d, my - 6 * d, mono)
        }
        if (selected >= 0) { ring.color = CYAN; ring.alpha = 255; ring.strokeWidth = 1.8f * d; brackets(c, sx(selected), sy(selected), dot + 9 * d) }
        // You
        ring.color = Color.WHITE; ring.alpha = 255; ring.strokeWidth = 2f * d
        c.drawCircle(hx, hy, dot + 6 * d, ring)
        mono.alpha = 230; mono.textSize = 10 * d
        c.drawText("YOU ARE HERE", hx + dot + 11 * d, hy + 4 * d, mono)
        ring.strokeWidth = 1.4f * d

        // Heading, legend, scale
        c.drawText("GALAXY MAP", 18 * d, 34 * d, title)
        mono.alpha = 180; mono.textSize = 10 * d
        c.drawText("${"%,d".format(Galaxy.COUNT)} STAR SYSTEMS  ·  ${"%,d".format(Galaxy.worldCount)} WORLDS  ·  ${visited.size} VISITED", 18 * d, 52 * d, mono)
        var lx = 18 * d
        val ly = h - 40 * d
        for (k in 0 until 6) {
            fill.color = starRGB[k]; c.drawCircle(lx + 4 * d, ly - 4 * d, 3.5f * d, fill)
            mono.alpha = 170; mono.textSize = 9 * d
            val name = Galaxy.STAR_NAMES[k].uppercase()
            c.drawText(name, lx + 11 * d, ly, mono)
            lx += mono.measureText(name) + 24 * d
        }
        mono.alpha = 140
        c.drawText("DRAG TO LOOK ROUND  ·  PINCH TO ZOOM  ·  TAP A STAR", 18 * d, h - 18 * d, mono)
        // Scale bar
        val barLy = step
        val bw = barLy * scale
        ring.color = CYAN; ring.alpha = 200
        val bx = w - 30 * d - bw; val byy = h - 18 * d
        if (selected < 0) {
            c.drawLine(bx, byy, bx + bw, byy, ring); c.drawLine(bx, byy - 4 * d, bx, byy + 1, ring); c.drawLine(bx + bw, byy - 4 * d, bx + bw, byy + 1, ring)
            mono.alpha = 200; mono.textAlign = Paint.Align.CENTER
            c.drawText("${barLy.toInt()} LY", bx + bw / 2, byy - 6 * d, mono)
            mono.textAlign = Paint.Align.LEFT
        }
        // Buttons
        closeRect.set(w - 104 * d, 16 * d, w - 16 * d, 50 * d)
        centreRect.set(w - 204 * d, 16 * d, w - 114 * d, 50 * d)
        button(c, closeRect, "CLOSE", true)
        button(c, centreRect, "CENTRE", true)
        if (selected >= 0) card(c, w, h)
    }

    private fun card(c: Canvas, w: Float, h: Float) {
        val s = selected
        val sys = Galaxy.system(s)
        val worlds = sys.planets
        val lines = min(worlds.size, 8)
        val cw = 290 * d
        val ch = (148 + lines * 17) * d
        val r = RectF(w - cw - 16 * d, max(64 * d, h - ch - 16 * d), w - 16 * d, h - 16 * d)
        cutPanel(c, r, Color.argb(232, 6, 14, 28))
        var y = r.top + 30 * d
        title.textSize = 18 * d
        c.drawText(sys.name.uppercase(), r.left + 16 * d, y, title); y += 19 * d
        title.textSize = 20 * d
        val dist = Galaxy.distance(here, s)
        mono.alpha = 210; mono.textSize = 10 * d
        c.drawText("${Galaxy.STAR_NAMES[Galaxy.starKind(s)].uppercase()}  ·  ${if (s == here) "YOU ARE HERE" else "${dist.toInt()} LIGHT YEARS"}" +
            (if (s in visited) "  ·  VISITED" else "") + (if (s in goals) "  ·  MISSION" else ""), r.left + 16 * d, y, mono)
        y += 20 * d
        // Its worlds (moons set in)
        for (p in worlds.take(lines)) {
            fill.color = kindColor(p.kind)
            val ix = r.left + (if (p.moon) 30 else 18) * d
            c.drawCircle(ix + 4 * d, y - 4 * d, (if (p.moon) 3f else 4.5f) * d, fill)
            body.alpha = 230
            c.drawText("${p.name}  ", ix + 14 * d, y, body)
            val nw = body.measureText("${p.name}  ")
            mono.alpha = 160; mono.textSize = 9.5f * d
            c.drawText((if (p.moon) "MOON · " else "") + p.kind.name + (if (p.rings) " · RINGS" else ""), ix + 14 * d + nw, y, mono)
            y += 17 * d
        }
        if (worlds.size > lines) { mono.alpha = 150; c.drawText("+ ${worlds.size - lines} MORE", r.left + 18 * d, y, mono) }
        // Jump (hyperdrive, if it reaches) or set a course to fly there
        val inReach = s != here && dist <= range
        val bw = (r.width() - 40 * d) / 2
        jumpRect.set(r.left + 16 * d, r.bottom - 52 * d, r.left + 16 * d + bw, r.bottom - 16 * d)
        courseRect.set(jumpRect.right + 8 * d, jumpRect.top, r.right - 16 * d, jumpRect.bottom)
        val jumpOk = inReach && canJump
        button(c, jumpRect, when { s == here -> "HERE"; !inReach -> "OUT OF REACH"; !canJump -> "CAN'T JUMP"; else -> "JUMP" }, jumpOk, filled = jumpOk)
        val courseOk = s != here && dist <= MAX_COURSE
        button(c, courseRect, when { s == here -> "—"; s == course -> "CLEAR COURSE"; !courseOk -> "TOO FAR TO FLY"; else -> "SET COURSE" }, courseOk || s == course, filled = false, gold = true)
        if (!jumpOk && inReach && !canJump && whyNot.isNotEmpty()) {
            mono.alpha = 170; mono.textSize = 9 * d
            c.drawText(whyNot.uppercase(), r.left + 16 * d, jumpRect.top - 8 * d, mono)
        }
    }

    private fun kindColor(k: Kind) = when (k) {
        Kind.LUSH -> Color.rgb(110, 200, 110); Kind.OCEAN -> Color.rgb(80, 150, 230); Kind.DESERT -> Color.rgb(225, 190, 120)
        Kind.FROZEN -> Color.rgb(200, 230, 245); Kind.VOLCANIC -> Color.rgb(240, 100, 60); Kind.BARREN -> Color.rgb(150, 145, 140)
        Kind.EXOTIC -> Color.rgb(225, 120, 230); Kind.TOXIC -> Color.rgb(190, 225, 70)
    }

    /** A panel with two corners cut off, and a lit edge. */
    private fun cutPanel(c: Canvas, r: RectF, color: Int) {
        val k = 12 * d
        path.reset()
        path.moveTo(r.left + k, r.top); path.lineTo(r.right, r.top); path.lineTo(r.right, r.bottom - k)
        path.lineTo(r.right - k, r.bottom); path.lineTo(r.left, r.bottom); path.lineTo(r.left, r.top + k); path.close()
        fill.color = color; c.drawPath(path, fill)
        ring.color = CYAN; ring.alpha = 140; ring.strokeWidth = 1.2f * d
        c.drawPath(path, ring)
    }

    private fun button(c: Canvas, r: RectF, label: String, on: Boolean, filled: Boolean = false, gold: Boolean = false) {
        val col = if (gold) GOLD else CYAN
        val k = 7 * d
        path.reset()
        path.moveTo(r.left + k, r.top); path.lineTo(r.right, r.top); path.lineTo(r.right, r.bottom - k)
        path.lineTo(r.right - k, r.bottom); path.lineTo(r.left, r.bottom); path.lineTo(r.left, r.top + k); path.close()
        fill.color = if (filled) Color.argb(200, Color.red(col) / 3, Color.green(col) / 3 + 20, Color.blue(col) / 2 + 30) else Color.argb(150, 6, 14, 28)
        c.drawPath(path, fill)
        ring.color = col; ring.alpha = if (on) 230 else 90; ring.strokeWidth = 1.3f * d
        c.drawPath(path, ring)
        mono.textAlign = Paint.Align.CENTER; mono.textSize = 11 * d; mono.alpha = if (on) 255 else 120
        c.drawText(label, r.centerX(), r.centerY() + 4 * d, mono)
        mono.textAlign = Paint.Align.LEFT
    }

    private fun brackets(c: Canvas, x: Float, y: Float, r: Float) {
        val k = r * 0.45f
        for (sx in intArrayOf(-1, 1)) for (sy in intArrayOf(-1, 1)) {
            c.drawLine(x + sx * r, y + sy * r, x + sx * (r - k), y + sy * r, ring)
            c.drawLine(x + sx * r, y + sy * r, x + sx * r, y + sy * (r - k), ring)
        }
    }

    private fun diamond(c: Canvas, x: Float, y: Float, r: Float, p: Paint) {
        path.reset(); path.moveTo(x, y - r); path.lineTo(x + r, y); path.lineTo(x, y + r); path.lineTo(x - r, y); path.close()
        c.drawPath(path, p)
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
                    if (pinchDist > 0) scale = (scale * sp / pinchDist).coerceIn(0.05f, 40f)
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
        if (centreRect.contains(x, y)) { cx = Galaxy.x[here]; cz = Galaxy.z[here]; invalidate(); return }
        if (selected >= 0 && jumpRect.contains(x, y)) {
            if (selected != here && Galaxy.distance(here, selected) <= range && canJump) onJump(selected)
            return
        }
        if (selected >= 0 && courseRect.contains(x, y)) {
            val s = selected
            if (s == course) { course = -1; onCourse(-2); invalidate() }
            else if (s != here && Galaxy.distance(here, s) <= MAX_COURSE) { course = s; onCourse(s) }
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

    companion object {
        /** Farthest a course can be set to fly (light years). */
        const val MAX_COURSE = 200f
        private const val GLOW_N = 320
        private var glowBitmap: Bitmap? = null
        private var GLOW_EXTENT = 1f

        /** The galaxy's glow: every star blurred into a soft density, coloured blue in the arms to warm in the core. */
        @Synchronized private fun glow(): Bitmap {
            glowBitmap?.let { return it }
            var ext = 1f
            for (i in 0 until Galaxy.COUNT) ext = max(ext, max(kotlin.math.abs(Galaxy.x[i]), kotlin.math.abs(Galaxy.z[i])))
            ext *= 1.1f
            GLOW_EXTENT = ext
            val n = GLOW_N
            val grid = FloatArray(n * n)
            for (i in 0 until Galaxy.COUNT) {
                val gx = ((Galaxy.x[i] + ext) / (2 * ext) * n).toInt().coerceIn(0, n - 1)
                val gz = ((Galaxy.z[i] + ext) / (2 * ext) * n).toInt().coerceIn(0, n - 1)
                grid[gz * n + gx] += 1f
            }
            // Blur a few times (box blurs add up to a soft round one)
            val tmp = FloatArray(n * n)
            repeat(3) {
                for (y in 0 until n) for (x in 0 until n) {
                    var sum = 0f
                    for (k in -3..3) sum += grid[y * n + (x + k).coerceIn(0, n - 1)]
                    tmp[y * n + x] = sum / 7f
                }
                for (y in 0 until n) for (x in 0 until n) {
                    var sum = 0f
                    for (k in -3..3) sum += tmp[(y + k).coerceIn(0, n - 1) * n + x]
                    grid[y * n + x] = sum / 7f
                }
            }
            var top = 0f
            for (v in grid) top = max(top, v)
            val px = IntArray(n * n)
            for (k in px.indices) {
                val v = (ln(1f + grid[k] * 30f / top) / ln(31f)).coerceIn(0f, 1f)
                val x = (k % n) / (n - 1f) * 2 - 1; val z = (k / n) / (n - 1f) * 2 - 1
                val core = exp(-(x * x + z * z) * 18f)
                val r = 40 * v + 150 * v.pow(2.5f) + 120 * core * v
                val g = 50 * v + 110 * v.pow(2.5f) + 80 * core * v
                val b = 120 * v + 90 * v.pow(2f) + 30 * core * v
                val a = (sqrt(v) * 150).toInt().coerceIn(0, 255)
                px[k] = Color.argb(a, r.toInt().coerceIn(0, 255), g.toInt().coerceIn(0, 255), b.toInt().coerceIn(0, 255))
            }
            return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888).also { glowBitmap = it }
        }
    }
}
