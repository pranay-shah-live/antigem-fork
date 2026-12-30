package ai.antigem.ui.drawer

import ai.antigem.data.folders.FolderStyle
import ai.antigem.domain.model.ChatFolder
import ai.antigem.i18n.L
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import java.util.UUID

internal fun folderIcon(key: String) = when (key) {
    "code" -> Icons.Outlined.Code
    "work" -> Icons.Outlined.Work
    "star" -> Icons.Outlined.StarOutline
    "book" -> Icons.Outlined.MenuBook
    "science" -> Icons.Outlined.Science
    "idea" -> Icons.Outlined.Lightbulb
    "chat" -> Icons.Outlined.Forum
    "home" -> Icons.Outlined.Home
    "art" -> Icons.Outlined.Palette
    else -> Icons.Outlined.Folder
}

private val darkInk = listOf(0L, 0xff82b4ff, 0xff71dcc4, 0xff9cdd87, 0xffffcd75, 0xffffa38d, 0xffffa3cc, 0xffc8aeff)
private val lightInk = listOf(0L, 0xff255db2, 0xff006b60, 0xff38722c, 0xff8b5700, 0xffac432b, 0xffa13268, 0xff6842ac)

@Composable
internal fun folderColor(index: Int): Color {
    val palette = if (MaterialTheme.colorScheme.surface.luminance() < .5f) darkInk else lightInk
    return if (index in 1..7) Color(palette[index]) else MaterialTheme.colorScheme.primary
}

@Composable
internal fun FolderGlyph(folder: ChatFolder?, style: FolderStyle, modifier: Modifier = Modifier) {
    if (style.icons) Icon(folderIcon(folder?.icon.orEmpty()), null, modifier,
        tint = if (style.colors && folder != null) folderColor(folder.color) else MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun FolderDialogs(actions: FolderActions) {
    val req = actions.request ?: return
    val book by actions.controller.book.collectAsState()
    val folders = book.index.folders
    val moving = req.chats.isNotEmpty()
    var editing by remember(req) { mutableStateOf(req.edit) }
    var deleting by remember(req) { mutableStateOf(req.deleting) }
    var search by remember(req) { mutableStateOf("") }
    val available = req.owners == book.owners && !actions.busy
    val current = req.chats.singleOrNull()?.let { book.index.folder(it.agent, it.id) }
    fun back() {
        if (!actions.busy && editing != null && req.edit == null) {
            editing = null
            actions.error = null
        } else actions.dismiss()
    }
    if (req.deleting == null) Dialog(onDismissRequest = ::back) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.fillMaxWidth().imePadding().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val draft = editing
                Text(when {
                    draft != null && draft.id in book.index.byId -> L.folders.edit
                    draft != null -> L.folders.create
                    moving -> L.folders.move
                    else -> L.folders.manage
                }, style = MaterialTheme.typography.titleLarge)
                if (book.owners != req.owners) Text(L.folders.changed, color = MaterialTheme.colorScheme.error)
                else actions.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (actions.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (draft != null) {
                    FolderEditor(draft, folders, available, moving, ::back) { folder ->
                        actions.save(req, folder, draft.takeIf { it.name.isNotEmpty() })
                    }
                } else {
                    Text(if (moving) L.folders.moveHint else L.folders.selectedProject,
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (folders.size > 6) OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(),
                        label = { Text(L.folders.find) }, singleLine = true)
                    TextButton({
                        editing = ChatFolder(UUID.randomUUID().toString(), "")
                        actions.error = null
                    }, enabled = available) {
                        Icon(Icons.Outlined.CreateNewFolder, null)
                        Spacer(Modifier.width(8.dp))
                        Text(L.folders.create)
                    }
                    LazyColumn(Modifier.weight(1f, fill = false).fillMaxWidth()) {
                        if (moving) item {
                            FolderChoice(null, available, req.chats.size == 1 && current == null,
                                { actions.move(req, null) })
                        }
                        itemsIndexed(folders.filter { it.name.contains(search.trim(), true) }, key = { _, f -> f.id }) { i, f ->
                            if (moving) FolderChoice(f, available, req.chats.size == 1 && f.id == current, { actions.move(req, f.id) })
                            else Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                FolderChoice(f, available, false, { editing = f }) {
                                    IconButton({ editing = f }, enabled = available) { Icon(Icons.Outlined.Edit, L.folders.edit) }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    fun reorder(delta: Int) {
                                        val ids = folders.map { it.id }.toMutableList()
                                        ids.add(i + delta, ids.removeAt(i))
                                        actions.reorder(req, ids)
                                    }
                                    if (search.isBlank()) {
                                        IconButton({ reorder(-1) }, enabled = available && i > 0) {
                                            Icon(Icons.Outlined.KeyboardArrowUp, L.folders.up)
                                        }
                                        IconButton({ reorder(1) }, enabled = available && i < folders.lastIndex) {
                                            Icon(Icons.Outlined.KeyboardArrowDown, L.folders.down)
                                        }
                                    }
                                    IconButton({ deleting = f }, enabled = available) {
                                        Icon(Icons.Outlined.Delete, L.common.delete, tint = MaterialTheme.colorScheme.error)
                                    }
                                    TextButton({ actions.dismiss(); actions.newIn(f.id) }, enabled = available) {
                                        Text(L.folders.newChat)
                                    }
                                }
                            }
                        }
                    }
                    TextButton(::back, Modifier.align(Alignment.End), enabled = !actions.busy) {
                        Text(if (moving) L.common.cancel else L.common.done)
                    }
                }
            }
        }
    }
    deleting?.let { folder ->
        fun cancelDelete() {
            if (req.deleting != null) actions.dismiss() else deleting = null
        }
        AlertDialog(onDismissRequest = ::cancelDelete, title = { Text(L.folders.delete(folder.name)) },
            text = { Text(actions.error ?: if (req.owners != book.owners) L.folders.changed else L.folders.deleteHint) },
            confirmButton = { TextButton({ actions.delete(req, folder) }, enabled = available) {
                Text(L.common.delete, color = MaterialTheme.colorScheme.error)
            } },
            dismissButton = { TextButton(::cancelDelete, enabled = !actions.busy) { Text(L.common.cancel) } })
    }
}

@Composable
private fun FolderChoice(folder: ChatFolder?, enabled: Boolean, selected: Boolean, click: () -> Unit,
                         trailing: @Composable () -> Unit = {}) {
    Surface(onClick = click, enabled = enabled, shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FolderGlyph(folder, FolderStyle(), Modifier.size(22.dp))
            Text(folder?.name ?: L.drawer.chatHistoryDrawer.general, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (selected) Icon(Icons.Outlined.Check, L.folders.current, Modifier.size(20.dp))
            trailing()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FolderEditor(initial: ChatFolder, folders: List<ChatFolder>, enabled: Boolean, moving: Boolean,
                         back: () -> Unit, save: (ChatFolder) -> Unit) {
    var folder by remember(initial.id) { mutableStateOf(initial) }
    val trimmed = folder.copy(name = folder.name.trim())
    val duplicate = folders.any { it.id != folder.id && it.name.equals(trimmed.name, true) } ||
        trimmed.name.equals(L.drawer.chatHistoryDrawer.general, true)
    val iconNames = listOf(L.folders.folder, L.folders.code, L.folders.work, L.folders.star, L.folders.book,
        L.folders.science, L.folders.idea, L.folders.chat, L.folders.home, L.folders.art)
    val colorNames = listOf(L.folders.theme, L.folders.blue, L.folders.teal, L.folders.green, L.folders.amber,
        L.folders.orange, L.folders.pink, L.folders.purple)
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(folder.name, { folder = folder.copy(name = it.take(64)) },
            modifier = Modifier.fillMaxWidth(), label = { Text(L.folders.name) }, singleLine = true,
            leadingIcon = { FolderGlyph(folder, FolderStyle()) }, isError = duplicate)
        if (duplicate) Text(L.folders.duplicate, color = MaterialTheme.colorScheme.error)
        Text(L.folders.icon, style = MaterialTheme.typography.labelLarge)
        FlowRow {
            ChatFolder.icons.forEachIndexed { i, key ->
                val active = key == folder.icon
                Box(Modifier.size(48.dp).padding(2.dp)
                    .background(if (active) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, CircleShape)
                    .selectable(active, role = Role.RadioButton) { folder = folder.copy(icon = key) },
                    contentAlignment = Alignment.Center) {
                    Icon(folderIcon(key), iconNames[i], tint = if (active) folderColor(folder.color) else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Text(L.folders.color, style = MaterialTheme.typography.labelLarge)
        FlowRow {
            colorNames.forEachIndexed { i, label ->
                val active = i == folder.color
                Box(Modifier.size(48.dp).semantics { contentDescription = label }
                    .selectable(active, role = Role.RadioButton) { folder = folder.copy(color = i) }
                    .padding(5.dp).then(if (active) Modifier.border(2.dp, folderColor(i), CircleShape) else Modifier)
                    .padding(5.dp).background(folderColor(i), CircleShape), contentAlignment = Alignment.Center) {
                    if (active) Icon(Icons.Outlined.Check, null, Modifier.size(16.dp),
                        tint = if (folderColor(i).luminance() > .45f) Color.Black else Color.White)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(back) { Text(L.common.cancel) }
            Button({ save(trimmed) }, enabled = enabled && trimmed.valid() && !duplicate) {
                Text(if (moving) L.folders.createMove else L.common.save)
            }
        }
    }
}
