package ai.antigem.ui.components

import ai.antigem.data.agent.queue.*
import ai.antigem.ui.chat.ChatViewModel
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

internal val showOutbox = MutableStateFlow(false)
internal val ReconnectMode.title get() = when (this) {
    ReconnectMode.MANUAL -> "Manual"
    ReconnectMode.NOTIFY -> "Notify when ready"
    ReconnectMode.AUTO -> "Send automatically"
}

@Composable
internal fun OfflineQueueDialog(reason: String, dismiss: () -> Unit, queue: suspend (ReconnectMode) -> Unit) {
    var mode by remember { mutableStateOf(ReconnectMode.NOTIFY) }
    var error by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest = { if (!saving) dismiss() }, title = { Text("Queue on this device?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(reason)
                Text("Delivery needs this chat open on its original host, with the same project, model and permissions. Restarted queues require review.")
                ReconnectMode.entries.forEach { option ->
                    FilterChip(mode == option, { mode = option }, label = { Text(option.title) }, enabled = !saving)
                }
                if (mode == ReconnectMode.AUTO) Text("This can use credits and run tools when the chat is ready.", color = MaterialTheme.colorScheme.error)
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                if (saving) LinearProgressIndicator()
            }
        },
        confirmButton = { TextButton({
            saving = true
            scope.launch {
                try { queue(mode); dismiss() }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) { error = e.message ?: "Could not save message" }
                finally { saving = false }
            }
        }, enabled = !saving) { Text("Save to queue") } },
        dismissButton = { TextButton(dismiss, enabled = !saving) { Text("Cancel") } })
}

@Composable
internal fun OutboxHost(vm: ChatViewModel, open: (QueueKey) -> Unit) {
    val visible by showOutbox.collectAsState()
    if (!visible) return
    val queues by vm.messageQueue.offlineQueues.collectAsState()
    val current by vm.currentConversation.collectAsState()
    val scope = rememberCoroutineScope()
    var recover by remember { mutableStateOf<Triple<QueueKey, PendingMessage, ai.antigem.domain.model.Conversation>?>(null) }
    var remove by remember { mutableStateOf<Pair<QueueKey, String>?>(null) }
    fun close() { showOutbox.value = false }
    Dialog(onDismissRequest = ::close) {
        Surface(shape = MaterialTheme.shapes.extraLarge) {
            LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Text("Offline messages", style = MaterialTheme.typography.titleLarge)
                    Text(if (queues.isEmpty()) "No offline messages" else "Open the original chat to send. Review restored messages before resuming.")
                }
                queues.forEach { q ->
                    items(q.items.filter { it.offline != null }, key = { it.id }) { row ->
                        val dest = checkNotNull(row.offline)
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                Text("${dest.host} · ${dest.title}", style = MaterialTheme.typography.titleMedium)
                                Text("${q.key.agent} · ${dest.model} · ${dest.mode.title}", style = MaterialTheme.typography.bodySmall)
                                Text(DateFormat.getDateTimeInstance().format(Date(dest.savedAt)), style = MaterialTheme.typography.bodySmall)
                                Text(row.text, maxLines = 4, overflow = TextOverflow.Ellipsis)
                                if (row.attachments.isNotEmpty()) Text("${row.attachments.size} attachments")
                                Row(Modifier.horizontalScroll(rememberScrollState())) {
                                    TextButton({ open(q.key); close() }) { Text("Open chat") }
                                    current?.takeIf { it.id != q.key.chat && it.agent == q.key.agent && !it.readOnly &&
                                        it.workspaceUri == dest.project && it.cloudProjectId == dest.cloud }?.let { chat ->
                                        TextButton({ recover = Triple(q.key, row, chat) },
                                            enabled = q.sending == null && q.paused != QueuePause.UNCONFIRMED) { Text("Recover here") }
                                    }
                                    TextButton({ remove = q.key to row.id }, enabled = q.sending != row.id) { Text("Remove") }
                                }
                            }
                        }
                    }
                }
                item { TextButton(::close) { Text("Done") } }
            }
        }
    }
    recover?.let { (key, row, chat) ->
        AlertDialog(onDismissRequest = { recover = null }, title = { Text("Move to ${chat.title}?") },
            text = { Text("Use this if the original chat is no longer available. The current chat’s model and permissions will apply. You must send the message manually.") },
            confirmButton = { TextButton({
                recover = null
                scope.launch {
                    try { vm.recoverOffline(key, row, chat); close() }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (e: Exception) { AppToastHelper.showToast(e.message ?: "Cannot recover message", ChatToastType.ERROR) }
                }
            }) { Text("Move to queue") } },
            dismissButton = { TextButton({ recover = null }) { Text("Cancel") } })
    }
    remove?.let { (key, id) ->
        AlertDialog(onDismissRequest = { remove = null }, title = { Text("Remove this queued message?") },
            confirmButton = { TextButton({ vm.messageQueue.remove(key, id); remove = null }) { Text("Remove") } },
            dismissButton = { TextButton({ remove = null }) { Text("Cancel") } })
    }
}
