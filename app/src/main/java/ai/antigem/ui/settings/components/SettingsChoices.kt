package ai.antigem.ui.settings.components

import ai.antigem.i18n.L
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.*
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import ai.antigem.ui.components.ChatDropdownMenu
import ai.antigem.ui.components.ChatMenuRow
import ai.antigem.ui.components.chatAnchor
import ai.antigem.ui.components.chatAnchorValue
import ai.antigem.ui.components.rememberChatAnchor
import ai.antigem.ui.components.LocalTalkBackOn
import ai.antigem.ui.components.moveTalkBackFocus
import ai.antigem.ui.components.talkBackFocusMark
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun SettingsSwitch(
    title: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true, hint: String? = null,
    compact: Boolean = false, modifier: Modifier = Modifier, horizontalPadding: Dp = 16.dp
) = SettingsToggle(title, checked, onChange, enabled, hint, compact, Role.Switch, modifier, horizontalPadding)

@Composable
internal fun SettingsCheckbox(
    title: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true,
    hint: String? = null, modifier: Modifier = Modifier, horizontalPadding: Dp = 16.dp
) = SettingsToggle(title, checked, onChange, enabled, hint, false, Role.Checkbox, modifier, horizontalPadding)

/** The row owns touch, keyboard and semantics. Its switch or checkbox has a null callback. */
@Composable
internal fun Modifier.settingsToggle(
    checked: Boolean, onChange: (Boolean) -> Unit, role: Role = Role.Switch, enabled: Boolean = true
): Modifier {
    val feedback = LocalHapticFeedback.current
    return settingsFocusRing().toggleable(checked, enabled = enabled, role = role) {
        onChange(it)
        feedback.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
    }.heightIn(min = 48.dp)
}

@Composable
private fun SettingsToggle(
    title: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean,
    hint: String?, compact: Boolean, role: Role, modifier: Modifier, horizontalPadding: Dp
) {
    Row(
        modifier.fillMaxWidth().settingsToggle(checked, onChange, role, enabled)
            .heightIn(min = 52.dp).padding(horizontal = horizontalPadding, vertical = if (compact) 8.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (role == Role.Checkbox) Checkbox(checked = checked, enabled = enabled, onCheckedChange = null)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)) {
            Text(title, fontSize = if (compact) 14.sp else 16.sp, lineHeight = if (compact) 19.sp else 21.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium)
            if (hint != null) Text(hint, fontSize = if (compact) 12.sp else 13.sp, lineHeight = if (compact) 16.sp else 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (role == Role.Switch) Switch(checked = checked, enabled = enabled, onCheckedChange = null)
    }
}

@Composable
internal fun <T> SettingsChoice(title: String, value: T, options: List<Pair<T, String>>, onChoose: (T) -> Unit) =
    SettingsChoice(title, value, options, if (options.isEmpty()) L.settings.shell.unavailable else L.settings.alpha.custom, onChoose)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> SettingsChoice(title: String, value: T, options: List<Pair<T, String>>, fallback: String, onChoose: (T) -> Unit) {
    val anchor = rememberChatAnchor(title)
    val visible = ai.antigem.ui.settings.LocalSettingsPresented.current
    val current = options.firstOrNull { it.first == value }?.second ?: fallback
    val sheet = inSettingsPage() && options.size > 6
    val talkBack = LocalTalkBackOn.current
    val view = LocalView.current
    val marker = remember(anchor) { "settings-choice:${System.identityHashCode(anchor)}" }
    val feedback = LocalHapticFeedback.current
    var open by remember(anchor) { mutableStateOf(false) }
    var restoreFocus by remember(anchor) { mutableStateOf(false) }
    LaunchedEffect(open, visible) {
        if (sheet && open) restoreFocus = true
        if (!open && restoreFocus) {
            restoreFocus = false
            withFrameNanos { }
            if (visible && anchor.attached && (!talkBack || !moveTalkBackFocus(view, marker))) {
                anchor.focus.requestFocus()
            }
        }
    }
    // Measure each side against the whole row. If they cannot share a line the value and
    // arrow move below the title together, with the popup still anchored to the value.
    FlowRow(
        Modifier.fillMaxWidth().chatAnchor(anchor, valueRow = true).settingsFocusRing()
            .then(if (talkBack && sheet) Modifier.talkBackFocusMark(marker) else Modifier)
            .semantics { stateDescription = current }
            .clickable(enabled = options.isNotEmpty(), role = Role.Button) {
                if (!open) {
                    open = true
                    feedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                }
            }.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, Modifier.padding(end = 8.dp), fontSize = 16.sp, lineHeight = 21.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium)
        Row(Modifier.chatAnchorValue(anchor).clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
            Text(current, Modifier.weight(1f, fill = false), fontSize = 13.sp, lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp))
        }
    }
    LaunchedEffect(visible, options.isEmpty()) { if (!visible || options.isEmpty()) open = false }
    if (sheet && open && visible) {
        SettingsChoiceSheet(title, value, options, onDismiss = { open = false }) {
            open = false
            onChoose(it)
            feedback.performHapticFeedback(HapticFeedbackType.Confirm)
        }
    } else ChatDropdownMenu(anchor, open && visible && !sheet, { open = false }, valueRow = true) {
        options.forEach { (item, label) ->
            ChatMenuRow(label, active = item == value) {
                open = false
                onChoose(item)
                feedback.performHapticFeedback(HapticFeedbackType.Confirm)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> SettingsChoiceSheet(
    title: String,
    value: T,
    options: List<Pair<T, String>>,
    onDismiss: () -> Unit,
    onChoose: (T) -> Unit
) {
    SettingsSheet(onDismiss) {
        val first = (options.indexOfFirst { it.first == value } - 1).coerceAtLeast(0)
        val state = androidx.compose.foundation.lazy.rememberLazyListState(initialFirstVisibleItemIndex = first)
        androidx.compose.foundation.lazy.LazyColumn(
            Modifier.fillMaxWidth().imePadding().selectableGroup().semantics { paneTitle = title }, state = state
        ) {
            item { SettingsGroupLabel(title) }
            items(options.size, key = { it }, contentType = { "choice" }) { index ->
                val (item, label) = options[index]
                CheckedSetting(label, selected = value == item) { onChoose(item) }
            }
        }
    }
}

@Composable
internal fun <T> TargetGrid(value: T, options: List<Pair<T, String>>, enabled: Boolean = true, onChoose: (T) -> Unit) {
    if (options.isEmpty()) return
    val scale = LocalDensity.current.fontScale
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Default, fontSize = 16.sp, lineHeight = 21.sp)
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup().padding(6.dp)) {
        val density = LocalDensity.current
        val available = constraints.maxWidth
        fun fits(columns: Int, lines: Int): Boolean {
            // Two 6 dp insets, an 18 dp check and a 5 dp gap, allowing for pixel rounding.
            val width = available / columns - with(density) { 37.dp.roundToPx() }
            if (width <= 0) return false
            val cell = Constraints(maxWidth = width)
            return options.all { !measurer.measure(it.second, style, maxLines = lines, constraints = cell).hasVisualOverflow }
        }
        val columns = when {
            scale >= 1.7f -> 1
            options.size == 4 -> when {
                fits(4, 1) -> 4
                fits(2, 2) -> 2
                else -> 1
            }
            fits(options.size, 2) -> options.size
            else -> 1
        }
        Column {
            options.chunked(columns).forEach { group ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    group.forEach { (item, label) ->
                        val selected = item == value
                        Row(Modifier.weight(1f).fillMaxHeight().settingsFocusRing()
                            .selectable(selected, enabled = enabled, role = Role.RadioButton) { onChoose(item) }
                            .heightIn(min = 48.dp).padding(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)) {
                            val colors = MaterialTheme.colorScheme
                            val ink by animateColorAsState(
                                when {
                                    !enabled -> colors.onSurface.copy(alpha = .38f)
                                    selected -> colors.primary
                                    else -> colors.onSurface
                                }, tween(180), label = "choiceLabel"
                            )
                            // Keep the check slot in the measured width so labels stay put.
                            val check by animateColorAsState(
                                colors.primary.copy(alpha = if (selected) 1f else 0f), tween(160), label = "choiceCheck"
                            )
                            Icon(Icons.Default.Check, null, Modifier.size(18.dp), tint = check)
                            Text(label, style = style, color = ink)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CheckedSetting(label: String, selected: Boolean, family: FontFamily? = null,
    enabled: Boolean = true, sample: String? = null, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().settingsFocusRing()
        .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = choose)
        .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(2.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(label, if (sample == null) Modifier else Modifier.padding(end = 10.dp),
                fontFamily = family, fontSize = 16.sp, fontWeight = FontWeight.Medium, lineHeight = 21.sp)
            if (sample != null) Text(sample, Modifier.clearAndSetSemantics {}, fontFamily = family,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (selected) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
        else Spacer(Modifier.size(24.dp))
    }
}

@Composable
internal fun VisualChoice(label: String, selected: Boolean, select: () -> Unit, sample: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().settingsFocusRing()
        .selectable(selected, role = Role.RadioButton, onClick = select)
        .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp)) {
        val stack = maxWidth < 144.dp + with(LocalDensity.current) { 104.sp.toDp() }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (!stack) Box(Modifier.weight(1f).clearAndSetSemantics {}) { sample() }
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                RadioButton(selected, null)
            }
            if (stack) Box(Modifier.fillMaxWidth().clearAndSetSemantics {}, contentAlignment = Alignment.Center) { sample() }
        }
    }
}
