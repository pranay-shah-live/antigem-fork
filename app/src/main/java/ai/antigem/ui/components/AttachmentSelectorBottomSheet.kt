package ai.antigem.ui.components

import ai.antigem.data.audio.VoiceNotes
import ai.antigem.i18n.L
import ai.antigem.ui.chat.ChatPresets
import ai.antigem.ui.chat.PresetRequest
import ai.antigem.ui.homescreen.QuickCapture
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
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
    val context = LocalContext.current
    val labels = L.components.attachmentSelectorBottom
    fun pick(action: () -> Unit) {
        onDismiss()
        action()
    }
    ChatPickerSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = 14.dp, end = 14.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                IconButton(onDismiss, Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.Outlined.Close, L.common.close)
                }
                Text(labels.addToChat, Modifier.padding(horizontal = 48.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AttachmentTile(labels.cameraPhoto, Icons.Outlined.PhotoCamera) { pick(onTakePhoto) }
                AttachmentTile(labels.photoImage, Icons.Outlined.PhotoLibrary) { pick(onPickImage) }
                AttachmentTile(labels.documentFile, Icons.Outlined.UploadFile) { pick(onPickFile) }
            }
            AttachmentGroup {
                AttachmentRow(labels.fromFiles, Icons.Outlined.FolderOpen) { pick(onPickFromFiles) }
                AttachmentDivider()
                AttachmentRow(L.capture.voiceNotes, Icons.Outlined.Mic) { pick { VoiceNotes.library.value = true } }
            }
            AttachmentGroup {
                AttachmentRow(L.capture.presetList, Icons.Outlined.Bookmarks) {
                    pick { ChatPresets.request.value = PresetRequest() }
                }
                AttachmentDivider()
                AttachmentRow(L.capture.outbox, Icons.Outlined.CloudOff) { pick { showOutbox.value = true } }
                AttachmentDivider()
                AttachmentRow(L.capture.quickActions, Icons.Outlined.Bolt) {
                    pick { context.startActivity(QuickCapture.intent(context)) }
                }
            }
        }
    }
}

@Composable
private fun AttachmentGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = RoundedCornerShape(18.dp)) {
        Column(content = content)
    }
}

@Composable
private fun AttachmentDivider() {
    HorizontalDivider(Modifier.padding(start = 64.dp), thickness = .5.dp,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .12f))
}

@Composable
private fun AttachmentIcon(icon: ImageVector) {
    Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = .085f), CircleShape),
        contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(24.dp))
    }
}

@Composable
private fun RowScope.AttachmentTile(label: String, icon: ImageVector, action: () -> Unit) {
    Surface(onClick = action, modifier = Modifier.weight(1f).fillMaxHeight(),
        shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Column(Modifier.heightIn(min = 104.dp).padding(horizontal = 4.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterVertically)) {
            AttachmentIcon(icon)
            Text(label, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun AttachmentRow(label: String, icon: ImageVector, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = action)
        .heightIn(min = 60.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AttachmentIcon(icon)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
