package ai.antigem.ui.settings.terminal

import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.i18n.L
import ai.antigem.theme.ThemeTerminal
import ai.antigem.ui.settings.*
import ai.antigem.ui.settings.SettingsSection.*
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.connections.ConnectionCard
import ai.antigem.ui.settings.home.DirectoryLinks
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchDependency
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import ai.antigem.data.clipboard.SafeClipboard
import ai.antigem.data.local.TerminalExtraKeys
import ai.antigem.ui.components.ExtraKey
import ai.antigem.ui.components.terminalKeySpokenName
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp

@Composable
internal fun KeyboardPreferences(prefs: AuthPreferences, writes: CoroutineScope, open: (SettingsSection) -> Unit) {
    val json by prefs.terminalExtraKeys.collectAsState(initial = prefs.getTerminalExtraKeysSync())
    val rows = remember(json) { TerminalExtraKeys.parseOrDefault(json) }
    val chars by prefs.terminalCharBasedInput.collectAsState(initial = prefs.getTerminalCharBasedInputSync())
    var echo by remember(rows) { mutableStateOf<String?>(null) }
    SettingsCardRow {
        SettingsGroupLabel(L.settings.alpha.preview)
        // Only the renderer and touch handling are shared. PASTE, macros and drawer
        // actions just echo their labels, with no clipboard, IME or session access.
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            .background(ThemeTerminal.bg, RoundedCornerShape(10.dp)).padding(horizontal = 4.dp, vertical = 3.dp)) {
            val width = maxWidth
            val minWidth = with(LocalDensity.current) { 44.sp.toDp().coerceAtLeast(48.dp) }
            val height = with(LocalDensity.current) { 32.sp.toDp().coerceAtLeast(48.dp) }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                rows.take(2).forEach { row ->
                    // Match the terminal's equal-width cells. Scroll only when the row cannot
                    // otherwise offer a labelled, 48 dp touch target for every key.
                    val cell = ((width - 2.dp * (row.size - 1)) / row.size).coerceAtLeast(minWidth)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        row.forEach { spec ->
                            val label = TerminalExtraKeys.label(spec)
                            val popup = spec.popup?.let(TerminalExtraKeys::label)
                            ExtraKey(label, modifier = Modifier.size(cell, height),
                                popupLabel = popup, onPopup = popup?.let { { echo = terminalKeySpokenName(it) } }) {
                                echo = terminalKeySpokenName(label)
                            }
                        }
                    }
                }
            }
        }
        val feedback = echo?.let { L.settings.terminal.pressed(it) }
        Box(Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp)
            .clearAndSetSemantics {
                contentDescription = feedback ?: L.settings.terminal.tryKeys
                liveRegion = LiveRegionMode.Polite
            }) {
            Text(L.settings.terminal.tryKeys, Modifier.alpha(if (feedback == null) 1f else 0f),
                style = MaterialTheme.typography.bodyMedium)
            if (feedback != null) Text(feedback, style = MaterialTheme.typography.bodyMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
    DirectoryLinks(TERMINAL_KEYS to Icons.Outlined.Keyboard, open = open)
    SettingsCardRow {
        SearchableSetting(SettingsSection.TERMINAL_KEYBOARD, L.settings.dialog.characterBasedInput,
            hint = L.settings.dialog.forKeyboardsThatMisbehaveInThe, keywords = "keyboard ime typing") {
            SettingsSwitch(L.settings.dialog.characterBasedInput, chars,
                { writes.launch { prefs.saveTerminalCharBasedInput(it) } }, hint = L.settings.dialog.forKeyboardsThatMisbehaveInThe)
        }
    }
}

@Composable
internal fun ExtraKeysEditor(editor: TerminalDraft, prefs: AuthPreferences, writes: CoroutineScope) {
    val current = prefs.terminalKeyboard.collectAsState(initial = remember(prefs) {
        prefs.getTerminalExtraKeysSync() to prefs.getTerminalSessionShortcutsSync()
    }).value
    val draft = remember(editor) { editor.keys ?: KeyDraft(current).also { editor.keys = it } }
    val context = LocalContext.current
    with(draft) {
        LaunchedEffect(current) {
            if (!saving && current != saved && !dirty && editing == null && prompt == null) refresh(current)
        }
        if (current != saved && !saving && (dirty || editing != null || prompt != null)) {
            ConnectionCard {
                Text(L.settings.terminal.keysChanged, color = MaterialTheme.colorScheme.error)
                TextButton({ refresh(current) }) { Text(L.settings.terminal.reload) }
            }
        }
        ConnectionCard {
            SearchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.extraKeys.extraKeys, keywords = "edit macro swipe popup label reorder") {
                Text(L.settings.extraKeys.extraKeys, style = MaterialTheme.typography.titleMedium)
            }
            Hint(L.settings.terminal.layoutHint)
            LayoutStrip(draft, prefs, writes)
            if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
            problem?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        }
        ShortcutFields(draft, prefs, writes)
        ConnectionCard {
            SearchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.extraKeys.importFromTermux, keywords = "paste properties") {
                TextButton({ problem = null; prompt = KeyPrompt.Import }, enabled = !saving && !assignmentsChanged) {
                    Text(L.settings.extraKeys.importFromTermux)
                }
            }
            SearchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.extraKeys.copyAsTermuxSettings, keywords = "export properties") {
                TextButton({
                    problem = null
                    message = null
                    if (SafeClipboard.copy(context, "termux.properties", TerminalExtraKeys.exportText(rows, shortcuts)))
                        message = L.settings.extraKeys.copiedPasteItIntoTermux
                    else problem = L.settings.terminal.copyFailed
                }, enabled = !saving && !assignmentsChanged) { Text(L.settings.extraKeys.copyAsTermuxSettings) }
            }
            SearchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.extraKeys.resetToDefault) {
                TextButton({ prompt = KeyPrompt.Reset }, enabled = !saving) { Text(L.settings.extraKeys.resetToDefault) }
            }
            if (assignmentsChanged) Hint(L.settings.terminal.finishAssignments)
            else if (prompt == null) message?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        }
        if (LocalSettingsPresented.current) KeyDialogs(draft, prefs, writes)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LayoutStrip(draft: KeyDraft, prefs: AuthPreferences, writes: CoroutineScope) = with(draft) {
    val r = selectedRow
    val i = selectedKey
    val row = rows[r]
    searchDependency(i < 0 || rows.size == 1, "settings.extraKeys.extraKeys", L.settings.extraKeys.extraKeys) {
        when (it) {
            "settings.terminal.moveKey" -> i < 0 || rows.size == 1
            "settings.extraKeys.changeTheKey", "settings.extraKeys.moveLeft", "settings.extraKeys.moveRight",
            "common.delete" -> i < 0
            else -> false
        }
    }
    searchDependency(editing == null, "settings.extraKeys.addAKey", L.settings.extraKeys.addAKey) {
        it in setOf("settings.extraKeys.keyOrText", "settings.extraKeys.severalKeysInARowMacro",
            "settings.extraKeys.swipeUpOptional", "settings.extraKeys.labelOptional")
    }
    fun shift(source: Int, key: Int, step: Int) {
        if (key < 0 && source + step in rows.indices)
            commit(prefs, writes, move(source, key, step), row = source + step)
        else if (key >= 0 && key + step in rows[source].indices)
            commit(prefs, writes, move(source, key, step), row = source, index = key + step)
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    fun drag(source: Int, key: Int) = Modifier.pointerInput(rows, source, key, saving, rtl) {
        if (saving) return@pointerInput
        var total = 0f
        detectDragGesturesAfterLongPress(onDragStart = { select(source, key); total = 0f },
            onDragEnd = {
                if (kotlin.math.abs(total) > 24.dp.toPx()) shift(source, key, if (total < 0f) -1 else 1)
            }) { change, delta ->
            change.consume()
            total += if (key < 0) delta.y else if (rtl) -delta.x else delta.x
        }
    }
    rows.forEachIndexed { ri, keys ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val title = L.settings.extraKeys.rowNumber(ri + 1)
            Box(Modifier.size(48.dp).then(drag(ri, -1)).settingsFocusRing().selectable(ri == r && i < 0, !saving, Role.Button) {
                select(ri)
            }.semantics { contentDescription = title }, contentAlignment = Alignment.Center) {
                Icon(if (ri == r && i < 0) Icons.Outlined.Check else Icons.Outlined.DragHandle, null)
            }
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                keys.forEachIndexed { ki, key ->
                    val label = TerminalExtraKeys.label(key)
                    val popup = key.popup?.let(TerminalExtraKeys::label)
                    val picked = ri == r && i == ki
                    val spoken = if (popup == null) terminalKeySpokenName(label) else
                        L.settings.terminal.swipeKey(terminalKeySpokenName(label), terminalKeySpokenName(popup))
                    Column(Modifier.then(drag(ri, ki)).settingsFocusRing().selectable(picked, !saving, Role.Button) { select(ri, ki) }
                        .sizeIn(minWidth = 48.dp, minHeight = 52.dp, maxWidth = 120.dp)
                        .semantics { contentDescription = L.settings.terminal.position(ri + 1, ki + 1, spoken) }
                        .padding(horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        if (popup != null) Text(popup, Modifier.clearAndSetSemantics {}, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, fontSize = 10.sp, lineHeight = 13.sp)
                        Text(label, Modifier.clearAndSetSemantics {}, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (picked) Icon(Icons.Outlined.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                        else Spacer(Modifier.size(16.dp))
                    }
                }
            }
        }
    }
    SettingsRule(0.dp)
    Text(if (i < 0) L.settings.extraKeys.rowNumber(r + 1)
        else L.settings.terminal.position(r + 1, i + 1, TerminalExtraKeys.label(row[i])))
    FlowRow {
        if (i >= 0) {
            val left = if (rtl) 1 else -1
            SearchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.extraKeys.changeTheKey) {
                TextButton({ edit(r, i) }, enabled = !saving) { Text(L.settings.extraKeys.changeTheKey) }
            }
            SearchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.extraKeys.moveLeft) {
                TextButton({ shift(r, i, left) }, enabled = !saving && i + left in row.indices) { Text(L.settings.extraKeys.moveLeft) }
            }
            SearchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.extraKeys.moveRight) {
                TextButton({ shift(r, i, -left) }, enabled = !saving && i - left in row.indices) { Text(L.settings.extraKeys.moveRight) }
            }
        } else {
            SearchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.extraKeys.moveUp) {
                TextButton({ shift(r, i, -1) }, enabled = !saving && r > 0) { Text(L.settings.extraKeys.moveUp) }
            }
            SearchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.extraKeys.moveDown) {
                TextButton({ shift(r, i, 1) }, enabled = !saving && r < rows.lastIndex) { Text(L.settings.extraKeys.moveDown) }
            }
        }
        if (i >= 0 && rows.size > 1) SearchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.terminal.moveKey) {
            SettingsChoice(L.settings.terminal.moveKey, r,
            rows.indices.map { it to L.settings.extraKeys.rowNumber(it + 1) }) { target ->
            if (!saving && target != r) {
                val next = rows.mapIndexed { n, keys -> when (n) {
                    target -> keys + row[i]
                    r -> keys.filterIndexed { k, _ -> k != i }
                    else -> keys
                } }.filter { it.isNotEmpty() }
                commit(prefs, writes, next, row = if (r < target && row.size == 1) target - 1 else target, index = rows[target].size)
            }
            }
        }
        val delete = {
            problem = null
            if (remove().isEmpty()) problem = L.settings.extraKeys.keepAtLeastOneKey
            else prompt = if (i < 0) KeyPrompt.Row else KeyPrompt.Key
        }
        if (i < 0) SearchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.extraKeys.deleteRow) {
            TextButton(delete, enabled = !saving) { Text(L.settings.extraKeys.deleteRow) }
        } else SearchableSetting(SettingsSection.TERMINAL_KEYS, L.common.delete, keywords = "key") {
            TextButton(delete, enabled = !saving) { Text(L.common.delete) }
        }
    }
    FlowRow {
        SearchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.extraKeys.addAKey, keywords = "macro label swipe") {
            TextButton({ edit(r, row.size) }, enabled = !saving) { Text(L.settings.extraKeys.addAKey) }
        }
        SearchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.extraKeys.addRow) {
            TextButton({ edit(rows.size, 0) }, enabled = !saving) { Text(L.settings.extraKeys.addRow) }
        }
    }
}

@Composable
private fun ShortcutFields(draft: KeyDraft, prefs: AuthPreferences, writes: CoroutineScope) = with(draft) {
    ConnectionCard {
        SearchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.extraKeys.sessionShortcuts, keywords = "ctrl assign keyboard") {
            Text(L.settings.extraKeys.sessionShortcuts, style = MaterialTheme.typography.titleMedium)
        }
        Hint(L.settings.extraKeys.pressCtrlThenTheKey)
        @Composable fun binding(action: String) {
            val error = conflict(shortcuts, action)
            OutlinedTextField(shortcuts[action].orEmpty(), { value ->
                val key = if (value.isEmpty()) "" else String(Character.toChars(value.codePointBefore(value.length)))
                shortcuts = shortcuts + (action to TerminalExtraKeys.cleanShortcutKey(key))
            }, Modifier.fillMaxWidth(), enabled = !saving, singleLine = true, label = { Text(shortcutName(action)) },
                prefix = { Text(L.settings.extraKeys.ctrlPlus) }, isError = error != null,
                supportingText = if (error == null) null else ({ Text(error) }))
        }
        SearchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.extraKeys.newSession) { binding("create") }
        SearchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.extraKeys.previousSession) { binding("previous") }
        SearchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.extraKeys.nextSession) { binding("next") }
        SearchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.extraKeys.renameSession) { binding("rename") }
        SearchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.extraKeys.openTheSessionsMenu) { binding("drawer") }
        SearchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.terminal.saveShortcuts) {
            Button({ commit(prefs, writes, bindings = shortcuts) }, enabled = !saving && assignmentsChanged && clash == null) {
                Text(L.settings.terminal.saveShortcuts)
            }
        }
        if (assignmentsChanged) TextButton({ resetDraft() }, enabled = !saving) { Text(L.common.cancel) }
    }
}
