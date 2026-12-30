package ai.antigem.ui.settings.chat

import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.preferences.ReplyCostSetting
import ai.antigem.domain.model.AgentKind
import ai.antigem.i18n.L
import ai.antigem.theme.EtaSurface
import ai.antigem.theme.LocalChatScheme
import ai.antigem.theme.ModernUi
import ai.antigem.ui.components.AgentIconRow
import ai.antigem.ui.components.AgentLogo
import ai.antigem.ui.components.CompactAgentPickerSample
import ai.antigem.ui.components.ControlChipsPreview
import ai.antigem.ui.components.LocalChatPage
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.homeValue
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchDependency
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
internal fun MessageDetailsPage(showMessageStats: Boolean, onToggleShowMessageStats: (Boolean) -> Unit, chatScale: Float) {
    val cost = ReplyCostSetting.show.homeValue()
    SettingsForm {
        part("reply", "sample") { ReplySample(showMessageStats, cost, chatScale) }
        part("stats", "switch", "settings.dialog.showMessageStats", "settings.dialog.showReplyCost") {
            SettingsCardRow {
                SearchableSetting(SettingsSection.MESSAGE_DETAILS, L.settings.dialog.showMessageStats,
                    hint = L.settings.dialog.tokenCountsCachePercentageAndTime, keywords = "tokens usage time", jarvis = "show_message_stats") {
                    SettingsSwitch(L.settings.dialog.showMessageStats, showMessageStats, onToggleShowMessageStats)
                }
                SettingsRule()
                SearchableSetting(SettingsSection.MESSAGE_DETAILS, L.settings.dialog.showReplyCost,
                    hint = L.settings.dialog.whatEachReplyCostWhenTheAgent, keywords = "price money dollars reply") {
                    SettingsSwitch(L.settings.dialog.showReplyCost, cost,
                        ReplyCostSetting::set, enabled = showMessageStats,
                        hint = if (showMessageStats) L.settings.dialog.whatEachReplyCostWhenTheAgent else L.settings.personal.cost)
                }
            }
        }
    }
}

@Composable
internal fun AgentStepsPage(
    groupAgentSteps: Boolean, onToggleGroupAgentSteps: (Boolean) -> Unit,
    groupStepsMin: Int, onSetGroupStepsMin: (Int) -> Unit, chatScale: Float
) {
    searchDependency(!groupAgentSteps, "settings.dialog.groupAgentSteps", L.settings.dialog.groupAgentSteps) {
        it == "settings.dialog.foldAfterStepsInARow"
    }
    searchDependency(!groupAgentSteps || groupStepsMin > 3, "settings.dialog.groupAgentSteps", L.settings.dialog.groupAgentSteps) {
        it == "settings.alpha.tryExpand"
    }
    SettingsForm {
        part("actions", "sample", "settings.alpha.tryExpand") { StepsSample(groupAgentSteps, groupStepsMin, chatScale) }
        part("steps", "switch", "settings.dialog.groupAgentSteps", "settings.dialog.foldAfterStepsInARow") {
            SettingsCardRow {
                SearchableSetting(SettingsSection.AGENT_STEPS, L.settings.dialog.groupAgentSteps,
                    hint = L.settings.dialog.runsOfThinkingAndToolCalls, keywords = "fold collapse tool calls pill", jarvis = "group_agent_steps") {
                    SettingsSwitch(L.settings.dialog.groupAgentSteps, groupAgentSteps, onToggleGroupAgentSteps)
                }
                if (groupAgentSteps) {
                    SettingsRule()
                    SearchableSetting(SettingsSection.AGENT_STEPS, L.settings.dialog.foldAfterStepsInARow,
                        keywords = "group agent minimum pill", jarvis = "group_steps_min") {
                        SettingsChoice(L.settings.dialog.foldAfterStepsInARow, groupStepsMin,
                            (0..6).map { it to when (it) {
                                0 -> L.settings.alpha.zero
                                1 -> L.settings.alpha.single
                                else -> L.settings.alpha.folds(it)
                            } }, L.settings.alpha.folds(groupStepsMin), onSetGroupStepsMin)
                    }
                }
            }
        }
    }
}

@Composable
internal fun LinkSettings(prefs: AuthPreferences) {
    val scope = rememberCoroutineScope()
    val mode by prefs.chatLinkOpenMode.collectAsState(initial = remember(prefs) { prefs.getChatLinkOpenModeSync() })
    val choices = listOf("ASK" to L.settings.dialog.chatLinksAsk,
        "IN_APP" to L.settings.dialog.chatLinksInApp, "EXTERNAL" to L.settings.dialog.chatLinksExternal)
    val selected = mode.uppercase().takeIf { id -> choices.any { it.first == id } } ?: "ASK"
    val link = L.chat.linkOpener
    val ask = selected == "ASK"
    val builtIn = selected == "IN_APP"
    val domain = L.settings.alpha.domain
    val description = when {
        ask -> listOf(domain, link.openLinkWith, link.builtInBrowser, link.externalBrowser).joinToString(". ")
        builtIn -> "$domain. ${link.builtInBrowserDesc}"
        else -> "$domain. ${link.externalBrowserDesc}"
    }
    SettingsForm {
        part("domain", "sample") {
            SettingsPreview(description) {
                EtaSurface(LocalChatScheme.current) {
                    val colors = MaterialTheme.colorScheme
                    Column(Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(14.dp)).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(if (ask || builtIn) Icons.Outlined.Language else Icons.Outlined.OpenInBrowser,
                                null, Modifier.size(22.dp), tint = colors.primary)
                            Column(Modifier.weight(1f)) {
                                if (ask) Text(link.openLinkWith, style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant)
                                Text(domain, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                                if (!ask) Text(if (builtIn) link.builtInBrowserDesc else link.externalBrowserDesc,
                                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                        }
                        if (ask) SettingsActions(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            listOf(Icons.Outlined.Language to link.builtInBrowser,
                                Icons.Outlined.OpenInBrowser to link.externalBrowser).forEach { (symbol, label) ->
                                Row(verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Icon(symbol, null, Modifier.size(16.dp), tint = colors.primary)
                                    Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurface)
                                }
                            }
                        }
                    }
                }
            }
        }
        part("links", "choice", "settings.dialog.chatLinksOpenIn") {
            SearchableSetting(SettingsSection.CHAT_LINKS, L.settings.dialog.chatLinksOpenIn,
                hint = L.settings.dialog.chatLinksOpenInHint, keywords = "browser url localhost link default") {
                Column(Modifier.selectableGroup()) {
                    SettingsGroupLabel(L.settings.dialog.chatLinksOpenIn)
                    SettingsCardRow {
                        choices.forEachIndexed { index, (id, label) ->
                            if (index > 0) SettingsRule()
                            CheckedSetting(label, id == selected) {
                                scope.launch { prefs.saveChatLinkOpenMode(id) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ChatHeaderPage(
    chatHeaderItems: List<String>, onSetChatHeaderItems: (List<String>) -> Unit,
    floating: Boolean, telemetry: Boolean
) {
    SettingsForm {
        part("headerSample", "preview") { HeaderSample(chatHeaderItems, floating, telemetry) }
        part("header", "icons", "settings.dialog.chatHeaderIcons",
            "settings.dialog.newChat", "settings.dialog.ideCodeEditor", "common.terminal", "settings.dialog.webBrowser",
            "common.notesToDos", "settings.dialog.filesFileExplorer", "settings.dialog.runBuildRunCommands") {
            // Chat Header Icons Card: shortcut buttons in the chat's top bar, next to the project
            ChatHeaderIconsCard(
                items = chatHeaderItems,
                onSetItems = onSetChatHeaderItems
            )
        }
    }
}

@Composable
internal fun AgentPickerPage() {
    SettingsForm {
        part("picker", "choices", "settings.modern.picker", "settings.modern.pickerColors") {
            SettingsCardRow {
                SearchableSetting(SettingsSection.AGENT_PICKER, L.settings.modern.picker, keywords = "compact switch agents icon row") {
                    Column(Modifier.fillMaxWidth().selectableGroup()) {
                        AgentPickerChoice(compact = true)
                        SettingsRule()
                        AgentPickerChoice(compact = false)
                    }
                }
                SettingsRule()
                SearchableSetting(SettingsSection.AGENT_PICKER, L.settings.modern.pickerColors,
                    keywords = "new chat agent picker icon row logos monochrome color black white grayscale") {
                    SettingsSwitch(L.settings.modern.pickerColors, !ModernUi.monochromePicker,
                        { ModernUi.useMonochromePicker(!it) })
                }
            }
        }
        part("chips", "switch", "settings.modern.chatChips") {
            SettingsCardRow {
                SearchableSetting(SettingsSection.AGENT_PICKER, L.settings.modern.chatChips,
                    keywords = "composer quick actions reasoning thinking level effort context permissions sliders") {
                    SettingsSwitch(L.settings.modern.chatChips, ModernUi.controlChips, ModernUi::showControlChips)
                }
            }
        }
        part("chipsSample", "preview") {
            val show = ModernUi.controlChips
            SettingsPreview(if (show) L.settings.personal.chipsShown else L.settings.personal.chipsHidden) {
                EtaSurface(LocalChatScheme.current) { ControlChipsPreview(show) }
            }
        }
    }
}

/** Both examples stay visible so the row color can be previewed before changing layouts. */
@Composable
private fun AgentPickerChoice(compact: Boolean) {
    val selected = ModernUi.compact == compact
    val label = if (compact) L.settings.modern.compact else L.settings.modern.row
    Column(
        Modifier.fillMaxWidth().settingsFocusRing()
            .selectable(selected, role = Role.RadioButton) { ModernUi.useCompactPicker(compact) }
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
            RadioButton(selected, onClick = null)
        }
        EtaSurface(LocalChatScheme.current) {
            BoxWithConstraints(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp))
                    .padding(vertical = 6.dp).clearAndSetSemantics {},
                contentAlignment = Alignment.Center
            ) {
                if (compact) {
                    CompositionLocalProvider(LocalChatPage provides null) { CompactAgentPickerSample(AgentKind.CLAUDE) }
                } else {
                    val count = ((maxWidth + 2.dp) / 64.dp).toInt().coerceIn(2, 4)
                    val agents = listOf(AgentKind.AGY, AgentKind.CLAUDE, AgentKind.OPENCODE, AgentKind.CODEX).take(count)
                    AgentIconRow(
                        visibleAgents = agents,
                        selected = AgentKind.CLAUDE,
                        monochrome = ModernUi.monochromePicker,
                        statusColors = agents.associateWith { ai.antigem.theme.AppColors.success }
                    )
                }
            }
        }
    }
}

@Composable
internal fun ChatSidebarPage(prefs: AuthPreferences) {
    SettingsForm {
        part("sidebarPreview", "preview") {
            SidebarSample()
        }
        part("sidebar", "choices", "settings.modern.filterRow", "settings.modern.filterRowColors",
            "settings.modern.chatIcons", "settings.modern.chatIconColors", "settings.modern.chatNames", "settings.modern.chatProjects", "settings.modern.chatTimes") {
            val details = ModernUi.details
            SettingsCardRow {
                SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.settings.modern.filterRow,
                    keywords = "quick filters switch agents monochrome icons row all chats") {
                    SettingsSwitch(L.settings.modern.filterRow, ModernUi.filterRow, ModernUi::showFilterRow)
                }
                SettingsRule()
                SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.settings.modern.filterRowColors,
                    hint = L.settings.modern.filterRowColorsHint,
                    keywords = "sidebar quick filters agent icons logos color monochrome grayscale black white") {
                    SettingsSwitch(L.settings.modern.filterRowColors, ModernUi.filterRowColors, ModernUi::useFilterRowColors,
                        enabled = ModernUi.filterRow,
                        hint = if (ModernUi.filterRow) null else L.settings.modern.filterRowColorsHint)
                }
                SettingsRule()
                SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.settings.modern.chatIcons,
                    keywords = "sessions history markers logos monochrome black white agent labels") {
                    SettingsSwitch(L.settings.modern.chatIcons, details.icons, { ModernUi.showDetails(details.copy(icons = it)) })
                }
                SettingsRule()
                SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.settings.modern.chatIconColors,
                    hint = L.settings.modern.chatIconColorsHint,
                    keywords = "sidebar chat list history agent logos color monochrome grayscale black white") {
                    SettingsSwitch(L.settings.modern.chatIconColors, details.colorIcons,
                        { ModernUi.showDetails(details.copy(colorIcons = it)) },
                        enabled = details.icons,
                        hint = if (details.icons) null else L.settings.modern.chatIconColorsHint)
                }
                SettingsRule()
                SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.settings.modern.chatNames,
                    keywords = "sessions history markers short names agent labels") {
                    SettingsSwitch(L.settings.modern.chatNames, details.names, { ModernUi.showDetails(details.copy(names = it)) })
                }
                SettingsRule()
                SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.settings.modern.chatProjects,
                    keywords = "sessions history folders workspace subtitle") {
                    SettingsSwitch(L.settings.modern.chatProjects, details.projects, { ModernUi.showDetails(details.copy(projects = it)) })
                }
                SettingsRule()
                SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.settings.modern.chatTimes,
                    keywords = "sessions history dates timestamps last message updated") {
                    SettingsSwitch(L.settings.modern.chatTimes, details.times, { ModernUi.showDetails(details.copy(times = it)) })
                }
            }
        }
        part("customFolders", "choices", "folders.grouping", "folders.filter", "folders.showIcons", "folders.showColors",
            "folders.showCounts", "folders.showRunning", "folders.showLabels", "folders.showDrag") {
            FolderDisplaySettings(prefs)
        }
        part("folderBackup", "actions", "folders.backup", "folders.restore") { FolderBackupSettings() }
        part("filterMenu", "choice", "settings.modern.filterIcons") {
            SettingsCardRow {
                SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.settings.modern.filterIcons, keywords = "sidebar agent filters dropdown color monochrome black white grayscale logos") {
                    // The menu and the quick filter row use independent colors.
                    Column(Modifier.selectableGroup()) {
                        SettingsGroupLabel(L.settings.modern.filterIcons)
                        listOf(false, true).forEach { mono ->
                            if (mono) SettingsRule()
                            VisualChoice(if (mono) L.settings.modern.mono else L.settings.modern.color,
                                ModernUi.monochromeFilters == mono, { ModernUi.useMonochromeFilters(mono) }) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    listOf(AgentKind.AGY, AgentKind.CLAUDE, AgentKind.CODEX).forEach {
                                        AgentLogo(it, Modifier.size(20.dp), monochrome = mono)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
