package ai.antigem.ui.components

import ai.antigem.i18n.L
import ai.antigem.theme.ChatType
import ai.antigem.theme.LocalUiSurfaceConfig
import ai.antigem.theme.ModernUi
import ai.antigem.ui.chat.ChatHeaderFrame
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults

/** Decode once for zoom, independently of the display bounds. FIT and INEXACT keep
 * smaller rasters at native size and limit a square ARGB_8888 decode to 25 MiB. */
internal fun ImageRequest.Builder.forViewer(): ImageRequest.Builder =
    size(if (ModernUi.economical) 1920 else 2560)
        .scale(Scale.FIT)
        .precision(Precision.INEXACT)

@Composable
internal fun ViewerAction(icon: ImageVector, label: String, band: Backdrop?, onClick: () -> Unit) {
    ChatHeaderButton(onClick, band) {
        Icon(icon, label, Modifier.size(ChatActionIcon), tint = MaterialTheme.colorScheme.onSurface)
    }
}

/** The dialog has a separate window. Sample its image, never the underlying chat
 * or the native video surface. Keep the controls outside the zoom transform. */
@Composable
internal fun MediaViewerFrame(
    title: String,
    background: Color,
    controlsVisible: Boolean,
    onClose: () -> Unit,
    video: Boolean = false,
    actions: @Composable (Backdrop?) -> Unit,
    content: @Composable () -> Unit,
) {
    val visible = controlsVisible || LocalTalkBackOn.current
    val controls = remember { MutableTransitionState(visible) }
    controls.targetState = visible
    val available = ModernUi.effectsAvailable(LocalView.current)
    val page = if (!video && (visible || !controls.isIdle) && ModernUi.effects && available) {
        rememberPane(background)
    } else null
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().capturePage(page).background(background)) { content() }
        AnimatedVisibility(visibleState = controls, enter = fadeIn(), exit = fadeOut()) {
            CompositionLocalProvider(
                LocalChatPage provides page,
                LocalUiSurfaceConfig provides ModernUi.surfaceConfig(available)
            ) {
                ChatHeaderBand { band ->
                    ChatHeaderFrame(
                        modifier = Modifier
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                            .padding(horizontal = GlassTopAppBarDefaults.HorizontalPadding),
                        start = { ViewerAction(Icons.Outlined.Close, L.common.close, band, onClose) },
                        center = {
                            Text(
                                title, style = ChatType.title, color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        },
                        end = { Row { actions(band) } }
                    )
                }
            }
        }
    }
}
