package ai.antigem.ui.codex

import ai.antigem.ui.components.RefreshIconButton
import ai.antigem.ui.settings.McpEnvironmentPicker
import ai.antigem.domain.model.AgentKind
import ai.antigem.data.agent.codex.CodexMcpSettings
import ai.antigem.data.agent.codex.startupSeconds
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import ai.antigem.data.agent.codex.validStartupSeconds
import kotlinx.serialization.json.JsonObject
import ai.antigem.data.agent.opencode.a
import ai.antigem.data.agent.opencode.o
import ai.antigem.data.agent.opencode.str
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import ai.antigem.ui.settings.components.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.DeveloperMode
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.agent.codex.CodexChatBackend
import ai.antigem.data.agent.jev.JevEngine.PRESET_NAME as JEV_PRESET_NAME
import ai.antigem.data.agent.jev.JevEngine.PRESET_SUBTITLE as JEV_PRESET_SUBTITLE
import ai.antigem.data.agent.opencode.a
import ai.antigem.data.agent.opencode.o
import ai.antigem.data.agent.opencode.str
import ai.antigem.data.remote.McpDeviceId
import ai.antigem.ui.claude.ClaudeCard
import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import ai.antigem.i18n.L
import ai.antigem.ui.settings.McpDeviceIdWarning
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.currentMcpDeviceId
import ai.antigem.ui.settings.search.searchTarget
import ai.antigem.ui.settings.search.searchableSetting

/** A server being added or edited: remote (URL + headers) or local (a command Codex starts). */
private data class McpDraft(
    val name: String = "",
    val remote: Boolean = true,
    val url: String = "",
    val headers: String = "",
    val command: String = "",
    val env: String = "",
    val previous: JsonObject? = null,
    val timeout: String = previous.startupSeconds(),
    val refreshDeviceId: Boolean = false
)

private fun statusLabel(status: String?, count: Int): String = when (status) {
    "connected" -> if (count > 0) L.codex.mcp.connectedToolcountTools(count) else L.codex.mcp.connected
    "failed", "cancelled" -> L.common.failed
    "disabled" -> L.common.disabled
    "authenticationRequired" -> L.common.needsSignIn
    "starting" -> L.common.connecting
    "notStarted" -> L.codex.mcp.connectsWithTheNextChat
    else -> L.codex.mcp.statusUnavailable
}

private class CodexMcpPreset(val tag: Modifier, val name: String, val subtitle: String, val icon: ImageVector, val draft: McpDraft?)

private fun lines(map: Map<String, String>) = map.entries.joinToString("\n") { "${it.key}: ${it.value}" }

/** "Key: value" / "KEY=value" lines → map (blank lines skipped). */
private fun parsePairs(text: String, sep: Char): Map<String, String> =
    text.lines().map { it.trim() }.filter { it.isNotEmpty() && it.contains(sep) }
        .associate { it.substringBefore(sep).trim() to it.substringAfter(sep).trim() }

/** A command line → its words (quotes keep spaces together). */
private fun splitCommand(text: String): List<String> {
    val out = mutableListOf<String>()
    val cur = StringBuilder()
    var quote: Char? = null
    for (c in text.trim()) {
        when {
            quote != null && c == quote -> quote = null
            quote == null && (c == '"' || c == '\'') -> quote = c
            quote == null && c.isWhitespace() -> if (cur.isNotEmpty()) { out.add(cur.toString()); cur.setLength(0) }
            else -> cur.append(c)
        }
    }
    if (cur.isNotEmpty()) out.add(cur.toString())
    return out
}

private fun stringsOf(o: kotlinx.serialization.json.JsonObject?, key: String): Map<String, String> =
    o.o(key)?.mapValues { (it.value as? JsonPrimitive)?.content.orEmpty() }.orEmpty()

/**
 * Settings → Codex → MCP servers: the app's presets (its own MCP servers: browser, terminal, Android, notes, Jarvis,
 * REA…), every server in Codex's config with its state, and adding a remote or local server. Servers are kept in
 * Codex's own config (~/.codex/config.toml on the server), so the Codex CLI and the VSCode extension see them too.
 */
@Composable
fun CodexMcpPage(backend: CodexChatBackend, onOpenRea: () -> Unit = {}, onOpenReaGroups: () -> Unit = {}) {
    androidx.compose.runtime.key(backend) {
        CodexMcpContent(remember(backend) { backend.mcpSettings() }, onOpenRea, onOpenReaGroups)
    }
}

@Composable
private fun CodexMcpContent(mcp: CodexMcpSettings, onOpenRea: () -> Unit, onOpenReaGroups: () -> Unit) {
    val scope = rememberCoroutineScope()
    var servers by remember { mutableStateOf<List<CodexMcpSettings.Server>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf<McpDraft?>(null) }
    var choosePlugin by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var showReaDialog by ai.antigem.ui.settings.rememberReaEditor()
    var toggling by remember { mutableStateOf<String?>(null) } // server being turned off or on

    var pendingRemove by remember { mutableStateOf<String?>(null) }
    var loadedServers by remember { mutableStateOf(false) }
    var reloadError by remember { mutableStateOf<String?>(null) }
    var focusServer by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf<String?>(null) }
    suspend fun reload(only: String? = null, showProgress: Boolean = true) {
        loading = true
        checking = only.takeIf { showProgress }
        try {
            mcp.list(only, servers).onSuccess { inventory ->
                servers = inventory.servers
                loadedServers = true
                error = inventory.statusFailure?.let {
                    listOfNotNull(L.codex.mcp.statusUnavailable, it.message).distinct().joinToString(" · ")
                }
            }.onFailure {
                loadedServers = false
                error = it.message ?: L.settings.shell.unavailable
            }
        } finally {
            checking = null
            loading = false
        }
    }

    suspend fun finish(name: String, result: Result<Unit>, message: String,
                       failed: (String) -> String, checkStatus: Boolean = true, committed: () -> Unit = {}) {
        val failure = result.exceptionOrNull()
        if (failure != null && failure !is CodexMcpSettings.ReloadFailed) {
            AppToastHelper.showToast(failed(failure.message.orEmpty()), ChatToastType.ERROR)
            return
        }
        committed()
        reloadError = failure?.let { listOfNotNull(L.codex.mcp.reloadFailed, it.message).joinToString(" · ") }
        if (failure != null) AppToastHelper.showToast(L.codex.mcp.reloadFailed, ChatToastType.ERROR)
        else if (checkStatus) AppToastHelper.showToast("$message · ${L.common.checking}", ChatToastType.INFO)
        else AppToastHelper.showToast(message, ChatToastType.SUCCESS)
        reload(only = name, showProgress = checkStatus)
        if (checkStatus) {
            val server = servers.find { it.name == name }
            focusServer = server?.name
            if (failure != null) return
            val state = server?.status.takeIf { loadedServers }
            val type = when (state) {
                "connected", "disabled" -> ChatToastType.SUCCESS
                "starting", "notStarted" -> ChatToastType.INFO
                else -> ChatToastType.ERROR
            }
            AppToastHelper.showToast("$message · ${statusLabel(state, server?.toolCount ?: 0)}", type)
        }
    }
    fun retry(reloadConfig: Boolean, only: String? = null) {
        if (loading) return
        scope.launch {
            loading = true
            if (reloadConfig) {
                reloadError = mcp.reload().exceptionOrNull()?.let {
                    listOfNotNull(L.codex.mcp.reloadFailed, it.message).joinToString(" · ")
                }
            }
            reload(only)
        }
    }
    if (ai.antigem.ui.settings.LocalSettingsReady.current) LaunchedEffect(Unit) { reload() }

    val serverList = remember { BringIntoViewRequester() }
    val deviceId = currentMcpDeviceId()
    val deviceHeaders = mapOf(McpDeviceId.HEADER to deviceId)
    val bridge = ai.antigem.data.remote.AndroidLocalBridgeServer
    fun local(name: String, path: String) = McpDraft(name = name, url = "http://127.0.0.1:${bridge.DEFAULT_PORT}$path", headers = lines(deviceHeaders))
    val netcapOn by ai.antigem.data.netcap.NetcapFeature.active.collectAsState()
    ai.antigem.ui.settings.search.searchDependency(!netcapOn, "common.quickPresets", L.common.quickPresets) { it == "netcap.preset.title" }
    val presets = listOfNotNull(
        CodexMcpPreset(Modifier.searchableSetting(SettingsSection.CODEX_PAGE, L.common.customPluginMcp, page = "MCP"),
            L.common.customPluginMcp, L.common.pickAnInstalledPlugin, Icons.Outlined.Extension, null),
        CodexMcpPreset(Modifier.searchableSetting(SettingsSection.CODEX_PAGE, L.common.pluginDeveloper, page = "MCP"),
            L.common.pluginDeveloper, L.codex.mcp.buildTestAntigemPlugins, Icons.Outlined.DeveloperMode, local(bridge.DEVELOPER_MCP_NAME, "/extension_developer")),
        CodexMcpPreset(Modifier.searchableSetting(SettingsSection.CODEX_PAGE, L.common.miniAppDeveloper, page = "MCP"),
            L.common.miniAppDeveloper, L.codex.mcp.buildTestSignMiniApps, Icons.Outlined.Apps, local(bridge.MINI_APP_DEVELOPER_MCP_NAME, "/mini_app_developer")),
        CodexMcpPreset(Modifier.searchableSetting(SettingsSection.CODEX_PAGE, L.common.browser, page = "MCP"),
            L.common.browser, L.common.controlTheInAppBrowser, Icons.Outlined.Language, local("browser_mcp", "/browser")),
        CodexMcpPreset(Modifier.searchableSetting(SettingsSection.CODEX_PAGE, L.common.terminal, page = "MCP"),
            L.common.terminal, L.codex.mcp.runCommandsInTheTerminal, Icons.Outlined.Terminal, local("terminal_mcp", "/terminal")),
        CodexMcpPreset(Modifier.searchableSetting(SettingsSection.CODEX_PAGE, L.codex.mcp.android, page = "MCP"),
            L.codex.mcp.android, L.codex.mcp.tapTypeReadThisPhone, Icons.Outlined.PhoneAndroid, local(bridge.ANDROID_AUTOMATION_MCP_NAME, "/android")),
        CodexMcpPreset(Modifier.searchableSetting(SettingsSection.CODEX_PAGE, L.netcap.preset.title, page = "MCP"),
            L.netcap.preset.title, L.netcap.preset.subtitle, Icons.Outlined.NetworkCheck, local(bridge.NETWORK_MCP_NAME, "/network")).takeIf { netcapOn },
        CodexMcpPreset(Modifier.searchableSetting(SettingsSection.CODEX_PAGE, L.common.notesToDos, page = "MCP"),
            L.common.notesToDos, L.codex.mcp.readEditYourNotes, Icons.Outlined.EditNote, local(bridge.NOTES_MCP_NAME, "/notes")),
        CodexMcpPreset(Modifier.searchableSetting(SettingsSection.CODEX_PAGE, L.common.jarvis, page = "MCP"),
            L.common.jarvis, L.codex.mcp.voiceControlOfThisApp, Icons.Outlined.RecordVoiceOver, local(bridge.JARVIS_MCP_NAME, "/jarvis")),
        CodexMcpPreset(Modifier,
            JEV_PRESET_NAME, JEV_PRESET_SUBTITLE, Icons.Outlined.FlashOn, local(bridge.JEV_MCP_NAME, "/jev")),
        CodexMcpPreset(Modifier.searchableSetting(SettingsSection.CODEX_PAGE, L.common.theme, page = "MCP"),
            L.common.theme, L.codex.mcp.createSwitchAppThemes, Icons.Outlined.Palette, local(bridge.THEME_MCP_NAME, "/theme")),
        CodexMcpPreset(Modifier.searchableSetting(SettingsSection.CODEX_PAGE, L.common.language, page = "MCP"),
            L.common.language, L.codex.mcp.translateTheAppAddLanguages, Icons.Outlined.Translate, local(bridge.LANGUAGE_MCP_NAME, "/language")),
        CodexMcpPreset(Modifier.searchableSetting(SettingsSection.CODEX_PAGE, L.pets.packs.mcpTitle, page = "MCP"),
            L.pets.packs.mcpTitle, L.pets.packs.mcpSub, Icons.Outlined.Pets, local(bridge.PET_MCP_NAME, "/pet")),
        CodexMcpPreset(Modifier.searchableSetting(SettingsSection.CODEX_PAGE, L.common.stitch, page = "MCP"),
            L.common.stitch, L.codex.mcp.googleStitchUiDesignApiKey, Icons.Outlined.Palette,
            McpDraft(name = "stitch", url = "https://stitch.googleapis.com/mcp", headers = "X-Goog-Api-Key: ")),
        // REA runs in the terminal's proot-distro Ubuntu; its tile picks the tool groups
        CodexMcpPreset(Modifier.searchableSetting(SettingsSection.CODEX_PAGE, L.settings.extensions.rea, page = "MCP"),
            L.settings.extensions.rea, L.codex.mcp.reverseEngineeringApkNative, Icons.Outlined.BugReport, null),
        CodexMcpPreset(Modifier.searchableSetting(SettingsSection.CODEX_PAGE, L.codex.mcp.customServer, page = "MCP")
            .searchTarget(SettingsSection.CODEX_PAGE, L.codex.mcp.startupTimeout, page = "MCP")
            .searchTarget(SettingsSection.CODEX_PAGE, L.settings.environment.pick, page = "MCP")
            .searchTarget(SettingsSection.CODEX_PAGE, L.settings.environment.bearer, page = "MCP")
            .searchTarget(SettingsSection.CODEX_PAGE, L.settings.environment.headerName, page = "MCP"),
            L.codex.mcp.customServer, L.codex.mcp.anyRemoteHttpOrLocalCommand, Icons.Outlined.Add, McpDraft())
    ).filterNotNull()
    // REA servers: local servers running the rea-mcp launcher (name → env)
    val reaServers = servers.mapNotNull { srv ->
        val command = srv.config.str("command")
        if (!ai.antigem.data.rea.ReaManager.isReaCommand(command)) return@mapNotNull null
        srv.name to stringsOf(srv.config, "env")
    }.toMap()
    if (showReaDialog && loadedServers && !loading) ai.antigem.ui.settings.ReaServerDialog(
        agent = L.common.codex,
        existing = reaServers,
        takenNames = servers.map { it.name }.toSet(),
        canReplace = true,
        onDismiss = { showReaDialog = false },
        onSave = { name, env ->
            showReaDialog = false
            scope.launch {
                loading = true
                val result = mcp.local(name, listOf(ai.antigem.data.rea.ReaManager.LAUNCHER), env,
                    previous = servers.find { it.name == name }?.config)
                finish(name, result, L.settings.agents.saved(name), { L.codex.mcp.couldNotSaveMessage(it) })
                loading = false
            }
        },
        onOpenRea = onOpenRea,
        onOpenGroups = onOpenReaGroups
    )
    if (choosePlugin) ai.antigem.ui.settings.WebViewExtensionMcpPicker(onDismiss = { choosePlugin = false }) { extension ->
        val m = ai.antigem.ui.browser.BrowserExtensionManager.instance
        draft = McpDraft(name = m.mcpServerName(extension.id), url = m.mcpUrl(extension.id), headers = lines(deviceHeaders))
        choosePlugin = false
    }

    Column(
        Modifier.fillMaxSize().settingsScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ClaudeCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    ai.antigem.ui.settings.ToolTarget(ai.antigem.domain.model.AgentKind.CODEX)
                    Text(
                        L.codex.mcp.serversAddedHereGoIntoCodexs,
                        fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                }
                RefreshIconButton(loading) { retry(reloadConfig = false) }
            }
            Spacer(Modifier.height(10.dp))
            ai.antigem.ui.settings.McpPresets(presets, servers.size, serverList, L.common.quickPresets,
                Modifier.searchableSetting(SettingsSection.CODEX_PAGE, L.common.quickPresets,
                    keywords = "add mcp server browser terminal custom local remote headers", page = "MCP")) { p ->
                val d = p.draft
                val name = d?.name.orEmpty()
                val isRea = p.icon == Icons.Outlined.BugReport && d == null
                val added = if (isRea) reaServers.isNotEmpty()
                    else name.isNotBlank() && servers.any { it.name == name || (bridge.isDeveloperMcpName(name) && bridge.isDeveloperMcpName(it.name)) }
                ai.antigem.ui.settings.McpPresetCell(
                    tag = p.tag,
                    name = p.name, subtitle = p.subtitle, icon = p.icon,
                    added = added, addedLabel = L.common.added,
                    // REA can be added more than once (different tool groups)
                    enabled = loadedServers && !loading && (isRea || !added),
                ) {
                    when {
                        isRea -> showReaDialog = true
                        d == null -> choosePlugin = true
                        else -> draft = d
                    }
                }
            }
        }

        ClaudeCard {
            Text(L.codex.mcp.serversCount(servers.size), Modifier.bringIntoViewRequester(serverList), fontWeight = FontWeight.Bold, fontSize = 14.sp)
            checking?.takeIf { name -> servers.none { it.name == name } }?.let { name ->
                Text("$name · ${L.common.checking}", style = MaterialTheme.typography.bodySmall)
            }
            reloadError?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { retry(reloadConfig = true) }, enabled = !loading,
                    modifier = Modifier.searchableSetting(SettingsSection.CODEX_PAGE, L.codex.mcp.retryReload, page = "MCP")
                ) { Text(L.codex.mcp.retryReload) }
            }
            error?.let { Text(it, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp)) }
            if (loadedServers && !loading && servers.isEmpty() && error == null) {
                Text(L.codex.mcp.noneYetAddOneFromThe, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), modifier = Modifier.padding(top = 4.dp))
            }
            servers.forEachIndexed { i, srv ->
                if (i > 0) ai.antigem.ui.settings.components.SettingsRule(0.dp)
                val c = srv.config
                val url = c.str("url")
                val headers = stringsOf(c, "http_headers")
                val deviceIdOutdated = c.o("env_http_headers").orEmpty().keys.none(McpDeviceId::isHeader) &&
                    McpDeviceId.needsUpdate(url, headers, deviceId)
                val status = if (deviceIdOutdated && srv.status != "disabled") "failed" else srv.status
                val label = when {
                    checking == srv.name -> L.common.checking
                    !loadedServers -> L.codex.mcp.statusUnavailable
                    else -> statusLabel(status, srv.toolCount)
                }
                val color = when (status) {
                    "connected" -> MaterialTheme.colorScheme.primary
                    "failed", "cancelled" -> MaterialTheme.colorScheme.error
                    "authenticationRequired", "starting" -> MaterialTheme.colorScheme.tertiary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                val row = remember(srv.name) { BringIntoViewRequester() }
                LaunchedEffect(focusServer, srv.name) {
                    if (focusServer == srv.name) {
                        row.bringIntoView()
                        focusServer = null
                    }
                }
                val where = url ?: listOfNotNull(c.str("command"))
                    .plus(c.a("args").orEmpty().map { (it as? JsonPrimitive)?.content.orEmpty() }).joinToString(" ").ifBlank { null }
                Column(Modifier.bringIntoViewRequester(row)) {
                    ai.antigem.ui.settings.ConfiguredServer(
                        srv.name, url == null, srv.status != "disabled", label, color,
                        where, srv.error.takeUnless { checking == srv.name },
                        toggling == srv.name || checking == srv.name, loadedServers && toggling == null && !loading, { on ->
                            toggling = srv.name
                            scope.launch {
                                loading = true
                                finish(srv.name, mcp.setEnabled(srv.name, on),
                                    if (on) L.codex.mcp.nameTurnedOnNewChatsStart(srv.name) else L.codex.mcp.nameTurnedOffNewChatsWont(srv.name),
                                    { L.codex.mcp.couldNotChangeNameError(srv.name, it) }, checkStatus = on)
                                loading = false
                                toggling = null
                            }
                        }
                    ) {
                        if (status != "connected" && status != "disabled" && !deviceIdOutdated) {
                            TextButton(onClick = { retry(reloadConfig = reloadError != null, only = srv.name) }, enabled = !loading) {
                                Text(L.common.retry)
                            }
                        }
                        TextButton(enabled = loadedServers && !loading, onClick = {
                            draft = if (url == null) McpDraft(
                                name = srv.name, remote = false,
                                command = (listOfNotNull(c.str("command")) + c.a("args").orEmpty().map { (it as? JsonPrimitive)?.content.orEmpty() })
                                    .joinToString(" ") { if (it.contains(' ')) "\"$it\"" else it },
                                env = stringsOf(c, "env").entries.joinToString("\n") { "${it.key}=${it.value}" },
                                previous = c
                            ) else McpDraft(
                                name = srv.name, url = url,
                                headers = lines(if (deviceIdOutdated) McpDeviceId.withCurrentHeader(headers, deviceId) else headers),
                                previous = c, refreshDeviceId = deviceIdOutdated
                            )
                        }) { Text(L.common.edit) }
                        IconButton(enabled = loadedServers && !loading, onClick = { pendingRemove = srv.name }) { Icon(Icons.Outlined.Delete, L.common.remove, tint = MaterialTheme.colorScheme.error) }
                    }
                    if (deviceIdOutdated) McpDeviceIdWarning(Modifier.padding(top = 4.dp))
                }
            }
        }
        ai.antigem.ui.settings.McpSetupLinks()
    }

    pendingRemove?.let { name ->
        ai.antigem.ui.settings.ConfirmToolRemoval(name, L.settings.extensions.disconnect(name), { pendingRemove = null }) {
            pendingRemove = null
            scope.launch {
                loading = true
                finish(name, mcp.remove(name), L.settings.extensions.removed(name),
                    { L.codex.mcp.couldNotRemoveMessage(it) }, checkStatus = false)
                loading = false
            }
        }
    }

    draft?.let { d ->
        McpServerDialog(d, onDismiss = { draft = null }) { saved, done ->
            scope.launch {
                val name = saved.name.trim()
                val r = if (saved.remote) {
                    val url = saved.url.trim()
                    val entered = if (d.remote && !d.refreshDeviceId && d.previous != null && saved.headers == d.headers)
                        stringsOf(d.previous, "http_headers") else parsePairs(saved.headers, ':')
                    val headers = when {
                        d.refreshDeviceId -> McpDeviceId.editedHeaders(url, entered, deviceId)
                        McpDeviceId.isAppEndpoint(d.url) && !McpDeviceId.isAppEndpoint(url) ->
                            entered.filterKeys { !McpDeviceId.isHeader(it) }
                        else -> entered
                    }
                    mcp.remote(name, url, headers, d.previous, saved.timeout, d.refreshDeviceId && url == d.url.trim())
                } else {
                    // Editing just the timeout must not reparse quoted or empty arguments.
                    val previous = d.previous
                    val command = if (!d.remote && previous != null && d.command == saved.command) {
                        listOfNotNull(previous.str("command")) + previous.a("args").orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
                    } else splitCommand(saved.command)
                    val env = if (!d.remote && previous != null && d.env == saved.env) stringsOf(previous, "env")
                        else parsePairs(saved.env, '=')
                    mcp.local(name, command, env, previous, saved.timeout)
                }
                finish(name, r, L.settings.agents.saved(name), { L.codex.mcp.couldNotSaveMessage(it) }) {
                    draft = null
                }
                done()
            }
        }
    }
}

@Composable
private fun McpServerDialog(initial: McpDraft, onDismiss: () -> Unit, onSave: (McpDraft, () -> Unit) -> Unit) {
    var d by remember { mutableStateOf(initial) }
    var saving by remember { mutableStateOf(false) }
    val nameOk = Regex("^[A-Za-z0-9][A-Za-z0-9_-]{0,63}$").matches(d.name.trim())
    val timeoutOk = d.timeout == initial.timeout || validStartupSeconds(d.timeout)
    val ok = timeoutOk && nameOk && if (d.remote) d.url.trim().let { it.startsWith("http://") || it.startsWith("https://") } else splitCommand(d.command).isNotEmpty()
    val dismiss = ai.antigem.ui.settings.toolDismiss(d != initial, saving, onDismiss)
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(if (initial.previous == null) L.codex.mcp.addAnMcpServer else L.codex.mcp.editName(initial.name), fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (initial.refreshDeviceId && d.remote && McpDeviceId.isAppEndpoint(d.url)) {
                    Text(L.settings.mcpDeviceId.saveHint, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp))
                }
                OutlinedTextField(
                    d.name, { d = d.copy(name = it) }, label = { Text(L.common.name) }, singleLine = true, enabled = initial.previous == null,
                    isError = d.name.isNotBlank() && !nameOk, modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = d.remote, onClick = { d = d.copy(remote = true) }, label = { Text(L.codex.mcp.remoteHttp) })
                    FilterChip(selected = !d.remote, onClick = { d = d.copy(remote = false) }, label = { Text(L.codex.mcp.localCommand) })
                }
                Spacer(Modifier.height(4.dp))
                if (d.remote) {
                    OutlinedTextField(d.url, { d = d.copy(url = it) }, label = { Text(L.common.url) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("https://example.com/mcp") })
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(d.headers, { d = d.copy(headers = it) }, label = { Text(L.codex.mcp.headersOnePerLineNameValue) },
                        minLines = 2, modifier = Modifier.fillMaxWidth())
                    McpEnvironmentPicker(AgentKind.CODEX, d.headers,
                        Modifier.searchableSetting(SettingsSection.CODEX_PAGE, L.settings.environment.pick,
                            hint = L.settings.environment.pickHint, page = "MCP"), endpoint = d.url) { d = d.copy(headers = it) }
                } else {
                    OutlinedTextField(d.command, { d = d.copy(command = it) }, label = { Text(L.common.command) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("npx -y @modelcontextprotocol/server-filesystem ~/projects") })
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(d.env, { d = d.copy(env = it) }, label = { Text(L.settings.targets.environment) },
                        minLines = 2, modifier = Modifier.fillMaxWidth())
                    McpEnvironmentPicker(AgentKind.CODEX, d.env,
                        Modifier.searchableSetting(SettingsSection.CODEX_PAGE, L.settings.environment.pick,
                            hint = L.settings.environment.pickHint, page = "MCP")) { d = d.copy(env = it) }
                    Text(L.codex.mcp.itRunsOnTheServerIn, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = d.timeout, onValueChange = { d = d.copy(timeout = it.trim()) },
                    label = { Text(L.codex.mcp.startupTimeout) },
                    supportingText = { Text(if (timeoutOk) L.codex.mcp.startupHint else L.codex.mcp.invalidTimeout) },
                    isError = !timeoutOk, singleLine = true, enabled = !saving,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().searchableSetting(SettingsSection.CODEX_PAGE,
                        L.codex.mcp.startupTimeout, hint = L.codex.mcp.startupHint,
                        keywords = "startup_timeout_sec connection slow", page = "MCP")
                )
            }
        },
        confirmButton = {
            Button(onClick = { saving = true; onSave(d) { saving = false } }, enabled = ok && !saving) { Text(if (saving) L.common.saving else L.common.save) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(L.common.cancel) } }
    )
}
