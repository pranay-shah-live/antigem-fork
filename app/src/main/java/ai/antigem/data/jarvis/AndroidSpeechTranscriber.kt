package ai.antigem.data.jarvis

import android.content.Context
import android.content.Intent
import android.os.Build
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

/** Per capture. Some services accept the extras but still return an ordinary full-session result. */
internal class SpeechSegments(minimumMs: Int) {
    var minimumMs = minimumMs
        private set
    var delivered = false
        private set

    fun begin() { delivered = false }

    fun segment(text: String, partial: String): String {
        if (minimumMs == 0) return ""
        val utterance = text.ifBlank { partial }
        if (utterance.isNotBlank()) delivered = true
        return utterance
    }

    fun fullResult(text: String, partial: String): String {
        // onResults covers the whole request. Never append already committed segments a second time.
        minimumMs = 0
        return if (delivered) partial else text.ifBlank { partial }
    }

    fun ended(elapsedMs: Long) {
        // A recognizer timing out on the first short silence ignored the request.
        if (!delivered && elapsedMs < minimumMs) minimumMs = 0
    }

    fun fallBack(): Boolean {
        if (minimumMs == 0 || delivered) return false
        minimumMs = 0
        return true
    }
}

/** Only the current session may open the recognizer. Chat and explicit dictation stay one-shot. */
class AndroidSpeechTranscriber(
    context: Context,
    private val mode: Mode = Mode.DICTATION,
    private val language: (() -> String)? = null
) : SpeechTranscriber {
    // These are recognizer hints. Jarvis still owns the reply timeout, stop and microphone release.
    enum class Mode(private val minimumMs: Int) {
        DICTATION(0), WAKE_PHRASE(300_000), FOLLOW_UP(30_000);

        internal fun segmentLengthMs(sdk: Int): Int = if (sdk >= 33) minimumMs else 0
    }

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
        private val retries = SpeechRetries(mode == Mode.WAKE_PHRASE)
        private val segments = SpeechSegments(mode.segmentLengthMs(Build.VERSION.SDK_INT))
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
                segments.begin()
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    if (tag.isNotBlank()) putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, app.packageName)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    if (Build.VERSION.SDK_INT >= 33 && segments.minimumMs > 0) {
                        putExtra(
                            RecognizerIntent.EXTRA_SEGMENTED_SESSION,
                            RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS
                        )
                        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, segments.minimumMs)
                    }
                }
                listening = true
                startedAt = SystemClock.elapsedRealtime()
                recognizer?.startListening(intent)
            } catch (_: SecurityException) {
                fail(L.components.chatInputBar.microphonePermissionRequiredForSpeech)
            } catch (_: IllegalArgumentException) {
                retryWithoutSegments()
            } catch (_: RuntimeException) {
                fail(L.components.chatInputBar.speechServiceUnavailable)
            }
        }

        private fun schedule(delay: Long) {
            if (session !== this || paused) return
            main.removeCallbacks(listen)
            main.postDelayed(listen, delay)
        }

        private fun retryWithoutSegments() {
            // Only retry a rejected request. A client error after speech started is not a capability probe.
            if (lastPartial.isNotBlank() || !segments.fallBack()) {
                fail(L.components.chatInputBar.speechServiceUnavailable)
                return
            }
            release()
            schedule(250)
        }

        private fun finishRequest(result: String? = null) {
            listening = false
            // A late end/error from a segmented request must not terminate the replacement request.
            if (segments.minimumMs > 0) release()
            val text = if (result != null) {
                segments.fullResult(result, lastPartial)
            } else {
                segments.ended(SystemClock.elapsedRealtime() - startedAt)
                lastPartial
            }
            lastPartial = ""
            if (text.isNotBlank() || segments.delivered) {
                retries.reset()
                if (text.isNotBlank()) onFinal(text)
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

            override fun onSegmentResults(segmentResults: Bundle) {
                if (!current()) return
                val utterance = segments.segment(text(segmentResults), lastPartial)
                if (utterance.isBlank()) return
                lastPartial = ""
                retries.reset()
                onFinal(utterance)
                // The same request is still recording. Starting again here replays the system sound.
            }

            override fun onEndOfSegmentedSession() {
                if (current() && segments.minimumMs > 0) finishRequest()
            }

            override fun onResults(results: Bundle?) {
                if (current()) finishRequest(text(results))
            }

            override fun onError(error: Int) {
                if (!current()) return
                listening = false
                val strings = L.components.chatInputBar
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> finishRequest()
                    SpeechRecognizer.ERROR_CLIENT -> retryWithoutSegments()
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
