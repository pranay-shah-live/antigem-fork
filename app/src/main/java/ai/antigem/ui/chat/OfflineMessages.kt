package ai.antigem.ui.chat

import ai.antigem.R
import ai.antigem.data.agent.agy.AgyAccessTarget
import ai.antigem.data.agent.queue.*
import ai.antigem.data.files.AttachedFiles
import ai.antigem.data.files.FileExplorerApi
import ai.antigem.data.homescreen.HomeLinks
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.ChatAttachment
import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
import android.app.*
import android.content.Context
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.core.app.NotificationCompat
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal fun ChatViewModel.currentModelFor(agent: AgentKind): String = when (agent) {
    AgentKind.CLAUDE -> claudeBackend.selectedModelId.value
    AgentKind.CODEX -> codexBackend.selectedModelId.value
    AgentKind.OPENCODE -> openCodeBackend.selectedModelId.value
    AgentKind.DSH -> dshBackend.selectedModelId.value
    AgentKind.AGY -> agyBackend.selectedModelId.value
    AgentKind.LOCAL -> localBackend.selectedModelId.value
}

/** Stash failed URI copies before the temporary Android read grant expires. Existing queue limits
 * still account for the encoded size across all pending messages. */
internal suspend fun offlineFiles(context: Context, files: List<ChatAttachment>) = withContext(Dispatchers.IO) {
    var remaining = 8 * 1024 * 1024 - files.sumOf { it.base64.orEmpty().length }
    require(remaining >= 0) { "Attachments exceed the offline queue limit" }
    files.map { file ->
        if (!file.reference || file.path.isNotBlank()) return@map file
        val uri = Uri.parse(checkNotNull(file.localUri))
        val raw = ByteArrayOutputStream()
        checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            val buffer = ByteArray(32768)
            while (true) {
                ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                require((raw.size() + n + 2) / 3 * 4 <= remaining) { "Files exceed the offline queue limit. Retry the upload when connected." }
                raw.write(buffer, 0, n)
            }
        }
        require(raw.size() > 0) { "Cannot queue an empty file" }
        val data = Base64.encodeToString(raw.toByteArray(), Base64.NO_WRAP)
        remaining -= data.length
        file.copy(base64 = data, size = raw.size().toLong(), localUri = null)
    }
}

internal suspend fun ChatViewModel.prepareOffline(item: PendingMessage): PendingMessage {
    val destination = item.offline ?: return item
    try {
        val chat = checkNotNull(currentConversation.value)
        val host = AgyAccessTarget.capture(authPreferences)
        fun validate() {
            check(host.ownerKey("") == destination.owner && currentConversation.value?.id == chat.id &&
                currentConversation.value?.agent == chat.agent && currentConversation.value?.workspaceUri == destination.project &&
                currentConversation.value?.cloudProjectId == destination.cloud) { "Reconnect to the original host and project" }
            check(currentModelFor(chat.agent) == destination.model && modeFor(chat.agent) == destination.permission) {
                "Restore the original model and permissions before sending"
            }
        }
        validate()
        val files = item.attachments.mapIndexed { index, a ->
            if (!a.reference || a.path.isNotBlank()) {
                if (a.isAudio && a.base64 == null && a.path.startsWith("/data/"))
                    check(java.io.File(a.path).isFile) { "The queued voice note is missing" }
                return@mapIndexed a
            }
            val data = checkNotNull(a.base64)
            val name = a.name.replace('/', '_').replace('\\', '_').replace('\u0000', '_').trim().take(180)
                .takeUnless { it.isBlank() || it == "." || it == ".." } ?: "attachment"
            val folder = java.util.UUID.nameUUIDFromBytes("${item.id}/$index".toByteArray()).toString().replace("-", "").take(16)
            host.requireCurrent(authPreferences)
            validate()
            val upload = FileExplorerApi.upload(
                input = { ByteArrayInputStream(Base64.decode(data, Base64.NO_WRAP)) },
                length = a.size, targetPath = "${AttachedFiles.UPLOADS_DIR}/$folder/$name",
                conflict = "overwrite", expectedBridge = host.bridge
            )
            check(upload.ok && !upload.path.isNullOrBlank()) { "Attachment upload failed. Retry when connected." }
            a.copy(path = checkNotNull(upload.path), base64 = null)
        }
        host.requireCurrent(authPreferences)
        validate()
        return item.copy(attachments = files)
    } catch (e: CancellationException) { throw e }
    catch (e: Exception) {
        AppToastHelper.showToast(e.message ?: "Check the queued destination", ChatToastType.ERROR)
        throw OfflineUnavailable()
    }
}

internal suspend fun ChatViewModel.watchOffline(context: Context) {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val notified = mutableSetOf<String>()
    messageQueue.view.collectLatest { v ->
        val row = v?.queue?.items?.firstOrNull() ?: return@collectLatest
        val dest = row.offline ?: return@collectLatest
        if (dest.mode != ReconnectMode.NOTIFY || !v.canSend || row.id in notified ||
            v.queue.paused == QueuePause.UNCONFIRMED || v.queue.paused == QueuePause.STORAGE) return@collectLatest
        val host = runCatching { AgyAccessTarget.capture(authPreferences) }.getOrNull() ?: return@collectLatest
        if (host.ownerKey("") != dest.owner || currentConversation.value?.workspaceUri != dest.project ||
            currentModelFor(v.queue.key.agent) != dest.model || modeFor(v.queue.key.agent) != dest.permission) return@collectLatest
        if (notified.size >= 200) notified.clear()
        notified.add(row.id)
        AppToastHelper.showToast("Queued message ready for review", ChatToastType.INFO)
        runCatching {
            if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
                NotificationChannel("outbox", "Queued messages", NotificationManager.IMPORTANCE_DEFAULT))
            val link = HomeLinks.intent(context, HomeLinks.Target.Chat(v.queue.key.agent, v.queue.key.chat))
            val open = PendingIntent.getActivity(context, 4931, link, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            manager.notify(4931, NotificationCompat.Builder(context, "outbox").setSmallIcon(R.drawable.ic_notif_jarvis)
                .setContentTitle("Queued message ready").setContentText("Open the conversation to review and send.")
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setAutoCancel(true).setContentIntent(open).build())
        }
    }
}
