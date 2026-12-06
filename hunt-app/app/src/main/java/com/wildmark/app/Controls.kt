package com.wildmark.app

/**
 * Where the on-screen buttons sit and how big they are (Settings > Controls > Arrange buttons), kept between visits.
 * Indexed by the HUD's button numbers: attack, spirit, roll, counter, potion, lock, (pause: fixed), grapple.
 */
class ControlLayout {
    /** All the buttons' size together (1 = the original size). */
    var scale = DEFAULT_SCALE
    /** Each button's own size on top of that. */
    val size = FloatArray(COUNT) { 1f }
    /** Each button's centre as a share of the screen's width and height; NaN where it's still in its usual place. */
    val fx = FloatArray(COUNT) { Float.NaN }
    val fy = FloatArray(COUNT) { Float.NaN }

    fun reset() {
        scale = DEFAULT_SCALE
        size.fill(1f); fx.fill(Float.NaN); fy.fill(Float.NaN)
    }

    fun moved(i: Int): Boolean = !fx[i].isNaN() && !fy[i].isNaN()

    fun encode(): String {
        val sb = StringBuilder("1|")
        sb.append(fmt(scale)).append('|')
        sb.append(size.joinToString(",") { fmt(it) }).append('|')
        sb.append((0 until COUNT).joinToString(";") { if (moved(it)) "${fmt(fx[it])},${fmt(fy[it])}" else "-" })
        return sb.toString()
    }

    companion object {
        const val COUNT = 8
        const val PAUSE = 6
        const val DEFAULT_SCALE = 0.8f
        const val MIN_SCALE = 0.6f; const val MAX_SCALE = 1.3f
        const val MIN_SIZE = 0.7f; const val MAX_SIZE = 1.4f
        val NAMES = arrayOf("ATTACK", "SPIRIT", "ROLL", "COUNTER", "POTION", "LOCK", "PAUSE", "GRAPPLE")

        private fun fmt(v: Float): String = String.format(java.util.Locale.US, "%.4f", v)

        /** Reads a saved layout; anything unreadable (or from a newer version) leaves that part as it comes. */
        fun decode(s: String?): ControlLayout {
            val out = ControlLayout()
            if (s.isNullOrEmpty()) return out
            try {
                val p = s.split('|')
                if (p.size != 4 || p[0] != "1") return out
                p[1].toFloatOrNull()?.let { if (it.isFinite()) out.scale = it.coerceIn(MIN_SCALE, MAX_SCALE) }
                val sz = p[2].split(',')
                for (i in 0 until minOf(COUNT, sz.size)) sz[i].toFloatOrNull()?.let { if (it.isFinite()) out.size[i] = it.coerceIn(MIN_SIZE, MAX_SIZE) }
                val pos = p[3].split(';')
                for (i in 0 until minOf(COUNT, pos.size)) {
                    if (i == PAUSE) continue
                    val xy = pos[i].split(',')
                    if (xy.size != 2) continue
                    val x = xy[0].toFloatOrNull() ?: continue; val y = xy[1].toFloatOrNull() ?: continue
                    if (!x.isFinite() || !y.isFinite() || x !in 0f..1f || y !in 0f..1f) continue
                    out.fx[i] = x; out.fy[i] = y
                }
            } catch (_: Exception) { return ControlLayout() }
            return out
        }
    }
}
