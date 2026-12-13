package com.wanderstar.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A camera that orbits a point. Used by every map, so a drag turns the view and a pinch moves in and out.
 * [P.s] is pixels per world-unit at that point, so a planet's real radius becomes its size on screen.
 */
internal object MapCam {
    class View {
        var yaw = 0.45
        var pitch = 0.72
        var dist = 100.0
        var fx = 0.0; var fy = 0.0; var fz = 0.0
    }
    class P {
        var x = 0f; var y = 0f; var z = 1f; var s = 0f; var ok = false
    }
    fun project(v: View, wx: Double, wy: Double, wz: Double, focal: Float, sw: Float, sh: Float, o: P) {
        val x = wx - v.fx; val y = wy - v.fy; val z = wz - v.fz
        val cy = kotlin.math.cos(v.yaw); val sy = kotlin.math.sin(v.yaw)
        val x1 = x * cy + z * sy
        val z1 = -x * sy + z * cy
        val cp = kotlin.math.cos(v.pitch); val sp = kotlin.math.sin(v.pitch)
        val y2 = y * cp - z1 * sp
        val z2 = y * sp + z1 * cp
        val depth = v.dist + z2
        if (depth < v.dist * 0.03 + 1e-4) { o.ok = false; return }
        o.ok = true
        o.z = depth.toFloat()
        o.s = focal / o.z
        o.x = sw * 0.5f + x1.toFloat() * o.s
        o.y = sh * 0.5f - y2.toFloat() * o.s
    }
}

/**
 * Map chrome and the solar-system chart.
 * One gold button steps up: SYSTEM goes to GALAXY, GALAXY goes to UNIVERSE, UNIVERSE comes back to this SYSTEM.
 * Hit targets are written into [closeR], [centreR], [modeR] and [courseR] each draw.
 */
internal object MapUi {
    val closeR = RectF()
    val centreR = RectF()
    val modeR = RectF()
    val courseR = RectF()
    val hits = ArrayList<Hit>(16)

    class Hit(val sx: Float, val sy: Float, val rad: Float, val planet: Int)

    private val CYAN = Color.rgb(110, 228, 255)
    private val GOLD = Color.rgb(255, 205, 110)
    private val mono = Paint(Paint.ANTI_ALIAS_FLAG)
    private val title = Paint(Paint.ANTI_ALIAS_FLAG)
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dashed = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val path = Path()
    private val skyPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val skyRect = RectF()
    private var skyBitmap: Bitmap? = null
    private var ready = false

    private fun paints(d: Float) {
        if (ready) return
        ready = true
        mono.color = Color.rgb(205, 240, 255)
        mono.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        mono.letterSpacing = 0.12f
        title.color = Color.WHITE
        title.typeface = mono.typeface
        title.letterSpacing = 0.16f
        body.color = Color.rgb(225, 235, 248)
        body.textSize = 12.5f * d
        dashed.pathEffect = android.graphics.DashPathEffect(floatArrayOf(7 * d, 6 * d), 0f)
    }

    /** mode: 0 universe, 1 galaxy, 2 system. The gold button is the next map up. */
    fun bar(c: Canvas, d: Float, w: Float, mode: Int, heading: String, sub: String, centre: Boolean = true) {
        paints(d)
        val top = 16 * d
        val bot = top + 34 * d
        closeR.set(w - 100 * d, top, w - 14 * d, bot)
        val gap = 8 * d
        if (centre) centreR.set(closeR.left - gap - 86 * d, top, closeR.left - gap, bot) else centreR.setEmpty()
        val anchor = if (centre) centreR.left else closeR.left
        val next = when (mode) { 2 -> "GALAXY"; 1 -> "UNIVERSE"; else -> "SYSTEM" }
        modeR.set(anchor - gap - 112 * d, top, anchor - gap, bot)
        val edge = modeR.left - 12 * d
        title.textSize = 18 * d
        title.color = Color.WHITE
        c.drawText(fit(title, heading, edge - 18 * d), 18 * d, 34 * d, title)
        mono.color = Color.rgb(205, 240, 255)
        mono.alpha = 180
        mono.textSize = 10 * d
        c.drawText(fit(mono, sub, edge - 18 * d), 18 * d, 52 * d, mono)
        button(c, d, closeR, "CLOSE", true, false)
        if (centre) button(c, d, centreR, "CENTRE", true, false)
        button(c, d, modeR, next, true, true)
    }

    private fun fit(p: Paint, text: String, maxW: Float): String {
        if (maxW < 24f || p.measureText(text) <= maxW) return text
        var s = text
        while (s.isNotEmpty() && p.measureText(s + "...") > maxW) s = s.dropLast(1)
        return if (s.isEmpty()) "..." else s + "..."
    }

    /**
     * The solar system in 3D. Drag turns it, pinch moves in and out.
     * Each world is drawn at its real size and in its own colours. The star is this system's star.
     */
    fun drawSystem(
        c: Canvas, w: Float, h: Float, d: Float, sys: StarSystem,
        you: Boolean, planetSel: Int, onCourse: Boolean, tracked: Int, aimNav: Int,
        shipX: Double, shipY: Double, shipZ: Double, stX: Double, stY: Double, stZ: Double, stName: String,
        yaw: Double, pitch: Double, dist: Double, away: String,
        ox: Double = 0.0, oy: Double = 0.0, oz: Double = 0.0,
    ) {
        paints(d)
        hits.clear()
        courseR.setEmpty()
        fill.style = Paint.Style.FILL
        fill.shader = null
        val view = sysView
        view.yaw = yaw; view.pitch = pitch; view.dist = dist
        view.fx = ox; view.fy = oy; view.fz = oz
        val focal = min(w, h) * 0.9f
        val q = sysP
        fun place(x: Double, y: Double, z: Double) = MapCam.project(view, x, y, z, focal, w, h, q).let { q.ok }
        backdrop(c, w, h, yaw, pitch)
        val scol0 = sys.starColor
        fill.color = Color.argb(28, (scol0[0] * 255).toInt().coerceIn(0, 255), (scol0[1] * 255).toInt().coerceIn(0, 255), (scol0[2] * 255).toInt().coerceIn(0, 255))
        c.drawRect(0f, 0f, w, h, fill)

        sys.nebula?.let { n -> if (place(n.x, n.y, n.z)) {
            val rad = (n.radius.toFloat() * q.s).coerceAtMost(min(w, h) * 0.7f)
            wash(c, q.x, q.y, rad, rgbOf(n.colA), 70)
        } }
        for (b in listOfNotNull(sys.belt, sys.kuiper)) orbitRing(c, view, focal, w, h, b.radius, 0.0, Color.argb(110, 196, 176, 140), d)
        sys.meteors?.let { m -> if (place(m.x, m.y, m.z)) {
            val rad = (m.radius.toFloat() * q.s).coerceAtMost(min(w, h) * 0.34f)
            wash(c, q.x, q.y, rad, Color.rgb(170, 120, 70), 90)
            if (rad > 14f * d) rocks(c, q.x, q.y, rad * 0.55f, rad * 0.9f, m.seed, 36, d, Color.rgb(214, 168, 112), 0.78f)
        } }
        for (cl in sys.dust) if (place(cl.x, cl.y, cl.z)) {
            val rad = (cl.radius.toFloat() * q.s).coerceAtMost(min(w, h) * 0.42f)
            if (rad > 10f * d) wash(c, q.x, q.y, rad, rgbOf(cl.colA), 70)
        }
        for (p in sys.planets) if (!p.moon) {
            val r = hypot(p.x, p.z)
            if (r > 1.0) orbitRing(c, view, focal, w, h, r, p.y, Color.argb(50, 140, 190, 210), d)
        }
        for ((i, g) in sys.giants.withIndex()) if (i > 0 && place(g.x, g.y, g.z)) {
            val rad = (g.radius.toFloat() * q.s).coerceIn(6f * d, min(w, h) * 0.46f)
            val gc = rgbOf(g.colA)
            if (g.rings) drawWorldRing(c, view, focal, w, h, g.x, g.y, g.z, g.radius * 1.7, g.radius * 2.5, doubleArrayOf(0.15, 0.9, 0.1), gc, d)
            world(c, q.x, q.y, rad, gc, true)
            band(c, q.x, q.y, rad, rgbOf(g.colB))
            val hit = -20 - i
            hits.add(Hit(q.x, q.y, rad + 6 * d, hit))
            if (planetSel == hit) brackets(c, d, q.x, q.y, rad + 8 * d)
            mono.alpha = 210; mono.textSize = 9f * d; mono.color = Color.rgb(205, 240, 255)
            if (q.y > 74 * d) c.drawText(g.name.uppercase(), q.x + rad + 4 * d, q.y + 3 * d, mono)
        }

        // Far things first, so a near world sits in front of a far one.
        val nBody = sys.planets.size + 4
        val dep = FloatArray(nBody)
        for (i in sys.planets.indices) dep[i] = if (place(sys.planets[i].x, sys.planets[i].y, sys.planets[i].z)) q.z else -1f
        val gi = sys.planets.size
        dep[gi] = sys.giant?.let { if (place(it.x, it.y, it.z)) q.z else -1f } ?: -1f
        dep[gi + 1] = if (you && stName.isNotEmpty() && place(stX, stY, stZ)) q.z else -1f
        dep[gi + 2] = if (you && place(shipX, shipY, shipZ)) q.z else -1f
        dep[gi + 3] = if (place(0.0, 0.0, 0.0)) q.z else -1f
        val ord = (0 until nBody).sortedByDescending { dep[it] }

        var placeLine = "Tap a world, then set a course"
        for (id in ord) {
            if (dep[id] < 0f) continue
            if (id < sys.planets.size) {
                val p = sys.planets[id]
                place(p.x, p.y, p.z)
                val px = q.x; val py = q.y; val ps = q.s
                val real = p.radius.toFloat() * ps
                val rad = real.coerceIn(4.6f * d, min(w, h) * 0.46f)
                val col = planetTint(p)
                if (p.rings) drawWorldRing(c, view, focal, w, h, p.x, p.y, p.z, p.ringInner, p.ringOuter, p.ringNormal, rgbOf(p.ringColor), d)
                world(c, px, py, rad, col, p.hasAir)
                hits.add(Hit(px, py, rad + 6 * d, id))
                if (id == planetSel) brackets(c, d, px, py, rad + 7 * d)
                if (!p.moon || real > 6f * d || id == planetSel) {
                    mono.alpha = 220; mono.textSize = 9f * d; mono.color = Color.rgb(205, 240, 255)
                    if (py > 74 * d && py < h - 40 * d) c.drawText(p.name.uppercase(), px + rad + 4 * d, py + 3 * d, mono)
                }
            } else if (id == gi) {
                val g = sys.giant ?: continue
                place(g.x, g.y, g.z)
                val gx = q.x; val gy = q.y; val gs = q.s
                val rad = (g.radius.toFloat() * gs).coerceIn(6f * d, min(w, h) * 0.46f)
                val gc = rgbOf(g.colA)
                if (g.rings) {
                    val rr = g.radius * 1.7; val ro = g.radius * 2.5
                    drawWorldRing(c, view, focal, w, h, g.x, g.y, g.z, rr, ro, doubleArrayOf(0.15, 0.9, 0.1), gc, d)
                }
                world(c, gx, gy, rad, gc, true)
                band(c, gx, gy, rad, rgbOf(g.colB))
                hits.add(Hit(gx, gy, rad + 6 * d, -2))
                if (planetSel == -2) brackets(c, d, gx, gy, rad + 8 * d)
                mono.alpha = 210; mono.textSize = 9f * d; mono.color = Color.rgb(205, 240, 255)
                if (gy > 74 * d) c.drawText(g.name.uppercase(), gx + rad + 4 * d, gy + 3 * d, mono)
            } else if (id == gi + 1) {
                place(stX, stY, stZ)
                fill.shader = null; fill.color = GOLD
                diamond(c, q.x, q.y, 5.5f * d)
                hits.add(Hit(q.x, q.y, 14 * d, -3))
                if (planetSel == -3) brackets(c, d, q.x, q.y, 12 * d)
                mono.alpha = 220; mono.textSize = 8.5f * d; mono.color = GOLD
                c.drawText(stName.uppercase(), q.x + 10 * d, q.y + 3 * d, mono)
            } else if (id == gi + 2) {
                place(shipX, shipY, shipZ)
                val ux = q.x; val uy = q.y
                fun dist3(x: Double, y: Double, z: Double) = hypot(shipX - x, hypot(shipY - y, shipZ - z))
                var best = dist3(0.0, 0.0, 0.0); var bname = "THE STAR"
                fun consider(x: Double, y: Double, z: Double, name: String) {
                    val dd = dist3(x, y, z); if (dd < best) { best = dd; bname = name }
                }
                for (pl in sys.planets) consider(pl.x, pl.y, pl.z, pl.name)
                for (g in sys.giants) consider(g.x, g.y, g.z, g.name)
                val fromStar = Units.dist(dist3(0.0, 0.0, 0.0)) + " FROM THE STAR"
                placeLine = if (bname == "THE STAR") "YOU  ·  $fromStar"
                    else "YOU  ·  ${Units.dist(best)} FROM ${bname.uppercase()}  ·  $fromStar"
                ring.color = Color.WHITE; ring.alpha = 255; ring.strokeWidth = 1.6f * d
                c.drawCircle(ux, uy, 7f * d, ring); c.drawCircle(ux, uy, 3.2f * d, ring)
                fill.shader = null; fill.color = Color.WHITE; fill.alpha = 255
                c.drawCircle(ux, uy, 1.6f * d, fill)
                mono.alpha = 230; mono.textSize = 8.5f * d; mono.color = Color.WHITE
                c.drawText("YOU", ux + 8 * d, uy - 6 * d, mono)
            } else {
                place(0.0, 0.0, 0.0)
                val starRgb = rgbOf(sys.starColor)
                val starR = if (sys.starKind == Galaxy.STAR_HOLE) (sys.starRadius.toFloat() * q.s).coerceIn(8f * d, min(w, h) * 0.2f)
                    else (sys.starRadius.toFloat() * q.s).coerceIn(7f * d, min(w, h) * 0.22f)
                if (sys.starKind == Galaxy.STAR_HOLE) {
                    wash(c, q.x, q.y, starR * 3.2f, Color.rgb(120, 70, 255), 140)
                    ring.color = Color.rgb(210, 180, 255); ring.alpha = 200; ring.strokeWidth = 1.6f * d
                    c.drawCircle(q.x, q.y, starR * 1.15f, ring)
                    fill.shader = null; fill.color = Color.BLACK; fill.alpha = 255
                    c.drawCircle(q.x, q.y, starR * 0.62f, fill)
                } else {
                    wash(c, q.x, q.y, starR * 4.5f, starRgb, 200)
                    world(c, q.x, q.y, starR, starRgb, false)
                    fill.shader = null; fill.color = Color.rgb(255, 250, 236); fill.alpha = 255
                    c.drawCircle(q.x - starR * 0.22f, q.y - starR * 0.22f, starR * 0.28f, fill)
                }
                hits.add(Hit(q.x, q.y, starR + 8 * d, -4))
                if (planetSel == -4) brackets(c, d, q.x, q.y, starR + 8 * d)
            }
        }
        Highways.mouth(sys.index)?.let { m ->
            if (place(m.x, m.y, m.z)) {
                ring.color = Color.rgb(186, 140, 255); ring.alpha = 230; ring.strokeWidth = 1.8f * d
                c.drawCircle(q.x, q.y, 9f * d, ring)
                fill.shader = null; fill.color = Color.rgb(80, 40, 140); fill.alpha = 220
                c.drawCircle(q.x, q.y, 4f * d, fill)
                hits.add(Hit(q.x, q.y, 16f * d, -5))
                if (planetSel == -5) brackets(c, d, q.x, q.y, 14f * d)
                mono.alpha = 230; mono.textSize = 8.5f * d; mono.color = Color.rgb(210, 180, 255)
                c.drawText("WORMHOLE", q.x + 12f * d, q.y + 3f * d, mono)
            }
        }
        if (Leviathans.has(sys.index)) {
            val a = Leviathans.anchor(sys.index)
            val starOn = place(0.0, 0.0, 0.0)
            val sx0 = q.x; val sy0 = q.y
            if (place(a.x, a.y, a.z)) {
                if (starOn) {
                    dashed.color = Color.rgb(80, 230, 200); dashed.alpha = 170; dashed.strokeWidth = 1.3f * d
                    c.drawLine(sx0, sy0, q.x, q.y, dashed)
                }
                fill.shader = null; fill.color = Color.rgb(80, 230, 200); fill.alpha = 240
                diamond(c, q.x, q.y, 8f * d)
                hits.add(Hit(q.x, q.y, 22f * d, -6))
                if (planetSel == -6) brackets(c, d, q.x, q.y, 16f * d)
                mono.alpha = 240; mono.textSize = 10f * d; mono.color = Color.rgb(170, 255, 220)
                c.drawText("LEVIATHAN", q.x + 14f * d, q.y + 4f * d, mono)
            }
        }
        val goal = trackPoint(sys, if (you) tracked else if (onCourse) aimNav else -1, stX, stY, stZ, you && stName.isNotEmpty())
        if (you && goal != null && place(shipX, shipY, shipZ)) {
            val ax = q.x; val ay = q.y
            if (place(goal[0], goal[1], goal[2])) {
                dashed.color = GOLD; dashed.alpha = 220; dashed.strokeWidth = 1.4f * d
                c.drawLine(ax, ay, q.x, q.y, dashed)
            }
        }
        val sc = focal / dist.toFloat().coerceAtLeast(1f)
        val want = 110f * d / sc.coerceAtLeast(1e-8f)
        val steps = doubleArrayOf(5e4, 1e5, 2e5, 5e5, 1e6, 2e6, 5e6, 1e7, 2e7, 5e7, 1e8)
        var step = steps.last()
        for (s in steps) if (s >= want * 0.65) { step = s; break }
        val bw = (step * sc).toFloat().coerceAtMost(w * 0.34f)
        val bx = 18 * d; val byy = 108 * d
        ring.color = CYAN; ring.alpha = 200; ring.strokeWidth = 1.3f * d
        c.drawLine(bx, byy, bx + bw, byy, ring)
        c.drawLine(bx, byy - 4 * d, bx, byy + 1, ring)
        c.drawLine(bx + bw, byy - 4 * d, bx + bw, byy + 1, ring)
        mono.alpha = 200; mono.textSize = 9 * d; mono.color = Color.rgb(205, 240, 255)
        c.drawText(Units.dist(step), bx, byy - 6 * d, mono)
        mono.alpha = 170; mono.textSize = 10 * d
        c.drawText(placeLine, 18 * d, 128 * d, mono)
        val worlds = sys.planets.count { !it.moon }
        val moons = sys.planets.count { it.moon }
        val sub = buildString {
            append(sys.starLabel.uppercase()); append("  ·  "); append(worlds)
            append(if (worlds == 1) " WORLD" else " WORLDS")
            if (moons > 0) append("  ·  $moons MOONS")
            if (sys.giants.size > 1) append("  ·  ${sys.giants.size} GAS GIANTS")
            else if (sys.giant != null) append("  ·  GAS GIANT")
            if (sys.belt != null || sys.kuiper != null) append("  ·  METEOR BELT")
            if (sys.meteors != null) append("  ·  METEORS")
            if (Leviathans.has(sys.index)) append("  ·  LEVIATHAN")
        }
        bar(c, d, w, 2, sys.name.uppercase(), sub, centre = true)
        when (planetSel) {
            in sys.planets.indices -> {
                val p = sys.planets[planetSel]
                val kind = (if (p.moon) "MOON · " else "") + p.kind.name + if (p.rings) " · RINGS" else ""
                val extra = if (p.moon && p.parent in sys.planets.indices) "Orbits ${sys.planets[p.parent].name}" else ""
                card(c, d, w, h, p.name, kind, hypot(p.x, hypot(p.y, p.z)), extra, away, you, planetSel, tracked, onCourse, aimNav)
            }
            -2 -> sys.giant?.let { g ->
                card(c, d, w, h, g.name, if (g.rings) "GAS GIANT · RINGS" else "GAS GIANT", hypot(g.x, hypot(g.y, g.z)), "No ground to land on", away, you, Game.NAV_GIANT, tracked, onCourse, aimNav)
            }
            in -40..-21 -> {
                val i = -planetSel - 20
                sys.giants.getOrNull(i)?.let { g ->
                    card(c, d, w, h, g.name, if (g.rings) "GAS GIANT · RINGS" else "GAS GIANT", hypot(g.x, hypot(g.y, g.z)), "No ground to land on", away, you, Game.NAV_GIANT + i, tracked, onCourse, aimNav)
                }
            }
            -3 -> if (you && stName.isNotEmpty()) card(c, d, w, h, stName, "TRADE STATION", hypot(stX, hypot(stY, stZ)), "Dock to trade", away, you, Game.NAV_STATION, tracked, onCourse, aimNav)
            -4 -> if (sys.starKind == Galaxy.STAR_HOLE) card(c, d, w, h, if (sys.rift) "The Rift" else "Black hole", if (sys.rift) "THE WAY ON" else "BLACK HOLE", 0.0, if (sys.rift) "No way back" else "Its pull grows as you close in", away, you, Game.NAV_HOLE, tracked, onCourse, aimNav)
            -5 -> Highways.mouth(sys.index)?.let { m ->
                card(c, d, w, h, "Wormhole", "FLY THROUGH", hypot(m.x, hypot(m.y, m.z)), "Comes out at ${Galaxy.name(m.other)}. Fly back the same way.", away, you, Game.NAV_WORM, tracked, onCourse, aimNav)
            }
            -6 -> if (Leviathans.has(sys.index)) {
                val a = Leviathans.anchor(sys.index)
                card(c, d, w, h, "Leviathan", "NEUTRAL", hypot(a.x, hypot(a.y, a.z)), "It will not attack you. The teal line leads to it.", away, you, Game.NAV_LEVI, tracked, onCourse, aimNav)
            }
        }
    }

    private val sysView = MapCam.View()
    private val sysP = MapCam.P()

    private fun rgbOf(f: FloatArray) = Color.rgb((f[0] * 255f).toInt().coerceIn(0, 255), (f[1] * 255f).toInt().coerceIn(0, 255), (f[2] * 255f).toInt().coerceIn(0, 255))

    /** This world's own ground, not a generic swatch: sea and land mixed the way the planet is. */
    private fun planetTint(p: PlanetSpec): Int {
        val land = p.low; val sea = if (p.kind == Kind.OCEAN || p.kind == Kind.LUSH) p.shallow else p.high
        val k = if (p.kind == Kind.OCEAN) 0.65f else 0.35f
        return Color.rgb(
            ((land[0] * (1f - k) + sea[0] * k) * 255f).toInt().coerceIn(0, 255),
            ((land[1] * (1f - k) + sea[1] * k) * 255f).toInt().coerceIn(0, 255),
            ((land[2] * (1f - k) + sea[2] * k) * 255f).toInt().coerceIn(0, 255))
    }

    /** A stripe across a gas giant so the two colours of its clouds both show. */
    private fun band(c: Canvas, x: Float, y: Float, rad: Float, rgb: Int) {
        ring.color = rgb; ring.alpha = 160; ring.strokeWidth = (rad * 0.16f).coerceIn(1f, rad * 0.22f)
        c.drawOval(x - rad * 0.92f, y - rad * 0.08f, x + rad * 0.92f, y + rad * 0.22f, ring)
        ring.alpha = 110
        c.drawOval(x - rad * 0.7f, y + rad * 0.28f, x + rad * 0.7f, y + rad * 0.48f, ring)
    }

    /** An orbit, a circle tipped by the world's own height, drawn in the same view as the planets. */
    private fun orbitRing(c: Canvas, v: MapCam.View, focal: Float, w: Float, h: Float, radius: Double, lift: Double, color: Int, d: Float) {
        ring.color = color; ring.strokeWidth = 1.1f * d
        path.reset()
        var on = false
        val p = sysP
        for (i in 0..48) {
            val a = i / 48.0 * 6.283185307
            val x = kotlin.math.cos(a) * radius; val z = kotlin.math.sin(a) * radius
            val y = lift * kotlin.math.cos(a)
            if (!MapCam.project(v, x, y, z, focal, w, h, p).let { p.ok }) { on = false; continue }
            if (!on) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            on = true
        }
        c.drawPath(path, ring)
    }

    /** A world's rings, in their own plane, so they tip as you turn the map. */
    private fun drawWorldRing(c: Canvas, v: MapCam.View, focal: Float, w: Float, h: Float, cx: Double, cy: Double, cz: Double, inner: Double, outer: Double, nrm: DoubleArray, color: Int, d: Float) {
        var ax = nrm.getOrElse(0) { 0.0 }; var ay = nrm.getOrElse(1) { 1.0 }; var az = nrm.getOrElse(2) { 0.0 }
        val nl = kotlin.math.sqrt(ax * ax + ay * ay + az * az)
        if (nl < 1e-6) { ax = 0.0; ay = 1.0; az = 0.0 } else { ax /= nl; ay /= nl; az /= nl }
        var tx = ay; var ty = -ax; var tz = 0.0
        var tl = kotlin.math.sqrt(tx * tx + ty * ty + tz * tz)
        if (tl < 1e-4) { tx = 0.0; ty = az; tz = -ay; tl = kotlin.math.sqrt(ty * ty + tz * tz) }
        tx /= tl; ty /= tl; tz /= tl
        val bx = ay * tz - az * ty; val by = az * tx - ax * tz; val bz = ax * ty - ay * tx
        ring.color = color; ring.alpha = 180; ring.strokeWidth = 1.3f * d
        for (rad in doubleArrayOf(inner, outer)) {
            path.reset(); var on = false; val p = sysP
            for (i in 0..40) {
                val a = i / 40.0 * 6.283185307
                val ca = kotlin.math.cos(a); val sa = kotlin.math.sin(a)
                val x = cx + (tx * ca + bx * sa) * rad
                val y = cy + (ty * ca + by * sa) * rad
                val z = cz + (tz * ca + bz * sa) * rad
                if (!MapCam.project(v, x, y, z, focal, w, h, p).let { p.ok }) { on = false; continue }
                if (!on) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                on = true
            }
            c.drawPath(path, ring)
        }
    }

    private fun trackPoint(sys: StarSystem, code: Int, stX: Double, stY: Double, stZ: Double, station: Boolean): DoubleArray? = when (code) {
        Game.NAV_STATION -> if (station) doubleArrayOf(stX, stY, stZ) else null
        in Game.NAV_GIANT until Game.NAV_GIANT + 8 -> sys.giants.getOrNull(code - Game.NAV_GIANT)?.let { doubleArrayOf(it.x, it.y, it.z) }
        Game.NAV_HOLE -> if (sys.starKind == Galaxy.STAR_HOLE) doubleArrayOf(0.0, 0.0, 0.0) else null
        Game.NAV_WORM -> Highways.mouth(sys.index)?.let { doubleArrayOf(it.x, it.y, it.z) }
        Game.NAV_LEVI -> if (Leviathans.has(sys.index)) Leviathans.anchor(sys.index).let { doubleArrayOf(it.x, it.y, it.z) } else null
        in sys.planets.indices -> sys.planets[code].let { doubleArrayOf(it.x, it.y, it.z) }
        else -> null
    }

    private fun card(c: Canvas, d: Float, w: Float, h: Float, name: String, kindLine: String, distM: Double, extra: String, away: String, you: Boolean, code: Int, tracked: Int, onCourse: Boolean, aimNav: Int) {
        val cw = 286 * d
        val ch = (168 + (if (extra.isNotEmpty()) 17 else 0) + (if (away.isNotEmpty()) 17 else 0)) * d
        val foot = 156 * d
        val r = RectF(w - cw - 16 * d, max(96 * d, h - ch - foot), w - 16 * d, h - foot)
        panel(c, d, r)
        var y = r.top + 28 * d
        title.textSize = 18 * d
        title.color = Color.WHITE
        c.drawText(fit(title, name.uppercase(), cw - 32 * d), r.left + 16 * d, y, title)
        y += 20 * d
        mono.alpha = 210
        mono.textSize = 10 * d
        mono.color = Color.rgb(205, 240, 255)
        c.drawText(kindLine.uppercase(), r.left + 16 * d, y, mono)
        y += 18 * d
        body.alpha = 230
        body.textSize = 12.5f * d
        body.color = Color.rgb(225, 235, 248)
        c.drawText(if (distM < 1.0) "The heart of the system" else "${Units.dist(distM)} from the star", r.left + 16 * d, y, body)
        y += 17 * d
        if (extra.isNotEmpty()) { c.drawText(extra, r.left + 16 * d, y, body); y += 17 * d }
        if (away.isNotEmpty()) { c.drawText(away, r.left + 16 * d, y, body); y += 17 * d }
        val on = if (you) tracked == code else onCourse && aimNav == code
        body.alpha = 210
        c.drawText(if (you) "PULSE flies you there" else "Track it once you arrive", r.left + 16 * d, y, body)
        courseR.set(r.left + 16 * d, r.bottom - 50 * d, r.right - 16 * d, r.bottom - 14 * d)
        button(c, d, courseR, if (on) "CLEAR COURSE" else "SET COURSE", true, true)
    }

    private fun diamond(c: Canvas, x: Float, y: Float, r: Float) {
        path.reset()
        path.moveTo(x, y - r)
        path.lineTo(x + r, y)
        path.lineTo(x, y + r)
        path.lineTo(x - r, y)
        path.close()
        c.drawPath(path, fill)
    }

    /** The sky behind the system chart: a starfield and a faint band, painted once. It drifts a little as you pan. */
    private fun backdrop(c: Canvas, w: Float, h: Float, yaw: Double, pitch: Double) {
        val bmp = skyBitmap ?: paintSky().also { skyBitmap = it }
        val k = max(w / bmp.width, h / bmp.height) * 1.45f
        val bw = bmp.width * k
        val bh = bmp.height * k
        val driftX = (kotlin.math.sin(yaw) * bw * 0.08).toFloat()
        val driftY = (kotlin.math.sin(pitch) * bh * 0.06).toFloat()
        val left = (w - bw) / 2f - driftX.coerceIn(-bw * 0.12f, bw * 0.12f)
        val top = (h - bh) / 2f - driftY.coerceIn(-bh * 0.12f, bh * 0.12f)
        skyRect.set(left, top, left + bw, top + bh)
        skyPaint.alpha = 255
        c.drawBitmap(bmp, null, skyRect, skyPaint)
        fill.shader = RadialGradient(w / 2f, h / 2f, max(w, h) * 0.78f,
            intArrayOf(Color.TRANSPARENT, Color.argb(110, 1, 2, 8)),
            floatArrayOf(0.42f, 1f), Shader.TileMode.CLAMP)
        fill.alpha = 255
        c.drawRect(0f, 0f, w, h, fill)
        fill.shader = null
    }

    private fun paintSky(): Bitmap {
        val w = 640
        val h = 640
        val rng = Rng(0x5A11F1E1)
        val px = IntArray(w * h)
        for (y in 0 until h) {
            val ny = y / (h - 1f) - 0.5f
            for (x in 0 until w) {
                val nx = x / (w - 1f) - 0.5f
                val v = nx * nx + ny * ny
                val lane = kotlin.math.exp(-((ny - nx * 0.18f) * (ny - nx * 0.18f)) / 0.012f)
                val rr = (5 + 8 * (1f - v) + 22 * lane).toInt()
                val gg = (7 + 12 * (1f - v) + 18 * lane).toInt()
                val bb = (16 + 26 * (1f - v) + 16 * lane).toInt()
                px[y * w + x] = Color.rgb(rr.coerceIn(0, 255), gg.coerceIn(0, 255), bb.coerceIn(0, 255))
            }
        }
        fun blend(x: Int, y: Int, ar: Int, ag: Int, ab: Int, a: Float) {
            if (x !in 0 until w || y !in 0 until h) return
            val o = px[y * w + x]
            val nr = (Color.red(o) * (1f - a) + ar * a).toInt()
            val ng = (Color.green(o) * (1f - a) + ag * a).toInt()
            val nb = (Color.blue(o) * (1f - a) + ab * a).toInt()
            px[y * w + x] = Color.rgb(nr.coerceIn(0, 255), ng.coerceIn(0, 255), nb.coerceIn(0, 255))
        }
        repeat(900) {
            val x = rng.int(w)
            val y = rng.int(h)
            val bright = rng.f()
            val mag = when {
                bright > 0.985f -> 235
                bright > 0.94f -> 160
                bright > 0.75f -> 90
                else -> 48
            }
            val warm = rng.f()
            val rr = mag
            val gg = (mag * (0.86f + warm * 0.14f)).toInt()
            val bb = (mag * (0.78f + (1f - warm) * 0.22f)).toInt()
            blend(x, y, rr, gg, bb, 1f)
            if (bright > 0.97f) {
                val a = 0.35f
                blend(x - 1, y, rr, gg, bb, a); blend(x + 1, y, rr, gg, bb, a)
                blend(x, y - 1, rr, gg, bb, a); blend(x, y + 1, rr, gg, bb, a)
            }
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    /** A soft coloured cloud, brightest a little off centre, fading out. */
    private fun wash(c: Canvas, x: Float, y: Float, r: Float, rgb: Int, alpha: Int) {
        if (r < 2f) return
        val rr = Color.red(rgb); val gg = Color.green(rgb); val bb = Color.blue(rgb)
        fill.alpha = 255
        fill.shader = RadialGradient(x - r * 0.18f, y - r * 0.14f, r,
            intArrayOf(Color.argb(alpha, (rr + 40).coerceAtMost(255), (gg + 30).coerceAtMost(255), (bb + 20).coerceAtMost(255)), Color.argb((alpha * 0.45f).toInt(), rr, gg, bb), Color.argb(0, rr, gg, bb)),
            floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, fill)
        fill.shader = null
    }

    /** A world: a pale atmosphere, then a disc lit from the upper left. */
    private fun world(c: Canvas, x: Float, y: Float, rad: Float, rgb: Int, air: Boolean) {
        val rr = Color.red(rgb); val gg = Color.green(rgb); val bb = Color.blue(rgb)
        if (air) {
            fill.shader = null
            fill.color = Color.argb(64, (rr + 70).coerceAtMost(255), (gg + 80).coerceAtMost(255), (bb + 100).coerceAtMost(255))
            c.drawCircle(x, y, rad * 1.16f, fill)
        }
        val hi = Color.rgb((rr + 60).coerceAtMost(255), (gg + 52).coerceAtMost(255), (bb + 36).coerceAtMost(255))
        val sh = Color.rgb((rr * 0.22f).toInt(), (gg * 0.22f).toInt(), (bb * 0.28f).toInt())
        fill.shader = RadialGradient(x - rad * 0.34f, y - rad * 0.38f, rad * 1.45f, intArrayOf(hi, rgb, sh), floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, rad, fill)
        fill.shader = null
    }

    /** Stones in a ring of [radius], straying by [band]. [flat] squashes it, so a planetary ring reads edge-on. */
    private fun rocks(c: Canvas, x: Float, y: Float, radius: Float, band: Float, seed: Long, n: Int, dot: Float, rgb: Int, flat: Float = 1f) {
        if (radius < 2f) return
        val rng = Rng(seed)
        val rr = Color.red(rgb); val gg = Color.green(rgb); val bb = Color.blue(rgb)
        fill.shader = null
        for (i in 0 until n) {
            val a = rng.f() * 6.2831855f
            val t = radius + (rng.f() - 0.5f) * band
            val k = 0.6f + rng.f() * 0.42f
            fill.color = Color.argb(205, (rr * k).toInt().coerceIn(0, 255), (gg * k).toInt().coerceIn(0, 255), (bb * k).toInt().coerceIn(0, 255))
            c.drawCircle(x + cos(a) * t, y + sin(a) * t * flat, (0.5f + rng.f() * 0.85f) * dot, fill)
        }
    }

    fun hit(x: Float, y: Float, d: Float): Int {
        var best = -999
        var bd = 28 * d
        for (h in hits) {
            val dd = hypot(h.sx - x, h.sy - y)
            if (dd < bd) { bd = dd; best = h.planet }
        }
        return best
    }

    private fun kindColor(k: Kind) = when (k) {
        Kind.LUSH -> Color.rgb(110, 200, 110)
        Kind.OCEAN -> Color.rgb(80, 150, 230)
        Kind.DESERT -> Color.rgb(225, 190, 120)
        Kind.FROZEN -> Color.rgb(200, 230, 245)
        Kind.VOLCANIC -> Color.rgb(240, 100, 60)
        Kind.BARREN -> Color.rgb(150, 145, 140)
        Kind.EXOTIC -> Color.rgb(225, 120, 230)
        Kind.TOXIC -> Color.rgb(190, 225, 70)
        Kind.SCORCHED -> Color.rgb(200, 80, 40)
        Kind.MARSH -> Color.rgb(90, 140, 70)
        Kind.FUNGAL -> Color.rgb(170, 90, 190)
        Kind.GLACIAL -> Color.rgb(160, 220, 235)
    }

    private fun panel(c: Canvas, d: Float, r: RectF) {
        val k = 12 * d
        path.reset()
        path.moveTo(r.left + k, r.top)
        path.lineTo(r.right, r.top)
        path.lineTo(r.right, r.bottom - k)
        path.lineTo(r.right - k, r.bottom)
        path.lineTo(r.left, r.bottom)
        path.lineTo(r.left, r.top + k)
        path.close()
        fill.color = Color.argb(232, 6, 14, 28)
        fill.alpha = 232
        c.drawPath(path, fill)
        ring.color = CYAN
        ring.alpha = 140
        ring.strokeWidth = 1.2f * d
        c.drawPath(path, ring)
    }

    private fun button(c: Canvas, d: Float, r: RectF, label: String, on: Boolean, gold: Boolean) {
        val col = if (gold) GOLD else CYAN
        val k = 7 * d
        path.reset()
        path.moveTo(r.left + k, r.top)
        path.lineTo(r.right, r.top)
        path.lineTo(r.right, r.bottom - k)
        path.lineTo(r.right - k, r.bottom)
        path.lineTo(r.left, r.bottom)
        path.lineTo(r.left, r.top + k)
        path.close()
        fill.color = Color.argb(150, 6, 14, 28)
        c.drawPath(path, fill)
        ring.color = col
        ring.alpha = if (on) 230 else 90
        ring.strokeWidth = 1.3f * d
        c.drawPath(path, ring)
        mono.textAlign = Paint.Align.CENTER
        mono.textSize = 11 * d
        mono.color = col
        mono.alpha = if (on) 255 else 120
        c.drawText(label, r.centerX(), r.centerY() + 4 * d, mono)
        mono.textAlign = Paint.Align.LEFT
        mono.color = Color.rgb(205, 240, 255)
    }

    private fun brackets(c: Canvas, d: Float, x: Float, y: Float, r: Float) {
        ring.color = CYAN
        ring.alpha = 255
        ring.strokeWidth = 1.6f * d
        val k = r * 0.45f
        for (sx in intArrayOf(-1, 1)) for (sy in intArrayOf(-1, 1)) {
            c.drawLine(x + sx * r, y + sy * r, x + sx * (r - k), y + sy * r, ring)
            c.drawLine(x + sx * r, y + sy * r, x + sx * r, y + sy * (r - k), ring)
        }
    }
}
