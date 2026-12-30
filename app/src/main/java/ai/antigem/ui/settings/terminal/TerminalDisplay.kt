package ai.antigem.ui.settings.terminal

import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.i18n.L
import ai.antigem.theme.ThemeTerminal
import ai.antigem.ui.settings.*
import ai.antigem.ui.settings.SettingsSection.*
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.connections.ConnectionCard
import ai.antigem.ui.settings.home.DirectoryLinks
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import ai.antigem.ui.components.terminalSwipeBand
import ai.antigem.theme.AppColors
import ai.antigem.theme.CustomFonts
import ai.antigem.theme.FontOption
import ai.antigem.theme.FontTarget
import android.graphics.Paint
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.termux.terminal.TerminalColors
import com.termux.terminal.TextStyle
import kotlin.math.roundToInt

private fun cursors() = listOf(
    "BLOCK" to L.settings.shell.blockCursor, "UNDERLINE" to L.settings.dialog.underline,
    "BAR" to L.settings.shell.barCursor
)

private fun cursorStyle(stored: String) =
    stored.uppercase().takeIf { it == "BAR" || it == "UNDERLINE" } ?: "BLOCK"

@Composable
internal fun ShellPreview(prefs: AuthPreferences, pill: Boolean? = null, warning: String? = null) {
    val font by prefs.terminalFontSize.collectAsState(initial = prefs.getTerminalFontSizeSync())
    val stored by prefs.terminalCursorStyle.collectAsState(initial = prefs.getTerminalCursorStyleSync())
    ShellSample(font, cursorStyle(stored), pill, warning)
}

@Composable
private fun ShellSample(
    font: Int, cursor: String, pill: Boolean? = null, warning: String? = null, adjustable: Boolean = false
) {
    val sample = L.settings.terminal.sample
    val style = cursors().first { it.first == cursor }.second
    val description = L.settings.terminal.readout(sample, font, style)
    SettingsPreview(when (pill) {
        true -> L.settings.terminal.pillOn
        false -> L.settings.terminal.pillOff
        null -> if (warning != null) "$description. $warning" else description
    }) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(ThemeTerminal.bg)
            .padding(horizontal = 10.dp, vertical = 8.dp)) {
            // Reserve the same top line on both sides of the switch. It must not cover the prompt,
            // even when Android puts the end-aligned switcher on the left.
            if (pill != null) SessionPill(Modifier.align(Alignment.End).alpha(if (pill) 1f else 0f))
            ShellTranscript(font, cursor, sample.lines().takeLast(if (pill == null) 3 else 2), adjustable)
        }
        if (warning != null) Text(warning, color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall, fontFamily = androidx.compose.ui.text.font.FontFamily.Default)
    }
}

/** Mirrors LocalTerminalContent's switcher with an invented title and no focus or session actions. */
@Composable
private fun SessionPill(modifier: Modifier) {
    Surface(modifier, shape = RoundedCornerShape(20.dp), color = AppColors.editorPanel.copy(alpha = .95f),
        border = BorderStroke(1.dp, AppColors.editorText.copy(alpha = .22f)), shadowElevation = 8.dp) {
        Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(L.settings.terminal.session, Modifier.weight(1f, fill = false), color = Color.White,
                fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Outlined.ArrowDropDown, null, Modifier.size(16.dp), tint = Color.LightGray)
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Outlined.Close, null, Modifier.size(24.dp).padding(5.dp), tint = Color.White)
        }
    }
}

/** Only pixels and synthetic text. Use LocalTerminalContent's pixel clamp and TerminalRenderer's
 * line spacing and quarter-cell caret, including the colors.properties palette. */
@Composable
private fun ShellTranscript(font: Int, cursor: String, lines: List<String>, adjustable: Boolean = false) {
    val face = CustomFonts.terminalFace
    val palette = remember(ThemeTerminal.version) { TerminalColors.COLOR_SCHEME.mDefaultColors.copyOf() }
    val density = LocalDensity.current
    fun pixels(size: Int) = (size * density.density).roundToInt().coerceIn(16, 60).toFloat()
    val px = pixels(font)
    val paint = remember(face, px) { TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = px } }
    // Measure the maximum *only* for the size editor. Dragging must not move the slider.
    val reserve = if (adjustable) pixels(24) else px
    val lineHeight = remember(face, reserve) {
        kotlin.math.ceil(Paint().apply { typeface = face; textSize = reserve }.fontSpacing)
    }
    Canvas(Modifier.fillMaxWidth().height(with(density) { (lineHeight * lines.size).toDp() })) {
        val step = kotlin.math.ceil(paint.fontSpacing)
        val cell = paint.measureText("X")
        val top = ((size.height - step * lines.size) / 2).coerceAtLeast(0f)
        paint.color = palette[TextStyle.COLOR_INDEX_FOREGROUND]
        lines.forEachIndexed { i, line ->
            val y = top + step * i
            val prompt = i == lines.lastIndex
            val room = (size.width - if (prompt) cell else 0f).coerceAtLeast(0f)
            val visible = TextUtils.ellipsize(line, paint, room, TextUtils.TruncateAt.END).toString()
            drawContext.canvas.nativeCanvas.drawText(visible, 0f, y - kotlin.math.ceil(paint.ascent()), paint)
            if (prompt) {
                val h = if (cursor == "UNDERLINE") step / 4 else step
                drawRect(Color(palette[TextStyle.COLOR_INDEX_CURSOR]), Offset(paint.measureText(visible), y + step - h),
                    Size(if (cursor == "BAR") cell / 4 else cell, h))
            }
        }
    }
}

@Composable
internal fun TextAndCursor(prefs: AuthPreferences, writes: CoroutineScope, open: (SettingsSection) -> Unit) {
    val font by prefs.terminalFontSize.collectAsState(initial = prefs.getTerminalFontSizeSync())
    val stored by prefs.terminalCursorStyle.collectAsState(initial = prefs.getTerminalCursorStyleSync())
    val cursor = cursorStyle(stored)
    var adjusting by remember { mutableStateOf<Int?>(null) }
    var selected by remember(font) { mutableIntStateOf(font) }
    fun select(value: Int) {
        selected = value
        writes.launch { prefs.changeTerminalDisplay(size = value) }
    }
    val shown = adjusting ?: selected
    ShellSample(shown, cursor, adjustable = true)
    SettingsCardRow {
        SearchableSetting(SettingsSection.TERMINAL_TEXT, L.settings.dialog.fontSize, keywords = "text zoom bigger smaller") {
            Box(Modifier.padding(16.dp)) {
                SettingsSlider(L.settings.dialog.fontSize, shown.toFloat(), 10f..24f, 13,
                    { L.settings.shell.points(it.roundToInt()) }, { adjusting = it.roundToInt() },
                    onReset = { adjusting = null; select(14) },
                    onFinished = {
                        adjusting?.let(::select)
                        adjusting = null
                    }, adjustment = 1f)
            }
        }
        SettingsRule()
        SearchableSetting(SettingsSection.TERMINAL_TEXT, L.settings.dialog.cursorStyle, keywords = "caret block underline bar") {
            SettingsChoice(L.settings.dialog.cursorStyle, cursor, cursors()) {
                writes.launch { prefs.changeTerminalDisplay(cursor = it) }
            }
        }
        SettingsRule()
        SearchableSetting(SettingsSection.TERMINAL_TEXT, L.settings.dialog.terminalUseAppTheme,
            hint = L.settings.dialog.terminalUseAppThemeHint, keywords = "colors colours black termux original background palette") {
            SettingsSwitch(L.settings.dialog.terminalUseAppTheme, ThemeTerminal.useAppTheme,
                ThemeTerminal::changeUseAppTheme, hint = L.settings.dialog.terminalUseAppThemeHint)
        }
    }
    ConnectionCard {
        Text(L.settings.shell.address(L.settings.dialog.terminalFont,
            when (CustomFonts.current(FontTarget.TERMINAL).option) {
                FontOption.JETBRAINS -> L.settings.fonts.jetbrains
                FontOption.FILE -> ThemeTerminal.customFontLabel ?: L.settings.fonts.imported
                else -> L.settings.fonts.defaultMono
            }))
    }
    DirectoryLinks(CUSTOM_FONTS to Icons.Outlined.TextFields, open = open)
}

@Composable
internal fun SessionPreferences(prefs: AuthPreferences, writes: CoroutineScope) {
    val pill by prefs.terminalSessionPillEnabled.collectAsState(initial = prefs.getTerminalSessionPillEnabledSync())
    val buffer by prefs.terminalBufferSize.collectAsState(initial = prefs.getTerminalBufferSizeSync())
    val options = listOf(1000, 5000, 10000, 20000, 50000).map {
        it to L.settings.shell.thousands(it / 1000)
    } + (100000 to L.settings.dialog.unlimited)
    ShellPreview(prefs, pill = pill)
    SettingsCardRow {
        SearchableSetting(SettingsSection.TERMINAL_SESSIONS, L.settings.dialog.floatingSessionPill,
            hint = L.settings.dialog.theSessionNameAtTheTop, keywords = "tab name label") {
            SettingsSwitch(L.settings.dialog.floatingSessionPill, pill,
                { writes.launch { prefs.saveTerminalSessionPillEnabled(it) } }, hint = L.settings.dialog.theSessionNameAtTheTop)
        }
    }
    SettingsCardRow {
        SearchableSetting(SettingsSection.TERMINAL_SESSIONS, L.settings.dialog.scrollbackBuffer, keywords = "history lines rows unlimited memory") {
            SettingsChoice(L.settings.dialog.scrollbackBuffer, if (buffer <= 0) 100000 else buffer.coerceAtMost(100000),
                options, buffer.toString()) { writes.launch { prefs.changeTerminalDisplay(buffer = it) } }
        }
        Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) { Hint(L.settings.terminal.memory) }
    }
}

@Composable
internal fun BackgroundServicePreferences(prefs: AuthPreferences, writes: CoroutineScope) {
    val enabled by prefs.autoStartForegroundService.collectAsState(initial = prefs.getAutoStartForegroundServiceSync())
    SettingsCardRow {
        SearchableSetting(SettingsSection.TERMINAL_SESSIONS, L.settings.terminal.keepServiceRunning,
            hint = L.settings.terminal.keepServiceRunningHint,
            keywords = "foreground service background battery terminal") {
            SettingsSwitch(L.settings.terminal.keepServiceRunning, enabled,
                { writes.launch { prefs.saveAutoStartForegroundService(it) } },
                hint = L.settings.terminal.keepServiceRunningHint)
        }
    }
    // Button to stop the foreground service while keeping the app running
    if (enabled) {
        SettingsCardRow {
            OutlinedButton(
                onClick = { writes.launch { ai.antigem.data.service.AntiGemService.stopForegroundOnly(prefs.context) } },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                )
            ) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Outlined.StopCircle, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                    Column(verticalArrangement = Arrangement.Center) {
                        Text(L.settings.terminal.stopServiceNow, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
                        Text(L.settings.terminal.stopServiceNowHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.7f))
                    }
                }
            }
        }
    }
}

@Composable
internal fun GesturePreferences(prefs: AuthPreferences, writes: CoroutineScope, open: (SettingsSection) -> Unit) {
    val area by prefs.terminalDrawerSwipeArea.collectAsState(initial = prefs.getTerminalDrawerSwipeAreaSync())
    val show by prefs.terminalDrawerSwipeHint.collectAsState(initial = prefs.getTerminalDrawerSwipeHintSync())
    val options = listOf("TOP" to L.settings.dialog.top, "MIDDLE" to L.settings.dialog.middle, "BOTTOM" to L.settings.dialog.bottom)
    val zone = options.firstOrNull { it.first == area.uppercase() } ?: options.first()
    var expanded by remember(zone, show) { mutableStateOf(false) }
    val font by prefs.terminalFontSize.collectAsState(initial = prefs.getTerminalFontSizeSync())
    val stored by prefs.terminalCursorStyle.collectAsState(initial = prefs.getTerminalCursorStyleSync())
    val description = L.settings.terminal.edge(zone.second, if (show) L.settings.terminal.marked else L.settings.terminal.unmarked)
    SettingsCardRow {
        SettingsGroupLabel(L.settings.alpha.preview)
        // Keep the physical left edge in RTL. Only this local example responds to swipes.
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(10.dp)).background(ThemeTerminal.bg)
            .clearAndSetSemantics {
                contentDescription = description
                stateDescription = if (expanded) L.components.a11y.expanded else L.components.a11y.collapsed
            }
            .pointerInput(zone, show) {
                var travel = 0f
                var inside = false
                detectHorizontalDragGestures(onDragStart = { point ->
                    val (a, b) = terminalSwipeBand(zone.first, size.height.toFloat(), 0f, 40.dp.toPx())
                    inside = point.x <= 48.dp.toPx() && point.y in a..b
                    travel = 0f
                }, onDragEnd = {
                    if (travel < -24.dp.toPx()) expanded = false
                    else if (inside && travel > 24.dp.toPx()) expanded = true
                }) { _, delta -> travel += delta }
            }) {
            Box(Modifier.fillMaxWidth().heightIn(min = 120.dp)
                .absolutePadding(left = 52.dp, right = 8.dp, top = 8.dp, bottom = 8.dp),
                contentAlignment = Alignment.Center) {
                ShellTranscript(font, cursorStyle(stored), L.settings.terminal.sample.lines().takeLast(3))
            }
            if (expanded) {
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .5f)),
                    contentAlignment = AbsoluteAlignment.CenterLeft) {
                    DrawerSample()
                }
            } else Canvas(Modifier.matchParentSize()) {
                val (top, bottom) = terminalSwipeBand(zone.first, size.height, 0f, 40.dp.toPx())
                val middle = (top + bottom) / 2
                val ink = ThemeTerminal.on(Color.White)
                drawRect(ink.copy(alpha = .10f), Offset(0f, top), Size(48.dp.toPx(), bottom - top))
                if (show) drawRoundRect(Color.Gray.copy(alpha = .45f), Offset(1.dp.toPx(), middle - 10.dp.toPx()),
                    Size(3.dp.toPx(), 20.dp.toPx()), CornerRadius(1.5.dp.toPx()))
                val tip = Offset(40.dp.toPx(), middle)
                drawLine(ink, Offset(12.dp.toPx(), middle), tip, 2.dp.toPx())
                for (sign in listOf(-1, 1)) drawLine(ink, tip, Offset(33.dp.toPx(), middle + (sign * 7).dp.toPx()), 2.dp.toPx())
            }
        }
        SearchableSetting(SettingsSection.TERMINAL_GESTURES, L.settings.terminal.tryDrawer) {
            TextButton({ expanded = !expanded }, Modifier.padding(horizontal = 8.dp)) {
                Text(if (expanded) L.settings.terminal.hideDrawer else L.settings.terminal.tryDrawer)
            }
        }
    }
    SettingsCardRow {
        SearchableSetting(SettingsSection.TERMINAL_GESTURES, L.settings.dialog.drawerSwipeArea,
            hint = L.settings.dialog.withGestureNavigationASwipeFrom, keywords = "gesture edge sessions back") {
            SettingsChoice(L.settings.dialog.drawerSwipeArea, zone.first, options) { writes.launch { prefs.saveTerminalDrawerSwipeArea(it) } }
        }
        SettingsRule()
        SearchableSetting(SettingsSection.TERMINAL_GESTURES, L.settings.dialog.showDrawerSwipeHint,
            hint = L.settings.dialog.showDrawerSwipeHintDesc, keywords = "gesture edge indicator bar marker") {
            SettingsSwitch(L.settings.dialog.showDrawerSwipeHint, show, { writes.launch { prefs.saveTerminalDrawerSwipeHint(it) } })
        }
        Box(Modifier.padding(16.dp)) { Hint(L.settings.dialog.withGestureNavigationASwipeFrom) }
    }
    DirectoryLinks(HOME_TERMINAL to Icons.Outlined.Terminal, open = open)
}

@Composable
private fun DrawerSample() {
    val active = ai.antigem.theme.ClaudeTerracotta
    Column(Modifier.widthIn(max = 320.dp).fillMaxWidth(.75f).fillMaxHeight().background(AppColors.editorPanel),
        verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth().background(active.copy(alpha = .18f)).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(L.settings.terminal.session, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Bold,
                color = active, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Outlined.Edit, null, Modifier.size(18.dp), tint = AppColors.editorText.copy(alpha = .75f))
            Icon(Icons.Outlined.Delete, null, Modifier.size(18.dp), tint = AppColors.danger.copy(alpha = .85f))
        }
        Column {
            HorizontalDivider(thickness = .5.dp, color = AppColors.editorText.copy(alpha = .15f))
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                Icon(Icons.Outlined.Keyboard, null, Modifier.size(20.dp), tint = active)
                Icon(Icons.Outlined.Add, null, Modifier.size(20.dp), tint = active)
                Icon(Icons.Outlined.StopCircle, null, Modifier.size(20.dp), tint = AppColors.danger)
            }
        }
    }
}
