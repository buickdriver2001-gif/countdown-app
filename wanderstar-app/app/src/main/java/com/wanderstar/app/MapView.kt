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
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The galaxy from above: its glowing arms and core behind every one of its star systems, the one you're in,
 * how far the hyperdrive reaches, where you've been, where missions and your course lead. The left stick
 * moves through the chart, the right stick turns it, and the middle stick zooms. Tap a star to see its worlds.
 */
@SuppressLint("ViewConstructor")
class MapView(context: Context, private val onJump: (Int) -> Unit, private val onClose: () -> Unit, private val onCourse: (Int) -> Unit, private val onTrack: (Int, Int) -> Unit, private val onSeek: (Int) -> Unit) : View(context) {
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
    /** The planet (or station, giant, hole) the ship is tracking in this system; -1 none. */
    var nav = -1
    /** A planet to track on arrival, when the course is another system. */
    var aimSystem = -1
    var aimNav = -1
    /** Where the ship and the trade station are, in the system you're in (metres). */
    var shipX = 0.0; var shipY = 0.0; var shipZ = 0.0
    var stationX = 0.0; var stationY = 0.0; var stationZ = 0.0
    var stationName = ""
    /** The universe view: the galaxy you're in, those you've been to, a course to another (-1: none). */
    var universe = false
    var galaxy = 0
    var galaxiesSeen: Set<Int> = setOf(0)
    var galaxyCourse = -1
    /** The mystery scan's system, in this galaxy (-1 none). */
    var mysterySys = -1
    /** Seconds of cruising for a number of light years (the game's own sum). */
    var cruiseSeconds: (Double) -> Double = { 10.0 }
    /** How much of a tank cruising so many light years burns. */
    var cruiseFuel: (Double) -> Double = { 0.0 }
    private var selected = -1
    /** True once a star was tapped this time the map was open (a course alone does not pick one). */
    private var picked = false
    private var gSelected = -1
    private var systemMap = false
    private var planetSel = -1
    private var ux = 0f; private var uz = 0f; private var uScale = 0f
    // View: galaxy point at the screen's middle, and pixels per light year
    private var cx = 0f; private var cz = 0f; private var scale = 1f
    // Solar system chart: point at the middle (metres) and pixels per metre
    private var sysX = 0.0; private var sysZ = 0.0; private var sysScale = 0f; private var sysFit = 0.0002f
    /** Orbit cameras: drag turns, pinch moves closer. Distances are light years (galaxy), millions of light years (universe) and metres (system). */
    private var gyaw = 0.4; private var gpitch = 0.72; private var gdist = 0.0
    private var uyaw = 0.35; private var upitch = 0.62; private var udist = 0.0
    private var sysYaw = 0.55; private var sysPitch = 0.95; private var sysDist = 0.0; private var sysMax = 1.0e6
    /** Where the camera has been slid to, in the chart's own units, from the place CENTRE returns to. */
    private var gpx = 0.0; private var gpy = 0.0; private var gpz = 0.0
    private var upx = 0.0; private var upy = 0.0; private var upz = 0.0
    private var spx = 0.0; private var spy = 0.0; private var spz = 0.0
    private val gcam = MapCam.View()
    private val gp = MapCam.P()
    /** The galaxy or universe chart without other pilots, so their marks can move every frame. */
    private var chart: Bitmap? = null
    private var bakedKey = ""
    private val gsx = FloatArray(18000)
    private val gsy = FloatArray(18000)
    private val gz = FloatArray(18000)
    private val gok = BooleanArray(18000)
    /** Stars close enough to draw as a lit sphere this frame (the rest stay points). */
    private val starCand = ArrayList<Int>(256)

    private val pts = Array(6) { FloatArray(0) }
    private val starPaint = Array(6) { Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND } }
    private val starRGB = intArrayOf(Color.rgb(255, 232, 190), Color.rgb(255, 190, 120), Color.rgb(255, 140, 100),
        Color.rgb(240, 245, 255), Color.rgb(170, 200, 255), Color.rgb(160, 255, 185))
    private val CYAN = Color.rgb(110, 228, 255)
    private val GOLD = Color.rgb(255, 205, 110)
    private val TEAL = Color.rgb(80, 230, 200)
    /** The Rift's colour (violet). */
    private val RIFT = Color.rgb(196, 140, 255)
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
    private val modeRect = RectF()
    private val leviRect = RectF()
    private val m = Matrix()

    /** On-screen sticks: move, turn, zoom. Held until the finger lifts. */
    private var moveCx = 0f; private var moveCy = 0f
    private var lookCx = 0f; private var lookCy = 0f
    private var zoomCx = 0f; private var zoomCy = 0f
    private var stickReach = 50f
    private var moveKx = 0f; private var moveKy = 0f
    private var lookKx = 0f; private var lookKy = 0f
    private var zoomKy = 0f
    private var moveId = -1; private var lookId = -1; private var zoomId = -1
    private var dragId = -1
    private var stickClock = 0L

    private var ptsFor = -1

    init {
        for (k in 0 until 6) starPaint[k].color = starRGB[k]
        setBackgroundColor(Color.rgb(2, 4, 10))
    }

    /** Room for every star of each colour in the galaxy you're in. */
    private fun sizePoints() {
        if (ptsFor == Galaxy.key) return
        ptsFor = Galaxy.key
        for (k in 0 until 6) pts[k] = FloatArray((0 until Galaxy.COUNT).count { Galaxy.starKind(it) == k } * 2 + 2)
    }

    /** Opens on the system you're in. The galaxy view stays centred on you, zoomed to the hyperdrive's reach. */
    fun open(at: Int, seen: Set<Int>, jumpOk: Boolean, reason: String) {
        // (Only indices of this galaxy's stars, in case it changed a moment ago)
        val n = Galaxy.COUNT
        here = at.coerceIn(0, n - 1); visited = seen.filter { it in 0 until n }.toSet(); goals = goals.filter { it in 0 until n }.toSet()
        if (course >= n) course = -1
        canJump = jumpOk; whyNot = reason; selected = -1; picked = false
        galaxy = galaxy.coerceIn(0, Universe.COUNT - 1)
        // Open on this system: you're already in it. Galaxy and universe are a tap away.
        universe = false; systemMap = true; planetSel = -1; sysScale = 0f; sysDist = 0.0
        gSelected = if (galaxyCourse in 0 until Universe.COUNT) galaxyCourse else -1
        ux = Universe.x[galaxy]; uz = Universe.z[galaxy]; uScale = 0f; udist = 0.0
        cx = Galaxy.x[here]; cz = Galaxy.z[here]
        scale = if (height > 0) height * 0.3f / range else 2f
        gyaw = 0.4; gpitch = 0.72; gdist = range * 2.8
        gpx = 0.0; gpy = 0.0; gpz = 0.0
        upx = 0.0; upy = 0.0; upz = 0.0
        spx = 0.0; spy = 0.0; spz = 0.0
        sysYaw = 0.5; sysPitch = 0.95
        invalidate()
    }

    private fun sx(i: Int) = if (i in gsx.indices && gok[i]) gsx[i] else -9999f
    private fun sy(i: Int) = if (i in gsy.indices && gok[i]) gsy[i] else -9999f

    /** The galaxy chart looks at your star, plus wherever two fingers have slid the view. */
    private fun aimGalaxy() {
        gcam.yaw = gyaw; gcam.pitch = gpitch; gcam.dist = gdist
        gcam.fx = Galaxy.x[here].toDouble() + gpx
        gcam.fy = Galaxy.y[here].toDouble() + gpy
        gcam.fz = Galaxy.z[here].toDouble() + gpz
    }

    /** The universe chart looks at your galaxy, plus wherever two fingers have slid the view. */
    private fun aimUniverse() {
        val home = galaxy.coerceIn(0, Universe.COUNT - 1)
        gcam.yaw = uyaw; gcam.pitch = upitch; gcam.dist = udist
        gcam.fx = Universe.x[home].toDouble() + upx
        gcam.fy = Universe.y[home].toDouble() + upy
        gcam.fz = Universe.z[home].toDouble() + upz
    }

    /** Puts every star of this galaxy on the screen for this frame. A star's size is its own, in perspective. */
    private fun projectGalaxy(w: Float, h: Float) {
        if (gdist < 1.0) gdist = range * 2.8
        aimGalaxy()
        val focal = min(w, h) * 0.92f
        scale = focal / gdist.toFloat()
        val n = min(Galaxy.COUNT, gok.size)
        for (i in 0 until n) {
            MapCam.project(gcam, Galaxy.x[i].toDouble(), Galaxy.y[i].toDouble(), Galaxy.z[i].toDouble(), focal, w, h, gp)
            gok[i] = gp.ok && gp.x > -30 && gp.y > -30 && gp.x < w + 30 && gp.y < h + 30
            if (gok[i]) { gsx[i] = gp.x; gsy[i] = gp.y; gz[i] = gp.z }
        }
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w < 2f || h < 2f) return
        driveSticks()
        val liveRoom = Room.linked || Room.code.isNotEmpty()
        // The system chart is small enough to paint every frame. Alone, the big charts paint straight to the screen.
        if (systemMap || !liveRoom) {
            drawChart(c, w, h)
            when {
                systemMap -> drawSystemPilots(c, w, h, chartIndex())
                universe -> drawUniversePilots(c, w, h)
                else -> drawGalaxyPilots(c, w, h)
            }
            drawControls(c, w, h)
            if (liveRoom || sticksHeld()) live()
            return
        }
        val key = chartKey()
        val bm = ensureChart(width, height)
        if (key != bakedKey) {
            bm.eraseColor(Color.rgb(2, 4, 10))
            drawChart(Canvas(bm), w, h)
            bakedKey = key
        }
        c.drawBitmap(bm, 0f, 0f, null)
        if (universe) {
            drawUniversePilots(c, w, h)
            if (gSelected >= 0) universeCard(c, w, h)
        } else {
            drawGalaxyPilots(c, w, h)
            if (selected >= 0) card(c, w, h)
        }
        drawControls(c, w, h)
        live()
    }

    /** Space, stars and cards. Not the other pilots: those are drawn on top so they can move on their own. */
    private fun drawChart(c: Canvas, w: Float, h: Float) {
        // Space dust behind everything, drifting a little as you look round
        dust(Galaxy.key, this)?.let { b ->
            m.reset()
            val k = max(w / b.width, h / b.height) * 1.25f
            m.postScale(k, k)
            val mx = (b.width * k - w) / 2; val my = (b.height * k - h) / 2
            val px = if (universe) ux / 70f else cx / max(GLOW_EXTENT, 1f)
            val pz = if (universe) uz / 70f else cz / max(GLOW_EXTENT, 1f)
            m.postTranslate(-mx - px.coerceIn(-1f, 1f) * mx * 0.8f, -my - pz.coerceIn(-1f, 1f) * my * 0.8f)
            glowPaint.alpha = if (universe) 230 else 170
            c.drawBitmap(b, m, glowPaint)
        }
        if (universe) { drawUniverse(c, w, h); return }
        if (systemMap) { drawSystemMap(c, w, h); return }
        sizePoints()
        projectGalaxy(w, h)
        var step = 10f
        while (step * scale < 70 * d) step *= if (step.toString().startsWith("1")) 5f else 2f
        val dot = (1.6f * d).coerceAtLeast(1.2f)
        val focal = min(w, h) * 0.92f
        val counts = IntArray(6)
        starCand.clear()
        for (i in 0 until Galaxy.COUNT) {
            if (i >= gok.size || !gok[i]) continue
            val k = Galaxy.starKind(i)
            if (k >= 6) continue
            val depth = gz[i].coerceAtLeast(1f)
            val rad = starSpan(k) * focal / depth
            if (rad < 1.8f * d) {
                pts[k][counts[k] * 2] = gsx[i]; pts[k][counts[k] * 2 + 1] = gsy[i]; counts[k]++
            } else starCand.add(i)
        }
        // Keep the nearest spheres. Farther ones that still read as large fall back to points.
        if (starCand.size > 120) {
            starCand.sortWith(compareBy { gz[it] })
            while (starCand.size > 120) {
                val i = starCand.removeAt(starCand.lastIndex)
                val k = Galaxy.starKind(i)
                if (k in 0..5) { pts[k][counts[k] * 2] = gsx[i]; pts[k][counts[k] * 2 + 1] = gsy[i]; counts[k]++ }
            }
        }
        for (k in 0 until 6) {
            starPaint[k].strokeWidth = (2.2f * d)
            starPaint[k].alpha = 230
            if (counts[k] > 0) c.drawPoints(pts[k], 0, counts[k] * 2, starPaint[k])
        }
        if (starCand.size > 1) starCand.sortWith(compareByDescending { gz[it] })
        for (i in starCand) {
            val k = Galaxy.starKind(i)
            val col = Galaxy.starColor(i)
            val rgb = Color.rgb((col[0] * 255).toInt().coerceIn(0, 255), (col[1] * 255).toInt().coerceIn(0, 255), (col[2] * 255).toInt().coerceIn(0, 255))
            val rad = (starSpan(k) * focal / gz[i].coerceAtLeast(1f)).coerceIn(1.8f * d, 26f * d)
            fill.shader = null
            fill.color = Color.argb(48, Color.red(rgb), Color.green(rgb), Color.blue(rgb))
            c.drawCircle(gsx[i], gsy[i], rad * 2.3f, fill)
            starSphere(c, gsx[i], gsy[i], rad, rgb)
        }
        if (scale > 1.2f) {
            var shownN = 0
            mono.textSize = 9.5f * d; mono.alpha = 150; mono.color = Color.rgb(205, 240, 255)
            for (i in Galaxy.inReach(here, (w / scale * 0.6f).coerceAtMost(400f)).take(60)) {
                if (i >= gok.size || !gok[i] || i == here) continue
                val x = gsx[i]; val y = gsy[i]
                if (x < 0 || y < 66 * d || x > w || y > h - 36 * d) continue
                c.drawText(Galaxy.name(i).uppercase(), x + dot + 4 * d, y + 3 * d, mono)
                if (++shownN > 40) break
            }
        }
        if (Galaxy.CORE < gok.size && gok[Galaxy.CORE]) {
            val rift = Galaxy.isRift
            val bx = gsx[Galaxy.CORE]; val by = gsy[Galaxy.CORE]
            fill.shader = null
            fill.color = if (rift) Color.argb(160, 170, 90, 255) else Color.argb(150, 255, 150, 60); c.drawCircle(bx, by, 11 * d, fill)
            fill.color = Color.BLACK; c.drawCircle(bx, by, 7 * d, fill)
            ring.color = if (rift) RIFT else Color.rgb(255, 190, 120); ring.alpha = 230; ring.strokeWidth = 1.4f * d
            c.drawOval(RectF(bx - 17 * d, by - 5 * d, bx + 17 * d, by + 5 * d), ring)
            mono.textSize = 9.5f * d; mono.alpha = 220; mono.color = if (rift) RIFT else Color.rgb(255, 200, 140)
            c.drawText(if (rift) "THE RIFT" else "BLACK HOLE", bx + 20 * d, by + 4 * d, mono)
            if (rift) { mono.alpha = 170; mono.textSize = 8.5f * d; c.drawText("TO ${Universe.title(Universe.current + 1).uppercase()}", bx + 20 * d, by + 15 * d, mono) }
            mono.color = Color.rgb(205, 240, 255)
        }
        val hx = sx(here); val hy = sy(here)
        dashed.color = CYAN; dashed.alpha = 140; dashed.strokeWidth = 1.2f * d
        path.reset()
        var pen = false
        for (i in 0..64) {
            val a = i / 64.0 * 6.283185307
            MapCam.project(gcam, gcam.fx + kotlin.math.cos(a) * range, gcam.fy, gcam.fz + kotlin.math.sin(a) * range, min(w, h) * 0.92f, w, h, gp)
            if (!gp.ok) { pen = false; continue }
            if (!pen) path.moveTo(gp.x, gp.y) else path.lineTo(gp.x, gp.y)
            pen = true
        }
        c.drawPath(path, dashed)
        mono.textSize = 9.5f * d; mono.alpha = 190; mono.color = CYAN
        c.drawText("HYPERDRIVE ${range.toInt()} LY", hx + 6 * d, hy - 18 * d, mono)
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
        if (mysterySys in 0 until Galaxy.COUNT && gok[mysterySys]) {
            ring.color = Color.rgb(120, 255, 210); ring.alpha = 230; ring.strokeWidth = 1.6f * d
            c.drawCircle(sx(mysterySys), sy(mysterySys), dot + 8 * d, ring)
            mono.alpha = 220; mono.textSize = 8.5f * d; mono.color = Color.rgb(170, 255, 220)
            c.drawText("FAR LEVIATHAN", sx(mysterySys) + dot + 6 * d, sy(mysterySys) - 8 * d, mono)
            mono.color = Color.rgb(205, 240, 255)
        }
        for (s in Leviathans.systems()) {
            if (s >= gok.size || !gok[s] || s == mysterySys) continue
            ring.color = TEAL; ring.alpha = 220; ring.strokeWidth = 1.4f * d
            diamond(c, gsx[s], gsy[s], dot + 6 * d, ring)
            if (s == here || s == selected || Galaxy.distance(here, s) < 30f || gdist < 55.0) {
                mono.alpha = 210; mono.textSize = 8f * d; mono.color = TEAL
                c.drawText("LEVIATHAN", gsx[s] + dot + 8 * d, gsy[s] + 12 * d, mono)
            }
        }
        mono.color = Color.rgb(205, 240, 255)
        // The chosen star, and the way to it
        if (selected >= 0 && selected != here && selected != course) {
            dashed.color = CYAN; dashed.alpha = 200
            c.drawLine(hx, hy, sx(selected), sy(selected), dashed)
            val mx = (hx + sx(selected)) / 2; val my = (hy + sy(selected)) / 2
            mono.alpha = 230; mono.textSize = 10 * d
            c.drawText("${Galaxy.distance(here, selected).toInt()} LY", mx + 6 * d, my - 6 * d, mono)
        }
        if (selected >= 0) { ring.color = CYAN; ring.alpha = 255; ring.strokeWidth = 1.8f * d; brackets(c, sx(selected), sy(selected), dot + 9 * d) }
        // You: this system's name stays on the star, zoomed in or out
        ring.color = Color.WHITE; ring.alpha = 255; ring.strokeWidth = 2f * d
        c.drawCircle(hx, hy, dot + 6 * d, ring)
        mono.alpha = 230; mono.textSize = 10 * d; mono.color = Color.rgb(205, 240, 255)
        c.drawText(Galaxy.name(here).uppercase(), hx + dot + 11 * d, hy - 1 * d, mono)
        mono.alpha = 170; mono.textSize = 8.5f * d
        c.drawText("YOU ARE HERE", hx + dot + 11 * d, hy + 11 * d, mono)
        ring.strokeWidth = 1.4f * d

        // Heading, legend, scale
        MapUi.bar(c, d, w, 1, Galaxy.galaxyName.uppercase(),
            "YOU: ${Galaxy.name(here).uppercase()}  ·  ${"%,d".format(Galaxy.COUNT - 1)} STARS  ·  ${visited.size} VISITED")
        closeRect.set(MapUi.closeR); centreRect.set(MapUi.centreR); modeRect.set(MapUi.modeR)
        var lx = 18 * d
        val ly = h - 176 * d
        for (k in 0 until 6) {
            fill.color = starRGB[k]; c.drawCircle(lx + 4 * d, ly - 4 * d, 3.5f * d, fill)
            mono.alpha = 170; mono.textSize = 9 * d
            val name = Galaxy.STAR_NAMES[k].uppercase()
            c.drawText(name, lx + 11 * d, ly, mono)
            lx += mono.measureText(name) + 24 * d
        }
        // Scale bar, above the sticks
        val barLy = step
        val bw = barLy * scale
        ring.color = CYAN; ring.alpha = 200
        val bx = w - 24 * d - bw; val byy = h - 168 * d
        if (selected < 0 && bw > 20f && bw < w * 0.45f) {
            c.drawLine(bx, byy, bx + bw, byy, ring); c.drawLine(bx, byy - 4 * d, bx, byy + 1, ring); c.drawLine(bx + bw, byy - 4 * d, bx + bw, byy + 1, ring)
            mono.alpha = 200; mono.textAlign = Paint.Align.CENTER
            c.drawText("${barLy.toInt()} LY", bx + bw / 2, byy - 6 * d, mono)
            mono.textAlign = Paint.Align.LEFT
        }
        if (selected >= 0) card(c, w, h)
    }

    /** How big this kind of star reads on the galaxy chart, in light years. A blue giant is wider than a red dwarf. */
    private fun starSpan(k: Int): Float = when (k) {
        Galaxy.STAR_RED -> 0.20f
        Galaxy.STAR_ORANGE -> 0.30f
        Galaxy.STAR_YELLOW -> 0.38f
        Galaxy.STAR_GREEN -> 0.42f
        Galaxy.STAR_WHITE -> 0.58f
        Galaxy.STAR_BLUE -> 0.92f
        else -> 0.38f
    }

    /** A star as a lit sphere: bright on the upper left, its own colour through the middle, dark on the far side. */
    private fun starSphere(c: Canvas, x: Float, y: Float, rad: Float, rgb: Int) {
        val rr = Color.red(rgb); val gg = Color.green(rgb); val bb = Color.blue(rgb)
        val hi = Color.rgb((rr + 55).coerceAtMost(255), (gg + 48).coerceAtMost(255), (bb + 32).coerceAtMost(255))
        val sh = Color.rgb((rr * 0.2f).toInt(), (gg * 0.18f).toInt(), (bb * 0.24f).toInt())
        fill.shader = RadialGradient(x - rad * 0.32f, y - rad * 0.36f, rad * 1.4f, intArrayOf(hi, rgb, sh), floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP)
        fill.alpha = 255
        c.drawCircle(x, y, rad, fill)
        fill.shader = null
    }

    private fun card(c: Canvas, w: Float, h: Float) {
        val s = selected
        val sys = Galaxy.system(s)
        val worlds = sys.planets
        val lines = min(worlds.size, 8)
        val cw = 290 * d
        val ch = (162 + lines * 17) * d
        val foot = 156 * d
        val top = max(96 * d, h - ch - foot)
        val r = RectF(w - cw - 16 * d, top, w - 16 * d, top + ch)
        cutPanel(c, r, Color.argb(232, 6, 14, 28))
        var y = r.top + 30 * d
        title.textSize = 18 * d
        c.drawText(sys.name.uppercase(), r.left + 16 * d, y, title); y += 19 * d
        title.textSize = 20 * d
        val dist = Galaxy.distance(here, s)
        mono.alpha = 210; mono.textSize = 10 * d
        c.drawText((if (s == Galaxy.CORE) "BLACK HOLE · HORIZON ${Units.dist(Galaxy.holeRadius.toDouble())}" else sys.starLabel.uppercase()) + "  ·  ${if (s == here) "YOU ARE HERE" else "${dist.toInt()} LIGHT YEARS"}" +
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
        val courseOk = s != here
        button(c, courseRect, when { s == here -> "—"; s == course -> "CLEAR COURSE"; else -> "SET COURSE" }, courseOk || s == course, filled = false, gold = true)
        if (!jumpOk && inReach && !canJump && whyNot.isNotEmpty()) {
            mono.alpha = 170; mono.textSize = 9 * d
            c.drawText(whyNot.uppercase(), r.left + 16 * d, jumpRect.top - 8 * d, mono)
        } else if (courseOk && s != course) {
            mono.alpha = 170; mono.textSize = 9 * d
            val ly = dist.toDouble()
            c.drawText("OR CRUISE THERE: ${timeText(cruiseSeconds(ly))} · ${(cruiseFuel(ly) * 100).toInt()}% FUEL", r.left + 16 * d, jumpRect.top - 21 * d, mono)
            c.drawText("OR SUPER PULSE: ${timeText(cruiseSeconds(ly) / Game.SUPER_SPEED)} · ${(cruiseFuel(ly) * Game.SUPER_BURN / Game.SUPER_SPEED * 100).toInt()}% FUEL", r.left + 16 * d, jumpRect.top - 8 * d, mono)
        }
    }

    private fun kindColor(k: Kind) = when (k) {
        Kind.LUSH -> Color.rgb(110, 200, 110); Kind.OCEAN -> Color.rgb(80, 150, 230); Kind.DESERT -> Color.rgb(225, 190, 120)
        Kind.FROZEN -> Color.rgb(200, 230, 245); Kind.VOLCANIC -> Color.rgb(240, 100, 60); Kind.BARREN -> Color.rgb(150, 145, 140)
        Kind.EXOTIC -> Color.rgb(225, 120, 230); Kind.TOXIC -> Color.rgb(190, 225, 70)
        Kind.SCORCHED -> Color.rgb(200, 80, 40); Kind.MARSH -> Color.rgb(90, 140, 70)
        Kind.FUNGAL -> Color.rgb(170, 90, 190); Kind.GLACIAL -> Color.rgb(160, 220, 235)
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

    private fun lyLabel(ly: Double) = Units.ly(ly).uppercase()

    private fun diamond(c: Canvas, x: Float, y: Float, r: Float, p: Paint) {
        path.reset(); path.moveTo(x, y - r); path.lineTo(x + r, y); path.lineTo(x, y + r); path.lineTo(x - r, y); path.close()
        c.drawPath(path, p)
    }

    private fun timeText(sec: Double): String {
        val m = (sec / 60).toInt(); val s2 = (sec % 60).toInt()
        return if (m > 0) "$m MIN $s2 S" else "$s2 S"
    }

    /** Galaxy pictures for the universe map, made once each (by arms and tint). */
    private val galaxySprites = HashMap<Int, Bitmap>()
    private val spritePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val spriteDst = RectF()
    private fun galaxySprite(arms: Int, tint: Int): Bitmap = galaxySprites.getOrPut(arms * 8 + tint) {
        Bitmap.createBitmap(GalaxyArt.pixels(arms, tint, 96), 96, 96, Bitmap.Config.ARGB_8888)
    }

    private val uxS = FloatArray(Universe.COUNT)
    private val uyS = FloatArray(Universe.COUNT)
    private val uok = BooleanArray(Universe.COUNT)
    private fun gx(g: Int) = if (g in uok.indices && uok[g]) uxS[g] else -9999f
    private fun gy(g: Int) = if (g in uok.indices && uok[g]) uyS[g] else -9999f

    /** Every galaxy as a picture in space, around the one you're in. */
    private fun layUniverse(w: Float, h: Float) {
        if (udist < 1.0) udist = 52.0
        aimUniverse()
        val focal = min(w, h) * 0.9f
        uScale = focal / udist.toFloat() * 14f
        for (g in 0 until Universe.COUNT) {
            MapCam.project(gcam, Universe.x[g].toDouble(), Universe.y[g].toDouble(), Universe.z[g].toDouble(), focal, w, h, gp)
            uok[g] = gp.ok
            if (gp.ok) { uxS[g] = gp.x; uyS[g] = gp.y }
        }
    }

    /** The universe: every galaxy, millions of light years apart, turned in your hands. */
    private fun drawUniverse(c: Canvas, w: Float, h: Float) {
        layUniverse(w, h)
        for (g in 0 until Universe.COUNT) {
            val x = gx(g); val y = gy(g)
            if (x < -40 || y < -40 || x > w + 40 || y > h + 40) continue
            val r = (3f + Universe.size(g) * 3f) * d * (uScale / (6f * d)).coerceIn(0.6f, 3f)
            val hue = Universe.arms(g)
            // Its picture: a spiral (or a round glow), turned and tilted its own way
            val sr = Rng(Rng.mix(0x5A1A7EL, Universe.key(g).toLong()))
            val ang = sr.f() * 360f; val tilt = 0.35f + 0.65f * sr.f()
            val sz = r * 2.6f
            c.save(); c.translate(x, y); c.rotate(ang); c.scale(1f, tilt)
            spriteDst.set(-sz, -sz, sz, sz)
            c.drawBitmap(galaxySprite(hue.coerceIn(0, 6), hue % 4), null, spriteDst, spritePaint)
            c.restore()
            if (g in galaxiesSeen && g != galaxy) { ring.color = CYAN; ring.alpha = 150; ring.strokeWidth = 1.2f * d; c.drawCircle(x, y, r * 2.4f, ring) }
            // (Names stay clear of the heading at the top and the lines along the bottom)
            if (g != galaxy && g != Universe.rift && (uScale > 9f * d || g == gSelected) && y > 66 * d && y < h - 50 * d) { mono.textSize = 9 * d; mono.alpha = 160; c.drawText(Universe.name(g).uppercase(), x + r * 2f, y + 3 * d, mono) }
        }
        // The Rift: always marked, however far out you look
        val rg = Universe.rift
        if (rg >= 0) {
            val x = gx(rg); val y = gy(rg)
            if (x > -40 && y > -40 && x < w + 40 && y < h + 40) {
                ring.color = RIFT; ring.alpha = 230; ring.strokeWidth = 1.6f * d
                c.drawCircle(x, y, 13 * d, ring); diamond(c, x, y, 19 * d, ring)
                if (rg != galaxy && y > 66 * d && y < h - 50 * d) {
                    mono.textSize = 9.5f * d; mono.color = RIFT; mono.alpha = 235
                    c.drawText("THE RIFT", x + 22 * d, y - 1 * d, mono)
                    mono.textSize = 8.5f * d; mono.alpha = 180
                    c.drawText(Universe.name(rg).uppercase(), x + 22 * d, y + 10 * d, mono)
                    mono.color = Color.rgb(205, 240, 255)
                }
            }
        }
        val hx = gx(galaxy); val hy = gy(galaxy)
        if (galaxyCourse >= 0) { dashed.color = GOLD; dashed.alpha = 220; c.drawLine(hx, hy, gx(galaxyCourse), gy(galaxyCourse), dashed) }
        if (gSelected >= 0 && gSelected != galaxy && gSelected != galaxyCourse) { dashed.color = CYAN; dashed.alpha = 200; c.drawLine(hx, hy, gx(gSelected), gy(gSelected), dashed) }
        if (gSelected >= 0) { ring.color = CYAN; ring.alpha = 255; ring.strokeWidth = 1.8f * d; brackets(c, gx(gSelected), gy(gSelected), 16 * d) }
        ring.color = Color.WHITE; ring.alpha = 255; ring.strokeWidth = 2f * d
        c.drawCircle(hx, hy, 14 * d, ring)
        // Your galaxy's name, and "you are here" on the line below it
        val hr = max(18 * d, (3f + Universe.size(galaxy) * 3f) * d * (uScale / (6f * d)).coerceIn(0.6f, 3f) * 2f)
        mono.alpha = 230; mono.textSize = 10 * d
        c.drawText(Universe.name(galaxy).uppercase(), hx + hr, hy - 1 * d, mono)
        mono.alpha = 170; mono.textSize = 8.5f * d
        c.drawText("YOU ARE HERE", hx + hr, hy + 11 * d, mono)
        MapUi.bar(c, d, w, 0, Universe.title().uppercase(),
            "YOU: ${Universe.name(galaxy).uppercase()}  ·  UNIVERSE ${Universe.current + 1} OF ${Universe.UNIVERSES}  ·  ${galaxiesSeen.size} VISITED")
        closeRect.set(MapUi.closeR); centreRect.set(MapUi.centreR); modeRect.set(MapUi.modeR)
        // The journey's end: how far, and how many Rifts still to cross
        mono.textSize = 9.5f * d; mono.color = RIFT; mono.alpha = 210
        val left = Universe.toFarShore
        c.drawText(if (left == 0) "YOU'VE REACHED THE FAR SHORE, ${lyLabel(Universe.fromHome())} FROM HOME"
            else "THE FAR SHORE: ${lyLabel(Universe.fromHome(Universe.UNIVERSES - 1) - Universe.fromHome())} ON  ·  $left ${if (left == 1) "RIFT" else "RIFTS"} TO CROSS", 18 * d, h - 186 * d, mono)
        mono.color = Color.rgb(205, 240, 255)
        mono.alpha = 140; mono.textSize = 10 * d
        c.drawText("LEFT STICK MOVES  ·  RIGHT STICK TURNS  ·  MIDDLE STICK ZOOMS", 18 * d, h - 168 * d, mono)
        if (gSelected >= 0) universeCard(c, w, h)
    }

    private fun universeCard(c: Canvas, w: Float, h: Float) {
        val g = gSelected
        val cw = 290 * d; val ch = (if (g == Universe.rift) 227 else 210) * d
        val foot = 156 * d
        val top = max(96 * d, h - ch - foot)
        val r = RectF(w - cw - 16 * d, top, w - 16 * d, top + ch)
        cutPanel(c, r, Color.argb(232, 6, 14, 28))
        var y = r.top + 30 * d
        title.textSize = 18 * d
        c.drawText(Universe.name(g).uppercase(), r.left + 16 * d, y, title); y += 20 * d
        title.textSize = 20 * d
        val mly = Universe.distance(galaxy, g)
        mono.alpha = 210; mono.textSize = 10 * d
        c.drawText(if (g == galaxy) "YOU ARE HERE" else "%.1f MILLION LIGHT YEARS AWAY".format(mly), r.left + 16 * d, y, mono); y += 20 * d
        body.alpha = 230
        c.drawText("${Universe.shape(g)}", r.left + 16 * d, y, body); y += 17 * d
        c.drawText("About ${"%,d".format(Universe.stars(g))} star systems", r.left + 16 * d, y, body); y += 17 * d
        if (g == Universe.rift) {
            body.color = RIFT; body.alpha = 235
            c.drawText("At its heart: the Rift, the way into", r.left + 16 * d, y, body); y += 17 * d
            c.drawText("${Universe.title(Universe.current + 1)} (and no way back)", r.left + 16 * d, y, body); y += 17 * d
            body.color = Color.rgb(225, 235, 248); body.alpha = 230
        } else { c.drawText("Black hole at its heart: ${Units.dist(Universe.holeKm(g) * 1000.0).lowercase()} horizon", r.left + 16 * d, y, body); y += 17 * d }
        if (g != galaxy) {
            c.drawText("Cruise there: about ${timeText(cruiseSeconds(mly * 1e6)).lowercase()} · ${(cruiseFuel(mly * 1e6) * 100).toInt()}% of a tank", r.left + 16 * d, y, body); y += 17 * d
            c.drawText("Super pulse: about ${timeText(cruiseSeconds(mly * 1e6) / Game.SUPER_SPEED).lowercase()} · ${(cruiseFuel(mly * 1e6) * Game.SUPER_BURN / Game.SUPER_SPEED * 100).toInt()}% of a tank", r.left + 16 * d, y, body)
        }
        courseRect.set(r.left + 16 * d, r.bottom - 52 * d, r.right - 16 * d, r.bottom - 16 * d)
        if (g != galaxy) button(c, courseRect, if (g == galaxyCourse) "CLEAR COURSE" else "SET COURSE", true, gold = true)
    }

    private fun tapUniverse(x: Float, y: Float) {
        if (centreRect.contains(x, y)) { uyaw = 0.35; upitch = 0.62; udist = 52.0; upx = 0.0; upy = 0.0; upz = 0.0; invalidate(); return }
        if (gSelected >= 0 && gSelected != galaxy && courseRect.contains(x, y)) {
            if (gSelected == galaxyCourse) { galaxyCourse = -1; onCourse(-2); invalidate() }
            else { galaxyCourse = gSelected; course = -1; onCourse(-1000 - gSelected) }
            return
        }
        var best = -1; var bd = 30 * d
        layUniverse(width.toFloat(), height.toFloat())
        for (g in 0 until Universe.COUNT) {
            val dd = hypot(gx(g) - x, gy(g) - y)
            if (dd < bd) { bd = dd; best = g }
        }
        gSelected = best
        invalidate()
    }

    // ---- Touch: sticks move, turn and zoom. A drag still turns. A tap still picks. ----

    private var downX = 0f; private var downY = 0f; private var lastX = 0f; private var lastY = 0f
    private var moved = false
    private var pinchDist = 0f
    private var midX = 0f
    private var midY = 0f

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                val id = e.getPointerId(i)
                val x = e.getX(i); val y = e.getY(i)
                layoutSticks()
                if (claimStick(id, x, y)) stickClock = 0L
                else if (dragId < 0 && pinchDist == 0f) {
                    dragId = id
                    downX = x; downY = y; lastX = x; lastY = y; moved = false
                } else if (pinchDist == 0f && e.pointerCount >= 2) {
                    pinchDist = spread(e)
                    midX = (e.getX(0) + e.getX(1)) * 0.5f
                    midY = (e.getY(0) + e.getY(1)) * 0.5f
                    moved = true
                    dragId = -1
                }
            }
            MotionEvent.ACTION_MOVE -> {
                layoutSticks()
                for (i in 0 until e.pointerCount) {
                    val id = e.getPointerId(i)
                    val x = e.getX(i); val y = e.getY(i)
                    if (id == moveId) placeKnob(x, y, moveCx, moveCy, true)
                    else if (id == lookId) placeKnob(x, y, lookCx, lookCy, false)
                    else if (id == zoomId) zoomKy = (y - zoomCy).coerceIn(-stickReach, stickReach)
                }
                if (pinchDist > 0f && e.pointerCount >= 2 && moveId < 0 && lookId < 0 && zoomId < 0) {
                    val sp = spread(e)
                    val mx = (e.getX(0) + e.getX(1)) * 0.5f
                    val my = (e.getY(0) + e.getY(1)) * 0.5f
                    if (pinchDist > 0f && sp > 1f) {
                        if (systemMap && sysDist > 1.0) sysDist = (sysDist * pinchDist / sp).coerceIn(max(6000.0, sysMax * 0.012), sysMax * 8.0)
                        else if (universe) udist = (udist * pinchDist / sp).coerceIn(6.0, 280.0)
                        else gdist = (gdist * pinchDist / sp).coerceIn(6.0, 2800.0)
                    }
                    pinchDist = sp
                    slide(mx - midX, my - midY)
                    midX = mx; midY = my
                    moved = true
                } else if (dragId >= 0) {
                    val i = e.findPointerIndex(dragId)
                    if (i >= 0) {
                        val x = e.getX(i); val y = e.getY(i)
                        val dx = x - lastX; val dy = y - lastY
                        if (hypot(x - downX, y - downY) > 8 * d) moved = true
                        if (moved) orbit(dx * 0.007, -dy * 0.007)
                        lastX = x; lastY = y
                    }
                }
                invalidate()
            }
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> {
                val i = e.actionIndex
                val id = e.getPointerId(i)
                releaseStick(id)
                if (id == dragId) {
                    if (e.actionMasked == MotionEvent.ACTION_UP && !moved) tap(e.getX(i), e.getY(i))
                    dragId = -1
                }
                if (e.actionMasked == MotionEvent.ACTION_UP || e.pointerCount <= 1) pinchDist = 0f
            }
            MotionEvent.ACTION_CANCEL -> {
                moveId = -1; lookId = -1; zoomId = -1
                moveKx = 0f; moveKy = 0f; lookKx = 0f; lookKy = 0f; zoomKy = 0f
                dragId = -1; pinchDist = 0f
            }
        }
        return true
    }

    private fun sticksHeld() = moveId >= 0 || lookId >= 0 || zoomId >= 0

    private fun layoutSticks() {
        val w = width.toFloat(); val h = height.toFloat()
        if (w < 2f || h < 2f) return
        stickReach = 50f * d
        moveCx = 76f * d
        moveCy = h - 84f * d
        lookCx = w - 76f * d
        lookCy = moveCy
        zoomCx = (moveCx + lookCx) * 0.5f
        zoomCy = moveCy
    }

    private fun claimStick(id: Int, x: Float, y: Float): Boolean {
        val grab = stickReach + 16f * d
        if (moveId < 0 && hypot(x - moveCx, y - moveCy) <= grab) {
            moveId = id; placeKnob(x, y, moveCx, moveCy, true); return true
        }
        if (lookId < 0 && hypot(x - lookCx, y - lookCy) <= grab) {
            lookId = id; placeKnob(x, y, lookCx, lookCy, false); return true
        }
        val hw = 36f * d; val hh = stickReach + 12f * d
        if (zoomId < 0 && abs(x - zoomCx) <= hw && abs(y - zoomCy) <= hh) {
            zoomId = id
            zoomKy = (y - zoomCy).coerceIn(-stickReach, stickReach)
            return true
        }
        return false
    }

    private fun placeKnob(x: Float, y: Float, cx: Float, cy: Float, move: Boolean) {
        var dx = x - cx; var dy = y - cy
        val l = hypot(dx, dy)
        if (l > stickReach && l > 0f) { dx *= stickReach / l; dy *= stickReach / l }
        if (move) { moveKx = dx; moveKy = dy } else { lookKx = dx; lookKy = dy }
    }

    private fun releaseStick(id: Int) {
        if (id == moveId) { moveId = -1; moveKx = 0f; moveKy = 0f }
        if (id == lookId) { lookId = -1; lookKx = 0f; lookKy = 0f }
        if (id == zoomId) { zoomId = -1; zoomKy = 0f }
    }

    /** Applies the sticks. The chart keeps moving while a finger is down. */
    private fun driveSticks() {
        val now = System.nanoTime()
        val prev = stickClock
        stickClock = now
        if (!sticksHeld()) return
        if (prev == 0L) return
        var dt = (now - prev) / 1e9
        if (dt <= 0.0) return
        if (dt > 0.05) dt = 0.05
        layoutSticks()
        val reach = stickReach.toDouble().coerceAtLeast(1.0)
        if (moveId >= 0) pan((moveKx / reach).coerceIn(-1.0, 1.0), (-moveKy / reach).coerceIn(-1.0, 1.0), dt)
        if (lookId >= 0) orbit((lookKx / reach).coerceIn(-1.0, 1.0) * 1.35 * dt, -(lookKy / reach).coerceIn(-1.0, 1.0) * 1.15 * dt)
        if (zoomId >= 0) dolly((-zoomKy / reach).coerceIn(-1.0, 1.0), dt)
    }

    private fun orbit(dyaw: Double, dpitch: Double) {
        if (dyaw == 0.0 && dpitch == 0.0) return
        if (systemMap) { sysYaw += dyaw; sysPitch = wrapTurn(sysPitch + dpitch) }
        else if (universe) { uyaw += dyaw; upitch = wrapTurn(upitch + dpitch) }
        else { gyaw += dyaw; gpitch = wrapTurn(gpitch + dpitch) }
    }

    /** Positive [zoomIn] moves closer. */
    private fun dolly(zoomIn: Double, dt: Double) {
        if (zoomIn == 0.0 || dt <= 0.0) return
        val factor = exp(-zoomIn * 0.95 * dt)
        if (systemMap) {
            if (sysDist <= 1.0) return
            sysDist = (sysDist * factor).coerceIn(max(6000.0, sysMax * 0.012), sysMax * 8.0)
        } else if (universe) {
            if (udist < 1.0) udist = 52.0
            udist = (udist * factor).coerceIn(6.0, 280.0)
        } else {
            if (gdist < 1.0) gdist = range * 2.8
            gdist = (gdist * factor).coerceIn(6.0, 2800.0)
        }
    }

    /** Moves the camera through the chart. [nx] is right, [ny] is up the screen. */
    private fun pan(nx: Double, ny: Double, dt: Double) {
        if (nx == 0.0 && ny == 0.0) return
        val dist = if (systemMap) sysDist else if (universe) udist else gdist
        if (dist < 1.0) return
        val yaw = if (systemMap) sysYaw else if (universe) uyaw else gyaw
        val pitch = if (systemMap) sysPitch else if (universe) upitch else gpitch
        val s = dist * 0.48 * dt
        val cy = cos(yaw); val sy = sin(yaw)
        val cp = cos(pitch); val sp = sin(pitch)
        val dx = cy * nx * s + sy * sp * ny * s
        val dy = cp * ny * s
        val dz = sy * nx * s - cy * sp * ny * s
        if (systemMap) { spx += dx; spy += dy; spz += dz }
        else if (universe) { upx += dx; upy += dy; upz += dz }
        else { gpx += dx; gpy += dy; gpz += dz }
    }

    private fun drawControls(c: Canvas, w: Float, h: Float) {
        layoutSticks()
        drawPad(c, moveCx, moveCy, moveKx, moveKy, "MOVE")
        drawPad(c, lookCx, lookCy, lookKx, lookKy, "TURN")
        drawZoom(c)
        val showing = if (systemMap) chartIndex() else here
        val label = if (Leviathans.has(showing)) "GO TO LEVIATHAN" else "FIND LEVIATHAN"
        val bw = 176 * d
        val bh = 32 * d
        leviRect.set(18 * d, 60 * d, 18 * d + bw, 60 * d + bh)
        button(c, leviRect, label, true, filled = false, gold = false)
        // button() leaves the text paint centred sometimes; it resets to left
    }

    private fun drawPad(c: Canvas, cx: Float, cy: Float, kx: Float, ky: Float, name: String) {
        fill.shader = null
        fill.color = Color.argb(46, 110, 228, 255)
        c.drawCircle(cx, cy, stickReach, fill)
        ring.style = Paint.Style.STROKE
        ring.color = CYAN; ring.alpha = 110; ring.strokeWidth = 1.6f * d
        c.drawCircle(cx, cy, stickReach, ring)
        fill.color = Color.argb(210, 236, 248, 255)
        c.drawCircle(cx + kx, cy + ky, 16f * d, fill)
        mono.textAlign = Paint.Align.CENTER
        mono.textSize = 9f * d
        mono.alpha = 190
        mono.color = Color.rgb(205, 240, 255)
        c.drawText(name, cx, cy - stickReach - 6f * d, mono)
        mono.textAlign = Paint.Align.LEFT
    }

    private fun drawZoom(c: Canvas) {
        val hw = 20f * d
        val hh = stickReach
        val r = RectF(zoomCx - hw, zoomCy - hh, zoomCx + hw, zoomCy + hh)
        fill.shader = null
        fill.color = Color.argb(46, 110, 228, 255)
        c.drawRoundRect(r, hw, hw, fill)
        ring.style = Paint.Style.STROKE
        ring.color = CYAN; ring.alpha = 110; ring.strokeWidth = 1.6f * d
        c.drawRoundRect(r, hw, hw, ring)
        fill.color = Color.argb(210, 236, 248, 255)
        c.drawCircle(zoomCx, zoomCy + zoomKy, 14f * d, fill)
        mono.textAlign = Paint.Align.CENTER
        mono.textSize = 9f * d
        mono.alpha = 190
        mono.color = Color.rgb(205, 240, 255)
        c.drawText("ZOOM", zoomCx, zoomCy - hh - 6f * d, mono)
        mono.textSize = 8f * d
        mono.alpha = 140
        c.drawText("IN", zoomCx, zoomCy - hh + 12f * d, mono)
        c.drawText("OUT", zoomCx, zoomCy + hh - 4f * d, mono)
        mono.textAlign = Paint.Align.LEFT
    }

    /** Full turn, so the chart can be looked at from underneath as well as from above. */
    private fun wrapTurn(p: Double): Double {
        val turn = Math.PI * 2
        var v = p
        while (v > Math.PI) v -= turn
        while (v < -Math.PI) v += turn
        return v
    }

    /** Slides the chart with two fingers. The stars follow the fingers. */
    private fun slide(dx: Float, dy: Float) {
        if (dx == 0f && dy == 0f) return
        val focal = min(width, height).toFloat() * (if (systemMap || universe) 0.9f else 0.92f)
        val dist = if (systemMap) sysDist else if (universe) udist else gdist
        val yaw = if (systemMap) sysYaw else if (universe) uyaw else gyaw
        val pitch = if (systemMap) sysPitch else if (universe) upitch else gpitch
        if (dist < 1.0 || focal < 1f) return
        val s = dist / focal.toDouble()
        val cy = kotlin.math.cos(yaw); val sy = kotlin.math.sin(yaw)
        val cp = kotlin.math.cos(pitch); val sp = kotlin.math.sin(pitch)
        val mx = (-dx * s) * cy + (dy * s) * (sp * sy)
        val my = (dy * s) * cp
        val mz = (-dx * s) * sy - (dy * s) * (sp * cy)
        if (systemMap) { spx += mx; spy += my; spz += mz }
        else if (universe) { upx += mx; upy += my; upz += mz }
        else { gpx += mx; gpy += my; gpz += mz }
    }

    private fun spread(e: MotionEvent) = hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1))

    private fun tap(x: Float, y: Float) {
        if (closeRect.contains(x, y)) { onClose(); return }
        if (leviRect.contains(x, y)) {
            onSeek(if (systemMap) chartIndex() else if (!universe && selected >= 0) selected else -1)
            return
        }
        if (modeRect.contains(x, y)) { cycle(); return }
        if (systemMap) { tapSystemMap(x, y); return }
        if (universe) { tapUniverse(x, y); return }
        if (centreRect.contains(x, y)) { gyaw = 0.4; gpitch = 0.72; gdist = range * 2.8; gpx = 0.0; gpy = 0.0; gpz = 0.0; invalidate(); return }
        if (selected >= 0 && jumpRect.contains(x, y)) {
            if (selected != here && Galaxy.distance(here, selected) <= range && canJump) onJump(selected)
            return
        }
        if (selected >= 0 && courseRect.contains(x, y)) {
            val s = selected
            if (s == course) { course = -1; onCourse(-2); invalidate() }
            else if (s != here) { course = s; galaxyCourse = -1; onCourse(s) }
            return
        }
        // The nearest star to the tap, if it's close enough
        var best = -1; var bd = 32 * d
        projectGalaxy(width.toFloat(), height.toFloat())
        for (i in 0 until Galaxy.COUNT) {
            if (i >= gok.size || !gok[i]) continue
            val dd = hypot(gsx[i] - x, gsy[i] - y)
            if (dd < bd) { bd = dd; best = i }
        }
        selected = best
        picked = best >= 0
        invalidate()
    }


    private fun chartIndex() = if (picked && selected >= 0) selected else here

    /** Frames the whole system, star in the middle. */
    private fun fitSystem() {
        val sys = Galaxy.system(chartIndex())
        var maxR = sys.starRadius * 8
        for (p in sys.planets) if (!p.moon) maxR = kotlin.math.max(maxR, hypot(p.x, hypot(p.y, p.z)))
        for (g in sys.giants) maxR = kotlin.math.max(maxR, hypot(g.x, hypot(g.y, g.z)) + g.radius)
        sys.belt?.let { maxR = kotlin.math.max(maxR, it.radius + it.halfWidth) }
        sys.kuiper?.let { maxR = kotlin.math.max(maxR, it.radius + it.halfWidth) }
        Highways.mouth(sys.index)?.let { maxR = kotlin.math.max(maxR, hypot(it.x, hypot(it.y, it.z))) }
        if (Leviathans.has(sys.index)) {
            val a = Leviathans.anchor(sys.index)
            maxR = kotlin.math.max(maxR, hypot(a.x, hypot(a.y, a.z)))
        }
        sysMax = maxR
        sysYaw = 0.5; sysPitch = 0.95
        sysDist = maxR * 2.15
        spx = 0.0; spy = 0.0; spz = 0.0
    }

    /** System, then the galaxy, then the universe, then back to this system. The button names the next one. */
    private fun cycle() {
        when {
            systemMap -> { systemMap = false; universe = false }
            universe -> { universe = false; systemMap = true; planetSel = -1; sysDist = 0.0 }
            else -> { universe = true; systemMap = false }
        }
        invalidate()
    }

    private fun drawSystemMap(c: Canvas, w: Float, h: Float) {
        if (sysDist <= 1.0) fitSystem()
        val idx = chartIndex()
        val sys = Galaxy.system(idx)
        val yours = idx == here
        val away = if (yours) "" else "${Galaxy.distance(here, idx).toInt()} LIGHT YEARS"
        MapUi.drawSystem(c, w, h, d, sys, yours, planetSel, idx == course, if (yours) nav else -1, if (aimSystem == idx) aimNav else -1,
            shipX, shipY, shipZ, stationX, stationY, stationZ, if (yours) stationName else "", sysYaw, sysPitch, sysDist, away, spx, spy, spz)
        closeRect.set(MapUi.closeR)
        centreRect.set(MapUi.centreR)
        modeRect.set(MapUi.modeR)
    }

    /** While a room is open, keep painting so the other pilots move as their messages come in. */
    private fun live() {
        if (visibility == VISIBLE && (Room.linked || Room.code.isNotEmpty() || sticksHeld())) postInvalidateOnAnimation()
    }

    private fun ensureChart(w: Int, h: Int): Bitmap {
        val b = chart
        if (b != null && b.width == w && b.height == h) return b
        val made = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        chart = made
        bakedKey = ""
        return made
    }

    /** What the cached chart was drawn from. A change of view rebuilds it; a moving pilot does not. */
    private fun chartKey(): String = buildString {
        append(width); append('x'); append(height); append('|')
        append(universe); append('|')
        append(gyaw); append(','); append(gpitch); append(','); append(gdist); append('|')
        append(gpx); append(','); append(gpy); append(','); append(gpz); append('|')
        append(uyaw); append(','); append(upitch); append(','); append(udist); append('|')
        append(upx); append(','); append(upy); append(','); append(upz); append('|')
        append(selected); append(','); append(gSelected); append('|')
        append(here); append(','); append(course); append(','); append(galaxyCourse); append(','); append(mysterySys); append('|')
        append(Galaxy.key); append(','); append(Universe.current); append('|')
        append(visited.size); append(','); append(goals.size); append(','); append(range); append('|')
        append(dustFor)
    }

    private val pilotCol = intArrayOf(Color.rgb(110, 228, 255), Color.rgb(255, 186, 92))

    private var nudgeX = 0f
    private var nudgeY = 0f

    /** Slides a mark by [nx, ny, nz] (about -1..1), turned with the chart, so small motion still shows. */
    private fun nudge(cam: MapCam.View, nx: Double, ny: Double, nz: Double, px: Float, py: Float, pixels: Float) {
        val cy = kotlin.math.cos(cam.yaw); val sy = kotlin.math.sin(cam.yaw)
        val x1 = nx * cy + nz * sy
        val z1 = -nx * sy + nz * cy
        val cp = kotlin.math.cos(cam.pitch); val sp = kotlin.math.sin(cam.pitch)
        val y2 = ny * cp - z1 * sp
        nudgeX = px + (x1 * pixels).toFloat()
        nudgeY = py - (y2 * pixels).toFloat()
    }

    private fun markPilot(c: Canvas, x: Float, y: Float, name: String, slot: Int) {
        if (x < -30 || y < -30 || x > width + 30 || y > height + 30) return
        val col = pilotCol[slot and 1]
        ring.color = col; ring.alpha = 235; ring.strokeWidth = 1.7f * d
        c.drawCircle(x, y, 7.5f * d, ring)
        fill.shader = null; fill.color = col; fill.alpha = 230
        c.drawCircle(x, y, 2.5f * d, fill)
        mono.color = col; mono.alpha = 235; mono.textSize = 9.5f * d
        c.drawText(name.uppercase(), x + 11 * d, y - 3 * d, mono)
        mono.color = Color.rgb(205, 240, 255)
    }

    /** On the galaxy chart: sliding between stars while they cruise, and around a star while they fly inside it. */
    private fun drawGalaxyPilots(c: Canvas, w: Float, h: Float) {
        if (!Room.linked || here !in 0 until Galaxy.COUNT) return
        if (gdist < 1.0) gdist = range * 2.8
        aimGalaxy()
        val focal = min(w, h) * 0.92f
        for (p in Room.pilots()) {
            if (p.universe != Universe.current || p.galaxy != Galaxy.index) continue
            if (p.system !in 0 until Galaxy.COUNT) continue
            var x = Galaxy.x[p.system].toDouble()
            var y = Galaxy.y[p.system].toDouble()
            var z = Galaxy.z[p.system].toDouble()
            val between = p.gcourse < 0 && p.cruise > 0.008 && p.course in 0 until Galaxy.COUNT && p.course != p.system
            if (between) {
                val t = p.cruise.coerceIn(0.0, 1.0)
                x += (Galaxy.x[p.course] - Galaxy.x[p.system]) * t
                y += (Galaxy.y[p.course] - Galaxy.y[p.system]) * t
                z += (Galaxy.z[p.course] - Galaxy.z[p.system]) * t
            }
            MapCam.project(gcam, x, y, z, focal, w, h, gp)
            if (!gp.ok) continue
            // A system is a speck beside a light year, so where they are inside it is drawn around the star.
            val around = (if (between) 1.0 - p.cruise.coerceIn(0.0, 1.0) else if (p.gcourse >= 0) 0.0 else 1.0).toFloat()
            val span = 400_000.0
            nudge(gcam, (p.x / span).coerceIn(-1.15, 1.15), (p.y / span).coerceIn(-1.15, 1.15), (p.z / span).coerceIn(-1.15, 1.15),
                gp.x, gp.y, 22f * d * around)
            markPilot(c, nudgeX, nudgeY, p.name, p.slot)
        }
    }

    /** On the universe chart: around their galaxy while they fly its stars, or between galaxies while they cross. */
    private fun drawUniversePilots(c: Canvas, w: Float, h: Float) {
        if (!Room.linked) return
        if (udist < 1.0) udist = 52.0
        aimUniverse()
        val focal = min(w, h) * 0.9f
        for (p in Room.pilots()) {
            if (p.universe != Universe.current || p.galaxy !in 0 until Universe.COUNT) continue
            var x = Universe.x[p.galaxy].toDouble()
            var y = Universe.y[p.galaxy].toDouble()
            var z = Universe.z[p.galaxy].toDouble()
            val crossing = p.cruise > 0.008 && p.gcourse in 0 until Universe.COUNT && p.gcourse != p.galaxy
            if (crossing) {
                val t = p.cruise.coerceIn(0.0, 1.0)
                x += (Universe.x[p.gcourse] - Universe.x[p.galaxy]) * t
                y += (Universe.y[p.gcourse] - Universe.y[p.galaxy]) * t
                z += (Universe.z[p.gcourse] - Universe.z[p.galaxy]) * t
            }
            MapCam.project(gcam, x, y, z, focal, w, h, gp)
            if (!gp.ok) continue
            var mx = gp.x; var my = gp.y
            if (!crossing) {
                // Where they are among this galaxy's stars, when that galaxy is the one loaded here.
                if (p.galaxy == Galaxy.index && p.system in 0 until Galaxy.COUNT) {
                    var lx = Galaxy.x[p.system].toDouble()
                    var ly = Galaxy.y[p.system].toDouble()
                    var lz = Galaxy.z[p.system].toDouble()
                    if (p.cruise > 0.008 && p.course in 0 until Galaxy.COUNT && p.course != p.system && p.gcourse < 0) {
                        val t = p.cruise.coerceIn(0.0, 1.0)
                        lx += (Galaxy.x[p.course] - Galaxy.x[p.system]) * t
                        ly += (Galaxy.y[p.course] - Galaxy.y[p.system]) * t
                        lz += (Galaxy.z[p.course] - Galaxy.z[p.system]) * t
                    }
                    val span = 90.0
                    nudge(gcam, (lx / span).coerceIn(-1.2, 1.2), (ly / span).coerceIn(-1.2, 1.2), (lz / span).coerceIn(-1.2, 1.2), mx, my, 28f * d)
                    mx = nudgeX; my = nudgeY
                }
                // Flying inside a system is far too small to see at this scale, so it is drawn around the mark.
                val around = (if (p.gcourse < 0 && p.cruise > 0.008 && p.course >= 0) 1.0 - p.cruise.coerceIn(0.0, 1.0) else 1.0).toFloat()
                val near = 400_000.0
                nudge(gcam, (p.x / near).coerceIn(-1.15, 1.15), (p.y / near).coerceIn(-1.15, 1.15), (p.z / near).coerceIn(-1.15, 1.15), mx, my, 16f * d * around)
                mx = nudgeX; my = nudgeY
            }
            markPilot(c, mx, my, p.name, p.slot)
        }
    }

    /** On the system chart: where they actually are. The mark, its trail and its nose move as they fly. */
    private fun drawSystemPilots(c: Canvas, w: Float, h: Float, idx: Int) {
        if (!Room.linked || sysDist <= 1.0) return
        val view = MapCam.View()
        view.yaw = sysYaw; view.pitch = sysPitch; view.dist = sysDist
        val focal = min(w, h) * 0.9f
        val q = MapCam.P()
        val nose = MapCam.P()
        val pxPerM = focal / view.dist.toFloat().coerceAtLeast(1f)
        for (p in Room.pilots()) {
            if (p.universe != Universe.current || p.galaxy != Galaxy.index || p.system != idx) continue
            val col = pilotCol[p.slot and 1]
            val spd = hypot(p.vx, hypot(p.vy, p.vz))
            if (!MapCam.project(view, p.x, p.y, p.z, focal, w, h, q).let { q.ok }) continue
            if (spd > 8.0) {
                val lead = (16f * d / pxPerM).toDouble().coerceIn(40.0, 350_000.0)
                val ux = p.vx / spd; val uy = p.vy / spd; val uz = p.vz / spd
                if (MapCam.project(view, p.x - ux * lead, p.y - uy * lead, p.z - uz * lead, focal, w, h, nose).let { nose.ok }) {
                    ring.color = col; ring.alpha = 140; ring.strokeWidth = 1.7f * d
                    c.drawLine(nose.x, nose.y, q.x, q.y, ring)
                }
            }
            if (MapCam.project(view, p.x + p.fx * 40_000.0, p.y + p.fy * 40_000.0, p.z + p.fz * 40_000.0, focal, w, h, nose).let { nose.ok }) {
                val dx = nose.x - q.x; val dy = nose.y - q.y
                val len = hypot(dx, dy).coerceAtLeast(0.01f)
                val tip = 14f * d
                ring.color = col; ring.alpha = 220; ring.strokeWidth = 1.6f * d
                c.drawLine(q.x, q.y, q.x + dx / len * tip, q.y + dy / len * tip, ring)
            }
            markPilot(c, q.x, q.y, p.name, p.slot)
        }
    }

    private fun tapSystemMap(x: Float, y: Float) {
        if (centreRect.contains(x, y)) { fitSystem(); invalidate(); return }
        val idx = chartIndex()
        if (planetSel != -1 && MapUi.courseR.contains(x, y)) {
            val code = when (planetSel) {
                -2 -> Game.NAV_GIANT
                -3 -> Game.NAV_STATION
                -4 -> Game.NAV_HOLE
                -5 -> Game.NAV_WORM
                -6 -> Game.NAV_LEVI
                else -> if (planetSel <= -20) Game.NAV_GIANT + (-planetSel - 20) else planetSel
            }
            if (idx == here) {
                if (nav == code) { nav = -1; onTrack(idx, -2) } else { nav = code; onTrack(idx, code) }
            } else if (course == idx && aimSystem == idx && aimNav == code) {
                course = -1; aimSystem = -1; aimNav = -1; onTrack(idx, -2)
            } else {
                course = idx; galaxyCourse = -1; aimSystem = idx; aimNav = code; onTrack(idx, code)
            }
            invalidate(); return
        }
        val hit = MapUi.hit(x, y, d)
        planetSel = if (hit == -999) -1 else hit
        invalidate()
    }

    companion object {
        private const val GLOW_N = 320
        private var glowBitmap: Bitmap? = null
        private var glowFor = -1
        private var GLOW_EXTENT = 1f
        @Volatile private var dustBitmap: Bitmap? = null
        @Volatile private var dustFor = -1
        @Volatile private var dustBusy = false

        /** Coloured clouds of space dust for the map's background (painted off the screen's thread, once per galaxy). */
        private fun dust(g: Int, v: View): Bitmap? {
            if (dustFor == g) return dustBitmap
            if (!dustBusy) {
                dustBusy = true
                Thread {
                    try {
                        val bm = paintDust(g)
                        synchronized(this) { dustBitmap = bm; dustFor = g }
                        v.postInvalidate()
                    } finally { dustBusy = false }
                }.apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
            }
            return if (dustFor >= 0) dustBitmap else null
        }

        private fun paintDust(g: Int): Bitmap {
            val w = 640; val h = 400
            val n = Noise(Rng.mix(0xD057L, g.toLong()))
            val r = Rng(Rng.mix(0xC010L, g.toLong()))
            // Two colours of glowing gas for this galaxy, bright strands through it and dark lanes of dust
            val pal = arrayOf(floatArrayOf(0.15f, 0.55f, 0.85f), floatArrayOf(0.7f, 0.22f, 0.75f), floatArrayOf(0.95f, 0.45f, 0.15f), floatArrayOf(0.2f, 0.75f, 0.55f), floatArrayOf(0.3f, 0.32f, 0.95f), floatArrayOf(0.9f, 0.25f, 0.35f))
            val ia = r.int(pal.size); val a = pal[ia]; val b = pal[(ia + 1 + r.int(pal.size - 1)) % pal.size]
            val px = IntArray(w * h)
            for (yy in 0 until h) for (xx in 0 until w) {
                val fx = xx / 150f; val fy = yy / 150f
                // Swirl the coordinates so the clouds flow rather than blot
                val wx = fx + 0.8f * n.fbm(fx * 0.8f, fy * 0.8f, 11f, 3f)
                val wy = fy + 0.8f * n.fbm(fx * 0.8f + 5f, fy * 0.8f, 13f, 3f)
                val c1 = n.fbm(wx, wy, 0.5f, 5f) * 0.5f + 0.5f
                val c2 = n.fbm(wx * 1.6f + 9f, wy * 1.6f, 3.1f, 4f) * 0.5f + 0.5f
                val ridge = 1f - kotlin.math.abs(n.fbm(wx * 2.2f + 2f, wy * 2.2f, 7.7f, 4f))
                val strand = ridge * ridge * ridge * ridge * ridge * ridge
                val lane = n.fbm(wx * 3f + 3f, wy * 3f + 7f, 6f, 3f) * 0.5f + 0.5f
                val k1 = ((c1 - 0.42f) * 2.2f).coerceIn(0f, 1f)
                val k2 = ((c2 - 0.48f) * 2.2f).coerceIn(0f, 1f)
                val dark = 1f - 0.75f * ((lane - 0.55f) * 3.5f).coerceIn(0f, 1f)
                val glow = (k1 + k2) * 0.5f
                val st = strand * (0.2f + glow) * 0.6f
                var rr = (a[0] * k1 + b[0] * k2 + st * 0.9f) * dark
                var gg = (a[1] * k1 + b[1] * k2 + st * 0.85f) * dark
                var bb = (a[2] * k1 + b[2] * k2 + st * 0.95f) * dark
                // Faraway stars, a few to a patch
                if (r.f() < 0.0025f) { val s = 0.35f + r.f() * 0.65f; rr += s; gg += s; bb += s * 1.1f }
                px[yy * w + xx] = Color.rgb((rr * 195 + 4).toInt().coerceIn(0, 255), (gg * 195 + 6).toInt().coerceIn(0, 255), (bb * 195 + 14).toInt().coerceIn(0, 255))
            }
            return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        }

        /** The galaxy's glow: every star blurred into a soft density, coloured blue in the arms to warm in the core. */
        @Synchronized private fun glow(): Bitmap {
            if (glowFor == Galaxy.key) glowBitmap?.let { return it }
            glowFor = Galaxy.key
            var ext = 1f
            for (i in 0 until Galaxy.COUNT) ext = max(ext, max(kotlin.math.abs(Galaxy.x[i]), kotlin.math.abs(Galaxy.z[i])))
            ext = max(ext, 200f)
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
