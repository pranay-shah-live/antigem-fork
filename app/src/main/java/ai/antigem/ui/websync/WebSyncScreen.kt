package ai.antigem.ui.websync

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.clipboard.SafeClipboard
import ai.antigem.data.websync.WebSyncManager
import ai.antigem.data.websync.server.WebSyncServer
import ai.antigem.i18n.L
import ai.antigem.theme.QuotaGreen
import ai.antigem.ui.components.bouncyVerticalScroll
import ai.antigem.ui.components.mergedIntoRow
import ai.antigem.ui.components.toggleRowSemantics
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.search.searchableSetting
import kotlinx.coroutines.delay
import org.json.JSONObject

@Composable
fun WebSyncScreen(cardBg: Color, cardBorder: BorderStroke) {
    val context = LocalContext.current
    val server = remember(context) { WebSyncServer.getInstance(context) }

    LaunchedEffect(Unit) { WebSyncManager.isEnabled(context) }

    val enabled by WebSyncManager.enabled.collectAsState()
    val isRunning by server.isRunning.collectAsState()
    val boundPort by server.boundPort.collectAsState()
    val sessions by server.sessionStore.sessions.collectAsState()
    val onlineIds by server.onlineSessionIds.collectAsState()
    val pendingPairs by server.pairingManager.pendingForPhone.collectAsState()

    // True only when Web Sync is enabled but the server has stayed down long enough to
    // rule out the normal bind delay right after enabling it.
    val showNotRunning by produceState(false, enabled, isRunning) {
        value = false
        if (enabled && !isRunning) {
            delay(1500)
            value = true
        }
    }

    var showQrPasteDialog by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .bouncyVerticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Master Toggle
        Card(
            colors = CardDefaults.cardColors(containerColor = cardBg),
            border = cardBorder,
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val onToggle: (Boolean) -> Unit = { on -> WebSyncManager.setEnabled(context, on) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.toggleRowSemantics(enabled, onToggle).searchableSetting(SettingsSection.WEB_SYNC, L.webSync.title)
                ) {
                    Box(
                        Modifier
                            .size(38.dp)
                            .background(ai.antigem.theme.AppColors.accentTeal.copy(alpha = 0.14f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Devices, null, tint = ai.antigem.theme.AppColors.accentTeal, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Web Sync", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                        Text(
                            when {
                                isRunning -> "Listening on port $boundPort"
                                showNotRunning -> "Not running · toggle off and on to restart the server"
                                else -> "Steer this phone's agents and chats from any desktop browser"
                            },
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = if (showNotRunning) MaterialTheme.colorScheme.error.copy(alpha = 0.85f)
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = enabled, onCheckedChange = onToggle, modifier = Modifier.mergedIntoRow())
                }
                if (enabled) {
                    HorizontalDivider(
                        thickness = 0.6.dp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
                    )
                    OutlinedButton(
                        onClick = {
                            WebSyncManager.setEnabled(context, false)
                            WebSyncManager.setEnabled(context, true)
                            Toast.makeText(context, "Restarting Web Sync server…", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth().searchableSetting(SettingsSection.WEB_SYNC, L.common.restartServer),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Restart server")
                    }
                }
            }
        }

        if (enabled) {
            if (showNotRunning) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)),
                    border = cardBorder,
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "WEB SYNC ISN'T RUNNING",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            "The switch is on, but the server isn't listening on any port. Toggle Web Sync off and back on to restart it.",
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                        )
                    }
                }
            }

            // Reachable URLs
            val urls = remember(isRunning, boundPort) { server.getReachableUrls() }
            Card(
                colors = CardDefaults.cardColors(containerColor = cardBg),
                border = cardBorder,
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "OPEN IN DESKTOP BROWSER",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    )
                    Text(
                        "Works on Wi-Fi, Ethernet (same router), Tailscale/WireGuard, or USB (adb forward tcp:$boundPort tcp:$boundPort).",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )
                    urls.forEachIndexed { index, (label, url) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(label, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                                Text(url, fontSize = 13.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = {
                                SafeClipboard.copy(context, "Web Sync URL", url, sensitive = false)
                                Toast.makeText(context, "Copied $url", Toast.LENGTH_SHORT).show()
                            }) {
                                Icon(Icons.Outlined.ContentCopy, "Copy URL", modifier = Modifier.size(18.dp))
                            }
                        }
                        if (index < urls.lastIndex) {
                            HorizontalDivider(
                                thickness = 0.6.dp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { showQrPasteDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Outlined.QrCodeScanner, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Approve Desktop QR Payload")
                    }
                }
            }

            // Pending Pairing Requests
            if (pendingPairs.isNotEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = cardBg),
                    border = cardBorder,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "PENDING PAIRING REQUESTS",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )
                        pendingPairs.forEach { req ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("${req.browser} on ${req.os} · ${req.ip}", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                                Text("Approve here to pair now, or enter this code on the PC:", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                                Text(req.code, fontFamily = FontFamily.Monospace, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { server.pairingManager.approveFromPhone(req.pairSessionId) },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Approve") }
                                    OutlinedButton(
                                        onClick = { server.pairingManager.denyFromPhone(req.pairSessionId) },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Deny") }
                                }
                            }
                        }
                    }
                }
            }

            // Linked Browsers
            Card(
                colors = CardDefaults.cardColors(containerColor = cardBg),
                border = cardBorder,
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "LINKED BROWSERS (${sessions.size})",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                            modifier = Modifier.weight(1f)
                        )
                        if (sessions.isNotEmpty()) {
                            TextButton(onClick = { server.sessionStore.revokeAll() }) {
                                Text("Unlink all", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                            }
                        }
                    }
                    if (sessions.isEmpty()) {
                        Text(
                            "No browsers linked yet. Open one of the URLs above on your PC to pair.",
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                    } else {
                        sessions.forEachIndexed { index, s ->
                            val online = s.sessionId in onlineIds
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(
                                    Modifier
                                        .size(9.dp)
                                        .background(if (online) QuotaGreen else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f), CircleShape)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("${s.browser} · ${s.os}", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                                    Text(
                                        if (online) "Active now · ${s.ip}" else "Offline · ${s.ip}",
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                    )
                                }
                                IconButton(onClick = { server.sessionStore.revokeSession(s.sessionId) }) {
                                    Icon(Icons.Outlined.LinkOff, "Unlink", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                }
                            }
                            if (index < sessions.lastIndex) {
                                HorizontalDivider(
                                    thickness = 0.6.dp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showQrPasteDialog) {
        var rawQr by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showQrPasteDialog = false },
            title = { Text("Approve Desktop QR", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Paste the QR payload from your desktop browser to approve pairing:", fontSize = 13.sp)
                    OutlinedTextField(
                        value = rawQr,
                        onValueChange = { rawQr = it; err = null },
                        label = { Text("QR JSON") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    err?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val parsed = runCatching { JSONObject(rawQr.trim()) }.getOrNull()
                    val id = parsed?.optString("id").orEmpty()
                    val challenge = parsed?.optString("challenge").orEmpty()
                    if (id.isBlank() || challenge.isBlank()) {
                        err = "Invalid QR payload"
                    } else if (server.pairingManager.approveFromPhone(id, challenge)) {
                        showQrPasteDialog = false
                        Toast.makeText(context, "Desktop browser approved!", Toast.LENGTH_SHORT).show()
                    } else {
                        err = "Pairing session expired or challenge mismatch"
                    }
                }) { Text("Approve") }
            },
            dismissButton = {
                TextButton(onClick = { showQrPasteDialog = false }) { Text("Cancel") }
            }
        )
    }
}
