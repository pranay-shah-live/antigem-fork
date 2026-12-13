package ai.antigem.data.websync

import ai.antigem.data.adb.AdbConnectManager
import ai.antigem.data.adb.DeviceAccess
import ai.antigem.data.adb.RootShell
import ai.antigem.data.adb.ShizukuShell
import ai.antigem.data.github.GitHubManager
import ai.antigem.data.local.LocalServerStatus
import ai.antigem.data.remote.dto.BuildWithGooglePluginDto
import ai.antigem.data.remote.dto.BuildWithGooglePluginItemDto
import ai.antigem.data.remote.dto.InstalledPluginDto
import ai.antigem.data.remote.dto.SkillDefinitionDto
import ai.antigem.data.skills.AgentSkillDto
import ai.antigem.data.vscreen.VScreen
import ai.antigem.data.websync.sync.Phase4ToolsDevicePageHandler
import ai.antigem.data.websync.sync.WebSyncPageSchema
import ai.antigem.domain.model.McpServerSpec
import ai.antigem.domain.model.McpServerState
import ai.antigem.ui.browser.BrowserExtension
import ai.antigem.ui.browser.PluginRepo
import ai.antigem.ui.browser.RepoListing
import ai.antigem.ui.browser.RepoPlugin
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM unit tests for [Phase4ToolsDevicePageHandler].
 * Uses kotlinx.serialization.json and an in-memory [FakeAdapter] (no Robolectric, no org.json).
 */
class Phase4ToolsDevicePageHandlerTest {

    private class FakeAdapter : Phase4ToolsDevicePageHandler.Adapter {
        // MCP
        var mcpList = mutableListOf(
            McpServerState(
                name = "browser_mcp",
                spec = McpServerSpec(serverName = "browser_mcp", serverUrl = "http://127.0.0.1:8767/browser"),
                status = "MCP_SERVER_STATUS_CONNECTED",
                isEnabled = true
            )
        )
        var mcpErr: String? = null
        val savedMcpSpecs = mutableListOf<McpServerSpec>()

        override fun mcpServers(): List<McpServerState> = mcpList.toList()
        override fun mcpError(): String? = mcpErr
        override suspend fun refreshMcpServers(): Result<Unit> = Result.success(Unit)
        override suspend fun toggleMcpServer(serverName: String, enabled: Boolean): Result<Unit> {
            mcpList = mcpList.map { if (it.name == serverName) it.copy(isEnabled = enabled) else it }.toMutableList()
            return Result.success(Unit)
        }
        override suspend fun saveMcpServer(spec: McpServerSpec): Result<Unit> {
            savedMcpSpecs += spec
            mcpList.removeAll { it.name == spec.serverName }
            mcpList.add(McpServerState(name = spec.serverName, spec = spec, status = "MCP_SERVER_STATUS_CONNECTED", isEnabled = !spec.disabled))
            return Result.success(Unit)
        }
        override suspend fun deleteMcpServer(serverName: String): Result<Unit> {
            mcpList.removeAll { it.name == serverName }
            return Result.success(Unit)
        }
        override fun localBridgePort(): Int = 8767
        override fun localDeviceId(): String = "super-secret-device-id"
        override fun extensionMcpServerName(extensionId: String): String = "extension_$extensionId"
        override fun extensionMcpUrl(extensionId: String): String = "http://127.0.0.1:8867/mcp?extension=$extensionId"

        // Skills & Plugins
        var scope = "GLOBAL"
        var skills = listOf(SkillDefinitionDto(path = "/skills/debug", name = "debug", displayName = "Debug", description = "Find bugs"))
        var installedPlugs = mutableListOf(InstalledPluginDto(name = "firebase", displayName = "Firebase", version = "1.0.0"))
        var catalogPlugs = listOf(
            BuildWithGooglePluginItemDto(plugin = BuildWithGooglePluginDto(name = "Firebase", uid = "firebase", description = "Firebase tools")),
            BuildWithGooglePluginItemDto(plugin = BuildWithGooglePluginDto(name = "Cloud Run", uid = "cloudrun", description = "Deploy to Cloud Run"))
        )
        var ghSkillsResult: Result<List<AgentSkillDto>> = Result.success(
            listOf(AgentSkillDto(id = "my-skill", name = "My Skill", description = "Custom skill", enabled = true))
        )

        override fun skillsFilterScope(): String = scope
        override fun setSkillsFilterScope(scope: String) { this.scope = scope }
        override fun allSkills(): List<SkillDefinitionDto> = skills
        override suspend fun refreshSkills(): Result<Unit> = Result.success(Unit)
        override fun installedPlugins(): List<InstalledPluginDto> = installedPlugs.toList()
        override fun googlePluginsCatalog(): List<BuildWithGooglePluginItemDto> = catalogPlugs
        override suspend fun refreshPlugins(): Result<Unit> = Result.success(Unit)
        override suspend fun installGooglePlugin(pluginId: String, pluginName: String): Result<Unit> {
            installedPlugs.add(InstalledPluginDto(name = pluginId, displayName = pluginName, version = "1.0.0"))
            return Result.success(Unit)
        }
        override suspend fun deleteInstalledPlugin(pluginId: String, pluginName: String): Result<Unit> {
            installedPlugs.removeAll { it.name == pluginId }
            return Result.success(Unit)
        }
        override suspend fun listAgyGitHubSkills(): Result<List<AgentSkillDto>> = ghSkillsResult
        override suspend fun installAgyGitHubSkill(source: String, subpath: String?): Result<List<String>> = Result.success(listOf("added-skill"))
        override suspend fun updateAgyGitHubSkill(id: String): Result<Unit> = Result.success(Unit)
        override suspend fun removeAgyGitHubSkill(id: String): Result<Unit> = Result.success(Unit)
        override suspend fun setAgyGitHubSkillEnabled(id: String, enabled: Boolean): Result<Unit> = Result.success(Unit)

        // WebView Extensions
        var extList = mutableListOf(
            BrowserExtension(id = "ext_1", name = "Helper Ext", version = "1.0", description = "Helper", toolCount = 2, isEnabled = true)
        )
        var repos = mutableListOf(PluginRepo("antigem", "antigem_plugins"))
        var listings = mutableMapOf(
            "antigem/antigem_plugins" to RepoListing(
                title = "Official",
                plugins = listOf(RepoPlugin(path = "notes", id = "notes_ext", name = "Notes Ext", version = "1.2", description = "Notes", iconUrl = "")),
                fromIndex = true
            )
        )
        var lastUninstalledDeleteData: Boolean? = null

        override fun extensions(): List<BrowserExtension> = extList.toList()
        override fun isExtensionHostRunning(): Boolean = true
        override fun extensionHostError(): String? = null
        override suspend fun refreshExtensions(): Result<Unit> = Result.success(Unit)
        override suspend fun setExtensionEnabled(id: String, enabled: Boolean): Result<Unit> {
            extList = extList.map { if (it.id == id) it.copy(isEnabled = enabled) else it }.toMutableList()
            return Result.success(Unit)
        }
        override suspend fun reloadExtension(id: String): Result<Unit> = Result.success(Unit)
        override suspend fun uninstallExtension(id: String, deleteData: Boolean): Result<Unit> {
            lastUninstalledDeleteData = deleteData
            extList.removeAll { it.id == id }
            return Result.success(Unit)
        }
        override fun pluginRepos(): List<PluginRepo> = repos.toList()
        override fun pluginRepoListings(): Map<String, RepoListing> = listings.toMap()
        override fun pluginRepoErrors(): Map<String, String> = emptyMap()
        override fun findPluginUpdate(ext: BrowserExtension): RepoPlugin? = null
        override fun isRepoPluginInstalled(repo: PluginRepo, plugin: RepoPlugin): Boolean = extList.any { it.id == plugin.id }
        override suspend fun refreshPluginRepos(): Result<Unit> = Result.success(Unit)
        override fun addPluginRepo(input: String): Result<PluginRepo> {
            val r = PluginRepo(input.substringBefore('/'), input.substringAfter('/'))
            repos.add(r)
            return Result.success(r)
        }
        override fun removePluginRepo(label: String): Boolean = repos.removeAll { it.label == label }
        override suspend fun installRepoPlugin(repoLabel: String, pluginPath: String): Result<BrowserExtension> =
            Result.success(BrowserExtension(id = pluginPath, name = pluginPath, version = "1.0", description = ""))

        // Servers
        // Adapter exposes setRemoteMode(); keep the property setter off that JVM name.
        @set:kotlin.jvm.JvmName("setRemoteModeState")
        var remoteMode = false
        var bridgeUrl = "http://127.0.0.1:1236"
        var hubUrl = "http://127.0.0.1:1237"
        var rawSecretToken = "SECRET_TOKEN_DO_NOT_LEAK_12345"
        var serverRestarted = false

        override fun activeServerModeLabel(): String = if (remoteMode) "Remote Server" else "Phone (Termux)"
        override fun localServerStatus(): LocalServerStatus = LocalServerStatus.Running(1000L)
        override fun isRemoteMode(): Boolean = remoteMode
        override fun setRemoteMode(enabled: Boolean) { remoteMode = enabled }
        override fun currentBridgeHttpUrl(): String = bridgeUrl
        override fun currentHubUrl(): String = hubUrl
        override suspend fun saveBridgeHttpUrl(url: String) { bridgeUrl = url }
        override suspend fun saveHubUrl(url: String) { hubUrl = url }
        override fun securityTokenLength(): Int = rawSecretToken.length
        override fun pcPhoneName(): String = "Pixel Test"
        override fun restartLocalServer() { serverRestarted = true }

        // GitHub
        var ghState = GitHubManager.State(
            ghInstalled = true,
            ghVersion = "gh version 2.60.0",
            signedIn = true,
            account = GitHubManager.Account(
                login = "octocat", id = 1L, name = "Octocat", email = "octo@example.com",
                avatarUrl = null, htmlUrl = "https://github.com/octocat", bio = null, company = null,
                location = null, blog = null, publicRepos = 5, privateRepos = 1, followers = 10,
                following = 2, plan = "pro", createdAt = null
            ),
            gitCredentialHelper = true,
            gitUserName = "Octocat",
            gitUserEmail = "octo@example.com",
            repos = listOf(
                GitHubManager.Repo(
                    fullName = "octocat/hello", name = "hello", owner = "octocat", description = "Hello repo",
                    isPrivate = false, isFork = false, isArchived = false,
                    htmlUrl = "https://github.com/octocat/hello", cloneUrl = "https://github.com/octocat/hello.git",
                    pushedAt = null, stars = 42, language = "Kotlin"
                )
            ),
            reposLoaded = true
        )
        var installGhCalled = false

        override suspend fun githubStatusNow(): GitHubManager.State = ghState
        override fun githubState(): GitHubManager.State = ghState
        override fun isGithubRemote(): Boolean = false
        override fun githubInstallGh() { installGhCalled = true }
        override suspend fun githubStartBrowserLogin(): GitHubManager.State {
            ghState = ghState.copy(login = GitHubManager.Login.WaitingForBrowser("ABCD-1234", "https://github.com/login/device"))
            return ghState
        }
        override fun githubCancelLogin() { ghState = ghState.copy(login = GitHubManager.Login.Idle) }
        override suspend fun githubLoginWithToken(token: String): GitHubManager.State {
            ghState = ghState.copy(signedIn = true, login = GitHubManager.Login.Idle)
            return ghState
        }
        override suspend fun githubLogout(): GitHubManager.State {
            ghState = ghState.copy(signedIn = false, account = null, message = "Signed out")
            return ghState
        }
        override suspend fun githubSetupGit(): GitHubManager.State = ghState.copy(gitCredentialHelper = true, message = "Configured")
        override suspend fun githubSetGitIdentity(name: String, email: String): GitHubManager.State {
            ghState = ghState.copy(gitUserName = name, gitUserEmail = email, message = "Saved")
            return ghState
        }
        override suspend fun githubReposNow(reload: Boolean): Result<List<GitHubManager.Repo>> = Result.success(ghState.repos)
        override suspend fun githubCloneNow(cloneUrl: String, folder: String?): Result<String> =
            Result.success("/data/home/${folder ?: "hello"}")

        override fun isAccessibilityServiceRunning(): Boolean = accessibilityRunning
        override fun isAccessibilityEnabledInSettings(): Boolean = accessibilityRunning
        override fun canTakeAccessibilityScreenshots(): Boolean = true
        override fun deviceAccessDescription(): String = "ADB (localhost:5555)"
        override fun automationTools(): List<String> = listOf("android_get_status", "android_tap")
        override suspend fun enableAccessibilityViaShell(): Result<Unit> {
            accessibilityRunning = true
            return Result.success(Unit)
        }
        override fun isVScreenSupported(): Boolean = true
        override fun isVScreenEnabled(): Boolean = vscreenEnabled
        override fun setVScreenEnabled(on: Boolean) { vscreenEnabled = on }
        override fun vscreenSize(): VScreen.Size = vscreenSizeVal
        override fun setVScreenSize(size: VScreen.Size) { vscreenSizeVal = size }
        override fun vscreenState(): VScreen.State = VScreen.State(phase = VScreen.Phase.OFF)

        // ADB Connect
        var accessMode = DeviceAccess.Mode.ADB
        var adbSt = AdbConnectManager.State(
            adbInstalled = true,
            adbVersion = "Android Debug Bridge version 1.0.41",
            host = "localhost",
            devices = listOf(AdbConnectManager.Device("localhost:5555", "device"))
        )
        var lastConnectHost: String? = null
        var lastConnectPort: Int? = null
        var lastPairHost: String? = null
        var lastPairPort: Int? = null
        var lastPairCode: String? = null

        override fun deviceAccessMode(): DeviceAccess.Mode = accessMode
        override fun setDeviceAccessMode(mode: DeviceAccess.Mode) { accessMode = mode }
        override fun adbState(): AdbConnectManager.State = adbSt
        override fun adbSetHost(host: String) { adbSt = adbSt.copy(host = host); lastConnectHost = host; lastPairHost = host }
        override fun adbSetAutoReconnect(enabled: Boolean) { adbSt = adbSt.copy(autoReconnect = enabled) }
        override fun adbConnect(port: Int?) { lastConnectPort = port }
        override fun adbPairManually(port: Int, code: String) { lastPairPort = port; lastPairCode = code }
        override fun adbDisconnect(serial: String) { adbSt = adbSt.copy(devices = adbSt.devices.filterNot { it.serial == serial }) }
        override fun adbDisconnectAll() { adbSt = adbSt.copy(devices = emptyList()) }
        override fun adbInstall() {}
        override suspend fun adbRefresh() {}
        override fun shizukuStatus(): ShizukuShell.Status = ShizukuShell.Status(installed = true, running = true, granted = true, uid = 2000, version = 13)
        override fun rootState(): RootShell.State = RootShell.State(check = RootShell.Check.NO_SU)
        override suspend fun refreshShellStatus() {}

        )

        override fun themeState() = Phase4ToolsDevicePageHandler.ThemeState(
            "SYSTEM", listOf("light_default" to "Default"), listOf("dark_default" to "Default"), "light_default", "dark_default"
        )
        override suspend fun setThemeMode(mode: String) = Unit
        override suspend fun selectTheme(themeId: String): Result<Unit> = Result.success(Unit)
        override suspend fun appearanceState() = Phase4ToolsDevicePageHandler.AppearanceState(
            1f, 1f, true, 2, true, false, "RIGHT", 16, listOf("newchat")
        )
        override suspend fun setAppearance(key: String, value: JsonElement?): Result<Unit> = Result.success(Unit)
        override fun filePickerState() = Phase4ToolsDevicePageHandler.FilePickerState(false, false, false, false, "/home")
        override fun setFilePickerOption(key: String, on: Boolean) = Unit
    }

    private fun assertValidPageSchema(page: JsonObject, expectedId: String) {
        assertEquals(expectedId, page["id"]!!.jsonPrimitive.content)
        assertTrue(page["title"]!!.jsonPrimitive.content.isNotBlank())
        val sections = page["sections"]!!.jsonArray
        assertTrue("Page $expectedId should have sections", sections.isNotEmpty())
        sections.forEach { secEl ->
            val sec = secEl.jsonObject
            assertTrue(sec["id"]!!.jsonPrimitive.content.isNotBlank())
            sec["items"]!!.jsonArray.forEach { itemEl ->
                val kind = itemEl.jsonObject["kind"]!!.jsonPrimitive.content
                assertNotEquals("action", kind)
                assertTrue("Invalid item kind '$kind' on $expectedId", kind in WebSyncPageSchema.VALID_SETTING_ITEM_KINDS)
            }
        }
    }


    @Test
    fun serversValidatesHttpUrlsAndNeverExposesRawSecurityToken() = runTest {
        val adapter = FakeAdapter()
        val handler = Phase4ToolsDevicePageHandler(adapter)

        val pageJson = handler.buildPage("SERVERS")!!.toString()
        assertFalse("Raw security token must never appear on SERVERS page", pageJson.contains(adapter.rawSecretToken))
        assertTrue(pageJson.contains("Configured ("))

        // Reject invalid schemes & empty/malformed URLs
        for (bad in listOf("", "ftp://example.com", "javascript:alert(1)", "http://", "not a url")) {
            val res = handler.handleChange("SERVERS", "remote_bridge_url", null, JsonPrimitive(bad))
            assertFalse("Expected rejection for '$bad'", res.ok)
            assertEquals("http://127.0.0.1:1236", adapter.bridgeUrl)
        }

        val okBridge = handler.handleChange("SERVERS", "remote_bridge_url", null, JsonPrimitive("https://my.vps.example.com:8443/"))
        assertTrue(okBridge.ok)
        assertEquals("warning", okBridge.level)
        assertEquals("https://my.vps.example.com:8443", adapter.bridgeUrl)

        val okHub = handler.handleChange("SERVERS", "remote_hub_url", null, JsonPrimitive("http://10.0.0.2:1237"))
        assertTrue(okHub.ok)
        assertEquals("http://10.0.0.2:1237", adapter.hubUrl)

        val fallbackPick = handler.handleAction("SERVERS", "pick_ssh_key", null, null, null)
        assertFalse(fallbackPick.ok)
        assertTrue(fallbackPick.androidOnlyFallback)

        val fallbackQr = handler.handleAction("SERVERS", "pair_pc_qr", null, null, null)
        assertFalse(fallbackQr.ok)
        assertTrue(fallbackQr.androidOnlyFallback)
    }

    @Test
    fun adbConnectValidatesHostAndPortRangeAndSplitsHostPort() = runTest {
        val adapter = FakeAdapter()
        val handler = Phase4ToolsDevicePageHandler(adapter)

        // Invalid ports rejected
        for (badPort in listOf("0", "65536", "-1", "abc")) {
            val res = handler.handleAction(
                "ADB_CONNECT",
                "adb_connect",
                null,
                null,
                buildJsonObject { put("host", "192.168.1.10"); put("port", badPort) }
            )
            assertFalse("Port '$badPort' should be rejected", res.ok)
        }

        // Blank host rejected
        val blankHost = handler.handleAction("ADB_CONNECT", "adb_connect", null, null, buildJsonObject { put("host", "  ") })
        assertFalse(blankHost.ok)

        // Split host:port parsed cleanly
        val splitConnect = handler.handleAction(
            "ADB_CONNECT",
            "adb_connect",
            null,
            null,
            buildJsonObject { put("host", "192.168.1.50:37421"); put("port", "") }
        )
        assertTrue(splitConnect.ok)
        assertEquals("Started; tap Refresh to check progress", splitConnect.message)
        assertEquals("192.168.1.50", adapter.lastConnectHost)
        assertEquals(37421, adapter.lastConnectPort)

        // Pair validation + success
        val badCode = handler.handleAction(
            "ADB_CONNECT",
            "adb_pair",
            null,
            null,
            buildJsonObject { put("host", "192.168.1.50"); put("port", "40123"); put("pairingCode", "123") }
        )
        assertFalse(badCode.ok)

        val okPair = handler.handleAction(
            "ADB_CONNECT",
            "adb_pair",
            null,
            null,
            buildJsonObject { put("host", "192.168.1.50"); put("port", "40123"); put("pairingCode", "654321") }
        )
        assertTrue(okPair.ok)
        assertEquals("Started; tap Refresh to check progress", okPair.message)
        assertEquals("192.168.1.50", adapter.lastPairHost)
        assertEquals(40123, adapter.lastPairPort)
        assertEquals("654321", adapter.lastPairCode)

        // Android-only fallbacks
        assertTrue(handler.handleAction("ADB_CONNECT", "open_wireless_debugging", null, null, null).androidOnlyFallback)
        assertTrue(handler.handleAction("ADB_CONNECT", "open_shizuku", null, null, null).androidOnlyFallback)
    }




    @Test
    fun mcpPresetsAndCustomServerValidateAndPersist() = runTest {
        val adapter = FakeAdapter()
        val handler = Phase4ToolsDevicePageHandler(adapter)

        val stitchMissingKey = handler.handleAction("MCP", "agy_mcp_presets", null, "stitch", buildJsonObject { put("apiKey", "") })
        assertFalse(stitchMissingKey.ok)

        val stitchOk = handler.handleAction("MCP", "agy_mcp_presets", null, "stitch", buildJsonObject { put("apiKey", "stitch-key-123") })
        assertTrue(stitchOk.ok)
        assertTrue(adapter.savedMcpSpecs.any { it.serverName == "stitch" && it.headers["X-Goog-Api-Key"] == "stitch-key-123" })

        val badUrl = handler.handleAction(
            "MCP",
            "agy_mcp_servers",
            null,
            "add",
            buildJsonObject { put("name", "bad"); put("transport", "remote"); put("url", "ftp://bad") }
        )
        assertFalse(badUrl.ok)

        val toggleRes = handler.handleChange("MCP", "agy_mcp_servers", "browser_mcp", JsonPrimitive(false))
        assertTrue(toggleRes.ok)
        assertFalse(adapter.mcpList.first { it.name == "browser_mcp" }.isEnabled)
    }
}
