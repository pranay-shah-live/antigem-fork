package ai.antigem.ui.settings.chat

import ai.antigem.i18n.L
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.search.searchableSetting
import ai.antigem.theme.EtaSurface
import ai.antigem.theme.LocalChatScheme
import ai.antigem.theme.LocalUiSurfaceConfig
import ai.antigem.ui.components.ChatSurface
import ai.antigem.ui.components.LocalChatPage
import ai.antigem.ui.components.LocalTalkBackOn
import ai.antigem.ui.components.capturePage
import ai.antigem.ui.components.chatGlass
import ai.antigem.ui.components.composerPanel
import ai.antigem.ui.components.rememberPane
import ai.antigem.ui.settings.LocalSettingsReady
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import ai.antigem.ui.chat.jumpPlacement
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.icon.MiuixIcons
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.data.preferences.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.alpha
import top.yukonga.miuix.kmp.icon.symbol.ArrowDown
import kotlin.math.roundToInt

private fun formatJumpDelay(delayMs: Long): String = when {
    delayMs <= 0L -> L.common.never
    delayMs % 1000L == 0L -> L.settings.chrootSettingsScreens.ageSeconds(delayMs / 1000L)
    else -> L.settings.chrootSettingsScreens.ageSeconds(delayMs / 1000.0)
}

@Composable
internal fun JumpButtonPage(onDismiss: () -> Unit) {
    val config by JumpButtonSetting.config.collectAsState()
    ai.antigem.ui.settings.search.searchDependency(
        config.position == JumpButtonPosition.CENTER,
        "settings.dialog.jumpButtonPosition", L.settings.dialog.jumpButtonPosition
    ) { it == "settings.personal.edge" }
    var previewIdle by remember(config.idleDelayMs) { mutableStateOf(false) }
    // ChatJumpButton never dims while touch exploration is active.
    val talkBack = LocalTalkBackOn.current
    val idleFadeActive = !talkBack && config.idleOpacity < 1f && config.idleDelayMs > 0L
    // Freeze only the controls that take up space. Opacity and the saved value still update
    // continuously when a drag crosses Never or 100%, even in the pinned layout.
    var dragStart by remember { mutableStateOf<JumpButtonConfig?>(null) }
    val layout = dragStart ?: config
    val showTrial = !talkBack && layout.idleOpacity < 1f && layout.idleDelayMs > 0L
    val effectivePreviewIdle = previewIdle && idleFadeActive
    val previewAlpha by animateFloatAsState(
        targetValue = if (effectivePreviewIdle) config.idleOpacity else 1f,
        animationSpec = tween(if (effectivePreviewIdle) 220 else 90),
        label = "Jump preview alpha"
    )
    val defaultConfig = remember { JumpButtonConfig() }

    var trial by remember(config) { mutableStateOf(false) }
    val ready = LocalSettingsReady.current
    LaunchedEffect(trial, ready, idleFadeActive) {
        if (!ready) dragStart = null
        if (!idleFadeActive || !ready) {
            trial = false
            previewIdle = false
        } else if (trial) {
            previewIdle = false
            kotlinx.coroutines.delay(config.idleDelayMs)
            previewIdle = true
            kotlinx.coroutines.delay(1000)
            previewIdle = false
            trial = false
        }
    }
    ai.antigem.ui.settings.search.searchDependency(!idleFadeActive, "settings.dialog.jumpButtonFadeAfter",
        L.settings.dialog.jumpButtonFadeAfter) { it == "settings.alpha.tryFade" }
    val preview: @Composable () -> Unit = {
        SettingsCardRow {
            SettingsActions(Modifier.fillMaxWidth().padding(end = 8.dp), Arrangement.SpaceBetween) {
                SettingsGroupLabel(L.settings.dialog.livePreview)
                if (showTrial) SearchableSetting(SettingsSection.CHAT_JUMP, L.settings.alpha.tryFade) {
                    TextButton({ trial = true }, enabled = idleFadeActive && !trial) { Text(L.settings.alpha.tryFade) }
                }
            }
            SearchableSetting(SettingsSection.CHAT_JUMP, L.settings.dialog.livePreview) {
                Box(Modifier.padding(horizontal = 16.dp).padding(bottom = if (showTrial) 0.dp else 12.dp)) {
                    EtaSurface(LocalChatScheme.current) {
                        JumpDiagram(config, previewAlpha, live = true)
                    }
                }
            }
            if (showTrial) TargetGrid(effectivePreviewIdle,
                listOf(false to L.common.active, true to L.settings.dialog.jumpButtonIdle), enabled = idleFadeActive) {
                trial = false
                previewIdle = it
            }
        }
    }
    val controls: @Composable () -> Unit = {
        SettingsCardRow {
            SearchableSetting(SettingsSection.CHAT_JUMP, L.settings.dialog.jumpButtonPosition) {
                Column {
                    SettingsGroupLabel(L.settings.dialog.jumpButtonPosition)
                    val choices = listOf(JumpButtonPosition.LEFT to L.settings.dialog.jumpButtonLeft,
                        JumpButtonPosition.CENTER to L.settings.dialog.jumpButtonCenter,
                        JumpButtonPosition.RIGHT to L.settings.dialog.jumpButtonRight)
                    TargetGrid(config.position, if (LocalLayoutDirection.current == LayoutDirection.Rtl) choices.reversed() else choices) {
                        JumpButtonSetting.update(config.copy(position = it))
                    }
                }
            }
            SettingsRule()
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                if (config.position != JumpButtonPosition.CENTER) {
                    val sideLabel = if (config.position == JumpButtonPosition.LEFT) {
                        L.settings.dialog.jumpButtonFromLeftEdge
                    } else {
                        L.settings.dialog.jumpButtonFromRightEdge
                    }
                    JumpSliderControl(
                        modifier = Modifier.searchableSetting(SettingsSection.CHAT_JUMP, L.settings.personal.edge, keywords = "left right"),
                        label = L.settings.personal.edge + " · " + sideLabel,
                        format = { L.settings.shell.distance(it.roundToInt()) },
                        value = config.sideOffsetDp.toFloat(),
                        valueRange = 0f..48f,
                        steps = 23,
                        onValueChange = { v ->
                            val snapped = ((v / 2f).roundToInt() * 2).coerceIn(0, 48)
                            JumpButtonSetting.update(config.copy(sideOffsetDp = snapped))
                        }
                    )
                }

                if (config.position != JumpButtonPosition.CENTER) SettingsRule(0.dp)
                // Height above input (0..48 dp, 2 dp steps)
                JumpSliderControl(
                    modifier = Modifier.searchableSetting(SettingsSection.CHAT_JUMP, L.settings.dialog.jumpButtonBottomGap),
                    label = L.settings.dialog.jumpButtonBottomGap,
                    format = { L.settings.shell.distance(it.roundToInt()) },
                    value = config.bottomOffsetDp.toFloat(),
                    valueRange = 0f..48f,
                    steps = 23,
                    onValueChange = { v ->
                        val snapped = ((v / 2f).roundToInt() * 2).coerceIn(0, 48)
                        JumpButtonSetting.update(config.copy(bottomOffsetDp = snapped))
                    }
                )
            }
        }
        SettingsCardRow {
            SettingsGroupLabel(L.settings.alpha.visibility)
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                JumpSliderControl(
                    modifier = Modifier.searchableSetting(SettingsSection.CHAT_JUMP, L.settings.dialog.jumpButtonBackgroundOpacity),
                    label = L.settings.dialog.jumpButtonBackgroundOpacity,
                    format = { L.settings.shell.percent((it * 100).roundToInt()) },
                    value = config.defaultOpacity,
                    valueRange = 0.5f..1f,
                    steps = 9,
                    onValueChange = { v ->
                        previewIdle = false
                        val snapped = ((v * 20f).roundToInt() / 20f).coerceIn(0.5f, 1f)
                        JumpButtonSetting.update(config.copy(defaultOpacity = snapped))
                    }
                )

                SettingsRule(0.dp)
                // Idle opacity (25%..100%, 5% steps)
                JumpSliderControl(
                    modifier = Modifier.searchableSetting(SettingsSection.CHAT_JUMP, L.settings.dialog.jumpButtonIdleOpacity),
                    label = L.settings.dialog.jumpButtonIdleOpacity,
                    format = { L.settings.shell.percent((it * 100).roundToInt()) },
                    value = config.idleOpacity,
                    valueRange = 0.25f..1f,
                    steps = 14,
                    onFinished = { dragStart = null },
                    onValueChange = { v ->
                        if (dragStart == null) dragStart = config
                        val snapped = ((v * 20f).roundToInt() / 20f).coerceIn(0.25f, 1f)
                        previewIdle = snapped < 1f && config.idleDelayMs > 0L
                        JumpButtonSetting.update(config.copy(idleOpacity = snapped))
                    }
                )

                SettingsRule(0.dp)
                // Fade after delay (0 = Never, 0.5s..10s in 0.5s steps)
                if (talkBack || layout.idleOpacity >= 1f) Text(
                    if (talkBack) L.settings.personal.noFadeTalkBack else L.settings.alpha.fadeReason,
                    Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val delayHalfSeconds = (config.idleDelayMs / 500L).toInt().coerceIn(0, 20)
                JumpSliderControl(
                    modifier = Modifier.searchableSetting(SettingsSection.CHAT_JUMP, L.settings.dialog.jumpButtonFadeAfter),
                    label = L.settings.dialog.jumpButtonFadeAfter,
                    format = { formatJumpDelay(it.roundToInt() * 500L) },
                    value = delayHalfSeconds.toFloat(),
                    valueRange = 0f..20f,
                    steps = 19,
                    onFinished = { dragStart = null },
                    onValueChange = { v ->
                        if (dragStart == null) dragStart = config
                        val units = v.roundToInt().coerceIn(0, 20)
                        val ms = units * 500L
                        if (ms == 0L) previewIdle = false
                        JumpButtonSetting.update(config.copy(idleDelayMs = ms))
                    }
                )
            }
        }
        SettingsCardRow {
            SettingsActions(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.SpaceBetween) {
                TextButton({ previewIdle = false; JumpButtonSetting.reset() },
                    modifier = Modifier.searchableSetting(SettingsSection.CHAT_JUMP, L.settings.dialog.reset),
                    enabled = config != defaultConfig) { Text(L.settings.dialog.reset) }
                TextButton(onDismiss, Modifier.searchableSetting(SettingsSection.CHAT_JUMP, L.common.done)) { Text(L.common.done) }
            }
        }
    }
    val scroll = rememberScrollState()
    // Pin only when there is room for both the example and the focused control.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
        val system = WindowInsets.safeDrawing.asPaddingValues()
        val height = maxHeight - system.calculateTopPadding() - system.calculateBottomPadding()
        if (height >= 620.dp && maxWidth >= 320.dp && scale <= 1.3f) {
            Column(Modifier.fillMaxSize().padding(settingsPadding(scroll, true))) {
                preview()
                Spacer(Modifier.height(SettingsGap))
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll),
                    verticalArrangement = Arrangement.spacedBy(SettingsGap)) { controls() }
            }
        } else {
            Column(Modifier.fillMaxSize().settingsScroll(scroll).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(SettingsGap)) {
                preview()
                controls()
            }
        }
    }
}

internal fun jumpDescription(config: JumpButtonConfig): String {
    val position = when (config.position) {
        JumpButtonPosition.LEFT -> L.settings.dialog.jumpButtonFromLeftEdge
        JumpButtonPosition.RIGHT -> L.settings.dialog.jumpButtonFromRightEdge
        JumpButtonPosition.CENTER -> L.settings.dialog.jumpButtonCenter
    }
    return listOfNotNull(L.chat.screen.jumpToBottom, position,
        if (config.position == JumpButtonPosition.CENTER) null else L.settings.shell.distance(config.sideOffsetDp),
        L.settings.dialog.jumpButtonBottomGap + " " + L.settings.shell.distance(config.bottomOffsetDp),
        L.settings.dialog.jumpButtonBackgroundOpacity + " " + L.settings.shell.percent((config.defaultOpacity * 100).roundToInt())
    ).joinToString(", ")
}

@Composable
internal fun JumpDiagram(
    config: JumpButtonConfig, opacity: Float, live: Boolean = false,
    overlay: @Composable BoxScope.() -> Unit = {}
) {
    val c = MaterialTheme.colorScheme
    val description = jumpDescription(config)
    var visible by remember { mutableStateOf(false) }
    val track = if (live) Modifier.onGloballyPositioned { visible = !it.boundsInWindow().isEmpty } else Modifier
    val page = if (live && visible && LocalSettingsReady.current && LocalUiSurfaceConfig.current.live)
        rememberPane(c.surface) else null
    Column(Modifier.fillMaxWidth().then(track).clip(RoundedCornerShape(14.dp)).background(c.surface)
        .clearAndSetSemantics { contentDescription = description }) {
        Box(Modifier.fillMaxWidth().height(94.dp)) {
            // Only the silhouettes are sampled. The arrow must never sample itself or the Settings page.
            ChatSilhouettes(Modifier.matchParentSize().capturePage(page))
            CompositionLocalProvider(LocalChatPage provides page) {
                Box(Modifier.align(Alignment.BottomStart).jumpPlacement(config)
                    .padding(bottom = config.bottomOffsetDp.dp).size(40.dp).alpha(opacity)
                    .chatGlass(CircleShape, ChatSurface.FLOATING, config.defaultOpacity),
                    contentAlignment = Alignment.Center) {
                    Icon(rememberSymbolPainter(MiuixIcons.Symbol.ArrowDown), null, Modifier.size(18.dp),
                        tint = c.onSurface.copy(alpha = .85f))
                }
            }
            overlay()
        }
        if (live) CompositionLocalProvider(LocalChatPage provides null) {
            Spacer(Modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(bottom = 8.dp).height(18.dp)
                .composerPanel(voice = false, cancelling = false))
        }
    }
}

@Composable
private fun JumpSliderControl(modifier: Modifier, label: String, format: (Float) -> String, value: Float,
    valueRange: ClosedFloatingPointRange<Float>, steps: Int, onFinished: (() -> Unit)? = null,
    onValueChange: (Float) -> Unit) {
    Box(modifier) {
        SettingsSlider(label, value, valueRange, steps, format, onValueChange, onFinished = onFinished,
            adjustment = (valueRange.endInclusive - valueRange.start) / (steps + 1))
    }
}

@Composable
internal fun ChatSilhouettes(modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    Column(modifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Spacer(Modifier.align(Alignment.End).fillMaxWidth(.45f).height(22.dp)
            .background(c.surfaceContainerHigh, RoundedCornerShape(11.dp, 11.dp, 2.dp, 11.dp)))
        listOf(.87f, .68f, .42f).forEach {
            Spacer(Modifier.fillMaxWidth(it).height(6.dp).background(c.onSurface.copy(.15f), CircleShape))
        }
    }
}
