package com.rideordie.sidekick.core

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException
import java.util.Base64

/** What can go wrong talking to the AI, in terms the app can explain. */
sealed class AiError(message: String) : Exception(message) {
    /** The key is wrong, revoked, or not allowed to use the Gemini API. */
    class BadKey(message: String) : AiError(message)

    /** Too many requests: wait [retryAfterSec]; [daily] means the free daily allowance is used up. */
    class RateLimited(val retryAfterSec: Int, val daily: Boolean, message: String) : AiError(message)

    /** Google's servers are busy or failing; try again shortly. */
    class Unavailable(message: String) : AiError(message)

    /** The AI declined to answer (its safety filter). */
    class Blocked(message: String) : AiError(message)

    /** The chosen model no longer exists (models get retired); pick another. */
    class ModelMissing(message: String) : AiError(message)

    /** The free Gemini API isn't offered where the phone is. */
    class Region(message: String) : AiError(message)

    /** No connection, or it dropped. */
    class Network(message: String) : AiError(message)

    /** Anything else the API refused. */
    class BadRequest(message: String) : AiError(message)
}

data class ModelInfo(val id: String, val displayName: String)

/** A piece of a message: text, or a JPEG photo. */
class Part private constructor(val text: String?, val jpeg: ByteArray?) {
    companion object {
        fun text(t: String) = Part(t, null)
        fun jpeg(bytes: ByteArray) = Part(null, bytes)
    }
}

/** One turn of the conversation: role is "user" or "model". */
class Message(val role: String, val parts: List<Part>) {
    companion object {
        fun user(text: String, jpeg: ByteArray? = null) =
            Message("user", if (jpeg != null) listOf(Part.jpeg(jpeg), Part.text(text)) else listOf(Part.text(text)))

        fun model(text: String) = Message("model", listOf(Part.text(text)))
    }
}

class GenerateResult(val text: String, val promptTokens: Int, val outputTokens: Int)

/**
 * The Gemini API (Google AI Studio keys), used on its free tier. Sends the key in a header, never in the URL.
 * Some models don't take every option (thinking level, safety settings, system instructions, photos sent
 * inline); when the API says so, the option is dropped for that model and the request is sent again.
 */
class GeminiClient(
    private val http: Http,
    @Volatile var baseUrl: String = DEFAULT_BASE,
    @Volatile var apiKey: String = "",
    private val sleeper: (Long) -> Unit = { Thread.sleep(it) },
) {
    companion object {
        const val DEFAULT_BASE = "https://generativelanguage.googleapis.com"
        private val SAFETY_CATEGORIES = listOf(
            "HARM_CATEGORY_HARASSMENT", "HARM_CATEGORY_HATE_SPEECH",
            "HARM_CATEGORY_SEXUALLY_EXPLICIT", "HARM_CATEGORY_DANGEROUS_CONTENT",
        )

        /** The best free model on offer: Gemma 4 first (generous free limits, sees photos), then Flash models. */
        fun pickDefault(models: List<ModelInfo>): ModelInfo? {
            if (models.isEmpty()) return null
            fun score(m: ModelInfo): Int {
                val id = m.id.lowercase()
                if (listOf("embedding", "image", "tts", "audio", "live", "veo", "imagen", "aqa", "robotics", "computer")
                        .any { it in id }) return -1
                var s = 0
                when {
                    id == "gemma-4-26b-a4b-it" -> s = 1000
                    id == "gemma-4-31b-it" -> s = 950
                    id.startsWith("gemma-4") && id.endsWith("-it") -> s = 900
                    "flash" in id && "lite" !in id -> s = 700
                    "flash" in id -> s = 600
                    id.startsWith("gemma") && id.endsWith("-it") -> s = 500
                    else -> s = 100
                }
                if ("preview" in id || "exp" in id) s -= 150
                // (newer version numbers first among equals)
                val ver = Regex("""(\d+)\.(\d+)""").find(id)
                if (ver != null) s += ver.groupValues[1].toInt() * 10 + ver.groupValues[2].toInt()
                return s
            }
            return models.filter { score(it) >= 0 }.maxByOrNull { score(it) }
        }
    }

    private val noThinking = HashSet<String>()
    private val noSafety = HashSet<String>()
    private val noSystem = HashSet<String>()
    private val noInline = HashSet<String>()

    /** The models this key can use for chat. */
    fun listModels(): List<ModelInfo> {
        val out = ArrayList<ModelInfo>()
        var page: String? = null
        for (i in 0 until 5) {
            val url = "$baseUrl/v1beta/models?pageSize=200" + (page?.let { "&pageToken=" + java.net.URLEncoder.encode(it, "UTF-8") } ?: "")
            val resp = send("GET", url, null, 20_000)
            if (resp.code != 200) throw errorOf(resp)
            val root = JsonParser.parseString(resp.text).asJsonObject
            root.getAsJsonArray("models")?.forEach { el ->
                val m = el.asJsonObject
                val methods = m.getAsJsonArray("supportedGenerationMethods")?.map { it.asString } ?: emptyList()
                if ("generateContent" in methods) {
                    val id = m.str("name").removePrefix("models/")
                    out.add(ModelInfo(id, m.str("displayName").ifBlank { id }))
                }
            }
            page = root.str("nextPageToken").ifBlank { null }
            if (page == null) break
        }
        return out
    }

    /** One reply from [model] to the conversation [messages] (the last one from the player). */
    fun generate(model: String, system: String, messages: List<Message>, maxTokens: Int = 400, temperature: Double = 0.9): GenerateResult {
        var attempt = 0
        val hasImage = messages.any { m -> m.parts.any { it.jpeg != null } }
        while (true) {
            attempt++
            val body = buildBody(model, system, messages, maxTokens, temperature)
            val resp = send("POST", "$baseUrl/v1beta/models/$model:generateContent", body.toString().toByteArray(Charsets.UTF_8), 60_000)
            if (resp.code == 200) return parseResult(resp.text)
            val err = errorOf(resp)
            if (resp.code == 400 && err is AiError.BadRequest && attempt <= 5) {
                val m = (err.message ?: "").lowercase()
                when {
                    model !in noThinking && "thinking" in m -> { noThinking.add(model); continue }
                    model !in noSafety && ("safety" in m || "harm_category" in m || "harm category" in m) -> { noSafety.add(model); continue }
                    model !in noSystem && ("system" in m || "developer instruction" in m) -> { noSystem.add(model); continue }
                    hasImage && model !in noInline && ("inline" in m || "image" in m || "mime" in m || "blob" in m) -> { noInline.add(model); continue }
                }
            }
            if (err is AiError.Unavailable && attempt == 1) {
                sleeper(1500)
                continue
            }
            throw err
        }
    }

    private fun send(method: String, url: String, body: ByteArray?, timeoutMs: Int): HttpResponse {
        val headers = HashMap<String, String>()
        headers["x-goog-api-key"] = apiKey
        if (body != null) headers["Content-Type"] = "application/json; charset=utf-8"
        return try {
            http.request(method, url, headers, body, timeoutMs)
        } catch (e: IOException) {
            throw AiError.Network(e.message ?: "No connection")
        }
    }

    private fun buildBody(model: String, system: String, messages: List<Message>, maxTokens: Int, temperature: Double): JsonObject {
        val root = JsonObject()
        val contents = JsonArray()
        // (the conversation must alternate and start with the player; neighbours of one role are merged)
        val merged = ArrayList<Pair<String, MutableList<Part>>>()
        for (m in messages) {
            if (merged.isNotEmpty() && merged.last().first == m.role) merged.last().second.addAll(m.parts)
            else merged.add(m.role to m.parts.toMutableList())
        }
        while (merged.isNotEmpty() && merged.first().first != "user") merged.removeAt(0)
        val sysInline = model in noSystem && system.isNotBlank()
        merged.forEachIndexed { i, (role, parts) ->
            val c = JsonObject()
            c.addProperty("role", role)
            val arr = JsonArray()
            if (i == 0 && sysInline) arr.add(textPart("[Instructions]\n$system\n[End of instructions]"))
            for (p in parts) {
                if (p.text != null) arr.add(textPart(p.text))
                else if (p.jpeg != null) arr.add(imagePart(model, p.jpeg))
            }
            c.add("parts", arr)
            contents.add(c)
        }
        root.add("contents", contents)
        if (!sysInline && system.isNotBlank()) {
            val si = JsonObject()
            val arr = JsonArray()
            arr.add(textPart(system))
            si.add("parts", arr)
            root.add("systemInstruction", si)
        }
        val gc = JsonObject()
        gc.addProperty("maxOutputTokens", maxTokens)
        gc.addProperty("temperature", temperature)
        if (model !in noThinking) {
            val tc = JsonObject()
            tc.addProperty("thinkingLevel", "minimal")
            gc.add("thinkingConfig", tc)
        }
        root.add("generationConfig", gc)
        if (model !in noSafety) {
            val arr = JsonArray()
            for (c in SAFETY_CATEGORIES) {
                val s = JsonObject()
                s.addProperty("category", c)
                s.addProperty("threshold", "BLOCK_ONLY_HIGH")
                arr.add(s)
            }
            root.add("safetySettings", arr)
        }
        return root
    }

    private fun textPart(t: String): JsonObject {
        val o = JsonObject()
        o.addProperty("text", t)
        return o
    }

    private fun imagePart(model: String, jpeg: ByteArray): JsonObject {
        val o = JsonObject()
        if (model in noInline) {
            val fd = JsonObject()
            fd.addProperty("mime_type", "image/jpeg")
            fd.addProperty("file_uri", uploadJpeg(jpeg))
            o.add("file_data", fd)
        } else {
            val id = JsonObject()
            id.addProperty("mime_type", "image/jpeg")
            id.addProperty("data", Base64.getEncoder().encodeToString(jpeg))
            o.add("inline_data", id)
        }
        return o
    }

    /** The Files API (for models that won't take a photo inline): returns the file's URI. */
    private fun uploadJpeg(jpeg: ByteArray): String {
        val startHeaders = mapOf(
            "x-goog-api-key" to apiKey,
            "X-Goog-Upload-Protocol" to "resumable",
            "X-Goog-Upload-Command" to "start",
            "X-Goog-Upload-Header-Content-Length" to jpeg.size.toString(),
            "X-Goog-Upload-Header-Content-Type" to "image/jpeg",
            "Content-Type" to "application/json",
        )
        val start = try {
            http.request("POST", "$baseUrl/upload/v1beta/files", startHeaders, """{"file":{"display_name":"tv-frame"}}""".toByteArray(), 30_000)
        } catch (e: IOException) {
            throw AiError.Network(e.message ?: "No connection")
        }
        if (start.code !in 200..299) throw errorOf(start)
        val url = start.header("x-goog-upload-url") ?: throw AiError.BadRequest("The photo upload wasn't accepted")
        val up = try {
            http.request("POST", url, mapOf("X-Goog-Upload-Offset" to "0", "X-Goog-Upload-Command" to "upload, finalize"), jpeg, 60_000)
        } catch (e: IOException) {
            throw AiError.Network(e.message ?: "No connection")
        }
        if (up.code !in 200..299) throw errorOf(up)
        val file = JsonParser.parseString(up.text).asJsonObject.getAsJsonObject("file")
            ?: throw AiError.BadRequest("The photo upload gave no file")
        return file.str("uri").ifBlank { throw AiError.BadRequest("The photo upload gave no file") }
    }

    private fun parseResult(text: String): GenerateResult {
        val root = try {
            JsonParser.parseString(text).asJsonObject
        } catch (e: Exception) {
            throw AiError.BadRequest("The AI sent back something unreadable")
        }
        val usage = root.getAsJsonObject("usageMetadata")
        val promptTokens = usage?.get("promptTokenCount")?.asInt ?: 0
        val outTokens = usage?.get("candidatesTokenCount")?.asInt ?: 0
        val cands = root.getAsJsonArray("candidates")
        if (cands == null || cands.size() == 0) {
            val reason = root.getAsJsonObject("promptFeedback")?.str("blockReason") ?: ""
            throw AiError.Blocked(if (reason.isNotBlank()) "Blocked ($reason)" else "No answer came back")
        }
        val cand = cands[0].asJsonObject
        val sb = StringBuilder()
        cand.getAsJsonObject("content")?.getAsJsonArray("parts")?.forEach { p ->
            val po = p.asJsonObject
            val thought = po.get("thought")?.let { it.isJsonPrimitive && it.asBoolean } ?: false
            if (!thought && po.has("text")) sb.append(po.get("text").asString)
        }
        val finish = cand.str("finishReason")
        if (sb.isBlank() && finish in setOf("SAFETY", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII", "RECITATION", "IMAGE_SAFETY")) {
            throw AiError.Blocked("Blocked ($finish)")
        }
        return GenerateResult(sb.toString(), promptTokens, outTokens)
    }

    /** Turns an error reply into an [AiError]. */
    fun errorOf(resp: HttpResponse): AiError {
        var message = ""
        var status = ""
        var reason = ""
        var retry = -1
        var daily = false
        try {
            val err = JsonParser.parseString(resp.text).asJsonObject.getAsJsonObject("error")
            if (err != null) {
                message = err.str("message")
                status = err.str("status")
                err.getAsJsonArray("details")?.forEach { d ->
                    val o = d.asJsonObject
                    val type = o.str("@type")
                    if (type.endsWith("ErrorInfo")) reason = o.str("reason")
                    if (type.endsWith("RetryInfo")) retry = parseDelay(o.str("retryDelay"))
                    if (type.endsWith("QuotaFailure")) {
                        o.getAsJsonArray("violations")?.forEach { v ->
                            val vo = v.asJsonObject
                            val q = (vo.str("quotaId") + " " + vo.str("quotaMetric")).lowercase()
                            if ("perday" in q || "per_day" in q || "daily" in q) daily = true
                        }
                    }
                }
            }
        } catch (e: Exception) {
            message = resp.text.take(200)
        }
        val lower = message.lowercase()
        return when {
            resp.code == 429 || status == "RESOURCE_EXHAUSTED" ->
                AiError.RateLimited(if (retry > 0) retry else 30, daily || "per day" in lower || "daily" in lower, message.ifBlank { "Too many requests" })
            reason == "API_KEY_INVALID" || "api key not valid" in lower || "api key expired" in lower ->
                AiError.BadKey(message.ifBlank { "The key isn't valid" })
            resp.code == 401 || (resp.code == 403 && ("api key" in lower || "permission" in lower || status == "PERMISSION_DENIED")) ->
                AiError.BadKey(message.ifBlank { "The key isn't allowed to use the Gemini API" })
            "location is not supported" in lower || "not available in your country" in lower ->
                AiError.Region(message)
            resp.code == 404 -> AiError.ModelMissing(message.ifBlank { "That model isn't available" })
            resp.code >= 500 -> AiError.Unavailable(message.ifBlank { "Google's servers are busy" })
            else -> AiError.BadRequest(message.ifBlank { "The request was refused (${resp.code})" })
        }
    }

    private fun parseDelay(s: String): Int {
        val m = Regex("""([\d.]+)s""").find(s) ?: return -1
        return kotlin.math.ceil(m.groupValues[1].toDouble()).toInt().coerceAtLeast(1)
    }
}

internal fun JsonObject.str(key: String): String {
    val e: JsonElement = get(key) ?: return ""
    return if (e.isJsonPrimitive) e.asString else ""
}
