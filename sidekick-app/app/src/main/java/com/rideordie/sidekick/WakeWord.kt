package com.rideordie.sidekick

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.google.gson.JsonParser
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import java.io.IOException

/**
 * Hands-free: listens on the phone, offline, for "hey partner" (Vosk, Apache 2.0). Nothing leaves the phone while it
 * waits; once it hears the phrase, the app takes over to hear the question.
 */
class WakeWord(private val context: Context) {
    companion object {
        const val PHRASE = "hey partner"
        private const val GRAMMAR = """["hey partner", "okay partner", "yo partner", "partner", "[unk]"]"""
    }

    private val main = Handler(Looper.getMainLooper())
    private var model: Model? = null
    private var loading = false
    private var service: SpeechService? = null
    private var onHeard: (() -> Unit)? = null
    private var onProblem: ((String) -> Unit)? = null
    private var wanted = false

    /** Loading the speech model the first time takes a few seconds. */
    val ready: Boolean get() = model != null

    /** Starts waiting for the phrase; [heard] is called (on the main thread) when it's said. */
    fun start(heard: () -> Unit, problem: (String) -> Unit) {
        onHeard = heard
        onProblem = problem
        wanted = true
        val m = model
        if (m == null) {
            load()
            return
        }
        if (service != null) return
        try {
            val rec = Recognizer(m, 16000.0f, GRAMMAR)
            val s = SpeechService(rec, 16000.0f)
            s.startListening(object : RecognitionListener {
                override fun onPartialResult(hypothesis: String?) = inspect(hypothesis, "partial")
                override fun onResult(hypothesis: String?) = inspect(hypothesis, "text")
                override fun onFinalResult(hypothesis: String?) = inspect(hypothesis, "text")
                override fun onError(exception: Exception?) {
                    main.post {
                        stop()
                        onProblem?.invoke("Hands-free listening stopped: ${exception?.message ?: "microphone error"}")
                    }
                }

                override fun onTimeout() {}
            })
            service = s
        } catch (e: Exception) {
            service = null
            onProblem?.invoke("Hands-free listening couldn't start: ${e.message ?: "microphone unavailable"}")
        }
    }

    private fun inspect(json: String?, field: String) {
        if (json.isNullOrBlank()) return
        val text = try {
            JsonParser.parseString(json).asJsonObject.get(field)?.asString ?: ""
        } catch (e: Exception) {
            ""
        }
        // (the phrase, or "partner" on its own: the grammar keeps everything else as [unk])
        if (Regex("""\bpartner\b""").containsMatchIn(text)) {
            main.post {
                if (service != null && wanted) {
                    stop()
                    onHeard?.invoke()
                }
            }
        }
    }

    private fun load() {
        if (loading) return
        loading = true
        try {
            LibVosk.setLogLevel(LogLevel.WARNINGS)
        } catch (e: Throwable) {
        }
        try {
            StorageService.unpack(context.applicationContext, "model-en-us", "model",
                { m: Model ->
                    main.post {
                        loading = false
                        model = m
                        if (wanted) onHeard?.let { h -> onProblem?.let { p -> start(h, p) } }
                    }
                },
                { e: IOException ->
                    main.post {
                        loading = false
                        wanted = false
                        onProblem?.invoke("Hands-free couldn't load its speech model: ${e.message}")
                    }
                })
        } catch (e: Throwable) {
            loading = false
            wanted = false
            onProblem?.invoke("Hands-free isn't supported on this phone: ${e.message}")
        }
    }

    /** Stops listening (the microphone is freed). */
    fun stop() {
        val s = service
        service = null
        if (s != null) {
            try {
                s.stop()
                s.shutdown()
            } catch (e: Exception) {
            }
        }
    }

    /** Stops and doesn't start again when the model finishes loading. */
    fun off() {
        wanted = false
        stop()
    }

    fun release() {
        off()
        try {
            model?.close()
        } catch (e: Exception) {
        }
        model = null
    }
}
