package ai.antigem.data.agent.agy

import ai.antigem.data.daemon.IdeApiClient
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.remote.AgyHubClient
import ai.antigem.data.remote.McpDeviceId
import ai.antigem.domain.model.McpServerSpec
import ai.antigem.domain.model.McpServerState
import ai.antigem.i18n.L
import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/** Merge the saved global definition with live tools. A stale daemon cannot re-enable a saved server. */
internal fun mergedMcpServer(spec: McpServerSpec, live: McpServerState?): McpServerState {
    if (spec.disabled) return McpServerState(spec.serverName, spec, status = "DISABLED", isEnabled = false)
    if (live == null) return McpServerState(spec.serverName, spec, status = "MCP_SERVER_STATUS_STOPPED")
    return live.copy(spec = spec, isEnabled = true)
}

private fun JSONObject.stringMap(key: String): Map<String, String> {
    val obj = optJSONObject(key) ?: return emptyMap()
    return obj.keys().asSequence().associateWith { obj.optString(it, "") }
}

private fun JSONObject.spec(name: String): McpServerSpec {
    val args = optJSONArray("args")
    return McpServerSpec(
        serverName = name,
        command = optString("command", ""),
        args = if (args == null) emptyList() else List(args.length()) { args.optString(it) },
        env = stringMap("env"),
        serverUrl = optString("serverUrl", ""),
        headers = stringMap("headers"),
        disabled = optBoolean("disabled", false),
        cwd = optString("cwd", "")
    )
}

/** Antigravity MCP servers and the Cascade MCP plugin marketplace. */
class AgyMcpManager(
    private val backendScope: CoroutineScope,
    private val agyHubClient: AgyHubClient,
    private val appContext: Context,
    private val prefs: AuthPreferences
) {
    // The global file is a read/modify/write document shared by all chat windows.
    private companion object { val configLock = Mutex() }
    private var loadedTarget: AgyAccessTarget? = null

    private val _mcpServers = MutableStateFlow<List<McpServerState>>(emptyList())
    val mcpServers: StateFlow<List<McpServerState>> = _mcpServers.asStateFlow()

    private val _isMcpLoading = MutableStateFlow(false)
    val isMcpLoading: StateFlow<Boolean> = _isMcpLoading.asStateFlow()

    private val _isMcpRefreshing = MutableStateFlow(false)
    val isMcpRefreshing: StateFlow<Boolean> = _isMcpRefreshing.asStateFlow()

    private val _refreshingMcpServer = MutableStateFlow<String?>(null)
    val refreshingMcpServer: StateFlow<String?> = _refreshingMcpServer.asStateFlow()

    private val _mcpErrorMessage = MutableStateFlow<String?>(null)
    val mcpErrorMessage: StateFlow<String?> = _mcpErrorMessage.asStateFlow()

    private val _mcpStatusMessage = MutableStateFlow<String?>(null)
    val mcpStatusMessage: StateFlow<String?> = _mcpStatusMessage.asStateFlow()

    fun clearMcpStatus() {
        _mcpStatusMessage.value = null
        _mcpErrorMessage.value = null
    }

    private val _availableCascadePlugins = MutableStateFlow<List<ai.antigem.data.remote.dto.AvailableCascadePluginDto>>(emptyList())
    val availableCascadePlugins: StateFlow<List<ai.antigem.data.remote.dto.AvailableCascadePluginDto>> = _availableCascadePlugins.asStateFlow()

    private val _isCascadePluginsLoading = MutableStateFlow(false)
    val isCascadePluginsLoading: StateFlow<Boolean> = _isCascadePluginsLoading.asStateFlow()

    private val _installingCascadePluginId = MutableStateFlow<String?>(null)
    val installingCascadePluginId: StateFlow<String?> = _installingCascadePluginId.asStateFlow()

    private fun updateServers(
        refresh: Boolean = false,
        targetServer: String? = null,
        loadOnly: Boolean = false,
        change: suspend (AgyAccessTarget) -> Unit = {}
    ) {
        val owner = if (loadOnly) null else loadedTarget
        backendScope.launch {
            configLock.withLock {
                _isMcpLoading.value = !refresh
                _isMcpRefreshing.value = refresh
                _refreshingMcpServer.value = targetServer
                _mcpErrorMessage.value = null
                if (!loadOnly) _mcpStatusMessage.value = null
                try {
                    val target = owner ?: AgyAccessTarget.capture(prefs)
                    target.requireCurrent(prefs)
                    change(target)
                    loadServers(target)
                    if (refresh && _mcpErrorMessage.value == null) {
                        val rows = _mcpServers.value.filter { targetServer == null || it.name == targetServer }
                        val problem = rows.singleOrNull()?.error
                        if (!problem.isNullOrBlank()) _mcpErrorMessage.value = problem
                        else _mcpStatusMessage.value = L.agent.agyMcpManager.refreshed(rows.sumOf { it.tools.size })
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _mcpStatusMessage.value = null
                    _mcpErrorMessage.value = e.message ?: L.agent.agyMcpManager.refreshFailed
                } finally {
                    _isMcpLoading.value = false
                    _isMcpRefreshing.value = false
                    _refreshingMcpServer.value = null
                }
            }
        }
    }

    private suspend fun readConfig(target: AgyAccessTarget): JSONObject {
        val raw = checkNotNull(IdeApiClient.getMcpConfig(target.bridge)) { L.agent.agyMcpManager.readFailed }
        return JSONObject(raw)
    }

    private suspend fun loadServers(target: AgyAccessTarget) {
        val live = agyHubClient.getMcpServerStates(target.hub)
        val servers = live.getOrDefault(emptyList()).associateBy { it.name }.toMutableMap()
        val config = readConfig(target).optJSONObject("mcpServers")
        target.requireCurrent(prefs)
        if (config != null) {
            for (name in config.keys()) {
                val spec = config.optJSONObject(name)?.spec(name) ?: continue
                if (spec.disabled && servers[name]?.isEnabled == true) {
                    _mcpErrorMessage.value = L.agent.agyMcpManager.applyFailed
                }
                servers[name] = mergedMcpServer(spec, servers[name])
            }
        }
        loadedTarget = target
        _mcpServers.value = servers.values.sortedBy { it.name.lowercase() }
        if (live.isFailure && _mcpErrorMessage.value == null) {
            _mcpErrorMessage.value = live.exceptionOrNull()?.message ?: L.agent.agyMcpManager.failedToConnectToAntigravityHub
        }
    }

    fun loadMcpServers() = updateServers(loadOnly = true)

    fun refreshMcpServers(targetServer: String? = null) = updateServers(refresh = true, targetServer = targetServer) { target ->
        if (targetServer != null && _mcpServers.value.any { it.name == targetServer && !it.isEnabled }) {
            return@updateServers
        }
        agyHubClient.refreshMcpServers(target.hub).getOrThrow()
        delay(600)
    }

    private suspend fun persist(target: AgyAccessTarget, json: JSONObject) {
        target.requireCurrent(prefs)
        check(IdeApiClient.saveMcpConfig(json.toString(2), target.bridge)) {
            L.agent.agyMcpManager.failedToSaveConfigurationToMcp
        }
        target.requireCurrent(prefs)
    }

    fun toggleMcpServer(serverName: String, enabled: Boolean) = updateServers { target ->
        val json = readConfig(target)
        val server = json.optJSONObject("mcpServers")?.optJSONObject(serverName)
        target.requireCurrent(prefs)
        if (server == null) {
            // Plugin and workspace entries are owned by the daemon. Never create a global copy.
            agyHubClient.toggleMcpServer(serverName, enabled, target.hub).getOrThrow()
            return@updateServers
        }
        val command = server.optString("command").isNotBlank()
        // Ask the hub to close any in-flight connection while it still knows the server name.
        val stopFailed = !enabled && agyHubClient.toggleMcpServer(serverName, false, target.hub).isFailure
        server.put("disabled", !enabled)
        persist(target, json)
        val applyFailed = when {
            // A disabled command is absent from agy's list. Re-read the list after removing or restoring it.
            command -> agyHubClient.refreshMcpServers(target.hub).isFailure
            enabled -> agyHubClient.toggleMcpServer(serverName, true, target.hub).isFailure
            else -> false
        }
        if (applyFailed || stopFailed) {
            _mcpErrorMessage.value = L.agent.agyMcpManager.applyFailed
        }
    }

    fun saveMcpServer(spec: McpServerSpec, rawJsonString: String? = null) = updateServers { target ->
        val json = readConfig(target)
        val serversObj = json.optJSONObject("mcpServers") ?: JSONObject().also { json.put("mcpServers", it) }
        val serverObj = if (!rawJsonString.isNullOrBlank()) {
            JSONObject(rawJsonString)
        } else {
            val existing = serversObj.optJSONObject(spec.serverName)?.takeIf {
                McpDeviceId.isAppEndpoint(spec.serverUrl) && it.optString("serverUrl") == spec.serverUrl
            }
            (existing ?: JSONObject()).apply {
                if (spec.serverUrl.isNotBlank()) {
                    put("serverUrl", spec.serverUrl)
                    if (spec.headers.isNotEmpty()) {
                        val hObj = org.json.JSONObject()
                        spec.headers.forEach { (k, v) -> hObj.put(k, v) }
                        put("headers", hObj)
                    } else {
                        remove("headers")
                    }
                } else {
                    put("command", spec.command)
                    if (spec.args.isNotEmpty()) {
                        val argsArr = org.json.JSONArray()
                        spec.args.forEach { argsArr.put(it) }
                        put("args", argsArr)
                    }
                    if (spec.cwd.isNotBlank()) {
                        put("cwd", spec.cwd)
                    }
                    val envMap = spec.env.toMutableMap()
                    // Ensure Termux stdio binaries (npx, python3, etc.) have proper loader and PATH on Android.
                    // A server runs the MCP on its own Linux: those Termux paths would break it there.
                    // the Ubuntu chroot is a plain Linux too: no Termux loader or paths there
                    if (!AuthPreferences.currentRemoteMode && !ai.antigem.data.local.chroot.ChrootManager.isActiveNow()) {
                        val files = LocalEnvironmentManager.termuxFilesDir(appContext).path
                        envMap.putIfAbsent("LD_PRELOAD", "$files/usr/lib/libtermux-exec.so")
                        envMap.putIfAbsent("PATH", "$files/home/.local/bin:$files/usr/bin:/system/bin")
                    }
                    if (envMap.isNotEmpty()) {
                        val envObj = org.json.JSONObject()
                        envMap.forEach { (k, v) -> envObj.put(k, v) }
                        put("env", envObj)
                    }
                }
                remove("disabled")
            }
        }
        if (spec.disabled) serverObj.put("disabled", true)
        serversObj.put(spec.serverName, serverObj)
        persist(target, json)
        if (agyHubClient.refreshMcpServers(target.hub).isFailure) {
            _mcpErrorMessage.value = L.agent.agyMcpManager.applyFailed
        } else {
            _mcpStatusMessage.value = L.settings.agents.saved(spec.serverName)
        }
    }

    fun deleteMcpServer(serverName: String) = updateServers { target ->
        val json = readConfig(target)
        val servers = json.optJSONObject("mcpServers")
        if (servers != null && servers.has(serverName)) {
            servers.remove(serverName)
            persist(target, json)
        }
        if (agyHubClient.refreshMcpServers(target.hub).isFailure) {
            _mcpErrorMessage.value = L.agent.agyMcpManager.applyFailed
        }
    }

    fun loadAvailableCascadePlugins(query: String = "") {
        backendScope.launch {
            _isCascadePluginsLoading.value = true
            try {
                val res = agyHubClient.getAvailableCascadePlugins(os = "linux", searchQuery = query)
                if (res.isSuccess) {
                    _availableCascadePlugins.value = res.getOrDefault(emptyList())
                } else {
                    Log.w("ChatViewModel", "loadAvailableCascadePlugins error: ${res.exceptionOrNull()?.message}")
                }
            } catch (e: Exception) {
                Log.e("ChatViewModel", "loadAvailableCascadePlugins failed: ${e.message}", e)
            } finally {
                _isCascadePluginsLoading.value = false
            }
        }
    }

    fun installCascadeMcpPlugin(plugin: ai.antigem.data.remote.dto.AvailableCascadePluginDto) {
        backendScope.launch {
            _installingCascadePluginId.value = plugin.id
            _mcpErrorMessage.value = null
            _mcpStatusMessage.value = null
            try {
                val res = configLock.withLock { agyHubClient.installCascadePlugin(plugin, appContext) }
                if (res.isSuccess) {
                    _mcpStatusMessage.value = L.agent.agyMcpManager.installedAndActivatedTitleMcpServer(plugin.title)
                    delay(500)
                    loadMcpServers()
                } else {
                    val err = res.exceptionOrNull()?.message ?: L.agent.agyMcpManager.installationFailed
                    _mcpErrorMessage.value = L.agent.agyMcpManager.failedToInstallTitleErr(plugin.title, err)
                }
            } catch (e: Exception) {
                _mcpErrorMessage.value = L.agent.agyMcpManager.errorInstallingTitleMessage(plugin.title, e.message)
            } finally {
                _installingCascadePluginId.value = null
            }
        }
    }

}
