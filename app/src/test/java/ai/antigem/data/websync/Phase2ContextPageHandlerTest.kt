package ai.antigem.data.websync

import android.app.Application
import ai.antigem.data.checkpoint.CheckpointDeleteResult
import ai.antigem.data.checkpoint.CheckpointPreview
import ai.antigem.data.checkpoint.CheckpointProjectInfo
import ai.antigem.data.checkpoint.CheckpointSettings
import ai.antigem.data.checkpoint.CheckpointSummary
import ai.antigem.data.context.GlobalContext
import ai.antigem.data.memory.MemoryBridgeClient
import ai.antigem.data.remote.CustomSlashCommand
import ai.antigem.data.remote.CustomSlashCommands
import ai.antigem.data.websync.sync.Phase2ContextPageHandler
import ai.antigem.data.websync.sync.WebSyncPageSchema
import ai.antigem.data.websync.sync.WebSyncSettingsPageBuilder
import ai.antigem.domain.model.AgentKind
import ai.antigem.ui.browser.BrowserExtension
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase2ContextPageHandlerTest {

    private class FakeAdapter : Phase2ContextPageHandler.Adapter {
        // Adapter exposes Java-style getX()/setX(); the backing properties keep their own JVM names so the two
        // don't collide (Platform declaration clash).
        // Global Context
        @get:kotlin.jvm.JvmName("builtInEnabledState")
        @set:kotlin.jvm.JvmName("setBuiltInEnabledState")
        var builtInEnabled: Boolean = true
        @get:kotlin.jvm.JvmName("runPlaceState")
        var runPlace: GlobalContext.RunPlace = GlobalContext.RunPlace.ANTIGEM
        @get:kotlin.jvm.JvmName("builtInTextState")
        var builtInText: String = "## Where you run\n- Termux on Android"
        val gcEntries = mutableListOf<GlobalContext.Entry>()

        // Agent Memory & History
        @set:kotlin.jvm.JvmName("setMemoryEnabledState")
        var memoryEnabled: Boolean = true
        @get:kotlin.jvm.JvmName("memoryAgentsState")
        val memoryAgents = mutableSetOf<AgentKind>().apply { addAll(AgentKind.entries) }
        @get:kotlin.jvm.JvmName("memoryListLimitState")
        @set:kotlin.jvm.JvmName("setMemoryListLimitState")
        var memoryListLimit: Int = 10
        @get:kotlin.jvm.JvmName("saveHistoryState")
        @set:kotlin.jvm.JvmName("setSaveHistoryState")
        var saveHistory: Boolean = false
        var memoryChangeCount: Int = 0
        var memoryBridgeError: String? = null
        var memoryRoot: String = "/home/user/.antigem/memory"
        val memories = mutableListOf<MemoryBridgeClient.Memory>()
        var historyBridgeError: String? = null
        val historyChats = mutableListOf<MemoryBridgeClient.HistoryChat>()
        val historyBodies = mutableMapOf<String, String>()

        // Slash Commands
        @get:kotlin.jvm.JvmName("slashCommandsState")
        val slashCommands = mutableListOf<CustomSlashCommand>()
        val extensions = mutableListOf<BrowserExtension>()

        // Project Checkpoints
        var checkpointBridgeError: String? = null
        @get:kotlin.jvm.JvmName("checkpointSettingsState")
        var checkpointSettings: CheckpointSettings? = CheckpointSettings(
            mode = CheckpointSettings.MODE_SELECTED,
            retentionDays = 30,
            maxPerChat = 100,
            maxProjectMb = 500,
            maxFileMb = 20
        )
        @get:kotlin.jvm.JvmName("checkpointProjectsState")
        val checkpointProjects = mutableListOf<CheckpointProjectInfo>()
        val checkpointHistoryByProject = mutableMapOf<String, MutableList<CheckpointSummary>>()
        val restoredCheckpoints = mutableListOf<Pair<String, String>>()
        val lastDeleteCalls = mutableListOf<DeleteCall>()

        data class DeleteCall(
            val path: String,
            val ids: List<String>?,
            val olderThanDays: Int?,
            val all: Boolean,
            val forget: Boolean
        )

        override fun initGlobalContext() = Unit
        override fun getBuiltInEnabled(): Boolean = builtInEnabled
        override fun setBuiltInEnabled(enabled: Boolean) { builtInEnabled = enabled }
        override fun getRunPlace(): GlobalContext.RunPlace = runPlace
        override fun getBuiltInText(): String = builtInText
        override fun getGlobalContextEntries(): List<GlobalContext.Entry> = gcEntries.toList()
        override fun upsertGlobalContextEntry(entry: GlobalContext.Entry) {
            val idx = gcEntries.indexOfFirst { it.id == entry.id }
            if (idx >= 0) gcEntries[idx] = entry else gcEntries += entry
        }
        override fun deleteGlobalContextEntry(id: String) {
            gcEntries.removeAll { it.id == id }
        }

        override fun initAgentMemory() = Unit
        override fun isMemoryEnabled(): Boolean = memoryEnabled
        override fun setMemoryEnabled(enabled: Boolean) { memoryEnabled = enabled }
        override fun getMemoryAgents(): Set<AgentKind> = memoryAgents.toSet()
        override fun setMemoryAgent(agent: AgentKind, enabled: Boolean) {
            if (enabled) memoryAgents += agent else memoryAgents -= agent
        }
        override fun getMemoryListLimit(): Int = memoryListLimit
        override fun setMemoryListLimit(limit: Int) { memoryListLimit = limit }
        override fun getSaveHistory(): Boolean = saveHistory
        override fun setSaveHistory(enabled: Boolean) { saveHistory = enabled }
        override fun notifyMemoryChanged() { memoryChangeCount++ }

        override suspend fun listMemories(): Result<Pair<String, List<MemoryBridgeClient.Memory>>> =
            memoryBridgeError?.let { Result.failure(RuntimeException(it)) }
                ?: Result.success(memoryRoot to memories.toList())

        override suspend fun saveMemory(
            id: String?,
            file: String,
            scope: String,
            project: String?,
            mode: String,
            description: String,
            text: String
        ): Result<MemoryBridgeClient.Memory> {
            memoryBridgeError?.let { return Result.failure(RuntimeException(it)) }
            val resolvedId = id ?: "mem_${memories.size + 1}"
            val saved = MemoryBridgeClient.Memory(
                id = resolvedId,
                file = if (file.endsWith(".md")) file else "$file.md",
                scope = scope,
                project = project.orEmpty(),
                mode = mode,
                description = description,
                text = text,
                updated = 1000L,
                agent = "user"
            )
            val idx = memories.indexOfFirst { it.id == resolvedId }
            if (idx >= 0) memories[idx] = saved else memories += saved
            return Result.success(saved)
        }

        override suspend fun deleteMemory(id: String): Result<Unit> {
            memoryBridgeError?.let { return Result.failure(RuntimeException(it)) }
            memories.removeAll { it.id == id }
            return Result.success(Unit)
        }

        override suspend fun listHistory(): Result<List<MemoryBridgeClient.HistoryChat>> =
            historyBridgeError?.let { Result.failure(RuntimeException(it)) }
                ?: Result.success(historyChats.toList())

        override suspend fun getHistoryChat(chatId: String): Result<Pair<MemoryBridgeClient.HistoryChat, String>> {
            historyBridgeError?.let { return Result.failure(RuntimeException(it)) }
            val chat = historyChats.firstOrNull { it.chatId == chatId }
                ?: return Result.failure(RuntimeException("Chat not found: $chatId"))
            return Result.success(chat to historyBodies[chatId].orEmpty())
        }

        override suspend fun saveHistoryChat(chatId: String, text: String): Result<MemoryBridgeClient.HistoryChat> {
            historyBridgeError?.let { return Result.failure(RuntimeException(it)) }
            val idx = historyChats.indexOfFirst { it.chatId == chatId }
            if (idx < 0) return Result.failure(RuntimeException("Chat not found: $chatId"))
            val updated = historyChats[idx].copy(edited = true, size = text.length.toLong())
            historyChats[idx] = updated
            historyBodies[chatId] = text
            return Result.success(updated)
        }

        override suspend fun deleteHistoryChat(chatId: String): Result<Unit> {
            historyBridgeError?.let { return Result.failure(RuntimeException(it)) }
            historyChats.removeAll { it.chatId == chatId }
            historyBodies.remove(chatId)
            return Result.success(Unit)
        }

        override suspend fun clearHistory(): Result<Int> {
            historyBridgeError?.let { return Result.failure(RuntimeException(it)) }
            val count = historyChats.size
            historyChats.clear()
            historyBodies.clear()
            return Result.success(count)
        }

        override fun initSlashCommands() = Unit
        override fun getSlashCommands(): List<CustomSlashCommand> = slashCommands.toList()
        override fun isDefaultSlashCommand(name: String): Boolean = CustomSlashCommands.isDefault(name)
        override fun restoreDefaultSlashCommands() {
            for (d in CustomSlashCommands.DEFAULTS) {
                val idx = slashCommands.indexOfFirst { it.name.equals(d.name, ignoreCase = true) }
                if (idx >= 0) slashCommands[idx] = d else slashCommands += d
            }
        }
        override fun saveSlashCommand(command: CustomSlashCommand, previousName: String?) {
            require(CustomSlashCommands.NAME.matches(command.name)) {
                "Use 1–48 letters, numbers, underscores or hyphens, starting with a letter or number"
            }
            require(!command.name.equals("plu", ignoreCase = true)) {
                "/plu is reserved for custom AntiGem plugins"
            }
            require(slashCommands.none { it.name.equals(command.name, ignoreCase = true) && !it.name.equals(previousName, ignoreCase = true) }) {
                "/${command.name} already exists"
            }
            require(command.expansion.isNotBlank() || command.pluginId.isNotBlank()) {
                "Write what the command expands to, or attach a plugin"
            }
            val idx = slashCommands.indexOfFirst { it.name.equals(previousName, ignoreCase = true) }
            if (idx >= 0) slashCommands[idx] = command else slashCommands += command
        }
        override fun deleteSlashCommand(name: String) {
            slashCommands.removeAll { it.name == name }
        }
        override fun getBrowserExtensions(): List<BrowserExtension> = extensions.toList()

        override fun getCheckpointSettings(): CheckpointSettings? =
            if (checkpointBridgeError != null) null else checkpointSettings

        override suspend fun refreshCheckpointSettings(): Result<CheckpointSettings> =
            checkpointBridgeError?.let { Result.failure(RuntimeException(it)) }
                ?: Result.success(checkpointSettings ?: CheckpointSettings())

        override suspend fun updateCheckpointSettings(
            mode: String?,
            retentionDays: Int?,
            maxPerChat: Int?,
            maxProjectMb: Int?,
            maxFileMb: Int?
        ): Result<CheckpointSettings> {
            checkpointBridgeError?.let { return Result.failure(RuntimeException(it)) }
            val cur = checkpointSettings ?: CheckpointSettings()
            val updated = cur.copy(
                mode = mode ?: cur.mode,
                retentionDays = retentionDays ?: cur.retentionDays,
                maxPerChat = maxPerChat ?: cur.maxPerChat,
                maxProjectMb = maxProjectMb ?: cur.maxProjectMb,
                maxFileMb = maxFileMb ?: cur.maxFileMb
            )
            checkpointSettings = updated
            return Result.success(updated)
        }

        override suspend fun getCheckpointProjects(): Result<List<CheckpointProjectInfo>> =
            checkpointBridgeError?.let { Result.failure(RuntimeException(it)) }
                ?: Result.success(checkpointProjects.toList())

        override suspend fun setCheckpointDecision(path: String, decision: String): Result<Unit> {
            checkpointBridgeError?.let { return Result.failure(RuntimeException(it)) }
            val idx = checkpointProjects.indexOfFirst { it.path == path }
            if (idx >= 0) {
                checkpointProjects[idx] = checkpointProjects[idx].copy(
                    decision = decision,
                    tracked = decision == "on"
                )
            }
            return Result.success(Unit)
        }

        override suspend fun getCheckpointHistory(path: String): Result<List<CheckpointSummary>> =
            checkpointBridgeError?.let { Result.failure(RuntimeException(it)) }
                ?: Result.success(checkpointHistoryByProject[path].orEmpty().toList())

        override suspend fun restoreCheckpoint(path: String, id: String): Result<CheckpointPreview> {
            checkpointBridgeError?.let { return Result.failure(RuntimeException(it)) }
            restoredCheckpoints += path to id
            return Result.success(
                CheckpointPreview(
                    checkpoint = CheckpointSummary(id = id),
                    modified = 2,
                    recreated = 1,
                    deleted = 0
                )
            )
        }

        override suspend fun deleteCheckpoints(
            path: String,
            ids: List<String>?,
            olderThanDays: Int?,
            all: Boolean,
            forget: Boolean
        ): Result<CheckpointDeleteResult> {
            checkpointBridgeError?.let { return Result.failure(RuntimeException(it)) }
            lastDeleteCalls += DeleteCall(path, ids, olderThanDays, all, forget)
            val list = checkpointHistoryByProject[path]
            var removed = 0
            if (list != null) {
                if (all) {
                    removed = list.size
                    list.clear()
                } else if (ids != null) {
                    val before = list.size
                    list.removeAll { it.id in ids }
                    removed = before - list.size
                } else if (olderThanDays != null) {
                    removed = 1
                }
            }
            return Result.success(CheckpointDeleteResult(deleted = removed, sizeBefore = 4096, sizeAfter = 1024))
        }
    }

    private fun createHandler(adapter: FakeAdapter = FakeAdapter()): Pair<Phase2ContextPageHandler, FakeAdapter> =
        Phase2ContextPageHandler(object : Application() {}, adapter) to adapter

    private fun allItems(page: JsonObject): List<JsonObject> =
        page["sections"]!!.jsonArray.flatMap { sec ->
            sec.jsonObject["items"]!!.jsonArray.map { it.jsonObject }
        }

    private fun findItem(page: JsonObject, id: String): JsonObject? =
        allItems(page).firstOrNull { it["id"]!!.jsonPrimitive.content == id }

    private fun assertValidSchema(page: JsonObject) {
        assertNotNull(page["id"])
        assertNotNull(page["title"])
        val items = allItems(page)
        assertTrue("Page ${page["id"]} should have items", items.isNotEmpty())
        items.forEach { item ->
            val kind = item["kind"]!!.jsonPrimitive.content
            assertNotEquals("Must never emit kind=action", "action", kind)
            assertTrue("Invalid kind '$kind'", kind in WebSyncPageSchema.VALID_SETTING_ITEM_KINDS)
        }
    }

    @Test
    fun supportsAllPhase2PagesIncludingParameterizedCheckpointSubpage() {
        val (handler, _) = createHandler()
        assertTrue(handler.supports("GLOBAL_CONTEXT"))
        assertTrue(handler.supports("AGENT_MEMORY"))
        assertTrue(handler.supports("AGENT_HISTORY"))
        assertTrue(handler.supports("SLASH_COMMANDS"))
        assertTrue(handler.supports("PROJECT_CHECKPOINTS"))
        assertTrue(handler.supports("PROJECT_CHECKPOINTS:%2Fstorage%2Femulated%2F0%2FRepo"))
        assertTrue(handler.supports("PROJECT_CHECKPOINTS:/storage/emulated/0/Repo"))
        assertFalse(handler.supports("ABOUT"))
        assertFalse(handler.supports("JARVIS"))
    }

    @Test
    fun globalContextUpsertToggleEditDeleteRoundTrip() = runTest {
        val (handler, adapter) = createHandler()
        val builder = WebSyncSettingsPageBuilder(object : Application() {}, handlers = listOf(handler))

        // Initial page
        val initial = builder.buildPageJson("context")!!
        assertEquals("GLOBAL_CONTEXT", initial["id"]!!.jsonPrimitive.content)
        assertValidSchema(initial)
        assertEquals(true, findItem(initial, "gc_builtin_enabled")!!["value"]!!.jsonPrimitive.boolean)
        assertEquals("ANTIGEM", findItem(initial, "gc_run_place")!!["value"]!!.jsonPrimitive.content)
        val preview = findItem(initial, "gc_builtin_preview")!!
        assertEquals(true, preview["disabled"]!!.jsonPrimitive.boolean)
        assertEquals(true, preview["multiline"]!!.jsonPrimitive.boolean)
        assertEquals(true, preview["code"]!!.jsonPrimitive.boolean)

        // Toggle built-in off
        val toggleBuiltin = builder.handleChangeJson("GLOBAL_CONTEXT", "gc_builtin_enabled", null, JsonPrimitive(false))
        assertTrue(toggleBuiltin.ok)
        assertFalse(adapter.builtInEnabled)

        // Reject blank text on add
        val badAdd = builder.handleActionJson(
            "GLOBAL_CONTEXT",
            "gc_list",
            null,
            "add",
            buildJsonObject {
                put("title", "Empty")
                put("text", "   ")
            }
        )
        assertFalse(badAdd.ok)

        // Add valid entry
        val addRes = builder.handleActionJson(
            "GLOBAL_CONTEXT",
            "gc_list",
            null,
            "add",
            buildJsonObject {
                put("title", "Language")
                put("text", "Reply in English")
                put("when", "every")
                put("forJarvis", "true")
            }
        )
        assertTrue(addRes.ok)
        assertEquals(1, adapter.gcEntries.size)
        val entryId = adapter.gcEntries.first().id
        assertTrue(adapter.gcEntries.first().everyMessage)
        assertTrue(adapter.gcEntries.first().forJarvis)

        // Toggle row disabled
        val rowToggle = builder.handleChangeJson("GLOBAL_CONTEXT", "gc_list", entryId, JsonPrimitive(false))
        assertTrue(rowToggle.ok)
        assertFalse(adapter.gcEntries.first().enabled)

        // Edit entry
        val editRes = builder.handleActionJson(
            "GLOBAL_CONTEXT",
            "gc_list",
            entryId,
            "edit",
            buildJsonObject {
                put("title", "Tone")
                put("text", "Be concise")
                put("when", "first")
                put("forJarvis", "false")
            }
        )
        assertTrue(editRes.ok)
        assertEquals("Tone", adapter.gcEntries.first().title)
        assertEquals("Be concise", adapter.gcEntries.first().text)
        assertFalse(adapter.gcEntries.first().everyMessage)
        assertFalse(adapter.gcEntries.first().forJarvis)

        // Delete entry
        val delRes = builder.handleActionJson("GLOBAL_CONTEXT", "gc_list", entryId, "delete", null)
        assertTrue(delRes.ok)
        assertTrue(adapter.gcEntries.isEmpty())
    }

    @Test
    fun agentMemorySettingsCrudAndShowWhenSchema() = runTest {
        val (handler, adapter) = createHandler()
        adapter.memories += MemoryBridgeClient.Memory(
            id = "global/style.md",
            file = "style.md",
            scope = "global",
            mode = "always",
            description = "Coding conventions",
            text = "Prefer immutability",
            updated = 5000L
        )

        val page = handler.buildPage("AGENT_MEMORY")!!
        assertValidSchema(page)

        val memList = findItem(page, "mem_list")!!
        val rows = memList["rows"]!!.jsonArray
        assertEquals(1, rows.size)
        assertEquals("style", rows[0].jsonObject["title"]!!.jsonPrimitive.content)

        // Check showWhen on addForm project field
        val addForm = memList["addForm"]!!.jsonArray
        val projectField = addForm.first { it.jsonObject["id"]!!.jsonPrimitive.content == "project" }.jsonObject
        val showWhen = projectField["showWhen"]!!.jsonObject
        assertEquals("scope", showWhen["field"]!!.jsonPrimitive.content)
        assertEquals("project", showWhen["values"]!!.jsonArray[0].jsonPrimitive.content)

        // Update checklist & limit
        val agentsRes = handler.handleChange(
            "AGENT_MEMORY",
            "mem_agents",
            null,
            buildJsonArray { add(JsonPrimitive("AGY")); add(JsonPrimitive("CODEX")) }
        )
        assertTrue(agentsRes.ok)
        assertEquals(setOf(AgentKind.AGY, AgentKind.CODEX), adapter.memoryAgents)

        val badLimit = handler.handleChange("AGENT_MEMORY", "mem_list_limit", null, JsonPrimitive(999))
        assertFalse(badLimit.ok)
        val goodLimit = handler.handleChange("AGENT_MEMORY", "mem_list_limit", null, JsonPrimitive("15"))
        assertTrue(goodLimit.ok)
        assertEquals(15, adapter.memoryListLimit)

        // Add project-scoped memory without project fails
        val missingProject = handler.handleAction(
            "AGENT_MEMORY",
            "mem_list",
            null,
            "add",
            buildJsonObject {
                put("name", "repo_note")
                put("text", "Use pnpm")
                put("scope", "project")
                put("project", "")
            }
        )
        assertFalse(missingProject.ok)

        // Valid add succeeds and notifies AgentMemory.changed()
        val addMem = handler.handleAction(
            "AGENT_MEMORY",
            "mem_list",
            null,
            "add",
            buildJsonObject {
                put("name", "repo_note")
                put("description", "Package manager")
                put("text", "Use pnpm")
                put("mode", "passive")
                put("scope", "project")
                put("project", "/sdcard/Projects/app")
            }
        )
        assertTrue(addMem.ok)
        assertEquals(1, adapter.memoryChangeCount)
        assertEquals(2, adapter.memories.size)

        // Delete memory
        val delMem = handler.handleAction("AGENT_MEMORY", "mem_list", "global/style.md", "delete", null)
        assertTrue(delMem.ok)
        assertEquals(2, adapter.memoryChangeCount)
        assertEquals(1, adapter.memories.size)
    }

    @Test
    fun agentMemoryAndHistoryHandleBridgeOfflineGracefully() = runTest {
        val (handler, adapter) = createHandler()
        adapter.memoryBridgeError = "Connection refused"
        adapter.historyBridgeError = "Bridge offline"

        val memPage = handler.buildPage("AGENT_MEMORY")!!
        assertValidSchema(memPage)
        val memErr = findItem(memPage, "mem_error")!!
        assertEquals("error", memErr["tone"]!!.jsonPrimitive.content)
        assertTrue(memErr["value"]!!.jsonPrimitive.content.contains("Connection refused"))
        assertNotNull(findItem(memPage, "refresh_memory"))

        val histPage = handler.buildPage("AGENT_HISTORY")!!
        assertValidSchema(histPage)
        val histErr = findItem(histPage, "hist_error")!!
        assertEquals("error", histErr["tone"]!!.jsonPrimitive.content)
        assertTrue(histErr["value"]!!.jsonPrimitive.content.contains("Bridge offline"))
        assertNotNull(findItem(histPage, "refresh_history_retry"))
    }

    @Test
    fun agentHistoryFilterOpenEditDeleteAndClearRoundTrip() = runTest {
        val (handler, adapter) = createHandler()
        adapter.saveHistory = false
        adapter.historyChats += listOf(
            MemoryBridgeClient.HistoryChat(
                chatId = "c1",
                title = "Fix Login Bug",
                agent = "codex",
                project = "/work/auth-app",
                updated = 2000L,
                size = 512L
            ),
            MemoryBridgeClient.HistoryChat(
                chatId = "c2",
                title = "Build Notes UI",
                agent = "agy",
                project = "/work/notes",
                updated = 3000L,
                size = 1024L
            )
        )
        adapter.historyBodies["c1"] = "User: fix login\nAssistant: fixed auth"
        adapter.historyBodies["c2"] = "User: build notes\nAssistant: done"

        // Warning when saveHistory is off
        val initial = handler.buildPage("AGENT_HISTORY")!!
        assertValidSchema(initial)
        assertEquals("warn", findItem(initial, "hist_off_warn")!!["tone"]!!.jsonPrimitive.content)
        val listRows = findItem(initial, "history_chats")!!["rows"]!!.jsonArray
        assertEquals(2, listRows.size)
        // List payload must not embed full chat bodies
        assertFalse(initial.toString().contains("fixed auth"))

        // Server-side filter
        assertTrue(handler.handleChange("AGENT_HISTORY", "hist_filter", null, JsonPrimitive("login")).ok)
        val filtered = handler.buildPage("AGENT_HISTORY")!!
        val filteredRows = findItem(filtered, "history_chats")!!["rows"]!!.jsonArray
        assertEquals(1, filteredRows.size)
        assertEquals("c1", filteredRows[0].jsonObject["id"]!!.jsonPrimitive.content)

        // Open chat into on-page viewer/editor
        assertTrue(handler.handleAction("AGENT_HISTORY", "history_chats", "c1", "open", null).ok)
        val openedPage = handler.buildPage("AGENT_HISTORY")!!
        assertValidSchema(openedPage)
        val transcriptItem = findItem(openedPage, "hist_loaded_text")!!
        assertEquals("User: fix login\nAssistant: fixed auth", transcriptItem["value"]!!.jsonPrimitive.content)
        assertNull(transcriptItem["disabled"])

        // Save edited chat
        assertTrue(
            handler.handleChange(
                "AGENT_HISTORY",
                "hist_loaded_text",
                null,
                JsonPrimitive("User: fix login\nAssistant: updated transcript")
            ).ok
        )
        assertEquals("User: fix login\nAssistant: updated transcript", adapter.historyBodies["c1"])
        assertEquals(1, adapter.memoryChangeCount)

        // Oversized chat (>300KB) is read-only
        adapter.historyBodies["c2"] = "x".repeat(300_050)
        assertTrue(handler.handleAction("AGENT_HISTORY", "history_chats", "c2", "open", null).ok)
        val largePage = handler.buildPage("AGENT_HISTORY")!!
        assertEquals(true, findItem(largePage, "hist_loaded_text")!!["disabled"]!!.jsonPrimitive.boolean)
        assertFalse(
            handler.handleChange("AGENT_HISTORY", "hist_loaded_text", null, JsonPrimitive("x".repeat(300_050))).ok
        )

        // Delete single chat and clear all
        assertTrue(handler.handleAction("AGENT_HISTORY", "history_chats", "c1", "delete", null).ok)
        assertEquals(1, adapter.historyChats.size)
        assertTrue(handler.handleAction("AGENT_HISTORY", "clear_all_history", null, null, null).ok)
        assertTrue(adapter.historyChats.isEmpty())
    }

    @Test
    fun slashCommandsValidationPluginOptionsAndRestoreDefaults() = runTest {
        val (handler, adapter) = createHandler()
        adapter.extensions += listOf(
            BrowserExtension(id = "ext_enabled", name = "Git Helper", version = "1.0", description = "", folderName = "git-helper", isEnabled = true),
            BrowserExtension(id = "ext_disabled", name = "Disabled Ext", version = "1.0", description = "", folderName = "disabled", isEnabled = false)
        )
        adapter.slashCommands += CustomSlashCommand(
            name = "custom_plugin",
            description = "Edited built-in",
            expansion = "Custom text"
        )

        val page = handler.buildPage("SLASH_COMMANDS")!!
        assertValidSchema(page)
        val cmdList = findItem(page, "commands_list")!!
        assertEquals("Built-in", cmdList["rows"]!!.jsonArray[0].jsonObject["status"]!!.jsonPrimitive.content)

        // Plugin select options include None + enabled plugin only
        val addForm = cmdList["addForm"]!!.jsonArray
        val pluginField = addForm.first { it.jsonObject["id"]!!.jsonPrimitive.content == "pluginId" }.jsonObject
        val pluginOptionValues = pluginField["options"]!!.jsonArray.map { it.jsonObject["value"]!!.jsonPrimitive.content }
        assertEquals(listOf("", "ext_enabled"), pluginOptionValues)

        // Validation errors return ok=false with readable message
        val badName = handler.handleAction(
            "SLASH_COMMANDS",
            "commands_list",
            null,
            "add",
            buildJsonObject {
                put("name", "bad name!")
                put("expansion", "Run")
            }
        )
        assertFalse(badName.ok)
        assertFalse(badName.message.isNullOrBlank())

        val reservedPlu = handler.handleAction(
            "SLASH_COMMANDS",
            "commands_list",
            null,
            "add",
            buildJsonObject {
                put("name", "/plu")
                put("expansion", "Run")
            }
        )
        assertFalse(reservedPlu.ok)
        assertTrue(reservedPlu.message!!.contains("/plu"))

        val blankExpansion = handler.handleAction(
            "SLASH_COMMANDS",
            "commands_list",
            null,
            "add",
            buildJsonObject {
                put("name", "review")
                put("expansion", "   ")
                put("pluginId", "")
            }
        )
        assertFalse(blankExpansion.ok)

        // Valid add, edit, delete, restore defaults
        val addOk = handler.handleAction(
            "SLASH_COMMANDS",
            "commands_list",
            null,
            "add",
            buildJsonObject {
                put("name", "/review")
                put("description", "Review code")
                put("expansion", "Review \$ARGUMENTS")
                put("pluginId", "ext_enabled")
                put("skill", "diff")
            }
        )
        assertTrue(addOk.ok)
        assertTrue(adapter.slashCommands.any { it.name == "review" && it.pluginId == "ext_enabled" })

        val editOk = handler.handleAction(
            "SLASH_COMMANDS",
            "commands_list",
            "review",
            "edit",
            buildJsonObject {
                put("name", "review_pr")
                put("description", "Review PR")
                put("expansion", "Review PR \$ARGUMENTS")
            }
        )
        assertTrue(editOk.ok)
        assertTrue(adapter.slashCommands.any { it.name == "review_pr" })
        assertFalse(adapter.slashCommands.any { it.name == "review" })

        assertTrue(handler.handleAction("SLASH_COMMANDS", "commands_list", "review_pr", "delete", null).ok)
        assertFalse(adapter.slashCommands.any { it.name == "review_pr" })

        assertTrue(handler.handleAction("SLASH_COMMANDS", "restore_defaults", null, null, null).ok)
        assertEquals(CustomSlashCommands.DEFAULTS.size, adapter.slashCommands.size)
    }

    @Test
    fun projectCheckpointsBridgeOfflineAndFullFlowWithSubpage() = runTest {
        val (handler, adapter) = createHandler()

        // 1. Bridge offline
        adapter.checkpointBridgeError = "Bridge unreachable"
        val offlinePage = handler.buildPage("PROJECT_CHECKPOINTS")!!
        assertValidSchema(offlinePage)
        assertEquals("error", findItem(offlinePage, "cp_error")!!["tone"]!!.jsonPrimitive.content)
        assertEquals(true, findItem(offlinePage, "cp_mode")!!["disabled"]!!.jsonPrimitive.boolean)
        assertNotNull(findItem(offlinePage, "refresh_checkpoints"))

        // 2. Bridge online
        adapter.checkpointBridgeError = null
        val repoPath = "/storage/emulated/0/MyRepo"
        adapter.checkpointProjects += CheckpointProjectInfo(
            path = repoPath,
            exists = true,
            isGit = true,
            mode = CheckpointSettings.MODE_SELECTED,
            decision = "on",
            tracked = true,
            count = 2,
            sizeBytes = 2048,
            hasData = true
        )
        adapter.checkpointHistoryByProject[repoPath] = mutableListOf(
            CheckpointSummary(id = "cp1", time = 1_700_000_000_000L, agent = "codex", title = "Before refactor"),
            CheckpointSummary(id = "cp2", time = 1_700_000_100_000L, kind = "pre-restore", title = "Undo point")
        )

        val onlinePage = handler.buildPage("PROJECT_CHECKPOINTS")!!
        assertValidSchema(onlinePage)
        assertEquals("selected", findItem(onlinePage, "cp_mode")!!["value"]!!.jsonPrimitive.content)
        assertEquals("30", findItem(onlinePage, "cp_retention_days")!!["value"]!!.jsonPrimitive.content)
        assertEquals("100", findItem(onlinePage, "cp_max_per_chat")!!["value"]!!.jsonPrimitive.content)
        assertEquals("500", findItem(onlinePage, "cp_max_project_mb")!!["value"]!!.jsonPrimitive.content)
        assertEquals("20", findItem(onlinePage, "cp_max_file_mb")!!["value"]!!.jsonPrimitive.content)

        val projRows = findItem(onlinePage, "cp_projects_list")!!["rows"]!!.jsonArray
        assertEquals(1, projRows.size)
        assertEquals(true, projRows[0].jsonObject["toggle"]!!.jsonPrimitive.boolean)

        // Update mode & retention
        assertTrue(handler.handleChange("PROJECT_CHECKPOINTS", "cp_mode", null, JsonPrimitive("all")).ok)
        assertEquals("all", adapter.checkpointSettings!!.mode)
        assertTrue(handler.handleChange("PROJECT_CHECKPOINTS", "cp_retention_days", null, JsonPrimitive("90")).ok)
        assertEquals(90, adapter.checkpointSettings!!.retentionDays)
        assertTrue(handler.handleChange("PROJECT_CHECKPOINTS", "cp_max_per_chat", null, JsonPrimitive("200")).ok)
        assertEquals(200, adapter.checkpointSettings!!.maxPerChat)
        assertTrue(handler.handleChange("PROJECT_CHECKPOINTS", "cp_max_project_mb", null, JsonPrimitive("1024")).ok)
        assertEquals(1024, adapter.checkpointSettings!!.maxProjectMb)
        assertTrue(handler.handleChange("PROJECT_CHECKPOINTS", "cp_max_file_mb", null, JsonPrimitive("50")).ok)
        assertEquals(50, adapter.checkpointSettings!!.maxFileMb)

        // Toggle project decision
        assertTrue(handler.handleChange("PROJECT_CHECKPOINTS", "cp_projects_list", repoPath, JsonPrimitive(false)).ok)
        assertEquals("off", adapter.checkpointProjects.first().decision)

        // Inline history open + restore + close
        assertTrue(handler.handleAction("PROJECT_CHECKPOINTS", "cp_projects_list", repoPath, "history", null).ok)
        val withHistory = handler.buildPage("PROJECT_CHECKPOINTS")!!
        assertValidSchema(withHistory)
        val histRows = findItem(withHistory, "cp_history_list")!!["rows"]!!.jsonArray
        assertEquals(2, histRows.size)

        val restoreInline = handler.handleAction("PROJECT_CHECKPOINTS", "cp_history_list", "cp1", "restore", null)
        assertTrue(restoreInline.ok)
        assertEquals(listOf(repoPath to "cp1"), adapter.restoredCheckpoints)

        assertTrue(handler.handleAction("PROJECT_CHECKPOINTS", "close_checkpoint_history", null, null, null).ok)
        val closedHistory = handler.buildPage("PROJECT_CHECKPOINTS")!!
        assertNull(findItem(closedHistory, "cp_history_list"))

        // Parameterized subpage PROJECT_CHECKPOINTS:<encodedPath>
        val subpageId = Phase2ContextPageHandler.encodeCheckpointSubpage(repoPath)
        val subpage = handler.buildPage(subpageId)!!
        assertValidSchema(subpage)
        assertEquals(2, findItem(subpage, "cp_history_list")!!["rows"]!!.jsonArray.size)
        assertTrue(handler.handleAction(subpageId, "cp_history_list", "cp2", "delete", null).ok)
        assertEquals(1, adapter.checkpointHistoryByProject[repoPath]!!.size)

        // clean_old and delete_all with forget
        assertTrue(
            handler.handleAction(
                "PROJECT_CHECKPOINTS",
                "cp_projects_list",
                repoPath,
                "clean_old",
                buildJsonObject { put("days", "7") }
            ).ok
        )
        assertEquals(7, adapter.lastDeleteCalls.last().olderThanDays)

        assertTrue(
            handler.handleAction(
                "PROJECT_CHECKPOINTS",
                "cp_projects_list",
                repoPath,
                "delete_all",
                buildJsonObject { put("forget", "true") }
            ).ok
        )
        val delAllCall = adapter.lastDeleteCalls.last()
        assertTrue(delAllCall.all)
        assertTrue(delAllCall.forget)
        assertTrue(adapter.checkpointHistoryByProject[repoPath]!!.isEmpty())
    }
}
