package ai.antigem.data.agent.opencode

import ai.antigem.data.memory.MAX_CHAT_PAGE_BYTES
import ai.antigem.data.memory.MemoryPageTooLarge
import ai.antigem.domain.model.ChatMessage
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonObject
import java.net.URLEncoder

private const val EXPORT_PAGE_BYTES = 2L * 1024 * 1024

/**
 * Unlike the on-screen window, exports need the full text of each tool result. Fetch
 * newest first, without previewing or dropping older pages. OpenCode pages individual
 * steps, so carry an unfinished reply back to its prompt while it fits. A very long
 * reply can span several adjacent assistant blocks, never an unbounded list of steps.
 */
internal suspend fun exportOpenCodePages(
    id: String,
    emit: (List<ChatMessage>) -> Unit,
    fetch: suspend (path: String, maxBytes: Long) -> Result<Pair<JsonObject, Int>>
) {
    val seen = mutableSetOf<String>()
    val pending = mutableListOf<JsonObject>()
    var carriedBytes = 0L
    var query = "order=desc"
    var limit = 32
    while (true) {
        currentCoroutineContext().ensureActive()
        val response = fetch(
            "/session/$id/message?limit=$limit&$query",
            if (limit == 1) MAX_CHAT_PAGE_BYTES else EXPORT_PAGE_BYTES
        )
        if (response.exceptionOrNull() is MemoryPageTooLarge && limit > 1) {
            limit /= 2
            continue
        }
        val (page, bytes) = response.getOrThrow()
        val next = page.o("cursor").str("next")?.takeIf { it.isNotBlank() }
        if (next != null) check(seen.add(next)) { "Repeated OpenCode history cursor" }
        for (entry in checkNotNull(page.a("data"))) pending.add(checkNotNull(entry.obj()))
        val boundary = pending.indexOfLast { it.str("type") == "user" } + 1
        val end = when {
            next == null -> pending.size
            boundary > 0 -> boundary
            carriedBytes + bytes >= EXPORT_PAGE_BYTES || pending.size >= 256 -> {
                // A failed idle marker annotates the preceding (older) assistant step.
                // Keep it for the next batch if that step hasn't arrived yet.
                val oldest = pending.lastOrNull()
                if (oldest.str("type") == "idle" && oldest.str("outcome") == "failed") pending.size - 1
                else pending.size
            }
            else -> 0
        }
        if (end > 0) {
            val transcript = OpenCodeTranscript(id, includeMedia = false)
            transcript.loadHistory(pending.subList(0, end), active = false)
            pending.subList(0, end).clear()
            emit(transcript.toChatMessages(id))
            // Any remainder belongs to this page only. Count its full size conservatively.
            carriedBytes = if (pending.isEmpty()) 0L else bytes.toLong()
        } else {
            carriedBytes += bytes
        }
        if (next == null) return
        query = "cursor=" + URLEncoder.encode(next, "UTF-8")
        if (bytes < EXPORT_PAGE_BYTES / 4) limit = minOf(32, limit * 2)
    }
}
