package ai.antigem.data.websync.sync

import android.app.Application
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.ui.chat.ChatViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * Web Sync page for `Settings -> Commands & Permissions` (`COMMANDS`, also reached through the `agy.permissions`
 * alias).
 *
 * The row set mirrors the Android page: the four security presets (Default / Full machine / Turbo / Custom), the
 * individual terminal, file-access and artifact-review rules of Custom mode, the terminal sandbox, the file-edit
 * approval switch and the default approval scope.
 *
 * Presets, file access and artifact review are global Antigravity-daemon settings, so they are written through
 * [ChatViewModel] (which mirrors them into the daemon and into [AuthPreferences]); they report `ok = false` when the
 * daemon is not connected instead of pretending to save. Sandbox, file-edit approval and the approval scope keep
 * working offline because they are plain [AuthPreferences] values. Granular permission grants and per-project
 * overrides stay in the Android app (lists that need the phone's full editor).
 */
class Phase5CommandsPageHandler(
    private val adapter: Adapter
) : SettingsPageHandler {

    constructor(
        application: Application,
        viewModelProvider: (() -> ChatViewModel)? = null
    ) : this(DefaultAdapter(application, viewModelProvider))

    override val supportedPages: Set<String> = setOf(PAGE_COMMANDS)

    // ------------------------------------------------------------------ testable adapter & models

    /** The commands & permissions state the page renders, in the daemon's own value vocabulary. */
    data class CommandsState(
        val autoExecution: String,
        val fileAccess: String,
        val artifactReview: String,
        val sandboxEnabled: Boolean,
        val requireApprovalForFileEdits: Boolean,
        val approvalScope: String,
        val daemonConnected: Boolean
    )

    interface Adapter {
        suspend fun getCommandsState(): CommandsState
        /** Writes both halves of a preset. Returns false when the Antigravity daemon is unreachable. */
        suspend fun setSecurityPreset(autoExecution: String, fileAccess: String): Boolean
        suspend fun setAutoExecution(policy: String): Boolean
        suspend fun setFileAccess(policy: String): Boolean
        suspend fun setArtifactReviewMode(mode: String): Boolean
        suspend fun setSandboxEnabled(on: Boolean): Boolean
        suspend fun setRequireApprovalForFileEdits(on: Boolean): Boolean
        suspend fun setApprovalScope(scope: String): Boolean
    }

    // ------------------------------------------------------------------ page

    override suspend fun buildPage(pageId: String): JsonObject? {
        if (pageId != PAGE_COMMANDS) return null
        val st = adapter.getCommandsState()

        val securityItems = listOf(
            WebSyncPageSchema.selectItem(
                id = ITEM_SECURITY_PRESET,
                label = "Security preset",
                value = detectPreset(st),
                description = "One choice for command approval, file access and artifact review",
                options = listOf(
                    SettingOptionData(PRESET_DEFAULT, "Default — ask every time"),
                    SettingOptionData(PRESET_FULL_MACHINE, "Full machine — files outside the workspace are open"),
                    SettingOptionData(PRESET_TURBO, "Turbo — run commands and read files on its own"),
                    SettingOptionData(PRESET_CUSTOM, "Custom — set each rule below")
                )
            ),
            WebSyncPageSchema.selectItem(
                id = ITEM_TERMINAL_COMMANDS,
                label = "Terminal commands",
                value = if (st.autoExecution.contains("EAGER", ignoreCase = true)) AUTO_EAGER else AUTO_OFF,
                description = "Whether the agent runs the commands it writes",
                options = listOf(
                    SettingOptionData(AUTO_OFF, "Ask every time"),
                    SettingOptionData(AUTO_EAGER, "Auto-run (eager)")
                )
            ),
            WebSyncPageSchema.selectItem(
                id = ITEM_FILE_ACCESS,
                label = "Files outside the workspace",
                value = fileAccessValue(st.fileAccess),
                description = "Read and write access for files outside the project folder",
                options = listOf(
                    SettingOptionData(FILE_ASK, "Ask"),
                    SettingOptionData(FILE_ALLOW, "Allow"),
                    SettingOptionData(FILE_DENY, "Deny")
                )
            ),
            WebSyncPageSchema.selectItem(
                id = ITEM_ARTIFACT_REVIEW,
                label = "Artifact review",
                value = artifactValue(st.artifactReview),
                description = "Whether plans and documents pause for your approval",
                options = listOf(
                    SettingOptionData(REVIEW_ALWAYS, "Always ask"),
                    SettingOptionData(REVIEW_TURBO, "Auto-review (turbo)")
                )
            )
        )

        val sandboxItems = buildList {
            add(
                WebSyncPageSchema.toggleItem(
                    id = ITEM_TERMINAL_SANDBOX,
                    label = "Terminal sandbox isolation",
                    value = st.sandboxEnabled,
                    description = "Run commands in a sandbox without your files"
                )
            )
            add(
                WebSyncPageSchema.toggleItem(
                    id = ITEM_FILE_EDIT_APPROVAL,
                    label = "Review file edits & writes",
                    value = st.requireApprovalForFileEdits,
                    description = "Ask before the assistant edits a file"
                )
            )
            add(
                WebSyncPageSchema.selectItem(
                    id = ITEM_APPROVAL_SCOPE,
                    label = "Default approval scope",
                    value = approvalScopeValue(st.approvalScope),
                    description = "How long an approval you give lasts",
                    options = listOf(
                        SettingOptionData(SCOPE_ONCE, "Just this time"),
                        SettingOptionData(SCOPE_CONVERSATION, "This conversation"),
                        SettingOptionData(SCOPE_PROJECT, "This project"),
                        SettingOptionData(SCOPE_GLOBAL, "Always")
                    )
                )
            )
            if (!st.daemonConnected) {
                add(
                    WebSyncPageSchema.infoItem(
                        id = "commands_daemon_offline",
                        label = "Antigravity daemon offline",
                        value = "Presets, file access and artifact review are saved by the daemon. It reconnects from Settings -> Servers or when the app next starts; the sandbox and approval switches below still save now.",
                        tone = "warn"
                    )
                )
            }
            add(
                WebSyncPageSchema.infoItem(
                    id = "commands_granular_note",
                    label = "Granular rules & project overrides",
                    value = "Explicit allow/deny/ask rules and per-project overrides are edited in Settings -> Commands & Permissions on the phone.",
                    tone = "info"
                )
            )
        }

        return WebSyncPageSchema.page(
            id = PAGE_COMMANDS,
            title = "Commands & Permissions",
            sections = listOf(
                WebSyncPageSchema.section("commands_security", "Security", securityItems),
                WebSyncPageSchema.section("commands_sandbox", "Sandbox & Approvals", sandboxItems)
            )
        )
    }

    // ------------------------------------------------------------------ actions

    override suspend fun handleAction(
        pageId: String,
        itemId: String,
        rowId: String?,
        actionId: String?,
        values: JsonObject?
    ): WebSyncActionResult {
        if (pageId != PAGE_COMMANDS) {
            return WebSyncActionResult(ok = false, message = "Unknown settings page: $pageId", refreshPage = false)
        }
        return WebSyncActionResult(
            ok = false,
            message = "Unknown action '$itemId' on $PAGE_COMMANDS",
            refreshPage = false
        )
    }

    // ------------------------------------------------------------------ changes

    override suspend fun handleChange(
        pageId: String,
        itemId: String,
        rowId: String?,
        value: JsonElement?
    ): WebSyncActionResult {
        if (pageId != PAGE_COMMANDS) {
            return WebSyncActionResult(ok = false, message = "Unknown settings page: $pageId", refreshPage = false)
        }
        val text = (value as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

        return when (itemId) {
            ITEM_SECURITY_PRESET -> when (text.uppercase()) {
                PRESET_DEFAULT -> applyPreset(AUTO_OFF, FILE_ASK)
                PRESET_FULL_MACHINE -> applyPreset(AUTO_OFF, FILE_ALLOW)
                PRESET_TURBO -> applyPreset(AUTO_EAGER, FILE_ALLOW)
                PRESET_CUSTOM -> WebSyncActionResult(ok = true, message = "Custom mode — set each rule below")
                else -> invalid(itemId, text)
            }

            ITEM_TERMINAL_COMMANDS -> when (text.uppercase()) {
                AUTO_OFF, "OFF", "ASK" -> writeTerminalPolicy(AUTO_OFF)
                AUTO_EAGER, "EAGER", "AUTO" -> writeTerminalPolicy(AUTO_EAGER)
                else -> invalid(itemId, text)
            }

            ITEM_FILE_ACCESS -> when (text.uppercase()) {
                FILE_ASK, "ASK" -> writeFileAccess(FILE_ASK)
                FILE_ALLOW, "ALLOW" -> writeFileAccess(FILE_ALLOW)
                FILE_DENY, "DENY" -> writeFileAccess(FILE_DENY)
                else -> invalid(itemId, text)
            }

            ITEM_ARTIFACT_REVIEW -> when (text.uppercase()) {
                REVIEW_ALWAYS, "ALWAYS" -> writeArtifactReview(REVIEW_ALWAYS)
                REVIEW_TURBO, "TURBO" -> writeArtifactReview(REVIEW_TURBO)
                else -> invalid(itemId, text)
            }

            ITEM_APPROVAL_SCOPE -> when (text.uppercase()) {
                SCOPE_ONCE, "ONCE" -> writeApprovalScope(SCOPE_ONCE)
                SCOPE_CONVERSATION, "CONVERSATION", "SESSION" -> writeApprovalScope(SCOPE_CONVERSATION)
                SCOPE_PROJECT, "PROJECT" -> writeApprovalScope(SCOPE_PROJECT)
                SCOPE_GLOBAL, "GLOBAL", "ALWAYS" -> writeApprovalScope(SCOPE_GLOBAL)
                else -> invalid(itemId, text)
            }

            ITEM_TERMINAL_SANDBOX, ITEM_FILE_EDIT_APPROVAL -> {
                val on = (value as? JsonPrimitive)?.booleanOrNull
                    ?: text.takeIf { it.isNotEmpty() }?.equals("true", ignoreCase = true)
                    ?: return WebSyncActionResult(
                        ok = false, message = "Missing on/off value for $itemId", refreshPage = false
                    )
                val saved = if (itemId == ITEM_TERMINAL_SANDBOX) {
                    adapter.setSandboxEnabled(on)
                } else {
                    adapter.setRequireApprovalForFileEdits(on)
                }
                if (saved) {
                    WebSyncActionResult(ok = true, message = "Updated")
                } else {
                    WebSyncActionResult(ok = false, message = "Could not save $itemId", refreshPage = false)
                }
            }

            else -> WebSyncActionResult(ok = false, message = "Unknown setting '$itemId' on $PAGE_COMMANDS", refreshPage = false)
        }
    }

    private suspend fun applyPreset(autoExecution: String, fileAccess: String): WebSyncActionResult =
        if (adapter.setSecurityPreset(autoExecution, fileAccess)) {
            WebSyncActionResult(ok = true, message = "Security preset applied")
        } else {
            daemonOffline()
        }

    private suspend fun writeTerminalPolicy(policy: String): WebSyncActionResult =
        if (adapter.setAutoExecution(policy)) {
            WebSyncActionResult(ok = true, message = "Updated")
        } else {
            WebSyncActionResult(ok = false, message = "Could not change the terminal command policy", refreshPage = false)
        }

    private suspend fun writeFileAccess(policy: String): WebSyncActionResult =
        if (adapter.setFileAccess(policy)) {
            WebSyncActionResult(ok = true, message = "Updated")
        } else {
            daemonOffline()
        }

    private suspend fun writeArtifactReview(mode: String): WebSyncActionResult =
        if (adapter.setArtifactReviewMode(mode)) {
            WebSyncActionResult(ok = true, message = "Updated")
        } else {
            daemonOffline()
        }

    private suspend fun writeApprovalScope(scope: String): WebSyncActionResult =
        if (adapter.setApprovalScope(scope)) {
            WebSyncActionResult(ok = true, message = "Updated")
        } else {
            WebSyncActionResult(ok = false, message = "Could not save the approval scope", refreshPage = false)
        }

    private fun daemonOffline(): WebSyncActionResult = WebSyncActionResult(
        ok = false,
        message = "The Antigravity daemon is not connected, so this setting can't be changed from here. It stays as it was.",
        refreshPage = false
    )

    private fun invalid(itemId: String, raw: String): WebSyncActionResult =
        WebSyncActionResult(ok = false, message = "Invalid value '$raw' for $itemId", refreshPage = false)

    private fun detectPreset(st: CommandsState): String {
        val eager = st.autoExecution.contains("EAGER", ignoreCase = true)
        val fileAccess = fileAccessValue(st.fileAccess)
        val turboReview = st.artifactReview.contains("TURBO", ignoreCase = true)
        return when {
            eager && fileAccess == FILE_ALLOW && turboReview -> PRESET_TURBO
            !eager && fileAccess == FILE_ALLOW -> PRESET_FULL_MACHINE
            !eager && fileAccess == FILE_ASK -> PRESET_DEFAULT
            else -> PRESET_CUSTOM
        }
    }

    private fun fileAccessValue(raw: String): String = when {
        raw.contains("ALLOW", ignoreCase = true) -> FILE_ALLOW
        raw.contains("DENY", ignoreCase = true) -> FILE_DENY
        else -> FILE_ASK
    }

    private fun artifactValue(raw: String): String =
        if (raw.contains("TURBO", ignoreCase = true)) REVIEW_TURBO else REVIEW_ALWAYS

    private fun approvalScopeValue(raw: String): String = when {
        raw.contains("CONVERSATION", ignoreCase = true) -> SCOPE_CONVERSATION
        raw.contains("PROJECT", ignoreCase = true) -> SCOPE_PROJECT
        raw.contains("GLOBAL", ignoreCase = true) || raw.contains("PERMANENT", ignoreCase = true) -> SCOPE_GLOBAL
        else -> SCOPE_ONCE
    }

    // ------------------------------------------------------------------ production adapter

    class DefaultAdapter(
        private val application: Application,
        private val viewModelProvider: (() -> ChatViewModel)? = null
    ) : Adapter {

        private fun vm(): ChatViewModel? = runCatching { viewModelProvider?.invoke() }.getOrNull()
        private val authPrefs by lazy { AuthPreferences(application) }

        override suspend fun getCommandsState(): CommandsState {
            val viewModel = vm()
            val global = viewModel?.let {
                ensureLoaded(it)
                it.globalSecuritySettings.value
            }
            return CommandsState(
                autoExecution = global?.autoExecutionPolicy ?: authPrefs.commandAutoExecutionPolicy.first(),
                fileAccess = global?.nonWorkspaceFileAccessPolicy ?: FILE_ASK,
                artifactReview = global?.artifactReviewMode ?: REVIEW_ALWAYS,
                sandboxEnabled = global?.enableTerminalSandbox ?: authPrefs.commandSandboxEnabled.first(),
                requireApprovalForFileEdits = authPrefs.requireApprovalForFileEdits.first(),
                approvalScope = authPrefs.defaultApprovalScope.first(),
                daemonConnected = global != null
            )
        }

        /** The daemon's global settings load once per session; wait for that first fetch instead of showing defaults. */
        private suspend fun ensureLoaded(viewModel: ChatViewModel) {
            if (viewModel.globalSecuritySettings.value != null) return
            if (viewModel.globalSettingsError.value != null) return
            viewModel.loadSecurityAndProjectSettings()
            withTimeoutOrNull(3_000L) {
                viewModel.globalSecuritySettings.first { it != null }
            }
        }

        override suspend fun setSecurityPreset(autoExecution: String, fileAccess: String): Boolean {
            val viewModel = vm() ?: return false
            viewModel.updateGlobalSecurityPreset(autoExecution, fileAccess)
            return true
        }

        override suspend fun setAutoExecution(policy: String): Boolean {
            val viewModel = vm()
            if (viewModel != null) viewModel.updateGlobalCustomTerminalPolicy(policy)
            else authPrefs.setCommandAutoExecutionPolicy(policy)
            return true
        }

        override suspend fun setFileAccess(policy: String): Boolean {
            val viewModel = vm() ?: return false
            viewModel.updateGlobalCustomFileAccessPolicy(policy)
            return true
        }

        override suspend fun setArtifactReviewMode(mode: String): Boolean {
            val viewModel = vm() ?: return false
            viewModel.updateGlobalArtifactReviewMode(mode)
            return true
        }

        override suspend fun setSandboxEnabled(on: Boolean): Boolean {
            val viewModel = vm()
            if (viewModel != null) viewModel.updateGlobalTerminalSandbox(on)
            else authPrefs.setCommandSandboxEnabled(on)
            return true
        }

        override suspend fun setRequireApprovalForFileEdits(on: Boolean): Boolean {
            authPrefs.setRequireApprovalForFileEdits(on)
            return true
        }

        override suspend fun setApprovalScope(scope: String): Boolean {
            val viewModel = vm()
            if (viewModel != null) viewModel.setDefaultApprovalScope(scope)
            else authPrefs.setDefaultApprovalScope(scope)
            return true
        }
    }

    private companion object {
        const val PAGE_COMMANDS = "COMMANDS"

        const val ITEM_SECURITY_PRESET = "commands_security_preset"
        const val ITEM_TERMINAL_COMMANDS = "commands_terminal_commands"
        const val ITEM_FILE_ACCESS = "commands_file_access"
        const val ITEM_ARTIFACT_REVIEW = "commands_artifact_review"
        const val ITEM_TERMINAL_SANDBOX = "commands_terminal_sandbox"
        const val ITEM_FILE_EDIT_APPROVAL = "commands_require_file_edit_approval"
        const val ITEM_APPROVAL_SCOPE = "commands_approval_scope"

        const val PRESET_DEFAULT = "DEFAULT"
        const val PRESET_FULL_MACHINE = "FULL_MACHINE"
        const val PRESET_TURBO = "TURBO"
        const val PRESET_CUSTOM = "CUSTOM"

        const val AUTO_OFF = "CASCADE_COMMANDS_AUTO_EXECUTION_OFF"
        const val AUTO_EAGER = "CASCADE_COMMANDS_AUTO_EXECUTION_EAGER"

        const val FILE_ASK = "AGENT_SETTING_POLICY_ASK"
        const val FILE_ALLOW = "AGENT_SETTING_POLICY_ALLOW"
        const val FILE_DENY = "AGENT_SETTING_POLICY_DENY"

        const val REVIEW_ALWAYS = "ARTIFACT_REVIEW_MODE_ALWAYS"
        const val REVIEW_TURBO = "ARTIFACT_REVIEW_MODE_TURBO"

        const val SCOPE_ONCE = "PERMISSION_SCOPE_ONCE"
        const val SCOPE_CONVERSATION = "PERMISSION_SCOPE_CONVERSATION"
        const val SCOPE_PROJECT = "PERMISSION_SCOPE_PROJECT"
        const val SCOPE_GLOBAL = "PERMISSION_SCOPE_GLOBAL"
    }
}
