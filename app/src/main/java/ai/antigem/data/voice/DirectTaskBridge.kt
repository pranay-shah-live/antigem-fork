package ai.antigem.data.voice

import ai.antigem.data.agent.AgentChatBackend
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.MessageRole
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Bridges a single active [AgyVoiceCall] session to a non-AGY [AgentChatBackend]
 * (Codex or OpenCode).
 *
 * Spoken user prompts are forwarded straight to [Target.backend].sendMessage. When the backend
 * finishes streaming, a short spoken outcome is sent back to Cleo through the voice WebSocket
 * (forwardToChat = false, so it never echoes into the chat VM).
 *
 * The voice agent's own audio is muted by [AgyVoiceCall.closeBridgeAudio] during task execution
 * and unmuted by [AgyVoiceCall.openBridgeAudio] only for the readback.
 */
object DirectTaskBridge {
    private const val TAG = "DirectTaskBridge"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var bridgeJob: Job? = null
    private var completionJob: Job? = null

    private var currentTarget: Target? = null
    @Volatile
    private var turnCounter: Long = 0L

    private data class Target(
        val agent: AgentKind,
        val chatId: String,
        val workspaceUri: String,
        val backend: AgentChatBackend
    )

    /** Attach the bridge to a voice call. Replaces any previous attachment. */
    fun attach(
        agent: AgentKind,
        chatId: String,
        workspaceUri: String,
        backend: AgentChatBackend
    ) {
        detach()
        currentTarget = Target(agent, chatId, workspaceUri, backend)
        Log.i(TAG, "Attached direct task bridge to ${agent.name} chat=$chatId")
        AgyVoiceCall.noteBridgeEvent("Bridge target: ${agent.name} (chat ${chatId.take(8)})")

        bridgeJob = scope.launch {
            AgyVoiceCall.finalUserSpeech.collect { speech ->
                if (currentTarget == null) return@collect
                if (!AgyVoiceCall.state.value.isBridgeCall) return@collect

                turnCounter++
                val myTurn = turnCounter
                val backend = currentTarget!!.backend

                // Cancel any pending completion monitoring from a stale task.
                completionJob?.cancel()
                completionJob = null

                // Mute any leftover Cleo audio from the previous readback before starting a new turn.
                AgyVoiceCall.closeBridgeAudio()

                // Forward the spoken prompt to the harness backend.
                backend.sendMessage(speech)
                AgyVoiceCall.noteBridgeEvent("Bridge -> ${backend.kind.name}: \"${speech.take(80)}\"")

                // Monitor isStreaming for the true→false transition (harness finished).
                completionJob = scope.launch {
                    var prev = backend.isStreaming.value
                    backend.isStreaming.collect { current ->
                        if (myTurn != turnCounter) return@collect
                        if (prev && !current) {
                            onHarnessFinished(myTurn, backend)
                        }
                        prev = current
                    }
                }
            }
        }
    }

    /** Detach the bridge and mute Cleo's audio. */
    fun detach() {
        bridgeJob?.cancel()
        bridgeJob = null
        completionJob?.cancel()
        completionJob = null
        currentTarget = null
        AgyVoiceCall.closeBridgeAudio()
        Log.i(TAG, "Detached direct task bridge")
    }

    private suspend fun onHarnessFinished(turn: Long, backend: AgentChatBackend) {
        if (turn != turnCounter) return

        // Read the last assistant message from the harness.
        val lastMsg = backend.messages.value.lastOrNull {
            it.role == MessageRole.ASSISTANT && it.content.isNotBlank()
        } ?: return

        val outcome = extractOutcome(lastMsg.content, lastMsg.thoughtText)
        if (outcome.isBlank()) return

        AgyVoiceCall.noteBridgeEvent("Bridge <- ${backend.kind.name}: readback written (${outcome.length} chars)")

        // Open the gate so Cleo's audio plays, send the framed outcome.
        // The gate closes when the voice agent signals LISTENING/IDLE (in AgyVoiceCall.onStatus),
        // with a 20s fallback timer in openBridgeAudio.
        AgyVoiceCall.openBridgeAudio()
        AgyVoiceCall.sendText(
            "Read this aloud to the user concisely:\n$outcome",
            forwardToChat = false,
            logAsUser = false
        )
    }

    /** Strip reasoning/thought text, code blocks, inline code, HTML comments, markdown, URLs and file paths. */
    private fun extractOutcome(raw: String, thoughtText: String? = null): String {
        var cleaned = raw
        val thought = thoughtText?.trim().orEmpty()
        if (thought.isNotEmpty()) {
            cleaned = cleaned.replace(thought, " ")
        }
        cleaned = cleaned
            .replace(Regex("<!--[\\s\\S]*?-->"), " ")           // HTML comments / thought blocks
            .replace(Regex("<details\\b[\\s\\S]*?</details>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("```[\\s\\S]*?```"), " ")             // fenced code blocks
            .replace(Regex("`[^`]*`"), " ")                      // inline code
            .replace(Regex("https?://\\S+"), " ")                // URLs
            .replace(Regex("\\[([^\\]]+)]\\([^)]+\\)"), "$1")   // markdown links
            .replace(FILE_PATH, " ")                             // file paths
            .replace(Regex("(?m)^\\s{0,3}#{1,6}\\s+"), " ")     // markdown headers
            .replace(Regex("\\|"), " ")                          // table separators
            .replace(Regex("\\s+"), " ")
            .trim()

        return if (cleaned.isBlank()) "" else cleaned
    }
}

private val FILE_PATH = Regex(
    "(?<![A-Za-z0-9_.])(?:" +
        "(?:[A-Za-z0-9_.-]+/)+[A-Za-z0-9_.-]+[.][A-Za-z0-9]+" +
        "|/[A-Za-z0-9_.-]+(?:/[A-Za-z0-9_.-]+)*" +
        "|(?:[.]{1,2}/)[A-Za-z0-9_.-]+(?:/[A-Za-z0-9_.-]+)*" +
    ")"
)
