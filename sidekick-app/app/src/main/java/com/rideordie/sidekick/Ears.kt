package com.rideordie.sidekick

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Hears one thing the player says, with the phone's own speech recognition (free).
 * Must be used from the main thread.
 */
class Ears(private val context: Context) {
    private var recognizer: SpeechRecognizer? = null
    private var active = false

    val available: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context)

    /**
     * Listens until the player stops talking. [onLevel] gets the loudness (0 to 1) as they speak, [onPartial] the
     * words so far, then exactly one of [onText] (what they said) or [onNothing] (silence, or an error message).
     */
    fun listen(onLevel: (Float) -> Unit, onPartial: (String) -> Unit, onText: (String) -> Unit, onNothing: (String?) -> Unit) {
        cancel()
        val r = try {
            SpeechRecognizer.createSpeechRecognizer(context)
        } catch (e: Exception) {
            onNothing("Speech recognition isn't available on this phone")
            return
        }
        recognizer = r
        active = true
        var done = false
        fun finish(block: () -> Unit) {
            if (done) return
            done = true
            active = false
            block()
            // (released after the callback returns, so the recognizer isn't destroyed from inside itself)
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                if (recognizer === r) recognizer = null
                try {
                    r.destroy()
                } catch (e: Exception) {
                }
            }
        }
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) = onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onPartialResults(partialResults: Bundle?) {
                val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!t.isNullOrBlank()) onPartial(t)
            }

            override fun onResults(results: Bundle?) {
                val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                finish { if (t.isNullOrBlank()) onNothing(null) else onText(t) }
            }

            override fun onError(error: Int) {
                val msg = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> null
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "The app needs microphone permission"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition needs a connection"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "The microphone is busy"
                    SpeechRecognizer.ERROR_AUDIO -> "The microphone couldn't be opened"
                    else -> null
                }
                finish { onNothing(msg) }
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
        }
        try {
            r.startListening(intent)
        } catch (e: Exception) {
            finish { onNothing("Speech recognition couldn't start") }
        }
    }

    val listening: Boolean get() = active

    fun cancel() {
        active = false
        recognizer?.let {
            try {
                it.cancel()
                it.destroy()
            } catch (e: Exception) {
            }
        }
        recognizer = null
    }
}
