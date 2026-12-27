package ai.antigem.ui.chat

import ai.antigem.data.agent.agy.AgyWebAccess
import ai.antigem.data.agent.agy.AgyAccessTarget
import ai.antigem.data.clipboard.SafeClipboard
import ai.antigem.ui.browser.openSignInBrowser
import ai.antigem.i18n.L
import ai.antigem.theme.AppColors
import ai.antigem.ui.browser.BrowserSessionManager
import ai.antigem.ui.components.AgyAccent
import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

private enum class BrowserAction { STATUS, ENABLE, APP, EXTERNAL, COPY }

/**
 * Browser access (the Browser chip of an Antigravity chat): agy's own web UI, the same chats, opened on chat
 * [cascadeId] (null: its home page) through the bridge's one-time login link. Off → offers to turn it on.
 */
@Composable
fun AgyBrowserDialog(vm: ChatViewModel, cascadeId: String?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val chat = remember { vm.currentConversation.value?.id }
    var target by remember { mutableStateOf<AgyAccessTarget?>(null) }
    var enabled by remember { mutableStateOf<Boolean?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<BrowserAction?>(null) }

    fun run(action: BrowserAction) {
        if (pending != null) return
        pending = action
        error = null
        scope.launch {
            try {
                val host = target ?: AgyAccessTarget.capture(vm.authPreferences).also { target = it }
                suspend fun stillHere(): Boolean {
                    ensureActive()
                    if (vm.currentConversation.value?.id != chat || AgyAccessTarget.capture(vm.authPreferences) != host) {
                        onDismiss()
                        return false
                    }
                    return true
                }
                if (!stillHere()) return@launch
                when (action) {
                    BrowserAction.STATUS -> {
                        val result = AgyWebAccess.refresh(host.bridge).getOrThrow()
                        if (stillHere()) enabled = result
                        return@launch
                    }
                    BrowserAction.ENABLE -> {
                        val result = AgyWebAccess.setEnabled(true, host.bridge).getOrThrow()
                        if (stillHere()) enabled = result
                        return@launch
                    }
                    else -> Unit
                }
                // Start the two-minute clock only after the user has chosen what to do.
                if (host.remote && action != BrowserAction.COPY) return@launch
                val link = AgyWebAccess.link(cascadeId, host.bridge).getOrThrow()
                if (!stillHere()) return@launch
                enabled = link.webEnabled
                if (!link.success) {
                    error = when {
                        !link.webEnabled -> null
                        !link.hubOnline -> L.chat.agyBrowser.theAntigravityHubIsNotRunning
                        else -> L.agyAccess.browserRetry
                    }
                    return@launch
                }
                when (action) {
                    BrowserAction.APP -> {
                        val manager = BrowserSessionManager.instance
                        manager.ensureInitialized(context.applicationContext)
                        manager.openUrl(link.url, newTab = true)
                        vm.requestViewMode("BROWSER")
                    }
                    BrowserAction.EXTERNAL -> if (!openSignInBrowser(context, link.url)) {
                        error = L.agyAccess.browserLaunchFailed
                        return@launch
                    }
                    BrowserAction.COPY -> {
                        if (!SafeClipboard.copy(context, "Antigravity", link.url, sensitive = true)) return@launch
                        AppToastHelper.showToast(L.chat.agyBrowser.linkCopied, ChatToastType.SUCCESS)
                    }
                    else -> return@launch
                }
                onDismiss()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Intent errors can include the entire credential.
                error = when (e.message) {
                    L.agent.agyWebAccess.thisServerIsOlderThanThe -> L.agent.agyWebAccess.thisServerIsOlderThanThe
                    L.agyAccess.targetChanged -> L.agyAccess.targetChanged
                    else -> L.agyAccess.browserRetry
                }
            } finally {
                pending = null
            }
        }
    }
    LaunchedEffect(Unit) { run(BrowserAction.STATUS) }
    val otherMachine = target?.remote == true
    val loading = pending != null || enabled == null && error == null
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Language, null, tint = AgyAccent) },
        title = { Text(L.chat.agyBrowser.openInABrowser, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    // (the button below shows the progress: one spinner only)
                    loading -> Text(L.chat.agyBrowser.gettingTheLink, fontSize = 13.sp, lineHeight = 18.sp)
                    enabled == false -> Text(L.chat.agyBrowser.browserAccessIsOffTurnIt, fontSize = 13.sp, lineHeight = 18.sp)
                    enabled == true -> {
                        Text(
                            if (cascadeId != null) L.chat.agyBrowser.antigravitysWebPageOpensOnThis else L.chat.agyBrowser.antigravitysWebPageOpensOnIts,
                            fontSize = 13.sp, lineHeight = 18.sp
                        )
                        if (otherMachine) Text(L.chat.agyBrowser.theServerRunsOnAnotherMachine, fontSize = 12.sp, color = AppColors.warning)
                    }
                }
                error?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            val progress = when {
                pending == BrowserAction.ENABLE -> L.chat.agyBrowser.turningOn
                loading -> L.chat.agyBrowser.opening
                else -> null
            }
            when {
                progress != null -> Button(onClick = {}, enabled = false) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    Spacer(Modifier.width(8.dp))
                    Text(progress)
                }
                enabled == false -> Button(
                    onClick = { run(BrowserAction.ENABLE) },
                    colors = ButtonDefaults.buttonColors(containerColor = AgyAccent, contentColor = Color.White)
                ) { Text(L.chat.agyBrowser.turnOn) }
                enabled == true -> Column(horizontalAlignment = Alignment.End) {
                    if (!otherMachine) {
                        Button(
                            onClick = { run(BrowserAction.APP) },
                            colors = ButtonDefaults.buttonColors(containerColor = AgyAccent, contentColor = Color.White)
                        ) {
                            Icon(Icons.Outlined.OpenInBrowser, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(L.chat.agyBrowser.inTheAppsBrowser)
                        }
                        TextButton(onClick = { run(BrowserAction.EXTERNAL) }) { Text(L.chat.agyBrowser.inYourBrowser) }
                    }
                    TextButton(onClick = { run(BrowserAction.COPY) }) {
                        Icon(Icons.Outlined.ContentCopy, null, Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(L.chat.agyBrowser.copyTheLink)
                    }
                }
                else -> TextButton(onClick = { run(BrowserAction.STATUS) }) { Text(L.chat.agyBrowser.tryAgain) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L.chat.agyBrowser.close) } }
    )
}
