package ai.antigem.ui.drawer

import ai.antigem.data.folders.FolderStyle
import ai.antigem.domain.model.ChatFolder
import ai.antigem.domain.model.Conversation
import ai.antigem.i18n.L
import ai.antigem.theme.ChatType
import ai.antigem.ui.components.*
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun FolderSelectionBar(actions: FolderActions) {
    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
        .heightIn(min = 56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ actions.selected.clear() }) { Icon(Icons.Outlined.Close, L.common.cancel) }
        Text(L.folders.selected(actions.selected.size), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        TextButton(actions::moveSelection, enabled = !actions.busy) { Text(L.folders.move) }
    }
}

@Composable
internal fun FolderDragHandle(chat: Conversation) {
    val actions = LocalFolderActions.current ?: return
    val feedback = LocalHapticFeedback.current
    val latest by rememberUpdatedState(chat)
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val drag = Modifier.onGloballyPositioned { coordinates = it }
        .pointerInput(actions, chat.agent, chat.id) {
            // Keep the gesture inside the lazy list. Android global drag shadows and the
            // nested button used to compete for the same long press.
            var request: FolderRequest? = null
            try {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        val owner = actions.controller.book.value.owners
                        if (owner != null && !actions.busy) {
                            request = FolderRequest(owner, setOf(owner.key(latest.agent, latest.id)))
                            feedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    },
                    onDragEnd = {
                        val target = actions.drop
                        val from = request
                        actions.drop = null
                        request = null
                        if (target != null && from != null) actions.move(from, target.takeUnless { it == NO_FOLDER })
                    },
                    onDragCancel = { actions.drop = null; request = null }
                ) { change, _ ->
                    val handle = coordinates
                    if (request != null && handle != null && handle.isAttached) {
                        val point = handle.localToWindow(change.position)
                        actions.drop = actions.headings.entries.firstOrNull { (_, heading) ->
                            heading.isAttached && heading.boundsInWindow().contains(point)
                        }?.key
                    }
                }
            } finally {
                if (request != null) actions.drop = null
            }
        }
    IconButton(onClick = { actions.pick(chat) }, modifier = Modifier.size(36.dp).then(drag)) {
        Icon(Icons.Outlined.DragIndicator, L.folders.dragAction, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun FolderHeader(
    row: HistoryRow.Workspace, folder: ChatFolder?, style: FolderStyle, actions: FolderActions,
    toggle: () -> Unit
) {
    val name = folder?.name ?: L.drawer.chatHistoryDrawer.general
    val hover = actions.drop == row.folder
    val color = MaterialTheme.colorScheme
    val anchor = rememberChatAnchor(row.folder)
    var menu by remember(anchor) { mutableStateOf(false) }
    val target = if (style.drag) {
        DisposableEffect(actions, row.folder) {
            onDispose { actions.headings.remove(row.folder) }
        }
        Modifier.onGloballyPositioned { actions.headings[row.folder] = it }
    } else Modifier
    Row(Modifier.fillMaxWidth().then(target).chatAnchor(anchor, 14.dp, active = menu)
        .background(if (hover || menu) color.primary.copy(alpha = if (hover) .24f else .14f) else Color.Transparent, RoundedCornerShape(14.dp))
        .semantics {
            heading()
            stateDescription = if (row.expanded) L.components.a11y.expanded else L.components.a11y.collapsed
        }.combinedClickable(role = Role.Button, onClick = toggle,
            onLongClickLabel = L.common.options, onLongClick = { menu = true })
        .heightIn(min = 48.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FolderGlyph(folder, style, Modifier.size(18.dp))
        Text(name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = ChatType.section, color = color.onSurface)
        if (style.running && row.running > 0) Text("● ${row.running}",
            Modifier.semantics { contentDescription = L.folders.activeCount(row.running) },
            style = ChatType.subtitle, color = color.primary)
        if (style.counts) Text(row.count.toString(), style = ChatType.subtitle, color = color.onSurfaceVariant)
        Icon(if (row.expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
            null, Modifier.size(16.dp), tint = color.onSurfaceVariant)
    }
    ChatDropdownMenu(anchor, menu, { menu = false }, kind = ChatMenuKind.History, fitContent = true) {
        if (folder != null) ChatMenuRow(L.folders.edit, Icons.Outlined.Edit) {
            menu = false
            actions.manage(folder)
        }
        ChatMenuRow(L.folders.manage, Icons.Outlined.FolderCopy) {
            menu = false
            actions.manage()
        }
        if (folder != null) ChatMenuRow(L.common.delete, Icons.Outlined.Delete, danger = true) {
            menu = false
            actions.manage(deleting = folder)
        }
    }
}
