package ai.antigem.ui.components

import ai.antigem.i18n.L
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttachmentSelectorBottomSheet(
    onPickImage: () -> Unit,
    onTakePhoto: () -> Unit,
    onPickFile: () -> Unit,
    onPickFromFiles: () -> Unit,
    onDismiss: () -> Unit
) {
    ChatPickerSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text(
                L.components.attachmentSelectorBottom.addToChat,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp).semantics { heading() }
            )
            AttachmentActions(onPickImage, onTakePhoto, onPickFile, onPickFromFiles, onDismiss)
        }
    }
}

@Composable
internal fun AttachmentActions(
    onPickImage: () -> Unit,
    onTakePhoto: () -> Unit,
    onPickFile: () -> Unit,
    onPickFromFiles: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    fun pick(action: () -> Unit) {
        onDismiss()
        action()
    }
    ChatMenuRow(L.components.attachmentSelectorBottom.cameraPhoto, Icons.Outlined.PhotoCamera) { pick(onTakePhoto) }
    ChatMenuRow(L.components.attachmentSelectorBottom.photoImage, Icons.Outlined.Image) { pick(onPickImage) }
    ChatMenuRow(L.components.attachmentSelectorBottom.documentFile, Icons.Outlined.Description) { pick(onPickFile) }
    ChatMenuRow(L.capture.outbox, Icons.Outlined.Description) { pick { showOutbox.value = true } }
    ChatMenuRow(L.capture.presetList, Icons.Outlined.Description) { pick {
        ai.antigem.ui.chat.ChatPresets.request.value = ai.antigem.ui.chat.PresetRequest()
    } }
    ChatMenuRow(L.capture.quickActions, Icons.Outlined.Folder) { pick {
        context.startActivity(ai.antigem.ui.homescreen.QuickCapture.intent(context))
    } }
    ChatMenuRow(L.capture.voiceNotes, Icons.Outlined.Mic) { pick { ai.antigem.data.audio.VoiceNotes.library.value = true } }
    ChatMenuRow(L.components.attachmentSelectorBottom.fromFiles, Icons.Outlined.Folder) { pick(onPickFromFiles) }
}
