package ai.antigem.ui.settings

import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.components.floatingSwitcherHandleIcon
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import ai.antigem.i18n.L
import ai.antigem.ui.settings.search.SearchableSetting

private const val MIN_PILL_SCALE = 0.6f
private const val MAX_PILL_SCALE = 1.4f
private const val MIN_EDGE_HANDLE_SCALE = 0.7f
private const val MAX_EDGE_HANDLE_SCALE = 2.0f
private const val MIN_LOCK_HOLD_MS = 500
private const val MAX_LOCK_HOLD_MS = 3000

/** The page overview's mode as state: "SWITCHER" (the switcher pill opens it), "OWN_PILL" (a second pill) or "OFF". */
@Composable
fun rememberPageOverviewMode(): String {
    val context = LocalContext.current
    val prefs = remember(context) { AuthPreferences(context) }
    val mode by prefs.pageOverviewMode.collectAsState(initial = prefs.getPageOverviewModeSync())
    return mode
}

/** The collapsed switcher handle style as state: "PILL" (default) or "RIGHT_EDGE" (slim right-edge tab). */
@Composable
fun rememberFloatingSwitcherStyle(): String {
    val context = LocalContext.current
    val prefs = remember(context) { AuthPreferences(context) }
    val style by prefs.floatingSwitcherStyle.collectAsState(initial = prefs.getFloatingSwitcherStyleSync())
    return style
}

@Composable
fun SwitcherStyleAndSizeOptions(handleIcon: String, draft: Float?, setDraft: (Float?) -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { AuthPreferences(context) }
    val scope = rememberCoroutineScope()
    val pillStyle by prefs.floatingSwitcherStyle.collectAsState(initial = prefs.getFloatingSwitcherStyleSync())
    val edgeHandleScale by prefs.floatingSwitcherEdgeHandleScale.collectAsState(initial = prefs.getFloatingSwitcherEdgeHandleScaleSync())
    val switcherScale by prefs.floatingSwitcherScale.collectAsState(initial = prefs.getFloatingSwitcherScaleSync())
    val isRightEdge = pillStyle.equals("RIGHT_EDGE", ignoreCase = true)
    ai.antigem.ui.settings.search.searchDependency(true, "settings.switcherOverviewSettings.pillStyle",
        L.settings.switcherOverviewSettings.pillStyle) {
        (isRightEdge && it == "settings.dialog.collapsedIcon") ||
            (isRightEdge && it == "settings.switcherOverviewSettings.switcherPillSize") ||
            (!isRightEdge && it == "settings.switcherOverviewSettings.edgeHandleSize")
    }

    SettingsCardRow {
        SearchableSetting(SettingsSection.PILL_HANDLE, L.settings.switcherOverviewSettings.pillStyle,
            keywords = "edge handle right tab floating pill") {
            Column {
                SettingsGroupLabel(L.settings.switcherOverviewSettings.pillStyle)
                listOf("PILL" to L.settings.switcherOverviewSettings.pillStyleFloating,
                    "RIGHT_EDGE" to L.settings.switcherOverviewSettings.pillStyleRightEdge).forEach { (id, title) ->
                    val edge = id == "RIGHT_EDGE"
                    VisualChoice(title, id == pillStyle, { scope.launch { prefs.saveFloatingSwitcherStyle(id) } }) {
                        Box(Modifier.fillMaxWidth().height(48.dp).background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp))) {
                            Icon(if (edge) Icons.Outlined.ChevronLeft else floatingSwitcherHandleIcon(handleIcon), null,
                                Modifier.align(androidx.compose.ui.AbsoluteAlignment.CenterRight).padding(end = if (edge) 0.dp else 16.dp))
                        }
                    }
                }
            }
        }
        SettingsRule()
        if (isRightEdge) SearchableSetting(SettingsSection.PILL_HANDLE, L.settings.switcherOverviewSettings.edgeHandleSize,
            hint = L.settings.switcherOverviewSettings.edgeHandleSizeHint, keywords = "scale right tab") {
            ScaleSetting(L.settings.switcherOverviewSettings.edgeHandleSize, draft ?: edgeHandleScale, true, setDraft) {
                scope.launch { prefs.saveFloatingSwitcherEdgeHandleScale(it); setDraft(null) }
            }
        } else SearchableSetting(SettingsSection.PILL_HANDLE, L.settings.switcherOverviewSettings.switcherPillSize,
            keywords = "scale bigger smaller floating") {
            ScaleSetting(L.settings.switcherOverviewSettings.switcherPillSize, draft ?: switcherScale, false, setDraft) {
                scope.launch { prefs.saveFloatingSwitcherScale(it); setDraft(null) }
            }
        }
    }
}

@Composable
private fun ScaleSetting(title: String, scale: Float, edge: Boolean, change: (Float?) -> Unit, save: (Float) -> Unit) {
    var latest by remember(scale) { mutableFloatStateOf(scale) }
    Box(Modifier.padding(16.dp)) {
        SettingsSlider(title, scale, if (edge) MIN_EDGE_HANDLE_SCALE..MAX_EDGE_HANDLE_SCALE else MIN_PILL_SCALE..MAX_PILL_SCALE,
            if (edge) 25 else 15, { L.settings.shell.percent((it * 100).roundToInt()) },
            { latest = (it * 20).roundToInt() / 20f; change(latest) }, onFinished = { save(latest) })
    }
}

@Composable
fun SwitcherPageOverviewOptions(draft: Float?, setDraft: (Float?) -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { AuthPreferences(context) }
    val scope = rememberCoroutineScope()
    val mode = rememberPageOverviewMode()
    val layout by prefs.pageOverviewLayout.collectAsState(initial = prefs.getPageOverviewLayoutSync())
    val keepScroll by prefs.pageOverviewKeepScroll.collectAsState(initial = prefs.getPageOverviewKeepScrollSync())
    val twoFingerTap by prefs.pageOverviewTwoFingerTap.collectAsState(initial = prefs.getPageOverviewTwoFingerTapSync())
    val overviewPillScale by prefs.overviewPillScale.collectAsState(initial = prefs.getOverviewPillScaleSync())
    val overviewOn = mode == "SWITCHER" || mode == "OWN_PILL"
    ai.antigem.ui.settings.search.searchDependency(!overviewOn, "settings.switcherOverviewSettings.pageOverview",
        L.settings.switcherOverviewSettings.pageOverview) {
        it in setOf("settings.switcherOverviewSettings.openItWith", "settings.switcherOverviewSettings.overviewLayout",
            "settings.switcherOverviewSettings.keepScrollPosition", "settings.switcherOverviewSettings.twoFingerTap",
            "settings.switcherOverviewSettings.overviewPillSize")
    }
    ai.antigem.ui.settings.search.searchDependency(mode == "SWITCHER", "settings.switcherOverviewSettings.openItWith",
        L.settings.switcherOverviewSettings.openItWith) {
        it == "settings.switcherOverviewSettings.overviewPillSize"
    }
    val saveMode: (String) -> Unit = { m -> scope.launch { prefs.savePageOverviewMode(m) } }

    SettingsCardRow {
        SearchableSetting(SettingsSection.PILL_OVERVIEW, L.settings.switcherOverviewSettings.pageOverview,
            hint = L.settings.switcherOverviewSettings.everyPageAsACardWith, keywords = "cards pages tabs switcher") {
            SettingsSwitch(L.settings.switcherOverviewSettings.pageOverview, overviewOn, { saveMode(if (it) "SWITCHER" else "OFF") })
        }
        if (overviewOn) {
            SettingsRule()
            SearchableSetting(SettingsSection.PILL_OVERVIEW, L.settings.switcherOverviewSettings.openItWith, keywords = "overview pill switcher tap") {
                SettingsChoice(L.settings.switcherOverviewSettings.openItWith, mode,
                    listOf("SWITCHER" to L.settings.switcherOverviewSettings.theSwitcherPill,
                        "OWN_PILL" to L.settings.switcherOverviewSettings.itsOwnPill), saveMode)
            }
            if (mode == "OWN_PILL") {
                SettingsRule()
                SearchableSetting(SettingsSection.PILL_OVERVIEW, L.settings.switcherOverviewSettings.overviewPillSize,
                    hint = L.settings.switcherOverviewSettings.theOverviewsOwnPillAndIts, keywords = "scale size") {
                    ScaleSetting(L.settings.switcherOverviewSettings.overviewPillSize, draft ?: overviewPillScale, false, setDraft) {
                        scope.launch { prefs.saveOverviewPillScale(it); setDraft(null) }
                    }
                }
            }
        }
    }
    if (overviewOn) {
        SearchableSetting(SettingsSection.PILL_OVERVIEW, L.settings.switcherOverviewSettings.overviewLayout, keywords = "cards grid list fit") {
            Column {
                SettingsGroupLabel(L.settings.switcherOverviewSettings.overviewLayout)
                SettingsCardRow {
                    listOf("LARGE" to L.settings.switcherOverviewSettings.largeCards,
                        "FIT" to L.settings.switcherOverviewSettings.fitScreen, "LIST" to L.common.list).forEachIndexed { i, (id, label) ->
                        if (i > 0) SettingsRule()
                        VisualChoice(label, layout == id, { scope.launch { prefs.savePageOverviewLayout(id) } }) {
                            OverviewThumbnail(id)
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
internal fun OverviewThumbnail(layout: String) {
    val columns = when (layout) { "LIST" -> 1; "FIT" -> 3; else -> 2 }
    Column(Modifier.fillMaxWidth().height(54.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(if (columns == 2) 2 else 3) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(columns) {
                    Box(Modifier.weight(1f).fillMaxHeight().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(4.dp))) {
                        Spacer(Modifier.padding(4.dp).fillMaxWidth(.55f).height(3.dp).background(MaterialTheme.colorScheme.outline))
                    }
                }
            }
        }
    }
}

@Composable
fun SwitcherBehaviorAndLockOptions() {
    val context = LocalContext.current
    val prefs = remember(context) { AuthPreferences(context) }
    val scope = rememberCoroutineScope()
    val keepAboveInput by prefs.floatingSwitcherKeepAboveInput.collectAsState(initial = prefs.getFloatingSwitcherKeepAboveInputSync())
    val locked by prefs.floatingSwitcherLocked.collectAsState(initial = prefs.getFloatingSwitcherLockedSync())
    val showLockButton by prefs.floatingSwitcherShowLockButton.collectAsState(initial = prefs.getFloatingSwitcherShowLockButtonSync())
    val longPressLock by prefs.floatingSwitcherLongPressLock.collectAsState(initial = prefs.getFloatingSwitcherLongPressLockSync())
    val longPressLockMs by prefs.floatingSwitcherLongPressLockMs.collectAsState(initial = prefs.getFloatingSwitcherLongPressLockMsSync())

    SettingsCardRow {
        SearchableSetting(
            SettingsSection.PILL_POSITION, L.settings.switcherOverviewSettings.keepAboveTheInputBox, hint = L.settings.switcherOverviewSettings.keepAboveTheInputBoxHint,
            keywords = "keyboard typing pills floating"
        ) {
            SettingsSwitch(
                title = L.settings.switcherOverviewSettings.keepAboveTheInputBox,
                checked = keepAboveInput,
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
                checked = showLockButton,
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
            Spacer(modifier = Modifier.height(10.dp))
            SearchableSetting(
                SettingsSection.PILL_POSITION, L.settings.switcherOverviewSettings.longPressLockDuration,
                hint = L.settings.switcherOverviewSettings.longPressLockDurationHint, keywords = "hold delay seconds time lock"
            ) {
                var ms by remember(longPressLockMs) { mutableIntStateOf(longPressLockMs) }
                Box(Modifier.padding(horizontal = 16.dp)) {
                    SettingsSlider(L.settings.switcherOverviewSettings.longPressLockDuration, ms.toFloat(),
                        MIN_LOCK_HOLD_MS.toFloat()..MAX_LOCK_HOLD_MS.toFloat(), 24,
                        { L.settings.chrootSettingsScreens.ageSeconds("%.1f".format(it / 1000)) },
                        { ms = (it / 100).roundToInt() * 100 },
                        onFinished = { scope.launch { prefs.saveFloatingSwitcherLongPressLockMs(ms) } })
                }
            }
        }
    }
}
