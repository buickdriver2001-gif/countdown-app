package com.starwake.app

import android.content.Context

/** What Starwake keeps between games: best score, shards to spend, the Hangar upgrades, and the settings. */
class Save(c: Context) {
    private val p = c.getSharedPreferences("starwake", Context.MODE_PRIVATE)

    var best: Long
        get() = p.getLong("best", 0L)
        set(v) = p.edit().putLong("best", v).apply()
    var bestWave: Int
        get() = p.getInt("bestWave", 0)
        set(v) = p.edit().putInt("bestWave", v).apply()
    var shards: Int
        get() = p.getInt("shards", 0)
        set(v) = p.edit().putInt("shards", v.coerceAtLeast(0)).apply()
    var sound: Boolean
        get() = p.getBoolean("sound", true)
        set(v) = p.edit().putBoolean("sound", v).apply()
    var music: Boolean
        get() = p.getBoolean("music", true)
        set(v) = p.edit().putBoolean("music", v).apply()
    var vibration: Boolean
        get() = p.getBoolean("vibration", true)
        set(v) = p.edit().putBoolean("vibration", v).apply()
    /** Screen shake and flashes. */
    var effects: Boolean
        get() = p.getBoolean("effects", true)
        set(v) = p.edit().putBoolean("effects", v).apply()
    var tipsSeen: Boolean
        get() = p.getBoolean("tipsSeen", false)
        set(v) = p.edit().putBoolean("tipsSeen", v).apply()

    fun level(u: Upgrade): Int = p.getInt("up_" + u.name, 0).coerceIn(0, u.max)
    fun setLevel(u: Upgrade, l: Int) = p.edit().putInt("up_" + u.name, l.coerceIn(0, u.max)).apply()

    /** The cost of the next level of [u], or -1 at the top. */
    fun cost(u: Upgrade): Int {
        val l = level(u)
        return if (l >= u.max) -1 else (u.base * Math.pow(1.75, l.toDouble())).toInt() / 10 * 10
    }
}

/** The Hangar's upgrades. */
enum class Upgrade(val title: String, val about: String, val max: Int, val base: Int) {
    FIRE("Fire rate", "Shoot faster", 5, 120),
    DAMAGE("Damage", "Every shot hits harder", 5, 150),
    HULL("Hull", "One more hit before you go down", 3, 300),
    MAGNET("Magnet", "Pull in shards from further away", 4, 100),
    BOMBS("Bombs", "Start every run with another bomb", 3, 250),
}
