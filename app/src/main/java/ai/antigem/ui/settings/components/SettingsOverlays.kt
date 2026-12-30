package ai.antigem.ui.settings.components

import ai.antigem.i18n.L
import ai.antigem.ui.components.AppModalBottomSheet
import ai.antigem.ui.components.LocalChatOverlays
import ai.antigem.ui.settings.LocalSettingsPresented
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    if (!LocalSettingsPresented.current) return
    val overlays = LocalChatOverlays.current
    DisposableEffect(overlays) {
        if (overlays != null) overlays.sheets++
        onDispose { if (overlays != null) overlays.sheets-- }
    }
    AppModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = SettingsCorner, topEnd = SettingsCorner),
        content = content
    )
}

@Composable
internal fun <T> SettingsCollection(
    entries: List<T>,
    key: (T) -> String,
    label: (T) -> String,
    count: (Int) -> String,
    filterLabel: String,
    empty: String,
    add: () -> Unit,
    heading: @Composable () -> Unit,
    row: @Composable (T) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val shown = entries.filter { label(it).contains(query.trim(), ignoreCase = true) }
    // Keep the filter reachable even when the IME leaves less room than the introductory text.
    LazyColumn(Modifier.fillMaxWidth().imePadding(), contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item("heading") { heading() }
        item("actions") {
            SettingsActions(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text(count(shown.size), Modifier.padding(end = 8.dp))
                TextButton(onClick = add) { Text(L.common.add) }
            }
        }
        if (entries.isNotEmpty()) item("filter") {
            SettingsField(filterLabel, query, Modifier.fillMaxWidth()) { query = it }
        }
        if (shown.isEmpty()) item("empty") {
            Text(if (entries.isEmpty()) empty else L.files.fileExplorer.noMatches, Modifier.padding(vertical = 16.dp))
        } else items(shown, key = key, contentType = { "entry" }) { row(it) }
    }
}

/** Keep the complete warning readable above the dialog's fixed confirmation actions. */
@Composable
internal fun SettingsDialogText(text: String, fontSize: TextUnit = TextUnit.Unspecified) {
    Text(text, Modifier.verticalScroll(rememberScrollState()), fontSize = fontSize)
}

@Composable
internal fun SettingsRemoval(title: String, impact: String, cancel: () -> Unit, remove: () -> Unit) {
    if (!LocalSettingsPresented.current) return
    AlertDialog(
        onDismissRequest = cancel,
        title = { Text(title) },
        text = { SettingsDialogText(impact) },
        confirmButton = {
            Button(onClick = remove, colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError
            )) { Text(L.common.delete) }
        },
        dismissButton = { TextButton(onClick = cancel) { Text(L.common.cancel) } },
        shape = RoundedCornerShape(SettingsCorner),
        containerColor = MaterialTheme.colorScheme.surface
    )
}
