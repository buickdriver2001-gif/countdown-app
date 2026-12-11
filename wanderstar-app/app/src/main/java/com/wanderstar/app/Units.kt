package com.wanderstar.app

/** How speeds, heights and distances are shown: mph, feet and miles (imperial), or m/s, metres and km. */
object Units {
    @Volatile var imperial = true

    /** A speed (metres a second). */
    fun speed(mps: Double): String = if (imperial) {
        val mph = mps * 2.236936
        if (mph >= 10_000) "%,d MPH".format(mph.toLong()) else "${mph.toInt()} MPH"
    } else if (mps >= 1000) "%.1f KM/S".format(mps / 1000) else "${mps.toInt()} M/S"

    /** A distance (metres): feet then miles, or metres then km. */
    fun dist(m: Double): String = if (imperial) {
        val mi = m / 1609.344
        when { m < 804.672 -> "${(m * 3.28084).toInt()} FT"; mi < 10 -> "%.1f MI".format(mi); else -> "%,d MI".format(mi.toLong()) }
    } else {
        val km = m / 1000
        when { m < 1000 -> "${m.toInt()} M"; km < 10 -> "%.1f KM".format(km); else -> "%,d KM".format(km.toLong()) }
    }
}
