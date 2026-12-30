package ai.antigem.ui.chat

import ai.antigem.data.agent.claude.BridgeFrame
import ai.antigem.data.agent.claude.ClaudeJson
import ai.antigem.data.agent.claude.sideSession
import ai.antigem.data.agent.opencode.OpenCodeStatus
import ai.antigem.data.agent.codex.CodexStatus
import androidx.compose.runtime.mutableStateOf

import ai.antigem.data.agent.side.SideAnswer
import ai.antigem.data.agent.side.SideTarget
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.Conversation
import ai.antigem.i18n.L
import ai.antigem.theme.GeminiTheme
import ai.antigem.ui.components.FileLinkHandler
import ai.antigem.ui.components.LocalFileLinkHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Exercise the real bottom sheet and IME without using an account or the user's conversations. */
class SideQuestionSheetTest {
    @get:Rule val compose = createComposeRule()

    @Test fun codexHintNamesTheTemporaryConversationAndPermissions() {
        val chat = Conversation(id = "thread", agent = AgentKind.CODEX)
        val installed = CodexStatus(installed = true, version = "0.179.0")
        compose.setContent {
            GeminiTheme(darkTheme = false) {
                val hint = checkNotNull(sideQuestionHint(supportsSideQuestions(chat, null, null, null, installed), true, chat.agent))
                SlashCommandOverlay(items = slashMatches(listOf(hint), "btw"), query = "btw",
                    runsOnTap = { false }, onPick = {}, onDismiss = {})
            }
        }
        compose.onNodeWithText("/btw").assertIsDisplayed()
        compose.onNodeWithText(L.chat.btw.codexHint).assertIsDisplayed()
    }

    @Test fun claudeHintFollowsNativeCapabilityAndDisappearsOnDisconnect() {
        val chat = Conversation(id = "session", agent = AgentKind.CLAUDE)
        val frame = ClaudeJson.decodeFromString<BridgeFrame>(
            """{"type":"bridge_state","event":"capabilities","state":{"live":true,"side_questions":true,"process_id":"proc"}}"""
        )
        val state = mutableStateOf(frame.state!!.copy(side_questions = false))
        compose.setContent {
            GeminiTheme(darkTheme = false) {
                val enabled = supportsSideQuestions(chat, state.value.sideSession(chat.id), null, null)
                val hint = sideQuestionHint(enabled, true)
                if (hint != null) SlashCommandOverlay(
                    items = slashMatches(listOf(hint), "btw"), query = "btw", runsOnTap = { false },
                    onPick = {}, onDismiss = {}
                )
            }
        }
        compose.onNodeWithText("/btw").assertDoesNotExist()
        compose.runOnIdle { state.value = frame.state!! }
        compose.onNodeWithText("/btw").assertIsDisplayed()
        compose.onNodeWithText(L.chat.btw.description).assertIsDisplayed()
        compose.runOnIdle { state.value = state.value.copy(live = false) }
        compose.onNodeWithText("/btw").assertDoesNotExist()
    }

    @Test fun openCodeHintUpdatesAfterTheFirstMessage() {
        val chat = Conversation(id = "draft", agent = AgentKind.OPENCODE)
        val installed = OpenCodeStatus(installed = true, version = "v2.5.1")
        val started = mutableStateOf(false)
        compose.setContent {
            GeminiTheme(darkTheme = false) {
                val hint = checkNotNull(sideQuestionHint(supportsSideQuestions(chat, null, installed, null), started.value))
                SlashCommandOverlay(items = slashMatches(listOf(hint), "btw"), query = "btw",
                    runsOnTap = { false }, onPick = {}, onDismiss = {})
            }
        }
        compose.onNodeWithText("/btw").assertIsDisplayed()
        compose.onNodeWithText(L.chat.btw.firstMessage).assertIsDisplayed()
        compose.runOnIdle { started.value = true }
        compose.onNodeWithText(L.chat.btw.description).assertIsDisplayed()
    }

    @Test fun sideAnswerFormatsTextAndRoutesLinksWithoutPreviewOrRun() {
        val chat = Conversation(id = "fixture", agent = AgentKind.OPENCODE)
        val target = SideTarget(chat.agent, chat.id, "", "fixture", AuthPreferences.currentBridgeHttpUrl,
            AuthPreferences.currentHubUrl, AuthPreferences.pcOverride?.pcId)
        val answer = """
            ## **Example**
            [Docs](https://example.com/docs)
            [File.kt](src/File.kt)
            ```html_app
            <html>example</html>
            ```
            ```bash
            echo example
            ```
        """.trimIndent()
        val taps = mutableListOf<String>()
        val files = FileLinkHandler(onOpenFile = { taps.add(it) })
        val links = object : UriHandler {
            override fun openUri(uri: String) { taps.add(uri) }
        }
        lateinit var controller: SideQuestionController
        compose.setContent {
            val scope = rememberCoroutineScope()
            controller = androidx.compose.runtime.remember {
                SideQuestionController(scope, { target }) { _, _, _, _ -> SideAnswer(answer) }
            }
            GeminiTheme(darkTheme = false) {
                CompositionLocalProvider(LocalUriHandler provides links, LocalFileLinkHandler provides files) {
                    SideQuestionSheet(controller, chat, true)
                }
            }
        }
        compose.runOnIdle { controller.open(target, "Show me") }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Example").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("<html>example</html>").assertExists()
        compose.onNodeWithText("echo example").assertExists()
        compose.onAllNodesWithContentDescription(L.components.codeBlock.copyCode).assertCountEquals(2)
        compose.onNodeWithContentDescription(L.components.codeBlock.showPreview).assertDoesNotExist()
        compose.onNodeWithContentDescription(L.components.codeBlock.runInTerminal).assertDoesNotExist()
        compose.runOnIdle {
            assertTrue(taps.isEmpty())
            assertEquals(answer, controller.state.value.history.single().answer.text)
        }
        compose.onNodeWithText("Docs").performScrollTo().performTouchInput { click() }
        compose.onNodeWithText("File.kt", substring = true).performScrollTo().performTouchInput { click() }
        compose.runOnIdle { assertEquals(listOf("https://example.com/docs", "src/File.kt"), taps) }
    }

    @Test fun askHideReopenStopClear() {
        val chat = Conversation(id = "fixture", agent = AgentKind.OPENCODE)
        val target = SideTarget(chat.agent, chat.id, "", "fixture", AuthPreferences.currentBridgeHttpUrl,
            AuthPreferences.currentHubUrl, AuthPreferences.pcOverride?.pcId)
        lateinit var controller: SideQuestionController
        compose.setContent {
            val scope = rememberCoroutineScope()
            controller = androidx.compose.runtime.remember {
                SideQuestionController(scope, { target }) { _, text, _, _ ->
                    if (text == "wait") awaitCancellation()
                    SideAnswer("Side answer")
                }
            }
            GeminiTheme(darkTheme = false) { SideQuestionSheet(controller, chat, true) }
        }
        compose.runOnIdle { controller.open(target, "") }
        compose.onNode(hasSetTextAction()).performTextInput("Ask")
        compose.onNodeWithContentDescription(L.common.send).performClick()
        compose.onNodeWithText("Side answer").assertIsDisplayed()
        compose.onNodeWithContentDescription(L.chat.btw.close).performClick()
        compose.onNodeWithText("Side answer").assertDoesNotExist()
        compose.runOnIdle { controller.open(target, "") }
        compose.onNodeWithText("Side answer").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextInput("wait")
        compose.onNodeWithContentDescription(L.common.send).performClick()
        compose.onNodeWithContentDescription(L.chat.btw.sideStop).performClick()
        compose.onNodeWithText(L.chat.btw.stopped).assertIsDisplayed()
        compose.onNode(hasSetTextAction()).assertTextContains("wait")
        compose.onNodeWithContentDescription(L.chat.btw.clear).performClick()
        compose.runOnIdle { assertEquals(SideState(), controller.state.value) }
    }
}
