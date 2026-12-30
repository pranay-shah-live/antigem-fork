package ai.antigem.ui.components

import ai.antigem.data.agent.opencode.OpenCodeJson
import ai.antigem.data.agent.opencode.exportOpenCodePages
import ai.antigem.data.memory.readChatPage
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.Conversation
import ai.antigem.i18n.L
import ai.antigem.ui.drawer.ChatHistoryDrawer
import ai.antigem.ui.drawer.ClaudeDrawerActions
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import java.lang.ref.Reference
import java.util.UUID
import kotlinx.serialization.json.JsonObject
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Drive the real sidebar actions and Downloads writer with synthetic, full-size OpenCode records.
 * Only files with this run's random name are ever opened or removed. */
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.Q)
class ConversationExportDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun markdown() = export(html = false)
    @Test fun standaloneHtml() = export(html = true)

    private fun export(html: Boolean) {
        val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val title = "AgExport" + UUID.randomUUID().toString().replace("-", "").take(16)
        val chat = Conversation(title = title, agent = AgentKind.OPENCODE)
        val extension = if (html) "html" else "md"
        val snackbar = SnackbarHostState()
        val args = InstrumentationRegistry.getArguments()
        val pages = args.getString("exportPages")?.toInt() ?: 48
        require(pages in 1..2048)
        val row = "x".repeat(1024)
        val body = (row + "\\n").repeat(512)
        val runtime = Runtime.getRuntime()
        fun used() = (runtime.totalMemory() - runtime.freeMemory()) / 1_048_576
        // Optional pressure run. Reserve space only in the target process's managed heap.
        val heldMiB = args.getString("exportHeldMiB")?.toInt() ?: 0
        require(heldMiB in 0..400 && heldMiB % 4 == 0)
        if (heldMiB > 0) require(runtime.maxMemory() / 1_048_576 - heldMiB - used() >= 80)
        val held = Array(heldMiB / 4) { ByteArray(4 * 1_048_576) }
        var sampledMax = 0L
        var baseline = 0L

        fun files() = buildList<Pair<Uri, String>> {
            val id = MediaStore.MediaColumns._ID
            val name = MediaStore.MediaColumns.DISPLAY_NAME
            resolver.query(collection, arrayOf(id, name), "$name LIKE ?", arrayOf("$title%"), null)!!.use {
                while (it.moveToNext()) add(ContentUris.withAppendedId(collection, it.getLong(0)) to it.getString(1))
            }
        }

        val actions = ClaudeDrawerActions(
            loadMessages = { error("Export used the unpaged share reader") },
            exportPages = { selected, emit ->
                check(selected.id == chat.id)
                var n = pages
                baseline = used()
                exportOpenCodePages(selected.id, { messages ->
                    sampledMax = maxOf(sampledMax, used())
                    emit(messages)
                    sampledMax = maxOf(sampledMax, used())
                }) { path, max ->
                    check(path.endsWith(if (n == pages) "order=desc" else "cursor=$n"))
                    val json = """{"data":[
                      {"id":"a$n","time":{"created":2},"type":"assistant","content":[
                        {"type":"tool","name":"shell","id":"t$n","state":{"status":"completed",
                         "input":{"command":"echo $n"},"content":[{"type":"text","text":"start$n\n${body}end$n<&>🔧"}]}}]},
                      {"id":"u$n","time":{"created":1},"type":"user","text":"prompt$n"}
                    ],"cursor":{"next":"${if (n == 1) "" else n - 1}"}}"""
                    n--
                    var bytes = 0
                    val page = json.toResponseBody().use { response ->
                        response.readChatPage<JsonObject>(OpenCodeJson, max) { bytes = it.toInt() }
                    }
                    Result.success(page to bytes)
                }
                check(n == 0)
            },
            rename = { _, _ -> }, restart = { _, _ -> }
        )
        try {
            compose.setContent {
                MaterialTheme {
                    CompositionLocalProvider(LocalSnackbarHostState provides snackbar) {
                        ChatWindow(true, false, "history", chat.agent) {
                            ChatHistoryDrawer(
                                conversations = listOf(chat), currentConversationId = null,
                                agyEnabled = false, claudeActions = actions,
                                onSelectConversation = {}, onNewChat = {}, onDeleteConversation = {}, onOpenSettings = {}
                            )
                        }
                    }
                }
            }
            compose.waitUntil(10_000) { compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(title).assertIsDisplayed().performTouchInput { longClick() }
            val label = if (html) L.drawer.chatHistoryDrawer.exportStandaloneHtml else L.drawer.chatHistoryDrawer.exportMarkdownMd
            val action = compose.onNodeWithText(label)
            if (!action.isDisplayed()) action.performScrollTo()
            action.assertIsDisplayed().performTouchInput { click() }
            compose.waitUntil(240_000) { snackbar.currentSnackbarData != null }
            compose.runOnIdle { snackbar.currentSnackbarData!!.dismiss() }

            val (uri, name) = files().single()
            assertTrue(name, name.endsWith(".$extension"))
            val size = resolver.openFileDescriptor(uri, "r")!!.use { it.statSize }
            assertTrue("Only $size bytes written", size > pages * 512L * 1024)
            var results = 0
            var lines = 0
            var last = ""
            resolver.openInputStream(uri)!!.bufferedReader().useLines { content ->
                for (line in content) {
                    if (line == row) lines++
                    if (line.startsWith("end")) {
                        results++
                        assertEquals("end$results" + if (html) "&lt;&amp;&gt;🔧</pre>" else "<&>🔧", line)
                        assertEquals(512, lines)
                        lines = 0
                    }
                    if (line.isNotBlank()) last = line
                }
            }
            assertEquals(pages, results)
            assertEquals(if (html) "</html>" else "---", last)
            Log.i("ExportDeviceTest", "$extension pages=$results bytes=$size heapBeforeMiB=$baseline " +
                "sampledMaxMiB=$sampledMax heapLimitMiB=${runtime.maxMemory() / 1_048_576}")
        } finally {
            Reference.reachabilityFence(held)
            files().forEach { (uri, _) -> resolver.delete(uri, null, null) }
        }
        assertTrue(files().isEmpty())
    }
}
