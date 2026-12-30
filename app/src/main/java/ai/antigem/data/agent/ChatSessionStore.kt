package ai.antigem.data.agent

import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.ChatAttachment
import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.Conversation
import ai.antigem.domain.model.ToolCall
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * State of the chat on screen, shared between ChatViewModel and the agent backend that owns the active conversation.
 */
class ChatSessionStore {
    /** Only set during a synchronous composer handoff. Background/queue sends keep their own IDs. */
    internal var sending: ComposerStart? = null
    val sendingClientId: String? get() = sending?.id
    var onSendCancelled: (String) -> Unit = {}
    var onSendQueued: (String) -> Unit = {}

    /** Terminal events for the app-managed queue. Other sessions (Teams, Jarvis) have no listener. */
    var onTurnEnded: (AgentKind, String, Boolean, Boolean) -> Unit = { _, _, _, _ -> }
    var onThreadMoved: (AgentKind, String, String) -> Unit = { _, _, _ -> }
    /** Optional client metadata follows a new thread ID before the replacement becomes visible. */
    var beforeThreadMoved: suspend (AgentKind, String, String) -> Unit = { _, _, _ -> }

    val conversations = MutableStateFlow<List<Conversation>>(emptyList())
    val currentConversation = MutableStateFlow<Conversation?>(null)
    /** The unsent conversation using the shared New Chat draft. */
    val newChatDraftId = MutableStateFlow<String?>(null)
    val messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val conversationError = MutableStateFlow<String?>(null)
    val userEmail = MutableStateFlow<String?>(null)
    val attachments = MutableStateFlow<List<ChatAttachment>>(emptyList())
    /** Copies across all drafts, including the one left when opening a saved chat. */
    val attachmentProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val terminatedToolDialog = MutableStateFlow<Pair<ToolCall, String>?>(null)

    fun activeAgent(scope: CoroutineScope, fallback: AgentKind) = currentConversation
        .map { it?.agent ?: fallback }
        .stateIn(scope, SharingStarted.Eagerly, fallback)

    /** Pause first so an immediate terminal callback cannot release the next row. */
    fun stop(queue: ai.antigem.data.agent.queue.MessageQueueManager, backend: AgentChatBackend) {
        currentConversation.value?.let { queue.finished(it.agent, it.id, stopped = true, userStop = true) }
        backend.stopStreaming()
    }

    /** Bind once at the main chat composition root. Auxiliary sessions keep the no-op callbacks. */
    fun bindQueue(
        scope: CoroutineScope,
        ended: (AgentKind, String, Boolean, Boolean) -> Unit,
        moved: (AgentKind, String, String) -> Unit,
    ) {
        onTurnEnded = { agent, id, failed, stopped ->
            scope.launch { ended(agent, id, failed, stopped) }
        }
        onThreadMoved = { agent, from, to ->
            scope.launch { moved(agent, from, to) }
        }
    }
}

/** Serializes Stop with the boundary where a composer request leaves the client.
 * A start RPC that returns a turn ID can defer Stop until that exact ID is known. */
internal class ComposerStart(val id: String) {
    private enum class Stage { PREPARING, STARTING, SENT }
    private var stage = Stage.PREPARING
    private var stopped = false

    @Synchronized fun submitted() = stage == Stage.SENT

    /** True if the pending operation owns cancellation. Otherwise interrupt the running turn. */
    @Synchronized fun stop(): Boolean {
        if (stage == Stage.SENT) return false
        stopped = true
        return true
    }

    @Synchronized fun beginWrite(awaitStart: Boolean = false): Boolean {
        if (stopped || stage != Stage.PREPARING) return false
        stage = if (awaitStart) Stage.STARTING else Stage.SENT
        return true
    }

    @Synchronized fun finishStart(): Boolean {
        stage = Stage.SENT
        return stopped
    }
}
