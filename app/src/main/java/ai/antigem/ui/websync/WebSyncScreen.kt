package ai.antigem.ui.websync

import android.widget.Toast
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting
import kotlinx.coroutines.delay
import org.json.JSONObject

@Composable
fun WebSyncScreen() {
    val context = LocalContext.current
    val server = remember(context) { WebSyncServer.getInstance(context) }

    // Reads the stored preference once; the state below renders it.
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
    val scroll = rememberScrollState()

    Column(
        Modifier.fillMaxSize().settingsScroll(scroll).padding(horizontal = 16.dp, vertical = SettingsGap),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SettingsCardRow {
            val onToggle: (Boolean) -> Unit = { on -> WebSyncManager.setEnabled(context, on) }
            val status = when {
                isRunning -> L.webSync.listening(boundPort)
                showNotRunning -> L.webSync.notRunning
                else -> L.webSync.idle
            }
            SearchableSetting(SettingsSection.WEB_SYNC, L.webSync.title) {
                SettingsSwitch(L.webSync.title, enabled, onToggle, hint = status)
            }
            if (enabled) {
                SettingsRule()
                SearchableSetting(SettingsSection.WEB_SYNC, L.common.restartServer) {
                    OutlinedButton(
                        onClick = {
                            WebSyncManager.setEnabled(context, false)
                            WebSyncManager.setEnabled(context, true)
                            Toast.makeText(context, L.webSync.restarting, Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(L.common.restartServer)
                    }
                }
            }
        }

        if (enabled) {
            if (showNotRunning) {
                SettingsStatus(
                    SettingsState.Failed,
                    L.webSync.notRunningTitle,
                    L.webSync.notRunningBody
                )
            }

            // Reachable URLs
            val urls = remember(isRunning, boundPort) { server.getReachableUrls() }
            SettingsCardRow {
                SettingsGroupLabel(L.webSync.openInBrowser)
                Text(
                    L.webSync.worksOn(boundPort),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                urls.forEachIndexed { index, (label, url) ->
                    if (index > 0) SettingsRule()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(label, fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                url,
                                fontSize = 14.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = {
                                SafeClipboard.copy(context, L.webSync.copyLabel, url, sensitive = false)
                                Toast.makeText(context, L.webSync.copiedUrl(url), Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.searchableSetting(SettingsSection.WEB_SYNC, L.webSync.copyUrl)
                        ) {
                            Icon(Icons.Outlined.ContentCopy, L.webSync.copyUrl, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                SettingsRule()
                SearchableSetting(SettingsSection.WEB_SYNC, L.webSync.approveQrPayload) {
                    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                        OutlinedButton(
                            onClick = { showQrPasteDialog = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Outlined.QrCodeScanner, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(L.webSync.approveQrPayload)
                        }
                    }
                }
            }

            // Pending Pairing Requests
            if (pendingPairs.isNotEmpty()) {
                SettingsCardRow {
                    SettingsGroupLabel(L.webSync.pendingTitle)
                    pendingPairs.forEach { req ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(L.webSync.pairingFrom(req.browser, req.os, req.ip), fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
                            Text(L.webSync.pairingHint, fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(req.code, fontFamily = FontFamily.Monospace, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { server.pairingManager.approveFromPhone(req.pairSessionId) },
                                    modifier = Modifier.weight(1f).searchableSetting(SettingsSection.WEB_SYNC, L.webSync.approve)
                                ) { Text(L.webSync.approve) }
                                OutlinedButton(
                                    onClick = { server.pairingManager.denyFromPhone(req.pairSessionId) },
                                    modifier = Modifier.weight(1f).searchableSetting(SettingsSection.WEB_SYNC, L.webSync.deny)
                                ) { Text(L.webSync.deny) }
                            }
                        }
                    }
                }
            }

            // Linked Browsers
            SettingsCardRow {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Text(
                        L.webSync.linkedTitle(sessions.size),
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f).semantics { heading() }
                    )
                    if (sessions.isNotEmpty()) {
                        TextButton(
                            onClick = { server.sessionStore.revokeAll() },
                            modifier = Modifier.searchableSetting(SettingsSection.WEB_SYNC, L.webSync.unlinkAll)
                        ) { Text(L.webSync.unlinkAll) }
                    }
                }
                if (sessions.isEmpty()) {
                    Text(
                        L.webSync.noBrowsers,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                    )
                } else {
                    sessions.forEachIndexed { index, s ->
                        if (index > 0) SettingsRule()
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            val online = s.sessionId in onlineIds
                            Box(
                                Modifier
                                    .size(9.dp)
                                    .background(if (online) QuotaGreen else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f), CircleShape)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(L.webSync.browser(s.browser, s.os), fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    if (online) L.webSync.activeNow(s.ip) else L.webSync.offline(s.ip),
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { server.sessionStore.revokeSession(s.sessionId) },
                                modifier = Modifier.searchableSetting(SettingsSection.WEB_SYNC, L.webSync.unlink)
                            ) {
                                Icon(Icons.Outlined.LinkOff, L.webSync.unlink, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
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
            title = { Text(L.webSync.qrTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(L.webSync.qrHint, fontSize = 13.sp, lineHeight = 18.sp)
                    OutlinedTextField(
                        value = rawQr,
                        onValueChange = { rawQr = it; err = null },
                        label = { Text(L.webSync.qrLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().searchableSetting(SettingsSection.WEB_SYNC, L.webSync.qrLabel)
                    )
                    err?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, lineHeight = 16.sp) }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsed = runCatching { JSONObject(rawQr.trim()) }.getOrNull()
                        val id = parsed?.optString("id").orEmpty()
                        val challenge = parsed?.optString("challenge").orEmpty()
                        if (id.isBlank() || challenge.isBlank()) {
                            err = L.webSync.qrInvalid
                        } else if (server.pairingManager.approveFromPhone(id, challenge)) {
                            showQrPasteDialog = false
                            Toast.makeText(context, L.webSync.qrApproved, Toast.LENGTH_SHORT).show()
                        } else {
                            err = L.webSync.qrExpired
                        }
                    },
                    modifier = Modifier.searchableSetting(SettingsSection.WEB_SYNC, L.webSync.approveQr)
                ) { Text(L.webSync.approveQr) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showQrPasteDialog = false },
                    modifier = Modifier.searchableSetting(SettingsSection.WEB_SYNC, L.common.cancel)
                ) { Text(L.common.cancel) }
            }
        )
    }
}