package ai.antigem.ui.components

import ai.antigem.domain.model.ChatMessage
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.OutputStream
import java.util.Date

/**
 * History arrives newest page first, with messages inside each page in reading order.
 * Render each page immediately. Only file offsets survive between pages, so neither
 * the transcript nor its formatted text needs to fit in the app heap.
 */
internal suspend fun <T : Any> writeConversationExport(
    cacheDir: File,
    title: String,
    conversationId: String,
    html: Boolean,
    now: Date = Date(),
    loadPages: suspend ((List<ChatMessage>) -> Unit) -> Unit,
    publish: ((OutputStream) -> Unit) -> T
): T? {
    val context = currentCoroutineContext()
    val file = File.createTempFile("chat-export-", ".tmp", cacheDir)
    try {
        file.inputStream().use { source ->
            val offsets = mutableListOf<Long>()
            file.outputStream().use { stream ->
                // On Android, unlink the private transcript immediately, even if the process is killed.
                file.delete()
                stream.bufferedWriter().use { writer ->
                    loadPages { messages ->
                        context.ensureActive()
                        if (messages.isNotEmpty()) {
                            offsets.add(stream.channel.position())
                            for (msg in messages) {
                                context.ensureActive()
                                if (html) ConversationExportCore.htmlMessage(writer, msg)
                                else ConversationExportCore.markdownMessage(writer, msg)
                            }
                            writer.flush()
                        }
                    }
                }
            }
            context.ensureActive()
            if (offsets.isEmpty()) return null
            return publish { out ->
                val writer = out.bufferedWriter()
                if (html) ConversationExportCore.htmlHeader(writer, title, conversationId, now)
                else ConversationExportCore.markdownHeader(writer, title, conversationId, now)
                writer.flush()

                val buffer = ByteArray(64 * 1024)
                var end = source.channel.size()
                for (start in offsets.asReversed()) {
                    source.channel.position(start)
                    var remaining = end - start
                    while (remaining > 0) {
                        context.ensureActive()
                        val n = source.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
                        if (n <= 0) throw java.io.EOFException("Incomplete export page")
                        out.write(buffer, 0, n)
                        remaining -= n
                    }
                    end = start
                }
                if (html) ConversationExportCore.htmlFooter(writer)
                writer.flush()
                context.ensureActive()
            }
        }
    } finally {
        file.delete()
    }
}
