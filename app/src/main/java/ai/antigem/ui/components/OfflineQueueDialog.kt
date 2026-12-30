package ai.antigem.ui.components

import ai.antigem.i18n.L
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
    ReconnectMode.MANUAL -> L.queue.manual
    ReconnectMode.NOTIFY -> L.capture.whenReady
    ReconnectMode.AUTO -> L.capture.autoSend
}

@Composable
internal fun OfflineQueueDialog(reason: String, dismiss: () -> Unit, queue: suspend (ReconnectMode) -> Unit) {
    var mode by remember { mutableStateOf(ReconnectMode.NOTIFY) }
    var error by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest = { if (!saving) dismiss() }, title = { Text(L.capture.queueTitle) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(reason)
                Text(L.capture.queueHint)
                ReconnectMode.entries.forEach { option ->
                    FilterChip(mode == option, { mode = option }, label = { Text(option.title) }, enabled = !saving)
                }
                if (mode == ReconnectMode.AUTO) Text(L.capture.autoHint, color = MaterialTheme.colorScheme.error)
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                if (saving) LinearProgressIndicator()
            }
        },
        confirmButton = { TextButton({
            saving = true
            scope.launch {
                try { queue(mode); dismiss() }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) { error = e.message ?: L.capture.queueFailed }
                finally { saving = false }
            }
        }, enabled = !saving) { Text(L.capture.queueSave) } },
        dismissButton = { TextButton(dismiss, enabled = !saving) { Text(L.common.cancel) } })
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
                    Text(L.capture.outbox, style = MaterialTheme.typography.titleLarge)
                    Text(if (queues.isEmpty()) L.capture.emptyQueue else L.capture.outboxHint)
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
                                if (row.attachments.isNotEmpty()) Text(L.components.queuedMessagesCard.attachmentsCount(row.attachments.size))
                                Row(Modifier.horizontalScroll(rememberScrollState())) {
                                    TextButton({ open(q.key); close() }) { Text(L.capture.openChat) }
                                    current?.takeIf { it.id != q.key.chat && it.agent == q.key.agent && !it.readOnly &&
                                        it.workspaceUri == dest.project && it.cloudProjectId == dest.cloud }?.let { chat ->
                                        TextButton({ recover = Triple(q.key, row, chat) },
                                            enabled = q.sending == null && q.paused != QueuePause.UNCONFIRMED) { Text(L.capture.recover) }
                                    }
                                    TextButton({ remove = q.key to row.id }, enabled = q.sending != row.id) { Text(L.common.remove) }
                                }
                            }
                        }
                    }
                }
                item { TextButton(::close) { Text(L.common.done) } }
            }
        }
    }
    recover?.let { (key, row, chat) ->
        AlertDialog(onDismissRequest = { recover = null }, title = { Text(L.capture.moveTo(chat.title)) },
            text = { Text(L.capture.moveHint) },
            confirmButton = { TextButton({
                recover = null
                scope.launch {
                    try { vm.recoverOffline(key, row, chat); close() }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (e: Exception) { AppToastHelper.showToast(e.message ?: L.capture.recoverFailed, ChatToastType.ERROR) }
                }
            }) { Text(L.capture.move) } },
            dismissButton = { TextButton({ recover = null }) { Text(L.common.cancel) } })
    }
    remove?.let { (key, id) ->
        AlertDialog(onDismissRequest = { remove = null }, title = { Text(L.capture.removeQueued) },
            confirmButton = { TextButton({ vm.messageQueue.remove(key, id); remove = null }) { Text(L.common.remove) } },
            dismissButton = { TextButton({ remove = null }) { Text(L.common.cancel) } })
    }
}
