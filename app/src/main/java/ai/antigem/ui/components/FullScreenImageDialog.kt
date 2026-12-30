package ai.antigem.ui.components

import ai.antigem.data.remote.HubMediaResolver
import ai.antigem.i18n.L
import ai.antigem.theme.AppColors
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest

@Composable
fun FullScreenImageDialog(
    imageUrl: String,
    title: String = "",
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val dialogSnackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val finalUri = chatImageSource(imageUrl).orEmpty()
    val request = remember(context, finalUri) {
        if (finalUri.isBlank()) null else {
            val key = if (finalUri.startsWith("data:")) null else HubMediaResolver.normalizeKey(finalUri).ifBlank { null }
            ImageRequest.Builder(context)
                .chatData(finalUri)
                .memoryCacheKey(key)
                .setHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36 AntiGem/1.0")
                .decoderFactory(SvgDecoder.Factory())
                .forViewer()
                .crossfade(false)
                .build()
        }
    }
    var scale by remember(finalUri) { mutableFloatStateOf(1f) }
    var offset by remember(finalUri) { mutableStateOf(Offset.Zero) }
    var controlsVisible by remember(finalUri) { mutableStateOf(true) }
    val zoomed by remember(finalUri) { derivedStateOf { scale != 1f } }
    fun resetZoom() {
        scale = 1f
        offset = Offset.Zero
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(Modifier.fillMaxSize()) {
            MediaViewerFrame(
                title = title.ifBlank { L.components.fullScreenImage.imageViewer },
                background = AppColors.terminalBg.copy(alpha = 0.96f),
                controlsVisible = controlsVisible,
                onClose = onDismiss,
                actions = { band ->
                    if (zoomed) {
                        ViewerAction(Icons.Outlined.FitScreen, L.components.fullScreenImage.resetZoom, band) { resetZoom() }
                    }
                    ViewerAction(Icons.Outlined.Download, L.common.download, band) {
                        ImageDownloadHelper.downloadImage(
                            context = context,
                            imageSource = finalUri,
                            title = title,
                            coroutineScope = coroutineScope,
                            snackbarHostState = dialogSnackbarHostState
                        )
                    }
                }
            ) {
                Box(
                    Modifier.fillMaxSize()
                        .pointerInput(finalUri) {
                            detectTapGestures(
                                onTap = { controlsVisible = !controlsVisible },
                                onDoubleTap = {
                                    if (scale > 1.2f) resetZoom() else scale = 2.5f
                                }
                            )
                        }
                        .pointerInput(finalUri) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                scale = (scale * zoom).coerceIn(0.8f, 5f)
                                offset = if (scale <= 1f) Offset.Zero else offset + pan
                            }
                        }
                ) {
                    if (request != null) {
                        AsyncImage(
                            model = request,
                            contentDescription = title,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(16.dp).graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                            }
                        )
                    }
                }
            }
            SnackbarHost(
                hostState = dialogSnackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp)
            )
        }
    }
}
