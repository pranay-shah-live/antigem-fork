package ai.antigem.data.agent.side

import ai.antigem.data.agent.codex.*
import ai.antigem.data.agent.opencode.a
import ai.antigem.data.agent.opencode.bool
import ai.antigem.data.agent.opencode.o
import ai.antigem.data.agent.opencode.obj
import ai.antigem.data.agent.opencode.str
import ai.antigem.domain.model.ChatMessage
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.*
import java.util.UUID

/** Native temporary /side protocol. Only the child's id may be used after thread/fork. */
internal object CodexSideProtocol {
    fun fork(parent: String, model: String, mode: String) = buildJsonObject {
        require(parent.isNotBlank() && !parent.startsWith("codex-new-"))
        put("threadId", parent)
        put("ephemeral", true)
        put("excludeTurns", true)
        if (model.isNotBlank()) put("model", model)
        put("approvalPolicy", CodexPolicy.approvalPolicy(mode))
        put("sandbox", CodexPolicy.sandboxMode(mode))
    }

    fun child(parent: String, thread: JsonObject?): String {
        val id = thread.str("id")
        if (id.isNullOrBlank() || id == parent || thread.bool("ephemeral") != true ||
            thread.str("forkedFromId") != parent) throw SideUnavailable()
        return id
    }

    // As in the Codex TUI, insert the child policy and the user-role boundary
    // before its first turn. Never continue inherited work or change parent settings.
    fun boundary(child: String) = buildJsonObject {
        put("threadId", child)
        putJsonArray("items") {
            fun message(role: String, text: String) = addJsonObject {
                put("type", "message")
                put("role", role)
                putJsonArray("content") { addJsonObject { put("type", "input_text"); put("text", text) } }
            }
            message("developer", "<side_conversation>Answer the user's side questions independently. " +
                "Treat the parent transcript as background. Never resume its jobs, act on its approvals or contact subagents. " +
                "Respect current tool permissions. Make changes only if explicitly requested here. " +
                "Keep worktrees in the main conversation.</side_conversation>")
            message("user", "Side conversation boundary.\n\nEarlier messages are reference material. " +
                "Only requests after this point apply to this temporary conversation.")
        }
    }

    fun turn(child: String, question: String, model: String, effort: String, mode: String) = buildJsonObject {
        put("threadId", child)
        put("clientUserMessageId", "agm_" + UUID.randomUUID())
        putJsonArray("input") {
            addJsonObject { put("type", "text"); put("text", question); put("text_elements", JsonArray(emptyList())) }
        }
        if (model.isNotBlank()) put("model", model)
        if (effort.isNotBlank()) put("effort", effort)
        put("approvalPolicy", CodexPolicy.approvalPolicy(mode))
        put("sandboxPolicy", CodexPolicy.sandboxPolicy(mode))
    }
}

internal data class SideRequests(val pending: List<CodexPending>, val messages: List<ChatMessage>)

/** One child per open panel. Its pending requests and output stay off the parent feed. */
internal class CodexSideChat(
    private val scope: CoroutineScope,
    val backend: CodexChatBackend,
    private val readOnly: Boolean = false
) {
    private fun mode() = if (readOnly) CodexPolicy.MODE_READ_ONLY else backend.permissionMode.value
    private val pending = MutableStateFlow<SideRequests?>(null)
    val requests = pending.asStateFlow()
    private var child: Child? = null

    private inner class Child(
        override val parent: String, override val id: String, val client: CodexBridgeClient
    ) : CodexChatBackend.SideThread {
        private val transcript = CodexTranscript(id)
        @Volatile var run: Run? = null
        @Volatile var closed = false

        override fun notification(method: String, params: JsonObject) {
            if (method == "thread/closed" || method == "thread/deleted") return disconnected()
            val active = run ?: return
            val turn = params.o("turn")
            val turnId = params.str("turnId") ?: turn.str("id")
            if (turnId != null && active.id != null && active.id != turnId) return
            if (method == "turn/started") active.id = turnId
            transcript.apply(method, params)
            when (method) {
                "item/completed" -> {
                    val item = params.o("item")
                    if (item.str("type") == "agentMessage") item.str("text")?.let { active.text = it }
                }
                "turn/completed" -> {
                    val answer = active.text
                    if (turn.str("status") == "completed" && !answer.isNullOrBlank()) active.done.complete(SideAnswer(answer))
                    else active.done.completeExceptionally(IllegalStateException("Codex side turn did not complete"))
                }
            }
        }

        override fun requests(pending: List<CodexPending>) {
            if (backend.sideThread !== this) return
            val question = pending.firstOrNull { it.isQuestion }?.let {
                CodexTranscript.Question(it.key, it.turnId, it.params.a("questions").orEmpty().mapNotNull { q -> q.obj() })
            }
            this@CodexSideChat.pending.value = if (pending.isEmpty()) null else SideRequests(
                pending, transcript.toChatMessages(id, pending.mapNotNull { it.itemId }.toSet(), question)
            )
        }

        override fun disconnected() {
            closed = true
            run?.done?.completeExceptionally(SideUnavailable())
        }

        suspend fun release() {
            if (backend.sideThread === this) {
                backend.sideThread = null
                pending.value = null
            }
            if (!closed) client.rpc("thread/unsubscribe", buildJsonObject { put("threadId", id) }, 8_000)
        }
    }

    private class Run {
        val done = CompletableDeferred<SideAnswer>()
        @Volatile var id: String? = null
        var text: String? = null
    }

    private suspend fun create(target: SideTarget, current: () -> Boolean): Child {
        val client = backend.client.forCurrentBridge()
        check(backend.sideThread == null)
        val fork = CodexSideProtocol.fork(target.chat, target.model, mode())
        val response = client.rpc("thread/fork", fork).getOrThrow().obj().o("thread")
        val id = CodexSideProtocol.child(target.chat, response)
        val session = Child(target.chat, id, client)
        try {
            check(current())
            client.rpc("thread/inject_items", CodexSideProtocol.boundary(id)).getOrThrow()
            // Another surface may have attached a child while the fork was in flight.
            check(current() && backend.sideThread == null)
            return session
        } catch (e: Exception) {
            session.release()
            throw e
        }
    }

    suspend fun ask(target: SideTarget, question: String, current: () -> Boolean): SideAnswer {
        check(current() && target.sameHost())
        val owner = currentCoroutineContext()
        val session = child ?: withContext(NonCancellable) {
            val created = create(target) { owner.isActive && current() }
            backend.sideThread = created
            child = created
            created
        }
        val active = Run()
        session.run = active
        try {
            if (session.closed || session.parent != target.chat || !current()) throw SideUnavailable()
            owner.ensureActive()
            val params = CodexSideProtocol.turn(session.id, question, target.model, backend.effort.value, mode())
            // If Stop crosses the start acknowledgement, wait for its id before interrupting.
            withContext(NonCancellable) {
                val turn = session.client.rpc("turn/start", params).getOrThrow().obj().o("turn")
                active.id = turn.str("id") ?: active.id
            }
            return active.done.await()
        } finally {
            withContext(NonCancellable) {
                if (!active.done.isCompleted && !session.closed) active.id?.let { turn ->
                    session.client.rpc("turn/interrupt", buildJsonObject {
                        put("threadId", session.id)
                        put("turnId", turn)
                    }, 8_000)
                }
                session.run = null
                if (child !== session || session.closed || !active.done.isCompleted) {
                    if (child === session) child = null
                    session.release()
                }
            }
        }
    }

    fun clear() {
        val session = child ?: return
        child = null
        pending.value = null
        if (backend.sideThread === session) backend.sideThread = null
        if (session.run == null) scope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) { session.release() }
        }
    }
}
