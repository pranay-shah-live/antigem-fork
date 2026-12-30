package ai.antigem.ui.settings

import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.preferences.TerminalLauncherManager
import ai.antigem.i18n.L
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchDependency
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Android aliases are authoritative, including after an external launcher change. */
@Composable
internal fun LauncherSettings(prefs: AuthPreferences) {
    val context = LocalContext.current
    val manager = TerminalLauncherManager
    val scope = rememberCoroutineScope()
    var launcher by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    // The package manager is local and authoritative. Read the two aliases once on entry or
    // resume, and consult the saved preference only when neither alias is active.
    if (setupForeground(waitForTransition = false)) LaunchedEffect(context) {
        launcher = withContext(Dispatchers.IO) {
            val current = manager.getLauncherStyle(context, fallbackStyle = "")
            current.isNotEmpty() to current.ifEmpty { prefs.terminalLauncherStyle.first() }
        }
    }
    val (enabled, style) = launcher ?: run {
        SettingsCardRow {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(L.settings.dialog.separateTerminalAppIcon, style = MaterialTheme.typography.titleMedium)
                    Text(L.settings.dialog.showADedicatedTerminalIconOn, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Box(Modifier.size(52.dp, 32.dp), contentAlignment = Alignment.Center) {
                    if (LocalSettingsReady.current) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }
        }
        return
    }
    searchDependency(!enabled, "settings.dialog.separateTerminalAppIcon", L.settings.dialog.separateTerminalAppIcon) {
        it == "settings.dialog.launcherIconNameStyle"
    }
    SettingsCardRow {
        SearchableSetting(SettingsSection.HOME_TERMINAL, L.settings.dialog.separateTerminalAppIcon,
            hint = L.settings.dialog.showADedicatedTerminalIconOn, keywords = "launcher home shortcut antiterm") {
            SettingsSwitch(L.settings.dialog.separateTerminalAppIcon, enabled, { on ->
                manager.applyLauncherSetting(context, on, style)
                launcher = on to style
                scope.launch {
                    prefs.setTerminalLauncherStyle(style)
                    prefs.setTerminalLauncherEnabled(on)
                }
            }, hint = L.settings.dialog.showADedicatedTerminalIconOn)
        }
        if (enabled) SearchableSetting(SettingsSection.HOME_TERMINAL, L.settings.dialog.launcherIconNameStyle,
            keywords = "antiterm termux terminal classic") {
            Column(Modifier.selectableGroup()) {
                SettingsGroupLabel(L.settings.dialog.launcherIconNameStyle)
                listOf(manager.STYLE_ANTITERM, manager.STYLE_TERMUX).forEach { option ->
                    val classic = option == manager.STYLE_TERMUX
                    Row(Modifier.fillMaxWidth().settingsFocusRing().selectable(style == option, role = Role.RadioButton) {
                        if (style != option) {
                            manager.applyLauncherSetting(context, true, option)
                            launcher = true to option
                            scope.launch { prefs.setTerminalLauncherStyle(option) }
                        }
                    }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(32.dp).clip(RoundedCornerShape(8.dp))) {
                            if (classic) Image(painterResource(ai.antigem.R.drawable.ic_termux_foreground), null,
                                Modifier.matchParentSize().background(Color.Black).graphicsLayer { scaleX = 1.5f; scaleY = 1.5f })
                            else ai.antigem.ui.components.AppIconImage(contentDescription = null,
                                modifier = Modifier.matchParentSize())
                        }
                        Column(Modifier.weight(1f)) {
                            Text(if (classic) L.common.termux else L.settings.shell.antiTerm)
                            Text(if (classic) L.settings.dialog.classicPromptIconName else L.settings.dialog.modernAntigemStyledIconName,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        RadioButton(style == option, onClick = null)
                    }
                }
            }
        }
    }
}
