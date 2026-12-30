package ai.antigem.ui.chat

import ai.antigem.data.agent.ComposerStart
import ai.antigem.data.agent.queue.QueueKey
import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.MessageRole

/** The accepted prompt goes straight to the visible tail, independently of transcript
 * paging and parsing. This copy never participates in history, memory or context. */
internal data class ComposerSend(
    val key: QueueKey,
    val start: ComposerStart,
    val prompt: ChatMessage
) {
    fun matches(row: ChatMessage) = row.role == MessageRole.USER && (
        row.id == prompt.id || row.clientMessageId == start.id || row.checkpointKey == start.id
    )

    fun project(snapshot: FeedSnapshot?): FeedSnapshot {
        val feed = snapshot?.takeIf { it.convKey == key.chat }
        if (feed != null && feed.messages.any(::matches)) return feed
        return FeedSnapshot(key.chat, feed?.messages.orEmpty() + prompt,
            feed?.rows.orEmpty() + ChatFeedItem.User(prompt), feed?.rowTopId)
    }

    fun moved(to: String) = copy(key = key.copy(chat = to), prompt = prompt.copy(conversationId = to))
}
