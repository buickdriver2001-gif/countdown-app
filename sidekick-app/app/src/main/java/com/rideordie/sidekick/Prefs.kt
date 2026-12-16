package com.rideordie.sidekick

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.rideordie.sidekick.core.KeyValue
import com.rideordie.sidekick.core.Persona
import com.rideordie.sidekick.core.Turn

/** A line in the chat on screen. */
data class ChatLine(
    val who: String,          // "you", "sidekick" or "info"
    val text: String,
    val time: Long,
    val wikiTitle: String? = null,
    val wikiUrl: String? = null,
    val photo: Boolean = false,
)

/** Everything the app remembers between runs, in the app's private storage (not backed up). */
class Prefs(context: Context) : KeyValue {
    private val sp: SharedPreferences = context.getSharedPreferences("ride_or_die", Context.MODE_PRIVATE)
    private val gson = Gson()

    override fun getString(key: String): String? = sp.getString(key, null)
    override fun putString(key: String, value: String) = sp.edit().putString(key, value).apply()

    var apiKey: String
        get() = sp.getString("apiKey", "") ?: ""
        set(v) = sp.edit().putString("apiKey", v.trim()).apply()

    var model: String
        get() = sp.getString("model", "") ?: ""
        set(v) = sp.edit().putString("model", v).apply()

    var persona: Persona
        get() = Persona.of(sp.getString("persona", null))
        set(v) = sp.edit().putString("persona", v.id).apply()

    var name: String
        get() = sp.getString("name", "")?.ifBlank { null } ?: persona.defaultName
        set(v) = sp.edit().putString("name", v.trim().take(24)).apply()

    var onboarded: Boolean
        get() = sp.getBoolean("onboarded", false)
        set(v) = sp.edit().putBoolean("onboarded", v).apply()

    var voiceName: String
        get() = sp.getString("voice", "") ?: ""
        set(v) = sp.edit().putString("voice", v).apply()

    var speechRate: Float
        get() = sp.getFloat("rate", 1.05f)
        set(v) = sp.edit().putFloat("rate", v).apply()

    var pitch: Float
        get() = sp.getFloat("pitch", 1.0f)
        set(v) = sp.edit().putFloat("pitch", v).apply()

    var watchSeconds: Int
        get() = sp.getInt("watchSeconds", 45)
        set(v) = sp.edit().putInt("watchSeconds", v.coerceIn(20, 180)).apply()

    var handsFree: Boolean
        get() = sp.getBoolean("handsFree", false)
        set(v) = sp.edit().putBoolean("handsFree", v).apply()

    var wikiEnabled: Boolean
        get() = sp.getBoolean("wiki", true)
        set(v) = sp.edit().putBoolean("wiki", v).apply()

    var speakReplies: Boolean
        get() = sp.getBoolean("speak", true)
        set(v) = sp.edit().putBoolean("speak", v).apply()

    var baseUrl: String
        get() = sp.getString("baseUrl", "") ?: ""
        set(v) = sp.edit().putString("baseUrl", v).apply()

    var wikiUrl: String
        get() = sp.getString("wikiUrl", "") ?: ""
        set(v) = sp.edit().putString("wikiUrl", v).apply()

    var trackerJson: String
        get() = sp.getString("tracker", "") ?: ""
        set(v) = sp.edit().putString("tracker", v).apply()

    fun loadHistory(): List<Turn> = try {
        gson.fromJson<List<Turn>>(sp.getString("history", "[]"), object : TypeToken<List<Turn>>() {}.type)
            ?.filter { it.role in setOf("user", "model") && it.text != null } ?: emptyList()
    } catch (e: Exception) {
        emptyList()
    }

    fun saveHistory(turns: List<Turn>) = sp.edit().putString("history", gson.toJson(turns)).apply()

    fun loadChat(): List<ChatLine> = try {
        gson.fromJson<List<ChatLine>>(sp.getString("chat", "[]"), object : TypeToken<List<ChatLine>>() {}.type)
            ?.filter { it.text != null && it.who != null } ?: emptyList()
    } catch (e: Exception) {
        emptyList()
    }

    fun saveChat(lines: List<ChatLine>) = sp.edit().putString("chat", gson.toJson(lines.takeLast(150))).apply()
}
