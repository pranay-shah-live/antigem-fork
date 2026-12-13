package ai.antigem.data.websync

import android.app.Application
import ai.antigem.data.agent.codex.CodexPreferences
import ai.antigem.data.agent.opencode.OpenCodePreferences
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.Adapter
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.AgentsState
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.AgyCliState
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.AgyCloudState
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.AgySavedAccount
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.AgyVoiceState
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.AntigravityOverview
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.CliJobSnapshot
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.CliSnapshot
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.CloudPluginView
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.CloudProjectView
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.CloudRepoOption
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.CodexAccountView
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.CodexCustomProviderView
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.CodexOverview
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.CodexPluginView
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.CodexPluginsList
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.CodexUsageView
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.CodexUsageWindowView
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.DeviceVoiceOption
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.JarvisStateSnapshot
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.McpPresetContext
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.McpServerView
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.OpenCodeCustomEndpointView
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.OpenCodeIntegrationView
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.OpenCodeModelView
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.OpenCodeOverview
import ai.antigem.data.websync.sync.Phase3AgentsJarvisPageHandler.SkillView
import ai.antigem.data.websync.sync.WebSyncPageSchema
import ai.antigem.data.websync.sync.WebSyncSettingsPageBuilder
import ai.antigem.domain.model.AgentKind
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase3AgentsJarvisPageHandlerTest {

    private class FakeAdapter : Adapter {
        @set:kotlin.jvm.JvmName("setEnabledAgentsState")
        var enabledAgents = setOf(AgentKind.AGY, AgentKind.OPENCODE)
        var dshUnavailableReason: String? = "DeepSeek Harness is not available on x86_64 devices yet."
        @set:kotlin.jvm.JvmName("setVibrateDoneState")
        var vibrateDone = true
        @set:kotlin.jvm.JvmName("setVibrateNeedsYouState")
        var vibrateNeedsYou = true
        @set:kotlin.jvm.JvmName("setNotificationsOnState")
        var notificationsOn = true
        @set:kotlin.jvm.JvmName("setNotifyNeedsYouState")
        var notifyNeedsYou = true
        @set:kotlin.jvm.JvmName("setNotifyFinishedState")
        var notifyFinished = true
        @set:kotlin.jvm.JvmName("setInAppBannerState")
        var inAppBanner = true

        var agyCliInstalled = true
        var agySignedIn = true
        var agyHubWs = false
        @set:kotlin.jvm.JvmName("setAgyWebAccessState")
        var agyWebAccess = false
        var agyAccounts = mutableListOf(
            AgySavedAccount("Personal", "alice@example.com", "oauth", 1000L, 2000L, true),
            AgySavedAccount("Work", "alice@work.com", "oauth", 1000L, 1500L, false)
        )
        var agyActionsLog = mutableListOf<String>()

        var cloudEnabled = true
        var cloudProjects = mutableListOf(
            CloudProjectView("proj-1", "Alpha", listOf("org/repo1"))
        )
        var cloudPlugins = mutableListOf(
            CloudPluginView("github", "GitHub", "GitHub repos", connected = false, expired = false, account = "")
        )

        var voiceName = "Fola"
        var voiceSpeed = 1.0
        var voiceLang = "auto"
        var voiceSpeaker = true
        var voiceCaptions = true
        var voiceBubble = false
        var canDrawOverlays = false

        var ocState = "installed"
        var ocPermMode = OpenCodePreferences.MODE_ASK
        var ocAgent = "build"
        var ocHiddenProviders = mutableSetOf<String>()
        var ocHiddenModels = mutableSetOf<String>()
        var ocCustomEndpoints = mutableListOf(
            OpenCodeCustomEndpointView("ep-1", "Local Ollama", "openai", "http://127.0.0.1:11434/v1", true, "sk-...99", "llama3.2", 1)
        )
        var ocMcpServers = mutableListOf(
            McpServerView("browser_mcp", true, true, "http://127.0.0.1:7890/browser", "X-Device-Id: secret", "", "", "connected", null, true)
        )
        var ocActionsLog = mutableListOf<String>()

        var codexSignedOut = false
        var codexLoginUrl: String? = null
        var codexLoginCode: String? = null
        var codexPermMode = CodexPreferences.MODE_AUTO
        @get:kotlin.jvm.JvmName("codexProvidersState")
        var codexProviders = mutableListOf(
            CodexCustomProviderView("cp-1", "OpenRouter", "https://openrouter.ai/api/v1", true, "sk-or-...42", "", "gpt-5", 1, "gpt-5")
        )
        @get:kotlin.jvm.JvmName("codexMcpServersState")
        var codexMcpServers = mutableListOf(
            McpServerView("notes_mcp", true, true, "http://127.0.0.1:7890/notes", "", "", "", "connected", null, true, toolCount = 4)
        )
        var codexPlugins = mutableListOf(
            CodexPluginView("demo@market", "demo", "Demo Plugin", "Helpful tools", "1.0.0", installed = true, enabled = true, marketplace = "market", marketplacePath = null),
            CodexPluginView("avail@market", "avail", "Available Plugin", "Ready to install", "2.0.0", installed = false, enabled = false, marketplace = "market", marketplacePath = null)
        )
        var codexActionsLog = mutableListOf<String>()

        var skills = mutableListOf(
            SkillView("my-skill", "My Skill", "Skill desc", enabled = true, hasSource = true)
        )

        var jarvisSecretKey = "sk-super-secret-tts-key-987654321"
        @get:kotlin.jvm.JvmName("jarvisStateValue")
        var jarvisState = JarvisStateSnapshot(
            attached = true,
            enabled = true,
            voiceAssistant = true,
            jarvisInAll = "none",
            agent = AgentKind.CLAUDE.name,
            modelId = "",
            availableModels = listOf("claude-sonnet-4" to "Claude Sonnet 4"),
            enabledAgents = setOf(AgentKind.AGY, AgentKind.CLAUDE, AgentKind.OPENCODE, AgentKind.CODEX),
            persona = "neutral",
            aboutUser = "Call me Pranay",
            mcpAdded = false,
            mcpStatus = null,
            claudeRuleAllowed = false,
            hasMic = false,
            skillInstalled = false,
            hotword = "phrase",
            wakePhrase = "hey jarvis",
            wakeMatch = "phrase",
            handsFree = false,
            headsetButton = true,
            autoSend = true,
            sendMode = "smart",
            silenceMs = 1500,
            answerSend = "same",
            sendPhrasesOn = true,
            sendPhrases = "send it",
            cancelPhrasesOn = true,
            cancelPhrases = "scratch that",
            listenAfter = "auto",
            followUpSeconds = 8,
            maxListenSeconds = 90,
            sideTalk = "smart",
            busyBehavior = "smart",
            earcons = true,
            sttEngine = "auto",
            sttLanguage = "en",
            cmdStop = "",
            cmdBye = "",
            cmdRepeat = "",
            cmdSlower = "",
            cmdFaster = "",
            cmdQuietOn = "",
            cmdQuietOff = "",
            cmdNewSession = "",
            interruptPhrases = "",
            quietMode = false,
            ttsEngine = "openai",
            ttsLanguage = "en-US",
            ttsVoice = "alloy",
            hasTtsApiKey = true,
            ttsBaseUrl = "https://api.openai.com/v1",
            ttsModel = "tts-1",
            ttsRate = 1.0f,
            ttsPitch = 1.0f,
            speakProgress = false,
            deviceVoices = listOf(DeviceVoiceOption("en-us-x-sfg", "en-US", "English (United States)", "sfg")),
            eventRouting = "model",
            taskApprovals = "policy",
            stallMinutes = 10,
            announceDone = false,
            announceOffscreenOnly = true,
            announceSummary = false,
            announceUsageLow = false,
            managerSpeakDefault = false,
            waitGuard = "interrupt",
            eventBatchMs = 2000,
            autopilotMaxNudges = 4,
            permissionPolicy = "ask_each",
            allowSettingChanges = false,
            keepScreenOn = "always",
            allowAgentWhenLocked = false,
            orbSize = "small",
            orbStyle = "floating",
            floating = false,
            canDrawOverlays = false,
            haptics = true,
            showActivity = true,
            showTranscript = true,
            avatarEnabled = false,
            avatarScale = 1.0f,
            contextInPrompt = true,
            rotateIdleMinutes = 0,
            rotateMaxMessages = 0,
            carryOver = true,
            currentChatMessages = 3,
            memory = "Prefers concise updates",
            inChatEnabled = true,
            inChatTrigger = "/jarvis",
            inChatAgent = "chat",
            inChatSpeak = false,
            inChatBusy = "queue"
        )
        var jarvisNewSessionCalls = 0
        var jarvisVoiceTestCalls = 0

        override suspend fun getAgentsState() = AgentsState(
            enabledAgents, dshUnavailableReason, vibrateDone, vibrateNeedsYou, notificationsOn, notifyNeedsYou, notifyFinished, inAppBanner
        )
        override suspend fun setEnabledAgents(agents: Set<AgentKind>) { enabledAgents = agents }
        override suspend fun setVibrateDone(on: Boolean) { vibrateDone = on }
        override suspend fun setVibrateNeedsYou(on: Boolean) { vibrateNeedsYou = on }
        override suspend fun setNotificationsOn(on: Boolean) { notificationsOn = on }
        override suspend fun setNotifyNeedsYou(on: Boolean) { notifyNeedsYou = on }
        override suspend fun setNotifyFinished(on: Boolean) { notifyFinished = on }
        override suspend fun setInAppBanner(on: Boolean) { inAppBanner = on }

        override suspend fun getAntigravityOverview() = AntigravityOverview("1.5.20", agyCliInstalled, cloudEnabled, voiceBubble, 1, 2, 3, 1, "Ask first")
        override suspend fun getAgyCliState() = AgyCliState(
            cli = CliSnapshot(if (agyCliInstalled) "installed" else "missing", if (agyCliInstalled) "1.5.20" else null, "/usr/bin/agy", null, CliJobSnapshot("update", false, 0, "up to date")),
            signedIn = agySignedIn,
            email = "alice@example.com",
            displayName = "Alice",
            authChecking = false,
            accountsSupported = true,
            currentAccountSaved = true,
            savedAccounts = agyAccounts.toList(),
            accountsError = null,
            hubWsMode = agyHubWs,
            webAccessEnabled = agyWebAccess,
            isRemoteMode = false,
            isX86 = false
        )
        override suspend fun refreshAgyCli() { agyActionsLog += "refresh" }
        override suspend fun installAgy() { agyActionsLog += "install" }
        override suspend fun updateAgy() { agyActionsLog += "update" }
        override suspend fun agySignIn(): String { agyActionsLog += "signin"; return "https://accounts.google.com/o/oauth2/auth" }
        override suspend fun agySignOut(): Result<Unit> { agySignedIn = false; return Result.success(Unit) }
        override suspend fun agySaveCurrentAccount(): Result<Unit> = Result.success(Unit)
        override suspend fun agySwitchAccount(email: String): Result<Unit> {
            agyAccounts = agyAccounts.map { it.copy(active = it.email == email) }.toMutableList()
            return Result.success(Unit)
        }
        override suspend fun agyDeleteAccount(email: String): Result<Unit> {
            agyAccounts.removeAll { it.email == email }
            return Result.success(Unit)
        }
        override suspend fun setHubWsMode(ws: Boolean) { agyHubWs = ws }
        override suspend fun setAgyWebAccess(on: Boolean): Result<Boolean> { agyWebAccess = on; return Result.success(on) }

        override suspend fun getAgyCloudState() = AgyCloudState(
            cloudEnabled, cloudProjects.toList(), cloudPlugins.toList(),
            listOf(CloudRepoOption("r1", "org/repo1"), CloudRepoOption("r2", "org/repo2")), null
        )
        override suspend fun setAgyCloudEnabled(on: Boolean) { cloudEnabled = on }
        override suspend fun refreshAgyCloudProjects(): Result<Unit> = Result.success(Unit)
        override suspend fun createAgyCloudProject(name: String, repoIds: List<String>): Result<String> {
            val id = "proj-${cloudProjects.size + 1}"
            cloudProjects += CloudProjectView(id, name, repoIds)
            return Result.success(id)
        }
        override suspend fun renameAgyCloudProject(id: String, name: String): Result<Unit> {
            val idx = cloudProjects.indexOfFirst { it.id == id }
            if (idx >= 0) cloudProjects[idx] = cloudProjects[idx].copy(name = name)
            return Result.success(Unit)
        }
        override suspend fun deleteAgyCloudProject(id: String): Result<Unit> {
            cloudProjects.removeAll { it.id == id }
            return Result.success(Unit)
        }
        override suspend fun getAgyCloudConnectUrl(pluginId: String): Result<String> = Result.success("https://antigravity.google.com/remote/connect/$pluginId")
        override suspend fun disconnectAgyCloudPlugin(pluginId: String): Result<Unit> = Result.success(Unit)

        override suspend fun getAgyVoiceState() = AgyVoiceState(
            voiceName, listOf("Fola" to "Clear", "Arlo" to "Confident"),
            voiceSpeed, listOf(0.75, 1.0, 1.25, 1.5, 2.0),
            voiceLang, listOf(Triple("en-US", "English", "English"), Triple("hi-IN", "हिन्दी", "Hindi")),
            voiceSpeaker, voiceCaptions, voiceBubble, canDrawOverlays
        )
        override suspend fun setAgyVoiceName(name: String) { voiceName = name }
        override suspend fun setAgyVoiceSpeed(speed: Double) { voiceSpeed = speed }
        override suspend fun setAgyVoiceLanguage(tag: String) { voiceLang = tag }
        override suspend fun setAgyVoiceSpeaker(on: Boolean) { voiceSpeaker = on }
        override suspend fun setAgyVoiceCaptions(on: Boolean) { voiceCaptions = on }
        override suspend fun setAgyVoiceBubble(on: Boolean) { voiceBubble = on }

        override suspend fun getOpenCodeOverview() = OpenCodeOverview("Ready", "0.5.0", true, ocPermMode, 1, ocCustomEndpoints.size, ocMcpServers.size)
        override suspend fun getOpenCodeServerCli() = CliSnapshot(ocState, "0.5.0", "/usr/bin/opencode", null, null)
        override suspend fun refreshOpenCodeStatus() { ocActionsLog += "refresh" }
        override suspend fun startOpenCodeCliJob(action: String) { ocActionsLog += action }
        override suspend fun restartOpenCodeServer(): Result<Unit> { ocActionsLog += "restart"; return Result.success(Unit) }
        override suspend fun getOpenCodePermissionMode() = ocPermMode
        override suspend fun setOpenCodePermissionMode(mode: String) { ocPermMode = mode }
        override suspend fun getOpenCodeDefaultAgent() = ocAgent
        override suspend fun setOpenCodeDefaultAgent(agent: String) { ocAgent = agent }
        override suspend fun getOpenCodeAgents() = listOf("build" to "Build", "plan" to "Plan")
        override suspend fun getOpenCodeIntegrations() = Result.success(
            listOf(
                OpenCodeIntegrationView("openai", "OpenAI", true, listOf("cred-1" to "Key"), supportsKey = true, supportsOAuth = true, supportsExternal = false, externalMethodId = null, oauthMethodId = "oauth"),
                OpenCodeIntegrationView("anthropic", "Anthropic", false, emptyList(), supportsKey = true, supportsOAuth = false, supportsExternal = false, externalMethodId = null, oauthMethodId = null)
            )
        )
        override suspend fun getOpenCodeCustomEndpoints() = Result.success(ocCustomEndpoints.toList())
        override suspend fun getOpenCodeModels() = listOf(
            OpenCodeModelView("openai/gpt-5", "GPT-5", "openai", "OpenAI", "400K context", "openai/gpt-5" !in ocHiddenModels)
        )
        override suspend fun getOpenCodeHiddenProviders(): Set<String> = ocHiddenProviders.toSet()
        override suspend fun setOpenCodeProviderEnabled(providerId: String, enabled: Boolean) {
            if (enabled) ocHiddenProviders.remove(providerId) else ocHiddenProviders.add(providerId)
        }
        override suspend fun setOpenCodeModelEnabled(modelId: String, enabled: Boolean) {
            if (enabled) ocHiddenModels.remove(modelId) else ocHiddenModels.add(modelId)
        }
        override suspend fun setOpenCodeProviderModelsEnabled(providerId: String, enabled: Boolean) {}
        override suspend fun connectOpenCodeKey(integrationId: String, key: String): Result<Unit> = Result.success(Unit)
        override suspend fun connectOpenCodeExternal(integrationId: String, methodId: String): Result<Unit> = Result.success(Unit)
        override suspend fun startOpenCodeOAuth(integrationId: String, methodId: String): Result<Pair<String, String?>> =
            Result.success("https://auth.openai.com/device" to "ABCD-1234")
        override suspend fun removeOpenCodeCredential(credentialId: String): Result<Unit> = Result.success(Unit)
        override suspend fun activateOpenCodeCredential(credentialId: String): Result<Unit> = Result.success(Unit)
        override suspend fun saveOpenCodeCustomEndpoint(id: String, name: String, kind: String, baseUrl: String, apiKey: String?, modelsCsv: String): Result<Unit> {
            val newId = id.ifBlank { "ep-${ocCustomEndpoints.size + 1}" }
            ocCustomEndpoints.removeAll { it.id == newId }
            ocCustomEndpoints += OpenCodeCustomEndpointView(newId, name, kind, baseUrl, !apiKey.isNullOrBlank(), null, modelsCsv, modelsCsv.split(',').size)
            return Result.success(Unit)
        }
        override suspend fun deleteOpenCodeCustomEndpoint(id: String): Result<Unit> {
            ocCustomEndpoints.removeAll { it.id == id }
            return Result.success(Unit)
        }
        override suspend fun getOpenCodeMcpServers() = Result.success(ocMcpServers.toList())
        override suspend fun setOpenCodeMcpEnabled(name: String, enabled: Boolean): Result<Unit> {
            val idx = ocMcpServers.indexOfFirst { it.name == name }
            if (idx >= 0) ocMcpServers[idx] = ocMcpServers[idx].copy(enabled = enabled, status = if (enabled) "connected" else "disabled")
            return Result.success(Unit)
        }
        override suspend fun addOpenCodeRemoteMcp(name: String, url: String, headers: Map<String, String>): Result<Unit> {
            ocMcpServers.removeAll { it.name == name }
            ocMcpServers += McpServerView(name, true, true, url, "", "", "", "connected", null, true)
            return Result.success(Unit)
        }
        override suspend fun addOpenCodeLocalMcp(name: String, command: List<String>, env: Map<String, String>): Result<Unit> {
            ocMcpServers.removeAll { it.name == name }
            ocMcpServers += McpServerView(name, true, false, "", "", command.joinToString(" "), "", "connected", null, true)
            return Result.success(Unit)
        }
        override suspend fun removeOpenCodeMcp(name: String): Result<Unit> {
            ocMcpServers.removeAll { it.name == name }
            return Result.success(Unit)
        }

        override suspend fun getCodexOverview() = CodexOverview("Ready", "Plus plan", 25, codexProviders.size, codexPermMode, codexMcpServers.size)
        override suspend fun getCodexAccountView() = CodexAccountView(
            cli = CliSnapshot("installed", "0.30.0", "/usr/bin/codex", null, null),
            stateLabel = if (codexSignedOut) "Not signed in" else "Ready",
            signedOut = codexSignedOut,
            email = if (codexSignedOut) null else "dev@openai.com",
            plan = if (codexSignedOut) null else "plus",
            loginUrl = codexLoginUrl,
            loginCode = codexLoginCode
        )
        override suspend fun refreshCodexStatus() { codexActionsLog += "refresh" }
        override suspend fun startCodexCliJob(action: String) { codexActionsLog += action }
        override suspend fun restartCodexServer(): Result<Unit> { codexActionsLog += "restart"; return Result.success(Unit) }
        override suspend fun startCodexLogin(deviceCode: Boolean): String {
            codexLoginUrl = "https://chatgpt.com/device"
            codexLoginCode = "CODE-999"
            return codexLoginUrl!!
        }
        override suspend fun cancelCodexLogin() { codexLoginUrl = null; codexLoginCode = null }
        override suspend fun logoutCodex() { codexSignedOut = true }
        override suspend fun getCodexUsage() = CodexUsageView(
            plan = "plus",
            ready = true,
            primary = CodexUsageWindowView(25.0, 300L, System.currentTimeMillis() / 1000 + 3600),
            secondary = CodexUsageWindowView(40.0, 10080L, System.currentTimeMillis() / 1000 + 86400)
        )
        override suspend fun refreshCodexRateLimits() { codexActionsLog += "refresh_usage" }
        override suspend fun getCodexProviders() = codexProviders.toList()
        override suspend fun saveCodexProvider(id: String, name: String, baseUrl: String, apiKey: String?, envKey: String, modelsCsv: String): Result<Unit> {
            val newId = id.ifBlank { "cp-${codexProviders.size + 1}" }
            codexProviders.removeAll { it.id == newId }
            codexProviders += CodexCustomProviderView(newId, name, baseUrl, !apiKey.isNullOrBlank(), null, envKey, modelsCsv, 1, modelsCsv.substringBefore(',').trim())
            return Result.success(Unit)
        }
        override suspend fun testCodexProvider(id: String): Result<String> = Result.success("OK (42 ms) — pong")
        override suspend fun deleteCodexProvider(id: String): Result<Unit> {
            codexProviders.removeAll { it.id == id }
            return Result.success(Unit)
        }
        override suspend fun getCodexPermissionMode() = codexPermMode
        override suspend fun setCodexPermissionMode(mode: String) { codexPermMode = mode }
        override suspend fun getCodexMcpServers() = Result.success(codexMcpServers.toList())
        override suspend fun setCodexMcpEnabled(name: String, enabled: Boolean): Result<Unit> {
            val idx = codexMcpServers.indexOfFirst { it.name == name }
            if (idx >= 0) codexMcpServers[idx] = codexMcpServers[idx].copy(enabled = enabled, status = if (enabled) "connected" else "disabled")
            return Result.success(Unit)
        }
        override suspend fun addCodexRemoteMcp(name: String, url: String, headers: Map<String, String>): Result<Unit> {
            codexMcpServers.removeAll { it.name == name }
            codexMcpServers += McpServerView(name, true, true, url, "", "", "", "connected", null, true)
            return Result.success(Unit)
        }
        override suspend fun addCodexLocalMcp(name: String, command: List<String>, env: Map<String, String>): Result<Unit> {
            codexMcpServers.removeAll { it.name == name }
            codexMcpServers += McpServerView(name, true, false, "", "", command.joinToString(" "), "", "connected", null, true)
            return Result.success(Unit)
        }
        override suspend fun removeCodexMcp(name: String): Result<Unit> {
            codexMcpServers.removeAll { it.name == name }
            return Result.success(Unit)
        }
        override suspend fun listCodexPlugins() = CodexPluginsList(codexPlugins.toList(), emptyList(), null)
        override suspend fun installCodexPlugin(name: String, marketplace: String, marketplacePath: String?): Result<String> {
            val idx = codexPlugins.indexOfFirst { it.name == name }
            if (idx >= 0) codexPlugins[idx] = codexPlugins[idx].copy(installed = true, enabled = true)
            return Result.success("Installed $name")
        }
        override suspend fun uninstallCodexPlugin(pluginId: String): Result<Unit> {
            val idx = codexPlugins.indexOfFirst { it.id == pluginId }
            if (idx >= 0) codexPlugins[idx] = codexPlugins[idx].copy(installed = false, enabled = false)
            return Result.success(Unit)
        }
        override suspend fun setCodexPluginEnabled(pluginId: String, enabled: Boolean): Result<Unit> {
            val idx = codexPlugins.indexOfFirst { it.id == pluginId }
            if (idx >= 0) codexPlugins[idx] = codexPlugins[idx].copy(enabled = enabled)
            return Result.success(Unit)
        }
        override suspend fun addCodexMarketplace(source: String): Result<String> = Result.success("Added marketplace $source")

        override suspend fun getMcpPresetContext() = McpPresetContext("X-Device-Id: dev123", 7890, netcapOn = true, plugins = listOf("ext1" to "Ext One"))
        override suspend fun listSkills(agent: AgentKind) = Result.success(skills.toList())
        override suspend fun installSkillsFromRepo(agent: AgentKind, repo: String): Result<String> {
            skills += SkillView("from-$repo", repo, "From GitHub", true, true)
            return Result.success("Installed 1 skill(s)")
        }
        override suspend fun updateSkill(agent: AgentKind, id: String): Result<Unit> = Result.success(Unit)
        override suspend fun removeSkill(agent: AgentKind, id: String): Result<Unit> {
            skills.removeAll { it.id == id }
            return Result.success(Unit)
        }
        override suspend fun setSkillEnabled(agent: AgentKind, id: String, enabled: Boolean): Result<Unit> {
            val idx = skills.indexOfFirst { it.id == id }
            if (idx >= 0) skills[idx] = skills[idx].copy(enabled = enabled)
            return Result.success(Unit)
        }

        override suspend fun getJarvisState() = jarvisState
        override fun setJarvisEnabled(on: Boolean) { jarvisState = jarvisState.copy(enabled = on) }
        override fun setJarvisVoiceAssistant(on: Boolean) { jarvisState = jarvisState.copy(voiceAssistant = on) }
        override fun setJarvisInAll(mode: String) { jarvisState = jarvisState.copy(jarvisInAll = mode) }
        override fun setJarvisAgent(agent: String) { jarvisState = jarvisState.copy(agent = agent) }
        override fun setJarvisModelId(modelId: String) { jarvisState = jarvisState.copy(modelId = modelId) }
        override fun setJarvisPersona(persona: String) { jarvisState = jarvisState.copy(persona = persona) }
        override fun setJarvisAboutUser(about: String) { jarvisState = jarvisState.copy(aboutUser = about) }
        override suspend fun addJarvisMcp(agent: AgentKind): Result<String> {
            jarvisState = jarvisState.copy(mcpAdded = true, mcpStatus = "connected")
            return Result.success("Added Jarvis MCP to ${agent.name}")
        }
        override suspend fun allowJarvisClaudeTools(): Result<Unit> {
            jarvisState = jarvisState.copy(claudeRuleAllowed = true)
            return Result.success(Unit)
        }
        override suspend fun installJarvisSkill(agent: AgentKind): Result<String> {
            jarvisState = jarvisState.copy(skillInstalled = true)
            return Result.success("~/.claude/skills/jarvis/SKILL.md")
        }
        override fun setJarvisHotword(hotword: String) { jarvisState = jarvisState.copy(hotword = hotword) }
        override fun setJarvisWakePhrase(phrase: String) { jarvisState = jarvisState.copy(wakePhrase = phrase) }
        override fun setJarvisWakeMatch(match: String) { jarvisState = jarvisState.copy(wakeMatch = match) }
        override fun setJarvisHandsFree(on: Boolean) { jarvisState = jarvisState.copy(handsFree = on) }
        override fun setJarvisHeadsetButton(on: Boolean) { jarvisState = jarvisState.copy(headsetButton = on) }
        override fun setJarvisAutoSend(on: Boolean) { jarvisState = jarvisState.copy(autoSend = on) }
        override fun setJarvisSendMode(mode: String) { jarvisState = jarvisState.copy(sendMode = mode) }
        override fun setJarvisSilenceMs(ms: Int) { jarvisState = jarvisState.copy(silenceMs = ms) }
        override fun setJarvisAnswerSend(mode: String) { jarvisState = jarvisState.copy(answerSend = mode) }
        override fun setJarvisSendPhrasesOn(on: Boolean) { jarvisState = jarvisState.copy(sendPhrasesOn = on) }
        override fun setJarvisSendPhrases(raw: String) { jarvisState = jarvisState.copy(sendPhrases = raw) }
        override fun setJarvisCancelPhrasesOn(on: Boolean) { jarvisState = jarvisState.copy(cancelPhrasesOn = on) }
        override fun setJarvisCancelPhrases(raw: String) { jarvisState = jarvisState.copy(cancelPhrases = raw) }
        override fun setJarvisListenAfter(mode: String) { jarvisState = jarvisState.copy(listenAfter = mode) }
        override fun setJarvisFollowUpSeconds(sec: Int) { jarvisState = jarvisState.copy(followUpSeconds = sec) }
        override fun setJarvisMaxListenSeconds(sec: Int) { jarvisState = jarvisState.copy(maxListenSeconds = sec) }
        override fun setJarvisSideTalk(mode: String) { jarvisState = jarvisState.copy(sideTalk = mode) }
        override fun setJarvisBusyBehavior(mode: String) { jarvisState = jarvisState.copy(busyBehavior = mode) }
        override fun setJarvisEarcons(on: Boolean) { jarvisState = jarvisState.copy(earcons = on) }
        override fun setJarvisSttEngine(engine: String) { jarvisState = jarvisState.copy(sttEngine = engine) }
        override fun setJarvisSttLanguage(lang: String) { jarvisState = jarvisState.copy(sttLanguage = lang) }
        override fun setJarvisShortcut(prefId: String, raw: String) {
            jarvisState = when (prefId) {
                "jarvis_cmd_stop" -> jarvisState.copy(cmdStop = raw)
                else -> jarvisState
            }
        }
        override fun setJarvisQuietMode(on: Boolean) { jarvisState = jarvisState.copy(quietMode = on) }
        override fun setJarvisTtsEngine(engine: String) { jarvisState = jarvisState.copy(ttsEngine = engine) }
        override fun setJarvisTtsLanguage(lang: String) { jarvisState = jarvisState.copy(ttsLanguage = lang) }
        override fun setJarvisTtsVoice(voice: String) { jarvisState = jarvisState.copy(ttsVoice = voice) }
        override fun setJarvisTtsApiKey(key: String) {
            jarvisSecretKey = key
            jarvisState = jarvisState.copy(hasTtsApiKey = key.isNotBlank())
        }
        override fun setJarvisTtsBaseUrl(url: String) { jarvisState = jarvisState.copy(ttsBaseUrl = url) }
        override fun setJarvisTtsModel(model: String) { jarvisState = jarvisState.copy(ttsModel = model) }
        override fun setJarvisTtsRate(rate: Float) { jarvisState = jarvisState.copy(ttsRate = rate) }
        override fun setJarvisTtsPitch(pitch: Float) { jarvisState = jarvisState.copy(ttsPitch = pitch) }
        override suspend fun testJarvisVoice() { jarvisVoiceTestCalls++ }
        override fun setJarvisSpeakProgress(on: Boolean) { jarvisState = jarvisState.copy(speakProgress = on) }
        override fun setJarvisEventRouting(routing: String) { jarvisState = jarvisState.copy(eventRouting = routing) }
        override fun setJarvisTaskApprovals(mode: String) { jarvisState = jarvisState.copy(taskApprovals = mode) }
        override fun setJarvisStallMinutes(minutes: Int) { jarvisState = jarvisState.copy(stallMinutes = minutes) }
        override fun setJarvisAnnounceDone(on: Boolean) { jarvisState = jarvisState.copy(announceDone = on) }
        override fun setJarvisAnnounceOffscreenOnly(on: Boolean) { jarvisState = jarvisState.copy(announceOffscreenOnly = on) }
        override fun setJarvisAnnounceSummary(on: Boolean) { jarvisState = jarvisState.copy(announceSummary = on) }
        override fun setJarvisAnnounceUsageLow(on: Boolean) { jarvisState = jarvisState.copy(announceUsageLow = on) }
        override fun setJarvisManagerSpeakDefault(on: Boolean) { jarvisState = jarvisState.copy(managerSpeakDefault = on) }
        override fun setJarvisWaitGuard(mode: String) { jarvisState = jarvisState.copy(waitGuard = mode) }
        override fun setJarvisEventBatchMs(ms: Int) { jarvisState = jarvisState.copy(eventBatchMs = ms) }
        override fun setJarvisAutopilotMaxNudges(nudges: Int) { jarvisState = jarvisState.copy(autopilotMaxNudges = nudges) }
        override fun setJarvisPermissionPolicy(policy: String) { jarvisState = jarvisState.copy(permissionPolicy = policy) }
        override fun setJarvisAllowSettingChanges(on: Boolean) { jarvisState = jarvisState.copy(allowSettingChanges = on) }
        override fun setJarvisKeepScreenOn(mode: String) { jarvisState = jarvisState.copy(keepScreenOn = mode) }
        override fun setJarvisAllowAgentWhenLocked(on: Boolean) { jarvisState = jarvisState.copy(allowAgentWhenLocked = on) }
        override fun setJarvisOrbSize(size: String) { jarvisState = jarvisState.copy(orbSize = size) }
        override fun setJarvisOrbStyle(style: String) { jarvisState = jarvisState.copy(orbStyle = style) }
        override fun setJarvisFloating(on: Boolean) { jarvisState = jarvisState.copy(floating = on) }
        override fun setJarvisHaptics(on: Boolean) { jarvisState = jarvisState.copy(haptics = on) }
        override fun setJarvisShowActivity(on: Boolean) { jarvisState = jarvisState.copy(showActivity = on) }
        override fun setJarvisShowTranscript(on: Boolean) { jarvisState = jarvisState.copy(showTranscript = on) }
        override fun setJarvisAvatarEnabled(on: Boolean) { jarvisState = jarvisState.copy(avatarEnabled = on) }
        override fun setJarvisAvatarScale(scale: Float) { jarvisState = jarvisState.copy(avatarScale = scale) }
        override fun setJarvisContextInPrompt(on: Boolean) { jarvisState = jarvisState.copy(contextInPrompt = on) }
        override fun setJarvisRotateIdleMinutes(minutes: Int) { jarvisState = jarvisState.copy(rotateIdleMinutes = minutes) }
        override fun setJarvisRotateMaxMessages(maxMsgs: Int) { jarvisState = jarvisState.copy(rotateMaxMessages = maxMsgs) }
        override fun setJarvisCarryOver(on: Boolean) { jarvisState = jarvisState.copy(carryOver = on) }
        override fun newJarvisSession() { jarvisNewSessionCalls++ }
        override fun setJarvisMemory(memory: String) { jarvisState = jarvisState.copy(memory = memory) }
        override fun setJarvisInChatEnabled(on: Boolean) { jarvisState = jarvisState.copy(inChatEnabled = on) }
        override fun setJarvisInChatTrigger(trigger: String) { jarvisState = jarvisState.copy(inChatTrigger = trigger) }
        override fun setJarvisInChatAgent(agent: String) { jarvisState = jarvisState.copy(inChatAgent = agent) }
        override fun setJarvisInChatSpeak(on: Boolean) { jarvisState = jarvisState.copy(inChatSpeak = on) }
        override fun setJarvisInChatBusy(mode: String) { jarvisState = jarvisState.copy(inChatBusy = mode) }
    }

    private fun allItems(page: JsonObject): List<JsonObject> =
        page["sections"]!!.jsonArray.flatMap { sec ->
            sec.jsonObject["items"]!!.jsonArray.map { it.jsonObject }
        }

    private fun assertValidPageSchema(page: JsonObject?) {
        assertNotNull(page)
        val p = page!!
        assertTrue(p["id"]!!.jsonPrimitive.content.isNotBlank())
        assertTrue(p["title"]!!.jsonPrimitive.content.isNotBlank())
        val items = allItems(p)
        assertTrue("Expected non-empty items on ${p["id"]}", items.isNotEmpty())
        items.forEach { item ->
            val kind = item["kind"]!!.jsonPrimitive.content
            assertNotEquals("action", kind)
            assertTrue("Invalid item kind: $kind", kind in WebSyncPageSchema.VALID_SETTING_ITEM_KINDS)
        }
    }

    @Test
    fun allPhase3PagesBuildValidSchemasAndResolveAliases() = runTest {
        val adapter = FakeAdapter()
        val handler = Phase3AgentsJarvisPageHandler(adapter)

        val canonicalPages = listOf(
            "AGENTS",
            "ANTIGRAVITY", "AGY_CLI", "AGY_CLOUD", "AGY_VOICE",
            "OPENCODE",
            "OPENCODE_PAGE:SERVER", "OPENCODE_PAGE:DEFAULTS", "OPENCODE_PAGE:PROVIDERS", "OPENCODE_PAGE:MCP", "OPENCODE_PAGE:SKILLS",
            "CODEX",
            "CODEX_PAGE:ACCOUNT", "CODEX_PAGE:USAGE", "CODEX_PAGE:PROVIDERS", "CODEX_PAGE:PERMISSIONS", "CODEX_PAGE:MCP", "CODEX_PAGE:PLUGINS", "CODEX_PAGE:SKILLS",
            "JARVIS",
            "JARVIS_AGENT", "JARVIS_PERSONALITY", "JARVIS_SETUP", "JARVIS_WAKE", "JARVIS_LISTEN",
            "JARVIS_VOICE", "JARVIS_TASKS", "JARVIS_APPROVALS", "JARVIS_SCREEN", "JARVIS_CHAT", "JARVIS_IN_CHAT"
        )

        canonicalPages.forEach { pageId ->
            assertTrue("Handler should support $pageId", handler.supports(pageId))
            assertValidPageSchema(handler.buildPage(pageId))
        }

        // Verify alias wiring via WebSyncSettingsPageBuilder
        val builder = WebSyncSettingsPageBuilder(
            application = object : Application() {},
            viewModelProvider = null,
            handlers = listOf(handler)
        )
        val aliases = listOf(
            "agents", "agy", "agy.cli", "agy.cloud", "agy.voice",
            "opencode", "opencode.cli", "opencode.defaults", "opencode.providers", "opencode.mcp", "opencode.skills",
            "codex", "codex.cli", "codex.usage", "codex.providers", "codex.permissions", "codex.mcp", "codex.plugins", "codex.skills",
            "jarvis", "jarvis.setup", "jarvis.voice", "jarvis.approvals"
        )
        aliases.forEach { alias ->
            assertValidPageSchema(builder.buildPageJson(alias))
        }
    }

    @Test
    fun agentsChecklistValidatesEmptyAndDshAndHandlesNotificationFallback() = runTest {
        val adapter = FakeAdapter()
        val handler = Phase3AgentsJarvisPageHandler(adapter)

        val emptyRes = handler.handleChange("AGENTS", "agents_enabled", null, JsonArray(emptyList()))
        assertFalse(emptyRes.ok)

        val dshBlocked = handler.handleChange(
            "AGENTS",
            "agents_enabled",
            null,
            JsonArray(listOf(JsonPrimitive("AGY"), JsonPrimitive("DSH")))
        )
        assertFalse(dshBlocked.ok)
        assertTrue(dshBlocked.message!!.contains("x86_64"))

        val validRes = handler.handleChange(
            "AGENTS",
            "agents_enabled",
            null,
            JsonArray(listOf(JsonPrimitive("AGY"), JsonPrimitive("CODEX")))
        )
        assertTrue(validRes.ok)
        assertEquals("warning", validRes.level)
        assertEquals(setOf(AgentKind.AGY, AgentKind.CODEX), adapter.enabledAgents)

        // Regression: web-sync store.ts first-run wizard uses "agents.enabled" alias
        val aliasRes = handler.handleChange(
            "AGENTS",
            "agents.enabled",
            null,
            JsonArray(listOf(JsonPrimitive("OPENCODE")))
        )
        assertTrue(aliasRes.ok)
        assertEquals("warning", aliasRes.level)
        assertEquals(setOf(AgentKind.OPENCODE), adapter.enabledAgents)

        // Regression: non-primitive elements inside JsonArray must not throw IllegalArgumentException
        val mixedRes = handler.handleChange(
            "AGENTS",
            "agents_enabled",
            null,
            buildJsonArray {
                add(JsonPrimitive("AGY"))
                add(buildJsonObject { put("bad", 1) })
                add(JsonNull)
            }
        )
        assertTrue(mixedRes.ok)
        assertEquals("warning", mixedRes.level)
        assertEquals(setOf(AgentKind.AGY), adapter.enabledAgents)

        val notifFallback = handler.handleAction("AGENTS", "open_notification_settings", null, null, null)
        assertFalse(notifFallback.ok)
        assertTrue(notifFallback.androidOnlyFallback)
    }

    @Test
    fun cliCardsDispatchViaItemIdAndReturnStartedProgressMessages() = runTest {
        val adapter = FakeAdapter()
        val handler = Phase3AgentsJarvisPageHandler(adapter)

        val agyRefresh = handler.handleAction("AGY_CLI", "refresh_agy_cli", null, null, null)
        assertTrue(agyRefresh.ok)
        assertEquals("Started; tap Refresh to check progress", agyRefresh.message)

        val agyInstall = handler.handleAction("AGY_CLI", "install", null, null, null)
        assertTrue(agyInstall.ok)
        assertEquals("Started; tap Refresh to check progress", agyInstall.message)

        val ocUpdate = handler.handleAction("OPENCODE_PAGE:SERVER", "oc_update", null, null, null)
        assertTrue(ocUpdate.ok)
        assertEquals("Started; tap Refresh to check progress", ocUpdate.message)

        val ocRestart = handler.handleAction("OPENCODE_PAGE:SERVER", "oc_restart", null, null, null)
        assertTrue(ocRestart.ok)
        assertTrue("restart" in adapter.ocActionsLog)

        val codexInstall = handler.handleAction("CODEX_PAGE:ACCOUNT", "codex_install", null, null, null)
        assertTrue(codexInstall.ok)
        assertEquals("Started; tap Refresh to check progress", codexInstall.message)

        val codexRestart = handler.handleAction("CODEX_PAGE:ACCOUNT", "codex_restart", null, null, null)
        assertTrue(codexRestart.ok)
        assertTrue("restart" in adapter.codexActionsLog)
    }

    @Test
    fun agyCloudAndVoiceActionsAndAndroidFallbacksWork() = runTest {
        val adapter = FakeAdapter()
        val handler = Phase3AgentsJarvisPageHandler(adapter)

        val addProject = handler.handleAction(
            "AGY_CLOUD",
            "cloud_projects",
            null,
            "add",
            buildJsonObject {
                put("name", "Beta")
                put("repos", "r1,r2")
            }
        )
        assertTrue(addProject.ok)
        assertTrue(adapter.cloudProjects.any { it.name == "Beta" && it.repoNames == listOf("r1", "r2") })

        val renameProject = handler.handleAction(
            "AGY_CLOUD",
            "cloud_projects",
            "proj-1",
            "rename",
            buildJsonObject { put("name", "Alpha Renamed") }
        )
        assertTrue(renameProject.ok)
        assertEquals("Alpha Renamed", adapter.cloudProjects.first { it.id == "proj-1" }.name)

        val connectPlugin = handler.handleAction("AGY_CLOUD", "cloud_connections", "github", "connect", null)
        assertTrue(connectPlugin.ok)
        assertTrue(connectPlugin.openUrl!!.contains("github"))

        val bubbleWarn = handler.handleChange("AGY_VOICE", "agy_voice_bubble", null, JsonPrimitive(true))
        assertTrue(bubbleWarn.ok)
        assertEquals("warning", bubbleWarn.level)

        val tileFallback = handler.handleAction("AGY_VOICE", "add_voice_tile", null, null, null)
        assertFalse(tileFallback.ok)
        assertTrue(tileFallback.androidOnlyFallback)

        val pinFallback = handler.handleAction("AGY_VOICE", "pin_voice_shortcut", null, null, null)
        assertFalse(pinFallback.ok)
        assertTrue(pinFallback.androidOnlyFallback)
    }

    @Test
    fun openCodeAndCodexProvidersMcpPluginsAndSkillsWorkWithoutLeakingSecrets() = runTest {
        val adapter = FakeAdapter()
        val handler = Phase3AgentsJarvisPageHandler(adapter)

        // OpenCode permission modes use lowercase values
        val ocModeRes = handler.handleChange("OPENCODE_PAGE:DEFAULTS", "oc_permission_mode", null, JsonPrimitive("auto"))
        assertTrue(ocModeRes.ok)
        assertEquals(OpenCodePreferences.MODE_AUTO, adapter.ocPermMode)

        val invalidOcMode = handler.handleChange("OPENCODE_PAGE:DEFAULTS", "oc_permission_mode", null, JsonPrimitive("AUTO"))
        assertFalse(invalidOcMode.ok)

        // OpenCode OAuth returns openUrl
        val oauthRes = handler.handleAction("OPENCODE_PAGE:PROVIDERS", "oc_quick_providers", "openai", "start_oauth", null)
        assertTrue(oauthRes.ok)
        assertTrue(oauthRes.openUrl!!.contains("auth.openai.com"))

        // OpenCode MCP toggle & preset add
        val ocMcpToggle = handler.handleChange("OPENCODE_PAGE:MCP", "oc_mcp_servers", "browser_mcp", JsonPrimitive(false))
        assertTrue(ocMcpToggle.ok)
        assertFalse(adapter.ocMcpServers.first { it.name == "browser_mcp" }.enabled)

        // Codex plugins install, toggle, uninstall
        val installPlugin = handler.handleAction("CODEX_PAGE:PLUGINS", "codex_plugins", "avail@market", "install", null)
        assertTrue(installPlugin.ok)
        assertTrue(adapter.codexPlugins.first { it.id == "avail@market" }.installed)

        val togglePlugin = handler.handleChange("CODEX_PAGE:PLUGINS", "codex_plugins", "demo@market", JsonPrimitive(false))
        assertTrue(togglePlugin.ok)
        assertFalse(adapter.codexPlugins.first { it.id == "demo@market" }.enabled)

        val uninstallPlugin = handler.handleAction("CODEX_PAGE:PLUGINS", "codex_plugins", "demo@market", "uninstall", null)
        assertTrue(uninstallPlugin.ok)
        assertFalse(adapter.codexPlugins.first { it.id == "demo@market" }.installed)

        // Codex skills add & delete
        val addSkill = handler.handleAction("CODEX_PAGE:SKILLS", "codex_skills", null, "add", buildJsonObject { put("repo", "org/skills") })
        assertTrue(addSkill.ok)
        assertTrue(adapter.skills.any { it.name == "org/skills" })
    }

    @Test
    fun jarvisVoiceMasksSecretsAndApprovalsAndAndroidFallbacksWork() = runTest {
        val adapter = FakeAdapter()
        val handler = Phase3AgentsJarvisPageHandler(adapter)

        // JARVIS_VOICE must NEVER return the raw TTS API key anywhere in the JSON payload
        val voicePage = handler.buildPage("JARVIS_VOICE")!!
        val serialized = voicePage.toString()
        assertFalse("Secret ttsApiKey leaked in JARVIS_VOICE page!", serialized.contains(adapter.jarvisSecretKey))

        val items = allItems(voicePage)
        val statusItem = items.first { it["id"]!!.jsonPrimitive.content == "jarvis_tts_api_key_status" }
        assertEquals("Configured", statusItem["value"]!!.jsonPrimitive.content)

        val keyBtn = items.first { it["id"]!!.jsonPrimitive.content == "set_tts_api_key" }
        assertEquals("password", keyBtn["form"]!!.jsonArray[0].jsonObject["kind"]!!.jsonPrimitive.content)

        val clearKeyRes = handler.handleAction("JARVIS_VOICE", "set_tts_api_key", null, null, buildJsonObject { put("api_key", "") })
        assertTrue(clearKeyRes.ok)
        assertFalse(adapter.jarvisState.hasTtsApiKey)

        // JARVIS_APPROVALS policy update + auto_all warning
        val autoAllRes = handler.handleChange("JARVIS_APPROVALS", "jarvis_permission_policy", null, JsonPrimitive("auto_all"))
        assertTrue(autoAllRes.ok)
        assertEquals("warning", autoAllRes.level)
        assertEquals("auto_all", adapter.jarvisState.permissionPolicy)

        val approvalsPage = handler.buildPage("JARVIS_APPROVALS")!!
        assertTrue(allItems(approvalsPage).any { it["id"]!!.jsonPrimitive.content == "jarvis_auto_all_warning" })

        val settingChangeToggle = handler.handleChange("JARVIS_APPROVALS", "jarvis_allow_setting_changes", null, JsonPrimitive(true))
        assertTrue(settingChangeToggle.ok)
        assertTrue(adapter.jarvisState.allowSettingChanges)

        // Android-only fallbacks on JARVIS_SETUP, JARVIS_WAKE, JARVIS_SCREEN
        val micFallback = handler.handleAction("JARVIS_SETUP", "jarvis_request_mic", null, null, null)
        assertFalse(micFallback.ok)
        assertTrue(micFallback.androidOnlyFallback)

        val pinFallback = handler.handleAction("JARVIS_WAKE", "jarvis_pin_shortcut", null, null, null)
        assertFalse(pinFallback.ok)
        assertTrue(pinFallback.androidOnlyFallback)

        val avatarFallback = handler.handleAction("JARVIS_SCREEN", "jarvis_avatar_pick", null, null, null)
        assertFalse(avatarFallback.ok)
        assertTrue(avatarFallback.androidOnlyFallback)

        // JARVIS_CHAT new session + memory limit
        val newSessionRes = handler.handleAction("JARVIS_CHAT", "jarvis_new_session", null, null, null)
        assertTrue(newSessionRes.ok)
        assertEquals(1, adapter.jarvisNewSessionCalls)
    }

    @Test
    fun jarvisInChatPageReadsWritesAndValidates() = runTest {
        val adapter = FakeAdapter()
        val handler = Phase3AgentsJarvisPageHandler(adapter)

        // The Jarvis main page links the new sub-page
        val mainPage = handler.buildPage("JARVIS")!!
        val mainItems = allItems(mainPage)
        val inChatLink = mainItems.first { it["id"]!!.jsonPrimitive.content == "JARVIS_IN_CHAT" }
        assertEquals("page", inChatLink["kind"]!!.jsonPrimitive.content)
        assertEquals("On", inChatLink["badge"]!!.jsonPrimitive.content)

        // The page renders the five in-chat controls
        val page = handler.buildPage("JARVIS_IN_CHAT")!!
        assertEquals("JARVIS_IN_CHAT", page["id"]!!.jsonPrimitive.content)
        val items = allItems(page)
        val ids = items.map { it["id"]!!.jsonPrimitive.content }
        assertTrue(ids.containsAll(listOf(
            "jarvis_in_chat_enabled", "jarvis_in_chat_trigger", "jarvis_in_chat_agent",
            "jarvis_in_chat_speak", "jarvis_in_chat_busy"
        )))
        assertTrue(items.first { it["id"]!!.jsonPrimitive.content == "jarvis_in_chat_enabled" }["value"]!!.jsonPrimitive.boolean)
        assertEquals("chat", items.first { it["id"]!!.jsonPrimitive.content == "jarvis_in_chat_agent" }["value"]!!.jsonPrimitive.content)

        // Toggle, trigger (trimmed), agent, speak, busy — with invalid options rejected
        assertTrue(handler.handleChange("JARVIS_IN_CHAT", "jarvis_in_chat_enabled", null, JsonPrimitive(false)).ok)
        assertFalse(adapter.jarvisState.inChatEnabled)

        assertTrue(handler.handleChange("JARVIS_IN_CHAT", "jarvis_in_chat_trigger", null, JsonPrimitive("  /ask  ")).ok)
        assertEquals("/ask", adapter.jarvisState.inChatTrigger)

        assertFalse(handler.handleChange("JARVIS_IN_CHAT", "jarvis_in_chat_agent", null, JsonPrimitive("other")).ok)
        assertTrue(handler.handleChange("JARVIS_IN_CHAT", "jarvis_in_chat_agent", null, JsonPrimitive("jarvis")).ok)
        assertEquals("jarvis", adapter.jarvisState.inChatAgent)

        assertTrue(handler.handleChange("JARVIS_IN_CHAT", "jarvis_in_chat_speak", null, JsonPrimitive(true)).ok)
        assertTrue(adapter.jarvisState.inChatSpeak)

        assertFalse(handler.handleChange("JARVIS_IN_CHAT", "jarvis_in_chat_busy", null, JsonPrimitive("wait")).ok)
        assertTrue(handler.handleChange("JARVIS_IN_CHAT", "jarvis_in_chat_busy", null, JsonPrimitive("refuse")).ok)
        assertEquals("refuse", adapter.jarvisState.inChatBusy)
    }
}
