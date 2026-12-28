package ai.antigem.ui.agents

import ai.antigem.i18n.L
import ai.antigem.ui.settings.components.SettingsActions
import ai.antigem.ui.settings.components.settingsFocusRing
import ai.antigem.ui.settings.components.settingsToggle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Keep the pencil and model name in one edit target. Test and Remove can wrap together. */
@Composable
internal fun ProviderModelEditorRow(
    title: String, details: String, detailColor: Color,
    edit: String, test: String, remove: String, canTest: Boolean,
    onEdit: () -> Unit, onTest: () -> Unit, onRemove: () -> Unit
) {
    SettingsActions(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Row(
            Modifier.widthIn(min = 112.dp).clip(RoundedCornerShape(8.dp)).settingsFocusRing()
                .clickable(role = Role.Button, onClickLabel = edit, onClick = onEdit)
                .heightIn(min = 48.dp).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(Modifier.weight(1f, fill = false)) {
                Text(title, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (details.isNotBlank()) Text(details, fontSize = 11.sp, lineHeight = 15.sp,
                    fontFamily = FontFamily.Monospace, color = detailColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Outlined.Edit, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        SettingsActions {
            TextButton(enabled = canTest, onClick = onTest,
                modifier = Modifier.semantics { contentDescription = test + " · " + title }) {
                Text(test, Modifier.clearAndSetSemantics {}, fontSize = 12.sp)
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Outlined.Close, remove + " · " + title, Modifier.size(18.dp))
            }
        }
    }
}

/** A single scroll owner keeps search, bulk actions and models reachable with the IME open.
 * The adapter owns the selection, including whether new models start selected. */
@Composable
internal fun <T> ProviderModelChoices(
    models: List<T>, id: (T) -> String, name: (T) -> String?,
    existing: Set<String>, picked: Set<String>, onPick: (Set<String>) -> Unit, clear: String,
    details: @Composable (T, Boolean) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val shown = remember(models, query) {
        models.filter { query.isBlank() || id(it).contains(query, true) || name(it).orEmpty().contains(query, true) }
            .distinctBy(id)
    }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
        if (models.size > 8) item {
            OutlinedTextField(query, { query = it }, label = { Text(L.common.search) },
                singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        item {
            SettingsActions {
                TextButton(onClick = { onPick(picked + shown.map(id).filter { it !in existing }) }) {
                    Text(L.common.selectAll)
                }
                TextButton(onClick = { onPick(picked - shown.map(id).toSet()) }) { Text(clear) }
            }
        }
        if (shown.isEmpty()) item { Text(L.models.modelSelectorBottom.noMatches) }
        items(shown, key = { id(it) }) { model ->
            val key = id(model)
            val added = key in existing
            val checked = added || key in picked
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                .settingsToggle(checked, { onPick(if (it) picked + key else picked - key) }, Role.Checkbox, enabled = !added)
                .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Checkbox(checked = checked, onCheckedChange = null, enabled = !added)
                Column(Modifier.weight(1f)) {
                    Text(name(model)?.takeIf { it.isNotBlank() } ?: key, fontSize = 13.sp, lineHeight = 18.sp)
                    details(model, added)
                }
            }
        }
    }
}
