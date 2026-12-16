package com.rideordie.sidekick.core

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** Something the sidekick wants done besides talking (kept in the tracker, or handled by the app). */
data class Action(
    val type: String,
    val op: String = "",
    val amount: Long? = null,
    val text: String = "",
    val minutes: Int? = null,
    val on: Boolean? = null,
)

/** What the AI answered: words to say out loud, actions, and whether it wants a wiki lookup or a look at the TV. */
data class Reply(
    val say: String,
    val actions: List<Action> = emptyList(),
    val lookup: String = "",
    val look: Boolean = false,
)

object ReplyParser {
    private const val MAX_SAY = 600

    /** Reads the AI's answer. It's asked for one JSON object; anything else is taken as plain speech. */
    fun parse(raw: String): Reply {
        val text = raw.trim()
        val obj = extractObject(text)
        if (obj == null) return Reply(cleanSpeech(stripFences(text)))
        val say = cleanSpeech(obj.anyString("say", "reply", "text", "message"))
        val actions = ArrayList<Action>()
        val arr = obj.get("actions")
        if (arr != null && arr.isJsonArray) {
            for (el in arr.asJsonArray) {
                if (!el.isJsonObject) continue
                val a = toAction(el.asJsonObject) ?: continue
                actions.add(a)
                if (actions.size >= 8) break
            }
        }
        val lookup = obj.anyString("lookup", "wiki", "search").trim().take(80)
        val look = obj.get("look")?.let { it.isJsonPrimitive && (it.asJsonPrimitive.isBoolean && it.asBoolean || it.asString == "true") } ?: false
        return Reply(say, actions, lookup, look)
    }

    private fun toAction(o: JsonObject): Action? {
        val type = o.anyString("type", "action").trim().lowercase()
        if (type.isBlank()) return null
        val amount = o.get("amount")?.let { amountOf(it) }
        val minutes = o.get("minutes")?.let { amountOf(it) }?.toInt()
        val on = o.get("on")?.let { e ->
            if (e.isJsonPrimitive) {
                val p = e.asJsonPrimitive
                if (p.isBoolean) p.asBoolean else p.asString.equals("true", true)
            } else null
        }
        return Action(type, o.anyString("op").trim().lowercase(), amount, o.anyString("text", "goal", "note", "mission").trim().take(160), minutes, on)
    }

    /** A number from 5000, 5000.0, "5,000", "$5k" or "2.5m". */
    fun amountOf(e: JsonElement): Long? {
        if (!e.isJsonPrimitive) return null
        val p = e.asJsonPrimitive
        if (p.isNumber) return p.asDouble.let { if (it.isFinite()) it.toLong() else null }
        val s = p.asString.lowercase().replace(",", "").replace("$", "").trim()
        val m = Regex("""^(-?\d+(?:\.\d+)?)\s*([km]|thousand|million|grand)?$""").find(s) ?: return null
        val n = m.groupValues[1].toDouble()
        val mult = when (m.groupValues[2]) {
            "k", "thousand", "grand" -> 1_000.0
            "m", "million" -> 1_000_000.0
            else -> 1.0
        }
        return (n * mult).toLong()
    }

    private fun stripFences(s: String): String =
        s.replace(Regex("""^```[a-zA-Z]*\s*"""), "").replace(Regex("""\s*```$"""), "").trim()

    /** The JSON object in the text, if any (it may come wrapped in a code fence or with words around it). */
    private fun extractObject(s: String): JsonObject? {
        val start = s.indexOf('{')
        val end = s.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return try {
            val el = JsonParser.parseString(s.substring(start, end + 1))
            if (el.isJsonObject) el.asJsonObject else null
        } catch (e: Exception) {
            null
        }
    }

    /** Speech for the voice: no markdown, emojis or stage directions. */
    fun cleanSpeech(s: String): String {
        var t = s
        t = t.replace(Regex("""\*+([^*]+)\*+"""), "$1")
        t = t.replace(Regex("""(?m)^\s*[-•#>]+\s*"""), "")
        t = t.replace(Regex("""[\x{1F000}-\x{1FAFF}\x{2600}-\x{27BF}\x{FE0F}]"""), "")
        t = t.replace(Regex("""\s+"""), " ").trim()
        if (t.length > MAX_SAY) {
            val cut = t.lastIndexOf('.', MAX_SAY)
            t = if (cut > MAX_SAY / 2) t.substring(0, cut + 1) else t.substring(0, MAX_SAY)
        }
        return t
    }

    private fun JsonObject.anyString(vararg keys: String): String {
        for (k in keys) {
            val e = get(k) ?: continue
            if (e.isJsonPrimitive) return e.asString
        }
        return ""
    }
}
