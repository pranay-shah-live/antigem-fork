package ai.antigem.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.antigem.data.local.LocalPtySession
import ai.antigem.ui.components.LocalTerminalContent
import ai.antigem.ui.components.LocalTalkBackOn
import ai.antigem.ui.components.SelectTextSheet
import ai.antigem.ui.components.readableTranscript
import ai.antigem.i18n.L

// The terminal emulator can own only one view at a time, including across Settings windows.
private var terminalOwner by mutableStateOf<Any?>(null)

/** One attachment for the lifetime of a visible setup terminal. Hiding it never stops the shell. */
@Composable
internal fun SetupPtyDialog(
    session: LocalPtySession, title: String, status: String? = null, error: Boolean = false,
    onDismiss: () -> Unit, showProgress: Boolean = false,
    actions: @Composable RowScope.() -> Unit
) {
    val owner = remember(session) { Any() }
    val current = terminalOwner
    DisposableEffect(owner, current == null || current === owner) {
        if (terminalOwner == null) terminalOwner = owner
        onDispose { if (terminalOwner === owner) terminalOwner = null }
    }
    if (current !== owner) return
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false
        )
    ) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(title,
                    Modifier.weight(1f), fontWeight = FontWeight.Medium, fontSize = 14.sp)
                actions()
                IconButton(onClick = onDismiss) {
                    if (showProgress) Icon(Icons.Default.Remove, L.settings.terminal.minimizeUpdate)
                    else Icon(Icons.Default.Close, L.common.close)
                }
            }
            if (status != null) {
                var compact by remember(session) { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!compact) {
                        Text(status, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                            fontSize = 13.sp, lineHeight = 18.sp,
                            color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(onClick = { compact = !compact }) { Text(if (compact) L.common.show else L.common.hide) }
                }
            }
            if (LocalTalkBackOn.current) {
                var transcript by remember(session) { mutableStateOf<String?>(null) }
                TextButton(
                    onClick = { transcript = session.terminalSession.readableTranscript() },
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) { Text(L.components.a11y.readTerminalOutput) }
                transcript?.let {
                    SelectTextSheet(it, onDismiss = { transcript = null }, title = L.components.a11y.terminalOutput, plainText = true)
                }
            }
            if (showProgress) LinearProgressIndicator(Modifier.fillMaxWidth())
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LocalTerminalContent(
                    onClose = onDismiss,
                    customSession = session,
                    showFloatingPill = false,
                    showSessionHeader = false,
                    focusScreenMode = null,
                    showKeyboardOnOpen = false
                )
            }
        }
    }
}
