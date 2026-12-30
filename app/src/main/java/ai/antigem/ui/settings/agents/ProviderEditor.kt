package ai.antigem.ui.settings.agents

import ai.antigem.ui.settings.components.SettingsDialogText
import ai.antigem.i18n.L
import ai.antigem.ui.settings.components.settingsFocusRing
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The adapter retains its draft while switching between these views. */
internal enum class ProviderPart { CONNECTION, MODELS, ADVANCED }

@Composable
internal fun ProviderParts(part: ProviderPart, choose: (ProviderPart) -> Unit) {
    // This strip stays above the form. Wrapping it can use the whole viewport above the IME.
    val scroll = rememberScrollState()
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll).selectableGroup().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ProviderPart.entries.forEach { option ->
            val name = when (option) {
                ProviderPart.CONNECTION -> L.codex.providers.connection
                ProviderPart.MODELS -> L.common.models
                ProviderPart.ADVANCED -> L.claude.settings.advanced
            }
            val anchor = remember { BringIntoViewRequester() }
            if (part == option) LaunchedEffect(part, scroll.maxValue) {
                if (scroll.maxValue in 1 until Int.MAX_VALUE) anchor.bringIntoView()
            }
            FilterChip(selected = option == part, onClick = { choose(option) }, label = { Text(name) },
                modifier = Modifier.bringIntoViewRequester(anchor).settingsFocusRing())
        }
    }
}

/** Native dialog Back and the close action use the same decision. No credential is saveable. */
@Composable
internal fun rememberEditorClose(dirty: Boolean, saving: Boolean, dismiss: () -> Unit, message: String = L.settings.agents.discard): () -> Unit {
    var confirm by remember { mutableStateOf(false) }
    AgentEditGuard(dirty) { confirm = false; dismiss() }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(L.settings.agents.unsaved) },
            text = { SettingsDialogText(message) },
            confirmButton = {
                TextButton(onClick = { confirm = false }) { Text(L.settings.serversSettings.keepEditing) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false; dismiss() }) {
                    Text(L.settings.serversSettings.discardChanges, color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }
    return { if (!saving) { if (dirty) confirm = true else dismiss() } }
}
