package ai.antigem.data.jarvis

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import ai.antigem.data.audio.SpeechTranscriber
import ai.antigem.i18n.L
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive

internal fun speechLanguageTag(tag: String): String =
    Locale.forLanguageTag(tag.trim().replace('_', '-')).stripExtensions().toLanguageTag()
        .takeUnless { it == "und" }.orEmpty()

/** The wake phrase expects long periods of silence. A service failing immediately still has a retry limit. */
internal class SpeechRetries(private val wakePhrase: Boolean) {
    private var failures = 0

    fun reset() { failures = 0 }

    fun nextDelay(busy: Boolean, elapsedMs: Long): Long? {
        if (wakePhrase && !busy && elapsedMs >= 2000) reset()
        if (failures >= 3) return null
        val delay = (if (busy) 600L else 250L) shl failures
        failures++
        return delay
    }
}

/** Android's recognizer ends after each sentence. Only the current session may open it again. */
class AndroidSpeechTranscriber(
    context: Context,
    private val wakePhrase: Boolean = false,
    private val language: (() -> String)? = null
) : SpeechTranscriber {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val _amp = MutableStateFlow(0.08f)
    override val latestAmplitude: StateFlow<Float> = _amp.asStateFlow()

    // Always enqueue, even on main. A UI stop must not overtake a wake session queued by a Jarvis worker.
    private var session: Session? = null
    private fun onMain(action: () -> Unit) {
        main.post { action() }
    }

    override fun startTranscriptionSession(
        scope: CoroutineScope,
        cascadeId: String,
        preCursorText: String,
        postCursorText: String,
        onPartialText: (String) -> Unit,
        onFinalText: (String) -> Unit,
        onError: (String) -> Unit
    ) = onMain {
        endSession()
        val next = Session(scope, onPartialText, onFinalText, onError)
        session = next
        main.post(next.listen)
    }

    private inner class Session(
        val scope: CoroutineScope,
        val partial: (String) -> Unit,
        val onFinal: (String) -> Unit,
        val reportError: (String) -> Unit
    ) {
        var paused = false
        var lastPartial = ""
        private val retries = SpeechRetries(wakePhrase)
        private var tag = speechLanguageTag(language?.invoke() ?: Locale.getDefault().toLanguageTag())
        private var recognizer: SpeechRecognizer? = null
        private var listening = false
        private var startedAt = 0L
        val listen = Runnable { begin() }

        fun release() {
            main.removeCallbacks(listen)
            listening = false
            val old = recognizer
            recognizer = null
            runCatching { old?.cancel() }
            runCatching { old?.destroy() }
            _amp.value = 0.08f
        }

        private fun fail(message: String) {
            if (session !== this) return
            endSession()
            reportError(message)
        }

        private fun begin() {
            if (session !== this || paused || listening) return
            if (!scope.isActive) {
                endSession()
                return
            }
            try {
                if (recognizer == null) {
                    if (!SpeechRecognizer.isRecognitionAvailable(app)) {
                        fail(L.components.chatInputBar.speechServiceUnavailable)
                        return
                    }
                    val sr = SpeechRecognizer.createSpeechRecognizer(app)
                    recognizer = sr
                    sr.setRecognitionListener(listener(sr))
                }
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    if (tag.isNotBlank()) putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, app.packageName)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                listening = true
                startedAt = SystemClock.elapsedRealtime()
                recognizer?.startListening(intent)
            } catch (_: SecurityException) {
                fail(L.components.chatInputBar.microphonePermissionRequiredForSpeech)
            } catch (_: RuntimeException) {
                fail(L.components.chatInputBar.speechServiceUnavailable)
            }
        }

        private fun schedule(delay: Long) {
            if (session !== this || paused) return
            main.removeCallbacks(listen)
            main.postDelayed(listen, delay)
        }

        private fun finishUtterance(text: String) {
            listening = false
            lastPartial = ""
            if (text.isNotBlank()) {
                retries.reset()
                onFinal(text)
                schedule(150)
            } else {
                retry(busy = false)
            }
        }

        private fun retry(busy: Boolean) {
            val delay = retries.nextDelay(busy, SystemClock.elapsedRealtime() - startedAt)
            if (delay == null) {
                fail(if (busy) L.components.chatInputBar.speechBusy else L.components.chatInputBar.noSpeechRecognized)
                return
            }
            if (busy) release()
            schedule(delay)
        }

        private fun listener(source: SpeechRecognizer) = object : RecognitionListener {
            // cancel/destroy can deliver late callbacks, including ERROR_CLIENT, after resume or a new session.
            private fun current() = session === this@Session && recognizer === source && listening && !paused
            private fun text(results: Bundle?) =
                results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()

            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                if (current()) _amp.value = ((rmsdB + 2f) / 12f).coerceIn(0.08f, 1f)
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onPartialResults(partialResults: Bundle?) {
                if (!current()) return
                val t = text(partialResults)
                if (t.isNotBlank()) {
                    lastPartial = t
                    partial(t)
                }
            }

            override fun onResults(results: Bundle?) {
                if (current()) finishUtterance(text(results).ifBlank { lastPartial })
            }

            override fun onError(error: Int) {
                if (!current()) return
                listening = false
                val strings = L.components.chatInputBar
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> finishUtterance(lastPartial)
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> retry(busy = true)
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                        // Let the recognizer choose its default once for chat. Respect Jarvis' explicit language.
                        if (language == null && tag.isNotBlank()) {
                            tag = ""
                            release()
                            schedule(250)
                        } else fail(strings.speechLanguageUnavailable)
                    }
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> fail(strings.microphonePermissionRequiredForSpeech)
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                    SpeechRecognizer.ERROR_SERVER, SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> fail(strings.speechConnection)
                    SpeechRecognizer.ERROR_AUDIO -> fail(strings.speechAudio)
                    SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> fail(strings.speechBusy)
                    else -> fail(strings.speechServiceUnavailable)
                }
            }
        }
    }

    private fun endSession() {
        val old = session
        session = null
        old?.release()
    }

    override fun stopTranscriptionSession(onDone: ((String) -> Unit)?) = onMain {
        val rest = session?.lastPartial.orEmpty()
        endSession()
        onDone?.invoke(rest)
    }

    override fun cancelTranscriptionSession() = onMain { endSession() }

    override fun pauseTranscriptionSession() = onMain {
        val current = session ?: return@onMain
        current.paused = true
        current.release()
        // Resume starts a new utterance. Keep what was already visible in the draft.
        val rest = current.lastPartial
        current.lastPartial = ""
        if (rest.isNotBlank()) current.onFinal(rest)
    }

    override fun resumeTranscriptionSession() = onMain {
        val current = session ?: return@onMain
        if (!current.paused) return@onMain
        current.paused = false
        main.post(current.listen)
    }
}
