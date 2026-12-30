package ai.antigem.ui.drawer

import ai.antigem.data.folders.FolderChat
import ai.antigem.data.folders.FolderOwners
import ai.antigem.data.folders.FolderStyle
import ai.antigem.domain.model.ChatFolder
import ai.antigem.domain.model.Conversation
import ai.antigem.i18n.L
import ai.antigem.theme.ChatType
import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draganddrop.toAndroidDragEvent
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

private class FolderDrag(val window: FolderActions, val owner: FolderOwners, val chat: FolderChat)

@Composable
internal fun FolderDragHandle(chat: Conversation) {
    val actions = LocalFolderActions.current ?: return
    IconButton(onClick = { actions.pick(chat) }, modifier = Modifier.size(36.dp).dragAndDropSource { _ ->
        val owner = actions.controller.book.value.owners ?: return@dragAndDropSource null
        // A non-global Android drag. Never put a conversation ID or title on the clipboard.
        DragAndDropTransferData(clipData = ClipData.newPlainText("AntiGem", ""),
            localState = FolderDrag(actions, owner, owner.key(chat.agent, chat.id)))
    }) {
        Icon(Icons.Outlined.DragIndicator, L.folders.dragAction, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Modifier.folderTarget(actions: FolderActions, id: String): Modifier {
    val target = remember(actions, id) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) { actions.drop = id }
            override fun onExited(event: DragAndDropEvent) { if (actions.drop == id) actions.drop = null }
            override fun onEnded(event: DragAndDropEvent) { if (actions.drop == id) actions.drop = null }
            override fun onDrop(event: DragAndDropEvent): Boolean {
                actions.drop = null
                val drag = event.toAndroidDragEvent().localState as? FolderDrag ?: return false
                if (drag.window !== actions || actions.busy) return false
                actions.move(FolderRequest(drag.owner, setOf(drag.chat)), id.takeUnless { it == NO_FOLDER })
                return true
            }
        }
    }
    return dragAndDropTarget(shouldStartDragAndDrop = {
        (it.toAndroidDragEvent().localState as? FolderDrag)?.window === actions
    }, target = target)
}

@Composable
internal fun FolderHeader(
    row: HistoryRow.Workspace, folder: ChatFolder?, style: FolderStyle, actions: FolderActions,
    toggle: () -> Unit, onNew: () -> Unit
) {
    val name = folder?.name ?: L.drawer.chatHistoryDrawer.general
    val hover = actions.drop == row.folder
    val color = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().then(if (style.drag) Modifier.folderTarget(actions, row.folder) else Modifier)
        .background(if (hover) color.primaryContainer else Color.Transparent, RoundedCornerShape(14.dp))
        .padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min = 48.dp).semantics {
            heading()
            stateDescription = if (row.expanded) L.components.a11y.expanded else L.components.a11y.collapsed
        }.clickable(role = Role.Button, onClick = toggle),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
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
        IconButton(onNew, Modifier.size(40.dp)) { Icon(Icons.Outlined.Add, L.folders.newIn(name), Modifier.size(19.dp)) }
        if (folder != null) IconButton({ actions.manage(folder) }, Modifier.size(40.dp)) {
            Icon(Icons.Outlined.Edit, L.folders.edit, Modifier.size(17.dp))
        }
    }
}
