package ai.antigem.data.agent.queue

import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.ChatAttachment
import kotlinx.coroutines.CompletableDeferred
import java.util.UUID

// The app has no message queue in this fork. These are the small types that live replies still share:
// turn tracking, Codex steering and the backends' send signature.

/** Identifies one chat on one server. */
data class QueueKey(val agent: AgentKind, val chat: String, val server: String)

/** Identity of a running reply. Never persisted. */
data class QueueTurn(val chat: String, val id: String)

data class PendingMessage(
    val text: String,
    val attachments: List<ChatAttachment>,
    val id: String = UUID.randomUUID().toString()
)

internal enum class QueueDeliveryResult { ACCEPTED, UNCONFIRMED, DEFERRED }

/** How a backend reports what happened to a message it was asked to steer into a reply. */
class QueueDelivery(
    val message: PendingMessage,
    val immediate: Boolean = false,
    val steerTurn: QueueTurn? = null
) {
    internal val result = CompletableDeferred<QueueDeliveryResult>()
    fun accepted() { result.complete(QueueDeliveryResult.ACCEPTED) }
    fun rejected() { result.complete(QueueDeliveryResult.UNCONFIRMED) }
    internal fun defer() { result.complete(QueueDeliveryResult.DEFERRED) }
}
