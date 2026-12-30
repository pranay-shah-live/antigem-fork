package ai.antigem.ui.components

import ai.antigem.i18n.L
import ai.antigem.data.audio.AudioPlayback
import ai.antigem.data.files.FileOpener
import ai.antigem.data.files.IncomingShare
import ai.antigem.domain.model.ChatAttachment
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun formatAudioDuration(seconds: Int) = String.format("%d:%02d", seconds / 60, seconds % 60)
fun formatAudioMs(ms: Int) = formatAudioDuration(ms.coerceAtLeast(0) / 1000)

@Composable
fun ChatAudioPlayer(attachment: ChatAttachment, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val active by remember(attachment.id) {
        AudioPlayback.state.map { it?.takeIf { row -> row.id == attachment.id }?.playing }.distinctUntilChanged()
    }.collectAsState(initial = null)
    Surface(onClick = {
        if (active == null) AudioPlayback.play(context, attachment) else AudioPlayback.command("toggle")
    }, modifier = modifier, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(if (active == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (active == true) L.common.pause else L.common.play)
            Text(attachment.name, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (attachment.durationSeconds > 0) Text(formatAudioDuration(attachment.durationSeconds))
        }
    }
}

@Composable
fun AudioOverlay() {
    val s by AudioPlayback.state.collectAsState()
    val audio = s ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var expanded by remember(audio.id) { mutableStateOf(false) }
    var y by remember { mutableFloatStateOf(0f) }
    var seeking by remember(audio.id) { mutableStateOf<Float?>(null) }
    BoxWithConstraints(Modifier.fillMaxSize().zIndex(119f).safeDrawingPadding().padding(12.dp)) {
        val limit = constraints.maxHeight
        Surface(onClick = { expanded = !expanded },
            modifier = Modifier.align(Alignment.TopEnd).offset { IntOffset(0, y.toInt().coerceIn(0, (limit - (if (expanded) 168.dp else 52.dp).roundToPx()).coerceAtLeast(0))) }
                .widthIn(max = if (expanded) 390.dp else 196.dp)
                .pointerInput(limit) { detectDragGestures { change, delta ->
                    change.consume()
                    y = (y + delta.y).coerceIn(0f, (limit - 56.dp.toPx()).coerceAtLeast(0f))
                } },
            color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.extraLarge, shadowElevation = 6.dp) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (audio.loading) CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp))
                    else IconButton({ AudioPlayback.command("toggle") }) {
                        Icon(if (audio.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (audio.playing) L.common.pause else L.common.play)
                    }
                    Text(audio.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton({ AudioPlayback.command("close") }) { Icon(Icons.Rounded.Close, L.capture.closePlayer) }
                }
                if (expanded && !audio.loading) {
                    val time = seeking ?: audio.position.toFloat()
                    Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(formatAudioMs(time.toInt()), style = MaterialTheme.typography.labelSmall)
                        Slider(time.coerceAtMost(audio.duration.toFloat()), { seeking = it }, Modifier.weight(1f),
                            enabled = audio.duration > 0, valueRange = 0f..audio.duration.coerceAtLeast(1).toFloat(),
                            onValueChangeFinished = { seeking?.let { AudioPlayback.command("seek", it.toInt()) }; seeking = null })
                        Text(formatAudioMs(audio.duration), style = MaterialTheme.typography.labelSmall)
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        TextButton({ AudioPlayback.command("back") }) { Text("−10 s") }
                        TextButton({ AudioPlayback.command("forward") }) { Text("+10 s") }
                        TextButton({ AudioPlayback.command("speed") }, enabled = audio.playing) { Text("${audio.speed}×") }
                        audio.uri?.let { uri ->
                            fun share(prompt: String) {
                                scope.launch {
                                    val item = withContext(Dispatchers.IO) { IncomingShare.describe(context, uri, "audio/*") }
                                    val files = if (prompt.isEmpty()) listOf(item) else listOf(item, IncomingShare.textItem(prompt, null))
                                    if (!IncomingShare.offerIfFree(files)) {
                                        AppToastHelper.showToast(L.capture.pendingShare, ChatToastType.INFO)
                                        return@launch
                                    }
                                    context.startActivity(android.content.Intent(context, ai.antigem.MainActivity::class.java))
                                }
                            }
                            TextButton({ share("") }) { Text(L.capture.askAi) }
                            TextButton({ share("Transcribe this audio. Mark unclear passages and include timestamps.") }) { Text(L.components.chatInputBar.transcribe) }
                            TextButton({ FileOpener.view(context, uri, audio.name, true)?.let {
                                AppToastHelper.showToast(it, ChatToastType.ERROR)
                            } }) { Text(L.capture.openExternal) }
                        }
                    }
                }
            }
        }
    }
}
