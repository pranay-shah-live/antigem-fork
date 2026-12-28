package ai.antigem.ui.components

import ai.antigem.data.agent.queue.*
import ai.antigem.domain.model.AgentKind
import ai.antigem.i18n.L
import ai.antigem.theme.AppColors
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Local follow-ups stay separate from any messages already owned by the agent. */
@Composable
internal fun AppQueueCard(
    manager: MessageQueueManager, view: QueueView, enabled: Boolean,
    hasQuestion: Boolean, agentStatus: String?,
    onRetryRead: (QueueKey) -> Unit, onAgentStatus: () -> Unit,
    onReviewRequest: () -> Unit, onShowAgentQueue: () -> Unit, onShowContext: () -> Unit
) {
    val q = view.queue
    val key = q.key
    var collapsed by remember(key) { mutableStateOf(false) }
    var menu by remember(key) { mutableStateOf(false) }
    var clear by remember(key) { mutableStateOf(false) }
    var edit by remember(key) { mutableStateOf<PendingMessage?>(null) }
    var confirmSend by remember(key) { mutableStateOf<Pair<String, QueueTurn>?>(null) }
    var explain by remember(key) { mutableStateOf<String?>(null) }
    var drag by remember(key) { mutableStateOf<String?>(null) }
    val paused = q.paused != null
    val accent = if (paused) AppColors.warning else MaterialTheme.colorScheme.primary
    val count = q.items.size
    val talkBack = rememberTalkBackOn()
    val button = Modifier.a11yMinTouchTarget(talkBack).size(36.dp)
    val reason = if (hasQuestion && view.blockedBy == QueueBlock.NO_TURN) QueueBlock.QUESTION else view.blockedBy
    val showingHelp = explain != null && q.items.any { it.id == explain }
    LaunchedEffect(view.turn) {
        if (view.turn != null && confirmSend?.second != view.turn) confirmSend = null
    }
<<<<<<< HEAD
    // Hold automatic delivery while a dialog is open. Moving between dialogs
    // must not briefly release a composer steer or arm the next automatic send.
    val hold = edit?.id ?: confirmSend?.first ?: drag ?: explain?.takeIf { showingHelp }
        ?: if (clear || menu) "options" else null
    DisposableEffect(manager, key) { onDispose { manager.editing(null) } }
    SideEffect { manager.editing(hold) }
=======
    DisposableEffect(manager, key, edit, clear, drag, menu, confirmSend) {
        manager.editing(edit?.id ?: confirmSend?.first ?: drag ?: if (clear || menu) "options" else null)
        onDispose { manager.editing(null) }
    }
>>>>>>> 77f47736 (fix(ui): improve settings previews, responsive layouts, TalkBack accessibility and loading behavior, and remove dropdown shadows globally)
    QueueSurface(accent, Modifier.padding(top = 6.dp)) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clickable { collapsed = !collapsed }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (collapsed) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                        if (collapsed) L.queue.expand else L.queue.collapse, tint = accent)
                    Text(if (count == 1) L.components.queuedMessagesCard.n1QueuedMessage
                        else L.components.queuedMessagesCard.messagescountQueuedMessages(count),
                        fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                }
                val reconnect = q.items.firstOrNull()?.offline
                if (enabled && reconnect == null) {
                    Surface(onClick = { manager.mode(key, !view.automatic) },
                        shape = RoundedCornerShape(10.dp), color = accent.copy(alpha = 0.12f)) {
                        Text(if (view.automatic) L.queue.auto else L.queue.manual,
                            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            fontSize = 12.sp, color = accent, fontWeight = FontWeight.SemiBold)
                    }
                    if (view.automatic) IconButton({ manager.pause(key, !paused) }, button) {
                        Icon(if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            if (paused) L.queue.resume else L.common.pause, Modifier.size(19.dp), tint = accent)
                    }
                }
                if (reconnect != null) {
                    Text(reconnect.mode.title, fontSize = 11.sp, maxLines = 1)
                    if (reconnect.mode == ReconnectMode.AUTO) IconButton({
                        manager.pause(key, !paused)
                    }, button) {
                        Icon(if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            if (paused) L.queue.resume else L.common.pause)
                    }
                }
                Box {
                    IconButton({ menu = true }, button) {
                        Icon(Icons.Rounded.MoreVert, L.queue.options, Modifier.size(18.dp))
                    }
                    AppDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(L.queue.clear) },
                            onClick = { menu = false; clear = true }, leadingIcon = { Icon(Icons.Rounded.Delete, null) })
                    }
                }
            }
            val status = when {
                q.sending != null -> L.queue.sending
                q.paused == QueuePause.UNCONFIRMED -> L.queue.unconfirmed
                q.paused == QueuePause.STORAGE -> L.queue.storageError
                q.paused == QueuePause.RESTORED -> L.queue.restored
                q.paused == QueuePause.STOPPED -> L.queue.stopped
                q.paused == QueuePause.ERROR -> L.queue.failed
                paused && view.automatic -> L.queue.paused
                reason != null -> reason.explanation(agentStatus)
                view.steerTurn != null && q.items.any { canSteerMessage(it.text) } ->
                    if (key.agent == AgentKind.AGY) L.queue.agySteerHint else L.queue.steerHint
                !view.canSend && view.canSendNow -> L.queue.forceHint
                !view.canSend -> L.queue.waiting
                !view.automatic -> L.queue.ready
                q.awaitingTurn -> L.queue.held
                else -> L.queue.next
            }
            Text(status, Modifier.padding(start = 6.dp, bottom = 5.dp).semantics { liveRegion = LiveRegionMode.Polite },
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = if (paused) accent else AppColors.textSecondary, fontSize = 12.sp, lineHeight = 15.sp)
            androidx.compose.animation.AnimatedVisibility(!collapsed, enter = queueEnter(), exit = queueExit()) {
                LazyColumn(Modifier.heightIn(max = 148.dp)) {
                    itemsIndexed(q.items, key = { _, item -> item.id }) { index, item ->
                        val sending = item.id == q.sending
                        val label = item.text.take(180).replace('\n', ' ').trim()
                        val spoken = label.take(60).ifBlank { L.components.queuedMessagesCard.attachmentsCount(item.attachments.size) }
                        val steer = view.steerTurn.takeIf { item.offline == null && canSteerMessage(item.text) }
                        Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (count > 1 && q.sending == null) {
                                Icon(Icons.Rounded.DragIndicator, L.queue.drag,
                                    Modifier.width(30.dp).height(46.dp).pointerInput(item.id) {
                                        var distance = 0f
                                        val step = 46.dp.toPx()
                                        detectVerticalDragGestures(
                                            onDragStart = { drag = item.id; distance = 0f },
                                            onDragCancel = { drag = null }, onDragEnd = { drag = null }
                                        ) { change, dy ->
                                            change.consume()
                                            distance += dy
                                            if (kotlin.math.abs(distance) >= step * 0.75f) {
                                                val direction = if (distance > 0) 1 else -1
                                                manager.move(key, item.id, direction)
                                                distance -= direction * step
                                            }
                                        }
                                    }.semantics {
                                        customActions = buildList {
                                            if (index > 0) add(CustomAccessibilityAction(L.queue.moveUp) { manager.move(key, item.id, -1); true })
                                            if (index < count - 1) add(CustomAccessibilityAction(L.queue.moveDown) { manager.move(key, item.id, 1); true })
                                        }
                                    }.padding(4.dp), tint = if (drag == item.id) accent else AppColors.textSecondary)
                            }
                            Column(Modifier.weight(1f).clickable(enabled = !sending, onClickLabel = L.queue.edit) { edit = item }
                                .padding(horizontal = 6.dp, vertical = 4.dp)) {
                                if (label.isNotBlank()) Text(label, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2,
                                    overflow = TextOverflow.Ellipsis, color = if (drag == item.id) accent else AppColors.onBackground)
                                if (item.attachments.isNotEmpty()) Text(
                                    L.components.queuedMessagesCard.attachmentsCount(item.attachments.size),
                                    fontSize = 12.sp, color = AppColors.textSecondary)
                            }
                            if (sending) {
                                IconButton({ explain = item.id }, button) {
                                    CircularProgressIndicator(Modifier.size(28.dp).clearAndSetSemantics {}, strokeWidth = 1.5.dp)
                                    Icon(Icons.Rounded.ArrowUpward, L.queue.explainSend(spoken), Modifier.size(18.dp))
                                }
                            } else {
                                IconButton({ edit = item }, button) {
                                    Icon(Icons.Rounded.Edit, L.queue.edit, Modifier.size(16.dp), tint = AppColors.textSecondary)
                                }
                                val blocked = if (item.offline != null) !view.canSend else !view.canSendNow && steer == null
                                IconButton({
                                    // Never reinterpret a tap as a different action if a reply
                                    // starts, ends or changes between composition and the click.
                                    manager.refresh()
                                    val current = manager.view.value
                                    if (current == null || current.queue.key != key ||
                                        current.queue.items.none { it.id == item.id }) return@IconButton
                                    when {
                                        blocked || current.turn != view.turn || current.canSend != view.canSend ||
                                            current.steerTurn != view.steerTurn || (!current.canSendNow && steer == null) -> explain = item.id
                                        steer != null -> manager.send(key, item.id, steerTurn = steer)
                                        view.canSend -> manager.send(key, item.id)
                                        else -> view.turn?.let { confirmSend = item.id to it }
                                    }
                                }, button) {
                                    val description = when {
                                        blocked -> L.queue.explainSend(spoken)
                                        steer != null && key.agent == AgentKind.AGY -> L.queue.agySteerNow(spoken)
                                        steer != null -> L.queue.steerNow(spoken)
                                        else -> L.components.queuedMessagesCard.sendNowValue(spoken)
                                    }
                                    Icon(Icons.Rounded.ArrowUpward, description, Modifier.size(19.dp),
                                        tint = if (blocked) AppColors.warning else LocalContentColor.current)
                                }
                                IconButton({ manager.remove(key, item.id) }, button) {
                                    Icon(Icons.Rounded.Close, L.components.queuedMessagesCard.deleteValue(label.take(60)),
                                        Modifier.size(17.dp), tint = AppColors.textSecondary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (showingHelp) {
        val action = when (reason) {
            QueueBlock.READ_FAILED -> L.common.retry
            QueueBlock.NO_TURN -> L.common.checkAgain
            QueueBlock.AGENT_UNAVAILABLE -> L.queue.agentStatus
            QueueBlock.APPROVAL, QueueBlock.QUESTION -> L.queue.reviewRequest
            QueueBlock.AGENT_QUEUE -> L.queue.showAgentQueue
            QueueBlock.CONTEXT -> L.queue.showProgress
            else -> null
        }
        QueueWaitDialog(
            message = reason?.explanation(agentStatus) ?: L.queue.readyAgain,
            action = action,
            ready = reason == null,
            onDismiss = { explain = null },
            onAction = {
                explain = null
                if (manager.view.value?.queue?.key == key) {
                    when (reason) {
                        QueueBlock.READ_FAILED, QueueBlock.NO_TURN -> onRetryRead(key)
                        QueueBlock.AGENT_UNAVAILABLE -> onAgentStatus()
                        QueueBlock.APPROVAL, QueueBlock.QUESTION -> onReviewRequest()
                        QueueBlock.CONTEXT -> onShowContext()
                        QueueBlock.AGENT_QUEUE -> onShowAgentQueue()
                        else -> Unit
                    }
                }
            }
        )
    }
    confirmSend?.let { (id, turn) ->
        StopGenerationDialog(
            sendQueued = true,
            onDismiss = { confirmSend = null },
            onConfirm = {
                confirmSend = null
                manager.editing(null)
                val current = manager.view.value
                if (current != null && current.queue.key == key && current.canSendNow && (current.canSend || current.turn == turn)) {
                    manager.send(key, id, confirmedTurn = turn)
                } else explain = id
            }
        )
    }
    if (clear) AlertDialog(
        onDismissRequest = { clear = false }, title = { Text(L.queue.clear) }, text = { Text(L.queue.confirmClear) },
        confirmButton = { TextButton({ manager.remove(key); clear = false }) { Text(L.common.delete) } },
        dismissButton = { TextButton({ clear = false }) { Text(L.common.cancel) } }
    )
    edit?.let { item ->
        var text by remember(item.id) { mutableStateOf(item.text) }
        AlertDialog(
            onDismissRequest = { edit = null }, title = { Text(L.queue.edit) },
            text = {
                Column {
                    OutlinedTextField(text, { text = it }, minLines = 2, maxLines = 8)
                    if (item.attachments.isNotEmpty()) Text(item.attachments.joinToString { it.name }, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton({ if (manager.edit(key, item.id, text.trim())) edit = null
                    else AppToastHelper.showToast(L.queue.full, ChatToastType.ERROR) },
                    enabled = text.isNotBlank() || item.attachments.isNotEmpty()) { Text(L.common.save) }
            },
            dismissButton = { TextButton({ edit = null }) { Text(L.common.cancel) } }
        )
    }
}

<<<<<<< HEAD
private fun QueueBlock.explanation(agentStatus: String?): String = when (this) {
    QueueBlock.RESTORING -> L.queue.restoring
    QueueBlock.UNCONFIRMED -> L.queue.unconfirmed
    QueueBlock.SENDING -> L.queue.anotherSending
    QueueBlock.AGENT_UNAVAILABLE -> agentStatus?.let { L.queue.agentNotReady(it) } ?: L.queue.offline
    QueueBlock.RECONNECTING -> L.chat.screen.reconnectingToAntigravity
    QueueBlock.READ_FAILED -> L.queue.readFailed
    QueueBlock.LOADING -> L.queue.loadingChat
    QueueBlock.REFRESHING -> L.queue.refreshingChat
    QueueBlock.MEMORY -> L.queue.preparingMemory
    QueueBlock.CONTEXT -> L.chat.screen.preparingContext
    QueueBlock.PROMPT_PENDING -> L.queue.promptPending
    QueueBlock.APPROVAL -> L.queue.needsApproval
    QueueBlock.QUESTION -> L.queue.needsAnswer
    QueueBlock.AGENT_QUEUE -> L.queue.agentQueueFirst
    QueueBlock.COMPACTING -> L.queue.compacting
    QueueBlock.ENGINE_BUSY -> L.queue.engineBusy
    QueueBlock.NO_TURN -> L.queue.noTurn
}

@Composable
internal fun QueueWaitDialog(
    message: String, onDismiss: () -> Unit, ready: Boolean = false,
    action: String? = null, onAction: () -> Unit = {}
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(if (ready) Icons.Rounded.CheckCircle else Icons.Rounded.Schedule, null) },
        title = { Text(if (ready) L.queue.ready else L.queue.whyWaiting) },
        text = { Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) },
        confirmButton = {
            if (action != null) TextButton(onClick = onAction) { Text(action) }
            else TextButton(onClick = onDismiss) { Text(L.queue.backToQueue) }
        },
        dismissButton = {
            if (action != null) TextButton(onClick = onDismiss) { Text(L.common.close) }
        }
    )
}

=======
>>>>>>> 77f47736 (fix(ui): improve settings previews, responsive layouts, TalkBack accessibility and loading behavior, and remove dropdown shadows globally)
/** Shared with the Settings specimen, which has no manager, delivery key or input handlers. */
@Composable
internal fun QueueSurface(accent: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier,
    content: @Composable () -> Unit) {
    Surface(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(.5.dp, accent.copy(alpha = .32f)), content = content
    )
}
