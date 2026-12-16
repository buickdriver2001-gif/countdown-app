package com.rideordie.sidekick.core

import com.google.gson.JsonObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What came of one exchange. */
data class Outcome(
    /** Words to say out loud (may be empty in watch mode). */
    val say: String,
    /** Lines describing what changed in the tracker. */
    val changes: List<String> = emptyList(),
    /** The wiki page used, for credit. */
    val wiki: WikiNotes? = null,
    /** The AI needs a photo of the TV to answer: take one and call [Sidekick.ask] again with it. */
    val wantsLook: Boolean = false,
    /** Start (true) or stop (false) watch mode. */
    val watch: Boolean? = null,
    /** AI calls this exchange used. */
    val calls: Int = 0,
)

data class Turn(val role: String, val text: String)

/**
 * The sidekick's brain: keeps the conversation, builds each request (character, rules, tracker, recent talk),
 * asks the AI, looks things up on the wiki when it asks to, and applies tracker changes.
 * Calls block (run them off the main thread). One exchange at a time.
 */
class Sidekick(
    val ai: GeminiClient,
    val wiki: FandomWiki,
    val budget: RequestBudget,
    val tracker: Tracker,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) {
    @Volatile var persona: Persona = Persona.RIDE_OR_DIE
    @Volatile var name: String = Persona.RIDE_OR_DIE.defaultName
    @Volatile var model: String = "gemma-4-26b-a4b-it"
    @Volatile var wikiEnabled: Boolean = true

    private val history = ArrayList<Turn>()
    private val maxTurns = 14

    fun historySnapshot(): List<Turn> = synchronized(history) { history.toList() }

    fun forget() = synchronized(history) { history.clear() }

    fun restoreHistory(turns: List<Turn>) = synchronized(history) {
        history.clear()
        history.addAll(turns.takeLast(maxTurns))
    }

    private fun system(): String {
        val now = clock()
        val time = DateTimeFormatter.ofPattern("EEEE h:mm a", Locale.US).format(Instant.ofEpochMilli(now).atZone(zone()))
        return Prompts.system(persona, name, tracker.summary(now), time)
    }

    private fun recent(): List<Message> = synchronized(history) {
        history.takeLast(maxTurns).map { if (it.role == "user") Message.user(it.text) else Message.model(it.text) }
    }

    private fun call(messages: List<Message>, maxTokens: Int = 400): Reply {
        if (budget.dailyCapHit()) throw AiError.RateLimited(60, true, "Today's free allowance is used up")
        val wait = budget.waitMs()
        if (wait > 0) throw AiError.RateLimited(((wait + 999) / 1000).toInt(), false, "Slow down a little")
        budget.record()
        try {
            val result = ai.generate(model, system(), messages, maxTokens)
            return ReplyParser.parse(result.text)
        } catch (e: AiError.RateLimited) {
            budget.limited(e.retryAfterSec, e.daily)
            throw e
        }
    }

    /**
     * The player said (or typed) [text]; [photo] is a JPEG of the TV when they asked about the screen.
     * Throws [AiError] if the AI can't be reached; the conversation is unchanged then.
     */
    fun ask(text: String, photo: ByteArray? = null): Outcome {
        val question = text.trim().take(1000)
        val userText = if (photo != null) Prompts.withPhoto(question) else question
        val base = recent()
        var calls = 1
        var reply = call(base + Message.user(userText, photo))
        var notes: WikiNotes? = null
        val actions = ArrayList(reply.actions)
        if (reply.lookup.isNotBlank() && wikiEnabled) {
            val query = reply.lookup
            notes = try {
                wiki.lookup(query)
            } catch (e: Exception) {
                null
            }
            val follow = if (notes != null) Prompts.withWiki(question, notes) else Prompts.noWiki(question, query)
            calls++
            // (the wiki notes go in place of the question, with the photo if there was one)
            reply = call(base + Message.user(follow, photo))
            for (a in reply.actions) if (a !in actions) actions.add(a)
        }
        if (reply.look && photo == null && reply.say.length < 160) {
            return Outcome(reply.say, wantsLook = true, calls = calls)
        }
        val changes = ArrayList<String>()
        var watch: Boolean? = null
        val now = clock()
        for (a in actions) {
            if (a.type == "watch") watch = a.on ?: true
            else tracker.apply(a, now)?.let { changes.add(it) }
        }
        var say = reply.say
        if (say.isBlank()) say = if (changes.isNotEmpty()) "Got it." else "Say that again?"
        commit(if (photo != null) "[showed you the TV] $question" else question, say)
        return Outcome(say, changes, notes, false, watch, calls)
    }

    /** Watch mode: a look at the TV; the reply may be empty when nothing is worth saying. */
    fun watch(photo: ByteArray): Outcome {
        val reply = call(recent() + Message.user(Prompts.WATCH, photo), maxTokens = 200)
        val say = reply.say.trim()
        if (say.isNotEmpty()) commit("[watch mode: you glanced at the TV]", say)
        return Outcome(say, calls = 1)
    }

    private fun commit(user: String, say: String) = synchronized(history) {
        history.add(Turn("user", user))
        val o = JsonObject()
        o.addProperty("say", say)
        history.add(Turn("model", o.toString()))
        while (history.size > maxTurns) history.removeAt(0)
    }
}
