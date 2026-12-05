package com.wildmark.app

import android.content.Context

/** Settings and the hunter's records, kept on the phone. */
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
    var hunts: Int
        get() = p.getInt("hunts", 0)
        set(v) = p.edit().putInt("hunts", v).apply()
    var wins: Int
        get() = p.getInt("wins", 0)
        set(v) = p.edit().putInt("wins", v).apply()
    /** Best time to slay Kaelos, in seconds (0 = not yet). */
    var best: Float
        get() = p.getFloat("best", 0f)
        set(v) = p.edit().putFloat("best", v).apply()

    /** The materials box: how many of each item has been carved or broken off so far. */
    fun box(): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        for (entry in p.getString("box", "")!!.split(';')) {
            val kv = entry.split('=')
            if (kv.size == 2) kv[1].toIntOrNull()?.let { out[kv[0]] = it }
        }
        return out
    }

    fun addToBox(items: List<String>) {
        val b = box().toMutableMap()
        for (i in items) b[i] = (b[i] ?: 0) + 1
        p.edit().putString("box", b.entries.joinToString(";") { "${it.key}=${it.value}" }).apply()
    }
}
