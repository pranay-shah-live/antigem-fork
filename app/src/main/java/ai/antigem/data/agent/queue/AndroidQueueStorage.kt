package ai.antigem.data.agent.queue

import android.content.Context
import kotlinx.serialization.encodeToString
import java.io.File

/** Private to this device. Only the small index is rewritten on edits and reordering. */
class AndroidQueueStorage(context: Context, private val prepareOffline: suspend (PendingMessage) -> PendingMessage = { throw OfflineUnavailable() }) : QueueFiles(File(context.noBackupFilesDir, "message-queue")) {
    private val prefs = context.getSharedPreferences("message_queue", Context.MODE_PRIVATE)

    override suspend fun read(item: PendingMessage): PendingMessage {
        val restored = super.read(item)
        return if (restored.offline != null) prepareOffline(restored) else restored
    }

    override fun settings() = runCatching {
        json.decodeFromString<QueueSettings>(prefs.getString("settings", "{}")!!)
    }.getOrDefault(QueueSettings())

    override fun configure(settings: QueueSettings) {
        prefs.edit().putString("settings", json.encodeToString(settings)).apply()
    }
}
