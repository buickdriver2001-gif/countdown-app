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
     * The solar system, looked down on, dragged and pinched like the galaxy map.
     * [camX], [camZ] are the point at the middle of the screen (metres) and [sc] is pixels per metre.
     * [tracked] is the ship's target in this system (a planet index, or a [Game] nav code); -1 if none.
     * [aimNav] is the planet to track once a course to another system arrives.
     */
    fun drawSystem(
        c: Canvas, w: Float, h: Float, d: Float, sys: StarSystem,
        you: Boolean, planetSel: Int, onCourse: Boolean, tracked: Int, aimNav: Int,
        shipX: Double, shipY: Double, shipZ: Double, stX: Double, stZ: Double, stName: String,
        camX: Double, camZ: Double, sc: Float, away: String,
    ) {
        paints(d)
        hits.clear()
        courseR.setEmpty()
        fill.style = Paint.Style.FILL
        fill.shader = null
        backdrop(c, w, h, camX, camZ, sc)
        val scol0 = sys.starColor
        fill.color = Color.argb(36, (scol0[0] * 255).toInt().coerceIn(0, 255), (scol0[1] * 255).toInt().coerceIn(0, 255), (scol0[2] * 255).toInt().coerceIn(0, 255))
        c.drawRect(0f, 0f, w, h, fill)
        fun X(x: Double) = w / 2f + ((x - camX) * sc).toFloat()
        fun Y(z: Double) = h / 2f + ((z - camZ) * sc).toFloat()
        fun seen(x: Float, y: Float) = x > -40 * d && x < w + 40 * d && y > 70 * d && y < h - 28 * d

        sys.nebula?.let { n ->
            wash(c, X(n.x), Y(n.z), (n.radius * sc).toFloat().coerceAtMost(min(w, h) * 0.7f),
                Color.rgb((n.colA[0] * 255).toInt().coerceIn(0, 255), (n.colA[1] * 255).toInt().coerceIn(0, 255), (n.colA[2] * 255).toInt().coerceIn(0, 255)), 70)
            wash(c, X(n.x + n.radius * 0.2), Y(n.z - n.radius * 0.12), (n.radius * sc * 0.55f).toFloat().coerceAtMost(min(w, h) * 0.4f),
                Color.rgb((n.colB[0] * 255).toInt().coerceIn(0, 255), (n.colB[1] * 255).toInt().coerceIn(0, 255), (n.colB[2] * 255).toInt().coerceIn(0, 255)), 50)
        }
        for (b in listOfNotNull(sys.belt, sys.kuiper)) {
            val br = (b.radius * sc).toFloat()
            dashed.color = Color.rgb(196, 176, 140)
            dashed.alpha = 90
            dashed.strokeWidth = (b.halfWidth * 2 * sc).toFloat().coerceIn(1.4f * d, 36f * d)
            c.drawCircle(X(0.0), Y(0.0), br, dashed)
            if (dashed.strokeWidth > 4f * d && br < max(w, h) * 1.6f) rocks(c, X(0.0), Y(0.0), br, dashed.strokeWidth * 0.7f, b.seed, 56, d, Color.rgb(210, 186, 150))
        }
        sys.meteors?.let { m ->
            val mx = X(m.x); val my = Y(m.z)
            val rad = (m.radius * sc).toFloat().coerceAtMost(min(w, h) * 0.34f)
            wash(c, mx, my, rad, Color.rgb(170, 120, 70), 90)
            if (rad > 14f * d) rocks(c, mx, my, rad * 0.55f, rad * 0.9f, m.seed, 42, d, Color.rgb(214, 168, 112), 0.78f)
            if (seen(mx, my) && rad > 10f * d) {
                mono.alpha = 180; mono.textSize = 8.5f * d; mono.color = Color.rgb(230, 190, 140)
                c.drawText("METEOR FIELD", mx + 8 * d, my - rad * 0.15f, mono)
            }
        }
        for (cl in sys.dust) {
            val rad = (cl.radius * sc).toFloat()
            if (rad < 10f * d) continue
            val dx = X(cl.x); val dy = Y(cl.z)
            val cap = min(w, h) * 0.42f
            wash(c, dx, dy, rad.coerceAtMost(cap), Color.rgb((cl.colA[0] * 255).toInt().coerceIn(30, 230), (cl.colA[1] * 255).toInt().coerceIn(30, 230), (cl.colA[2] * 255).toInt().coerceIn(30, 230)), 78)
            wash(c, dx + rad * 0.22f, dy - rad * 0.16f, (rad * 0.62f).coerceAtMost(cap),
                Color.rgb((cl.colB[0] * 255).toInt().coerceIn(20, 210), (cl.colB[1] * 255).toInt().coerceIn(20, 210), (cl.colB[2] * 255).toInt().coerceIn(20, 210)), 55)
        }
        ring.color = CYAN
        ring.strokeWidth = 1f * d
        val span = max(w, h)
        // An orbit only while it still reads as a ring. Zoomed in, it would be one stray line across the world.
        for (p in sys.planets) if (!p.moon) {
            val r = hypot(p.x, p.z).toFloat() * sc
            if (r < 8f * d || r > span * 2.6f) continue
            ring.alpha = (70 * (1f - ((r / span - 0.7f) / 1.9f).coerceIn(0f, 1f))).toInt().coerceAtLeast(16)
            c.drawCircle(X(0.0), Y(0.0), r, ring)
        }
        sys.giant?.let { g ->
            val r = hypot(g.x, g.z).toFloat() * sc
            if (r >= 8f * d && r <= span * 2.6f) {
                ring.alpha = 50
                c.drawCircle(X(0.0), Y(0.0), r, ring)
            }
        }

        val scol = sys.starColor
        val starRgb = Color.rgb((scol[0] * 255).toInt().coerceIn(0, 255), (scol[1] * 255).toInt().coerceIn(0, 255), (scol[2] * 255).toInt().coerceIn(0, 255))
        val starR = if (sys.starKind == Galaxy.STAR_HOLE) 9 * d else 11 * d
        val sx0 = X(0.0); val sy0 = Y(0.0)
        ring.color = Color.argb(36, 180, 210, 230); ring.strokeWidth = 1f * d
        if (sx0 > -w && sx0 < w * 2 && sy0 > -h && sy0 < h * 2) {
            c.drawLine(sx0 - w, sy0, sx0 + w, sy0, ring)
            c.drawLine(sx0, sy0 - h, sx0, sy0 + h, ring)
        }
        if (sys.starKind == Galaxy.STAR_HOLE) {
            wash(c, sx0, sy0, starR * 4.2f, Color.rgb(120, 70, 255), 140)
            ring.color = Color.rgb(210, 180, 255); ring.alpha = 200; ring.strokeWidth = 1.6f * d
            c.drawCircle(sx0, sy0, starR * 1.15f, ring)
            fill.shader = null; fill.color = Color.BLACK; fill.alpha = 255
            c.drawCircle(sx0, sy0, starR * 0.62f, fill)
            hits.add(Hit(sx0, sy0, starR + 8 * d, -4))
            if (planetSel == -4) brackets(c, d, sx0, sy0, starR + 8 * d)
        } else {
            wash(c, sx0, sy0, starR * 6.2f, starRgb, 210)
            fill.shader = null; fill.color = Color.rgb(255, 248, 230); fill.alpha = 255
            c.drawCircle(sx0, sy0, starR * 0.42f, fill)
        }

        for ((i, p) in sys.planets.withIndex()) {
            val real = (p.radius * sc).toFloat()
            val rad = real.coerceIn(4.4f * d, min(w, h) * 0.46f)
            var px = X(p.x); var py = Y(p.z)
            if (p.moon && p.parent in sys.planets.indices) {
                val par = sys.planets[p.parent]
                val qx = X(par.x); val qy = Y(par.z)
                val orbitR = hypot(p.x - par.x, p.z - par.z).toFloat() * sc
                var dx = px - qx; var dy = py - qy
                val len = hypot(dx, dy)
                val want = rad + 14f * d
                if (orbitR > 12f * d && orbitR < span * 0.42f && len + 1f >= want) {
                    ring.color = Color.argb(90, 170, 210, 230); ring.strokeWidth = 1f * d
                    c.drawCircle(qx, qy, orbitR, ring)
                }
                if (len < want) {
                    if (len < 0.5f) { dx = want; dy = 0f } else { val k = want / len; dx *= k; dy *= k }
                    px = qx + dx; py = qy + dy
                }
            }
            if (!seen(px, py) && i != planetSel) {
                hits.add(Hit(px, py, rad + 6 * d, i))
                continue
            }
            val body = kindColor(p.kind)
            world(c, px, py, rad, body, !p.moon || rad > 8f * d)
            if (p.rings) {
                val rc = Color.argb(220, (Color.red(body) + 40).coerceAtMost(255), (Color.green(body) + 40).coerceAtMost(255), (Color.blue(body) + 40).coerceAtMost(255))
                ring.color = rc
                ring.strokeWidth = (1.1f * d).coerceAtLeast(rad * 0.08f).coerceAtMost(3.2f * d)
                c.drawOval(px - rad * 2.15f, py - rad * 0.42f, px + rad * 2.15f, py + rad * 0.42f, ring)
                c.drawOval(px - rad * 1.55f, py - rad * 0.28f, px + rad * 1.55f, py + rad * 0.28f, ring)
                if (rad > 11f * d) rocks(c, px, py, rad * 1.85f, rad * 0.35f, p.seed xor 0x51L, 16, d * 0.65f, rc, 0.22f)
            }
            hits.add(Hit(px, py, rad + 6 * d, i))
            if (i == planetSel) brackets(c, d, px, py, rad + 7 * d)
            val detailed = real > 7f * d || i == planetSel
            if (!p.moon || detailed) {
                mono.alpha = 210
                mono.textSize = 9f * d
                mono.color = Color.rgb(205, 240, 255)
                if (py > 74 * d && py < h - 40 * d) c.drawText(p.name.uppercase(), px + rad + 4 * d, py + 3 * d, mono)
                if (detailed && !p.moon && py + 14 * d < h - 36 * d) {
                    mono.alpha = 150
                    mono.textSize = 8f * d
                    c.drawText(Units.dist(hypot(p.x, p.z)), px + rad + 4 * d, py + 14 * d, mono)
                }
            }
        }
        sys.giant?.let { g ->
            val gx = X(g.x); val gy = Y(g.z)
            val rad = (g.radius * sc).toFloat().coerceIn(7f * d, min(w, h) * 0.46f)
            val gc = Color.rgb((g.colA[0] * 255).toInt().coerceIn(0, 255), (g.colA[1] * 255).toInt().coerceIn(0, 255), (g.colA[2] * 255).toInt().coerceIn(0, 255))
            world(c, gx, gy, rad, gc, true)
            if (g.rings) {
                val rc = Color.argb(210, (Color.red(gc) + 30).coerceAtMost(255), (Color.green(gc) + 30).coerceAtMost(255), (Color.blue(gc) + 30).coerceAtMost(255))
                ring.color = rc
                ring.strokeWidth = (1.2f * d).coerceAtLeast(rad * 0.05f).coerceAtMost(3.4f * d)
                c.drawOval(gx - rad * 1.85f, gy - rad * 0.38f, gx + rad * 1.85f, gy + rad * 0.38f, ring)
                c.drawOval(gx - rad * 2.35f, gy - rad * 0.5f, gx + rad * 2.35f, gy + rad * 0.5f, ring)
                if (rad > 12f * d) rocks(c, gx, gy, rad * 2.05f, rad * 0.4f, g.seed.toLong(), 20, d * 0.75f, rc, 0.24f)
            }
            hits.add(Hit(gx, gy, rad + 6 * d, -2))
            if (planetSel == -2) brackets(c, d, gx, gy, rad + 8 * d)
            if (seen(gx, gy)) {
                mono.alpha = 210; mono.textSize = 9f * d; mono.color = Color.rgb(205, 240, 255)
                c.drawText(g.name.uppercase(), gx + rad + 4 * d, gy + 3 * d, mono)
            }
        }
        if (you && stName.isNotEmpty()) {
            val tx = X(stX); val ty = Y(stZ)
            fill.color = GOLD
            diamond(c, tx, ty, 5.5f * d)
            hits.add(Hit(tx, ty, 12 * d, -3))
            if (planetSel == -3) brackets(c, d, tx, ty, 12 * d)
            if (seen(tx, ty)) {
                mono.alpha = 220; mono.textSize = 8.5f * d; mono.color = GOLD
                c.drawText(stName.uppercase(), tx + 10 * d, ty + 3 * d, mono)
            }
        }
        val goal = trackPoint(sys, if (you) tracked else if (onCourse) aimNav else -1, stX, stZ, you && stName.isNotEmpty())
        if (you && goal != null) {
            dashed.color = GOLD; dashed.alpha = 220; dashed.strokeWidth = 1.4f * d
            c.drawLine(X(shipX), Y(shipZ), X(goal.first), Y(goal.second), dashed)
        }
        var place = "Tap a world, then set a course"
        if (you) {
            val ux = X(shipX); val uy = Y(shipZ)
            fun dist3(x: Double, y: Double, z: Double) = hypot(shipX - x, hypot(shipY - y, shipZ - z))
            var best = dist3(0.0, 0.0, 0.0)
            var bname = "THE STAR"
            var bx = 0.0; var bz = 0.0
            fun consider(x: Double, y: Double, z: Double, name: String) {
                val dd = dist3(x, y, z)
                if (dd < best) { best = dd; bname = name; bx = x; bz = z }
            }
            for (pl in sys.planets) consider(pl.x, pl.y, pl.z, pl.name)
            sys.giant?.let { g -> consider(g.x, g.y, g.z, g.name) }
            val at = bname != "THE STAR" && hypot(ux - X(bx), uy - Y(bz)) < 18f * d
            val fromStar = Units.dist(dist3(0.0, 0.0, 0.0)) + " FROM THE STAR"
            place = if (bname == "THE STAR") "YOU  \u00b7  $fromStar"
                else if (at) "YOU  \u00b7  AT ${bname.uppercase()}  \u00b7  $fromStar"
                else "YOU  \u00b7  ${Units.dist(best)} FROM ${bname.uppercase()}  \u00b7  $fromStar"
            ring.color = Color.WHITE; ring.alpha = 255; ring.strokeWidth = 1.6f * d
            c.drawCircle(ux, uy, 7f * d, ring)
            c.drawCircle(ux, uy, 3.2f * d, ring)
            fill.shader = null; fill.color = Color.WHITE; fill.alpha = 255
            c.drawCircle(ux, uy, 1.6f * d, fill)
            c.drawLine(ux - 12f * d, uy, ux - 8f * d, uy, ring)
            c.drawLine(ux + 8f * d, uy, ux + 12f * d, uy, ring)
            c.drawLine(ux, uy - 12f * d, ux, uy - 8f * d, ring)
            c.drawLine(ux, uy + 8f * d, ux, uy + 12f * d, ring)
            if (seen(ux, uy)) {
                mono.alpha = 230; mono.textSize = 8.5f * d; mono.color = Color.WHITE
                c.drawText("YOU", ux + 8 * d, uy - 6 * d, mono)
            }
        }

        val want = 110f * d / sc.coerceAtLeast(1e-8f)
        val steps = doubleArrayOf(5e4, 1e5, 2e5, 5e5, 1e6, 2e6, 5e6, 1e7, 2e7, 5e7, 1e8)
        var step = steps.last()
        for (s in steps) if (s >= want * 0.65) { step = s; break }
        val bw = (step * sc).toFloat().coerceAtMost(w * 0.4f)
        val bx = 18 * d; val byy = h - 36 * d
        ring.color = CYAN; ring.alpha = 200; ring.strokeWidth = 1.3f * d
        c.drawLine(bx, byy, bx + bw, byy, ring)
        c.drawLine(bx, byy - 4 * d, bx, byy + 1, ring)
        c.drawLine(bx + bw, byy - 4 * d, bx + bw, byy + 1, ring)
        mono.alpha = 200; mono.textSize = 9 * d; mono.color = Color.rgb(205, 240, 255)
        c.drawText(Units.dist(step), bx, byy - 6 * d, mono)
        mono.alpha = 140; mono.textSize = 10 * d
        c.drawText(place, 18 * d, h - 16 * d, mono)

        val worlds = sys.planets.count { !it.moon }
        val moons = sys.planets.count { it.moon }
        val sub = buildString {
            append(sys.starLabel.uppercase())
            append("  \u00b7  ")
            append(worlds)
            append(if (worlds == 1) " WORLD" else " WORLDS")
            if (moons > 0) append("  \u00b7  $moons MOONS")
            if (sys.giant != null) append("  \u00b7  GAS GIANT")
            if (sys.belt != null || sys.kuiper != null) append("  \u00b7  METEOR BELT")
            if (sys.meteors != null) append("  \u00b7  METEORS")
        }
        bar(c, d, w, 2, sys.name.uppercase(), sub, centre = true)

        when (planetSel) {
            in sys.planets.indices -> {
                val p = sys.planets[planetSel]
                val kind = (if (p.moon) "MOON \u00b7 " else "") + p.kind.name + if (p.rings) " \u00b7 RINGS" else ""
                val extra = if (p.moon && p.parent in sys.planets.indices) "Orbits ${sys.planets[p.parent].name}" else ""
                card(c, d, w, h, p.name, kind, hypot(p.x, p.z), extra, away, you, planetSel, tracked, onCourse, aimNav)
            }
            -2 -> sys.giant?.let { g ->
                card(c, d, w, h, g.name, if (g.rings) "GAS GIANT \u00b7 RINGS" else "GAS GIANT", hypot(g.x, g.z), "No ground to land on", away, you, Game.NAV_GIANT, tracked, onCourse, aimNav)
            }
            -3 -> if (you && stName.isNotEmpty()) card(c, d, w, h, stName, "TRADE STATION", hypot(stX, stZ), "Dock to trade", away, you, Game.NAV_STATION, tracked, onCourse, aimNav)
            -4 -> if (sys.starKind == Galaxy.STAR_HOLE) card(c, d, w, h, if (sys.rift) "The Rift" else "Black hole", if (sys.rift) "THE WAY ON" else "BLACK HOLE", 0.0, if (sys.rift) "No way back" else "Its pull grows as you close in", away, you, Game.NAV_HOLE, tracked, onCourse, aimNav)
        }
    }

    private fun trackPoint(sys: StarSystem, code: Int, stX: Double, stZ: Double, station: Boolean): Pair<Double, Double>? = when (code) {
        Game.NAV_STATION -> if (station) stX to stZ else null
        Game.NAV_GIANT -> sys.giant?.let { it.x to it.z }
        Game.NAV_HOLE -> if (sys.starKind == Galaxy.STAR_HOLE) 0.0 to 0.0 else null
        in sys.planets.indices -> sys.planets[code].x to sys.planets[code].z
        else -> null
    }

    private fun card(c: Canvas, d: Float, w: Float, h: Float, name: String, kindLine: String, distM: Double, extra: String, away: String, you: Boolean, code: Int, tracked: Int, onCourse: Boolean, aimNav: Int) {
        val cw = 286 * d
        val ch = (168 + (if (extra.isNotEmpty()) 17 else 0) + (if (away.isNotEmpty()) 17 else 0)) * d
        val r = RectF(w - cw - 16 * d, h - ch - 16 * d, w - 16 * d, h - 16 * d)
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
    private fun backdrop(c: Canvas, w: Float, h: Float, camX: Double, camZ: Double, sc: Float) {
        val bmp = skyBitmap ?: paintSky().also { skyBitmap = it }
        val k = max(w / bmp.width, h / bmp.height) * 1.45f
        val bw = bmp.width * k
        val bh = bmp.height * k
        val driftX = ((camX * sc).toFloat() * 0.03f)
        val driftY = ((camZ * sc).toFloat() * 0.03f)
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
