package com.wanderstar.app

import kotlin.math.roundToInt

/** How speeds, heights and distances are shown: mph, feet and miles (imperial), or m/s, metres and km. */
object Units {
    @Volatile var imperial = true

    /** Light years, readably ("34 light years", "2.6 million light years", "1.2 quintillion light years"). */
    fun ly(ly: Double): String {
        fun big(v: Double, unit: String) = (if (v >= 100) "%.0f" else "%.1f").format(v) + " $unit light years"
        return when {
            ly >= 1e18 -> big(ly / 1e18, "quintillion")
            ly >= 1e15 -> big(ly / 1e15, "quadrillion")
            ly >= 1e12 -> big(ly / 1e12, "trillion")
            ly >= 1e9 -> big(ly / 1e9, "billion")
            ly >= 1e6 -> "%.1f million light years".format(ly / 1e6)
            ly >= 10 -> "${ly.toInt()} light years"
            else -> "%.1f light years".format(ly)
        }
    }

    /** A speed (metres a second). */
    fun speed(mps: Double): String = if (imperial) {
        val mph = mps * 2.236936
        when {
            mph >= 10_000 -> "%,d MPH".format(mph.toLong())
            mph >= 10 -> "${mph.toInt()} MPH"
            else -> "${mph.roundToInt()} MPH"
        }
    } else if (mps >= 1000) "%.1f KM/S".format(mps / 1000) else if (mps >= 10) "${mps.toInt()} M/S" else "${mps.roundToInt()} M/S"

    /** A distance (metres): feet then miles, or metres then km. */
    fun dist(m: Double): String = if (imperial) {
        val mi = m / 1609.344
        when { m < 804.672 -> "${(m * 3.28084).toInt()} FT"; mi < 10 -> "%.1f MI".format(mi); else -> "%,d MI".format(mi.toLong()) }
    } else {
        val km = m / 1000
        when { m < 1000 -> "${m.toInt()} M"; km < 10 -> "%.1f KM".format(km); else -> "%,d KM".format(km.toLong()) }
    }
}
