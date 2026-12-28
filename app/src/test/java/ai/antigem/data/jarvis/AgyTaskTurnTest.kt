package ai.antigem.data.jarvis

import ai.antigem.data.jarvis.JarvisTasks.State
import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.MessageRole
import ai.antigem.domain.model.ToolCall
import exa.language_server_pb.*
import org.junit.Assert.*
import org.junit.Test

class AgyTaskTurnTest {
    private val watch = AgyTaskTurn("mine", 2, AgyTaskTurn.digest("continue"), cloud = true)
    private val done = CortexStepStatus.CORTEX_STEP_STATUS_DONE
    private val idle = CascadeRunStatus.CASCADE_RUN_STATUS_IDLE
    private val running = CascadeRunStatus.CASCADE_RUN_STATUS_RUNNING
    private val prompt = Step(type = CortexStepType.CORTEX_STEP_TYPE_USER_INPUT, status = done,
        user_input = CortexStepUserInput(query = "continue"))
    private val echo = prompt.copy(user_input = CortexStepUserInput(query = "continue", client_message_id = "mine"))
    private fun reply(text: String) = Step(type = CortexStepType.CORTEX_STEP_TYPE_PLANNER_RESPONSE, status = done,
        planner_response = CortexStepPlannerResponse(response = text))

    private fun frame(vararg steps: Step, start: Int = 2, status: CascadeRunStatus = idle) =
        AgentStateUpdate(status = status, main_trajectory_update = TrajectoryUpdate(steps_update =
            StepsUpdate(indices = steps.indices.map { start + it }, total_length = start + steps.size, steps = steps.toList())))

    @Test fun staleIdleSnapshotNeverFinishesEvenWithIdenticalPromptText() {
        val old = watch.observe(frame(prompt, reply("old"), start = 0))
        assertNull(old)
        for (elapsed in listOf(26_000L, 60_000L, 119_999L)) {
            assertEquals(State.STARTING, watch.state(old, elapsed, 60_000L))
        }
        assertEquals(State.STALLED, watch.state(old, 600_000L, 600_000L))
        assertTrue(State.STALLED.active)
        assertEquals(State.STARTING, watch.state(old, 3_600_000L, 0))
        val finished = watch.observe(frame(prompt, reply("old"), echo, reply("new"), start = 0))
        assertEquals(State.DONE, watch.state(finished, 0, 600_000L))
        assertEquals("new", finished?.answer)
    }

    @Test fun missingBaselineRequiresAnExplicitEcho() {
        val cold = watch.copy(baseline = -1)
        assertNull(cold.observe(frame(prompt, reply("old"))))
        val tagged = prompt.copy(user_input = CortexStepUserInput(tags = listOf("client_msg:mine")))
        assertEquals("new", cold.observe(frame(tagged, reply("new")))?.answer)
        assertEquals("new", cold.observe(frame(echo, reply("new")))?.answer)
    }

    @Test fun legacyHubNeedsOneMatchingAnonymousPromptBeyondTheBaseline() {
        assertEquals("correct", watch.observe(frame(prompt, reply("correct")))?.answer)
        assertNull(watch.observe(frame(prompt, prompt, reply("ambiguous"))))
        val other = prompt.copy(user_input = CortexStepUserInput(query = "continue", client_message_id = "other"))
        assertNull(watch.observe(frame(other, reply("wrong"))))
        assertEquals("mine", watch.observe(frame(echo, reply("mine"), other, reply("theirs")))?.answer)
        assertNull(watch.observe(frame(echo, other.copy(user_input = null), reply("theirs")))?.answer)
    }

    @Test fun clippedSnapshotsAndIntermediateToolCallsCannotComplete() {
        val clipped = frame(echo, reply("partial")).copy(main_trajectory_update = TrajectoryUpdate(
            steps_update = StepsUpdate(indices = listOf(2, 3), steps = listOf(echo, reply("partial")), total_length = 5)))
        assertNull(watch.observe(clipped))
        val calling = reply("looking").copy(planner_response = CortexStepPlannerResponse(
            response = "looking", stop_reason = StopReason.STOP_REASON_FUNCTION_CALL))
        assertNull(watch.observe(frame(echo, calling))?.answer)
        val partial = calling.copy(planner_response = CortexStepPlannerResponse(
            response = "incomplete", stop_reason = StopReason.STOP_REASON_PARTIAL))
        assertNull(watch.observe(frame(echo, partial))?.answer)
        assertNull(watch.observe(frame(echo, reply("<!-- thought -->private")))?.answer)
        assertNull(watch.observe(frame(echo, reply("still writing"), status = running))?.answer)
        assertNull(watch.observe(frame(echo, reply("partial").copy(status = CortexStepStatus.CORTEX_STEP_STATUS_GENERATING)))?.answer)
        assertEquals("ready", watch.observe(frame(echo, reply("ready"), Step(
            type = CortexStepType.CORTEX_STEP_TYPE_FINISH, status = done)))?.answer)
    }

    @Test fun inPlaceToolActivityResetsProgressEvenWithoutSummaryChanges() {
        val tool = Step(type = CortexStepType.CORTEX_STEP_TYPE_RUN_COMMAND, status = CortexStepStatus.CORTEX_STEP_STATUS_RUNNING)
        val before = watch.observe(frame(echo, tool, status = running))!!
        val after = watch.observe(frame(echo, tool.copy(status = done), status = running))!!
        assertNotEquals(before.signature, after.signature)
        assertEquals(State.STALLED, watch.state(before, 600_001, 600_000))
        assertEquals(State.RUNNING, watch.state(after, 0, 600_000))
        val waiting = watch.observe(frame(echo, tool.copy(status = CortexStepStatus.CORTEX_STEP_STATUS_WAITING)))
        assertEquals(State.NEEDS_APPROVAL, watch.state(waiting, 700_000, 600_000))
    }

    @Test fun errorBelongsToThisTurn() {
        val failure = Step(status = CortexStepStatus.CORTEX_STEP_STATUS_ERROR,
            error = CortexErrorDetails(user_error_message = "quota exhausted"))
        val failed = watch.observe(frame(echo, failure))
        assertEquals(State.FAILED, watch.state(failed, 0, 600_000))
        assertEquals("quota exhausted", failed?.error)
        assertNull(failed?.answer)
    }

    @Test fun jarvisSkipsEmptyRowsButPreservesToolOnlyActivity() {
        val row = ChatMessage(conversationId = "c", role = MessageRole.ASSISTANT,
            content = "<!-- thought -->private<!-- /thought --><!-- tool_call:1 -->")
        assertNull(JarvisText.readable(row))
        assertNull(JarvisText.readable(row.copy(role = MessageRole.SUMMARY, content = "")))
        assertEquals("[Tool calls: 1]", JarvisText.readable(row.copy(toolCalls = listOf(ToolCall(command = "pwd")))))
        assertEquals("ready", JarvisText.readable(row.copy(content = row.content + "ready")))
    }
}
