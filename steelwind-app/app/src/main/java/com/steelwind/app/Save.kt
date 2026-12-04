package com.steelwind.app

import android.content.Context

/** What Steelwind keeps: your record against Ren, and the settings. */
class Save(c: Context) {
    private val p = c.getSharedPreferences("steelwind", Context.MODE_PRIVATE)

    init {
        // (The old "Forgiving timing" setting is gone: the deflect window is the same for everyone)
        if (p.contains("forgiving")) p.edit().remove("forgiving").apply()
    }

    /** Fights started, won, and the quickest win (seconds; 0 = none yet). */
    var attempts: Int
        get() = p.getInt("attempts", 0)
        set(v) = p.edit().putInt("attempts", v).apply()
    var wins: Int
        get() = p.getInt("wins", 0)
        set(v) = p.edit().putInt("wins", v).apply()
    var bestTime: Float
        get() = p.getFloat("bestTime", 0f)
        set(v) = p.edit().putFloat("bestTime", v).apply()
    var trainingDone: Boolean
        get() = p.getBoolean("trainingDone", false)
        set(v) = p.edit().putBoolean("trainingDone", v).apply()

    var sound: Boolean
        get() = p.getBoolean("sound", true)
        set(v) = p.edit().putBoolean("sound", v).apply()
    var music: Boolean
        get() = p.getBoolean("music", true)
        set(v) = p.edit().putBoolean("music", v).apply()
    var vibration: Boolean
        get() = p.getBoolean("vibration", true)
        set(v) = p.edit().putBoolean("vibration", v).apply()
    /** The word under the danger warning (JUMP, STEP IN, DODGE). */
    var hints: Boolean
        get() = p.getBoolean("hints", true)
        set(v) = p.edit().putBoolean("hints", v).apply()
    /** Straight into the fight, without the opening scene. */
    var skipIntro: Boolean
        get() = p.getBoolean("skipIntro", false)
        set(v) = p.edit().putBoolean("skipIntro", v).apply()
    /** Screen shake and flashes. */
    var effects: Boolean
        get() = p.getBoolean("effects", true)
        set(v) = p.edit().putBoolean("effects", v).apply()
}
