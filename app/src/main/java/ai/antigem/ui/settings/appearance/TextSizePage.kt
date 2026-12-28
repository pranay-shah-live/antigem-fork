package ai.antigem.ui.settings.appearance

import ai.antigem.i18n.L
import ai.antigem.theme.*
import ai.antigem.ui.components.MessageInk
import ai.antigem.ui.components.highlightSyntax
import ai.antigem.ui.components.messagePanel
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.roundToInt

internal fun percent(scale: Float) = L.settings.shell.percent((scale * 100).roundToInt())

@Composable
private fun PercentSlider(
    title: String, scale: Float, range: ClosedFloatingPointRange<Float>,
    change: (Float) -> Unit, finish: (() -> Unit)? = null
) {
    val intervals = ((range.endInclusive - range.start) * 100).roundToInt()
    SettingsSlider(title, scale, range, intervals - 1, ::percent,
        { change((it * 100).roundToInt() / 100f) }, onFinished = finish, typography = true)
}

/** Replace just the activity multiplier, preserving Android's own font scale and sp conversion. */
@Composable
private fun SampleScale(scale: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val fontScale = AppFontScale.forMessages(density.fontScale, LocalAppFontScale.current, scale)
    CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale), content = content)
}

@Composable
internal fun AppTextSample(family: FontFamily? = null) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(L.settings.dialog.appearance, fontFamily = family, fontSize = 16.sp, lineHeight = 21.sp,
            letterSpacing = 0.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
        Text(L.settings.dialog.thisIsHowTheAppsText, fontFamily = family,
            fontSize = 13.sp, lineHeight = 18.sp, color = colors.onSurfaceVariant)
    }
}

@Composable
internal fun MessageSample(scale: Float) = SampleScale(scale) {
    val c = LocalChatScheme.current.material
    val ink = MessageInk(c.onSurface.copy(alpha = 1f), c.primary, c.surface.luminance() < .5f, thinking = false)
    val syntax = ThemeManager.colors
    val code = L.settings.eta.code
    val highlighted = remember(code, syntax) { highlightSyntax(code, "python", syntax) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(L.settings.eta.question, Modifier.align(Alignment.End)
            .background(c.surfaceContainerHigh, RoundedCornerShape(22.dp, 22.dp, 4.dp, 22.dp))
            .padding(horizontal = 16.dp, vertical = 10.5.dp),
            style = ChatType.user, color = c.onSurface)
        Text(L.settings.eta.answer, style = ChatType.answer.body, color = ink.body)
        // Just the real code panel and syntax ink, without the interactive block's tools.
        Text(highlighted, Modifier.fillMaxWidth().messagePanel(c.surfaceContainer, ink.border)
            .padding(horizontal = 14.dp, vertical = 11.dp), style = ChatType.answer.code, color = ink.base)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TextSizePage(chatScale: Float, changeChat: (Float) -> Unit, startChat: Boolean, applyApp: (Float) -> Unit) {
    val applied = LocalAppFontScale.current
    var restarting by remember { mutableStateOf(false) }
    var pending by rememberSaveable(applied) { mutableFloatStateOf(applied) }
    // Keep the thumb and preview independent of the DataStore round trip through ChatScreen.
    var dragging by remember { mutableStateOf<Float?>(null) }
    var selected by remember(chatScale) { mutableFloatStateOf(chatScale) }
    fun selectChat(scale: Float) {
        selected = scale
        changeChat(scale)
    }
    val row = ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target?.row
    var chat by rememberSaveable { mutableStateOf(when (row) {
        "settings.dialog.chatTextSize", "settings.eta.presets" -> true
        null -> startChat
        else -> false
    }) }
    val scale = if (chat) dragging ?: selected else pending
    // A short sample should take only its natural height. Keep the track above it and
    // hold the starting height during a drag so a shrinking list can't scroll the thumb.
    val density = LocalDensity.current
    val measuredHeight = remember(chat, density) { mutableIntStateOf(0) }
    var heldHeight by remember(chat, density) { mutableStateOf(0.dp) }
    fun changeDraft(value: Float) {
        if (heldHeight == 0.dp) heldHeight = with(density) { measuredHeight.intValue.toDp() }
        if (chat) dragging = value else pending = value
    }
    SettingsForm {
        part("target", "target") {
            SettingsCardRow {
                TargetGrid(chat, listOf(false to L.components.interactiveUiView.app, true to L.common.chat)) { chat = it }
            }
        }
        if (!chat) part("app", "slider", "settings.dialog.appTextSize", "settings.dialog.reset", "settings.dialog.apply") {
            SettingsCardRow {
                Column(Modifier.padding(16.dp)) {
                    SearchableSetting(SettingsSection.TEXT_SIZE, L.settings.dialog.appTextSize,
                        hint = L.settings.dialog.settingsListsMenusAndDialogsChat, keywords = "font zoom scale bigger smaller") {
                        PercentSlider(L.settings.dialog.appTextSize, pending, AppFontScale.MIN..AppFontScale.MAX, ::changeDraft) {
                            heldHeight = 0.dp
                        }
                    }
                    Text(L.settings.alpha.restart, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                        SearchableSetting(SettingsSection.TEXT_SIZE, L.settings.dialog.reset, keywords = "app text size default") {
                            TextButton({ pending = 1f }, enabled = pending != 1f) { Text(L.settings.dialog.reset) }
                        }
                        SearchableSetting(SettingsSection.TEXT_SIZE, L.settings.dialog.apply, keywords = "app text size restart") {
                            Button({ if (!restarting) { restarting = true; applyApp(pending) } }, enabled = !restarting && pending != applied) { Text(L.settings.dialog.apply) }
                        }
                    }
                }
            }
        } else part("chat", "slider", "settings.dialog.chatTextSize", "settings.eta.presets") {
            SettingsCardRow {
                SearchableSetting(SettingsSection.TEXT_SIZE, L.settings.dialog.chatTextSize,
                    hint = L.settings.dialog.scalesMessagesMarkdownAndCodeBlocks,
                    keywords = "font zoom scale messages bigger smaller replies", jarvis = "chat_font_scale") {
                    Box(Modifier.padding(16.dp)) {
                        PercentSlider(L.settings.dialog.chatTextSize, scale,
                            FontScaleDefaults.CHAT_MIN..FontScaleDefaults.CHAT_MAX, ::changeDraft) {
                            dragging?.let(::selectChat)
                            dragging = null
                            heldHeight = 0.dp
                        }
                    }
                }
                SettingsRule()
                SearchableSetting(SettingsSection.TEXT_SIZE, L.settings.eta.presets, keywords = "chat size small medium large huge") {
                    SettingsChoice(L.settings.eta.presets, scale, listOf(
                        .85f to L.settings.dialog.small, 1f to L.settings.dialog.normal, 1.15f to L.settings.dialog.medium,
                        1.30f to L.settings.dialog.large, 1.50f to L.settings.dialog.huge), L.settings.alpha.custom, ::selectChat)
                }
            }
        }
        part("sample", "sample") {
            SettingsPreview {
                val canvas = if (chat) LocalChatScheme.current.material.surface else MaterialTheme.colorScheme.surface
                Box(Modifier.fillMaxWidth().onSizeChanged { measuredHeight.intValue = it.height }
                    .heightIn(min = heldHeight).background(canvas, RoundedCornerShape(12.dp)).padding(12.dp)) {
                    if (chat) MessageSample(scale) else SampleScale(scale) { AppTextSample() }
                }
            }
        }
    }
}
