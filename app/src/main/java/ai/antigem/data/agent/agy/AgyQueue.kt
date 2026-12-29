package ai.antigem.data.agent.agy

import ai.antigem.data.agent.queue.QueueTurn
import ai.antigem.domain.chat.TrajectoryProcessor
import ai.antigem.domain.chat.TrajectoryProcessor.QueuedEntry
import exa.language_server_pb.MessageDeliveryStrategy
import exa.language_server_pb.MessageDeliveryStrategy.MESSAGE_DELIVERY_STRATEGY_NEXT_INVOCATION
import exa.language_server_pb.MessageDeliveryStrategy.MESSAGE_DELIVERY_STRATEGY_WHEN_IDLE

/** Queued also describes presentation: a steer leaves the current assistant
 * streaming until the hub echoes the new user input. */
internal fun agyDeliveryStrategy(queued: Boolean, steer: QueueTurn?): MessageDeliveryStrategy =
    if (queued && steer == null) MESSAGE_DELIVERY_STRATEGY_WHEN_IDLE
    else MESSAGE_DELIVERY_STRATEGY_NEXT_INVOCATION

/** Local rows have a client tag until the hub assigns a queue ID. Never match
 * by position or text, and never inject a second copy of a next-step message. */
internal fun List<QueuedEntry>.promotable(
    id: String, pending: Boolean, delivered: (String) -> Boolean
): QueuedEntry? {
    val entry = singleOrNull { if (pending) id in it.tags else it.id == id } ?: return null
    return entry.takeIf { it.canPromote(delivered) }
}

internal fun QueuedEntry.canPromote(delivered: (String) -> Boolean): Boolean =
    deliveryStrategy != MESSAGE_DELIVERY_STRATEGY_NEXT_INVOCATION &&
        tags.none { it.startsWith(TrajectoryProcessor.CLIENT_MSG_TAG_PREFIX) && delivered(it) }

/** The stream can show both hub IDs before the delete RPC returns. Only
 * suppress the original once we have evidence of this exact replacement. */
internal data class QueueHandoff(val original: String, val replacementTag: String) {
    fun replacedId(serverTags: Set<String>, delivered: (String) -> Boolean): String? =
        original.takeIf { replacementTag in serverTags || delivered(replacementTag) }
}
