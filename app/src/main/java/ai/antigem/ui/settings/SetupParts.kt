package ai.antigem.ui.settings

import ai.antigem.i18n.L
import ai.antigem.ui.settings.components.settingsFocusRing
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Two related fields, e.g. address and port. Keep the same field nodes when the window
 * resizes so a focused field does not lose its selection or dismiss the keyboard. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SetupFieldPair(content: @Composable RowScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = if (maxWidth < 288.dp * LocalDensity.current.fontScale) 1 else 2,
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically) { content() }
    }
}

/** Membership, description and single-part repair are separate actions, including for keyboard users. */
@Composable
internal fun SetupPart(
    label: String, description: String, size: String, installed: Boolean, running: Boolean,
    enabled: Boolean, checked: Boolean, onCheck: ((Boolean) -> Unit)?,
    action: String, plan: List<String>, source: String, chroot: Boolean, filesReady: Boolean,
    install: (() -> Unit)?
) {
    var details by rememberSaveable { mutableStateOf(false) }
    var review by remember(label, source, chroot, plan, enabled, filesReady) { mutableStateOf(false) }
    val toggle = if (installed || onCheck == null) Modifier.semantics(mergeDescendants = true) {} else
        Modifier.settingsFocusRing().toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheck)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).then(toggle).heightIn(min = 52.dp).padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            when {
                running -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                installed -> Icon(Icons.Outlined.CheckCircle, L.common.installed, tint = MaterialTheme.colorScheme.primary)
                onCheck != null -> Checkbox(checked, onCheckedChange = null, enabled = enabled)
            }
            Column(Modifier.weight(1f)) {
                Text(label, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
                Hint(size)
            }
        }
        val actionLabel = if (running || details) L.common.hide else L.common.more
        TextButton(onClick = { details = !details }, enabled = !running, modifier = Modifier.semantics {
            stateDescription = if (running || details) L.components.a11y.expanded else L.components.a11y.collapsed
        }) {
            Text(actionLabel, Modifier.clearAndSetSemantics { contentDescription = L.settings.shell.address(actionLabel, label) })
        }
    }
    if (details || running) {
        Hint(description)
        if (plan.size > 1) Hint(L.settings.rea.alsoInstallsValue(plan.filter { it != label }.joinToString()))
        if (install != null) {
            OutlinedButton(enabled = enabled, onClick = { review = true }) { Text(action) }
        }
    }
    if (review && install != null && LocalSettingsPresented.current) {
        InstallReview(source, if (chroot) L.settings.setup.chroot else L.settings.setup.container, plan, !filesReady,
            onCancel = { review = false }, onInstall = { review = false; install() }, action = action)
    }
}
