package ai.antigem.data.websync.sync

import android.app.Application
import ai.antigem.ui.chat.ChatViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.json.JSONObject

/**
 * Builds [SettingsPage] JSON payloads for Android [SettingsSection] pages
 * and routes page-level actions and setting changes from Web Sync to [SettingsPageHandler]s.
 */
class WebSyncSettingsPageBuilder(
    private val application: Application,
    private val viewModelProvider: (() -> ChatViewModel)? = null,
    private val handlers: List<SettingsPageHandler> = defaultHandlers(application, viewModelProvider)
) {

    fun resolvePageId(raw: String): String = Companion.resolvePageId(raw)

    fun buildPage(pageId: String): JSONObject? =
        runBlocking(Dispatchers.IO) { buildPageSuspend(pageId) }

    fun handleAction(
        pageId: String,
        itemId: String,
        rowId: String?,
        actionId: String?,
        values: JSONObject?
    ): Boolean = runBlocking(Dispatchers.IO) {
        handleActionSuspend(pageId, itemId, rowId, actionId, values).ok
    }

    suspend fun buildPageSuspend(pageId: String): JSONObject? =
        buildPageJson(pageId)?.toOrgJson()

    suspend fun buildPageJson(pageId: String): JsonObject? {
        val canonical = resolvePageId(pageId)
        if (canonical.isBlank()) return null

        handlers.firstOrNull { it.supports(canonical) }?.let { handler ->
            handler.buildPage(canonical)?.let { return it }
        }

        if (canonical == "COMMANDS") {
            return buildCommandsLinkPage()
        }

        if (isClaudePage(canonical)) {
            return buildClaudeFallbackPage(canonical)
        }

        return null
    }

    suspend fun handleActionSuspend(
        pageId: String,
        itemId: String,
        rowId: String?,
        actionId: String?,
        values: JSONObject?
    ): WebSyncActionResult = handleActionJson(
        pageId = pageId,
        itemId = itemId,
        rowId = rowId,
        actionId = actionId,
        values = values?.toKxJsonObject()
    )

    suspend fun handleActionJson(
        pageId: String,
        itemId: String,
        rowId: String?,
        actionId: String?,
        values: JsonObject?
    ): WebSyncActionResult {
        val canonical = resolvePageId(pageId)
        if (canonical.isBlank()) {
            return WebSyncActionResult(ok = false, message = "Missing page id", level = "error", refreshPage = false)
        }

        handlers.firstOrNull { it.supports(canonical) }?.let { handler ->
            return handler.handleAction(canonical, itemId, rowId, actionId, values)
        }

        if (canonical == "COMMANDS") {
            return WebSyncActionResult(
                ok = false,
                message = "Manage command and permission settings in the Commands & Permissions category.",
                level = "info",
                refreshPage = false
            )
        }

        if (isClaudePage(canonical) || itemId.startsWith("claude.")) {
            return WebSyncPageSchema.androidOnly(
                "Claude Code",
                "Manage Claude Code CLI, sign-in, permissions, and MCP servers in the AntiGem Android app."
            )
        }

        return WebSyncActionResult(
            ok = false,
            message = "Unknown settings page: $canonical",
            level = "error",
            refreshPage = false
        )
    }

    suspend fun handleChangeSuspend(
        pageId: String,
        itemId: String,
        rowId: String?,
        value: Any?
    ): WebSyncActionResult = handleChangeJson(
        pageId = pageId,
        itemId = itemId,
        rowId = rowId,
        value = value.toKxJsonElement()
    )

    suspend fun handleChangeJson(
        pageId: String,
        itemId: String,
        rowId: String?,
        value: JsonElement?
    ): WebSyncActionResult {
        val canonical = resolvePageId(pageId)
        if (canonical.isBlank()) {
            return WebSyncActionResult(ok = false, message = "Missing page id", level = "error", refreshPage = false)
        }

        handlers.firstOrNull { it.supports(canonical) }?.let { handler ->
            return handler.handleChange(canonical, itemId, rowId, value)
        }

        if (canonical == "COMMANDS") {
            return WebSyncActionResult(
                ok = false,
                message = "Manage command and permission settings in the Commands & Permissions category.",
                level = "info",
                refreshPage = false
            )
        }

        if (isClaudePage(canonical)) {
            return WebSyncPageSchema.androidOnly(
                "Claude Code",
                "Claude Code settings can only be changed in the AntiGem Android app."
            )
        }

        return WebSyncActionResult(
            ok = false,
            message = "No handler registered for settings page: $canonical",
            level = "error",
            refreshPage = false
        )
    }

    private fun buildCommandsLinkPage(): JsonObject {
        val sections = listOf(
            WebSyncPageSchema.section(
                id = "commands_links",
                title = "Commands & Permissions",
                description = "Command auto-execution, terminal sandbox, and permission settings are managed in the Commands & Permissions category.",
                items = listOf(
                    WebSyncPageSchema.pageItem(
                        id = "cat:Commands & Permissions",
                        label = "Commands & Permissions",
                        description = "Configure command auto-execution, terminal sandbox, and permissions",
                        icon = "security"
                    ),
                    WebSyncPageSchema.pageItem(
                        id = "ANTIGRAVITY",
                        label = "Back to Antigravity",
                        description = "Return to Antigravity settings",
                        icon = "rocket_launch"
                    )
                )
            )
        )
        return WebSyncPageSchema.page("COMMANDS", "Commands & Permissions", sections)
    }

    private fun buildClaudeFallbackPage(canonicalId: String): JsonObject {
        val (title, detailTitle, detailBody) = when (canonicalId) {
            "CLAUDE_PAGE:CLI" -> Triple(
                "Claude Code CLI",
                "Claude Code CLI & Sign-In",
                "Installing, updating, and signing in to Claude Code is managed directly in the AntiGem Android app."
            )
            "CLAUDE_PAGE:MCP" -> Triple(
                "Claude Code MCP Servers",
                "Claude Code MCP",
                "Claude Code MCP server configuration is managed directly in the AntiGem Android app."
            )
            else -> Triple(
                "Claude Code",
                "Managed in Android App",
                "Claude Code settings (account, models, permissions, MCP servers, and plugins) are managed in the AntiGem Android app."
            )
        }

        val sections = listOf(
            WebSyncPageSchema.section(
                id = "claude_android_only",
                title = detailTitle,
                agent = "CLAUDE",
                items = listOf(
                    WebSyncPageSchema.infoItem(
                        id = "claude_fallback_info",
                        label = "Status",
                        value = "Android App Only",
                        tone = "warn",
                        description = detailBody
                    ),
                    WebSyncPageSchema.buttonItem(
                        id = if (canonicalId == "CLAUDE_PAGE:CLI") "install" else "claude.signin",
                        label = if (canonicalId == "CLAUDE_PAGE:CLI") "Setup in Android App" else "Sign in via Android App",
                        description = "Open Settings → Agents → Claude Code on your Android device"
                    )
                )
            ),
            WebSyncPageSchema.section(
                id = "claude_links",
                title = "Other Agents",
                items = listOf(
                    WebSyncPageSchema.pageItem(
                        id = "AGENTS",
                        label = "Agents",
                        description = "Configure Antigravity, OpenCode, Codex, and shared agent settings",
                        icon = "smart_toy"
                    )
                )
            )
        )
        return WebSyncPageSchema.page(canonicalId, title, sections)
    }

    companion object {
        fun defaultHandlers(
            application: Application,
            viewModelProvider: (() -> ChatViewModel)? = null
        ): List<SettingsPageHandler> = listOf(
            Phase1InfoPageHandler(application),
            Phase2ContextPageHandler(application),
            Phase3AgentsJarvisPageHandler(application, viewModelProvider),
            Phase4ToolsDevicePageHandler(application, viewModelProvider)
        )

        private val SUBPAGE_ENUM_PREFIXES = setOf(
            "OPENCODE_PAGE",
            "CODEX_PAGE",
            "CLAUDE_PAGE",
            "DSH_PAGE"
        )

        private val PAGE_ALIASES: Map<String, String> = mapOf(
            "agents" to "AGENTS",
            "agy" to "ANTIGRAVITY",
            "antigravity" to "ANTIGRAVITY",
            "agy.cli" to "AGY_CLI",
            "agy.cloud" to "AGY_CLOUD",
            "agy.voice" to "AGY_VOICE",
            "agy.mcp" to "MCP",
            "agy.skills" to "SKILLS_PLUGINS",
            "agy.permissions" to "COMMANDS",
            "opencode" to "OPENCODE",
            "opencode.cli" to "OPENCODE_PAGE:SERVER",
            "opencode.server" to "OPENCODE_PAGE:SERVER",
            "opencode.defaults" to "OPENCODE_PAGE:DEFAULTS",
            "opencode.providers" to "OPENCODE_PAGE:PROVIDERS",
            "opencode.mcp" to "OPENCODE_PAGE:MCP",
            "opencode.skills" to "OPENCODE_PAGE:SKILLS",
            "codex" to "CODEX",
            "codex.cli" to "CODEX_PAGE:ACCOUNT",
            "codex.account" to "CODEX_PAGE:ACCOUNT",
            "codex.usage" to "CODEX_PAGE:USAGE",
            "codex.providers" to "CODEX_PAGE:PROVIDERS",
            "codex.permissions" to "CODEX_PAGE:PERMISSIONS",
            "codex.mcp" to "CODEX_PAGE:MCP",
            "codex.plugins" to "CODEX_PAGE:PLUGINS",
            "codex.skills" to "CODEX_PAGE:SKILLS",
            "jarvis" to "JARVIS",
            "jarvis.agent" to "JARVIS_AGENT",
            "jarvis.personality" to "JARVIS_PERSONALITY",
            "jarvis.setup" to "JARVIS_SETUP",
            "jarvis.wake" to "JARVIS_WAKE",
            "jarvis.listen" to "JARVIS_LISTEN",
            "jarvis.voice" to "JARVIS_VOICE",
            "jarvis.tasks" to "JARVIS_TASKS",
            "jarvis.approvals" to "JARVIS_APPROVALS",
            "jarvis.screen" to "JARVIS_SCREEN",
            "jarvis.chat" to "JARVIS_CHAT",
            "claude" to "CLAUDE",
            "claude.cli" to "CLAUDE_PAGE:CLI",
            "claude.mcp" to "CLAUDE_PAGE:MCP",
            "context" to "GLOBAL_CONTEXT",
            "slash" to "SLASH_COMMANDS"
        )

        fun resolvePageId(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return ""
            val colonIdx = trimmed.indexOf(':')
            if (colonIdx > 0) {
                val prefix = trimmed.substring(0, colonIdx).trim().uppercase()
                val suffix = trimmed.substring(colonIdx + 1)
                return if (prefix in SUBPAGE_ENUM_PREFIXES) {
                    val normSuffix = suffix.trim().uppercase()
                    if (normSuffix.isEmpty()) prefix else "$prefix:$normSuffix"
                } else {
                    "$prefix:$suffix"
                }
            }
            return PAGE_ALIASES[trimmed.lowercase()] ?: trimmed.uppercase()
        }

        private fun isClaudePage(canonicalId: String): Boolean =
            canonicalId == "CLAUDE" || canonicalId == "CLAUDE_PAGE" || canonicalId.startsWith("CLAUDE_PAGE:")
    }
}
