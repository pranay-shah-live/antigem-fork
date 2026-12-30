package ai.antigem.ui.settings.chat

import ai.antigem.data.netcap.NetcapFeature
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.preferences.BottomNavigation
import ai.antigem.domain.model.AgentKind
import ai.antigem.i18n.L
import ai.antigem.theme.*
import ai.antigem.ui.agents.AgentStatusDot
import ai.antigem.ui.chat.ChatHeaderFrame
import ai.antigem.ui.chat.HeaderLayout
import ai.antigem.ui.chat.chatDrawingInsets
import ai.antigem.ui.chat.eligibleHeaderItems
import ai.antigem.ui.chat.headerLayout
import ai.antigem.ui.components.*
import ai.antigem.ui.drawer.*
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.components.SettingsPreview
import ai.antigem.ui.settings.homeValue
import ai.antigem.ui.settings.rememberFloatingSwitcherStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults

private data class HeaderSpec(val width: Dp, val layout: HeaderLayout) {
    val shown get() = layout.visible.joinToString { shortcutLabel(it) }
    val more get() = layout.hidden.takeIf { it.isNotEmpty() }?.joinToString { shortcutLabel(it) }
    val description get() = listOfNotNull(shown, more?.let { L.settings.shell.address(L.settings.alpha.overflow, it) })
        .joinToString(". ")
}

@Composable
private fun headerSpec(items: List<String>, floating: Boolean, telemetry: Boolean): HeaderSpec {
    val density = LocalDensity.current
    val insets = chatDrawingInsets()
    val direction = LocalLayoutDirection.current
    val pixels = LocalWindowInfo.current.containerSize.width - insets.getLeft(density, direction) - insets.getRight(density, direction)
    val width = (with(density) { pixels.toDp() } - GlassTopAppBarDefaults.HorizontalPadding * 2).coerceAtLeast(1.dp)
    val center = with(density) { 112.sp.toDp().coerceAtLeast(112.dp) }
    val shortcuts = eligibleHeaderItems(items, notes = !floating, files = !floating, floating = floating)
    return HeaderSpec(width, headerLayout(shortcuts, floating, telemetry, width, center, LocalTalkBackOn.current))
}

@Composable
internal fun HeaderSample(items: List<String>, floating: Boolean, telemetry: Boolean) {
    val header = headerSpec(items, floating, telemetry)
    SettingsPreview(header.description) {
        EtaSurface(LocalChatScheme.current) { HeaderStrip(header) }
        header.more?.let { hidden ->
            Text(L.settings.alpha.overflow + " · " + hidden, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Resolve shortcuts in the real window, then shrink all three slots together, including the type. */
@Composable
private fun HeaderStrip(header: HeaderSpec) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
        .background(colors.surface).padding(horizontal = 8.dp)) {
        val scale = (maxWidth / header.width).coerceIn(.65f, 1f)
        CompositionLocalProvider(LocalDensity provides Density(density.density * scale, density.fontScale)) {
            ChatHeaderFrame(
                start = { HeaderGlyph(null) },
                end = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        header.layout.visible.forEach { HeaderGlyph(it) }
                    }
                },
                center = {
                    Column(Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(L.settings.personal.sampleTitle, Modifier.fillMaxWidth(), style = ChatType.title,
                            textAlign = TextAlign.Center, color = colors.onSurface,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(Modifier.padding(top = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.width(11.dp), contentAlignment = Alignment.Center) {
                                AgentStatusDot(listOf(AppColors.success), size = 8.dp)
                            }
                            Spacer(Modifier.width(4.dp))
                            Text(L.settings.eta.sampleProject, Modifier.weight(1f, fill = false).widthIn(max = 168.dp),
                                style = ChatType.project, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = colors.onSurface.copy(alpha = if (colors.surface.luminance() < .5f) .56f else .52f))
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun HeaderGlyph(item: String?) {
    Box(Modifier.size(ChatActionSlot), contentAlignment = Alignment.Center) {
        Box(Modifier.size(ChatActionCircle).solidChatCircle(), contentAlignment = Alignment.Center) {
            Icon(if (item == null) Icons.Default.Menu else headerShortcutIcon(item), null,
                Modifier.size(if (item == "newchat") NewChatIconSize else ChatActionIcon),
                tint = MaterialTheme.colorScheme.onSurface)
        }
    }
}

private fun sidebarDescription(): String {
    val details = ModernUi.details
    val labels = buildList {
        if (ModernUi.filterRow) add(L.settings.modern.filterRow + ", " +
            if (ModernUi.filterRowColors) L.settings.modern.color else L.settings.modern.mono)
        if (details.icons) add(L.settings.modern.chatIcons + ", " +
            if (details.colorIcons) L.settings.modern.color else L.settings.modern.mono)
        if (details.names) add(L.settings.modern.chatNames)
        if (details.projects) add(L.settings.modern.chatProjects)
        if (details.times) add(L.settings.modern.chatTimes)
    }
    return labels.joinToString(". ").ifEmpty { L.settings.modern.hidden }
}

@Composable
internal fun SidebarSample() {
    val folderStyle by ai.antigem.data.folders.FolderPreferences.get(
        androidx.compose.ui.platform.LocalContext.current).style.collectAsState()
    SettingsPreview(sidebarDescription()) {
        EtaSurface(LocalChatScheme.current) {
            BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 8.dp, vertical = 4.dp)) {
                val room = maxWidth
                val headingsFit = room >= with(LocalDensity.current) { 208.sp.toDp() }
                val arrowFits = room >= 108.dp + with(LocalDensity.current) { 112.sp.toDp() }
                Column {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        FilterHeading(L.drawer.chatHistoryDrawer.allChats, true, Modifier.weight(1f))
                        if (headingsFit) FilterHeading(L.common.allProjects, false, Modifier.weight(1f))
                        if (folderStyle.filter) Icon(Icons.Outlined.FolderOpen, L.folders.filter,
                            Modifier.padding(horizontal = 8.dp).size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (ModernUi.filterRow) {
                        val sources = listOf(HistorySource.All, HistorySource.Agent(AgentKind.AGY),
                            HistorySource.Agent(AgentKind.CLAUDE), HistorySource.Agent(AgentKind.OPENCODE),
                            HistorySource.Agent(AgentKind.CODEX))
                        HistoryFilterIcons(sources.take((room / 48.dp).toInt().coerceAtLeast(2)), HistorySource.All)
                    }
                    HistorySection(L.drawer.chatHistoryDrawer.today, first = true)
                    HistorySampleRow(L.settings.personal.sampleTitle, minutes = 2, selected = true, project = L.settings.eta.sampleProject)
                    Spacer(Modifier.height(2.dp))
                    HistorySampleRow(L.settings.personal.sampleOther, minutes = 12, team = L.teams.drawer.teamLabel, showArrow = arrowFits)
                }
            }
        }
    }
}

/** Only a filter heading and synthetic titles. The real drawer owns selection, status and actions. */
@Composable
internal fun HistoryExcerpt(title: String, content: @Composable ColumnScope.() -> Unit) {
    EtaSurface(LocalChatScheme.current) {
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)) {
            FilterHeading(title, true, Modifier.fillMaxWidth())
            content()
        }
    }
}

@Composable
internal fun HistorySampleRow(
    title: String, minutes: Int, selected: Boolean = false, agent: AgentKind = AgentKind.CLAUDE,
    project: String? = null, team: String? = null, jarvis: Boolean = false, showArrow: Boolean = false
) {
    val details = ModernUi.details
    val time = formatRelativeTime(1L, 1L + minutes * 60_000L)
    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp)
        .then(if (selected) Modifier.background(selectedSessionColor(), RoundedCornerShape(14.dp)) else Modifier)
        .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        SessionTitle(title, selected, details.subtitle(project, time))
        SessionMarker(details, agent = agent, team = team, jarvis = jarvis)
        if (showArrow) Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
internal fun PillLayoutKey(prefs: AuthPreferences, handle: String, pages: List<String>, orientation: String) {
    val edge = rememberFloatingSwitcherStyle(prefs) == "RIGHT_EDGE"
    val network = NetcapFeature.active.homeValue()
    SettingsPreview {
        PillExample(SettingsSection.FLOATING_PILLS, handle, pages.filter { it != "network" || network }, edge, orientation, prefs)
    }
}

/** A short overview below the directory, without the header legend or any real chat identities. */
@Composable
internal fun ChatLayoutKey(
    prefs: AuthPreferences, items: List<String>, floating: Boolean, telemetry: Boolean,
    handle: String, orientation: String
) {
    val header = headerSpec(items, floating, telemetry)
    val navigation = if (floating) null else prefs.bottomNavigation.collectAsState(
        initial = remember(prefs) { prefs.bottomNavigationSync() }
    ).value
    val config = ai.antigem.data.preferences.JumpButtonSetting.config.homeValue()
    val description = listOfNotNull(header.shown, sidebarDescription(), jumpDescription(config),
        L.settings.bottomNav.pills.takeIf { navigation?.showPills == true },
        L.settings.bottomNav.bar.takeIf { navigation?.enabled == true }).joinToString(". ")
    SettingsPreview(description, label = L.settings.alpha.layout) {
        EtaSurface(LocalChatScheme.current) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface)) {
                HeaderStrip(header)
                HistorySampleRow(L.settings.personal.sampleTitle, minutes = 2, selected = true, project = L.settings.eta.sampleProject)
                // This directory only needs a location key. Keep the full-sized trial on Jump to bottom.
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density * .8f, density.fontScale)) {
                    JumpDiagram(config, 1f) {
                        if (navigation?.showPills == true) {
                            SavedHandle(handle, rememberFloatingSwitcherStyle(prefs) == "RIGHT_EDGE", prefs, orientation)
                        }
                    }
                }
                if (navigation?.enabled == true) NavigationStrip(navigation)
            }
        }
    }
}

@Composable
private fun NavigationStrip(navigation: BottomNavigation) {
    val pins = navigation.visiblePins(NetcapFeature.active.homeValue())
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
        val room = maxWidth - 12.dp
        val moreWidth = with(LocalDensity.current) { 28.sp.toDp().coerceAtLeast(32.dp) }
        val visible = if (32.dp * pins.size <= room) pins
            else pins.take(((room - moreWidth) / 32.dp).toInt().coerceAtLeast(0))
        Row(Modifier.background(colors.surfaceContainer, CircleShape).padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            visible.forEach { id ->
                val icon = navigation.chats[id]?.let { chatPinIcon(it.icon) } ?: pillPageIcon(id)
                Icon(icon, null, Modifier.size(32.dp).padding(6.dp),
                    tint = if (id == "chat") colors.primary else colors.onSurfaceVariant)
            }
            if (pins.size > visible.size) Text(L.settings.personal.morePages(pins.size - visible.size),
                style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
    }
}
