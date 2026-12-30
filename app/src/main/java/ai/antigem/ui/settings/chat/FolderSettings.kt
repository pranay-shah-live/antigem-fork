package ai.antigem.ui.settings.chat

import ai.antigem.data.folders.FolderDatabase
import ai.antigem.data.folders.FolderPreferences
import ai.antigem.data.folders.FolderStyle
import ai.antigem.domain.model.ChatGrouping
import ai.antigem.domain.model.ChatFolder
import ai.antigem.i18n.L
import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
import ai.antigem.ui.drawer.FolderGlyph
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun FolderDisplaySettings(prefs: ai.antigem.data.preferences.AuthPreferences) {
    val scope = rememberCoroutineScope()
    val grouping by prefs.chatGrouping.collectAsState(initial = ChatGrouping.DATE)
    val preferences = FolderPreferences.get(LocalContext.current)
    val style by preferences.style.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(SettingsGap)) {
        SettingsPreview(L.folders.preview) { FolderSample(style) }
        SettingsCardRow {
            Column {
                SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.folders.grouping, keywords = "group sidebar history date project workspace custom folders") {
                    SettingsChoice(L.folders.grouping, grouping, listOf(
                        ChatGrouping.DATE to L.folders.byDate, ChatGrouping.PROJECT to L.folders.byProject,
                        ChatGrouping.FOLDER to L.folders.byFolder
                    )) { mode ->
                        scope.launch {
                            try { prefs.saveChatGrouping(mode) }
                            catch (e: CancellationException) { throw e }
                            catch (_: Exception) { AppToastHelper.showToast(L.folders.failed, ChatToastType.ERROR) }
                        }
                    }
                }
                SettingsRule()
                SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.folders.filter, keywords = "custom categories projects organizer sidebar filter row") {
                    SettingsSwitch(L.folders.filter, style.filter, { on -> preferences.change { it.copy(filter = on) } })
                }
                SettingsRule()
                SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.folders.showIcons, keywords = "custom categories symbol sidebar") {
                    SettingsSwitch(L.folders.showIcons, style.icons, { on -> preferences.change { it.copy(icons = on) } })
                }
                SettingsRule()
                SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.folders.showColors, keywords = "custom categories tint monochrome") {
                    SettingsSwitch(L.folders.showColors, style.colors, { on -> preferences.change { it.copy(colors = on) } }, enabled = style.icons)
                }
                SettingsRule()
                SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.folders.showCounts, keywords = "folder size totals sidebar") {
                    SettingsSwitch(L.folders.showCounts, style.counts, { on -> preferences.change { it.copy(counts = on) } })
                }
                SettingsRule()
                SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.folders.showRunning, keywords = "folder active tasks agent progress") {
                    SettingsSwitch(L.folders.showRunning, style.running, { on -> preferences.change { it.copy(running = on) } })
                }
                SettingsRule()
                SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.folders.showLabels, keywords = "folder subtitle category name") {
                    SettingsSwitch(L.folders.showLabels, style.labels, { on -> preferences.change { it.copy(labels = on) } })
                }
                SettingsRule()
                SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.folders.showDrag, keywords = "drag drop move chats between folders grip") {
                    SettingsSwitch(L.folders.showDrag, style.drag, { on -> preferences.change { it.copy(drag = on) } })
                }
            }
        }
    }
}

@Composable
private fun FolderSample(style: FolderStyle) {
    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(L.drawer.chatHistoryDrawer.allChats, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
            Text(L.common.allProjects, Modifier.padding(end = 10.dp), style = MaterialTheme.typography.labelMedium)
            if (style.filter) Icon(Icons.Outlined.FolderOpen, L.folders.filter, Modifier.size(20.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FolderGlyph(ChatFolder("sample", L.folders.sample, "book", 7), style, Modifier.size(18.dp))
            Text(L.folders.sample, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            if (style.running) Text("● 1", color = MaterialTheme.colorScheme.primary)
            if (style.counts) Text("4")
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (style.drag) Icon(Icons.Outlined.DragIndicator, null, Modifier.size(18.dp))
            Text(L.settings.personal.sampleTitle, style = MaterialTheme.typography.bodyMedium)
        }
        if (style.labels) Text(L.folders.sample, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun FolderBackupSettings() {
    val context = LocalContext.current
    val db = remember(context) { FolderDatabase.get(context) }
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<android.net.Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun transfer(uri: android.net.Uri, restore: Boolean) {
        busy = true
        scope.launch {
            try {
                if (restore) db.importBackup(uri) else db.export(uri)
                AppToastHelper.showToast(if (restore) L.folders.restoreDone else L.folders.backupDone, ChatToastType.SUCCESS)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                AppToastHelper.showToast(if (restore) L.folders.restoreError else L.folders.backupError, ChatToastType.ERROR)
            } finally { busy = false }
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) transfer(uri, false)
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> pending = uri }
    SettingsCardRow {
        Column(Modifier.fillMaxWidth()) {
            Text(L.folders.backupHint, Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.folders.backup, hint = L.folders.backupHint, keywords = "export categories json") {
                TextButton({ save.launch("AntiGem-folders.json") }, Modifier.fillMaxWidth(), enabled = !busy) {
                    Icon(Icons.Outlined.FileUpload, null, Modifier.size(24.dp))
                    Text(L.folders.backup, Modifier.weight(1f).padding(start = 12.dp))
                }
            }
            SettingsRule()
            SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.folders.restore, hint = L.folders.restoreHint, keywords = "import categories json") {
                TextButton({ load.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                    Modifier.fillMaxWidth(), enabled = !busy) {
                    Icon(Icons.Outlined.FileDownload, null, Modifier.size(24.dp))
                    Text(L.folders.restore, Modifier.weight(1f).padding(start = 12.dp))
                }
            }
        }
    }
    pending?.let { source ->
        AlertDialog(onDismissRequest = { pending = null }, title = { Text(L.folders.confirmRestore) },
            text = { Text(L.folders.restoreHint) },
            confirmButton = { TextButton({ pending = null; transfer(source, true) }) {
                Text(L.folders.restore, color = MaterialTheme.colorScheme.error)
            } },
            dismissButton = { TextButton({ pending = null }) { Text(L.common.cancel) } })
    }
}
