#!/usr/bin/env python3
"""One-shot fixes for Wanderstar nozzle glow and the system chart."""
from pathlib import Path

def sub(path, old, new, label):
    file = Path(path)
    text = file.read_text()
    n = text.count(old)
    if n != 1:
        raise SystemExit(f"{label}: expected 1 occurrence, found {n}")
    file.write_text(text.replace(old, new, 1))
    print("patched", label)

sub(
    "wanderstar-app/app/src/main/java/com/wanderstar/app/Effects.kt",
    """            val k = (0.4f + 1.6f * s.engine + 2f * s.boost) * flick
            strip(px, py, pz, ex, ey, ez, 0.42 * wide, gc[0], gc[1], gc[2], k * 1.15f)
            strip(px, py, pz, px - f.fwd.x * len * 0.55, py - f.fwd.y * len * 0.55, pz - f.fwd.z * len * 0.55, 0.2 * wide,
                0.25f + 0.75f * gc[0], 0.25f + 0.75f * gc[1], 0.25f + 0.75f * gc[2], k * 2.6f)
            // The engine's hot core: a glow filling the nozzle, seen from any side (from straight behind the flame's
            // strips are edge on, so this is what lights the inside of the engine)
            // (just inside the nozzle and no wider than it, so the engine hides it from the front)
            val core = (0.85f + 1.25f * s.engine + 1.5f * s.boost) * flick
            val nr = ship.nozzleRadius(e)
            puff(px + f.fwd.x * 0.15, py + f.fwd.y * 0.15, pz + f.fwd.z * 0.15, nr * 0.95,
                0.12f + 0.88f * gc[0], 0.12f + 0.88f * gc[1], 0.12f + 0.88f * gc[2], core, 0f, 0f, GLOW)
            puff(px + f.fwd.x * 0.45, py + f.fwd.y * 0.45, pz + f.fwd.z * 0.45, nr * 0.7,
                0.08f + 0.92f * gc[0], 0.08f + 0.92f * gc[1], 0.08f + 0.92f * gc[2], core * 0.65f, 0f, 0f, GLOW)
""",
    """            // Kept dim enough that the additive plume does not clip to white (a jet flame, not a floodlight).
            val plume = (0.55f + 0.35f * s.engine + 0.5f * s.boost) * flick
            strip(px, py, pz, ex, ey, ez, 0.36 * wide, gc[0], gc[1], gc[2], plume)
            strip(px, py, pz, px - f.fwd.x * len * 0.55, py - f.fwd.y * len * 0.55, pz - f.fwd.z * len * 0.55, 0.16 * wide,
                0.2f + 0.8f * gc[0], 0.2f + 0.8f * gc[1], 0.2f + 0.8f * gc[2], plume * 1.05f)
            // Blue-white light inside the nozzle. The glow sprite is about 1.35x brighter at its middle, so this
            // stays under full white and the metal petals around the opening stay visible.
            val nr = ship.nozzleRadius(e)
            val core = (0.62f + 0.12f * s.engine + 0.16f * s.boost) * flick
            puff(px + f.fwd.x * 0.18, py + f.fwd.y * 0.18, pz + f.fwd.z * 0.18, nr * 0.82,
                gc[0], gc[1], gc[2], core, 0f, 0f, GLOW)
            puff(px + f.fwd.x * 0.36, py + f.fwd.y * 0.36, pz + f.fwd.z * 0.36, nr * 0.28,
                0.5f + 0.5f * gc[0], 0.65f + 0.35f * gc[1], 0.8f + 0.2f * gc[2], core * 0.7f, 0f, 0f, GLOW)
""",
    "exhaust",
)

sub(
    "wanderstar-app/app/src/main/java/com/wanderstar/app/MapView.kt",
    """            MotionEvent.ACTION_MOVE -> {
                if (e.pointerCount >= 2) {
                    val sp = spread(e)
                    if (pinchDist > 0) { if (universe) uScale = (uScale * sp / pinchDist).coerceIn(1f * d, 120f * d) else scale = (scale * sp / pinchDist).coerceIn(0.05f, 40f) }
                    pinchDist = sp
                } else {
                    val dx = e.x - lastX; val dy = e.y - lastY
                    if (hypot(e.x - downX, e.y - downY) > 10 * d) moved = true
                    if (moved) { if (universe) { ux -= dx / uScale; uz -= dy / uScale } else { cx -= dx / scale; cz -= dy / scale } }
                }
                lastX = e.x; lastY = e.y
                invalidate()
            }
""",
    """            MotionEvent.ACTION_MOVE -> {
                // The system chart is a fixed drawing; dragging it must not slide the galaxy underneath.
                if (systemMap) {
                    if (hypot(e.x - downX, e.y - downY) > 10 * d) moved = true
                } else if (e.pointerCount >= 2) {
                    val sp = spread(e)
                    if (pinchDist > 0) { if (universe) uScale = (uScale * sp / pinchDist).coerceIn(1f * d, 120f * d) else scale = (scale * sp / pinchDist).coerceIn(0.05f, 40f) }
                    pinchDist = sp
                } else {
                    val dx = e.x - lastX; val dy = e.y - lastY
                    if (hypot(e.x - downX, e.y - downY) > 10 * d) moved = true
                    if (moved) { if (universe) { ux -= dx / uScale; uz -= dy / uScale } else { cx -= dx / scale; cz -= dy / scale } }
                }
                lastX = e.x; lastY = e.y
                if (!systemMap) invalidate()
            }
""",
    "map-drag",
)

sub(
    "wanderstar-app/app/src/main/java/com/wanderstar/app/MapUi.kt",
    """    /** mode: 0 universe, 1 galaxy, 2 system. */
    fun bar(c: Canvas, d: Float, w: Float, mode: Int, heading: String, sub: String) {
""",
    """    /** mode: 0 universe, 1 galaxy, 2 system. [centre] is the recentre button (the system chart has nothing to recentre). */
    fun bar(c: Canvas, d: Float, w: Float, mode: Int, heading: String, sub: String, centre: Boolean = true) {
""",
    "bar-sig",
)

sub(
    "wanderstar-app/app/src/main/java/com/wanderstar/app/MapUi.kt",
    """        mono.color = Color.rgb(205, 240, 255)
        title.textSize = 16 * d
        c.drawText(heading, 18 * d, 50 * d, title)
        mono.alpha = 170
        mono.textSize = 10 * d
        c.drawText(sub, 18 * d, 66 * d, mono)
        closeR.set(w - 100 * d, 12 * d, w - 14 * d, 42 * d)
        centreR.set(w - 194 * d, 12 * d, w - 108 * d, 42 * d)
        button(c, d, closeR, "CLOSE", true, false)
        button(c, d, centreR, "CENTRE", true, false)
    }
""",
    """        closeR.set(w - 100 * d, 12 * d, w - 14 * d, 42 * d)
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
        while (s.isNotEmpty() && p.measureText(s + \"\u2026\") > maxW) s = s.dropLast(1)
        return if (s.isEmpty()) \"\u2026\" else s + \"\u2026\"
    }
""",
    "bar-body",
)

sub(
    "wanderstar-app/app/src/main/java/com/wanderstar/app/MapUi.kt",
    """        paints(d)
        hits.clear()
        var maxR = 80_000.0
""",
    """        paints(d)
        hits.clear()
        fill.style = Paint.Style.FILL
        fill.color = Color.argb(236, 2, 5, 12)
        c.drawRect(0f, 0f, w, h, fill)
        var maxR = 80_000.0
""",
    "chart-dim",
)

sub(
    "wanderstar-app/app/src/main/java/com/wanderstar/app/MapUi.kt",
    """        bar(c, d, w, 2, sys.name.uppercase(), sub)
""",
    """        bar(c, d, w, 2, sys.name.uppercase(), sub, centre = false)
""",
    "chart-bar",
)

sub(
    "wanderstar-app/app/build.gradle.kts",
    """        versionCode = 52
        versionName = \"0.32.1\"
""",
    """        versionCode = 53
        versionName = \"0.33.0\"
""",
    "version",
)

print("ok")
