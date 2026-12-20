package ai.antigem.ui.components

import ai.antigem.AppViewMode
import ai.antigem.theme.ModernUi
import ai.antigem.theme.isAppInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.*
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.blur.*
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.*

/** Each window owns the finished scene. Each scrolling pane owns a separate page. */
internal val LocalChatLive = compositionLocalOf { false }
internal val LocalChatPage = compositionLocalOf<ChatBackdrop?> { null }
internal val LocalChatScene = compositionLocalOf<ChatBackdrop?> { null }
internal val LocalChatOverlays = staticCompositionLocalOf<ChatOverlays?> { null }
internal val LocalChatKey = compositionLocalOf<String?> { null }

/** A TextureView or WebView may be rendered independently of Compose. A consumer over
 * one of those slots gets the pane color instead of an empty or stale texture. */
internal class ChatBackdrop(
    val source: LayerBackdrop,
    private val surface: Color,
    val nativeSlots: MutableMap<Any, Rect>
) : Backdrop by source {
    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
        downscaleFactor: Float
    ) {
        if (coordinates == null || !coordinates.isAttached || source.backdropCoordinates == null) {
            drawRect(surface)
            return
        }
        if (nativeSlots.isNotEmpty()) {
            val area = coordinates.boundsInWindow()
            if (nativeSlots.values.any { it.overlaps(area) }) {
                drawRect(surface)
                return
            }
        }
        with(source) { drawBackdrop(density, coordinates, layerBlock, downscaleFactor) }
    }
}

@Composable
internal fun rememberPane(surface: Color, page: ChatBackdrop? = null): ChatBackdrop {
    val layer = rememberLayerBackdrop(backgroundColor = surface)
    val slots = page?.nativeSlots ?: remember { mutableStateMapOf<Any, Rect>() }
    return remember(layer, surface, page) { ChatBackdrop(layer, surface, slots) }
}

/** The two floating navigation controls live above the pages. Share the
 * visible pane's source, never a capture containing either floating control. */
internal class NavigationGlass(val mode: AppViewMode, val page: ChatBackdrop?) {
    var chat by mutableStateOf<ChatBackdrop?>(null)
    var historyVisible by mutableStateOf(false)
    val backdrop get() = if (mode == AppViewMode.CHAT) chat.takeUnless { historyVisible } else page
}

internal val LocalNavigationGlass = compositionLocalOf<NavigationGlass?> { null }

@Composable
internal fun rememberNavigationGlass(mode: AppViewMode, overview: Boolean): NavigationGlass? {
    if (overview || mode == AppViewMode.PRIVATE_SPACE ||
        !ModernUi.effects || !ModernUi.effectsAvailable(LocalView.current)) return null
    // Chat records its content. History is always solid. Native editors, terminals
    // and WebViews use a themed backing rather than sampling a different layer.
    val page = when (mode) {
        AppViewMode.CHAT, AppViewMode.IDE, AppViewMode.TERMINAL, AppViewMode.BROWSER -> null
        else -> key(mode) { rememberPane(MaterialTheme.colorScheme.surface) }
    }
    return remember(mode, page) { NavigationGlass(mode, page) }
}

// Button material adapted from Mangi-11/Eta 0fbbd4b, ConversationPaneChrome.kt.
// Keep the original gesture owner for drag, double-tap and position locking.
@Composable
internal fun Modifier.navigationPillGlass(shape: CornerBasedShape, page: ChatBackdrop?): Modifier {
    if (page == null) {
        val colors = MaterialTheme.colorScheme
        return background(colors.surfaceContainer, shape)
            .border(.5.dp, colors.outline.copy(alpha = .5f), shape)
    }
    val lens = remember(shape) {
        GlassShape(shape.topStart, shape.topEnd, shape.bottomEnd, shape.bottomStart, smoothing = 0f)
    }
    return glassPanel(
        backdrop = page, shape = lens, style = GlassDefaults.style(isAppInDarkTheme()),
        material = GlassTopAppBarDefaults.buttonMaterial().adjustBlur(),
        stroke = GlassTopAppBarDefaults.buttonStroke(),
        shadow = GlassShadows.Regular, shading = false
    )
}

@Composable
internal fun Modifier.nativeChatContent(): Modifier {
    val pane = LocalChatPage.current ?: return this
    val slot = remember { Any() }
    DisposableEffect(pane, slot) { onDispose { pane.nativeSlots.remove(slot) } }
    return onGloballyPositioned { coordinates ->
        val rect = if (coordinates.isAttached) coordinates.boundsInWindow() else Rect.Zero
        if (rect.isEmpty) pane.nativeSlots.remove(slot) else pane.nativeSlots[slot] = rect
    }
}

@Composable
internal fun ChatWindow(
    visible: Boolean,
    pageVisible: Boolean,
    conversation: String,
    agent: ai.antigem.domain.model.AgentKind,
    content: @Composable BoxScope.() -> Unit
) {
    val overlays = remember { ChatOverlays() }
    val view = LocalView.current
    val live = visible && ModernUi.effects && ModernUi.effectsAvailable(view)
    val surface = MaterialTheme.colorScheme.surface
    LaunchedEffect(visible) { if (!visible) overlays.menu?.dismiss() }
    val page = if (live && pageVisible) key(conversation) { rememberPane(surface) } else null
    val navigation = LocalNavigationGlass.current
    if (navigation?.mode == AppViewMode.CHAT && page != null) {
        DisposableEffect(navigation, page) {
            navigation.chat = page
            onDispose { if (navigation.chat === page) navigation.chat = null }
        }
    }
    // Unlike an arbitrary draw observer, these consumers have an explicit lifetime. Hold the
    // scene for a short handoff between panels, with no timer while idle or effects are off.
    val demand = overlays.menu?.let { it.kind != ChatMenuKind.History } == true || overlays.sheets > 0
    val scene = if (live) {
        var retained by remember { mutableStateOf(false) }
        LaunchedEffect(demand) {
            if (!demand && retained) delay(350)
            retained = demand
        }
        if (demand || retained) rememberPane(surface, page) else null
    } else null
    CompositionLocalProvider(
        LocalChatOverlays provides overlays,
        LocalChatLive provides live,
        LocalChatKey provides conversation,
        LocalChatPage provides page,
        LocalChatScene provides scene
    ) {
        Box(
            Modifier.fillMaxSize().background(surface).onPreviewKeyEvent(overlays::onKey)
                .onGloballyPositioned { coordinates ->
                    // The activities handle rotation in place. Read the laid-out window
                    // before safe padding, even when there isn't a menu on screen.
                    val decor = view.rootView
                    overlays.windowSize = if (decor.width > 0 && decor.height > 0)
                        IntSize(decor.width, decor.height) else coordinates.size
                }
        ) {
            Box(
                Modifier.fillMaxSize().capturePage(scene).background(surface)
                    .hiddenWhileOffscreen(overlays.menu == null)
            ) {
                ProvideComposerChoices(agent) { content() }
            }
            if (visible) ChatMenuHost(overlays, scene)
        }
    }
}

@Composable
internal fun ChatHeaderBand(content: @Composable (Backdrop?) -> Unit) {
    // Eta HomeTopBar samples the already softened band for the buttons. Its own
    // underlay comes from the page, never from the controls or the popup scene.
    val page = LocalChatPage.current
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val band = if (page == null) null else key(page) {
        rememberLayerBackdrop(onDrawUnderlay = {
            with(page) {
                drawBackdrop(this@rememberLayerBackdrop, coordinates?.takeIf { it.isAttached })
            }
        })
    }
    val capture = if (band == null) Modifier else Modifier
        .onGloballyPositioned { coordinates = it }
        .layerBackdrop(band)
    Box {
        ChatBand(capture)
        content(band)
    }
}

internal fun Modifier.capturePage(page: ChatBackdrop?): Modifier =
    if (page == null) this else clipToBounds().layerBackdrop(page.source)

/** Part of the header fade drawn below the measured bar, over the chat viewport. */
@Composable
internal fun chatHeaderOverhang() =
    if (LocalChatPage.current == null) GlassTopAppBarDefaults.BandOverhang else 20.dp

@Composable
private fun BoxScope.ChatBand(capture: Modifier) {
    val surface = MaterialTheme.colorScheme.surface
    val page = LocalChatPage.current
    val overhang = chatHeaderOverhang()
    val paint = if (page == null) {
        // Without progressive blur, the feed would be legible through the project
        // and title. Keep the entire measured header opaque and fade only below it.
        Modifier.drawWithCache {
            val fade = Brush.verticalGradient(
                colors = listOf(surface, surface.copy(alpha = 0f)),
                startY = (size.height - overhang.roundToPx()).coerceAtLeast(0f),
                endY = size.height
            )
            onDrawBehind { drawRect(fade) }
        }
    } else {
        val gradient = remember(surface) { Brush.verticalGradient(
            0f to surface.copy(alpha = .50f), .25f to surface.copy(alpha = .44f),
            .50f to surface.copy(alpha = .32f), .75f to surface.copy(alpha = .16f),
            .90f to surface.copy(alpha = .05f), 1f to surface.copy(alpha = 0f)
        ) }
        val tint = remember(surface) { listOf(BlendColorEntry(surface.copy(alpha = .20f))) }
        Modifier.progressiveTextureBlur(
            backdrop = page, shape = RectangleShape, blurRadius = GlassTopAppBarDefaults.ProgressiveBlurRadius.value * ModernUi.strength.factor,
            gradient = ProgressiveBlur.Top.copy(curve = .25f),
            colors = BlurDefaults.blurColors(blendColors = tint)
        ).background(gradient)
    }
    Spacer(Modifier.matchParentSize().layout { measurable, constraints ->
        val extra = overhang.roundToPx()
        val band = measurable.measure(Constraints.fixed(constraints.maxWidth, constraints.maxHeight + extra))
        layout(band.width, constraints.maxHeight) { band.place(0, 0) }
    }.then(capture).then(paint))
}

@Composable
internal fun Modifier.livePanel(page: ChatBackdrop, shape: CornerBasedShape, opacity: Float = 1f, strength: ModernUi.Strength = ModernUi.strength, popup: Boolean = false): Modifier {
    val dark = isAppInDarkTheme()
    val outline = remember(shape) {
        GlassShape(shape.topStart, shape.topEnd, shape.bottomEnd, shape.bottomStart, smoothing = 0f)
    }
    return glassPanel(
        backdrop = page, shape = outline, style = GlassDefaults.style(dark), alpha = opacity,
        material = (if (popup) GlassMaterials.popupViewGlass(dark) else GlassMaterials.puredThinGlass(dark)).adjustBlur(strength),
        stroke = GlassEdgeStrokes.forTheme(dark, GlassEdgeStrokes.SmallLight, GlassEdgeStrokes.SmallDark),
        shadow = GlassShadows.Regular, shading = false
    )
}

internal fun GlassMaterial.adjustBlur(level: ModernUi.Strength = ModernUi.strength): GlassMaterial =
    if (level == ModernUi.Strength.STANDARD) this else copy(blurRadius = blurRadius * level.factor)
