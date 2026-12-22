package ai.antigem.data.agent.queue

import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.ChatAttachment
import kotlinx.coroutines.CompletableDeferred

/**
 * Minimal turn and delivery types kept so live running process tracking (BridgeCommands),
 * Codex live turn tracking/steering, and upstream backend signatures compile cleanly
 * without the removed app-level message queue UI.
 */
data class QueueTurn(val chat: String, val id: String)

data class QueueKey(val agent: AgentKind, val chat: String)

data class PendingMessage(
    val text: String,
    val attachments: List<ChatAttachment> = emptyList(),
    val id: String = java.util.UUID.randomUUID().toString(),
)

data class ChatQueue(
    val items: List<PendingMessage> = emptyList(),
    val paused: Boolean = false,
)

enum class QueueDeliveryResult { ACCEPTED, REJECTED, DEFERRED, UNAVAILABLE }

class QueueDelivery(
    val message: PendingMessage,
    val immediate: Boolean = false,
    val steerTurn: QueueTurn? = null,
    val result: CompletableDeferred<QueueDeliveryResult> = CompletableDeferred(),
) {
    fun accepted() { result.complete(QueueDeliveryResult.ACCEPTED) }
    fun rejected() { result.complete(QueueDeliveryResult.REJECTED) }
    fun defer() { result.complete(QueueDeliveryResult.DEFERRED) }
}
