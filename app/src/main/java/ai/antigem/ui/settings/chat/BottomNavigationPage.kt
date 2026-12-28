package ai.antigem.ui.settings.chat

import ai.antigem.data.netcap.NetcapFeature
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.preferences.BottomNavigation
import ai.antigem.data.preferences.NavigationSize
import ai.antigem.data.preferences.NavigationStyle
import ai.antigem.i18n.L
import ai.antigem.ui.components.BottomNavigationPreview
import ai.antigem.ui.components.chatPinIcon
import ai.antigem.ui.components.rememberChatPinPicker
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.appearance.sunset
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.homeValue
import ai.antigem.ui.settings.rememberFloatingSwitcherStyle
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchDependency
import ai.antigem.ui.settings.search.searchableSetting
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

@Composable
internal fun BottomNavigationPage(prefs: AuthPreferences) {
    val config by prefs.bottomNavigation.collectAsState(initial = remember(prefs) { prefs.bottomNavigationSync() })
    val network = NetcapFeature.active.homeValue()
    val pins = config.visiblePins(network)
    val editChat = rememberChatPinPicker(prefs)
    val scope = LocalLifecycleOwner.current.lifecycleScope
    fun edit(update: (BottomNavigation) -> BottomNavigation) {
        scope.launch { prefs.editBottomNavigation(update) }
    }
    val t = L.settings.bottomNav
    searchDependency(!network, "settings.bottomNav.pins", t.pins) { it == "netcap.ui.switcherLabel" }
    Column(
        Modifier.fillMaxSize().settingsScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(SettingsGap)
    ) {
        SettingsCardRow {
            SearchableSetting(SettingsSection.BOTTOM_NAVIGATION, L.settings.bottomNav.style,
                keywords = "enable disable floating pills bottom bar both dock") {
                SettingsChoice(t.style, config.style, listOf(NavigationStyle.PILLS to t.pills,
                    NavigationStyle.BOTTOM to t.bar, NavigationStyle.BOTH to t.both)) { style ->
                    edit { it.copy(style = style) }
                }
            }
        }
        SearchableSetting(SettingsSection.BOTTOM_NAVIGATION, L.settings.bottomNav.preview, keywords = "drag slide tabs") {
            NavigationStyleTrial(prefs, config, pins)
        }
        SettingsCardRow {
            SearchableSetting(SettingsSection.BOTTOM_NAVIGATION, L.settings.bottomNav.size,
                keywords = "compact default large height") {
                SettingsChoice(t.size, config.size, listOf(NavigationSize.COMPACT to L.settings.modern.compact,
                    NavigationSize.DEFAULT to L.settings.dialog.defaultMode, NavigationSize.LARGE to L.settings.dialog.large)) { size ->
                    edit { it.copy(size = size) }
                }
            }
            SettingsRule()
            SearchableSetting(SettingsSection.BOTTOM_NAVIGATION, L.settings.bottomNav.keyboard, keywords = "typing ime") {
                SettingsSwitch(t.keyboard, config.hideWithKeyboard, { value -> edit { it.copy(hideWithKeyboard = value) } })
            }
            SettingsRule()
            SearchableSetting(SettingsSection.BOTTOM_NAVIGATION, L.settings.bottomNav.haptics, keywords = "vibrate touch") {
                SettingsSwitch(t.haptics, config.haptics, { value -> edit { it.copy(haptics = value) } })
            }
        }
        Column(Modifier.searchableSetting(SettingsSection.BOTTOM_NAVIGATION, L.settings.bottomNav.pins,
            hint = L.settings.bottomNav.limit, keywords = "favorites favourites reorder destinations tabs pin chat shortcut icon image picture remove")) {
            SettingsCardRow {
                SettingsGroupLabel(t.pins)
                Text(t.limit, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OrderGroups(pins, BottomNavigation.pages.filter { network || it != "network" },
                minShown = BottomNavigation.minPins,
                save = { order -> edit { it.withVisiblePins(order, network) } }) { id ->
                val chat = config.chats[id]
                if (chat != null) return@OrderGroups OrderItem(
                    chat.title.ifBlank { L.common.chat }, chatPinIcon(chat.icon), Modifier, chat.image
                ) { editChat(chat) }
                val target = when (id) {
                    "chat" -> Modifier.searchableSetting(SettingsSection.BOTTOM_NAVIGATION, L.common.chat)
                    "ide" -> Modifier.searchableSetting(SettingsSection.BOTTOM_NAVIGATION, L.settings.dialog.ideCodeEditor)
                    "terminal" -> Modifier.searchableSetting(SettingsSection.BOTTOM_NAVIGATION, L.common.terminal)
                    "browser" -> Modifier.searchableSetting(SettingsSection.BOTTOM_NAVIGATION, L.settings.dialog.webBrowser)
                    "notes" -> Modifier.searchableSetting(SettingsSection.BOTTOM_NAVIGATION, L.common.notesToDos)
                    "files" -> Modifier.searchableSetting(SettingsSection.BOTTOM_NAVIGATION, L.settings.dialog.filesFileExplorer)
                    "run" -> Modifier.searchableSetting(SettingsSection.BOTTOM_NAVIGATION, L.settings.dialog.runBuildRunCommands)
                    "private" -> Modifier.searchableSetting(SettingsSection.BOTTOM_NAVIGATION, L.privateSpace.settings.switcherLabel)
                    "teams" -> Modifier.searchableSetting(SettingsSection.BOTTOM_NAVIGATION, L.common.teams)
                    "network" -> Modifier.searchableSetting(SettingsSection.BOTTOM_NAVIGATION, L.netcap.ui.switcherLabel)
                    else -> Modifier
                }
                OrderItem(pillPageTitle(id), pillPageIcon(id), target)
            }
        }
    }
}

/** A pill-only installation can still try the bar without enabling it. */
@Composable
private fun NavigationStyleTrial(prefs: AuthPreferences, config: BottomNavigation, pins: List<String>) {
    val t = L.settings.bottomNav
    var tryingBar by remember(config.style) { mutableStateOf(false) }
    val bar = config.enabled || tryingBar
    val pills = config.showPills && !tryingBar
    val toggle: (@Composable () -> Unit)? = if (config.enabled) null else ({
        TextButton({ tryingBar = !tryingBar }, Modifier.settingsFocusRing()
            .semantics { stateDescription = if (tryingBar) t.bar else t.pills }) {
            Text(if (tryingBar) L.settings.alpha.collapse else t.preview)
        }
    })
    SettingsPreview(label = if (config.enabled) t.preview else L.settings.alpha.preview, actions = toggle) {
        NavigationTrial(
            Modifier.height(if (bar && pills) 164.dp else 96.dp),
            background = { Spacer(Modifier.fillMaxSize().drawBehind { sunset(size.width, size.height) }) }
        ) { page ->
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                if (pills) {
                    val edge = rememberFloatingSwitcherStyle(prefs) == "RIGHT_EDGE"
                    val handle by prefs.floatingSwitcherHandleIcon.collectAsState(
                        initial = remember(prefs) { prefs.getFloatingSwitcherHandleIconSync() }
                    )
                    val orientation by prefs.floatingSwitcherOrientation.collectAsState(
                        initial = remember(prefs) { prefs.getFloatingSwitcherOrientationSync() }
                    )
                    val label = if (edge) L.settings.switcherOverviewSettings.pillStyleRightEdge else t.pills
                    Box(Modifier.fillMaxWidth().weight(1f).clearAndSetSemantics { contentDescription = label }) {
                        SavedHandle(handle, edge, prefs, orientation, page)
                    }
                }
                if (bar && pins.isNotEmpty()) {
                    // Preserve the chosen icons and order. The actual rows below own chat names
                    // and pictures, which a sample should neither announce nor decode again.
                    val sampleChats = buildMap {
                        var number = 0
                        for (id in pins) {
                            val chat = config.chats[id] ?: continue
                            put(id, chat.copy(title = t.chatSample(++number), image = null))
                        }
                    }
                    Box(Modifier.padding(8.dp)) {
                        BottomNavigationPreview(config.copy(chats = sampleChats), pins, page)
                    }
                }
            }
        }
    }
}
