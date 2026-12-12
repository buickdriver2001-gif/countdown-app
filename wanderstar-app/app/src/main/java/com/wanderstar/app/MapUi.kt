package com.wanderstar.app

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.hypot
import kotlin.math.min

/**
 * Shared map chrome (UNIVERSE > GALAXY > SYSTEM) and the solar-system chart.
 * Hit targets are written into [closeR], [centreR], [courseR] and [crumb] each draw.
 */
internal object MapUi {
    val closeR = RectF()
    val centreR = RectF()
    val courseR = RectF()
    val crumb = Array(3) { RectF() }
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

    /** mode: 0 universe, 1 galaxy, 2 system. [centre] is the recentre button (the system chart has nothing to recentre). */
    fun bar(c: Canvas, d: Float, w: Float, mode: Int, heading: String, sub: String, centre: Boolean = true) {
        paints(d)
        val labels = arrayOf("UNIVERSE", "GALAXY", "SYSTEM")
        var x = 18 * d
        val baseY = 26 * d
        mono.textSize = 11 * d
        for (i in 0..2) {
            mono.color = if (i == mode) Color.WHITE else CYAN
            mono.alpha = if (i == mode) 255 else 190
            val tw = mono.measureText(labels[i])
            crumb[i].set(x - 6 * d, baseY - 16 * d, x + tw + 6 * d, baseY + 8 * d)
            c.drawText(labels[i], x, baseY, mono)
            x += tw + 10 * d
            if (i < 2) {
                mono.color = Color.argb(140, 205, 240, 255)
                c.drawText(">", x, baseY, mono)
                x += mono.measureText(">") + 10 * d
            }
        }
        closeR.set(w - 100 * d, 12 * d, w - 14 * d, 42 * d)
        if (centre) centreR.set(w - 194 * d, 12 * d, w - 108 * d, 42 * d) else centreR.setEmpty()
        val edge = (if (centre) centreR.left else closeR.left) - 14 * d
        mono.color = Color.rgb(205, 240, 255)
        title.textSize = 16 * d
        c.drawText(fit(title, heading, edge - 18 * d), 18 * d, 50 * d, title)
        mono.alpha = 170
        mono.textSize = 10 * d
        c.drawText(fit(mono, sub, edge - 18 * d), 18 * d, 66 * d, mono)
        button(c, d, closeR, "CLOSE", true, false)
        if (centre) button(c, d, centreR, "CENTRE", true, false)
    }

    private fun fit(p: Paint, text: String, maxW: Float): String {
        if (maxW < 24f || p.measureText(text) <= maxW) return text
        var s = text
        while (s.isNotEmpty() && p.measureText(s + "...") > maxW) s = s.dropLast(1)
        return if (s.isEmpty()) "..." else s + "..."
    }

    fun drawSystem(c: Canvas, w: Float, h: Float, d: Float, sys: StarSystem, you: Boolean, planetSel: Int, onCourse: Boolean, canCourse: Boolean,
                   shipX: Double = Double.NaN, shipY: Double = 0.0, shipZ: Double = Double.NaN, noseX: Double = 0.0, noseZ: Double = 1.0) {
        paints(d)
        hits.clear()
        fill.style = Paint.Style.FILL
        fill.color = Color.argb(236, 2, 5, 12)
        c.drawRect(0f, 0f, w, h, fill)
        val ship = you && !shipX.isNaN() && !shipZ.isNaN()
        var maxR = 80_000.0
        for (p in sys.planets) if (!p.moon) maxR = kotlin.math.max(maxR, hypot(p.x, p.z))
        sys.giant?.let { maxR = kotlin.math.max(maxR, hypot(it.x, it.z)) }
        sys.belt?.let { maxR = kotlin.math.max(maxR, it.radius + it.halfWidth) }
        // Keep the ship on the chart even if it has flown past the last world
        if (ship) maxR = kotlin.math.max(maxR, hypot(shipX, shipZ) * 1.25)
        val sc = (min(w, h) * 0.36f / maxR).toFloat()
        val ox = w / 2f
        val oy = h / 2f + 8 * d
        fun X(x: Double, z: Double) = ox + (x * sc).toFloat()
        fun Y(x: Double, z: Double) = oy + (z * sc).toFloat()

        sys.nebula?.let { n ->
            val col = n.colA
            fill.color = Color.argb(46, (col[0] * 255).toInt().coerceIn(0, 255), (col[1] * 255).toInt().coerceIn(0, 255), (col[2] * 255).toInt().coerceIn(0, 255))
            c.drawCircle(X(n.x, n.z), Y(n.x, n.z), (n.radius * sc).toFloat().coerceAtMost(min(w, h) * 0.42f), fill)
        }
        sys.belt?.let { b ->
            dashed.color = Color.rgb(180, 170, 150)
            dashed.alpha = 140
            dashed.strokeWidth = 1.2f * d
            c.drawCircle(ox, oy, (b.radius * sc).toFloat(), dashed)
        }
        ring.color = CYAN
        ring.alpha = 64
        ring.strokeWidth = 1f * d
        for (p in sys.planets) {
            if (p.moon) continue
            c.drawCircle(ox, oy, hypot(p.x, p.z).toFloat() * sc, ring)
        }
        sys.giant?.let { g -> c.drawCircle(ox, oy, hypot(g.x, g.z).toFloat() * sc, ring) }

        val scol = sys.starColor
        fill.color = Color.rgb((scol[0] * 255).toInt().coerceIn(0, 255), (scol[1] * 255).toInt().coerceIn(0, 255), (scol[2] * 255).toInt().coerceIn(0, 255))
        val starR = if (sys.starKind == Galaxy.STAR_HOLE) 8 * d else 11 * d
        fill.alpha = 50
        c.drawCircle(ox, oy, starR * 2.1f, fill)
        fill.alpha = 255
        c.drawCircle(ox, oy, starR, fill)
        if (sys.starKind == Galaxy.STAR_HOLE) {
            fill.color = Color.BLACK
            c.drawCircle(ox, oy, starR * 0.55f, fill)
        }

        for ((i, p) in sys.planets.withIndex()) {
            val rad = (if (p.moon) 3.4f else 6.2f) * d
            var sx = X(p.x, p.z)
            var sy = Y(p.x, p.z)
            if (p.moon && p.parent in sys.planets.indices) {
                val par = sys.planets[p.parent]
                val px = X(par.x, par.z)
                val py = Y(par.x, par.z)
                var dx = sx - px
                var dy = sy - py
                val len = hypot(dx, dy)
                val want = 18f * d
                if (len < want) {
                    if (len < 0.5f) { dx = want; dy = 0f } else {
                        val k = want / len
                        dx *= k; dy *= k
                    }
                    sx = px + dx
                    sy = py + dy
                }
                ring.color = CYAN
                ring.alpha = 70
                ring.strokeWidth = 1f * d
                c.drawLine(px, py, sx, sy, ring)
            }
            fill.color = kindColor(p.kind)
            fill.alpha = 255
            c.drawCircle(sx, sy, rad, fill)
            if (p.rings) {
                ring.color = Color.argb(200, Color.red(fill.color), Color.green(fill.color), Color.blue(fill.color))
                ring.strokeWidth = 1.1f * d
                c.drawOval(sx - rad * 2.1f, sy - rad * 0.55f, sx + rad * 2.1f, sy + rad * 0.55f, ring)
            }
            hits.add(Hit(sx, sy, rad + 4 * d, i))
            if (i == planetSel) brackets(c, d, sx, sy, rad + 7 * d)
            if (!p.moon) {
                mono.alpha = 180
                mono.textSize = 8.5f * d
                mono.color = Color.rgb(205, 240, 255)
                c.drawText(p.name.uppercase(), sx + rad + 4 * d, sy + 3 * d, mono)
            }
        }
        sys.giant?.let { g ->
            fill.color = Color.rgb((g.colA[0] * 255).toInt().coerceIn(0, 255), (g.colA[1] * 255).toInt().coerceIn(0, 255), (g.colA[2] * 255).toInt().coerceIn(0, 255))
            fill.alpha = 255
            val sx = X(g.x, g.z)
            val sy = Y(g.x, g.z)
            c.drawCircle(sx, sy, 9 * d, fill)
            if (g.rings) {
                ring.color = Color.argb(210, Color.red(fill.color), Color.green(fill.color), Color.blue(fill.color))
                ring.strokeWidth = 1.3f * d
                c.drawOval(sx - 16 * d, sy - 5 * d, sx + 16 * d, sy + 5 * d, ring)
            }
            hits.add(Hit(sx, sy, 12 * d, -2))
            if (planetSel == -2) brackets(c, d, sx, sy, 16 * d)
            mono.alpha = 180
            mono.textSize = 8.5f * d
            mono.color = Color.rgb(205, 240, 255)
            c.drawText(g.name.uppercase(), sx + 18 * d, sy + 3 * d, mono)
        }
        var where = "TAP A WORLD"
        if (ship) {
            val sx = X(shipX, shipZ)
            val sy = Y(shipX, shipZ)
            // Nearest body, so the marker says which world you're at, not just "here"
            var best = hypot(shipX, hypot(shipY, shipZ))
            var bname = "THE STAR"
            var bx = 0.0; var bz = 0.0
            fun consider(x: Double, y: Double, z: Double, name: String) {
                val dd = hypot(shipX - x, hypot(shipY - y, shipZ - z))
                if (dd < best) { best = dd; bname = name; bx = x; bz = z }
            }
            for (pl in sys.planets) consider(pl.x, pl.y, pl.z, pl.name)
            sys.giant?.let { g -> consider(g.x, g.y, g.z, g.name) }
            val at = hypot(sx - X(bx, bz), sy - Y(bx, bz)) < 16f * d
            val fromBody = if (bname == "THE STAR" || at) "AT ${bname.uppercase()}" else "${Units.dist(best)} FROM ${bname.uppercase()}"
            val fromStar = "${Units.dist(hypot(shipX, hypot(shipY, shipZ)))} FROM THE STAR"
            where = "YOU  ·  $fromBody  ·  $fromStar"
            if (bname != "THE STAR") {
                ring.color = Color.WHITE; ring.alpha = 170; ring.strokeWidth = 1.2f * d
                c.drawLine(sx, sy, X(bx, bz), Y(bx, bz), ring)
            }
            chevron(c, d, sx, sy, noseX.toFloat(), noseZ.toFloat())
            mono.alpha = 255; mono.textSize = 10 * d; mono.color = Color.WHITE
            c.drawText("YOU", sx + 12 * d, sy - 2 * d, mono)
        } else if (you) {
            mono.alpha = 210
            mono.textSize = 9 * d
            mono.color = Color.WHITE
            c.drawText("YOU ARE HERE", ox + starR + 8 * d, oy + 4 * d, mono)
        }
        val sub = sys.starLabel.uppercase() +
            "  \u00b7  ${sys.planets.count { !it.moon }} WORLDS" +
            (if (sys.planets.any { it.moon }) "  \u00b7  ${sys.planets.count { it.moon }} MOONS" else "") +
            (if (sys.giant != null) "  \u00b7  GAS GIANT" else "") +
            (if (sys.belt != null) "  \u00b7  BELT" else "")
        bar(c, d, w, 2, sys.name.uppercase(), sub, centre = false)
        mono.alpha = 140
        mono.textSize = 10 * d
        mono.color = Color.rgb(205, 240, 255)
        c.drawText(where, 18 * d, h - 18 * d, mono)

        if (planetSel >= 0) {
            val p = sys.planets.getOrNull(planetSel)
            if (p == null) courseR.setEmpty()
            else {
            val cw = 280 * d
            val ch = 168 * d
            val r = RectF(w - cw - 16 * d, h - ch - 16 * d, w - 16 * d, h - 16 * d)
            panel(c, d, r)
            var y = r.top + 28 * d
            title.textSize = 18 * d
            c.drawText(p.name.uppercase(), r.left + 16 * d, y, title)
            y += 20 * d
            mono.alpha = 210
            mono.textSize = 10 * d
            mono.color = Color.rgb(205, 240, 255)
            c.drawText(((if (p.moon) "MOON \u00b7 " else "") + p.kind.name + if (p.rings) " \u00b7 RINGS" else "").uppercase(), r.left + 16 * d, y, mono)
            y += 18 * d
            body.alpha = 220
            body.textSize = 12.5f * d
            if (p.moon && p.parent in sys.planets.indices) {
                c.drawText("Orbits ${sys.planets[p.parent].name}", r.left + 16 * d, y, body)
                y += 18 * d
            }
            c.drawText(if (you) "You are in this system" else "Not the system you are in", r.left + 16 * d, y, body)
            courseR.set(r.left + 16 * d, r.bottom - 50 * d, r.right - 16 * d, r.bottom - 14 * d)
            if (canCourse) button(c, d, courseR, if (onCourse) "CLEAR COURSE" else "SET COURSE", true, true)
            else courseR.setEmpty()
            }
        } else if (planetSel == -2) {
            val g = sys.giant
            if (g == null) courseR.setEmpty()
            else {
            val cw = 280 * d
            val ch = 148 * d
            val r = RectF(w - cw - 16 * d, h - ch - 16 * d, w - 16 * d, h - 16 * d)
            panel(c, d, r)
            var y = r.top + 28 * d
            title.textSize = 18 * d
            c.drawText(g.name.uppercase(), r.left + 16 * d, y, title)
            y += 20 * d
            mono.alpha = 210
            mono.textSize = 10 * d
            c.drawText(if (g.rings) "GAS GIANT \u00b7 RINGS" else "GAS GIANT", r.left + 16 * d, y, mono)
            y += 18 * d
            body.alpha = 220
            c.drawText("No ground to land on", r.left + 16 * d, y, body)
            courseR.set(r.left + 16 * d, r.bottom - 50 * d, r.right - 16 * d, r.bottom - 14 * d)
            if (canCourse) button(c, d, courseR, if (onCourse) "CLEAR COURSE" else "SET COURSE", true, true)
            else courseR.setEmpty()
            }
        } else courseR.setEmpty()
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

    /** A small ship mark, nose along the system's x/z (screen x is x, screen y is z). */
    private fun chevron(c: Canvas, d: Float, x: Float, y: Float, fx: Float, fy: Float) {
        var fxx = fx; var fyy = fy
        val len = hypot(fxx, fyy)
        if (len < 1e-3f) { fxx = 0f; fyy = -1f } else { fxx /= len; fyy /= len }
        val rx = -fyy; val ry = fxx
        val s = 8f * d
        path.reset()
        path.moveTo(x + fxx * s, y + fyy * s)
        path.lineTo(x - fxx * s * 0.75f + rx * s * 0.55f, y - fyy * s * 0.75f + ry * s * 0.55f)
        path.lineTo(x - fxx * s * 0.28f, y - fyy * s * 0.28f)
        path.lineTo(x - fxx * s * 0.75f - rx * s * 0.55f, y - fyy * s * 0.75f - ry * s * 0.55f)
        path.close()
        fill.color = Color.WHITE; fill.alpha = 255
        c.drawPath(path, fill)
        ring.color = CYAN; ring.alpha = 255; ring.style = Paint.Style.STROKE; ring.strokeWidth = 1.3f * d
        c.drawPath(path, ring)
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
