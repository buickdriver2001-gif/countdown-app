from pathlib import Path

p = Path("wanderstar-app/app/src/main/java/com/wanderstar/app/MapView.kt")
t = p.read_text()

def once(old, new):
    global t
    n = t.count(old)
    if n != 1:
        raise SystemExit("count %d for %r" % (n, old[:80]))
    t = t.replace(old, new, 1)

once(
    "    private var gSelected = -1\n",
    "    private var gSelected = -1\n    private var systemMap = false\n    private var planetSel = -1\n",
)
once(
    "        universe = false; gSelected = if (galaxyCourse in 0 until Universe.COUNT) galaxyCourse else -1\n",
    "        universe = false; systemMap = false; planetSel = -1; gSelected = if (galaxyCourse in 0 until Universe.COUNT) galaxyCourse else -1\n",
)
once(
    "        if (universe) { drawUniverse(c, w, h); return }\n",
    "        if (universe) { drawUniverse(c, w, h); return }\n        if (systemMap) { drawSystemMap(c, w, h); return }\n",
)
once(
    "        // Heading, legend, scale\n        c.drawText(Galaxy.galaxyName.uppercase(), 18 * d, 34 * d, title)\n        mono.alpha = 180; mono.textSize = 10 * d\n        c.drawText(\"GALAXY MAP  \u00b7  ${\"%,d\".format(Galaxy.COUNT - 1)} STAR SYSTEMS  \u00b7  ${visited.size} VISITED\", 18 * d, 52 * d, mono)\n",
    "        // Heading, legend, scale\n        MapUi.bar(c, d, w, 1, Galaxy.galaxyName.uppercase(),\n            \"GALAXY MAP  \u00b7  ${\"%,d\".format(Galaxy.COUNT - 1)} STAR SYSTEMS  \u00b7  ${visited.size} VISITED\")\n        closeRect.set(MapUi.closeR); centreRect.set(MapUi.centreR)\n",
)
once(
    "        // Buttons\n        closeRect.set(w - 104 * d, 16 * d, w - 16 * d, 50 * d)\n        centreRect.set(w - 204 * d, 16 * d, w - 114 * d, 50 * d)\n        modeRect.set(w - 314 * d, 16 * d, w - 214 * d, 50 * d)\n        button(c, closeRect, \"CLOSE\", true)\n        button(c, centreRect, \"CENTRE\", true)\n        button(c, modeRect, \"UNIVERSE\", true, gold = true)\n        if (selected >= 0) card(c, w, h)\n",
    "        if (selected >= 0) card(c, w, h)\n",
)
once(
    "        c.drawText(Universe.title().uppercase(), 18 * d, 34 * d, title)\n        mono.alpha = 180; mono.textSize = 10 * d\n        c.drawText(\"UNIVERSE ${Universe.current + 1} OF ${Universe.UNIVERSES}  \u00b7  ${Universe.COUNT} GALAXIES  \u00b7  ${galaxiesSeen.size} VISITED\", 18 * d, 52 * d, mono)\n",
    "        MapUi.bar(c, d, w, 0, Universe.title().uppercase(),\n            \"UNIVERSE ${Universe.current + 1} OF ${Universe.UNIVERSES}  \u00b7  ${Universe.COUNT} GALAXIES  \u00b7  ${galaxiesSeen.size} VISITED\")\n        closeRect.set(MapUi.closeR); centreRect.set(MapUi.centreR)\n",
)
once(
    "        closeRect.set(w - 104 * d, 16 * d, w - 16 * d, 50 * d)\n        centreRect.set(w - 204 * d, 16 * d, w - 114 * d, 50 * d)\n        modeRect.set(w - 314 * d, 16 * d, w - 214 * d, 50 * d)\n        button(c, closeRect, \"CLOSE\", true)\n        button(c, centreRect, \"CENTRE\", true)\n        button(c, modeRect, \"GALAXY\", true, gold = true)\n        if (gSelected >= 0) universeCard(c, w, h)\n",
    "        if (gSelected >= 0) universeCard(c, w, h)\n",
)
once(
    "        if (closeRect.contains(x, y)) { onClose(); return }\n        if (modeRect.contains(x, y)) { universe = !universe; invalidate(); return }\n        if (universe) { tapUniverse(x, y); return }\n",
    "        if (closeRect.contains(x, y)) { onClose(); return }\n        if (MapUi.crumb[0].contains(x, y)) { universe = true; systemMap = false; invalidate(); return }\n        if (MapUi.crumb[1].contains(x, y)) { universe = false; systemMap = false; invalidate(); return }\n        if (MapUi.crumb[2].contains(x, y)) { universe = false; systemMap = true; planetSel = -1; invalidate(); return }\n        if (systemMap) { tapSystemMap(x, y); return }\n        if (universe) { tapUniverse(x, y); return }\n",
)
fn = """
    private fun drawSystemMap(c: Canvas, w: Float, h: Float) {
        val idx = if (selected >= 0) selected else here
        val sys = Galaxy.system(idx)
        MapUi.drawSystem(c, w, h, d, sys, idx == here, planetSel, idx == course, idx != here)
        closeRect.set(MapUi.closeR)
        centreRect.set(MapUi.centreR)
    }

    private fun tapSystemMap(x: Float, y: Float) {
        if (centreRect.contains(x, y)) { planetSel = -1; invalidate(); return }
        val idx = if (selected >= 0) selected else here
        if (planetSel != -1 && idx != here && MapUi.courseR.contains(x, y)) {
            if (idx == course) { course = -1; onCourse(-2) } else { course = idx; galaxyCourse = -1; onCourse(idx) }
            invalidate(); return
        }
        val hit = MapUi.hit(x, y, d)
        planetSel = if (hit == -999) -1 else hit
        invalidate()
    }

"""
anchor = "    companion object {\n"
if t.count(anchor) != 1:
    raise SystemExit("anchor")
t = t.replace(anchor, fn + anchor, 1)
if t.count("{") != t.count("}"):
    raise SystemExit("braces %d %d" % (t.count("{"), t.count("}")))
p.write_text(t)
print("patched", len(t))
