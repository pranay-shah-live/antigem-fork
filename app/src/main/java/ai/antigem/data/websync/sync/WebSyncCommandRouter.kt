package ai.antigem.data.websync.sync

import android.app.Application
import ai.antigem.data.daemon.IdeDaemonManager
import ai.antigem.data.notes.NotesRepository
import ai.antigem.data.preferences.PinnedChats
import ai.antigem.data.websync.server.WebSyncServer
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.ThinkingLevel
import ai.antigem.domain.model.ThinkingPreference
import ai.antigem.ui.chat.ChatViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

/**
 * Routes incoming Web Sync commands (`cmd` over WS or `POST /api/web-sync/cmd`)
 * through the Android app's authoritative ViewModels and Repositories so phone & browser stay in sync.
 */
class WebSyncCommandRouter(
    private val application: Application,
    private val viewModelProvider: () -> ChatViewModel,
    private val settingsRegistry: WebSyncSettingsRegistry,
    private val settingsPageBuilder: WebSyncSettingsPageBuilder = WebSyncSettingsPageBuilder(application, viewModelProvider),
    private val onSettingsChanged: () -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    suspend fun dispatchSuspend(action: String, payload: JSONObject): WebSyncServer.CommandResult {
        return runCatching {
            when (action) {
                "settings_get_page" -> {
                    val pageId = payload.optNonBlankString("page")
                        ?: return WebSyncServer.CommandResult(false, "Missing page id")
                    val page = settingsPageBuilder.buildPageSuspend(pageId)
                        ?: return WebSyncServer.CommandResult(false, "Unknown settings page: $pageId")
                    WebSyncServer.CommandResult(true, data = JSONObject().put("page", page))
                }
                "settings_action" -> {
                    val pageId = payload.optNonBlankString("page")
                        ?: return WebSyncServer.CommandResult(false, "Missing page id")
                    val itemId = payload.optNonBlankString("id")
                        ?: return WebSyncServer.CommandResult(false, "Missing item id")
                    val rowId = payload.optNonBlankString("rowId")
                    val actionId = payload.optNonBlankString("actionId")
                    val values = payload.optJSONObject("values")
                    val result = settingsPageBuilder.handleActionSuspend(pageId, itemId, rowId, actionId, values)
                    val updatedPage = if (result.refreshPage) settingsPageBuilder.buildPageSuspend(pageId) else null
                    buildSettingsCommandResult(result, updatedPage)
                }
                "settings_change" -> {
                    val pageId = payload.optNonBlankString("page")
                        ?: return WebSyncServer.CommandResult(false, "Missing page id")
                    val itemId = payload.optNonBlankString("id")
                        ?: return WebSyncServer.CommandResult(false, "Missing item id")
                    val rowId = payload.optNonBlankString("rowId")
                    val rawValue = if (payload.has("value")) payload.opt("value") else null
                    val result = settingsPageBuilder.handleChangeSuspend(pageId, itemId, rowId, rawValue)
                    val updatedPage = if (result.refreshPage) settingsPageBuilder.buildPageSuspend(pageId) else null
                    buildSettingsCommandResult(result, updatedPage)
                }
                else -> dispatchSync(action, payload)
            }
        }.getOrElse { e ->
            WebSyncServer.CommandResult(false, e.message ?: "Command failed")
        }
    }

    fun dispatch(action: String, payload: JSONObject): WebSyncServer.CommandResult {
        if (action == "settings_get_page" || action == "settings_action" || action == "settings_change") {
            return runCatching {
                runBlocking(Dispatchers.IO) {
                    withTimeout(60_000L) {
                        dispatchSuspend(action, payload)
                    }
                }
            }.getOrElse { e ->
                WebSyncServer.CommandResult(false, e.message ?: "Settings command failed")
            }
        }
        return dispatchSync(action, payload)
    }

    private fun JSONObject.optNonBlankString(key: String): String? =
        if (has(key) && !isNull(key)) optString(key).takeIf { it.isNotBlank() } else null

    private fun buildSettingsCommandResult(
        result: WebSyncActionResult,
        updatedPage: JSONObject?
    ): WebSyncServer.CommandResult {
        val data = JSONObject().apply {
            put("ok", result.ok)
            if (updatedPage != null) put("page", updatedPage)
            if (result.message != null) put("message", result.message)
            put("level", result.level)
            if (result.openUrl != null) put("openUrl", result.openUrl)
            if (result.androidOnlyFallback) put("androidOnlyFallback", true)
        }
        val error = if (!result.ok) result.message ?: "Action failed" else null
        return WebSyncServer.CommandResult(ok = result.ok, error = error, data = data)
    }

    private fun dispatchSync(action: String, payload: JSONObject): WebSyncServer.CommandResult {
        return runCatching {
            when (action) {
                // ---- Chats & Agents ----
                "new_chat" -> {
                    val agentStr = payload.optString("agent").takeIf { it.isNotBlank() }
                    val agent = agentStr?.let { runCatching { AgentKind.valueOf(it.uppercase()) }.getOrNull() }
                    scope.launch {
                        val vm = viewModelProvider()
                        if (agent != null) vm.startNewChat(agent) else vm.startNewChat()
                    }
                    WebSyncServer.CommandResult(true)
                }
                "select_conversation" -> {
                    val id = payload.optString("id")
                    if (id.isBlank()) return WebSyncServer.CommandResult(false, "Missing conversation id")
                    val agentStr = payload.optString("agent").takeIf { it.isNotBlank() }
                    val agent = agentStr?.let { runCatching { AgentKind.valueOf(it.uppercase()) }.getOrNull() }
                    scope.launch {
                        val vm = viewModelProvider()
                        if (agent != null) vm.selectConversation(id, agent) else vm.selectConversation(id)
                    }
                    WebSyncServer.CommandResult(true)
                }
                "send_message" -> {
                    val content = payload.optString("content")
                    if (content.isBlank()) return WebSyncServer.CommandResult(false, "Message content cannot be blank")
                    scope.launch { viewModelProvider().sendMessage(content) }
                    WebSyncServer.CommandResult(true)
                }
                "stop_streaming" -> {
                    scope.launch { viewModelProvider().stopStreaming() }
                    WebSyncServer.CommandResult(true)
                }
                "run_start" -> {
                    val id = payload.optString("id")
                    if (id.isBlank()) return WebSyncServer.CommandResult(false, "Missing conversation id")
                    scope.launch { viewModelProvider().startPersistentStream(id) }
                    WebSyncServer.CommandResult(true)
                }
                "run_stop" -> {
                    scope.launch { viewModelProvider().stopStreaming() }
                    WebSyncServer.CommandResult(true)
                }
                "send_queued_now" -> {
                    val id = payload.optString("id")
                    if (id.isBlank()) return WebSyncServer.CommandResult(false, "Missing queued message id")
                    scope.launch { viewModelProvider().sendQueuedNow(id) }
                    WebSyncServer.CommandResult(true)
                }
                "delete_queued" -> {
                    val id = payload.optString("id")
                    if (id.isBlank()) return WebSyncServer.CommandResult(false, "Missing queued message id")
                    scope.launch { viewModelProvider().deleteQueued(id) }
                    WebSyncServer.CommandResult(true)
                }
                "delete_conversation" -> {
                    val id = payload.optString("id")
                    if (id.isBlank()) return WebSyncServer.CommandResult(false, "Missing conversation id")
                    scope.launch { viewModelProvider().deleteConversation(id) }
                    WebSyncServer.CommandResult(true)
                }
                "fork_conversation" -> {
                    val id = payload.optString("id")
                    if (id.isBlank()) return WebSyncServer.CommandResult(false, "Missing conversation id")
                    scope.launch { viewModelProvider().forkConversation(id) }
                    WebSyncServer.CommandResult(true)
                }
                "rename_conversation" -> {
                    val id = payload.optString("id")
                    val title = payload.optString("title")
                    if (id.isBlank() || title.isBlank()) return WebSyncServer.CommandResult(false, "Missing id or title")
                    scope.launch { viewModelProvider().renameConversation(id, title) }
                    WebSyncServer.CommandResult(true)
                }
                "toggle_pin" -> {
                    val id = payload.optString("id")
                    if (id.isBlank()) return WebSyncServer.CommandResult(false, "Missing conversation id")
                    val pinned = if (payload.has("pinned")) payload.optBoolean("pinned") else !PinnedChats.isPinned(id)
                    PinnedChats.setPinned(id, pinned)
                    WebSyncServer.CommandResult(true)
                }
                "set_pinned_order" -> {
                    val idsArr = payload.optJSONArray("ids") ?: return WebSyncServer.CommandResult(false, "Missing ids array")
                    val ids = (0 until idsArr.length()).map { idsArr.getString(it) }
                    PinnedChats.setPinnedOrder(ids)
                    WebSyncServer.CommandResult(true)
                }
                "set_new_chat_agent" -> {
                    val agentStr = payload.optString("agent")
                    val agent = runCatching { AgentKind.valueOf(agentStr.uppercase()) }.getOrNull()
                        ?: return WebSyncServer.CommandResult(false, "Invalid agent: $agentStr")
                    scope.launch { viewModelProvider().setNewChatAgent(agent) }
                    WebSyncServer.CommandResult(true)
                }
                "select_model" -> {
                    val modelId = payload.optString("modelId")
                    if (modelId.isBlank()) return WebSyncServer.CommandResult(false, "Missing modelId")
                    scope.launch { viewModelProvider().selectModel(modelId) }
                    WebSyncServer.CommandResult(true)
                }
                "set_thinking_preference" -> {
                    val prefStr = payload.optString("preference")
                    val level = runCatching { ThinkingLevel.valueOf(prefStr.uppercase()) }.getOrNull()
                        ?: return WebSyncServer.CommandResult(false, "Invalid thinking preference")
                    scope.launch { viewModelProvider().setThinkingPreference(ThinkingPreference(level = level)) }
                    WebSyncServer.CommandResult(true)
                }
                "set_control" -> {
                    val id = payload.optString("id")
                    val value = payload.optString("value")
                    when (id) {
                        "thinking", "effort" -> {
                            val level = runCatching { ThinkingLevel.valueOf(value.uppercase()) }.getOrNull()
                                ?: return WebSyncServer.CommandResult(false, "Invalid thinking level: $value")
                            scope.launch { viewModelProvider().setThinkingPreference(ThinkingPreference(level = level)) }
                            WebSyncServer.CommandResult(true)
                        }
                        "sandbox" -> {
                            val enabled = value.equals("on", ignoreCase = true) || value.equals("true", ignoreCase = true)
                            scope.launch {
                                settingsRegistry.updateSetting("command_sandbox_enabled", enabled)
                                onSettingsChanged()
                            }
                            WebSyncServer.CommandResult(true)
                        }
                        "auto_exec", "permission_mode" -> {
                            scope.launch {
                                settingsRegistry.updateSetting("command_auto_execution_policy", value)
                                onSettingsChanged()
                            }
                            WebSyncServer.CommandResult(true)
                        }
                        else -> WebSyncServer.CommandResult(false, "Unsupported control: $id")
                    }
                }
                "clear_attachments" -> {
                    scope.launch { viewModelProvider().clearAttachments() }
                    WebSyncServer.CommandResult(true)
                }
                "add_attachment" -> {
                    val name = payload.optString("name").takeIf { it.isNotBlank() } ?: return WebSyncServer.CommandResult(false, "Missing attachment name")
                    val path = payload.optString("path").ifBlank { name }
                    val mimeType = payload.optString("mimeType").takeIf { it.isNotBlank() }
                    val base64 = payload.optString("base64").takeIf { it.isNotBlank() }
                    val isImage = payload.optBoolean("isImage", mimeType?.startsWith("image/") == true)
                    val size = payload.optLong("size", 0L)
                    val attachment = ai.antigem.domain.model.ChatAttachment(
                        name = name,
                        path = path,
                        isImage = isImage,
                        size = size,
                        mimeType = mimeType,
                        base64 = base64
                    )
                    scope.launch { viewModelProvider().addAttachment(attachment) }
                    WebSyncServer.CommandResult(true)
                }
                "remove_attachment" -> {
                    val id = payload.optString("id")
                    if (id.isBlank()) return WebSyncServer.CommandResult(false, "Missing attachment id")
                    scope.launch { viewModelProvider().removeAttachment(id) }
                    WebSyncServer.CommandResult(true)
                }

                // ---- Approvals ----
                "approve_tool" -> {
                    val toolId = payload.optString("toolId")
                    val scopeArg = payload.optString("scope").takeIf { it.isNotBlank() }
                    val vm = viewModelProvider()
                    val match = vm.pendingApprovals.value.firstOrNull { it.toolCall.id == toolId }
                        ?: return WebSyncServer.CommandResult(false, "Pending approval not found")
                    scope.launch { vm.approveAndExecuteTerminalTool(match.toolCall, match.messageId, scopeArg) }
                    WebSyncServer.CommandResult(true)
                }
                "reject_tool" -> {
                    val toolId = payload.optString("toolId")
                    val reason = payload.optString("reason").takeIf { it.isNotBlank() }
                    val vm = viewModelProvider()
                    val match = vm.pendingApprovals.value.firstOrNull { it.toolCall.id == toolId }
                        ?: return WebSyncServer.CommandResult(false, "Pending approval not found")
                    scope.launch { vm.rejectTerminalTool(match.toolCall, match.messageId, reason) }
                    WebSyncServer.CommandResult(true)
                }
                "approve_all_tools" -> {
                    val vm = viewModelProvider()
                    val list = vm.pendingApprovals.value
                    scope.launch { vm.approveAllPendingTools(list) }
                    WebSyncServer.CommandResult(true)
                }
                "reject_all_tools" -> {
                    val reason = payload.optString("reason").takeIf { it.isNotBlank() }
                    val vm = viewModelProvider()
                    val list = vm.pendingApprovals.value
                    scope.launch { vm.rejectAllPendingTools(list, reason) }
                    WebSyncServer.CommandResult(true)
                }
                "answer_question" -> {
                    val toolId = payload.optString("toolId")
                    val vm = viewModelProvider()
                    val match = vm.pendingApprovals.value.firstOrNull { it.toolCall.id == toolId }
                        ?: return WebSyncServer.CommandResult(false, "Pending question not found")
                    val questionnaire = match.toolCall.questionnaire
                        ?: return WebSyncServer.CommandResult(false, "Questionnaire not found")
                    val skip = payload.optBoolean("skip", false)
                    val cancel = payload.optBoolean("cancel", false)
                    val answerObj = payload.optJSONObject("answers") ?: JSONObject()
                    val customObj = payload.optJSONObject("custom") ?: JSONObject()
                    val responses = questionnaire.questions.map { question ->
                        val selected = answerObj.optJSONArray(question.id)?.let { arr ->
                            (0 until arr.length()).map { arr.optString(it) }
                        }.orEmpty()
                        val options = question.options.map { option ->
                            ai.antigem.data.remote.dto.AskQuestionOptionDto(
                                id = option.id,
                                text = option.label,
                                label = option.label,
                                description = option.description.orEmpty()
                            )
                        }
                        ai.antigem.data.remote.dto.AskQuestionResponseItemDto(
                            question = question.prompt,
                            options = options,
                            selectedOptionIds = selected,
                            isMultiSelect = question.isMultiSelect,
                            writeInResponse = customObj.optString(question.id).takeIf { it.isNotBlank() },
                            skipped = skip
                        )
                    }
                    val summary = if (skip) "Skipped question" else questionnaire.questions.joinToString("\n") { question ->
                        val selected = responses.first { it.question == question.prompt }.selectedOptionIds.orEmpty()
                        val labels = question.options.filter { it.id in selected }.map { it.label }
                        val writeIn = customObj.optString(question.id).takeIf { it.isNotBlank() }
                        "${question.prompt}: ${(labels + listOfNotNull(writeIn)).joinToString(", ")}"
                    }
                    scope.launch {
                        when {
                            cancel -> vm.cancelUserChoices(match.toolCall, match.messageId)
                            skip -> vm.skipUserChoices(match.toolCall, match.messageId, responses)
                            else -> vm.submitUserChoices(match.toolCall, match.messageId, responses, summary)
                        }
                    }
                    WebSyncServer.CommandResult(true)
                }
                "submit_choices" -> {
                    val toolId = payload.optString("toolId")
                    val messageId = payload.optString("messageId")
                    if (toolId.isBlank() || messageId.isBlank()) return WebSyncServer.CommandResult(false, "Missing toolId or messageId")
                    val vm = viewModelProvider()
                    val match = vm.pendingApprovals.value.firstOrNull { it.toolCall.id == toolId }
                        ?: return WebSyncServer.CommandResult(false, "Pending approval not found")
                    val answerObj = payload.optJSONObject("answers") ?: JSONObject()
                    val customObj = payload.optJSONObject("custom") ?: JSONObject()
                    val questionnaire = match.toolCall.questionnaire
                        ?: return WebSyncServer.CommandResult(false, "Questionnaire not found")
                    val responses = questionnaire.questions.map { question ->
                        val selected = answerObj.optJSONArray(question.id)?.let { arr ->
                            (0 until arr.length()).map { arr.optString(it) }
                        }.orEmpty()
                        val options = question.options.map { option ->
                            ai.antigem.data.remote.dto.AskQuestionOptionDto(
                                id = option.id,
                                text = option.label,
                                label = option.label,
                                description = option.description.orEmpty()
                            )
                        }
                        ai.antigem.data.remote.dto.AskQuestionResponseItemDto(
                            question = question.prompt,
                            options = options,
                            selectedOptionIds = selected,
                            isMultiSelect = question.isMultiSelect,
                            writeInResponse = customObj.optString(question.id).takeIf { it.isNotBlank() },
                            skipped = false
                        )
                    }
                    val summary = questionnaire.questions.joinToString("\n") { question ->
                        val selected = responses.first { it.question == question.prompt }.selectedOptionIds.orEmpty()
                        val labels = question.options.filter { it.id in selected }.map { it.label }
                        val writeIn = customObj.optString(question.id).takeIf { it.isNotBlank() }
                        "${question.prompt}: ${(labels + listOfNotNull(writeIn)).joinToString(", ")}"
                    }
                    scope.launch { vm.submitUserChoices(match.toolCall, match.messageId, responses, summary) }
                    WebSyncServer.CommandResult(true)
                }
                "skip_choices" -> {
                    val toolId = payload.optString("toolId")
                    val messageId = payload.optString("messageId")
                    if (toolId.isBlank() || messageId.isBlank()) return WebSyncServer.CommandResult(false, "Missing toolId or messageId")
                    val vm = viewModelProvider()
                    val match = vm.pendingApprovals.value.firstOrNull { it.toolCall.id == toolId }
                        ?: return WebSyncServer.CommandResult(false, "Pending approval not found")
                    val answerObj = payload.optJSONObject("answers") ?: JSONObject()
                    val questionnaire = match.toolCall.questionnaire
                        ?: return WebSyncServer.CommandResult(false, "Questionnaire not found")
                    val responses = questionnaire.questions.map { question ->
                        val selected = answerObj.optJSONArray(question.id)?.let { arr ->
                            (0 until arr.length()).map { arr.optString(it) }
                        }.orEmpty()
                        val options = question.options.map { option ->
                            ai.antigem.data.remote.dto.AskQuestionOptionDto(
                                id = option.id,
                                text = option.label,
                                label = option.label,
                                description = option.description.orEmpty()
                            )
                        }
                        ai.antigem.data.remote.dto.AskQuestionResponseItemDto(
                            question = question.prompt,
                            options = options,
                            selectedOptionIds = selected,
                            isMultiSelect = question.isMultiSelect,
                            writeInResponse = null,
                            skipped = true
                        )
                    }
                    scope.launch { vm.skipUserChoices(match.toolCall, match.messageId, responses) }
                    WebSyncServer.CommandResult(true)
                }
                "cancel_choices" -> {
                    val toolId = payload.optString("toolId")
                    val messageId = payload.optString("messageId")
                    if (toolId.isBlank() || messageId.isBlank()) return WebSyncServer.CommandResult(false, "Missing toolId or messageId")
                    val vm = viewModelProvider()
                    val match = vm.pendingApprovals.value.firstOrNull { it.toolCall.id == toolId }
                        ?: return WebSyncServer.CommandResult(false, "Pending approval not found")
                    scope.launch { vm.cancelUserChoices(match.toolCall, match.messageId) }
                    WebSyncServer.CommandResult(true)
                }

                // ---- Projects & IDE Tabs ----
                "switch_project" -> {
                    val path = payload.optString("path")
                    val project = IdeDaemonManager.projects.value.firstOrNull { it.path == path || it.name == path }
                        ?: return WebSyncServer.CommandResult(false, "Project not found")
                    IdeDaemonManager.setActiveProject(project)
                    WebSyncServer.CommandResult(true)
                }
                "add_project" -> {
                    val name = payload.optString("name").takeIf { it.isNotBlank() } ?: return WebSyncServer.CommandResult(false, "Missing project name")
                    val path = payload.optString("path").takeIf { it.isNotBlank() } ?: return WebSyncServer.CommandResult(false, "Missing project path")
                    IdeDaemonManager.addProject(name, path)
                    WebSyncServer.CommandResult(true)
                }
                "remove_project" -> {
                    val path = payload.optString("path").takeIf { it.isNotBlank() } ?: return WebSyncServer.CommandResult(false, "Missing project path")
                    val removed = IdeDaemonManager.removeProject(path)
                    if (!removed) return WebSyncServer.CommandResult(false, "Project not found")
                    WebSyncServer.CommandResult(true)
                }
                "select_tab" -> {
                    val path = payload.optString("path").takeIf { it.isNotBlank() }
                    IdeDaemonManager.setActiveTabPath(path)
                    WebSyncServer.CommandResult(true)
                }
                "open_tab" -> {
                    val path = payload.optString("path").takeIf { it.isNotBlank() } ?: return WebSyncServer.CommandResult(false, "Missing tab path")
                    val name = payload.optString("name").takeIf { it.isNotBlank() } ?: path
                    val content = payload.optString("content").ifBlank { "" }
                    IdeDaemonManager.openOrSelectTab(path, name, content)
                    WebSyncServer.CommandResult(true)
                }
                "close_tab" -> {
                    val path = payload.optString("path")
                    if (path.isBlank()) return WebSyncServer.CommandResult(false, "Missing tab path")
                    IdeDaemonManager.closeTab(path)
                    WebSyncServer.CommandResult(true)
                }
                "reorder_tabs" -> {
                    val pathsArr = payload.optJSONArray("paths") ?: return WebSyncServer.CommandResult(false, "Missing paths")
                    val order = (0 until pathsArr.length()).map { pathsArr.getString(it) }
                    val existing = IdeDaemonManager.openTabs.value.associateBy { it.path }
                    val reordered = order.mapNotNull { existing[it] } +
                        IdeDaemonManager.openTabs.value.filter { it.path !in order.toSet() }
                    IdeDaemonManager.setOpenTabs(reordered)
                    WebSyncServer.CommandResult(true)
                }

                // ---- Settings ----
                "update_setting" -> {
                    val key = payload.optString("key")
                    val value = payload.opt("value")
                    if (key.isBlank()) return WebSyncServer.CommandResult(false, "Missing setting key")
                    scope.launch(Dispatchers.IO) {
                        if (settingsRegistry.updateSetting(key, value)) {
                            onSettingsChanged()
                        }
                    }
                    WebSyncServer.CommandResult(true)
                }

                // ---- Notes ----
                "notes_list" -> {
                    NotesRepository.init(application)
                    val arr = JSONArray().apply {
                        NotesRepository.notes.value.forEach { put(NotesRepository.toJson(it)) }
                    }
                    WebSyncServer.CommandResult(true, data = JSONObject().put("notes", arr))
                }
                "notes_action" -> {
                    NotesRepository.init(application)
                    val action = payload.optString("action")
                    val noteJson = payload.optJSONObject("note") ?: JSONObject()
                    val id = noteJson.optString("id")
                    val kind = ai.antigem.data.notes.NoteKind.from(noteJson.optString("kind"))
                        ?: ai.antigem.data.notes.NoteKind.NOTE
                    val items = noteJson.optJSONArray("items")?.let { arr ->
                        (0 until arr.length()).map { i ->
                            val item = arr.optJSONObject(i) ?: JSONObject()
                            ai.antigem.data.notes.TodoItem(
                                id = item.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                                text = item.optString("text"),
                                done = item.optBoolean("done")
                            )
                        }
                    }.orEmpty()
                    val note = ai.antigem.data.notes.Note(
                        id = id.ifBlank { java.util.UUID.randomUUID().toString() },
                        kind = kind,
                        title = noteJson.optString("title"),
                        text = noteJson.optString("text"),
                        items = items,
                        pinned = noteJson.optBoolean("pinned"),
                        createdAt = noteJson.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = noteJson.optLong("updatedAt", System.currentTimeMillis())
                    )
                    val success = when (action) {
                        "create" -> {
                            NotesRepository.create(kind, note.title, note.text, items.map { it.text }, note.pinned)
                            true
                        }
                        "update" -> id.isNotBlank() && NotesRepository.update(id) { current ->
                            current.copy(kind = kind, title = note.title, text = note.text, items = items, pinned = note.pinned)
                        } != null
                        "delete" -> id.isNotBlank() && NotesRepository.delete(id) != null
                        "restore" -> {
                            NotesRepository.restore(note)
                            true
                        }
                        else -> false
                    }
                    if (!success) WebSyncServer.CommandResult(false, "Note action failed")
                    else WebSyncServer.CommandResult(true)
                }
                "notes_save" -> {
                    NotesRepository.init(application)
                    val id = payload.optString("id")
                    val title = payload.optString("title")
                    val text = payload.optString("body")
                    val pinned = payload.optBoolean("pinned", false)
                    val saved = if (id.isBlank()) {
                        NotesRepository.create(kind = ai.antigem.data.notes.NoteKind.NOTE, title = title, text = text, pinned = pinned)
                    } else {
                        NotesRepository.update(id) { existing ->
                            existing.copy(
                                title = if (payload.has("title")) title else existing.title,
                                text = if (payload.has("body")) text else existing.text,
                                pinned = if (payload.has("pinned")) pinned else existing.pinned,
                                updatedAt = System.currentTimeMillis()
                            )
                        }
                    }
                    if (saved != null) {
                        WebSyncServer.CommandResult(true, data = JSONObject().put("note", NotesRepository.toJson(saved)))
                    } else {
                        WebSyncServer.CommandResult(false, "Note not found")
                    }
                }
                "notes_delete" -> {
                    NotesRepository.init(application)
                    val id = payload.optString("id")
                    val deleted = NotesRepository.delete(id)
                    WebSyncServer.CommandResult(deleted != null, if (deleted == null) "Note not found" else null)
                }

                // ---- Checkpoints ----
                "checkpoints_restore" -> {
                    val path = payload.optString("path").ifBlank {
                        IdeDaemonManager.activeProject.value?.path.orEmpty()
                    }
                    val id = payload.optString("id")
                    if (path.isBlank() || id.isBlank()) {
                        return WebSyncServer.CommandResult(false, "Missing checkpoint path or id")
                    }
                    scope.launch { ai.antigem.data.checkpoint.ProjectCheckpoints.restore(path, id) }
                    WebSyncServer.CommandResult(true)
                }
                "checkpoints_delete" -> {
                    val path = payload.optString("path").ifBlank {
                        IdeDaemonManager.activeProject.value?.path.orEmpty()
                    }
                    val id = payload.optString("id")
                    if (path.isBlank() || id.isBlank()) {
                        return WebSyncServer.CommandResult(false, "Missing checkpoint path or id")
                    }
                    scope.launch { ai.antigem.data.checkpoint.ProjectCheckpoints.delete(path, listOf(id)) }
                    WebSyncServer.CommandResult(true)
                }
                "checkpoint_action" -> {
                    val req = payload.optJSONObject("request") ?: JSONObject()
                    val op = req.optString("op")
                    val path = req.optString("path").ifBlank { IdeDaemonManager.activeProject.value?.path.orEmpty() }
                    val id = req.optString("id")
                    when (op) {
                        "restore" -> if (path.isNotBlank() && id.isNotBlank()) {
                            scope.launch { ai.antigem.data.checkpoint.ProjectCheckpoints.restore(path, id) }
                            WebSyncServer.CommandResult(true)
                        } else WebSyncServer.CommandResult(false, "Missing checkpoint path or id")
                        "delete" -> if (path.isNotBlank() && id.isNotBlank()) {
                            scope.launch { ai.antigem.data.checkpoint.ProjectCheckpoints.delete(path, listOf(id)) }
                            WebSyncServer.CommandResult(true)
                        } else WebSyncServer.CommandResult(false, "Missing checkpoint path or id")
                        else -> WebSyncServer.CommandResult(false, "Unsupported checkpoint op: $op")
                    }
                }
                "memory_request", "automations_watch", "automation_action", "jarvis_action" -> {
                    // Forwarded from web-sync-ui; acknowledged for real-time bridge compatibility
                    WebSyncServer.CommandResult(true)
                }

                else -> WebSyncServer.CommandResult(false, "Unknown action: $action")
            }
        }.getOrElse { e ->
            WebSyncServer.CommandResult(false, e.message ?: "Command failed")
        }
    }
}
