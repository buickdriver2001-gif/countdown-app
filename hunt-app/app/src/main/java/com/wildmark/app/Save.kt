package com.wildmark.app

import android.content.Context

/** Settings and the knight's records, kept on the phone. */
class Save(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("wildmark", Context.MODE_PRIVATE)

    var sound: Boolean
        get() = p.getBoolean("sound", true)
        set(v) = p.edit().putBoolean("sound", v).apply()
    var music: Boolean
        get() = p.getBoolean("music", true)
        set(v) = p.edit().putBoolean("music", v).apply()
    var vibration: Boolean
        get() = p.getBoolean("vibration", true)
        set(v) = p.edit().putBoolean("vibration", v).apply()
    var numbers: Boolean
        get() = p.getBoolean("numbers", true)
        set(v) = p.edit().putBoolean("numbers", v).apply()
    /** How many times you've entered the courtyard. */
    var hunts: Int
        get() = p.getInt("tries", 0)
        set(v) = p.edit().putInt("tries", v).apply()
    var wins: Int
        get() = p.getInt("victories", 0)
        set(v) = p.edit().putInt("victories", v).apply()
    /** Best time to slay Kaelos, in seconds (0 = not yet). */
    var best: Float
        get() = p.getFloat("bestTime", 0f)
        set(v) = p.edit().putFloat("bestTime", v).apply()
}
