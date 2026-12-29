package ai.antigem.ui.chat

import ai.antigem.data.agent.claude.BridgeFrame
import ai.antigem.data.agent.claude.ClaudeJson
import ai.antigem.data.agent.claude.BridgeSessionState
import ai.antigem.data.agent.claude.sideSession
import ai.antigem.data.agent.opencode.OpenCodeStatus
import ai.antigem.data.agent.codex.CodexStatus
import ai.antigem.data.agent.codex.CodexPolicy
import ai.antigem.domain.model.Conversation
import ai.antigem.data.agent.side.*
import ai.antigem.data.remote.services.AgySideQuestion
import ai.antigem.data.remote.services.SideTrajectory
import ai.antigem.domain.model.AgentKind
import exa.language_server_pb.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SideQuestionTest {
    private val target = SideTarget(AgentKind.OPENCODE, "ses_abc", "project", "model",
        "https://host/bridge/", "https://host/hub", null)
    private val history = listOf(SideExchange("earlier question", SideAnswer("earlier answer")))

    @Test fun exactCommandOnly() {
        assertEquals("", sideQuestionText("/btw"))
        assertEquals("why\nnow?", sideQuestionText("  /BTW\t why\nnow? "))
        for (text in listOf("", " ", "/side", "explain /btw now", "/btwmore", "/btw:other", "/btw/a")) {
            assertNull(text, sideQuestionText(text))
        }
    }

    @Test fun versionGatesKeepUnknownHostsOut() {
        assertTrue(sideVersion("opencode v2.5.1", "2.0.0"))
        assertTrue(sideVersion("1.5.29", "1.5.20"))
        assertFalse(sideVersion("1.5.9", "1.5.20"))
        assertFalse(sideVersion(null, "2.0.0"))
        assertFalse(sideVersion("nightly", "2.0.0"))
    }

    @Test fun hintRequiresTheRightProcessAndSupportedAgent() {
        val chat = Conversation(id = "chat", agent = AgentKind.CLAUDE)
        val live = BridgeSessionState(live = true, side_questions = true, process_id = "proc")
        assertTrue(supportsSideQuestions(chat, live.sideSession(chat.id), null, null))
        assertFalse(supportsSideQuestions(chat, live.sideSession("other"), null, null))
        assertNull(live.copy(live = false).sideSession(chat.id))
        assertNull(live.copy(side_questions = false).sideSession(chat.id))
        assertNull(live.copy(process_id = "").sideSession(chat.id))
        val oc = OpenCodeStatus(installed = true, version = "v2.5.1")
        assertTrue(supportsSideQuestions(chat.copy(agent = AgentKind.OPENCODE), null, oc, null))
        assertFalse(supportsSideQuestions(chat.copy(agent = AgentKind.OPENCODE), null, oc.copy(version = "1.0.0"), null))
        val codex = CodexStatus(installed = true, version = "0.179.0")
        assertTrue(supportsSideQuestions(chat.copy(agent = AgentKind.CODEX), null, null, null, codex))
        assertFalse(supportsSideQuestions(chat.copy(agent = AgentKind.CODEX), null, null, null, codex.copy(version = "0.100.0")))
        for (agent in listOf(AgentKind.DSH, AgentKind.LOCAL)) {
            assertFalse(supportsSideQuestions(chat.copy(agent = agent), live.sideSession(chat.id), oc, null))
        }
    }

    @Test fun openCodeUsesOnlyGenerateAndNoSideHistory() {
        val req = SideQuestions.request(target, "why?", history)
        assertEquals("POST", req.method)
        assertEquals("https://host/bridge/api/opencode/x/session/ses_abc/generate", req.url.toString())
        val body = Json.parseToJsonElement(Buffer().apply { req.body!!.writeTo(this) }.readUtf8()).jsonObject
        assertEquals(setOf("prompt"), body.keys)
        assertTrue(body.getValue("prompt").jsonPrimitive.content.endsWith("why?"))
        assertFalse(body.toString().contains("earlier"))
    }

    @Test fun claudeUsesPrivateRouteBoundToProcess() {
        val frame = ClaudeJson.decodeFromString<BridgeFrame>(
            """{"type":"bridge_state","event":"capabilities","state":{"live":true,"side_questions":true,"process_id":"proc"}}"""
        )
        assertTrue(frame.state!!.side_questions)
        assertFalse(ClaudeJson.decodeFromString<BridgeFrame>("""{"type":"bridge_state","state":{"live":true}}""").state!!.side_questions)
        val req = SideQuestions.request(target.copy(agent = AgentKind.CLAUDE, process = frame.state.process_id), "why?", history)
        assertEquals("/bridge/api/claude/sessions/ses_abc/side-question", req.url.encodedPath)
        val body = Json.parseToJsonElement(Buffer().apply { req.body!!.writeTo(this) }.readUtf8()).jsonObject
        assertEquals("proc", body["process_id"]!!.jsonPrimitive.content)
        assertEquals("earlier answer", body["history"]!!.jsonArray.single().jsonObject["response"]!!.jsonPrimitive.content)
    }

    @Test fun codexMustUseItsOwnEphemeralChildAndExistingPermissionMode() {
        val request = CodexSideProtocol.fork("main", "model-a", CodexPolicy.MODE_ASK)
        assertEquals("main", request.getValue("threadId").jsonPrimitive.content)
        assertEquals(true, request.getValue("ephemeral").jsonPrimitive.boolean)
        assertEquals(true, request.getValue("excludeTurns").jsonPrimitive.boolean)
        assertEquals("untrusted", request.getValue("approvalPolicy").jsonPrimitive.content)
        val thread = buildJsonObject { put("id", "child"); put("ephemeral", true); put("forkedFromId", "main") }
        val child = CodexSideProtocol.child("main", thread)
        assertEquals("child", child)
        assertThrows(SideUnavailable::class.java) { CodexSideProtocol.child("other", thread) }
        assertThrows(SideUnavailable::class.java) { CodexSideProtocol.child("main", JsonObject(thread - "ephemeral")) }
        assertThrows(SideUnavailable::class.java) {
            CodexSideProtocol.child("main", JsonObject(thread + ("id" to JsonPrimitive("main"))))
        }
        val boundary = CodexSideProtocol.boundary(child)
        assertEquals("child", boundary.getValue("threadId").jsonPrimitive.content)
        assertEquals(listOf("developer", "user"), boundary.getValue("items").jsonArray.map { it.jsonObject.getValue("role").jsonPrimitive.content })
        val turn = CodexSideProtocol.turn(child, "why?", "model-a", "low", CodexPolicy.MODE_READ_ONLY)
        assertEquals("child", turn.getValue("threadId").jsonPrimitive.content)
        assertEquals("readOnly", turn.getValue("sandboxPolicy").jsonObject.getValue("type").jsonPrimitive.content)
        assertEquals("why?", turn.getValue("input").jsonArray.single().jsonObject.getValue("text").jsonPrimitive.content)
    }

    @Test fun noFallbackToHttpPromptForCodexOrExcludedAgents() {
        for (agent in listOf(AgentKind.CODEX, AgentKind.DSH, AgentKind.LOCAL)) {
            assertThrows(SideUnavailable::class.java) { SideQuestions.request(target.copy(agent = agent), "why?", history) }
        }
    }

    @Test fun antigravityNativeTypeAndToolBanSurviveWireEncoding() {
        val start = AgySideQuestion.start("main", "side")
        assertEquals(CortexTrajectoryType.CORTEX_TRAJECTORY_TYPE_SIDE_QUESTION, start.trajectory_type)
        assertEquals("main", start.base_trajectory_identifier!!.cascade_id)
        val msg = AgySideQuestion.prompt("main", "side", Model.MODEL_UNSPECIFIED, "id", "why?")
        val sent = SendUserCascadeMessageRequest.ADAPTER.decode(SendUserCascadeMessageRequest.ADAPTER.encode(msg))
        assertEquals("side", sent.cascade_id)
        val config = sent.cascade_config!!.planner_config!!
        assertTrue(config.tool_config!!.force_disable_tool_calling)
        assertEquals("main", config.conversational!!.override_cascade_id_for_prompt)
        assertThrows(IllegalArgumentException::class.java) { AgySideQuestion.start("main", "main") }
    }

    @Test fun ignoreInheritedMessagesAndPartialOutput() {
        val reader = SideTrajectory("child", "id")
        fun update(index: Int, step: Step) = AgentStateUpdate(conversation_id = "child",
            main_trajectory_update = TrajectoryUpdate(steps_update = StepsUpdate(indices = listOf(index), steps = listOf(step))))
        val answer = Step(status = CortexStepStatus.CORTEX_STEP_STATUS_DONE, planner_response = CortexStepPlannerResponse(response = "answer"))
        assertFalse(reader.accept(update(3, answer)))
        assertFalse(reader.accept(update(4, Step(user_input = CortexStepUserInput(tags = listOf("client_msg:id"))))))
        assertFalse(reader.accept(update(3, answer)))
        assertFalse(reader.accept(update(5, answer.copy(status = CortexStepStatus.CORTEX_STEP_STATUS_GENERATING))))
        assertNull(reader.text)
        assertThrows(IllegalStateException::class.java) { reader.accept(update(5, answer).copy(conversation_id = "other")) }
        assertTrue(reader.accept(update(5, answer)))
        assertEquals("answer", reader.text)
    }

    @Test fun stopOnlyCancelsSideWorkAndKeepsQuestion() = runTest {
        var stopped = false
        val panel = SideQuestionController(this, { target }) { _, _, _, _ ->
            try { awaitCancellation() } finally { stopped = true }
        }
        assertTrue(panel.open(target, "first"))
        runCurrent()
        assertFalse(panel.open(target, "second"))
        panel.stop()
        advanceUntilIdle()
        assertTrue(stopped)
        assertEquals(SideFailure.STOPPED, panel.state.value.failure)
        assertEquals("first", panel.state.value.draft)
        assertTrue(panel.state.value.history.isEmpty())
    }

    @Test fun switchHostDiscardsLateAnswer() = runTest {
        var current = target
        val response = CompletableDeferred<SideAnswer>()
        val panel = SideQuestionController(this, { current }) { _, _, _, _ -> response.await() }
        panel.open(target, "why?")
        runCurrent()
        current = target.copy(pc = "other")
        response.complete(SideAnswer("private"))
        advanceUntilIdle()
        assertEquals(SideState(), panel.state.value)
        assertFalse(panel.open(target, "wrong chat"))
    }

    @Test fun bareCommandReopensWithoutCallingAgentAndClearDiscardsHistory() = runTest {
        var calls = 0
        val panel = SideQuestionController(this, { target }) { _, _, _, _ -> calls++; SideAnswer("answer") }
        panel.open(target, "why?")
        panel.hide()
        advanceUntilIdle()
        assertFalse(panel.state.value.open)
        panel.open(target, "")
        assertEquals(1, calls)
        assertEquals("answer", panel.state.value.history.single().answer.text)
        panel.reset()
        assertEquals(SideState(), panel.state.value)
    }

    @Test fun deniedRequestPreservesDraftWithoutRetry() = runTest {
        var calls = 0
        val panel = SideQuestionController(this, { target }) { _, _, _, _ -> calls++; throw SideUnavailable() }
        panel.open(target, "ask")
        advanceUntilIdle()
        assertEquals(1, calls)
        assertEquals(SideFailure.UNAVAILABLE, panel.state.value.failure)
        assertEquals("ask", panel.state.value.draft)
        assertTrue(panel.state.value.history.isEmpty())
    }
}
