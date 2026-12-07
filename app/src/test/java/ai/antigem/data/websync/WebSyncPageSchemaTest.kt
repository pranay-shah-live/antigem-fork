package ai.antigem.data.websync

import android.app.Application
import ai.antigem.data.websync.sync.SettingOptionData
import ai.antigem.data.websync.sync.SettingsPageHandler
import ai.antigem.data.websync.sync.WebSyncActionResult
import ai.antigem.data.websync.sync.WebSyncPageSchema
import ai.antigem.data.websync.sync.WebSyncSettingsPageBuilder
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebSyncPageSchemaTest {

    private fun testBuilder(handlers: List<SettingsPageHandler> = emptyList()): WebSyncSettingsPageBuilder =
        WebSyncSettingsPageBuilder(
            application = object : Application() {},
            viewModelProvider = null,
            handlers = handlers
        )

    @Test
    fun allSettingItemBuildersProduceValidKindsAndNeverAction() {
        val opts = listOf(
            SettingOptionData("a", "Alpha", "First option"),
            SettingOptionData("b", "Beta")
        )
        val form = listOf(
            WebSyncPageSchema.formField(
                id = "transport",
                label = "Transport",
                kind = "select",
                value = "remote",
                options = listOf(SettingOptionData("remote", "Remote"), SettingOptionData("local", "Local")),
                required = true
            ),
            WebSyncPageSchema.formField(
                id = "url",
                label = "URL",
                kind = "text",
                placeholder = "https://example.com/mcp",
                required = true,
                showWhenField = "transport",
                showWhenValues = listOf("remote")
            )
        )

        val items = listOf(
            WebSyncPageSchema.toggleItem("t1", "Toggle", value = true, description = "desc"),
            WebSyncPageSchema.checklistItem("c1", "Checklist", values = listOf("a"), options = opts),
            WebSyncPageSchema.selectItem("s1", "Select", value = "a", options = opts),
            WebSyncPageSchema.textItem("x1", "Text", value = "hello", multiline = true, rows = 4, code = true, disabled = true),
            WebSyncPageSchema.infoItem("i1", "Info", value = "ok", tone = "ok"),
            WebSyncPageSchema.buttonItem("b1", "Button", description = "Run", style = "primary", confirm = "Sure?", form = form),
            WebSyncPageSchema.listItem(
                id = "l1",
                label = "List",
                rows = listOf(
                    WebSyncPageSchema.listRow(
                        id = "r1",
                        title = "Row 1",
                        subtitle = "sub",
                        status = "Connected",
                        statusTone = "ok",
                        toggle = true,
                        actions = listOf(WebSyncPageSchema.rowAction("delete", "Delete", danger = true, confirm = "Delete?"))
                    )
                ),
                addLabel = "Add",
                addForm = form,
                display = "rows"
            ),
            WebSyncPageSchema.pageItem("ABOUT", "About", description = "Version", icon = "info", badge = "1.0"),
            WebSyncPageSchema.cliItem(
                id = "cli1",
                label = "CLI",
                state = "installed",
                version = "1.2.3",
                path = "/usr/bin/cli",
                job = WebSyncPageSchema.cliJob("update", running = false, ok = true, exitCode = 0, log = "done"),
                actions = listOf(WebSyncPageSchema.cliAction("update_cli", "Update", style = "primary")),
                refreshId = "refresh_cli",
                note = "Managed by AntiGem"
            ),
            WebSyncPageSchema.quotaItem(
                id = "q1",
                label = "Usage",
                groups = listOf(
                    WebSyncPageSchema.quotaGroup(
                        name = "5h",
                        windows = listOf(WebSyncPageSchema.quotaWindow("5h", remaining = 0.75, resetText = "in 2h", text = "75%"))
                    )
                )
            ),
            WebSyncPageSchema.modelGroupsItem(
                id = "mg1",
                label = "Models",
                accent = "opencode",
                groups = listOf(
                    WebSyncPageSchema.modelGroup(
                        id = "openai",
                        name = "OpenAI",
                        on = true,
                        models = listOf(WebSyncPageSchema.modelGroupModel("gpt-5", "GPT-5", on = true, detail = "default"))
                    )
                )
            ),
            WebSyncPageSchema.presetsItem(
                id = "p1",
                label = "Presets",
                tiles = listOf(
                    WebSyncPageSchema.presetTile(
                        id = "browser",
                        name = "Browser",
                        subtitle = "Automate web",
                        icon = "language",
                        accent = "primary",
                        added = true,
                        form = form
                    )
                )
            )
        )

        val emittedKinds = items.map { it["kind"]!!.jsonPrimitive.content }.toSet()
        assertEquals(WebSyncPageSchema.VALID_SETTING_ITEM_KINDS, emittedKinds)
        items.forEach { item ->
            val kind = item["kind"]!!.jsonPrimitive.content
            assertNotEquals("action", kind)
            assertTrue("Unexpected kind: $kind", kind in WebSyncPageSchema.VALID_SETTING_ITEM_KINDS)
        }

        // Verify button shape and formField showWhen
        val button = items[5]
        assertEquals("button", button["kind"]!!.jsonPrimitive.content)
        assertEquals("primary", button["style"]!!.jsonPrimitive.content)
        val buttonForm = button["form"]!!.jsonArray
        assertEquals("remote", buttonForm[1].jsonObject["showWhen"]!!.jsonObject["values"]!!.jsonArray[0].jsonPrimitive.content)

        // Verify quota & modelGroups nested fields
        val quota = items[9]
        assertEquals(0.75, quota["groups"]!!.jsonArray[0].jsonObject["windows"]!!.jsonArray[0].jsonObject["remaining"]!!.jsonPrimitive.double, 0.0001)
        val mg = items[10]
        assertTrue(mg["groups"]!!.jsonArray[0].jsonObject["models"]!!.jsonArray[0].jsonObject["on"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun pageAndSectionBuildersMatchProtocolShape() {
        val sec = WebSyncPageSchema.section(
            id = "sec_1",
            title = "Agent Section",
            description = "Helper text",
            agent = "OPENCODE",
            items = listOf(WebSyncPageSchema.infoItem("k", "Label", "Value"))
        )
        val page = WebSyncPageSchema.page(
            id = "OPENCODE",
            title = "OpenCode",
            sections = listOf(sec),
            loading = false,
            error = "Temp warning"
        )

        assertEquals("OPENCODE", page["id"]!!.jsonPrimitive.content)
        assertEquals("OpenCode", page["title"]!!.jsonPrimitive.content)
        assertEquals("Temp warning", page["error"]!!.jsonPrimitive.content)
        assertNull(page["loading"])
        val parsedSec = page["sections"]!!.jsonArray[0].jsonObject
        assertEquals("OPENCODE", parsedSec["agent"]!!.jsonPrimitive.content)
        assertEquals("Helper text", parsedSec["description"]!!.jsonPrimitive.content)
        assertEquals(1, parsedSec["items"]!!.jsonArray.size)
    }

    @Test
    fun resolvePageIdMapsAllSpecAliasesAndPreservesParameterizedSuffixes() {
        val expected = mapOf(
            "agents" to "AGENTS",
            "AGENTS" to "AGENTS",
            "agy" to "ANTIGRAVITY",
            "antigravity" to "ANTIGRAVITY",
            "agy.cli" to "AGY_CLI",
            "agy.cloud" to "AGY_CLOUD",
            "agy.voice" to "AGY_VOICE",
            "agy.mcp" to "MCP",
            "agy.skills" to "SKILLS_PLUGINS",
            "opencode" to "OPENCODE",
            "opencode.cli" to "OPENCODE_PAGE:SERVER",
            "opencode.defaults" to "OPENCODE_PAGE:DEFAULTS",
            "opencode.providers" to "OPENCODE_PAGE:PROVIDERS",
            "opencode.mcp" to "OPENCODE_PAGE:MCP",
            "opencode.skills" to "OPENCODE_PAGE:SKILLS",
            "codex" to "CODEX",
            "codex.cli" to "CODEX_PAGE:ACCOUNT",
            "codex.usage" to "CODEX_PAGE:USAGE",
            "codex.providers" to "CODEX_PAGE:PROVIDERS",
            "codex.permissions" to "CODEX_PAGE:PERMISSIONS",
            "codex.mcp" to "CODEX_PAGE:MCP",
            "codex.plugins" to "CODEX_PAGE:PLUGINS",
            "codex.skills" to "CODEX_PAGE:SKILLS",
            "jarvis" to "JARVIS",
            "jarvis.setup" to "JARVIS_SETUP",
            "jarvis.voice" to "JARVIS_VOICE",
            "claude" to "CLAUDE",
            "claude.cli" to "CLAUDE_PAGE:CLI",
            "claude.mcp" to "CLAUDE_PAGE:MCP",
            "  opencode_page:mcp  " to "OPENCODE_PAGE:MCP",
            "project_checkpoints:/storage/emulated/0/MyRepo" to "PROJECT_CHECKPOINTS:/storage/emulated/0/MyRepo",
            "pet_edit:gemmy_1" to "PET_EDIT:gemmy_1"
        )

        expected.forEach { (raw, canonical) ->
            assertEquals("Failed alias for '$raw'", canonical, WebSyncSettingsPageBuilder.resolvePageId(raw))
        }
    }

    @Test
    fun androidOnlyReturnsWarningFallbackResult() {
        val result = WebSyncPageSchema.androidOnly("Notification Settings", "Open Android system notification settings on your phone.")
        assertFalse(result.ok)
        assertTrue(result.androidOnlyFallback)
        assertEquals("warning", result.level)
        assertFalse(result.refreshPage)
        assertNotNull(result.message)
        assertTrue(result.message!!.contains("Notification Settings"))
        assertTrue(result.message!!.contains("Android app"))
    }

    @Test
    fun claudeFallbackPagesAndActionsReturnInformativeAndroidOnlyResponses() = runTest {
        val builder = testBuilder()

        for (raw in listOf("claude", "claude.cli", "claude.mcp")) {
            val page = builder.buildPageJson(raw)
            assertNotNull("Expected fallback page for $raw", page)
            val sections = page!!["sections"]!!.jsonArray
            assertTrue(sections.isNotEmpty())
            val allItems = sections.flatMap { it.jsonObject["items"]!!.jsonArray.map { el -> el.jsonObject } }
            assertTrue(allItems.any { it["kind"]!!.jsonPrimitive.content == "info" })
            assertTrue(allItems.any { it["kind"]!!.jsonPrimitive.content == "page" && it["id"]!!.jsonPrimitive.content == "AGENTS" })
            assertTrue(allItems.none { it["kind"]!!.jsonPrimitive.content == "action" })
        }

        val actionRes = builder.handleActionJson("claude.cli", "install", null, null, null)
        assertFalse(actionRes.ok)
        assertTrue(actionRes.androidOnlyFallback)
        assertEquals("warning", actionRes.level)

        val changeRes = builder.handleChangeJson("claude", "some_toggle", null, JsonPrimitive(true))
        assertFalse(changeRes.ok)
        assertTrue(changeRes.androidOnlyFallback)
    }

    @Test
    fun injectedSettingsPageHandlerHandlesExactAndParameterizedPages() = runTest {
        var lastChangedValue: JsonElement? = null
        val fakeHandler = object : SettingsPageHandler {
            override val supportedPages: Set<String> = setOf("OPENCODE_PAGE:*", "CUSTOM_PAGE")

            override suspend fun buildPage(pageId: String): JsonObject =
                WebSyncPageSchema.page(
                    id = pageId,
                    title = "Handled $pageId",
                    sections = listOf(
                        WebSyncPageSchema.section(
                            id = "s",
                            title = "Main",
                            items = listOf(WebSyncPageSchema.toggleItem("enabled", "Enabled", true))
                        )
                    )
                )

            override suspend fun handleAction(
                pageId: String,
                itemId: String,
                rowId: String?,
                actionId: String?,
                values: JsonObject?
            ): WebSyncActionResult = WebSyncActionResult(ok = true, message = "Ran $itemId on $pageId")

            override suspend fun handleChange(
                pageId: String,
                itemId: String,
                rowId: String?,
                value: JsonElement?
            ): WebSyncActionResult {
                lastChangedValue = value
                return WebSyncActionResult(ok = true, message = "Updated $itemId")
            }
        }

        val builder = testBuilder(handlers = listOf(fakeHandler))

        val mcpPage = builder.buildPageJson("opencode.mcp")
        assertNotNull(mcpPage)
        assertEquals("OPENCODE_PAGE:MCP", mcpPage!!["id"]!!.jsonPrimitive.content)
        assertEquals("Handled OPENCODE_PAGE:MCP", mcpPage["title"]!!.jsonPrimitive.content)

        val actRes = builder.handleActionJson("opencode.providers", "connect", "openai", "oauth", null)
        assertTrue(actRes.ok)
        assertEquals("Ran connect on OPENCODE_PAGE:PROVIDERS", actRes.message)

        val chgRes = builder.handleChangeJson("custom_page", "enabled", null, JsonPrimitive(false))
        assertTrue(chgRes.ok)
        assertEquals(false, lastChangedValue?.jsonPrimitive?.boolean)
    }
}
