package com.rideordie.sidekick.core

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.time.ZoneId
import java.time.ZonedDateTime

/** A pretend network: records each request and answers with [handler]. */
class FakeHttp(var handler: (FakeHttp.Req) -> HttpResponse) : Http {
    class Req(val method: String, val url: String, val headers: Map<String, String>, val body: ByteArray?) {
        val json: JsonObject? get() = body?.let { runCatching { JsonParser.parseString(String(it)).asJsonObject }.getOrNull() }
    }

    val requests = ArrayList<Req>()

    override fun request(method: String, url: String, headers: Map<String, String>, body: ByteArray?, timeoutMs: Int): HttpResponse {
        val r = Req(method, url, headers, body)
        requests.add(r)
        return handler(r)
    }
}

fun ok(json: String, headers: Map<String, List<String>> = emptyMap()) = HttpResponse(200, headers, json.toByteArray())
fun status(code: Int, json: String) = HttpResponse(code, emptyMap(), json.toByteArray())

/** A Gemini answer whose text is [text]. */
fun answer(text: String): HttpResponse {
    val part = JsonObject()
    part.addProperty("text", text)
    return ok("""{"candidates":[{"content":{"role":"model","parts":[$part]},"finishReason":"STOP"}],"usageMetadata":{"promptTokenCount":100,"candidatesTokenCount":20}}""")
}

/** The last user message's text in a Gemini request. */
fun lastUserText(r: FakeHttp.Req): String {
    val contents = r.json?.getAsJsonArray("contents") ?: return ""
    val last = contents.last().asJsonObject
    return last.getAsJsonArray("parts").filter { it.asJsonObject.has("text") }.joinToString("\n") { it.asJsonObject.get("text").asString }
}

/** Every check of the core. Returns the failures (empty = all passed). */
object CoreChecks {
    private val failures = ArrayList<String>()
    private var count = 0

    private fun check(ok: Boolean, what: String) {
        count++
        if (!ok) failures.add(what)
    }

    fun runAll(): List<String> {
        failures.clear()
        count = 0
        replies()
        tracker()
        budget()
        gemini()
        wiki()
        sidekick()
        println("core checks: ${count - failures.size}/$count passed")
        return failures.toList()
    }

    private fun replies() {
        var r = ReplyParser.parse("""{"say":"Nice driving, partner.","actions":[{"type":"money","op":"add","amount":5000}],"lookup":"","look":false}""")
        check(r.say == "Nice driving, partner." && r.actions.size == 1 && r.actions[0].amount == 5000L, "reply: plain JSON")
        r = ReplyParser.parse("```json\n{\"say\": \"Let me check.\", \"lookup\": \"Jason Duval\"}\n```")
        check(r.say == "Let me check." && r.lookup == "Jason Duval", "reply: fenced JSON with a lookup")
        r = ReplyParser.parse("Sure! {\"say\":\"On it.\",\"look\":true} hope that helps")
        check(r.say == "On it." && r.look, "reply: JSON inside words, look")
        r = ReplyParser.parse("Just words, **no JSON** 😎 here.")
        check(r.say == "Just words, no JSON here." && r.actions.isEmpty(), "reply: plain words become speech (${r.say})")
        r = ReplyParser.parse("""{"say":"x","actions":[{"type":"money","op":"spend","amount":"${'$'}2.5k"},{"type":"remind","text":"stash","minutes":"15"},{"nope":1},"junk"]}""")
        check(r.actions.size == 2 && r.actions[0].amount == 2500L && r.actions[1].minutes == 15, "reply: amounts as text, bad actions skipped")
        r = ReplyParser.parse("""{"say":"y","actions":[{"type":"watch","on":"true"}]}""")
        check(r.actions.single().on == true, "reply: watch on")
        val long = "word ".repeat(300)
        check(ReplyParser.parse("{\"say\":\"$long\"}").say.length <= 600, "reply: long speech is cut")
        check(ReplyParser.parse("{\"say\":\"\"}").say == "", "reply: empty say stays empty")
    }

    private fun tracker() {
        val t = Tracker()
        val now = 1_000_000L
        check(t.apply(Action("money", "add", 5000), now) == "Cash: \$5,000", "tracker: add cash")
        t.apply(Action("money", "spend", 1200), now)
        check(t.money == 3800L, "tracker: spend cash")
        t.apply(Action("money", "set", 250_000), now)
        check(t.money == 250_000L, "tracker: set cash")
        t.apply(Action("goal_add", text = "Buy a speedboat"), now)
        t.apply(Action("goal_add", text = "Find the stash in the Keys"), now)
        t.apply(Action("goal_add", text = "Buy a speedboat"), now)
        check(t.goals.size == 2, "tracker: no duplicate goals")
        check(t.apply(Action("goal_done", text = "the speedboat"), now) == "Done: Buy a speedboat" && t.goals[0].done, "tracker: a goal ticked off by a near match")
        t.apply(Action("mission_done", text = "Find the stash"), now)
        check(t.missions.size == 1 && t.goals[1].done, "tracker: a mission ticks off the goal that names it")
        t.apply(Action("note", text = "Stash is behind the bait shop"), now)
        check(t.apply(Action("remind", text = "Check the safehouse", minutes = 10), now) == "Reminder in 10 min: Check the safehouse", "tracker: reminder")
        check(t.takeDue(now + 9 * 60_000L).isEmpty() && t.takeDue(now + 10 * 60_000L).size == 1 && t.reminders.isEmpty(), "tracker: reminders come due on time")
        check(t.apply(Action("weird"), now) == null && t.apply(Action("money"), now) == null, "tracker: nonsense is ignored")
        val back = Tracker.fromJson(t.toJson())
        check(back.money == 250_000L && back.goals.size == 2 && back.goals[0].done && back.notes.size == 1 && back.missions.size == 1, "tracker: saves and loads")
        check(Tracker.fromJson("{broken").goals.isEmpty(), "tracker: a damaged save starts fresh")
        val s = t.summary(now)
        check("Cash: \$250,000" in s && "Goals done: Buy a speedboat" in s, "tracker: summary for the AI")
        for (i in 0 until 100) t.apply(Action("goal_add", text = "Goal number $i"), now)
        check(t.goals.size <= Tracker.MAX_GOALS, "tracker: goals are capped")
    }

    private fun budget() {
        var now = ZonedDateTime.of(2026, 12, 16, 10, 0, 0, 0, ZoneId.of("America/New_York")).toInstant().toEpochMilli()
        val kv = MemoryKeyValue()
        val b = RequestBudget(kv, { now }, perMinute = 3)
        check(b.waitMs() == 0L, "budget: free at first")
        b.record(); now += 1000; b.record(); now += 1000; b.record()
        check(b.waitMs() in 57_000L..58_000L, "budget: a full minute waits for the oldest call (${b.waitMs()})")
        check(b.waitMs(reserve = 1) > 0, "budget: watch mode keeps a call spare")
        now += 58_001
        check(b.waitMs() == 0L, "budget: frees up after a minute")
        check(b.usedToday() == 3, "budget: counts today's calls")
        // Midnight in California (3 AM in New York) starts a new day
        now = ZonedDateTime.of(2026, 12, 17, 2, 59, 0, 0, ZoneId.of("America/New_York")).toInstant().toEpochMilli()
        check(b.usedToday() == 3, "budget: still the same Pacific day at 2:59 AM Eastern")
        now = ZonedDateTime.of(2026, 12, 17, 3, 0, 1, 0, ZoneId.of("America/New_York")).toInstant().toEpochMilli()
        check(b.usedToday() == 0, "budget: a new day at 3 AM Eastern")
        b.limited(20, daily = true)
        check(b.dailyCapHit() && b.waitMs() in 19_000L..20_000L, "budget: Google's slow-down is respected")
        now += 24 * 3600_000L
        check(!b.dailyCapHit(), "budget: the daily cap lifts at the reset")
        val dst = ZonedDateTime.of(2027, 3, 14, 1, 30, 0, 0, RequestBudget.PACIFIC).toInstant().toEpochMilli()
        val reset = RequestBudget.nextReset(dst)
        check(ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(reset), RequestBudget.PACIFIC).let { it.hour == 0 && it.dayOfMonth == 15 }, "budget: reset across the clock change")
    }

    private fun gemini() {
        val http = FakeHttp { answer("""{"say":"hi"}""") }
        val g = GeminiClient(http, "https://example.test", "KEY123", sleeper = {})
        val res = g.generate("gemma-4-26b-a4b-it", "SYSTEM", listOf(Message.model("orphan"), Message.user("one"), Message.user("two", byteArrayOf(1, 2, 3))))
        val req = http.requests.single()
        check(res.text == """{"say":"hi"}""", "gemini: reply text")
        check(req.url == "https://example.test/v1beta/models/gemma-4-26b-a4b-it:generateContent" && req.headers["x-goog-api-key"] == "KEY123" && "KEY123" !in req.url, "gemini: key in a header, not the address")
        val body = req.json!!
        val contents = body.getAsJsonArray("contents")
        check(contents.size() == 1 && contents[0].asJsonObject.get("role").asString == "user", "gemini: starts with the player, same-role turns merged")
        val parts = contents[0].asJsonObject.getAsJsonArray("parts")
        check(parts.size() == 3 && parts[1].asJsonObject.getAsJsonObject("inline_data").get("data").asString == "AQID", "gemini: the photo goes inline as base64")
        check(body.getAsJsonObject("systemInstruction").getAsJsonArray("parts")[0].asJsonObject.get("text").asString == "SYSTEM", "gemini: system instruction")
        check(body.getAsJsonObject("generationConfig").getAsJsonObject("thinkingConfig").get("thinkingLevel").asString == "minimal", "gemini: thinking kept minimal for speed")
        check(body.getAsJsonArray("safetySettings").size() == 4, "gemini: safety settings")

        // Thought parts are skipped
        http.handler = { ok("""{"candidates":[{"content":{"parts":[{"text":"thinking...","thought":true},{"text":"real"}]}}]}""") }
        check(g.generate("m", "", listOf(Message.user("x"))).text == "real", "gemini: thoughts are not spoken")

        // Options a model won't take are dropped, once
        var n = 0
        http.handler = { r ->
            n++
            val b = r.json!!
            when {
                b.getAsJsonObject("generationConfig").has("thinkingConfig") -> status(400, """{"error":{"code":400,"message":"Invalid JSON payload received. Unknown name \"thinkingConfig\"","status":"INVALID_ARGUMENT"}}""")
                b.has("safetySettings") -> status(400, """{"error":{"code":400,"message":"safetySettings are not supported for this model","status":"INVALID_ARGUMENT"}}""")
                b.has("systemInstruction") -> status(400, """{"error":{"code":400,"message":"Developer instruction is not enabled for models/x","status":"INVALID_ARGUMENT"}}""")
                else -> answer("ok:" + lastUserText(r).substringBefore("\n"))
            }
        }
        val r2 = g.generate("old-model", "SYS", listOf(Message.user("hello")))
        check(n == 4 && r2.text == "ok:[Instructions]", "gemini: falls back without thinking, safety and system ($n, ${r2.text})")
        n = 0
        g.generate("old-model", "SYS", listOf(Message.user("again")))
        check(n == 1, "gemini: remembers what the model can't take")

        // A model that won't take inline photos gets them through the Files API
        val calls = ArrayList<String>()
        http.handler = { r ->
            calls.add(r.url)
            when {
                r.url.endsWith("/upload/v1beta/files") -> ok("{}", mapOf("X-Goog-Upload-URL" to listOf("https://example.test/upload/session1")))
                r.url.endsWith("/upload/session1") -> ok("""{"file":{"uri":"https://example.test/v1beta/files/abc","mimeType":"image/jpeg"}}""")
                r.json!!.toString().contains("inline_data") -> status(400, """{"error":{"code":400,"message":"Inline image data is not supported for this model","status":"INVALID_ARGUMENT"}}""")
                else -> answer(r.json!!.getAsJsonArray("contents")[0].asJsonObject.getAsJsonArray("parts")[0].asJsonObject.getAsJsonObject("file_data").get("file_uri").asString)
            }
        }
        val r3 = g.generate("files-model", "", listOf(Message.user("look", byteArrayOf(9, 9))))
        check(r3.text == "https://example.test/v1beta/files/abc" && calls.size == 4, "gemini: photo through the Files API (${calls.size})")

        // Errors
        http.handler = { status(429, """{"error":{"code":429,"message":"You exceeded your current quota","status":"RESOURCE_EXHAUSTED","details":[{"@type":"type.googleapis.com/google.rpc.QuotaFailure","violations":[{"quotaMetric":"generativelanguage.googleapis.com/generate_content_free_tier_requests","quotaId":"GenerateRequestsPerDayPerProjectPerModel-FreeTier"}]},{"@type":"type.googleapis.com/google.rpc.RetryInfo","retryDelay":"37.2s"}]}}""") }
        val e1 = runCatching { g.generate("m", "", listOf(Message.user("x"))) }.exceptionOrNull()
        check(e1 is AiError.RateLimited && e1.retryAfterSec == 38 && e1.daily, "gemini: daily limit with a retry time")
        http.handler = { status(429, """{"error":{"code":429,"message":"Too many","status":"RESOURCE_EXHAUSTED","details":[{"@type":"type.googleapis.com/google.rpc.QuotaFailure","violations":[{"quotaId":"GenerateRequestsPerMinutePerProjectPerModel-FreeTier"}]}]}}""") }
        val e2 = runCatching { g.generate("m", "", listOf(Message.user("x"))) }.exceptionOrNull()
        check(e2 is AiError.RateLimited && !e2.daily && e2.retryAfterSec == 30, "gemini: per-minute limit")
        http.handler = { status(400, """{"error":{"code":400,"message":"API key not valid. Please pass a valid API key.","status":"INVALID_ARGUMENT","details":[{"@type":"type.googleapis.com/google.rpc.ErrorInfo","reason":"API_KEY_INVALID","domain":"googleapis.com"}]}}""") }
        check(runCatching { g.generate("m", "", listOf(Message.user("x"))) }.exceptionOrNull() is AiError.BadKey, "gemini: a bad key")
        http.handler = { status(404, """{"error":{"code":404,"message":"models/gone is not found","status":"NOT_FOUND"}}""") }
        check(runCatching { g.generate("gone", "", listOf(Message.user("x"))) }.exceptionOrNull() is AiError.ModelMissing, "gemini: a retired model")
        http.handler = { status(400, """{"error":{"code":400,"message":"User location is not supported for the API use.","status":"FAILED_PRECONDITION"}}""") }
        check(runCatching { g.generate("m", "", listOf(Message.user("x"))) }.exceptionOrNull() is AiError.Region, "gemini: unsupported country")
        var busy = 0
        http.handler = { busy++; if (busy == 1) status(503, """{"error":{"code":503,"message":"The model is overloaded.","status":"UNAVAILABLE"}}""") else answer("fine") }
        check(g.generate("m", "", listOf(Message.user("x"))).text == "fine" && busy == 2, "gemini: one retry when busy")
        http.handler = { ok("""{"promptFeedback":{"blockReason":"SAFETY"}}""") }
        check(runCatching { g.generate("m", "", listOf(Message.user("x"))) }.exceptionOrNull() is AiError.Blocked, "gemini: blocked answers")
        http.handler = { throw java.io.IOException("Unable to resolve host") }
        check(runCatching { g.generate("m", "", listOf(Message.user("x"))) }.exceptionOrNull() is AiError.Network, "gemini: no connection")

        // Models
        var page = 0
        http.handler = { r ->
            page++
            if ("pageToken" !in r.url) ok("""{"models":[{"name":"models/gemini-3.8-flash","displayName":"Gemini 3.8 Flash","supportedGenerationMethods":["generateContent","countTokens"]},{"name":"models/text-embedding-9","supportedGenerationMethods":["embedContent"]}],"nextPageToken":"p2"}""")
            else ok("""{"models":[{"name":"models/gemma-4-26b-a4b-it","displayName":"Gemma 4 26B","supportedGenerationMethods":["generateContent"]},{"name":"models/gemini-3.5-flash-lite","supportedGenerationMethods":["generateContent"]}]}""")
        }
        val models = g.listModels()
        check(models.map { it.id } == listOf("gemini-3.8-flash", "gemma-4-26b-a4b-it", "gemini-3.5-flash-lite") && page == 2, "gemini: lists chat models over pages")
        check(GeminiClient.pickDefault(models)?.id == "gemma-4-26b-a4b-it", "gemini: Gemma 4 picked first")
        check(GeminiClient.pickDefault(models.filter { "gemma" !in it.id })?.id == "gemini-3.8-flash", "gemini: else the newest Flash")
        check(GeminiClient.pickDefault(listOf(ModelInfo("gemini-embedding-001", "e"))) == null, "gemini: nothing usable, nothing picked")
    }

    private val PAGE_HTML = """
<div class="mw-parser-output"><aside class="portable-infobox"><h2 class="pi-title">Jason Duval</h2><h3 class="pi-data-label">Home</h3><div class="pi-data-value">Leonida Keys</div></aside>
<p><b>Jason Duval</b> is one of the two protagonists of <i>Grand Theft Auto VI</i>.<sup id="cite_ref-1" class="reference"><a href="#cite_note-1">[1]</a></sup></p>
<div id="toc" class="toc"><ul><li>1 History</li></ul></div>
<h2><span class="mw-headline" id="History">History</span><span class="mw-editsection"><span class="mw-editsection-bracket">[</span><a href="/edit">edit</a><span class="mw-editsection-bracket">]</span></span></h2>
<p>Jason grew up around grifters and later served in the army before working for drug runners in the Keys.</p>
<h2><span class="mw-headline" id="Vehicles">Vehicles</span></h2>
<p>He drives a pickup truck early in the story &amp; owns a boat docked at the marina.</p>
<table class="navbox"><tr><td>Lots of links Lots of links</td></tr></table>
<script>var x = 1;</script>
</div>""".trimIndent()

    private fun wiki() {
        val text = FandomWiki.htmlToText(PAGE_HTML)
        check("Jason Duval is one of the two protagonists" in text && "[1]" !in text && "edit" !in text && "Lots of links" !in text && "var x" !in text, "wiki: page to plain text")
        check("## History" in text && "& owns a boat" in text, "wiki: headings and entities")
        val best = FandomWiki.bestPassages(text, "what does Jason drive, his boat", 400)
        check("boat docked" in best && "protagonists" in best, "wiki: the opening plus what fits the question")
        check(FandomWiki.decodeEntities("a&#39;b&#x41;&amp;lt;") == "a'bA&lt;", "wiki: entities decode once")
        val http = FakeHttp { r ->
            when {
                "list=search" in r.url -> ok("""{"query":{"search":[{"title":"Jason Duval","pageid":1},{"title":"Jason (disambiguation)"}]}}""")
                "action=parse" in r.url -> ok(JsonObject().apply { add("parse", JsonObject().apply { addProperty("title", "Jason Duval"); addProperty("text", PAGE_HTML) }) }.toString())
                else -> status(404, "{}")
            }
        }
        val w = FandomWiki(http, "https://wiki.test")
        val notes = w.lookup("Jason Duval boat")
        check(notes != null && notes.title == "Jason Duval" && notes.url == "https://wiki.test/wiki/Jason_Duval" && "boat" in notes.text, "wiki: search then page")
        check(http.requests.all { it.headers["User-Agent"]?.startsWith("RideOrDie") == true }, "wiki: identifies itself")
        check("srsearch=Jason+Duval+boat" in http.requests[0].url, "wiki: the search is encoded")
        http.handler = { ok("""{"query":{"search":[]}}""") }
        check(w.lookup("nothing at all") == null, "wiki: nothing found")
    }

    private fun sidekick() {
        var now = 1_800_000_000_000L
        val kv = MemoryKeyValue()
        val gem = FakeHttp { answer("""{"say":"Hey."}""") }
        val wikiHttp = FakeHttp { r ->
            if ("list=search" in r.url) ok("""{"query":{"search":[{"title":"Vice City"}]}}""")
            else ok("""{"parse":{"title":"Vice City","text":"<p>Vice City is the largest city in Leonida, with beaches and a busy port.</p>"}}""")
        }
        val sk = Sidekick(GeminiClient(gem, "https://ai.test", "K", sleeper = {}), FandomWiki(wikiHttp, "https://wiki.test"),
            RequestBudget(kv, { now }), Tracker(), { now }, { ZoneId.of("America/New_York") })
        sk.persona = Persona.PLANNER
        sk.name = "Sloane"

        var out = sk.ask("hey")
        val sys = gem.requests.last().json!!.getAsJsonObject("systemInstruction").toString()
        check(out.say == "Hey." && out.calls == 1, "sidekick: a simple exchange")
        check("You are Sloane" in sys && "cool-headed planner" in sys && "Cash: not told yet" in sys, "sidekick: character, name and tracker in the instructions")

        gem.handler = { answer("""{"say":"Stacking it up.","actions":[{"type":"money","op":"add","amount":12000},{"type":"goal_add","text":"Buy a speedboat"}]}""") }
        out = sk.ask("I just made 12 grand, and I want a speedboat")
        check(out.changes == listOf("Cash: \$12,000", "Goal: Buy a speedboat") && sk.tracker.money == 12_000L, "sidekick: tracker updated from what was said")

        // A wiki lookup: the AI asks, the wiki answers, the AI answers again with the notes
        gem.handler = { r ->
            val t = lastUserText(r)
            if ("Wiki notes" in t) answer("""{"say":"Vice City's the big one: beaches and a busy port."}""")
            else answer("""{"say":"One sec.","lookup":"Vice City"}""")
        }
        out = sk.ask("what's Vice City like?")
        check(out.say.startsWith("Vice City's the big one") && out.wiki?.title == "Vice City" && out.calls == 2, "sidekick: looks it up on the wiki")
        check("largest city in Leonida" in lastUserText(gem.requests.last()), "sidekick: the wiki notes reach the AI")
        check("Cash: \$12,000" in gem.requests.last().json!!.getAsJsonObject("systemInstruction").toString(), "sidekick: the next request carries the tracker")

        // The wiki is down: it answers honestly
        wikiHttp.handler = { throw java.io.IOException("offline") }
        out = sk.ask("what's Vice City like?")
        check(out.wiki == null && "couldn't be reached" in lastUserText(gem.requests.last()), "sidekick: a wiki failure doesn't break the answer")

        // Asking about the screen without a photo: it asks to look; then with the photo
        gem.handler = { r ->
            val hasPhoto = r.json!!.toString().contains("inline_data")
            if (hasPhoto) answer("""{"say":"Three stars and a chopper on you. Lose them under the bridge!"}""")
            else answer("""{"say":"Let me see.","look":true}""")
        }
        out = sk.ask("what's going on right now?")
        check(out.wantsLook && out.say == "Let me see.", "sidekick: asks to look at the TV")
        val before = sk.historySnapshot().size
        out = sk.ask("what's going on right now?", byteArrayOf(1, 2, 3))
        check(!out.wantsLook && out.say.startsWith("Three stars") && sk.historySnapshot().size == before + 2, "sidekick: answers with the photo")
        check(sk.historySnapshot().takeLast(2)[0].text.startsWith("[showed you the TV]"), "sidekick: photos aren't kept, only a note")

        // Watch mode: nothing to say leaves the conversation alone
        gem.handler = { answer("""{"say":""}""") }
        val h = sk.historySnapshot().size
        check(sk.watch(byteArrayOf(5)).say == "" && sk.historySnapshot().size == h, "sidekick: quiet in watch mode when nothing's happening")
        gem.handler = { answer("""{"say":"Nice landing!"}""") }
        check(sk.watch(byteArrayOf(5)).say == "Nice landing!", "sidekick: reacts in watch mode")
        check(lastUserText(gem.requests.last()).startsWith("[Watch mode"), "sidekick: the watch prompt")

        // Voice commands for watch mode and reminders
        gem.handler = { answer("""{"say":"Eyes on it.","actions":[{"type":"watch","on":true},{"type":"remind","text":"Check the stash","minutes":5}]}""") }
        out = sk.ask("watch the game with me and remind me in 5 minutes to check the stash")
        check(out.watch == true && sk.tracker.reminders.size == 1, "sidekick: watch mode and reminders by voice")

        // History stays short and well formed
        gem.handler = { answer("""{"say":"ok"}""") }
        now += 61_000
        repeat(20) { now += 5_000; sk.ask("message $it") }
        val hist = sk.historySnapshot()
        check(hist.size == 14 && hist.first().role == "user" && hist.zipWithNext().all { (a, b) -> a.role != b.role }, "sidekick: history kept short, alternating")

        // A failed call leaves the conversation unchanged
        gem.handler = { status(503, """{"error":{"code":503,"message":"busy","status":"UNAVAILABLE"}}""") }
        val h2 = sk.historySnapshot()
        check(runCatching { sk.ask("anyone there?") }.exceptionOrNull() is AiError.Unavailable && sk.historySnapshot() == h2, "sidekick: failures don't change the conversation")

        // The budget: too fast, then out for the day
        gem.handler = { answer("""{"say":"ok"}""") }
        now += 120_000
        val sent = gem.requests.size
        var blocked: Throwable? = null
        for (i in 0 until 20) {
            val e = runCatching { sk.ask("spam $i") }.exceptionOrNull()
            if (e != null) { blocked = e; break }
        }
        check(blocked is AiError.RateLimited && !(blocked as AiError.RateLimited).daily && gem.requests.size - sent == 14, "sidekick: stays under the per-minute limit")
        now += 61_000
        gem.handler = { status(429, """{"error":{"code":429,"message":"quota","status":"RESOURCE_EXHAUSTED","details":[{"@type":"type.googleapis.com/google.rpc.QuotaFailure","violations":[{"quotaId":"GenerateRequestsPerDayPerProjectPerModel-FreeTier"}]}]}}""") }
        check((runCatching { sk.ask("one more") }.exceptionOrNull() as? AiError.RateLimited)?.daily == true, "sidekick: Google's daily limit")
        now += 120_000
        val sent2 = gem.requests.size
        check((runCatching { sk.ask("again") }.exceptionOrNull() as? AiError.RateLimited)?.daily == true && gem.requests.size == sent2, "sidekick: no more calls until the reset")
    }
}
