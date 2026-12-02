package com.starwake.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import java.util.Arrays
import java.util.Locale
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Draws Starwake and runs it: space, the ship, every enemy and bullet, and the score along the top.
 * The game itself lives in [World]; this moves it on every frame and turns the finger into steering.
 */
@SuppressLint("ViewConstructor")
class GameView(context: Context, private val listener: Listener) : View(context), World.Events {

    interface Listener {
        fun onPauseRequested()
        fun onGameOver(w: World)
    }

    enum class Mode { TITLE, PLAYING, OVER }

    var mode = Mode.TITLE
        private set
    var world: World? = null
        private set
    var paused = false
        set(v) { field = v; kick() }
    /** True while the app is on screen (frames stop otherwise). */
    var running = false
        set(v) { field = v; kick() }
    var audio: Sound? = null
    /** Screen shake and flashes. */
    var effects = true

    private val d = resources.displayMetrics.density
    private var scale = 1f
    private var worldH = 720f
    private var topInset = 0f
    private var lastNs = 0L
    private var bgTime = 0f
    private var runTime = 0f
    private var tips = false
    private var overSent = false
    private var lastBuzz = 0L
    private var bombDeny = 0f
    private var shipTilt = 0f
    private var lastPx = 0f
    private val rnd = Random()

    private var dragId = -1
    private var lastX = 0f
    private var lastY = 0f

    // ------------------------------------------------------------------ colours, paints and shapes

    // 0 cyan, 1 orange, 2 magenta, 3 ice, 4 violet, 5 lime, 6 red, 7 mint, 8 gold
    private val pal = intArrayOf(
        0xFF4DE8FF.toInt(), 0xFFFF9A3D.toInt(), 0xFFFF3DBB.toInt(), 0xFFA9DCFF.toInt(), 0xFFB56BFF.toInt(),
        0xFF9CFF4D.toInt(), 0xFFFF4D5E.toInt(), 0xFF5CFFD0.toInt(), 0xFFFFD84D.toInt()
    )
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val glowPaint = Array(pal.size) { i ->
        Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = PorterDuffColorFilter(pal[i], PorterDuff.Mode.SRC_IN) }
    }
    private val glowBmp: Bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).also { b ->
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            32f, 32f, 32f, intArrayOf(-1, 0x80FFFFFF.toInt(), 0x26FFFFFF, 0),
            floatArrayOf(0f, 0.25f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        Canvas(b).drawCircle(32f, 32f, 32f, p)
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setShadowLayer(4f * d, 0f, 1f * d, 0x99000000.toInt())
    }
    private val rf = RectF()
    private val dst = Rect()

    private val shipPath = Path().apply {
        moveTo(0f, -1.25f); lineTo(0.32f, -0.2f); lineTo(1.0f, 0.55f); lineTo(0.95f, 0.8f); lineTo(0.3f, 0.55f)
        lineTo(0.22f, 0.85f); lineTo(-0.22f, 0.85f); lineTo(-0.3f, 0.55f); lineTo(-0.95f, 0.8f); lineTo(-1.0f, 0.55f)
        lineTo(-0.32f, -0.2f); close()
    }
    private val flame = Path()
    private val diamond = Path().apply { moveTo(0f, -1f); lineTo(0.8f, 0f); lineTo(0f, 1f); lineTo(-0.8f, 0f); close() }
    private val chevron = Path().apply { moveTo(1.1f, 0f); lineTo(-0.8f, 0.8f); lineTo(-0.35f, 0f); lineTo(-0.8f, -0.8f); close() }
    private val triDown = Path().apply { moveTo(0f, 1f); lineTo(0.87f, -0.5f); lineTo(-0.87f, -0.5f); close() }
    private val hexagon = poly(6, 1f, 0f)
    private val heptagon = poly(7, 1f, -PI.toFloat() / 2f)
    private val octagon = poly(8, 1f, PI.toFloat() / 8f)
    private val square = poly(4, 1f, PI.toFloat() / 4f)
    private val triUp = poly(3, 1f, -PI.toFloat() / 2f)
    private val star4 = Path().apply {
        for (i in 0 until 8) {
            val a = i * PI / 4.0
            val r = if (i % 2 == 0) 1.0 else 0.42
            val x = (cos(a) * r).toFloat()
            val y = (sin(a) * r).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
    private val hive = Path().apply {
        addPath(poly(6, 0.42f, 0f))
        for (i in 0 until 6) {
            val a = i * PI / 3.0 + PI / 6.0
            addPath(poly(6, 0.36f, 0f), (cos(a) * 0.8).toFloat(), (sin(a) * 0.8).toFloat())
        }
    }
    /** Space debris: four broken, angular shapes. */
    private val debris = Array(4) { v ->
        val r = Random(v * 13L + 5)
        val n = 6 + v
        Path().apply {
            for (i in 0 until n) {
                val a = i * 2.0 * PI / n + r.nextDouble() * 0.4
                val rad = 0.7 + r.nextDouble() * 0.35
                val x = (cos(a) * rad).toFloat()
                val y = (sin(a) * rad).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
    }

    private fun poly(n: Int, r: Float, rot: Float) = Path().apply {
        for (i in 0 until n) {
            val a = rot.toDouble() + i * 2.0 * PI / n
            val x = (cos(a) * r).toFloat()
            val y = (sin(a) * r).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    // Space
    private val starSpeed = floatArrayOf(10f, 26f, 58f)
    private val starCount = intArrayOf(70, 38, 16)
    private var stars = Array(3) { FloatArray(0) }
    private val starPaint = Array(3) { i ->
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = Color.WHITE
            alpha = intArrayOf(110, 170, 230)[i]
        }
    }
    private var background: Bitmap? = null
    private var vignette: Paint? = null

    // Reused every frame
    private val shotPts = FloatArray(320 * 4)
    private val sparkPts = Array(12) { FloatArray(900 * 4) }
    private val sparkN = IntArray(12)
    private val sparkCol = intArrayOf(0, 1, 8, 3)

    // Text that only changes now and then
    private var shownScore = -1L
    private var scoreStr = ""
    private var shownWave = -1
    private var waveStr = ""
    private var clearStr = ""
    private var shownShards = -1
    private var shardStr = ""
    private var shownMult = -1
    private var multStr = ""

    init {
        isFocusable = false
        contentDescription = "Starwake"
    }

    // ------------------------------------------------------------------ runs

    fun newRun(save: Save, showTips: Boolean) {
        val w = World(
            this, System.nanoTime(), save.level(Upgrade.FIRE), save.level(Upgrade.DAMAGE),
            save.level(Upgrade.HULL), save.level(Upgrade.MAGNET), save.level(Upgrade.BOMBS)
        )
        w.resize(worldH)
        w.start()
        world = w
        lastPx = w.px
        shipTilt = 0f
        runTime = 0f
        bombDeny = 0f
        tips = showTips
        overSent = false
        dragId = -1
        mode = Mode.PLAYING
        paused = false
    }

    fun toTitle() {
        world = null
        mode = Mode.TITLE
        dragId = -1
        paused = false
    }

    private fun kick() {
        lastNs = 0L
        invalidate()
    }

    // ------------------------------------------------------------------ sizes

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        topInset = if (Build.VERSION.SDK_INT >= 28) (insets.displayCutout?.safeInsetTop ?: 0).toFloat() else 0f
        return super.onApplyWindowInsets(insets)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        scale = w / World.W
        worldH = h / scale
        world?.resize(worldH)
        val r = Random(42)
        stars = Array(3) { i -> FloatArray(starCount[i] * 2) { k -> if (k % 2 == 0) r.nextFloat() * World.W else r.nextFloat() * worldH } }
        val sizes = floatArrayOf(1.1f, 1.7f, 2.6f)
        for (i in 0 until 3) starPaint[i].strokeWidth = sizes[i] * d / scale
        background = makeBackground(w, h)
        vignette = Paint().apply {
            shader = RadialGradient(
                w / 2f, h / 2f, max(w, h) * 0.72f, intArrayOf(0, 0, 0xB0FF1E3C.toInt()),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
            )
        }
        if (Build.VERSION.SDK_INT >= 29) {
            // (On phones with swipe navigation, steering near the bottom edges never turns into "back")
            val band = (200 * d).toInt()
            val edge = (24 * d).toInt()
            systemGestureExclusionRects = listOf(Rect(0, h - band, edge, h), Rect(w - edge, h - band, w, h))
        }
    }

    private fun makeBackground(w: Int, h: Int): Bitmap? = try {
        val bw = max(1, w / 4)
        val bh = max(1, h / 4)
        val b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(
            0f, 0f, 0f, bh.toFloat(),
            intArrayOf(0xFF050A1E.toInt(), 0xFF070618.toInt(), 0xFF0A0414.toInt()), null, Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, bw.toFloat(), bh.toFloat(), p)
        val r = Random(7)
        val cols = intArrayOf(0x5A6B3DFF, 0x4A2E7BFF, 0x40D63DB8, 0x3A3DFFD6, 0x405A3DFF)
        for (col in cols) {
            val cx = r.nextFloat() * bw
            val cy = r.nextFloat() * bh
            val rad = (0.35f + r.nextFloat() * 0.4f) * bw
            p.shader = RadialGradient(cx, cy, rad, col, col and 0x00FFFFFF, Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, rad, p)
        }
        b
    } catch (_: Throwable) {
        null
    }

    // ------------------------------------------------------------------ every frame

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        var dt = if (lastNs == 0L) 0f else (now - lastNs) / 1e9f
        lastNs = now
        if (dt > 0.05f) dt = 0.05f
        if (dt < 0f) dt = 0f
        val w = world
        if (!paused) {
            bgTime = (bgTime + dt * (if (mode == Mode.TITLE) 1.6f else 1f)) % 3600f
            if (w != null && mode != Mode.TITLE) step(w, dt)
            if (bombDeny > 0f) bombDeny -= dt
        }

        val bg = background
        if (bg != null) {
            dst.set(0, 0, width, height)
            c.drawBitmap(bg, null, dst, bmpPaint)
        } else {
            c.drawColor(0xFF050A1E.toInt())
        }

        c.save()
        c.scale(scale, scale)
        if (w != null && effects && w.shake > 0f && !paused) {
            val s = w.shake * 6f
            c.translate((rnd.nextFloat() - 0.5f) * 2f * s, (rnd.nextFloat() - 0.5f) * 2f * s)
        }
        drawStars(c)
        if (w == null || mode == Mode.TITLE) {
            drawShip(c, World.W / 2f, worldH * 0.36f + sin(bgTime * 2f) * 4f, 255, 0f)
        } else {
            drawWorld(c, w)
        }
        c.restore()

        if (w != null && mode != Mode.TITLE) {
            drawOverlays(c, w)
            if (mode == Mode.PLAYING) drawHud(c, w)
        }
        if (running && !paused) postInvalidateOnAnimation() else lastNs = 0L
    }

    private fun step(w: World, dt: Float) {
        if (dt <= 0f) return
        // Small steps, so fast shots never skip past an enemy between frames
        val n = ceil(dt * 120f).toInt().coerceIn(1, 6)
        val s = dt / n
        for (i in 0 until n) w.update(s)
        if (mode == Mode.PLAYING) runTime += dt
        val vx = (w.px - lastPx) / dt
        lastPx = w.px
        shipTilt += ((vx / 500f).coerceIn(-1f, 1f) - shipTilt) * min(1f, dt * 12f)
        if (w.over && !overSent && mode == Mode.PLAYING) {
            overSent = true
            mode = Mode.OVER
            post { listener.onGameOver(w) }
        }
    }

    private fun drawStars(c: Canvas) {
        for (i in 0 until 3) {
            val pts = stars[i]
            if (pts.isEmpty()) continue
            val off = (bgTime * starSpeed[i]) % worldH
            c.save()
            c.translate(0f, off)
            c.drawPoints(pts, starPaint[i])
            c.translate(0f, -worldH)
            c.drawPoints(pts, starPaint[i])
            c.restore()
        }
    }

    private fun glow(c: Canvas, x: Float, y: Float, r: Float, col: Int, alpha: Int) {
        val p = glowPaint[col]
        p.alpha = alpha.coerceIn(0, 255)
        rf.set(x - r, y - r, x + r, y + r)
        c.drawBitmap(glowBmp, null, rf, p)
    }

    /** One of the outline shapes, filled faintly and edged in [color] (white for a moment when hit). */
    private fun shape(c: Canvas, p: Path, x: Float, y: Float, r: Float, deg: Float, color: Int, fillAlpha: Int, white: Boolean) {
        c.save()
        c.translate(x, y)
        if (deg != 0f) c.rotate(deg)
        c.scale(r, r)
        fill.color = color
        fill.alpha = if (white) 150 else fillAlpha
        c.drawPath(p, fill)
        stroke.color = if (white) Color.WHITE else color
        stroke.strokeWidth = 2.2f / r
        c.drawPath(p, stroke)
        c.restore()
    }

    private fun deg(rad: Float) = rad * 57.29578f

    // ------------------------------------------------------------------ the game

    private fun drawWorld(c: Canvas, w: World) {
        drawBeams(c, w)
        drawPickups(c, w)
        for (e in w.enemies) if (e.alive) drawEnemy(c, w, e)
        drawShots(c, w)
        if (!w.dead) {
            if (w.laserT > 0f) drawLaser(c, w)
            drawShip(c, w.px, w.py, if (w.inv > 0f) 175 else 255, shipTilt)
            if (w.inv > 0f) {
                stroke.color = pal[0]
                stroke.alpha = (90 + 80 * (0.5f + 0.5f * sin(w.time * 8f))).toInt()
                stroke.strokeWidth = 1.6f
                c.drawCircle(w.px, w.py, 24f, stroke)
            }
            // The exact spot that can be hit
            fill.color = Color.WHITE
            c.drawCircle(w.px, w.py, 2.6f, fill)
        }
        drawBullets(c, w)
        drawSparks(c, w)
    }

    private fun drawShip(c: Canvas, x: Float, y: Float, alpha: Int, tilt: Float) {
        val fl = 0.8f + 0.2f * sin(bgTime * 37f) + 0.12f * rnd.nextFloat()
        glow(c, x, y + 4f, 34f, 0, 60 * alpha / 255)
        glow(c, x, y + 17f, 13f * fl, 1, 200 * alpha / 255)
        c.save()
        c.translate(x, y)
        c.scale(16f * (1f - 0.22f * abs(tilt)), 16f)
        flame.reset()
        flame.moveTo(-0.2f, 0.82f); flame.lineTo(0.2f, 0.82f); flame.lineTo(0f, 0.82f + 0.75f * fl); flame.close()
        fill.color = pal[1]; fill.alpha = 220 * alpha / 255
        c.drawPath(flame, fill)
        flame.reset()
        flame.moveTo(-0.1f, 0.82f); flame.lineTo(0.1f, 0.82f); flame.lineTo(0f, 0.82f + 0.4f * fl); flame.close()
        fill.color = Color.WHITE; fill.alpha = 230 * alpha / 255
        c.drawPath(flame, fill)
        fill.color = 0xFF14213A.toInt(); fill.alpha = alpha
        c.drawPath(shipPath, fill)
        stroke.color = pal[0]; stroke.alpha = alpha; stroke.strokeWidth = 0.12f
        c.drawPath(shipPath, stroke)
        line.color = pal[0]; line.alpha = 150 * alpha / 255; line.strokeWidth = 0.07f
        c.drawLine(0.36f, 0.05f, 0.82f, 0.58f, line)
        c.drawLine(-0.36f, 0.05f, -0.82f, 0.58f, line)
        fill.color = 0xFFBFF6FF.toInt(); fill.alpha = alpha
        rf.set(-0.13f, -0.62f, 0.13f, -0.12f)
        c.drawOval(rf, fill)
        c.restore()
    }

    private fun drawShots(c: Canvas, w: World) {
        val s = w.shots
        val n = min(s.n, shotPts.size / 4)
        if (n == 0) return
        var k = 0
        for (i in 0 until n) {
            shotPts[k++] = s.x[i]; shotPts[k++] = s.y[i]
            shotPts[k++] = s.x[i] - s.vx[i] * 0.012f; shotPts[k++] = s.y[i] - s.vy[i] * 0.012f
        }
        line.color = pal[0]; line.alpha = 80; line.strokeWidth = 7f
        c.drawLines(shotPts, 0, k, line)
        line.color = 0xFFE6FCFF.toInt(); line.strokeWidth = 2.6f
        c.drawLines(shotPts, 0, k, line)
    }

    private fun drawLaser(c: Canvas, w: World) {
        val f = min(1f, w.laserT / 0.4f)
        val wob = 1f + 0.18f * sin(w.time * 55f)
        val bottom = w.py - 16f
        fill.color = pal[0]; fill.alpha = (100 * f).toInt()
        c.drawRect(w.px - 11f * wob, 0f, w.px + 11f * wob, bottom, fill)
        fill.color = 0xFFE6FCFF.toInt(); fill.alpha = (235 * f).toInt()
        c.drawRect(w.px - 3.2f * wob, 0f, w.px + 3.2f * wob, bottom, fill)
        glow(c, w.px, bottom, 26f, 0, (220 * f).toInt())
    }

    private fun drawBullets(c: Canvas, w: World) {
        val b = w.bullets
        if (b.n == 0) return
        for (i in 0 until b.n) glow(c, b.x[i], b.y[i], b.r[i] * 3.4f, if (b.kind[i] == 0) 2 else 1, 170)
        for (i in 0 until b.n) {
            fill.color = pal[if (b.kind[i] == 0) 2 else 1]
            c.drawCircle(b.x[i], b.y[i], b.r[i], fill)
        }
        fill.color = Color.WHITE
        for (i in 0 until b.n) c.drawCircle(b.x[i], b.y[i], b.r[i] * 0.5f, fill)
    }

    private fun drawSparks(c: Canvas, w: World) {
        val s = w.sparks
        if (s.n == 0) return
        Arrays.fill(sparkN, 0)
        for (i in 0 until s.n) {
            val life = if (s.b[i] > 0f) s.a[i] / s.b[i] else 0f
            val bucket = s.kind[i].coerceIn(0, 3) * 3 + (if (life > 0.66f) 0 else if (life > 0.33f) 1 else 2)
            val arr = sparkPts[bucket]
            var k = sparkN[bucket]
            if (k + 4 > arr.size) continue
            arr[k++] = s.x[i]; arr[k++] = s.y[i]
            arr[k++] = s.x[i] - s.vx[i] * 0.035f; arr[k++] = s.y[i] - s.vy[i] * 0.035f
            sparkN[bucket] = k
        }
        line.strokeWidth = 2.4f
        for (bk in 0 until 12) {
            val k = sparkN[bk]
            if (k == 0) continue
            line.color = pal[sparkCol[bk / 3]]
            line.alpha = when (bk % 3) { 0 -> 255; 1 -> 170; else -> 85 }
            c.drawLines(sparkPts[bk], 0, k, line)
        }
    }

    private fun drawPickups(c: Canvas, w: World) {
        val p = w.pickups
        for (i in 0 until p.n) {
            val x = p.x[i]
            val y = p.y[i]
            val k = p.kind[i]
            if (k == World.P_SHARD) {
                glow(c, x, y, 10f, 7, 110)
                c.save()
                c.translate(x, y)
                c.rotate((p.b[i] * 200f + i * 41f) % 360f)
                c.scale(4.6f, 4.6f)
                fill.color = pal[7]
                c.drawPath(diamond, fill)
                c.restore()
            } else {
                val col = when (k) {
                    World.P_WEAPON -> 1
                    World.P_SHIELD -> 5
                    World.P_BOMB -> 6
                    World.P_LASER -> 0
                    else -> 4
                }
                val pulse = 0.85f + 0.15f * sin(w.time * 6f + i)
                glow(c, x, y, 30f * pulse, col, 170)
                fill.color = pal[col]; fill.alpha = 70
                c.drawCircle(x, y, 11f, fill)
                stroke.color = pal[col]; stroke.strokeWidth = 2f
                c.drawCircle(x, y, 11f, stroke)
                drawIcon(c, k, x, y)
            }
        }
    }

    /** The little picture on a power-up. */
    private fun drawIcon(c: Canvas, k: Int, x: Float, y: Float) {
        line.color = Color.WHITE
        line.strokeWidth = 2.2f
        c.save()
        c.translate(x, y)
        when (k) {
            World.P_WEAPON -> {
                c.drawLine(-4.5f, 0.5f, 0f, -4f, line); c.drawLine(0f, -4f, 4.5f, 0.5f, line)
                c.drawLine(-4.5f, 4.5f, 0f, 0f, line); c.drawLine(0f, 0f, 4.5f, 4.5f, line)
            }
            World.P_SHIELD -> {
                c.drawLine(-5f, 0f, 5f, 0f, line); c.drawLine(0f, -5f, 0f, 5f, line)
            }
            World.P_BOMB -> {
                fill.color = Color.WHITE
                c.drawCircle(0f, 1f, 4.2f, fill)
                c.drawLine(2.4f, -2.2f, 4.6f, -5f, line)
            }
            World.P_LASER -> {
                line.strokeWidth = 3.4f
                c.drawLine(0f, -6f, 0f, 6f, line)
            }
            else -> {
                rf.set(-4.5f, -4.5f, 4.5f, 4.5f)
                stroke.color = Color.WHITE; stroke.strokeWidth = 2.2f
                c.drawArc(rf, 0f, 180f, false, stroke)
                c.drawLine(-4.5f, 0f, -4.5f, -5f, line); c.drawLine(4.5f, 0f, 4.5f, -5f, line)
            }
        }
        c.restore()
    }

    private fun drawBeams(c: Canvas, w: World) {
        for (b in w.beams) {
            if (!b.on) continue
            val half = b.width / 2f
            if (b.warn > 0f) {
                // The warning: a gentle pulse where the laser will strike
                val p = 0.5f + 0.5f * sin(w.time * 14f)
                fill.color = pal[6]; fill.alpha = (22 + 30 * p).toInt()
                c.drawRect(b.x - half, 0f, b.x + half, w.H, fill)
                line.color = pal[6]; line.alpha = (110 + 110 * p).toInt(); line.strokeWidth = 1.6f
                c.drawLine(b.x - half, 0f, b.x - half, w.H, line)
                c.drawLine(b.x + half, 0f, b.x + half, w.H, line)
            } else {
                val f = min(1f, b.live / 0.15f)
                fill.color = pal[2]; fill.alpha = (150 * f).toInt()
                c.drawRect(b.x - half, 0f, b.x + half, w.H, fill)
                fill.color = Color.WHITE; fill.alpha = (230 * f).toInt()
                c.drawRect(b.x - half * 0.32f, 0f, b.x + half * 0.32f, w.H, fill)
            }
        }
    }

    private fun drawEnemy(c: Canvas, w: World, e: World.Enemy) {
        val hit = e.flash > 0f
        when (e.type) {
            World.DRONE -> {
                glow(c, e.x, e.y, e.r * 2.6f, 2, 120)
                shape(c, diamond, e.x, e.y, e.r, 0f, pal[2], 60, hit)
                fill.color = if (hit) Color.WHITE else pal[2]
                c.drawCircle(e.x, e.y, e.r * 0.28f, fill)
            }
            World.DARTER -> {
                if (e.stage == 1) {
                    // Lining up its dash: a fading line shows where it's about to go
                    val k = (e.t / 0.55f).coerceIn(0f, 1f)
                    line.color = pal[1]; line.alpha = (60 + 140 * k).toInt(); line.strokeWidth = 1.5f
                    c.drawLine(e.x, e.y, e.x + cos(e.angle) * 70f, e.y + sin(e.angle) * 70f, line)
                }
                glow(c, e.x, e.y, e.r * 2.6f, 1, if (e.stage == 1) 200 else 120)
                shape(c, chevron, e.x, e.y, e.r, if (e.stage == 0) 90f else deg(e.angle), pal[1], 70, hit)
            }
            World.GUNNER -> {
                glow(c, e.x, e.y, e.r * 2.4f, 6, 120)
                shape(c, hexagon, e.x, e.y, e.r, 0f, pal[6], 60, hit)
                val a = atan2(w.py - e.y, w.px - e.x)
                line.color = if (hit) Color.WHITE else pal[6]; line.strokeWidth = 4f
                c.drawLine(e.x, e.y, e.x + cos(a) * e.r * 1.15f, e.y + sin(a) * e.r * 1.15f, line)
                fill.color = if (hit) Color.WHITE else pal[6]
                c.drawCircle(e.x, e.y, e.r * 0.35f, fill)
            }
            World.SPINNER -> {
                glow(c, e.x, e.y, e.r * 2.6f, 4, 130)
                shape(c, star4, e.x, e.y, e.r, deg(e.angle), pal[4], 70, hit)
                stroke.color = pal[4]; stroke.alpha = 120; stroke.strokeWidth = 1.5f
                c.drawCircle(e.x, e.y, e.r * 1.15f, stroke)
            }
            World.SPLITTER -> {
                glow(c, e.x, e.y, e.r * 2.3f, 5, 110)
                shape(c, heptagon, e.x, e.y, e.r, deg(e.angle), pal[5], 50, hit)
                fill.color = if (hit) Color.WHITE else pal[5]
                for (k in 0 until 3) {
                    val a = e.angle * 1.7f + k * 2.0944f
                    c.drawCircle(e.x + cos(a) * e.r * 0.42f, e.y + sin(a) * e.r * 0.42f, e.r * 0.18f, fill)
                }
            }
            World.MINI -> {
                glow(c, e.x, e.y, e.r * 2.6f, 5, 110)
                shape(c, triDown, e.x, e.y, e.r, deg(e.angle), pal[5], 70, hit)
            }
            World.ROCK -> {
                glow(c, e.x, e.y, e.r * 2f, 3, 60)
                shape(c, debris[e.seed and 3], e.x, e.y, e.r, deg(e.angle), pal[3], 45, hit)
            }
            else -> drawBoss(c, w, e, hit)
        }
        if ((e.type == World.GUNNER || e.type == World.SPINNER || e.type == World.SPLITTER) && e.hp < e.maxHp) {
            val f = (e.hp / e.maxHp).coerceIn(0f, 1f)
            val y = e.y + e.r + 5f
            fill.color = 0x55FFFFFF
            c.drawRect(e.x - e.r, y, e.x + e.r, y + 2.5f, fill)
            fill.color = pal[5]
            c.drawRect(e.x - e.r, y, e.x - e.r + 2f * e.r * f, y + 2.5f, fill)
        }
    }

    private fun drawBoss(c: Canvas, w: World, e: World.Enemy, hit: Boolean) {
        val angry = e.hp < e.maxHp * 0.5f
        val pulse = 0.5f + 0.5f * sin(w.time * (if (angry) 9f else 4f))
        when (e.p3.toInt()) {
            0 -> { // The Warden
                glow(c, e.x, e.y, e.r * 2.4f, 6, (110 + 60 * pulse).toInt())
                shape(c, octagon, e.x, e.y, e.r, 0f, pal[6], 70, hit)
                shape(c, square, e.x, e.y, e.r * 0.55f, deg(e.angle * 1.5f), pal[1], 60, hit)
                fill.color = if (hit) Color.WHITE else pal[1]
                for (k in 0 until 8) {
                    val a = e.angle + k * 0.7854f
                    c.drawCircle(e.x + cos(a) * e.r * 1.3f, e.y + sin(a) * e.r * 1.3f, 3.2f, fill)
                }
                fill.color = Color.WHITE; fill.alpha = (150 + 100 * pulse).toInt()
                c.drawCircle(e.x, e.y, e.r * 0.16f, fill)
            }
            1 -> { // The Hive
                glow(c, e.x, e.y, e.r * 2.4f, 4, (110 + 60 * pulse).toInt())
                shape(c, hive, e.x, e.y, e.r, deg(e.angle * 0.4f), pal[4], 70, hit)
                stroke.color = pal[2]; stroke.alpha = 140; stroke.strokeWidth = 1.8f
                c.drawCircle(e.x, e.y, e.r * 1.15f, stroke)
                fill.color = pal[2]; fill.alpha = (160 + 90 * pulse).toInt()
                c.drawCircle(e.x, e.y, e.r * 0.14f, fill)
            }
            else -> { // The Prism
                glow(c, e.x, e.y, e.r * 2.4f, 8, (110 + 60 * pulse).toInt())
                shape(c, triUp, e.x, e.y, e.r * 1.1f, deg(e.angle), pal[8], 60, hit)
                shape(c, triUp, e.x, e.y, e.r * 0.55f, 180f - deg(e.angle) * 1.6f, pal[3], 80, hit)
                fill.color = Color.WHITE; fill.alpha = (150 + 100 * pulse).toInt()
                c.drawCircle(e.x, e.y, e.r * 0.13f, fill)
            }
        }
    }

    // ------------------------------------------------------------------ on top of the game (screen pixels)

    private fun drawOverlays(c: Canvas, w: World) {
        val vg = vignette
        if (vg != null) {
            // Red at the edges: after a hit, and slowly pulsing on the last point of hull
            var a = 0f
            if (effects && w.hurtT > 0f) a = w.hurtT / 0.35f
            if (!w.dead && w.hull == 1 && w.maxHull > 1) a = max(a, 0.35f + 0.3f * sin(w.time * 4f))
            if (a > 0f) {
                vg.alpha = (255 * a.coerceIn(0f, 1f)).toInt()
                c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), vg)
            }
        }
        if (effects && w.flash > 0f) {
            fill.color = Color.WHITE
            fill.alpha = (min(0.3f, w.flash * 0.3f) * 255).toInt()
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
        }
    }

    private fun drawHud(c: Canvas, w: World) {
        val top = topInset + 12f * d
        val left = 14f * d

        // Score and wave
        if (w.score != shownScore) {
            shownScore = w.score
            scoreStr = String.format(Locale.US, "%,d", w.score)
        }
        if (w.wave != shownWave) {
            shownWave = w.wave
            waveStr = "WAVE ${w.wave}"
            clearStr = "+${100 * w.wave}"
        }
        text.textAlign = Paint.Align.LEFT
        text.letterSpacing = 0.02f
        text.textSize = 24f * d; text.color = Color.WHITE
        c.drawText(scoreStr, left, top + 22f * d, text)
        text.letterSpacing = 0.18f
        text.textSize = 11f * d; text.color = 0xFF8FB8FF.toInt()
        c.drawText(waveStr, left, top + 40f * d, text)

        // Hull
        val hy = top + 50f * d
        for (i in 0 until w.maxHull) {
            val x0 = left + i * 15f * d
            rf.set(x0, hy, x0 + 11f * d, hy + 6f * d)
            if (i < w.hull) {
                fill.color = if (w.hull == 1) pal[6] else pal[0]
                c.drawRoundRect(rf, 2f * d, 2f * d, fill)
            } else {
                stroke.color = 0x66FFFFFF; stroke.strokeWidth = 1f * d
                c.drawRoundRect(rf, 2f * d, 2f * d, stroke)
            }
        }

        // Pause
        val pcx = width - 34f * d
        val pcy = top + 20f * d
        fill.color = 0x33FFFFFF
        c.drawCircle(pcx, pcy, 19f * d, fill)
        fill.color = Color.WHITE
        rf.set(pcx - 6f * d, pcy - 7f * d, pcx - 2f * d, pcy + 7f * d); c.drawRoundRect(rf, 1.5f * d, 1.5f * d, fill)
        rf.set(pcx + 2f * d, pcy - 7f * d, pcx + 6f * d, pcy + 7f * d); c.drawRoundRect(rf, 1.5f * d, 1.5f * d, fill)

        // Shards this run
        if (w.shardsRun != shownShards) {
            shownShards = w.shardsRun
            shardStr = w.shardsRun.toString()
        }
        text.textAlign = Paint.Align.RIGHT
        text.letterSpacing = 0.02f
        text.textSize = 15f * d; text.color = Color.WHITE
        val sx = pcx - 30f * d
        c.drawText(shardStr, sx, pcy + 5f * d, text)
        val iconX = sx - text.measureText(shardStr) - 9f * d
        c.save()
        c.translate(iconX, pcy)
        c.scale(5.5f * d, 5.5f * d)
        fill.color = pal[7]
        c.drawPath(diamond, fill)
        c.restore()

        // Multiplier
        val m = w.multiplier()
        if (m > 1) {
            if (m != shownMult) {
                shownMult = m
                multStr = "×$m"
            }
            text.textAlign = Paint.Align.CENTER
            text.textSize = 20f * d; text.color = pal[8]
            c.drawText(multStr, width / 2f, top + 20f * d, text)
            val bw = 50f * d * (w.comboT / 1.5f).coerceIn(0f, 1f)
            fill.color = pal[8]
            c.drawRect(width / 2f - bw / 2f, top + 27f * d, width / 2f + bw / 2f, top + 30f * d, fill)
        }

        // Boss health
        val boss = w.boss
        if (boss != null && boss.alive) {
            val kind = w.bossKind.coerceIn(0, 2)
            val col = pal[intArrayOf(6, 4, 8)[kind]]
            val by = top + 68f * d
            text.textAlign = Paint.Align.CENTER
            text.letterSpacing = 0.25f
            text.textSize = 11f * d; text.color = col
            c.drawText(World.BOSS_NAMES[kind], width / 2f, by, text)
            val x0 = width * 0.14f
            val x1 = width * 0.86f
            val f = (boss.hp / boss.maxHp).coerceIn(0f, 1f)
            fill.color = 0x33FFFFFF
            c.drawRect(x0, by + 6f * d, x1, by + 11f * d, fill)
            fill.color = col
            c.drawRect(x0, by + 6f * d, x0 + (x1 - x0) * f, by + 11f * d, fill)
        }

        drawBanners(c, w)
        drawBombButton(c, w)
        drawStatus(c, w)
        if (tips && runTime < 12f) drawTip(c)
    }

    private fun drawBanners(c: Canvas, w: World) {
        val cy = height * 0.36f
        text.textAlign = Paint.Align.CENTER
        if (w.bannerT > 0f && w.boss != null) {
            val t = 2.6f - w.bannerT
            val a = (min(1f, t / 0.25f) * min(1f, w.bannerT / 0.5f)).coerceIn(0f, 1f)
            text.letterSpacing = 0.5f
            text.textSize = 13f * d; text.color = pal[6]; text.alpha = (255 * a).toInt()
            c.drawText("WARNING", width / 2f, cy - 30f * d, text)
            text.letterSpacing = 0.18f
            text.textSize = 30f * d; text.color = Color.WHITE; text.alpha = (255 * a).toInt()
            c.drawText(World.BOSS_NAMES[w.bossKind.coerceIn(0, 2)], width / 2f, cy + 4f * d, text)
        } else if (w.waveBanner > 0f) {
            val t = 2.2f - w.waveBanner
            val a = (min(1f, t / 0.25f) * min(1f, w.waveBanner / 0.5f)).coerceIn(0f, 1f)
            text.letterSpacing = 0.3f
            text.textSize = 32f * d; text.color = Color.WHITE; text.alpha = (255 * a).toInt()
            c.drawText(waveStr, width / 2f, cy, text)
            if (w.wave % 5 == 0) {
                text.letterSpacing = 0.4f
                text.textSize = 12f * d; text.color = pal[6]; text.alpha = (255 * a).toInt()
                c.drawText("BOSS INCOMING", width / 2f, cy + 24f * d, text)
            }
        } else if (w.clearT > 0f) {
            val a = (min(1f, (1.3f - w.clearT) / 0.2f) * min(1f, w.clearT / 0.3f)).coerceIn(0f, 1f)
            text.letterSpacing = 0.3f
            text.textSize = 22f * d; text.color = pal[7]; text.alpha = (255 * a).toInt()
            c.drawText("WAVE CLEAR", width / 2f, cy, text)
            text.letterSpacing = 0.1f
            text.textSize = 14f * d; text.color = Color.WHITE; text.alpha = (220 * a).toInt()
            c.drawText(clearStr, width / 2f, cy + 22f * d, text)
        }
        text.alpha = 255
    }

    private fun drawBombButton(c: Canvas, w: World) {
        val shake = if (bombDeny > 0f) sin(bombDeny * 60f) * 5f * d else 0f
        val bx = width - 52f * d + shake
        val by = height - 52f * d
        val has = w.bombs > 0 && !w.dead
        fill.color = if (has) 0x40FF4D5E else 0x1AFFFFFF
        c.drawCircle(bx, by, 30f * d, fill)
        stroke.color = if (has) pal[6] else 0x55FFFFFF; stroke.strokeWidth = 2f * d
        c.drawCircle(bx, by, 30f * d, stroke)
        val ic = if (has) Color.WHITE else 0x77FFFFFF
        fill.color = ic
        c.drawCircle(bx - 1f * d, by + 2f * d, 9f * d, fill)
        line.color = ic; line.strokeWidth = 2.4f * d
        c.drawLine(bx + 5f * d, by - 5f * d, bx + 9f * d, by - 10f * d, line)
        // How many
        fill.color = if (has) pal[6] else 0xFF3A3F4C.toInt()
        c.drawCircle(bx + 21f * d, by - 21f * d, 10f * d, fill)
        text.textAlign = Paint.Align.CENTER
        text.letterSpacing = 0f
        text.textSize = 12f * d; text.color = Color.WHITE
        c.drawText(BOMB_COUNTS[w.bombs.coerceIn(0, 9)], bx + 21f * d, by - 17f * d, text)
    }

    /** Bottom left: the weapon's level, and how long the laser and magnet have left. */
    private fun drawStatus(c: Canvas, w: World) {
        val left = 14f * d
        var y = height - 24f * d
        for (i in 0 until 5) {
            val x0 = left + i * 13f * d
            rf.set(x0, y - 9f * d, x0 + 9f * d, y)
            if (i < w.weapon) {
                fill.color = pal[1]
                c.drawRoundRect(rf, 2f * d, 2f * d, fill)
            } else {
                stroke.color = 0x55FFFFFF; stroke.strokeWidth = 1f * d
                c.drawRoundRect(rf, 2f * d, 2f * d, stroke)
            }
        }
        text.textAlign = Paint.Align.LEFT
        text.letterSpacing = 0.2f
        text.textSize = 9.5f * d
        text.color = 0xFFB9C6E4.toInt()
        c.drawText("GUNS", left + 68f * d, y - 1f * d, text)
        if (w.laserT > 0f) {
            y -= 20f * d
            timer(c, left, y, "LASER", w.laserT / 6f, pal[0])
        }
        if (w.magnetT > 0f) {
            y -= 20f * d
            timer(c, left, y, "MAGNET", w.magnetT / 10f, pal[4])
        }
    }

    private fun timer(c: Canvas, x: Float, y: Float, label: String, f: Float, col: Int) {
        fill.color = 0x33FFFFFF
        c.drawRect(x, y - 5f * d, x + 60f * d, y - 2f * d, fill)
        fill.color = col
        c.drawRect(x, y - 5f * d, x + 60f * d * f.coerceIn(0f, 1f), y - 2f * d, fill)
        text.color = col
        c.drawText(label, x + 68f * d, y - 1f * d, text)
    }

    private fun drawTip(c: Canvas) {
        val first = runTime < 6f
        val t = if (first) runTime else runTime - 6f
        val a = (min(1f, t / 0.4f) * min(1f, (6f - t) / 0.6f)).coerceIn(0f, 1f)
        val y = height * 0.6f
        text.textAlign = Paint.Align.CENTER
        text.letterSpacing = 0.04f
        text.textSize = 17f * d; text.color = Color.WHITE; text.alpha = (230 * a).toInt()
        c.drawText(if (first) "Drag anywhere to fly" else "Tap the bomb to clear", width / 2f, y, text)
        text.textSize = 13f * d; text.color = 0xFFB9C6E4.toInt(); text.alpha = (210 * a).toInt()
        c.drawText(if (first) "Your ship fires on its own" else "every enemy bullet at once", width / 2f, y + 22f * d, text)
        text.alpha = 255
    }

    // ------------------------------------------------------------------ touch

    private fun inPause(x: Float, y: Float): Boolean {
        val cx = width - 34f * d
        val cy = topInset + 32f * d
        val r = 30f * d
        return (x - cx) * (x - cx) + (y - cy) * (y - cy) < r * r
    }

    private fun inBomb(x: Float, y: Float): Boolean {
        val cx = width - 52f * d
        val cy = height - 52f * d
        val r = 42f * d
        return (x - cx) * (x - cx) + (y - cy) * (y - cy) < r * r
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val w = world
        if (w == null || mode != Mode.PLAYING || paused) {
            dragId = -1
            return mode == Mode.PLAYING
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                val x = e.getX(i)
                val y = e.getY(i)
                when {
                    inPause(x, y) -> {
                        dragId = -1
                        listener.onPauseRequested()
                    }
                    inBomb(x, y) -> {
                        if (!w.bomb()) {
                            bombDeny = 0.35f
                            if (!w.dead) haptic(World.H_TICK)
                        }
                    }
                    dragId == -1 -> {
                        dragId = e.getPointerId(i)
                        lastX = x
                        lastY = y
                    }
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragId != -1) {
                    val i = e.findPointerIndex(dragId)
                    if (i >= 0) {
                        val x = e.getX(i)
                        val y = e.getY(i)
                        w.steer(w.tx + (x - lastX) / scale * SENSITIVITY, w.ty + (y - lastY) / scale * SENSITIVITY)
                        lastX = x
                        lastY = y
                    }
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val up = e.actionIndex
                if (e.getPointerId(up) == dragId) {
                    // Another finger that's still down takes over the steering
                    dragId = -1
                    for (k in 0 until e.pointerCount) {
                        if (k == up) continue
                        val x = e.getX(k)
                        val y = e.getY(k)
                        if (inBomb(x, y) || inPause(x, y)) continue
                        dragId = e.getPointerId(k)
                        lastX = x
                        lastY = y
                        break
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragId = -1
        }
        return true
    }

    // ------------------------------------------------------------------ sound and vibration from the game

    override fun sound(id: Int, volume: Float, rate: Float) {
        if (mode != Mode.PLAYING) return
        audio?.play(id, volume, rate)
    }

    override fun haptic(kind: Int) {
        if (mode != Mode.PLAYING) return
        val now = SystemClock.uptimeMillis()
        if (kind <= World.H_POWER && now - lastBuzz < 120) return
        lastBuzz = now
        val k = Haptics.Kind.values().getOrNull(kind) ?: return
        Haptics.play(context, k)
    }

    private companion object {
        const val SENSITIVITY = 1.1f
        val BOMB_COUNTS = Array(10) { it.toString() }
    }
}
