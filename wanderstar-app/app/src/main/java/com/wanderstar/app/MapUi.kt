package com.wanderstar.app

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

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
        fill.color = Color.argb(236, 2, 5, 12)
        c.drawRect(0f, 0f, w, h, fill)
        fun X(x: Double) = w / 2f + ((x - camX) * sc).toFloat()
        fun Y(z: Double) = h / 2f + ((z - camZ) * sc).toFloat()
        fun seen(x: Float, y: Float) = x > -40 * d && x < w + 40 * d && y > 70 * d && y < h - 28 * d

        sys.nebula?.let { n ->
            val col = n.colA
            fill.color = Color.argb(42, (col[0] * 255).toInt().coerceIn(0, 255), (col[1] * 255).toInt().coerceIn(0, 255), (col[2] * 255).toInt().coerceIn(0, 255))
            c.drawCircle(X(n.x), Y(n.z), (n.radius * sc).toFloat().coerceAtMost(min(w, h) * 0.55f), fill)
        }
        sys.belt?.let { b ->
            dashed.color = Color.rgb(180, 170, 150)
            dashed.alpha = 150
            dashed.strokeWidth = (b.halfWidth * 2 * sc).toFloat().coerceIn(1.2f * d, 28f * d)
            c.drawCircle(X(0.0), Y(0.0), (b.radius * sc).toFloat(), dashed)
        }
        sys.meteors?.let { m ->
            val mx = X(m.x); val my = Y(m.z)
            val rad = (m.radius * sc).toFloat().coerceAtMost(min(w, h) * 0.28f)
            fill.color = Color.argb(42, 170, 130, 90)
            c.drawCircle(mx, my, rad, fill)
            dashed.color = Color.rgb(210, 160, 110); dashed.alpha = 170; dashed.strokeWidth = 1.2f * d
            c.drawCircle(mx, my, rad, dashed)
            if (seen(mx, my)) {
                mono.alpha = 200; mono.textSize = 8.5f * d; mono.color = Color.rgb(230, 190, 140)
                c.drawText("METEORS", mx + 8 * d, my - 4 * d, mono)
            }
        }
        for (cl in sys.dust) {
            val rad = (cl.radius * sc).toFloat()
            if (rad < 8f * d) continue
            val dx = X(cl.x); val dy = Y(cl.z)
            fill.color = Color.argb(36, (cl.colA[0] * 255).toInt().coerceIn(40, 220), (cl.colA[1] * 255).toInt().coerceIn(40, 220), (cl.colA[2] * 255).toInt().coerceIn(40, 220))
            c.drawCircle(dx, dy, rad.coerceAtMost(min(w, h) * 0.4f), fill)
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
        val starR = if (sys.starKind == Galaxy.STAR_HOLE) 9 * d else 12 * d
        val sx0 = X(0.0); val sy0 = Y(0.0)
        fill.color = Color.rgb((scol[0] * 255).toInt().coerceIn(0, 255), (scol[1] * 255).toInt().coerceIn(0, 255), (scol[2] * 255).toInt().coerceIn(0, 255))
        fill.alpha = 46
        c.drawCircle(sx0, sy0, starR * 2.4f, fill)
        fill.alpha = 255
        c.drawCircle(sx0, sy0, starR, fill)
        if (sys.starKind == Galaxy.STAR_HOLE) {
            fill.color = Color.BLACK
            c.drawCircle(sx0, sy0, starR * 0.55f, fill)
            hits.add(Hit(sx0, sy0, starR + 8 * d, -4))
            if (planetSel == -4) brackets(c, d, sx0, sy0, starR + 8 * d)
        }

        for ((i, p) in sys.planets.withIndex()) {
            val real = (p.radius * sc).toFloat()
            val rad = real.coerceIn(4.4f * d, min(w, h) * 0.46f)
            var px = X(p.x); var py = Y(p.z)
            if (p.moon && p.parent in sys.planets.indices) {
                val par = sys.planets[p.parent]
                val qx = X(par.x); val qy = Y(par.z)
                var dx = px - qx; var dy = py - qy
                val len = hypot(dx, dy)
                val want = rad + 14f * d
                if (len < want) {
                    if (len < 0.5f) { dx = want; dy = 0f } else { val k = want / len; dx *= k; dy *= k }
                    px = qx + dx; py = qy + dy
                }
                ring.color = CYAN; ring.alpha = 80; ring.strokeWidth = 1f * d
                if (hypot(px - qx, py - qy) < span * 0.55f) c.drawLine(qx, qy, px, py, ring)
            }
            if (!seen(px, py) && i != planetSel) {
                hits.add(Hit(px, py, rad + 6 * d, i))
                continue
            }
            fill.color = kindColor(p.kind)
            fill.alpha = 255
            c.drawCircle(px, py, rad, fill)
            if (p.rings) {
                ring.color = Color.argb(210, Color.red(fill.color), Color.green(fill.color), Color.blue(fill.color))
                ring.strokeWidth = 1.2f * d
                c.drawOval(px - rad * 2.2f, py - rad * 0.55f, px + rad * 2.2f, py + rad * 0.55f, ring)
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
            fill.color = Color.rgb((g.colA[0] * 255).toInt().coerceIn(0, 255), (g.colA[1] * 255).toInt().coerceIn(0, 255), (g.colA[2] * 255).toInt().coerceIn(0, 255))
            fill.alpha = 255
            c.drawCircle(gx, gy, rad, fill)
            if (g.rings) {
                ring.color = Color.argb(210, Color.red(fill.color), Color.green(fill.color), Color.blue(fill.color))
                ring.strokeWidth = 1.3f * d
                c.drawOval(gx - rad * 1.8f, gy - rad * 0.45f, gx + rad * 1.8f, gy + rad * 0.45f, ring)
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
        var place = "DRAG TO LOOK ROUND  \u00b7  PINCH TO ZOOM  \u00b7  TAP A WORLD"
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
            ring.color = Color.WHITE; ring.alpha = 255; ring.strokeWidth = 2f * d
            c.drawCircle(ux, uy, 5f * d, ring)
            fill.color = Color.WHITE
            c.drawCircle(ux, uy, 2f * d, fill)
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
            append("SYSTEM MAP  \u00b7  ")
            append(sys.starLabel.uppercase())
            append("  \u00b7  ")
            append(worlds)
            append(if (worlds == 1) " WORLD" else " WORLDS")
            if (moons > 0) append("  \u00b7  $moons MOONS")
            if (sys.giant != null) append("  \u00b7  GAS GIANT")
            if (sys.belt != null) append("  \u00b7  BELT")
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
