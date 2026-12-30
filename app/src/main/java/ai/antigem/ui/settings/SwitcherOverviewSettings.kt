package ai.antigem.ui.settings

import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.preferences.BottomNavigation
import ai.antigem.data.preferences.EdgeExpansion
import ai.antigem.data.preferences.EdgeHandleDesign
import ai.antigem.data.preferences.PillMode
import ai.antigem.data.preferences.SwitcherAppearance
import ai.antigem.i18n.L
import ai.antigem.ui.components.EdgeGrip
import ai.antigem.ui.components.knownOverviewLayout
import ai.antigem.ui.components.navigationPillGlass
import ai.antigem.ui.settings.chat.OverviewThumbnail
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private const val MIN_PILL_SCALE = 0.6f
private const val MAX_PILL_SCALE = 1.4f
private const val MIN_EDGE_HANDLE_SCALE = 0.7f
private const val MAX_EDGE_HANDLE_SCALE = 2.0f
private const val MIN_LOCK_HOLD_MS = 500
private const val MAX_LOCK_HOLD_MS = 3000

/** The page overview's mode as state: "SWITCHER" (the switcher pill opens it), "OWN_PILL" (a second pill) or "OFF". */
@Composable
internal fun rememberPageOverviewMode(prefs: AuthPreferences): PillMode {
    val mode by prefs.pageOverviewMode.collectAsState(initial = remember(prefs) { prefs.getPageOverviewModeSync() })
    return PillMode.from(mode)
}

/** The collapsed switcher handle style as state: "PILL" (default) or "RIGHT_EDGE" (slim right-edge tab). */
@Composable
internal fun rememberFloatingSwitcherStyle(prefs: AuthPreferences): String {
    val style by prefs.floatingSwitcherStyle.collectAsState(initial = remember(prefs) { prefs.getFloatingSwitcherStyleSync() })
    return style
}

internal fun EdgeHandleDesign.label() = when (this) {
    EdgeHandleDesign.CAPSULE -> L.settings.switcherOverviewSettings.capsule
    EdgeHandleDesign.COMPACT_PILL -> L.settings.switcherOverviewSettings.compactPill
    EdgeHandleDesign.SLIM_NOTCH -> L.settings.switcherOverviewSettings.slimNotch
    EdgeHandleDesign.HALF_MOON -> L.settings.switcherOverviewSettings.halfMoon
    EdgeHandleDesign.DUAL_LINE -> L.settings.switcherOverviewSettings.dualLine
    EdgeHandleDesign.EDGE_BAR -> L.settings.switcherOverviewSettings.edgeBar
}

internal fun EdgeExpansion.label() = when (this) {
    EdgeExpansion.ANCHORED -> L.settings.switcherOverviewSettings.anchored
    EdgeExpansion.INLINE -> L.settings.switcherOverviewSettings.inlineEdge
    EdgeExpansion.DETACHED -> L.settings.switcherOverviewSettings.detached
    EdgeExpansion.UNIFIED -> L.settings.switcherOverviewSettings.unified
}

@Composable
internal fun rememberSwitcherAppearance(prefs: AuthPreferences): SwitcherAppearance {
    return prefs.switcherAppearance.collectAsState(initial = remember(prefs) { prefs.getSwitcherAppearanceSync() }).value
}

@Composable
internal fun SwitcherStyleAndSizeOptions(
    prefs: AuthPreferences, handleIcon: ImageVector, isRightEdge: Boolean, panel: Boolean,
    appearance: SwitcherAppearance, setDraft: (SwitcherAppearance?) -> Unit,
    symbol: @Composable () -> Unit,
    behavior: @Composable () -> Unit,
    preview: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    ai.antigem.ui.settings.search.searchDependency(true, "settings.switcherOverviewSettings.pillStyle",
        L.settings.switcherOverviewSettings.pillStyle) {
        (isRightEdge && it == "settings.dialog.collapsedIcon") ||
            (isRightEdge && it == "settings.switcherOverviewSettings.switcherPillSize") ||
            (!isRightEdge && (it == "settings.switcherOverviewSettings.edgeHandleSize" ||
                it == "settings.switcherOverviewSettings.edgeDesign" ||
                it == "settings.switcherOverviewSettings.idleOpacity" ||
                it == "settings.switcherOverviewSettings.tryHandle" ||
                it == "settings.switcherOverviewSettings.expansionLayout"))
    }

    SettingsCardRow {
        SearchableSetting(SettingsSection.PILL_HANDLE, L.settings.switcherOverviewSettings.pillStyle,
            keywords = "edge handle right tab floating pill") {
            Column(Modifier.selectableGroup()) {
                SettingsGroupLabel(L.settings.switcherOverviewSettings.pillStyle)
                listOf("PILL" to L.settings.switcherOverviewSettings.pillStyleFloating,
                    "RIGHT_EDGE" to L.settings.switcherOverviewSettings.pillStyleRightEdge).forEach { (id, title) ->
                    val edge = id == "RIGHT_EDGE"
                    if (edge) SettingsRule()
                    VisualChoice(title, edge == isRightEdge, {
                        if (edge != isRightEdge) scope.launch { prefs.saveFloatingSwitcherStyle(id) }
                    }) {
                        Box(Modifier.fillMaxWidth().height(54.dp).background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))) {
                            if (edge) EdgeGrip(appearance.copy(edgeScale = .7f),
                                Modifier.align(androidx.compose.ui.AbsoluteAlignment.CenterRight))
                            else Box(Modifier.align(Alignment.Center).size(38.dp)
                                .navigationPillGlass(CircleShape, null),
                                contentAlignment = Alignment.Center) {
                                Icon(handleIcon, null, Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
        }
    }
    preview()
    SettingsCardRow {
        if (isRightEdge) {
            SearchableSetting(SettingsSection.PILL_HANDLE, L.settings.switcherOverviewSettings.edgeDesign,
                keywords = "sidepill skin capsule compact pill slim notch half moon dual line android edge bar") {
                SettingsChoice(L.settings.switcherOverviewSettings.edgeDesign, appearance.design,
                    EdgeHandleDesign.entries.map { it to it.label() }) { scope.launch { prefs.saveEdgeDesign(it) } }
            }
            SettingsRule()
            SearchableSetting(SettingsSection.PILL_HANDLE, L.settings.switcherOverviewSettings.idleOpacity,
                keywords = "sidepill closed transparency fade edge handle") {
                PercentSetting(L.settings.switcherOverviewSettings.idleOpacity, appearance.idleOpacity, .1f..1f, 89,
                    { setDraft(appearance.copy(idleOpacity = it)) }) {
                    scope.launch { prefs.saveEdgeIdleOpacity(it); setDraft(null) }
                }
            }
            SettingsRule()
            SearchableSetting(SettingsSection.PILL_HANDLE, L.settings.switcherOverviewSettings.edgeHandleSize,
                hint = L.settings.switcherOverviewSettings.edgeHandleSizeHint, keywords = "scale right tab") {
                ScaleSetting(L.settings.switcherOverviewSettings.edgeHandleSize, appearance.edgeScale, true,
                    { setDraft(appearance.copy(edgeScale = it)) }) {
                    scope.launch { prefs.saveFloatingSwitcherEdgeHandleScale(it); setDraft(null) }
                }
            }
        } else {
            symbol()
            SettingsRule()
            SearchableSetting(SettingsSection.PILL_HANDLE, L.settings.switcherOverviewSettings.switcherPillSize,
                keywords = "scale bigger smaller floating") {
                ScaleSetting(L.settings.switcherOverviewSettings.switcherPillSize, appearance.pillScale, false,
                    { setDraft(appearance.copy(pillScale = it)) }) {
                    scope.launch { prefs.saveFloatingSwitcherScale(it); setDraft(null) }
                }
            }
        }
    }
    if (panel) {
        SettingsCardRow {
            SearchableSetting(SettingsSection.PILL_HANDLE, L.settings.personal.pageIcons, keywords = "expanded panel strip") {
                SettingsGroupLabel(L.settings.personal.pageIcons)
            }
            if (isRightEdge) {
                SearchableSetting(SettingsSection.PILL_HANDLE, L.settings.switcherOverviewSettings.expansionLayout,
                    keywords = "sidepill open inline anchored dock detached floating unified strip closer") {
                    SettingsChoice(L.settings.switcherOverviewSettings.expansionLayout, appearance.expansion,
                        EdgeExpansion.entries.map { it to it.label() }) { scope.launch { prefs.saveEdgeExpansion(it) } }
                }
                SettingsRule()
            }
            SearchableSetting(SettingsSection.PILL_HANDLE, L.settings.switcherOverviewSettings.iconSize,
                keywords = "switcher sidebar page icons panel scale size") {
                ScaleSetting(L.settings.switcherOverviewSettings.iconSize, appearance.iconScale, false,
                    { setDraft(appearance.copy(iconScale = it)) }) {
                    scope.launch { prefs.saveSwitcherIconScale(it); setDraft(null) }
                }
            }
            SettingsRule()
            behavior()
        }
    }
}

@Composable
private fun ScaleSetting(title: String, scale: Float, edge: Boolean, change: (Float) -> Unit, save: (Float) -> Unit) {
    PercentSetting(title, scale, if (edge) MIN_EDGE_HANDLE_SCALE..MAX_EDGE_HANDLE_SCALE else MIN_PILL_SCALE..MAX_PILL_SCALE,
        if (edge) 25 else 15, change, save)
}

@Composable
private fun PercentSetting(title: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int,
    change: (Float) -> Unit, save: (Float) -> Unit) {
    var latest by remember(value) { mutableFloatStateOf(value) }
    val increment = (range.endInclusive - range.start) / (steps + 1)
    Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        SettingsSlider(title, value, range, steps, { L.settings.shell.percent((it * 100).roundToInt()) },
            { latest = (it * 100).roundToInt() / 100f; change(latest) }, onReset = { save(1f) },
            onFinished = { save(latest) }, adjustment = increment, numericButtons = true)
    }
}

internal fun PillMode.label() = when (this) {
    PillMode.ICONS -> L.settings.personal.iconsOnly
    PillMode.OVERVIEW -> L.settings.personal.overviewOnly
    PillMode.BOTH -> L.settings.personal.twoPills
}

private fun PillMode.explanation() = when (this) {
    PillMode.ICONS -> L.settings.personal.iconsOnlyHint
    PillMode.OVERVIEW -> L.settings.personal.overviewOnlyHint
    PillMode.BOTH -> L.settings.personal.twoPillsHint
}

@Composable
internal fun SwitcherPageOverviewOptions(
    prefs: AuthPreferences, mode: PillMode, pages: List<String>, network: Boolean,
    draft: Float?, setDraft: (Float?) -> Unit, preview: @Composable (String, Float) -> Unit
) {
    val scope = rememberCoroutineScope()
    val savedLayout by prefs.pageOverviewLayout.collectAsState(initial = remember(prefs) { prefs.getPageOverviewLayoutSync() })
    val layout = remember(savedLayout) { knownOverviewLayout(savedLayout) }
    // The two-finger shortcut can still show all pages when the pill only opens icons.
    val bottomNavigation = if (!mode.hasOverview) prefs.bottomNavigation.collectAsState(
        initial = remember(prefs) { prefs.bottomNavigationSync() }
    ).value else null
    val overviewAvailable = mode.hasOverview || bottomNavigation?.enabled == true
    val overviewPillScale = if (mode.separateOverview) prefs.overviewPillScale.collectAsState(
        initial = remember(prefs) { prefs.getOverviewPillScaleSync() }
    ).value else 1f
    ai.antigem.ui.settings.search.searchDependency(true, "settings.switcherOverviewSettings.pageOverview",
        L.settings.switcherOverviewSettings.pageOverview) {
        (!mode.separateOverview && it == "settings.switcherOverviewSettings.overviewPillSize") ||
            (!overviewAvailable && it in setOf("settings.switcherOverviewSettings.overviewLayout",
                "settings.switcherOverviewSettings.keepScrollPosition", "settings.switcherOverviewSettings.twoFingerTap"))
    }
    SettingsCardRow {
        SearchableSetting(SettingsSection.PILL_OVERVIEW, L.settings.switcherOverviewSettings.pageOverview,
            keywords = "page overview off on open with one two pills separate switcher tap icons cards grid list") {
            Column(Modifier.selectableGroup()) {
                SettingsGroupLabel(L.settings.switcherOverviewSettings.pageOverview)
                PillMode.entries.forEachIndexed { index, option ->
                    if (index > 0) SettingsRule()
                    val selected = option == mode
                    Row(Modifier.fillMaxWidth().settingsFocusRing().selectable(selected, role = Role.RadioButton) {
                        if (!selected) scope.launch { prefs.savePageOverviewMode(option.stored) }
                    }.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(option.label(), fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            Text(option.explanation(), fontSize = 13.sp, lineHeight = 18.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        RadioButton(selected, null)
                    }
                }
            }
        }
    }
    preview(layout, draft ?: overviewPillScale)
    if (mode.separateOverview) {
        SettingsCardRow {
            SearchableSetting(SettingsSection.PILL_OVERVIEW, L.settings.switcherOverviewSettings.overviewPillSize,
                hint = L.settings.switcherOverviewSettings.theOverviewsOwnPillAndIts, keywords = "second pill scale size") {
                ScaleSetting(L.settings.switcherOverviewSettings.overviewPillSize, draft ?: overviewPillScale, false, setDraft) {
                    scope.launch { prefs.saveOverviewPillScale(it); setDraft(null) }
                }
            }
        }
    }
    if (overviewAvailable) {
        val keepScroll by prefs.pageOverviewKeepScroll.collectAsState(initial = remember(prefs) { prefs.getPageOverviewKeepScrollSync() })
        val twoFingerTap by prefs.pageOverviewTwoFingerTap.collectAsState(initial = remember(prefs) { prefs.getPageOverviewTwoFingerTapSync() })
        val overviewPages = (bottomNavigation?.overview?.filter { network || it != "network" } ?: pages)
            .ifEmpty { BottomNavigation.defaultPins }
        SearchableSetting(SettingsSection.PILL_OVERVIEW, L.settings.switcherOverviewSettings.overviewLayout, keywords = "cards grid list fit") {
            SettingsCardRow {
                SettingsGroupLabel(L.settings.switcherOverviewSettings.overviewLayout)
                Column(Modifier.selectableGroup()) {
                    listOf("LARGE" to L.settings.switcherOverviewSettings.largeCards,
                        "FIT" to L.settings.switcherOverviewSettings.fitScreen, "LIST" to L.common.list).forEachIndexed { i, (id, label) ->
                        if (i > 0) SettingsRule()
                        VisualChoice(label, layout == id, {
                            if (layout != id) scope.launch { prefs.savePageOverviewLayout(id) }
                        }) {
                            OverviewThumbnail(id, overviewPages, compact = true)
                        }
                    }
                }
            }
        }
        SettingsCardRow {
            SearchableSetting(SettingsSection.PILL_OVERVIEW, L.settings.switcherOverviewSettings.keepScrollPosition,
                hint = L.settings.switcherOverviewSettings.keepScrollPositionHint, keywords = "remember") {
                SettingsSwitch(L.settings.switcherOverviewSettings.keepScrollPosition, keepScroll,
                    { scope.launch { prefs.savePageOverviewKeepScroll(it) } })
            }
            SettingsRule()
            SearchableSetting(SettingsSection.PILL_OVERVIEW, L.settings.switcherOverviewSettings.twoFingerTap,
                hint = L.settings.switcherOverviewSettings.twoFingerTapHint, keywords = "gesture") {
                SettingsSwitch(L.settings.switcherOverviewSettings.twoFingerTap, twoFingerTap,
                    { scope.launch { prefs.savePageOverviewTwoFingerTap(it) } }, hint = L.settings.switcherOverviewSettings.twoFingerTapHint)
            }
        }
    }
}

@Composable
internal fun SwitcherBehaviorAndLockOptions(
    prefs: AuthPreferences, panel: Boolean, keepAboveInput: Boolean, locked: Boolean
) {
    val scope = rememberCoroutineScope()
    val showLockButton by prefs.floatingSwitcherShowLockButton.collectAsState(
        initial = remember(prefs) { prefs.getFloatingSwitcherShowLockButtonSync() }
    )
    val longPressLock by prefs.floatingSwitcherLongPressLock.collectAsState(
        initial = remember(prefs) { prefs.getFloatingSwitcherLongPressLockSync() }
    )

    SettingsCardRow {
        SearchableSetting(
            SettingsSection.PILL_POSITION, L.settings.switcherOverviewSettings.keepAboveTheInputBox, hint = L.settings.switcherOverviewSettings.keepAboveTheInputBoxHint,
            keywords = "keyboard typing pills floating"
        ) {
            SettingsSwitch(
                title = L.settings.switcherOverviewSettings.keepAboveTheInputBox,
                checked = keepAboveInput,
                hint = L.settings.switcherOverviewSettings.keepAboveTheInputBoxHint,
                onChange = { on -> scope.launch { prefs.saveFloatingSwitcherKeepAboveInput(on) } }
            )
        }
        SettingsRule()
        SearchableSetting(
            SettingsSection.PILL_POSITION, L.settings.switcherOverviewSettings.lockThePillsInPlace,
            hint = L.settings.switcherOverviewSettings.draggingTheFloatingPillsMovesNothing, keywords = "drag move fixed pin floating"
        ) {
            SettingsSwitch(
                title = L.settings.switcherOverviewSettings.lockThePillsInPlace,
                checked = locked,
                onChange = { on -> scope.launch { prefs.saveFloatingSwitcherLocked(on) } }
            )
        }
        SettingsRule()
        SearchableSetting(
            SettingsSection.PILL_POSITION, L.settings.switcherOverviewSettings.showLockButton,
            hint = L.settings.switcherOverviewSettings.showLockButtonHint, keywords = "hide remove lock icon expanded panel"
        ) {
            SettingsSwitch(
                title = L.settings.switcherOverviewSettings.showLockButton,
                checked = panel && showLockButton,
                enabled = panel,
                hint = if (panel) null else L.settings.personal.lockPanelHidden,
                onChange = { show -> scope.launch { prefs.saveFloatingSwitcherShowLockButton(show) } }
            )
        }
        SettingsRule()
        SearchableSetting(
            SettingsSection.PILL_POSITION, L.settings.switcherOverviewSettings.longPressLock,
            hint = L.settings.switcherOverviewSettings.longPressLockHint, keywords = "hold lock unlock collapsed pill"
        ) {
            SettingsSwitch(
                title = L.settings.switcherOverviewSettings.longPressLock,
                checked = longPressLock,
                onChange = { on -> scope.launch { prefs.saveFloatingSwitcherLongPressLock(on) } }
            )
        }
        ai.antigem.ui.settings.search.searchDependency(!longPressLock, "settings.switcherOverviewSettings.longPressLock",
            L.settings.switcherOverviewSettings.longPressLock) { it == "settings.switcherOverviewSettings.longPressLockDuration" }
        if (longPressLock) {
            val longPressLockMs by prefs.floatingSwitcherLongPressLockMs.collectAsState(
                initial = remember(prefs) { prefs.getFloatingSwitcherLongPressLockMsSync() }
            )
            SettingsRule()
            SearchableSetting(
                SettingsSection.PILL_POSITION, L.settings.switcherOverviewSettings.longPressLockDuration,
                hint = L.settings.switcherOverviewSettings.longPressLockDurationHint, keywords = "hold delay seconds time lock"
            ) {
                var ms by remember(longPressLockMs) { mutableIntStateOf(longPressLockMs) }
                Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    SettingsSlider(L.settings.switcherOverviewSettings.longPressLockDuration, ms.toFloat(),
                        MIN_LOCK_HOLD_MS.toFloat()..MAX_LOCK_HOLD_MS.toFloat(), 24,
                        { L.settings.chrootSettingsScreens.ageSeconds("%.1f".format(it / 1000)) },
                        { ms = (it / 100).roundToInt() * 100 },
                        onFinished = { scope.launch { prefs.saveFloatingSwitcherLongPressLockMs(ms) } },
                        adjustment = 100f, numericButtons = true)
                }
            }
        }
    }
}
