package ai.antigem.ui.components

import ai.antigem.i18n.L
import ai.antigem.data.audio.AudioPlayback
import ai.antigem.data.audio.VoiceNotes
import ai.antigem.data.files.*
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

@Composable
fun VoiceNoteLibrary() {
    val visible by VoiceNotes.library.collectAsState()
    if (!visible) return
    val context = LocalContext.current
    val active by remember { VoiceNotes.active.map { it?.copy(amplitude = 0f) }.distinctUntilChanged() }
        .collectAsState(initial = VoiceNotes.active.value)
    val revision by VoiceNotes.revision.collectAsState()
    var delete by remember { mutableStateOf<File?>(null) }
    val files by produceState(emptyList<File>(), revision, active?.file) {
        val busy = active?.file
        value = withContext(Dispatchers.IO) {
            VoiceNotes.folder(context).listFiles().orEmpty().filter {
                it != busy && it.extension in setOf("m4a", "aac") && it.length() > 0
            }.sortedByDescending { it.lastModified() }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) VoiceNotes.start(context, "library")
    }
    fun close() { VoiceNotes.library.value = false }
    Dialog(onDismissRequest = ::close) {
        Surface(shape = MaterialTheme.shapes.extraLarge) {
            LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text(L.capture.voiceNotes, style = MaterialTheme.typography.titleLarge)
                    Text(L.capture.recordingHint, style = MaterialTheme.typography.bodySmall)
                    val recording = active
                    if (recording == null) {
                        Button({
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
                                VoiceNotes.start(context, "library")
                            else permission.launch(Manifest.permission.RECORD_AUDIO)
                        }) { Text(L.capture.record) }
                    } else if (recording.finishing) LinearProgressIndicator()
                    else {
                        Text(formatAudioDuration(recording.seconds))
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            TextButton({ VoiceNotes.toggle() }) { Text(if (recording.paused) L.components.chatInputBar.resume else L.common.pause) }
                            TextButton({ VoiceNotes.stop() }) { Text(L.common.save) }
                            TextButton({ VoiceNotes.stop(true) }) { Text(L.capture.discard) }
                        }
                    }
                }
                items(files, key = { it.name }) { file ->
                    val uri = remember(file) { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file) }
                    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.medium) {
                        Column(Modifier.padding(10.dp)) {
                            Text(DateFormat.getDateTimeInstance().format(Date(file.lastModified())))
                            if (file.extension == "aac") Text(L.capture.recoverNote)
                            Row(Modifier.horizontalScroll(rememberScrollState())) {
                                TextButton({ AudioPlayback.open(context, uri, file.name); close() }) { Text(L.common.play) }
                                TextButton({
                                    val item = IncomingItem(uri, file.name, if (file.extension == "aac") "audio/aac" else "audio/mp4", file.length())
                                    if (IncomingShare.offerIfFree(listOf(item))) close()
                                    else AppToastHelper.showToast(L.capture.pendingShare, ChatToastType.INFO)
                                }) { Text(L.capture.chooseRecording) }
                                TextButton({ FileOpener.share(context, listOf(uri to file.name))?.let { AppToastHelper.showToast(it, ChatToastType.ERROR) } }) { Text(L.common.share) }
                                TextButton({ delete = file }) { Text(L.common.delete) }
                            }
                        }
                    }
                }
                item { TextButton(::close) { Text(L.common.done) } }
            }
        }
    }
    delete?.let { file ->
        AlertDialog(onDismissRequest = { delete = null }, title = { Text(L.capture.deleteRecording) },
            text = { Text(L.capture.deleteWarning) },
            confirmButton = { TextButton({
                if (!file.delete()) AppToastHelper.showToast(L.capture.deleteFailed, ChatToastType.ERROR)
                VoiceNotes.revision.value++
                delete = null
            }) { Text(L.common.delete) } },
            dismissButton = { TextButton({ delete = null }) { Text(L.common.cancel) } })
    }
}
