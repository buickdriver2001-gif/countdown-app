package com.rideordie.sidekick

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice as TtsVoice
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/** The sidekick's voice: the phone's own text-to-speech (free, works offline with downloaded voices). */
class Voice(context: Context, private val onIdle: () -> Unit, private val onStart: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var ready = false
    private var failed = false
    private val pending = AtomicInteger(0)
    private val queued = ArrayList<String>()
    private var nextId = 0
    private lateinit var tts: TextToSpeech

    var rate = 1.05f
    var pitch = 1.0f
    var voiceName = ""

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            main.post {
                if (status == TextToSpeech.SUCCESS) {
                    ready = true
                    tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            main.post { onStart() }
                        }

                        override fun onDone(utteranceId: String?) = finished()

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) = finished()

                        override fun onError(utteranceId: String?, errorCode: Int) = finished()

                        override fun onStop(utteranceId: String?, interrupted: Boolean) = finished()
                    })
                    applySettings()
                    val waiting = queued.toList()
                    queued.clear()
                    waiting.forEach { speak(it) }
                } else {
                    failed = true
                    queued.clear()
                }
            }
        }
    }

    private fun finished() {
        if (pending.decrementAndGet() <= 0) {
            pending.set(0)
            main.post { onIdle() }
        }
    }

    val isSpeaking: Boolean get() = pending.get() > 0

    val available: Boolean get() = !failed

    /** English voices on this phone, as (id, label). */
    fun voices(): List<Pair<String, String>> {
        if (!ready) return emptyList()
        return try {
            (tts.voices ?: emptySet<TtsVoice>())
                .filter { it.locale.language == "en" && !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
                .sortedWith(compareBy({ it.locale.country != "US" }, { it.isNetworkConnectionRequired }, { it.name }))
                .map { v ->
                    val where = v.locale.displayCountry.ifBlank { v.locale.displayLanguage }
                    v.name to "${v.name.substringAfterLast('#').replace('_', ' ').replace('-', ' ')} ($where${if (v.isNetworkConnectionRequired) ", online" else ""})"
                }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun applySettings() {
        if (!ready) return
        tts.setSpeechRate(rate.coerceIn(0.5f, 2.0f))
        tts.setPitch(pitch.coerceIn(0.5f, 2.0f))
        val v = if (voiceName.isNotBlank()) tts.voices?.firstOrNull { it.name == voiceName } else null
        if (v != null) tts.setVoice(v) else tts.setLanguage(Locale.US)
    }

    /** Says [text] after anything already being said. */
    fun speak(text: String) {
        val t = text.trim()
        if (t.isEmpty() || failed) return
        if (!ready) {
            queued.add(t)
            return
        }
        pending.incrementAndGet()
        val id = "u${nextId++}"
        val result = tts.speak(t, TextToSpeech.QUEUE_ADD, Bundle(), id)
        if (result != TextToSpeech.SUCCESS) finished()
    }

    /** Stops talking right away. */
    fun stop() {
        queued.clear()
        if (ready) tts.stop()
        if (pending.getAndSet(0) > 0) main.post { onIdle() }
    }

    fun shutdown() {
        try {
            tts.stop()
            tts.shutdown()
        } catch (e: Exception) {
        }
    }
}
