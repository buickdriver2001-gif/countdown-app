package com.rideordie.sidekick

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rideordie.sidekick.core.AiError
import com.rideordie.sidekick.core.FandomWiki
import com.rideordie.sidekick.core.GeminiClient
import com.rideordie.sidekick.core.ModelInfo
import com.rideordie.sidekick.core.Outcome
import com.rideordie.sidekick.core.Persona
import com.rideordie.sidekick.core.RequestBudget
import com.rideordie.sidekick.core.Sidekick
import com.rideordie.sidekick.core.Tracker
import com.rideordie.sidekick.core.UrlHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** What the sidekick is doing right now (drives the orb and the status line). */
enum class Mood(val label: String) {
    IDLE("Ready"),
    WAITING("Say \"hey partner\""),
    LISTENING("Listening…"),
    THINKING("Thinking…"),
    LOOKING("Looking at the TV…"),
    SPEAKING("Talking"),
}

/**
 * Runs the app: the conversation, listening (button or hands-free), speaking, the camera, watch mode, reminders,
 * and settings. All screen state lives here; AI calls run on a background thread, one exchange at a time.
 */
class SidekickViewModel(app: Application) : AndroidViewModel(app) {
    val prefs = Prefs(app)
    private val http = UrlHttp()
    private val gemini = GeminiClient(http)
    private val wikiClient = FandomWiki(http)
    private val budget = RequestBudget(prefs, { System.currentTimeMillis() })
    private val tracker = Tracker.fromJson(prefs.trackerJson)
    private val sidekick = Sidekick(gemini, wikiClient, budget, tracker)

    var mood by mutableStateOf(Mood.IDLE)
        private set
    var level by mutableFloatStateOf(0f)
        private set
    var heard by mutableStateOf("")
        private set
    val chat = mutableStateListOf<ChatLine>()
    var handsFree by mutableStateOf(false)
        private set
    var cameraOn by mutableStateOf(false)
        private set
    var cameraReady by mutableStateOf(false)
        private set
    var cameraProblem by mutableStateOf<String?>(null)
        private set
    var watching by mutableStateOf(false)
        private set
    var callsToday by mutableIntStateOf(0)
        private set
    var trackerView by mutableStateOf(tracker.snapshot())
        private set
    var notice by mutableStateOf<String?>(null)
    var models by mutableStateOf<List<ModelInfo>>(emptyList())
        private set
    var keyStatus by mutableStateOf("")
        private set
    var keyOk by mutableStateOf<Boolean?>(null)
        private set
    var keyTesting by mutableStateOf(false)
        private set
    var hasKey by mutableStateOf(prefs.apiKey.isNotBlank())
        private set
    var persona by mutableStateOf(prefs.persona)
        private set
    var name by mutableStateOf(prefs.name)
        private set
    var model by mutableStateOf(prefs.model)
        private set
    var onboarded by mutableStateOf(prefs.onboarded)
        private set
    var voices by mutableStateOf<List<Pair<String, String>>>(emptyList())
        private set

    private val voice = Voice(app, onIdle = { onSpeechDone() }, onStart = { onSpeechStart() })
    private val ears = Ears(app)
    private val wake = WakeWord(app)
    val eyes = Eyes(app)
    private val exchange = Mutex()
    private var watchJob: Job? = null
    private var foreground = true
    private val tone: ToneGenerator? = try {
        ToneGenerator(AudioManager.STREAM_MUSIC, 55)
    } catch (e: Exception) {
        null
    }

    init {
        gemini.apiKey = prefs.apiKey
        if (prefs.baseUrl.isNotBlank()) gemini.baseUrl = prefs.baseUrl
        if (prefs.wikiUrl.isNotBlank()) wikiClient.baseUrl = prefs.wikiUrl
        sidekick.persona = prefs.persona
        sidekick.name = prefs.name
        if (prefs.model.isNotBlank()) sidekick.model = prefs.model
        sidekick.wikiEnabled = prefs.wikiEnabled
        sidekick.restoreHistory(prefs.loadHistory())
        chat.addAll(prefs.loadChat())
        voice.rate = prefs.speechRate
        voice.pitch = prefs.pitch
        voice.voiceName = prefs.voiceName
        callsToday = budget.usedToday()
        // (hands-free stays on between runs, if the microphone is still allowed)
        handsFree = prefs.handsFree && ContextCompat.checkSelfPermission(app, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (handsFree) mood = Mood.WAITING
        viewModelScope.launch { reminderLoop() }
    }

    // ---- Talking ----

    /** The big button: listen for one question (or stop listening). */
    fun talk() {
        if (mood == Mood.LISTENING) {
            ears.cancel()
            heard = ""
            level = 0f
            rest()
            return
        }
        if (!ears.available) {
            info("Speech recognition isn't available on this phone. You can type instead.")
            return
        }
        voice.stop()
        wake.stop()
        listen()
    }

    private fun listen() {
        mood = Mood.LISTENING
        heard = ""
        ears.listen(
            onLevel = { level = it },
            onPartial = { heard = it },
            onText = { t ->
                heard = ""
                level = 0f
                send(t)
            },
            onNothing = { msg ->
                heard = ""
                level = 0f
                if (msg != null) notice = msg
                rest()
            },
        )
    }

    /** The player said or typed [text]. */
    fun send(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        if (!hasKey) {
            info("Add your free AI key in Settings first.")
            return
        }
        wake.stop()
        addLine(ChatLine("you", t, now()))
        mood = Mood.THINKING
        viewModelScope.launch {
            exchange.withLock { converse(t, null) }
            settle()
        }
    }

    /** "What's on screen?": a photo of the TV goes with the question. */
    fun lookNow() {
        if (!hasKey) {
            info("Add your free AI key in Settings first.")
            return
        }
        wake.stop()
        voice.stop()
        val q = "What's going on on the screen right now?"
        addLine(ChatLine("you", q, now(), photo = true))
        mood = Mood.LOOKING
        viewModelScope.launch {
            exchange.withLock {
                val photo = photo()
                if (photo == null) {
                    info(cameraProblem ?: "I can't see the TV. Turn the camera on and point it at the screen.")
                } else {
                    converse(q, photo)
                }
            }
            settle()
        }
    }

    /** One exchange with the AI (with a look at the TV or a short wait if that's what it takes). */
    private suspend fun converse(text: String, photo: ByteArray?, retries: Int = 2) {
        mood = if (photo != null) Mood.LOOKING else Mood.THINKING
        val result = withContext(Dispatchers.IO) { runCatching { sidekick.ask(text, photo) } }
        callsToday = budget.usedToday()
        val out = result.getOrElse { e ->
            if (recover(e, canRetry = retries > 0)) converse(text, photo, retries - 1)
            return
        }
        if (out.wantsLook) {
            if (out.say.isNotBlank()) speak(out.say)
            mood = Mood.LOOKING
            val p = photo()
            if (p == null) {
                val msg = cameraProblem ?: "Turn the camera on and point it at the TV, then ask me again."
                addLine(ChatLine("sidekick", out.say, now()))
                info(msg)
                return
            }
            converse(text, p, retries)
            return
        }
        show(out, photo != null)
    }

    /** Deals with a failed call: says what went wrong, or (if [canRetry]) gets ready to try again and returns true. */
    private suspend fun recover(e: Throwable, canRetry: Boolean): Boolean {
        when (e) {
            is AiError.RateLimited -> {
                if (e.daily) {
                    info("We've used today's free AI allowance. It comes back at ${resetTime()}.")
                    return false
                }
                if (canRetry && e.retryAfterSec <= 12) {
                    notice = "Catching my breath (${e.retryAfterSec} s)…"
                    delay(e.retryAfterSec * 1000L + 300L)
                    notice = null
                    return true
                }
                info("Google's free tier needs a breather. Try again in ${e.retryAfterSec} seconds.")
            }
            is AiError.ModelMissing -> {
                val list = withContext(Dispatchers.IO) { runCatching { gemini.listModels() }.getOrNull() }
                val pick = list?.let { GeminiClient.pickDefault(it) }
                if (canRetry && pick != null && pick.id != sidekick.model) {
                    models = list.orEmpty()
                    chooseModel(pick.id)
                    info("The AI model changed, so I switched to ${pick.displayName}.")
                    return true
                }
                info("The AI model isn't available. Pick another in Settings.")
            }
            is AiError.BadKey -> {
                keyOk = false
                info("Your AI key isn't working. Check it in Settings.")
            }
            is AiError.Region -> info("Google's free AI isn't offered in your country, so I can't answer.")
            is AiError.Network -> info("I can't reach the internet right now.")
            is AiError.Unavailable -> info("Google's AI is busy. Try again in a moment.")
            is AiError.Blocked -> info("The AI wouldn't answer that one. Try asking another way.")
            else -> info("Something went wrong: ${e.message ?: "unknown problem"}")
        }
        return false
    }

    private fun show(out: Outcome, withPhoto: Boolean) {
        if (out.changes.isNotEmpty()) saveTracker()
        addLine(ChatLine("sidekick", out.say, now(), out.wiki?.title, out.wiki?.url, withPhoto))
        for (c in out.changes) addLine(ChatLine("info", c, now()))
        prefs.saveHistory(sidekick.historySnapshot())
        out.watch?.let { switchWatching(it) }
        speak(out.say)
    }

    /** After an exchange: talking if the answer is being spoken, otherwise back to waiting. */
    private fun settle() {
        if (voice.isSpeaking) {
            if (mood != Mood.LISTENING) mood = Mood.SPEAKING
        } else {
            rest(force = true)
        }
    }

    private fun speak(text: String) {
        if (prefs.speakReplies && voice.available) voice.speak(text)
    }

    private fun onSpeechStart() {
        wake.stop()
        if (mood != Mood.LISTENING) mood = Mood.SPEAKING
    }

    private fun onSpeechDone() {
        if (mood == Mood.SPEAKING) rest()
    }

    /** Back to waiting: hands-free listening again if it's on. */
    private fun rest(force: Boolean = false) {
        if (mood == Mood.LISTENING && ears.listening) return
        if (!force && exchange.isLocked && (mood == Mood.THINKING || mood == Mood.LOOKING)) return
        mood = if (handsFree) Mood.WAITING else Mood.IDLE
        if (handsFree && foreground && !voice.isSpeaking) {
            wake.start(heard = { onWake() }, problem = { msg ->
                handsFree = false
                prefs.handsFree = false
                if (mood == Mood.WAITING) mood = Mood.IDLE
                info(msg)
            })
        }
    }

    private fun onWake() {
        if (!handsFree || exchange.isLocked) return
        voice.stop()
        try {
            tone?.startTone(ToneGenerator.TONE_PROP_ACK, 120)
        } catch (e: Exception) {
        }
        listen()
    }

    fun switchHandsFree(on: Boolean) {
        handsFree = on
        prefs.handsFree = on
        if (on) {
            info("Hands-free is on. Say \"hey partner\", then your question.")
            rest()
        } else {
            wake.off()
            if (mood == Mood.WAITING) mood = Mood.IDLE
        }
    }

    // ---- The camera and watch mode ----

    fun setCamera(on: Boolean) {
        cameraOn = on
        cameraProblem = null
        if (!on) {
            eyes.unbind()
            cameraReady = false
            if (watching) switchWatching(false)
        }
    }

    /** Called by the camera preview once the camera is running (or couldn't start). */
    fun cameraStarted(ok: Boolean, problem: String? = null) {
        cameraReady = ok
        cameraProblem = problem
        if (!ok && problem != null) info(problem)
    }

    private suspend fun photo(): ByteArray? {
        if (!cameraOn) setCamera(true)
        var waited = 0
        while (!cameraReady && cameraProblem == null && waited < 4000) {
            delay(100)
            waited += 100
        }
        if (!cameraReady) return null
        return eyes.snap()
    }

    fun switchWatching(on: Boolean) {
        if (on == watching) return
        watching = on
        watchJob?.cancel()
        if (on) {
            if (!cameraOn) setCamera(true)
            info("Watching the TV. I'll chime in when something's happening (a look every ${prefs.watchSeconds} s).")
            watchJob = viewModelScope.launch { watchLoop() }
        } else {
            info("Stopped watching the TV.")
        }
    }

    private suspend fun watchLoop() {
        while (watching && coroutineContextActive()) {
            delay(prefs.watchSeconds * 1000L)
            if (!watching) break
            val calm = foreground && (mood == Mood.IDLE || mood == Mood.WAITING) && !voice.isSpeaking
            if (!calm || budget.dailyCapHit() || budget.waitMs(reserve = 4) > 0) continue
            if (!exchange.tryLock()) continue
            try {
                val p = photo() ?: continue
                val before = mood
                mood = Mood.LOOKING
                val result = withContext(Dispatchers.IO) { runCatching { sidekick.watch(p) } }
                callsToday = budget.usedToday()
                mood = before
                result.onSuccess { out ->
                    if (out.say.isNotBlank()) {
                        addLine(ChatLine("sidekick", out.say, now(), photo = true))
                        prefs.saveHistory(sidekick.historySnapshot())
                        speak(out.say)
                    }
                }
                result.onFailure { e ->
                    if (e is AiError.RateLimited && e.daily) {
                        info("We've used today's free AI allowance, so I stopped watching. It comes back at ${resetTime()}.")
                        watching = false
                    } else if (e is AiError.BadKey) {
                        info("Your AI key isn't working, so I stopped watching.")
                        watching = false
                    }
                }
            } finally {
                exchange.unlock()
            }
            if (!voice.isSpeaking) rest()
        }
    }

    private suspend fun coroutineContextActive(): Boolean = kotlin.coroutines.coroutineContext.isActive

    // ---- Reminders ----

    private suspend fun reminderLoop() {
        while (true) {
            delay(5000)
            val due = tracker.takeDue(now())
            if (due.isEmpty()) continue
            saveTracker()
            for (r in due) {
                addLine(ChatLine("info", "Reminder: ${r.text}", now()))
                if (mood != Mood.LISTENING) speak("Hey, reminder: ${r.text}")
            }
        }
    }

    // ---- The tracker, by hand ----

    fun setMoney(amount: Long?) = editTracker { money = amount }
    fun addGoal(text: String) = editTracker { if (text.isNotBlank()) goals.add(com.rideordie.sidekick.core.Goal(text.trim().take(140))) }
    fun toggleGoal(i: Int) = editTracker { if (i in goals.indices) goals[i] = goals[i].copy(done = !goals[i].done) }
    fun removeGoal(i: Int) = editTracker { if (i in goals.indices) goals.removeAt(i) }
    fun removeMission(i: Int) = editTracker { if (i in missions.indices) missions.removeAt(i) }
    fun addNote(text: String) = editTracker { if (text.isNotBlank()) notes.add(text.trim().take(140)) }
    fun removeNote(i: Int) = editTracker { if (i in notes.indices) notes.removeAt(i) }
    fun removeReminder(i: Int) = editTracker { if (i in reminders.indices) reminders.removeAt(i) }
    fun newSession() = editTracker { clear() }

    private fun editTracker(block: Tracker.() -> Unit) {
        tracker.edit(block)
        saveTracker()
    }

    private fun saveTracker() {
        prefs.trackerJson = tracker.toJson()
        trackerView = tracker.snapshot()
    }

    // ---- Settings ----

    /** Checks [key] by asking Google which models it can use; keeps it if it works. */
    fun testKey(key: String, then: (Boolean) -> Unit = {}) {
        val k = key.trim()
        if (k.isEmpty()) {
            keyStatus = "Paste your key first."
            keyOk = false
            return
        }
        keyTesting = true
        keyStatus = "Checking your key…"
        viewModelScope.launch {
            val old = gemini.apiKey
            gemini.apiKey = k
            val result = withContext(Dispatchers.IO) { runCatching { gemini.listModels() } }
            keyTesting = false
            result.onSuccess { list ->
                val pick = list.firstOrNull { it.id == prefs.model } ?: GeminiClient.pickDefault(list)
                if (pick == null) {
                    gemini.apiKey = old
                    keyOk = false
                    keyStatus = "The key works, but it has no chat models available."
                    then(false)
                    return@onSuccess
                }
                prefs.apiKey = k
                hasKey = true
                budget.reset()
                models = list.filter { GeminiClient.pickDefault(listOf(it)) != null }
                chooseModel(pick.id)
                keyOk = true
                keyStatus = "Your key works. Using ${pick.displayName}."
                then(true)
            }
            result.onFailure { e ->
                gemini.apiKey = old
                keyOk = false
                keyStatus = when (e) {
                    is AiError.BadKey -> "That key didn't work. Copy it again from Google AI Studio (it starts with \"AIza\")."
                    is AiError.Network -> "Couldn't reach Google. Check your internet connection."
                    is AiError.Region -> "Google's free AI isn't offered in your country."
                    is AiError.RateLimited -> "Google says to slow down. Try again in a minute."
                    else -> "Google didn't accept it: ${e.message}"
                }
                then(false)
            }
        }
    }

    /** The models the saved key can use (for the picker). */
    fun loadModels() {
        if (!hasKey || models.isNotEmpty()) return
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { runCatching { gemini.listModels() }.getOrNull() } ?: return@launch
            models = list.filter { GeminiClient.pickDefault(listOf(it)) != null }
        }
    }

    fun chooseModel(id: String) {
        prefs.model = id
        sidekick.model = id
        model = id
    }

    fun choosePersona(p: Persona) {
        val wasDefault = prefs.name == prefs.persona.defaultName
        prefs.persona = p
        persona = p
        sidekick.persona = p
        if (wasDefault) chooseName(p.defaultName)
    }

    fun chooseName(n: String) {
        prefs.name = n.ifBlank { persona.defaultName }
        name = prefs.name
        sidekick.name = name
    }

    fun refreshVoices() {
        voices = voice.voices()
    }

    fun setVoice(id: String) {
        prefs.voiceName = id
        voice.voiceName = id
        voice.applySettings()
    }

    fun setRate(r: Float) {
        prefs.speechRate = r
        voice.rate = r
        voice.applySettings()
    }

    fun setPitch(p: Float) {
        prefs.pitch = p
        voice.pitch = p
        voice.applySettings()
    }

    fun testVoice() {
        voice.stop()
        speak("Hey, it's $name. Ready when you are.")
    }

    fun setWiki(on: Boolean) {
        prefs.wikiEnabled = on
        sidekick.wikiEnabled = on
    }

    fun setSpeak(on: Boolean) {
        prefs.speakReplies = on
        if (!on) voice.stop()
    }

    fun setWatchSeconds(s: Int) {
        prefs.watchSeconds = s
    }

    fun clearChat() {
        sidekick.forget()
        chat.clear()
        prefs.saveChat(emptyList())
        prefs.saveHistory(emptyList())
    }

    fun finishOnboarding() {
        prefs.onboarded = true
        onboarded = true
        if (chat.isEmpty()) {
            val hello = "Hey, I'm $name. Tap the mic or say \"hey partner\" with hands-free on, and I've got your back."
            addLine(ChatLine("sidekick", hello, now()))
            speak(hello)
        }
    }

    /** Debug builds only: point the app at a test server (used by the automatic checks). */
    fun useTestServer(base: String, wiki: String, key: String) {
        prefs.baseUrl = base
        prefs.wikiUrl = wiki
        gemini.baseUrl = base
        wikiClient.baseUrl = wiki
        if (key.isNotBlank()) {
            prefs.apiKey = key
            gemini.apiKey = key
            hasKey = true
        }
    }

    // ---- Lifecycle ----

    fun onForeground() {
        foreground = true
        callsToday = budget.usedToday()
        if (handsFree && mood != Mood.LISTENING) rest()
    }

    fun onBackground() {
        foreground = false
        wake.stop()
        if (ears.listening) {
            ears.cancel()
            heard = ""
            level = 0f
            mood = if (handsFree) Mood.WAITING else Mood.IDLE
        }
        voice.stop()
    }

    override fun onCleared() {
        wake.release()
        ears.cancel()
        voice.shutdown()
        eyes.release()
        tone?.release()
    }

    // ---- Helpers ----

    private fun info(text: String) = addLine(ChatLine("info", text, now()))

    private fun addLine(line: ChatLine) {
        chat.add(line)
        while (chat.size > 150) chat.removeAt(0)
        prefs.saveChat(chat.toList())
    }

    private fun now() = System.currentTimeMillis()

    fun resetTime(): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(RequestBudget.nextReset(now())))
}
