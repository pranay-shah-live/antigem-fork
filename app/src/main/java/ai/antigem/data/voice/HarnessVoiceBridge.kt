package ai.antigem.data.voice

import ai.antigem.data.agent.AgentChatBackend
import ai.antigem.data.jev.JevMcp
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.remote.AgyHubClient
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.MessageRole
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.UUID

/**
 * Bridges a single active [AgyVoiceCall] session to a non-AGY [AgentChatBackend]
 * (Codex, OpenCode, Claude Code, DeepSeek Harness, or Local).
 *
 * Spoken user prompts go straight to [Target.backend].sendMessage without routing
 * through Jarvis or AGY task tokens. When the backend finishes streaming, a short
 * spoken summary is handed to the shadow AGY chat's PreInvocation relay, which
 * injects it into the voice agent's next turn so Cleo reads it aloud.
 */
object HarnessVoiceBridge {
    private const val TAG = "HarnessVoiceBridge"
    private const val DUPLICATE_WINDOW_MS = 1_500L
    private const val MAX_SUMMARY_CHARS = 300
    private const val JEV_TIMEOUT_MS = 1_500L
    private const val JEV_ROUTE_THRESHOLD = 0.35
    private const val JEV_ROUTE_QUESTION =
        "Does this request need coding, files, shell commands, project context, or Android device control? Answer no for simple trivia, math, greetings, or chitchat."
    private const val READBACK_PREFIX =
        "Summarize this update aloud to the user in 2 to 3 short sentences without mentioning handoffs: "
    private const val VOICE_PROMPT_SUFFIX =
        "\n\n[Voice call: you are Cleo's brain, the user is speaking to you live. Answer in 1 to 3 short sentences, " +
            "no code blocks, no internal reasoning. End with <voice>the exact short reply Cleo should speak</voice>.]"
    private const val PUSH_TRIGGER = "[voice-bridge] readback ready"
    private const val TRUNCATION_CUE = "Full details are in the chat."
    private const val REPLY_DIR = ".antigem/voice-bridge-ws"

    // The closing `-->` may be preceded by a space (`<!-- thought -->`), which used to leave the
    // reasoning text in place and let it be read aloud.
    private val THOUGHT_BLOCK_RE = Regex("<!--\\s*thought(?:\\s*:[^>]*)?\\s*-->[\\s\\S]*?<!--\\s*/thought\\s*-->", RegexOption.IGNORE_CASE)
    private val DETAILS_BLOCK_RE = Regex("<details\\b[\\s\\S]*?</details>", RegexOption.IGNORE_CASE)
    private val HTML_COMMENT_RE = Regex("<!--[\\s\\S]*?-->")
    private val FENCED_CODE_RE = Regex("```[\\s\\S]*?```")
    private val INLINE_CODE_RE = Regex("`([^`]+)`")
    private val MARKDOWN_HEADER_RE = Regex("(?m)^\\s{0,3}#{1,6}\\s+")
    private val MARKDOWN_LINK_RE = Regex("\\[([^\\]]+)]\\([^)]+\\)")
    private val URL_RE = Regex("https?://\\S+")
    private val TABLE_SEP_RE = Regex("(?m)^\\s*\\|?[\\s:-]+\\|[\\s|:-]*$")
    private val UNIX_PATH_RE = Regex("(?:/[\\w.\\-]+){2,}")
    private val WHITESPACE_RE = Regex("\\s+")
    private val VOICE_BLOCK_RE = Regex("<voice>([\\s\\S]*?)</voice>", RegexOption.IGNORE_CASE)
    private val VOICE_TAG_RE = Regex("</?voice>", RegexOption.IGNORE_CASE)
    private val READBACK_REQUEST_RE = Regex(
        "(?i)\\b(read|say|speak|repeat)\\b[^.]{0,40}\\b(aloud|again|that|previous|last|answer)\\b" +
            "|\\bwhat did (the|your) model say\\b"
    )

    data class Target(
        val agent: AgentKind,
        val chatId: String,
        val workspaceUri: String,
        val backend: AgentChatBackend
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _activeTarget = MutableStateFlow<Target?>(null)
    val activeTarget: StateFlow<Target?> = _activeTarget.asStateFlow()

    private var bridgeJob: Job? = null
    private var gateJob: Job? = null
    private var lastPromptText: String = ""
    private var lastPromptAtMs: Long = 0L
    private var lastSpokenMessageId: String? = null

    @Volatile
    private var lastSpokenSummary: String? = null
    private var wasStreaming: Boolean = false

    /**
     * Identifies the readback the gate is currently serving. Every new answer or utterance bumps it,
     * so a stale gate coroutine can never close a newer readback's gate.
     */
    @Volatile
    private var readbackSeq: Long = 0L

    @Volatile
    private var shadowCascadeId: String? = null

    @Volatile
    private var shadowHubClient: AgyHubClient? = null

    /** Records the active shadow AGY cascade so finished replies are written for the PreInvocation relay hook. */
    fun setShadowContext(cascadeId: String, hubClient: AgyHubClient) {
        shadowCascadeId = cascadeId.takeIf { it.isNotBlank() }
        shadowHubClient = hubClient
    }

    /** Resolves the real conversation ID so brand-new chats (`codex-new` / `opencode-new`) still match after creation. */
    private fun activeChatId(target: Target): String =
        target.backend.currentConversation.value?.id?.takeIf { it.isNotBlank() } ?: target.chatId

    fun attach(
        agent: AgentKind,
        chatId: String,
        workspaceUri: String,
        backend: AgentChatBackend
    ) {
        detach()
        val target = Target(
            agent = agent,
            chatId = chatId,
            workspaceUri = workspaceUri,
            backend = backend
        )
        _activeTarget.value = target
        lastPromptText = ""
        lastPromptAtMs = 0L
        lastSpokenMessageId = latestAssistantMessage(target)?.id
        wasStreaming = target.backend.isStreaming.value

        bridgeJob = scope.launch {
            launch { observeUserSpeech(target) }
            launch { observeCompletion(target) }
        }
        Log.i(TAG, "Attached voice bridge to ${agent.name} chat=$chatId")
        AgyVoiceCall.noteBridgeEvent("Bridge target: ${agent.name} (chat ${chatId.take(8)})")
    }

    fun detach() {
        val prev = _activeTarget.value
        bridgeJob?.cancel()
        bridgeJob = null
        readbackSeq++
        gateJob?.cancel()
        gateJob = null
        AgyVoiceCall.closeBridgeAudio()
        _activeTarget.value = null
        lastPromptText = ""
        lastPromptAtMs = 0L
        lastSpokenMessageId = null
        lastSpokenSummary = null
        wasStreaming = false
        shadowCascadeId = null
        shadowHubClient = null
        if (prev != null) {
            Log.i(TAG, "Detached voice bridge from ${prev.agent.name} chat=${prev.chatId}")
        }
    }

    private suspend fun observeUserSpeech(target: Target) {
        AgyVoiceCall.finalUserSpeech.collect { raw ->
            if (_activeTarget.value?.chatId != target.chatId) return@collect
            val prompt = raw.trim()
            if (prompt.isEmpty() || prompt.startsWith(READBACK_PREFIX)) return@collect

            val now = SystemClock.elapsedRealtime()
            if (prompt == lastPromptText && (now - lastPromptAtMs) < DUPLICATE_WINDOW_MS) {
                return@collect
            }
            lastPromptText = prompt
            lastPromptAtMs = now

            // Echo guard: Cleo's own readback coming back through the mic is not a new request.
            if (AgyVoiceCall.state.value.agentSpeaking && lastSpokenSummary?.let { matches(prompt, it) } == true) {
                return@collect
            }

            // Whatever the user says now supersedes a readback that is still waiting or playing.
            readbackSeq++
            gateJob?.cancel()
            gateJob = null
            AgyVoiceCall.stopSpeaking()

            val lastSummary = lastSpokenSummary
            if (lastSummary != null && READBACK_REQUEST_RE.containsMatchIn(prompt)) {
                val shadowId = shadowCascadeId
                val client = shadowHubClient
                if (shadowId != null && client != null) {
                    val token = newToken()
                    if (writeReplyForHook(client, shadowId, prompt, lastSummary, token)) {
                        AgyVoiceCall.noteBridgeEvent("Bridge: replaying last readback")
                        pushReadbackTurn(client, shadowId, token)
                        startGatePolling(client, target.agent, "", lastSummary, token)
                    }
                }
                return@collect
            }

            // Buffer the voice agent's own answer while Jev decides: a trivia answer then plays from
            // its first word instead of being cut off, and a task answer is dropped.
            AgyVoiceCall.armBridgeAudio()
            val shouldRoute = shouldRouteToHarness(target, prompt)
            if (!shouldRoute) {
                AgyVoiceCall.openBridgeAudio(60_000L)
                AgyVoiceCall.noteBridgeEvent("Bridge (Jev): kept on Gemini -> \"${prompt.take(60)}\"")
                return@collect
            }
            AgyVoiceCall.closeBridgeAudio()

            runCatching {
                AgyVoiceCall.noteBridgeEvent("Bridge -> ${target.agent.name}: \"${prompt.take(80)}\"")
                AgyVoiceCall.playBridgeAck()
                target.backend.sendMessage(prompt + VOICE_PROMPT_SUFFIX)
            }.onFailure { err ->
                Log.w(TAG, "Failed to forward prompt to ${target.agent.name}: ${err.message}")
                AgyVoiceCall.noteBridgeEvent("Bridge -> ${target.agent.name} failed: ${err.message}")
            }
        }
    }

    /** Task or trivia: trivia stays on the voice agent, tasks go to the harness. Fails open to the harness. */
    private suspend fun shouldRouteToHarness(target: Target, prompt: String): Boolean {
        val recent = target.backend.messages.value
            .filter { it.conversationId == activeChatId(target) && it.content.isNotBlank() }
            .takeLast(2)
            .joinToString("\n") { "${it.role.name}: ${it.content.take(160)}" }
        val stateText = if (recent.isNotBlank()) "Recent chat:\n$recent\n\nNew utterance: $prompt" else prompt
        val result = withTimeoutOrNull(JEV_TIMEOUT_MS) {
            runCatching {
                val args = JSONObject()
                    .put("state", stateText)
                    .put("question", JEV_ROUTE_QUESTION)
                JevMcp.call("jev_yes_no", args)
            }.getOrNull()
        } ?: return true // fail open: route to harness if Jev is slow or unreachable

        if (result.optBoolean("isError", false)) return true
        val text = result.optJSONArray("content")
            ?.optJSONObject(0)
            ?.optString("text")
            .orEmpty()
        val prob = runCatching {
            JSONObject(text).optDouble("probability_yes", Double.NaN)
        }.getOrDefault(Double.NaN)
        if (prob.isNaN()) return true
        return prob >= JEV_ROUTE_THRESHOLD
    }

    private suspend fun observeCompletion(target: Target) {
        target.backend.isStreaming.collect { streaming ->
            if (_activeTarget.value?.chatId != target.chatId) return@collect
            val finished = wasStreaming && !streaming
            wasStreaming = streaming
            if (!finished) return@collect

            val message = latestAssistantMessage(target) ?: return@collect
            if (message.id == lastSpokenMessageId) return@collect
            val summary = toSpokenSummary(message.content)
            if (summary.isBlank()) return@collect

            lastSpokenMessageId = message.id
            lastSpokenSummary = summary
            val modelTag = message.modelId?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
            val shadowId = shadowCascadeId
            val client = shadowHubClient
            if (shadowId != null) migrateShadowKey(target, shadowId)
            if (shadowId.isNullOrBlank() || client == null) {
                Log.w(TAG, "No shadow voice context, readback skipped for ${target.agent.name}")
                AgyVoiceCall.noteBridgeEvent("Bridge <- ${target.agent.name}$modelTag: readback skipped (no shadow context)")
                return@collect
            }

            // One readback at a time: this answer supersedes any pending one.
            readbackSeq++
            gateJob?.cancel()
            gateJob = null
            val token = newToken()
            if (!writeReplyForHook(client, shadowId, lastPromptText, summary, token)) {
                AgyVoiceCall.noteBridgeEvent("Bridge <- ${target.agent.name}$modelTag: readback skipped (relay write failed)")
                return@collect
            }
            AgyVoiceCall.noteBridgeEvent("Bridge <- ${target.agent.name}$modelTag: readback written (${summary.length} chars)")
            // Do not push into the middle of an answer: the voice agent would queue the turn behind it.
            val idleUntil = SystemClock.elapsedRealtime() + 3_000L
            while (AgyVoiceCall.state.value.agentSpeaking && SystemClock.elapsedRealtime() < idleUntil) {
                delay(100L)
            }
            pushReadbackTurn(client, shadowId, token)
            startGatePolling(client, target.agent, modelTag, summary, token)
        }
    }

    private suspend fun writeReplyForHook(
        client: AgyHubClient,
        shadowId: String,
        prompt: String,
        summary: String,
        token: String
    ): Boolean {
        val hub = AuthPreferences.currentHubUrl
        val homeUri = client.getLocalUserInfo(hub).getOrNull()?.second
            ?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() } ?: return false
        val now = System.currentTimeMillis()
        val replyUri = "$homeUri/$REPLY_DIR/reply-$token.json"
        val payload = JSONObject()
            .put("cascade", shadowId)
            .put("prompt", prompt)
            .put("summary", summary)
            .put("token", token)
            .put("ts", now)
            .toString()
        val b64 = Base64.encodeToString(payload.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        return client.writeFile(uri = replyUri, base64Content = b64, overwrite = false, hubUrl = hub).isSuccess
    }

    /**
     * A brand-new harness chat starts under a placeholder id; once the real id exists, move its
     * shadow mapping there so deleting the chat later actually clears it.
     */
    private fun migrateShadowKey(target: Target, shadowId: String) {
        val realId = activeChatId(target)
        if (realId == target.chatId) return
        val hub = AuthPreferences.currentHubUrl
        val entry = AgyVoicePreferences.shadowCascade(hub, target.agent.name, target.chatId) ?: return
        AgyVoicePreferences.putShadowCascade(hub, target.agent.name, realId, shadowId, entry.hookVersion)
        AgyVoicePreferences.clearShadowCascade(hub, target.agent.name, target.chatId)
    }

    /**
     * Wakes the shadow AGY chat so the readback turn happens right away instead of waiting for the
     * user's next utterance. The token in the trigger is what the hook uses to find exactly this
     * readback's record and nothing else.
     */
    private suspend fun pushReadbackTurn(client: AgyHubClient, shadowId: String, token: String) {
        val hub = AuthPreferences.currentHubUrl
        // Arm before pushing: the hook runs at once, so the readback's first words must not be dropped
        // while the marker file is being read back. Armed audio is buffered and replayed on open.
        AgyVoiceCall.armBridgeAudio()
        val res = runCatching {
            client.sendUserPrompt(cascadeId = shadowId, text = "$PUSH_TRIGGER $token", hubUrl = hub)
        }.getOrNull()
        if (res?.isSuccess == true) {
            AgyVoiceCall.noteBridgeEvent("Bridge: readback turn pushed")
        } else {
            val why = res?.exceptionOrNull()?.message ?: "send failed"
            AgyVoiceCall.noteBridgeEvent("Bridge: readback push failed ($why)")
        }
    }

    /**
     * Waits for the hook to pick this exact readback up (it writes `speaking-<token>.txt` when it
     * injects it), then arms the audio gate, which drops the previous answer's tail and buffers what
     * comes next, and opens it once the voice agent is quiet. The gate is closed when the readback's
     * audio has played. Only this readback's audio ever reaches the speaker.
     */
    private fun startGatePolling(
        client: AgyHubClient,
        agent: AgentKind,
        modelTag: String,
        expected: String,
        token: String
    ) {
        val my = ++readbackSeq
        gateJob = scope.launch {
            var opened = false
            try {
                val hub = AuthPreferences.currentHubUrl
                val homeUri = client.getLocalUserInfo(hub).getOrNull()?.second
                    ?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() } ?: return@launch
                val markerUri = "$homeUri/$REPLY_DIR/speaking-$token.txt"
                val pickupDeadline = SystemClock.elapsedRealtime() + 30_000L
                var pickedUp = false
                while (my == readbackSeq && !pickedUp && SystemClock.elapsedRealtime() < pickupDeadline) {
                    val found = runCatching { client.readFileAsBase64(markerUri, hub).isSuccess }
                        .getOrDefault(false)
                    if (found) pickedUp = true else delay(250L)
                }
                if (my != readbackSeq) return@launch
                if (!pickedUp) {
                    AgyVoiceCall.noteBridgeEvent("Bridge <- $agent$modelTag: readback not picked up, gate stays closed")
                    return@launch
                }

                // The gate was armed before the push, so the readback's audio is already buffered.
                // The voice agent often says a preamble first ("I see the readback is ready"): open
                // only on the utterance whose transcript actually carries the readback.
                var matchedSeq = -1
                val matchDeadline = SystemClock.elapsedRealtime() + 20_000L
                while (my == readbackSeq && matchedSeq < 0 && SystemClock.elapsedRealtime() < matchDeadline) {
                    val line = AgyVoiceCall.state.value.lines.lastOrNull { it.role == AgyVoiceCall.Role.AGENT }
                    if (line != null && line.seq > 0 && matches(line.text, expected)) {
                        matchedSeq = line.seq
                    } else {
                        delay(150L)
                    }
                }
                if (my != readbackSeq) return@launch
                if (matchedSeq > 0) {
                    AgyVoiceCall.openBridgeAudioFromSeq(matchedSeq, 120_000L)
                    AgyVoiceCall.noteBridgeEvent("Bridge <- $agent$modelTag: gate open on readback (seq $matchedSeq)")
                } else {
                    // Safety net: the voice agent paraphrased beyond recognition. Play what we have.
                    AgyVoiceCall.openBridgeAudio(120_000L)
                    AgyVoiceCall.noteBridgeEvent("Bridge <- $agent$modelTag: gate open (no text match)")
                }
                opened = true

                // Stay open through the readback, and through the pause between its utterances.
                // Close when the next utterance starts, or 1.5 s after the audio goes quiet.
                var spoke = false
                var idleSince = 0L
                val playDeadline = SystemClock.elapsedRealtime() + 120_000L
                while (my == readbackSeq && SystemClock.elapsedRealtime() < playDeadline) {
                    val now = SystemClock.elapsedRealtime()
                    if (matchedSeq > 0 && AgyVoiceCall.currentAudioSeq() > matchedSeq) break
                    if (AgyVoiceCall.state.value.agentSpeaking) {
                        spoke = true
                        idleSince = 0L
                    } else if (spoke) {
                        if (idleSince == 0L) idleSince = now
                        else if (now - idleSince >= 1_500L) break
                    }
                    delay(150L)
                }
                if (my != readbackSeq) return@launch
                if (!spoke) AgyVoiceCall.noteBridgeEvent("Bridge <- $agent$modelTag: no readback audio")
            } finally {
                if (my == readbackSeq) {
                    AgyVoiceCall.closeBridgeAudio()
                    if (opened) AgyVoiceCall.noteBridgeEvent("Bridge <- $agent$modelTag: gate closed")
                }
            }
        }
    }

    /**
     * Enough shared words to say the heard text is the expected readback. The voice agent may
     * spell numbers out ("sixty-six percent" for "66%"), so exact equality would never match.
     */
    internal fun matches(heard: String, expected: String): Boolean {
        fun words(s: String) = s.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }
        val h = words(heard).toSet()
        val e = words(expected)
        if (h.isEmpty() || e.isEmpty()) return false
        return e.count { it in h }.toDouble() / e.size >= 0.5
    }

    private fun newToken(): String = UUID.randomUUID().toString().replace("-", "").take(12)

    private fun latestAssistantMessage(target: Target) =
        activeChatId(target).let { currentId ->
            target.backend.messages.value.lastOrNull {
                it.conversationId == currentId &&
                    it.role == MessageRole.ASSISTANT &&
                    it.author == null &&
                    it.content.isNotBlank()
            }
        }

    internal fun toSpokenSummary(raw: String, maxChars: Int = MAX_SUMMARY_CHARS): String {
        // Strip reasoning and tool noise BEFORE looking for <voice>: the model's own thinking often
        // mentions the tag, and extracting from the raw text would read the reasoning aloud.
        val stripped = raw
            .replace(THOUGHT_BLOCK_RE, " ")
            .replace(DETAILS_BLOCK_RE, " ")
            .replace(HTML_COMMENT_RE, " ")
        val voiced = VOICE_BLOCK_RE.findAll(stripped).lastOrNull()?.groupValues?.get(1)?.trim()
        val source = if (!voiced.isNullOrBlank()) voiced else stripped
        val hadCodeBlock = FENCED_CODE_RE.containsMatchIn(source)
        val cleaned = source
            .replace(FENCED_CODE_RE, " ")
            .replace(TABLE_SEP_RE, " ")
            .replace(MARKDOWN_HEADER_RE, "")
            .replace(MARKDOWN_LINK_RE, "$1")
            .replace(URL_RE, "")
            .replace(INLINE_CODE_RE, "$1")
            .replace(VOICE_TAG_RE, " ")
            .replace("|", " ")
            .replace(UNIX_PATH_RE) { match -> match.value.substringAfterLast('/') }
            .replace(WHITESPACE_RE, " ")
            .trim()

        if (cleaned.isBlank()) {
            return if (hadCodeBlock) TRUNCATION_CUE else ""
        }

        val wasTruncated = cleaned.length > maxChars
        val body = if (wasTruncated) {
            val budget = (maxChars - TRUNCATION_CUE.length - 2).coerceAtLeast(1)
            cleaned.take(budget).substringBeforeLast(' ').ifBlank {
                cleaned.take(budget)
            }.trimEnd(',', ';', ':', '-') + "…"
        } else {
            cleaned
        }

        val needsCue = hadCodeBlock || wasTruncated
        return if (needsCue && !body.contains("in the chat", ignoreCase = true)) {
            "$body $TRUNCATION_CUE"
        } else {
            body
        }
    }
}
