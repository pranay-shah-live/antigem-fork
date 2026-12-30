package ai.antigem.ui.chat

import ai.antigem.data.agent.agy.AgyProvider
import ai.antigem.data.agent.codex.CodexStatus
import ai.antigem.data.agent.opencode.OpenCodeState
import ai.antigem.data.agent.opencode.OpenCodeStatus
import ai.antigem.data.agent.side.*
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.remote.BridgeInfo
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.Conversation
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal fun isSideQuestion(text: CharSequence): Boolean {
    val start = text.indexOfFirst { !it.isWhitespace() }
    return start >= 0 && text.startsWith("/btw", start, ignoreCase = true) &&
        (text.length == start + 4 || text[start + 4].isWhitespace())
}

internal fun sideQuestionText(text: String): String? =
    if (isSideQuestion(text)) text.trimStart().drop(4).trim() else null

/** Offering the hint and sending use the same host capability. The latter also needs a real session. */
internal fun supportsSideQuestions(
    chat: Conversation, claude: Pair<String, String>?, openCode: OpenCodeStatus?, agy: BridgeInfo.AgyCli?,
    codex: CodexStatus? = null
): Boolean = !chat.readOnly && !chat.isCloud && when (chat.agent) {
    AgentKind.CLAUDE -> claude?.first == chat.id && claude.second.isNotBlank()
    AgentKind.OPENCODE -> openCode?.installed == true && sideVersion(openCode.version, "2.0.0")
    AgentKind.AGY -> agy?.installed == true && sideVersion(agy.version, BridgeInfo.AGY_MIN_VERSION)
    AgentKind.CODEX -> codex?.installed == true && sideVersion(codex.version, "0.177.3")
    else -> false
}

/** Resolve on submit. Never use a new-chat default. */
internal fun ChatViewModel.sideTarget(): SideTarget? {
    val chat = currentConversation.value ?: return null
    val claude = claudeBackend.sideSession.value
    if (chat.agent !in enabledAgents.value ||
        !supportsSideQuestions(chat, claude, openCodeBackend.status.value, BridgeInfo.agyCli.value, codexBackend.status.value)) return null
    val model = when (chat.agent) {
        AgentKind.CLAUDE -> claudeBackend.selectedModelId.value
        AgentKind.CODEX -> {
            if (chat.id.startsWith("codex-new-")) return null
            codexBackend.selectedModelId.value
        }
        AgentKind.OPENCODE -> {
            if (openCodeBackend.webSessionId() != chat.id || openCodeBackend.state.value != OpenCodeState.READY) return null
            openCodeBackend.selectedModelId.value
        }
        AgentKind.AGY -> {
            if (!systemConnectionState.value.canSend || AgyProvider.blocked()) return null
            agyBackend.modelOfChat(chat.id)
        }
        else -> return null
    }
    if (isLoadingConversation.value || messages.value.none { it.conversationId == chat.id }) return null
    return SideTarget(chat.agent, chat.id, chat.workspaceUri, model, AuthPreferences.currentBridgeHttpUrl,
        AuthPreferences.currentHubUrl, AuthPreferences.pcOverride?.pcId, claude?.second?.takeIf { chat.agent == AgentKind.CLAUDE },
        if (chat.agent == AgentKind.AGY) AgyProvider.state.value.generation else 0)
}

internal enum class SideFailure { UNAVAILABLE, FAILED, TIMEOUT, STOPPED }

internal data class SideState(
    val target: SideTarget? = null,
    val open: Boolean = false,
    val history: List<SideExchange> = emptyList(),
    val pending: String? = null,
    val draft: String = "",
    val failure: SideFailure? = null
)

/** Main-thread state, scoped to one chat window. No draft store, saved state or transcript. */
internal class SideQuestionController(
    private val scope: CoroutineScope,
    private val current: () -> SideTarget?,
    val codex: CodexSideChat? = null,
    private val ask: suspend (SideTarget, String, List<SideExchange>, () -> Boolean) -> SideAnswer = SideQuestions::ask
) {
    private val mutable = MutableStateFlow(SideState())
    val state = mutable.asStateFlow()
    private var job: Job? = null

    fun reset() {
        job?.cancel()
        codex?.clear()
        job = null
        mutable.value = SideState()
    }

    fun hide() { mutable.value = mutable.value.copy(open = false) }
    fun edit(value: String) { mutable.value = mutable.value.copy(draft = value, failure = null) }

    fun stop() {
        val pending = mutable.value.pending ?: return
        job?.cancel()
        codex?.clear()
        job = null
        mutable.value = mutable.value.copy(pending = null, draft = pending, failure = SideFailure.STOPPED)
    }

    fun open(target: SideTarget, question: String): Boolean {
        if (current() != target) return false
        if (mutable.value.target != target) reset()
        val previous = mutable.value.copy(target = target, open = true)
        mutable.value = previous
        val text = question.trim()
        if (text.isEmpty()) return true
        if (previous.pending != null) return false
        mutable.value = previous.copy(pending = text, draft = "", failure = null)
        val task = scope.launch(start = CoroutineStart.LAZY) {
            val answer = try {
                if (target.agent == AgentKind.CODEX) {
                    checkNotNull(codex).ask(target, text) { current() == target }
                } else withTimeout(130_000) { ask(target, text, previous.history) { current() == target } }
            } catch (_: TimeoutCancellationException) {
                fail(target, text, SideFailure.TIMEOUT)
                return@launch
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(target, text, if (e is SideUnavailable) SideFailure.UNAVAILABLE else SideFailure.FAILED)
                return@launch
            }
            ensureActive()
            if (current() != target) return@launch reset()
            mutable.value = mutable.value.copy(
                pending = null, history = (previous.history + SideExchange(text, answer)).takeLast(20)
            )
        }
        job = task
        task.start()
        return true
    }

    private suspend fun fail(target: SideTarget, text: String, failure: SideFailure) {
        currentCoroutineContext().ensureActive()
        if (current() != target) return reset()
        mutable.value = mutable.value.copy(pending = null, failure = failure, draft = text)
    }
}
