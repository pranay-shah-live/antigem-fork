package ai.antigem.ui.settings.chat

import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.preferences.EdgeExpansion
import ai.antigem.data.preferences.PillMode
import ai.antigem.data.preferences.SwitcherAppearance
import ai.antigem.i18n.L
import ai.antigem.theme.ClaudeTerracotta
import ai.antigem.theme.EtaSurface
import ai.antigem.theme.LocalChatScheme
import ai.antigem.theme.LocalUiSurfaceConfig
import ai.antigem.ui.components.ChatBackdrop
import ai.antigem.ui.components.EdgeDock
import ai.antigem.ui.components.EdgeGrip
import ai.antigem.ui.components.FLOATING_SWITCHER_ARROW_ICON
import ai.antigem.ui.components.FloatingSwitcherItemButton
import ai.antigem.ui.components.LocalChatPage
import ai.antigem.ui.components.LocalTalkBackOn
import ai.antigem.ui.components.PageOverviewPillIcon
import ai.antigem.ui.components.a11yMinTouchTarget
import ai.antigem.ui.components.capturePage
import ai.antigem.ui.components.composerPanel
import ai.antigem.ui.components.floatingSwitcherPillIcon
import ai.antigem.ui.components.navigationPillGlass
import ai.antigem.ui.components.rememberPane
import ai.antigem.ui.settings.*
import ai.antigem.ui.settings.SettingsSection.*
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.home.DirectoryLinks
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchTarget
import ai.antigem.ui.settings.search.searchableSetting
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
internal fun FloatingPillsSubScreen(
    prefs: AuthPreferences,
    floatingSwitcherOrientation: String,
    floatingSwitcherItems: List<String>,
    floatingSwitcherAutoCollapseSec: Int,
    floatingSwitcherHandleIcon: String,
    section: SettingsSection,
    open: (SettingsSection) -> Unit,
    onSetFloatingSwitcherOrientation: (String) -> Unit,
    onSetFloatingSwitcherHandleIcon: (String) -> Unit,
    onSetFloatingSwitcherItems: (List<String>) -> Unit,
    onSetFloatingSwitcherAutoCollapseSec: (Int) -> Unit,
    onResetFloatingSwitcherPosition: () -> Unit
) {
    val mode = rememberPageOverviewMode(prefs)
    val isEdgeHandle = rememberFloatingSwitcherStyle(prefs).equals("RIGHT_EDGE", ignoreCase = true)

    val netcapOn = section != PILL_POSITION && ai.antigem.data.netcap.NetcapFeature.active.homeValue()
    ai.antigem.ui.settings.search.searchDependency(section == PILL_PAGES && !netcapOn,
        "settings.dialog.customizeIconsOrder", L.settings.dialog.customizeIconsOrder) { it == "netcap.ui.switcherLabel" }
    val visible = floatingSwitcherItems.filter { it != "network" || netcapOn }
    var resetCount by remember { mutableIntStateOf(0) }
    var draft by remember(section, mode) { mutableStateOf<Float?>(null) }
    var styleDraft by remember(section, isEdgeHandle, mode) { mutableStateOf<SwitcherAppearance?>(null) }
    Column(Modifier.fillMaxSize().settingsScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(SettingsGap)) {
        when (section) {
            PILL_HANDLE -> {
                val saved = rememberSwitcherAppearance(prefs)
                val style = styleDraft ?: saved
                val symbol = pillSymbol(prefs, floatingSwitcherHandleIcon, floatingSwitcherOrientation)
                SwitcherStyleAndSizeOptions(prefs, symbol, isEdgeHandle, mode.hasPanel, style,
                    setDraft = { styleDraft = it },
                    symbol = {
                        SearchableSetting(SettingsSection.PILL_HANDLE, L.settings.dialog.collapsedIcon,
                            hint = L.settings.dialog.theIconOnTheSmallHandle, keywords = "switcher handle pill symbol") {
                            Column {
                                SettingsGroupLabel(L.settings.dialog.collapsedIcon)
                                SymbolPicker(floatingSwitcherHandleIcon, onSetFloatingSwitcherHandleIcon)
                            }
                        }
                    },
                    behavior = {
                        SearchableSetting(SettingsSection.PILL_HANDLE, L.settings.dialog.layoutOrientation,
                            keywords = "switcher vertical horizontal direction") {
                            SettingsChoice(L.settings.dialog.layoutOrientation,
                                if (floatingSwitcherOrientation.equals("VERTICAL", true)) "VERTICAL" else "HORIZONTAL",
                                listOf("VERTICAL" to L.settings.dialog.vertical, "HORIZONTAL" to L.settings.dialog.horizontal),
                                onSetFloatingSwitcherOrientation)
                        }
                        SettingsRule()
                        SearchableSetting(SettingsSection.PILL_HANDLE, L.settings.dialog.autoCollapseTimeout,
                            hint = L.settings.dialog.automaticallyCollapsesIntoASmallHandle, keywords = "timeout never") {
                            fun label(seconds: Int) = if (seconds <= 0) L.common.never
                                else L.settings.chrootSettingsScreens.ageSeconds(seconds)
                            SettingsChoice(L.settings.dialog.autoCollapseTimeout, floatingSwitcherAutoCollapseSec,
                                listOf(0, 3, 5, 10, 15).map { it to label(it) },
                                label(floatingSwitcherAutoCollapseSec), onSetFloatingSwitcherAutoCollapseSec)
                        }
                    }
                ) {
                    if (isEdgeHandle && mode.hasPanel) {
                        EdgeExample(prefs, style, visible, floatingSwitcherOrientation.equals("VERTICAL", true))
                    } else {
                        SettingsPreview {
                            PillExample(section, floatingSwitcherHandleIcon, visible, isEdgeHandle,
                                floatingSwitcherOrientation, prefs, appearance = style, mode = mode, symbol = symbol)
                            if (!mode.hasPanel) Text(L.settings.personal.panel, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (!mode.hasPanel) Box(Modifier.searchTarget(SettingsSection.PILL_HANDLE, L.settings.personal.pillAction)) {
                        DirectoryLinks(PILL_OVERVIEW to Icons.Outlined.TouchApp, open = open)
                    }
                }
                if (!mode.hasPanel) {
                    ai.antigem.ui.settings.search.searchDependency(true, "settings.personal.pillAction",
                        L.settings.personal.pillAction) {
                        it == "settings.personal.pageIcons" ||
                            it == "settings.dialog.layoutOrientation" || it == "settings.dialog.autoCollapseTimeout" ||
                            it == "settings.switcherOverviewSettings.iconSize" ||
                            (isEdgeHandle && (it == "settings.switcherOverviewSettings.expansionLayout" ||
                                it == "settings.switcherOverviewSettings.tryHandle"))
                    }
                }
            }
            PILL_OVERVIEW -> SwitcherPageOverviewOptions(prefs, mode, visible, netcapOn, draft, { draft = it }) { layout, size ->
                SettingsPreview {
                    PillExample(section, floatingSwitcherHandleIcon, visible, isEdgeHandle,
                        floatingSwitcherOrientation, prefs, mode = mode, layout = layout, overviewScale = size)
                }
            }
            PILL_POSITION -> {
                val locked by prefs.floatingSwitcherLocked.collectAsState(initial = remember(prefs) { prefs.getFloatingSwitcherLockedSync() })
                val above by prefs.floatingSwitcherKeepAboveInput.collectAsState(
                    initial = remember(prefs) { prefs.getFloatingSwitcherKeepAboveInputSync() }
                )
                key(resetCount) {
                    PositionTrial(prefs, floatingSwitcherHandleIcon, floatingSwitcherOrientation, isEdgeHandle,
                        mode.separateOverview, locked, above)
                }
                SwitcherBehaviorAndLockOptions(prefs, mode.hasPanel, above, locked)
                SettingsCardRow {
                    TextButton({
                        resetCount++
                        onResetFloatingSwitcherPosition()
                    }, Modifier.searchableSetting(SettingsSection.PILL_POSITION,
                        L.settings.dialog.resetScreenPositionToRightCenter, keywords = "switcher pill move back").fillMaxWidth()) {
                        Text(L.settings.dialog.resetScreenPositionToRightCenter)
                    }
                }
                if (!mode.separateOverview) {
                    ai.antigem.ui.settings.search.searchDependency(true, "settings.personal.pillAction",
                        L.settings.personal.pillAction) { it == "settings.personal.trialPill" }
                    Box(Modifier.searchTarget(SettingsSection.PILL_POSITION, L.settings.personal.pillAction)) {
                        DirectoryLinks(PILL_OVERVIEW to Icons.Outlined.TouchApp, open = open)
                    }
                }
            }
            PILL_PAGES -> {
                SettingsPreview {
                    PillExample(section, floatingSwitcherHandleIcon, visible, isEdgeHandle, floatingSwitcherOrientation, prefs, mode = mode)
                }
                Column(Modifier.searchableSetting(SettingsSection.PILL_PAGES, L.settings.dialog.customizeIconsOrder,
                    keywords = "switcher reorder hide pages items")) {
                    SettingsGroupLabel(L.settings.dialog.customizeIconsOrder)
                    // Network only while the Network Interceptor is on (Settings → Network Interceptor)
                    val allAvailable = ai.antigem.data.preferences.BottomNavigation.pages
                        .filter { it != "network" || netcapOn }
                    fun save(updated: List<String>) {
                        val next = updated.toMutableList()
                        // An unavailable page retains its saved slot while the rest are edited.
                        if (!netcapOn && "network" in floatingSwitcherItems) {
                            next.add(floatingSwitcherItems.indexOf("network").coerceAtMost(next.size), "network")
                        }
                        onSetFloatingSwitcherItems(next)
                    }
                    OrderGroups(visible, allAvailable, minShown = 1, save = ::save) { itemId ->
                        val itemLabel = pillPageTitle(itemId)
                        val target = when (itemId) {
                            "chat" -> Modifier.searchableSetting(SettingsSection.PILL_PAGES, L.common.chat)
                            "ide" -> Modifier.searchableSetting(SettingsSection.PILL_PAGES, L.settings.dialog.ideCodeEditor)
                            "terminal" -> Modifier.searchableSetting(SettingsSection.PILL_PAGES, L.common.terminal)
                            "browser" -> Modifier.searchableSetting(SettingsSection.PILL_PAGES, L.settings.dialog.webBrowser)
                            "notes" -> Modifier.searchableSetting(SettingsSection.PILL_PAGES, L.common.notesToDos)
                            "files" -> Modifier.searchableSetting(SettingsSection.PILL_PAGES, L.settings.dialog.filesFileExplorer)
                            "run" -> Modifier.searchableSetting(SettingsSection.PILL_PAGES, L.settings.dialog.runBuildRunCommands)
                            "private" -> Modifier.searchableSetting(SettingsSection.PILL_PAGES, L.privateSpace.settings.switcherLabel)
                            "network" -> Modifier.searchableSetting(SettingsSection.PILL_PAGES, L.netcap.ui.switcherLabel)
                            "teams" -> Modifier.searchableSetting(SettingsSection.PILL_PAGES, L.common.teams)
                            else -> Modifier
                        }
                        OrderItem(itemLabel, pillPageIcon(itemId), target)
                    }
                }
            }
            else -> Unit
        }
    }
}

internal fun pillPageTitle(itemId: String) = when (itemId) {
    "chat" -> L.common.chat
    "ide" -> L.settings.dialog.ideCodeEditor
    "terminal" -> L.common.terminal
    "browser" -> L.settings.dialog.webBrowser
    "notes" -> L.common.notesToDos
    "files" -> L.settings.dialog.filesFileExplorer
    "run" -> L.settings.dialog.runBuildRunCommands
    "private" -> L.privateSpace.settings.switcherLabel
    "network" -> L.netcap.ui.switcherLabel
    "teams" -> L.common.teams
    else -> itemId
}

internal fun pillPageIcon(itemId: String) = when (itemId) {
    "chat" -> Icons.Outlined.ChatBubbleOutline
    "ide" -> Icons.Outlined.Code
    "terminal" -> Icons.Outlined.Terminal
    "browser" -> Icons.Outlined.Language
    "notes" -> Icons.Outlined.EditNote
    "files" -> Icons.Outlined.FolderOpen
    "run" -> Icons.Outlined.PlayCircle
    "private" -> Icons.Outlined.Shield
    "network" -> Icons.Outlined.SwapVert
    "teams" -> Icons.Outlined.Groups
    else -> Icons.Outlined.ChatBubbleOutline
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SymbolPicker(id: String, change: (String) -> Unit) {
    val names = listOf(L.settings.alpha.spark, L.settings.alpha.grid, L.settings.alpha.apps,
        L.settings.alpha.dashboard, L.settings.alpha.widgets, L.settings.alpha.layers,
        L.settings.alpha.hub, L.settings.alpha.drag, L.settings.alpha.arrow)
    FlowRow(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 10.dp, vertical = 6.dp), horizontalArrangement = Arrangement.Center) {
        ai.antigem.ui.components.FloatingSwitcherHandleIcons.forEachIndexed { i, (key, icon) ->
            val selected = id == key
            Box(Modifier.size(54.dp).settingsFocusRing().selectable(selected, role = Role.RadioButton) { if (!selected) change(key) },
                contentAlignment = Alignment.Center) {
                Icon(icon, names[i], Modifier.size(24.dp), tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                if (selected) Icon(Icons.Outlined.Check, null, Modifier.size(15.dp).align(Alignment.BottomEnd), tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun savedPosition(prefs: AuthPreferences, own: Boolean): Offset {
    val initial = remember(prefs, own) {
        if (own) prefs.getOverviewPillPositionSync() else prefs.getFloatingSwitcherPositionSync()
    }
    val x by (if (own) prefs.overviewPillPosX else prefs.floatingSwitcherPosX).collectAsState(initial.first)
    val y by (if (own) prefs.overviewPillPosY else prefs.floatingSwitcherPosY).collectAsState(initial.second)
    return Offset(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
}

@Composable
private fun pillSymbol(prefs: AuthPreferences, handle: String, orientation: String): ImageVector {
    val pos = if (handle == FLOATING_SWITCHER_ARROW_ICON) savedPosition(prefs, false) else Offset.Zero
    return floatingSwitcherPillIcon(handle, orientation.equals("VERTICAL", true), pos.x > .5f, pos.y > .5f)
}

/** A compact mapping from a real handle to the layout it opens. Put long labels
 * above the diagram so translations never squeeze the icon strip out of view. */
@Composable
internal fun PillExample(
    section: SettingsSection, handle: String, pages: List<String>, edge: Boolean,
    orientation: String, prefs: AuthPreferences,
    appearance: SwitcherAppearance = rememberSwitcherAppearance(prefs),
    mode: PillMode = rememberPageOverviewMode(prefs),
    layout: String? = null, overviewScale: Float? = null,
    symbol: ImageVector? = null
) {
    val vertical = orientation.equals("VERTICAL", true)
    val handleEditor = section == PILL_HANDLE
    val pagesEditor = section == PILL_PAGES
    val locked = !pagesEditor && prefs.floatingSwitcherLocked.collectAsState(
        initial = remember(prefs) { prefs.getFloatingSwitcherLockedSync() }
    ).value
    if (pagesEditor && mode.separateOverview) {
        Text(L.settings.personal.bothPages, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    @Composable fun mapping(overview: Boolean, second: Boolean = false) {
        val selectedLayout = if (!overview) null else layout ?: prefs.pageOverviewLayout.collectAsState(
            initial = remember(prefs) { prefs.getPageOverviewLayoutSync() }
        ).value
        val source = when {
            second -> L.settings.personal.overviewPill
            edge -> appearance.design.label()
            else -> L.settings.switcherOverviewSettings.pillStyleFloating
        }
        val target = if (overview) L.settings.dialog.pillGroupOverview else L.settings.personal.pageIcons
        val detail = when (selectedLayout) {
            null -> if (vertical) L.settings.dialog.vertical else L.settings.dialog.horizontal
            "FIT" -> L.settings.switcherOverviewSettings.fitScreen
            "LIST" -> L.common.list
            else -> L.settings.switcherOverviewSettings.largeCards
        }
        val caption = listOfNotNull(source.takeUnless { pagesEditor }, target, detail).joinToString(" · ")
        val description = listOfNotNull(
            caption, L.settings.personal.positionLocked.takeIf { locked },
            when {
                second -> null
                pages.isEmpty() -> L.settings.dialog.none
                pagesEditor -> pages.joinToString { pillPageTitle(it) }
                else -> null
            }
        ).joinToString(" · ")
        Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description },
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(caption, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            @Composable fun destination() {
                when {
                    pages.isEmpty() -> Text(L.settings.dialog.none, style = MaterialTheme.typography.bodySmall)
                    selectedLayout != null -> OverviewThumbnail(selectedLayout, pages)
                    else -> IconStripExample(pages, vertical, appearance.iconScale)
                }
            }
            if (pagesEditor) {
                destination()
            } else {
                val edgeHandle = edge && !second
                val size = if (second) overviewScale ?: prefs.overviewPillScale.collectAsState(
                    initial = remember(prefs) { prefs.getOverviewPillScaleSync() }
                ).value else appearance.pillScale
                val icon = if (second) PageOverviewPillIcon else symbol ?: pillSymbol(prefs, handle, orientation)
                @Composable fun origin(modifier: Modifier) {
                    Box(modifier.height(if (handleEditor && edgeHandle) 128.dp else 76.dp)
                        .clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface),
                        contentAlignment = if (edgeHandle) AbsoluteAlignment.CenterRight else Alignment.Center) {
                        Handle(icon, edgeHandle, size,
                            if (handleEditor) appearance else appearance.copy(edgeScale = appearance.edgeScale * .55f),
                            locked = locked)
                    }
                }
                // At maximum scale the pill needs 62 dp. Keep its shape and give the
                // destination its own line if a shared row would clip either sample.
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val ink = MaterialTheme.colorScheme.onSurfaceVariant
                    if (maxWidth < 172.dp) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            origin(Modifier.fillMaxWidth())
                            Icon(Icons.Outlined.ArrowDownward, null, Modifier.size(16.dp), tint = ink)
                            destination()
                        }
                    } else {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            origin(Modifier.width(68.dp))
                            Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(16.dp), tint = ink)
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { destination() }
                        }
                    }
                }
            }
        }
    }
    mapping(overview = !mode.hasPanel)
    // The order editor has one shared list. One example and the scope note suffice there.
    if (mode.separateOverview && !handleEditor && !pagesEditor) {
        SettingsRule(0.dp)
        mapping(overview = true, second = true)
    }
}

@Composable
private fun Handle(
    symbol: ImageVector, edge: Boolean, scale: Float, appearance: SwitcherAppearance,
    modifier: Modifier = Modifier, locked: Boolean = false, backdrop: ChatBackdrop? = null
) {
    if (edge) {
        EdgeGrip(appearance, modifier.alpha(appearance.idleOpacity), locked = locked, backdrop = backdrop)
        return
    }
    Box(modifier.size(44.dp * scale).navigationPillGlass(CircleShape, backdrop),
        contentAlignment = Alignment.Center) {
        Icon(symbol, null, Modifier.size(22.dp * scale), tint = MaterialTheme.colorScheme.onSurface)
        if (locked) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp * scale)
            .size(12.dp * scale).background(ClaudeTerracotta, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Lock, null, Modifier.size(8.dp * scale), tint = Color.White)
        }
    }
}

@Composable
internal fun BoxScope.SavedHandle(
    handle: String, edge: Boolean, prefs: AuthPreferences, orientation: String, backdrop: ChatBackdrop? = null
) {
    val pos = savedPosition(prefs, false)
    val appearance = rememberSwitcherAppearance(prefs)
    val locked by prefs.floatingSwitcherLocked.collectAsState(initial = remember(prefs) { prefs.getFloatingSwitcherLockedSync() })
    val symbol = floatingSwitcherPillIcon(handle, orientation.equals("VERTICAL", true), pos.x > .5f, pos.y > .5f)
    val separate = rememberPageOverviewMode(prefs).separateOverview
    // Keep both icons visible at the default 35% and 50% anchors in a short diagram.
    val zoom = if (separate) .4f else .65f
    Handle(symbol, edge, zoom * appearance.pillScale, appearance.copy(edgeScale = zoom * appearance.edgeScale),
        Modifier.align(AbsoluteAlignment.TopLeft).layoutSpot(if (edge) 1f else pos.x, pos.y), locked, backdrop)
    if (separate) {
        val other = savedPosition(prefs, true)
        val size by prefs.overviewPillScale.collectAsState(initial = remember(prefs) { prefs.getOverviewPillScaleSync() })
        Handle(PageOverviewPillIcon, false, zoom * size, appearance,
            Modifier.align(AbsoluteAlignment.TopLeft).layoutSpot(other.x, other.y), locked, backdrop)
    }
}

private fun Modifier.layoutSpot(x: Float, y: Float) = this.layout { measurable, constraints ->
    val child = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(constraints.maxWidth, constraints.maxHeight) {
        child.place(((constraints.maxWidth - child.width) * x.coerceIn(0f,1f)).roundToInt(),
            ((constraints.maxHeight - child.height) * y.coerceIn(0f,1f)).roundToInt())
    }
}

@Composable
private fun PositionTrial(
    prefs: AuthPreferences, handle: String, orientation: String, edgeStyle: Boolean, separate: Boolean,
    locked: Boolean, above: Boolean
) {
    val appearance = rememberSwitcherAppearance(prefs)
    var own by remember(separate) { mutableStateOf(false) }
    val edge = edgeStyle && !own
    val main = savedPosition(prefs, false)
    val other = if (separate) savedPosition(prefs, true) else Offset.Zero
    var mainTrial by remember(main, edgeStyle, locked) { mutableStateOf(if (edgeStyle) Offset(1f, main.y) else main) }
    var otherTrial by remember(other, locked) { mutableStateOf(other) }
    val pos = if (own) otherTrial else mainTrial
    val pillScale = if (own) prefs.overviewPillScale.collectAsState(
        initial = remember(prefs) { prefs.getOverviewPillScaleSync() }
    ).value else appearance.pillScale
    val symbol = if (own) PageOverviewPillIcon else floatingSwitcherPillIcon(handle,
        orientation.equals("VERTICAL", true), pos.x > .5f, pos.y > .5f)
    val x = (pos.x * 100).roundToInt()
    val y = (pos.y * 100).roundToInt()
    val position = if (edge) L.settings.personal.edgePositionValue(y) else L.settings.personal.pillPositionValue(x, y)
    fun move(dx: Float, dy: Float) {
        if (locked) return
        // Read the latest coordinates on every event in a continuous drag.
        val current = if (own) otherTrial else mainTrial
        val next = Offset(if (edge) 1f else (current.x + dx).coerceIn(0f, 1f), (current.y + dy).coerceIn(0f, 1f))
        if (own) otherTrial = next else mainTrial = next
    }
    SettingsCardRow {
        SettingsGroupLabel(L.settings.alpha.trial)
        if (separate) {
            SearchableSetting(SettingsSection.PILL_POSITION, L.settings.personal.trialPill,
                keywords = "preview move main overview second position") {
                SettingsChoice(L.settings.personal.trialPill, own,
                    listOf(false to L.settings.personal.mainPill, true to L.settings.personal.overviewPill)) { own = it }
            }
        }
        Text(when {
            locked -> L.settings.personal.positionLocked
            separate -> L.settings.personal.positionBoth
            else -> L.settings.personal.positionFree
        }, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        val pill = if (own) L.settings.personal.overviewPill else L.settings.personal.mainPill
        NavigationTrial(Modifier.padding(horizontal = 16.dp).height(144.dp)
            .clearAndSetSemantics { contentDescription = pill; stateDescription = position }) { page ->
            // The composer is 18 dp tall with an 8 dp bottom inset. The switcher leaves an 8 dp gap.
            BoxWithConstraints(Modifier.fillMaxSize().padding(bottom = if (above) 34.dp else 0.dp)) {
                val w = constraints.maxWidth
                val h = constraints.maxHeight
                val drag = if (locked) Modifier else Modifier.pointerInput(w, h, edge, own, main, other) {
                    detectDragGestures { change, delta ->
                        change.consume()
                        move(delta.x / (w - size.width).coerceAtLeast(1), delta.y / (h - size.height).coerceAtLeast(1))
                    }
                }
                // At 200% the longest edge grip used to fill the whole trial. Match the layout
                // diagram's zoom while retaining a full-sized grab target for a small symbol.
                Box(Modifier.layoutSpot(pos.x, pos.y).then(drag).sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                    contentAlignment = if (edge) AbsoluteAlignment.CenterRight else Alignment.Center) {
                    Handle(symbol, edge, pillScale * .65f, appearance.copy(edgeScale = appearance.edgeScale * .65f),
                        locked = locked, backdrop = page)
                }
            }
        }
        // Horizontal controls describe physical left and right, independent of text direction.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            SettingsActions(Modifier.fillMaxWidth(), Arrangement.Center) {
                @Composable fun arrow(icon: ImageVector, label: String, dx: Float, dy: Float) {
                    IconButton({ move(dx, dy) }, enabled = !locked,
                        modifier = Modifier.settingsFocusRing().semantics { stateDescription = position }) {
                        Icon(icon, label)
                    }
                }
                if (!edge) arrow(Icons.Outlined.ArrowBack, L.settings.alpha.left, -.1f, 0f)
                arrow(Icons.Outlined.ArrowUpward, L.settings.dialog.moveUp, 0f, -.1f)
                arrow(Icons.Outlined.ArrowDownward, L.settings.dialog.moveDown, 0f, .1f)
                if (!edge) arrow(Icons.Outlined.ArrowForward, L.settings.alpha.right, .1f, 0f)
            }
        }
    }
}

/** Keep glass local to the synthetic background and release its layer when the trial leaves view. */
@Composable
internal fun NavigationTrial(
    modifier: Modifier,
    background: @Composable BoxScope.() -> Unit = { PillBackdrop() },
    content: @Composable BoxScope.(ChatBackdrop?) -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    EtaSurface(LocalChatScheme.current) {
        val surface = MaterialTheme.colorScheme.surface
        val page = if (visible && LocalSettingsReady.current && LocalUiSurfaceConfig.current.live) rememberPane(surface) else null
        Box(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }) {
            Box(Modifier.matchParentSize().capturePage(page).background(surface), content = background)
            content(page)
        }
    }
}

/** A synthetic conversation gives the grip a screen edge and an input baseline. */
@Composable
private fun BoxScope.PillBackdrop() {
    Column(Modifier.matchParentSize()) {
        ChatSilhouettes(Modifier.fillMaxWidth().weight(1f))
        CompositionLocalProvider(LocalChatPage provides null) {
            Spacer(Modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(bottom = 8.dp).height(18.dp)
                .composerPanel(voice = false, cancelling = false))
        }
    }
}

@Composable
private fun EdgeExample(prefs: AuthPreferences, appearance: SwitcherAppearance, pages: List<String>, vertical: Boolean) {
    val locked by prefs.floatingSwitcherLocked.collectAsState(initial = remember(prefs) { prefs.getFloatingSwitcherLockedSync() })
    var open by remember(appearance.design, appearance.edgeScale, appearance.idleOpacity) { mutableStateOf(false) }
    val panel = Triple(appearance.expansion, vertical, appearance.iconScale)
    var previousPanel by remember { mutableStateOf(panel) }
    LaunchedEffect(panel) {
        if (previousPanel != panel) open = true
        previousPanel = panel
    }
    var selectedPage by remember(pages) { mutableStateOf(pages.firstOrNull()) }
    val talkBack = LocalTalkBackOn.current
    val detail = if (open) appearance.expansion.label() + " · " +
        (if (vertical) L.settings.dialog.vertical else L.settings.dialog.horizontal)
        else appearance.design.label() + " · " + L.settings.shell.percent((appearance.idleOpacity * 100).roundToInt())
    SettingsPreview(actions = {
        TextButton(onClick = { open = !open }, modifier = Modifier.searchableSetting(SettingsSection.PILL_HANDLE,
            L.settings.switcherOverviewSettings.tryHandle, keywords = "sidepill preview expand collapse")
            .settingsFocusRing().semantics { stateDescription = detail }) {
            Text(if (open) L.settings.alpha.collapse else L.settings.switcherOverviewSettings.tryHandle)
        }
    }) {
        NavigationTrial(Modifier.height(152.dp)) { page ->
            if (!open) {
                // The full-size Try handle button owns the accessible action.
                val tap = if (talkBack) Modifier else Modifier.focusProperties { canFocus = false }.clickable { open = true }
                EdgeGrip(appearance, Modifier.align(AbsoluteAlignment.CenterRight).clearAndSetSemantics {}
                    .then(tap).alpha(appearance.idleOpacity), locked = locked, talkBack = talkBack, backdrop = page)
                return@NavigationTrial
            }
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = AbsoluteAlignment.CenterRight) {
                val endButton = appearance.expansion == EdgeExpansion.DETACHED || appearance.expansion == EdgeExpansion.INLINE
                val scale = appearance.iconScale
                val side = when (appearance.expansion) {
                    EdgeExpansion.ANCHORED -> maxOf(if (talkBack) 48f else 32f, 24f * appearance.edgeScale + 8f)
                    EdgeExpansion.UNIFIED -> maxOf(if (talkBack) 48f else 0f, 24f * scale)
                    EdgeExpansion.DETACHED -> 14f
                    EdgeExpansion.INLINE -> 0f
                }
                // Match the track's 4 dp gaps and 6 dp end padding. A smaller picture
                // should display fewer items, never shrink TalkBack's 48 dp targets.
                val item = maxOf(36f * scale, if (talkBack) 48f else 0f)
                val step = item + 4f * scale
                val reserved = 8f * scale + if (endButton) step else 0f
                val available = if (vertical) maxHeight.value else maxWidth.value - side
                val capacity = ((available - reserved) / step).toInt().coerceAtLeast(0)
                if (capacity == 0 || (vertical && maxWidth.value < side + item + 8f * scale)) {
                    // In a very narrow floating window use the noninteractive excerpt.
                    // Collapse remains available in the heading.
                    val description = pages.joinToString { pillPageTitle(it) }.ifEmpty { L.settings.dialog.none }
                    Box(Modifier.clearAndSetSemantics { contentDescription = description }) {
                        IconStripExample(pages, vertical, scale)
                    }
                    return@BoxWithConstraints
                }
                val count = if (pages.size > capacity) (capacity - 1).coerceAtLeast(1) else pages.size
                val overflow = pages.size - count
                EdgeDock(appearance, vertical, locked = locked, talkBack = talkBack, backdrop = page,
                    onClose = if (talkBack) null else ({ open = false })) {
                    pages.take(count).forEach { id ->
                        FloatingSwitcherItemButton(
                            icon = pillPageIcon(id), contentDescription = pillPageTitle(id),
                            isSelected = id == selectedPage, onClick = { selectedPage = id },
                            modifier = Modifier.a11yMinTouchTarget(talkBack, (48f / scale).dp)
                        )
                    }
                    if (overflow > 0 && capacity > 1) {
                        Box(Modifier.size((item / scale).dp), contentAlignment = Alignment.Center) {
                            Text(L.settings.personal.morePages(overflow), fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
                if (overflow > 0 && capacity <= 1) {
                    Text(L.settings.personal.morePages(overflow),
                        Modifier.align(AbsoluteAlignment.TopLeft).padding(8.dp), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
