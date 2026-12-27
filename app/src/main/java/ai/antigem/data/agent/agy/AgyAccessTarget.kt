package ai.antigem.data.agent.agy

import ai.antigem.data.context.GlobalContext
import ai.antigem.data.local.chroot.ChrootManager
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.remote.AgyAccounts
import ai.antigem.i18n.L
import kotlinx.coroutines.flow.first
import okio.ByteString.Companion.encodeUtf8

/** Loopback can refer to the phone, a chroot or an SSH tunnel. Bind an open dialog to its actual destination. */
internal data class AgyAccessTarget private constructor(
    val hub: String,
    val bridge: String,
    val remote: Boolean,
    val label: String,
    private val environment: String,
    private val session: String
) {
    // Jetbox global settings belong to the AGY configuration, including its selected profile.
    fun ownerKey(profile: String) = "$environment\u0000$profile".encodeUtf8().sha256().hex()

    suspend fun requireCurrent(auth: AuthPreferences) {
        check(this == capture(auth)) { L.agyAccess.targetChanged }
    }

    companion object {
        suspend fun capture(auth: AuthPreferences): AgyAccessTarget {
            check(!AgyAccounts.busy.value && !AgyProvider.state.value.busy) { L.agyAccess.targetChanged }
            val hub = AuthPreferences.currentHubUrl.trimEnd('/')
            val bridge = AuthPreferences.currentBridgeHttpUrl.trimEnd('/')
            val place = GlobalContext.runPlace
            val remote = AuthPreferences.isRemoteEndpoint()
            val (environment, name) = when (place) {
                GlobalContext.RunPlace.ANTIGEM -> "termux/$hub" to "Termux"
                GlobalContext.RunPlace.CHROOT -> {
                    val root = checkNotNull(ChrootManager.activeInstallNow()) { L.agyAccess.targetChanged }
                    "chroot/${root.path}/${root.user}/$hub" to "${root.name} · ${root.user}"
                }
                GlobalContext.RunPlace.PC -> {
                    val pc = checkNotNull(AuthPreferences.pcOverride) { L.agyAccess.targetChanged }
                    "pc/${pc.pcId}/${pc.user}" to pc.pcName.ifBlank { pc.host }
                }
                GlobalContext.RunPlace.SERVER -> {
                    val host = auth.termuxSshHost.first()
                    val user = auth.termuxSshUser.first()
                    val port = auth.termuxSshPort.first()
                    val display = if (AuthPreferences.currentRemoteTunnel) "$user@$host" else AuthPreferences.hostOf(hub)
                    "server/$user@$host:$port/$bridge/$hub" to display
                }
            }
            val account = AgyAccounts.state.value?.current?.email.orEmpty()
            val session = listOf(account, AgyProvider.state.value.generation, AuthPreferences.currentSecurityToken, AuthPreferences.edgeHeader())
                .joinToString("\u0000").encodeUtf8().sha256().hex()
            return AgyAccessTarget(hub, bridge, remote, name, environment, session)
        }
    }
}
