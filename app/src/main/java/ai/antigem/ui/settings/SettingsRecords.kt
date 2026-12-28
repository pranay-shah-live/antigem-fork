package ai.antigem.ui.settings

import ai.antigem.data.files.storage.StorageEndpoint
import ai.antigem.data.local.chroot.ChrootManager
import ai.antigem.data.pc.PcConnect
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.i18n.L
import ai.antigem.ui.settings.connections.ServerDraft
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** A retained list and its dialogs belong to the connection that supplied its records. */
@Composable
internal fun SettingsRecords(content: @Composable (StorageEndpoint) -> Unit) {
    val context = LocalContext.current
    val pc = PcConnect.activeId.homeValue()
    val root = if (AuthPreferences.currentRemoteMode) null else ChrootManager.activePath.homeValue()
    // ServerDraft also ticks for a terminal-only SSH save. Re-read the destination on that
    // signal, but keep the open editor if the bridge didn't change.
    val bridge = remember(ServerDraft.revision, pc, root, LocalSettingsPresented.current) {
        AuthPreferences.currentBridgeHttpUrl
    }
    key(bridge, pc, root) {
        val endpoint = remember(context) { StorageEndpoint(context) }
        content(endpoint)
    }
}

/** A click may already have been queued when the connection changed in another window. */
internal suspend fun <T> StorageEndpoint.forCurrentHost(request: suspend () -> Result<T>): Result<T> {
    if (!current()) return Result.failure(IllegalStateException(L.settings.targets.hostChanged))
    val result = request()
    return if (current()) result else Result.failure(IllegalStateException(L.settings.targets.hostChanged))
}
