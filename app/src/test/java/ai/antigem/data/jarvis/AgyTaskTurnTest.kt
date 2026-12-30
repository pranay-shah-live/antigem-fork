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

    @Test fun completedAnswerSurvivesTrailingToolsAndEmptyPlannerStepsButNotAnError() {
        val command = Step(type = CortexStepType.CORTEX_STEP_TYPE_RUN_COMMAND, status = done)
        val finish = watch.observe(frame(echo, reply("final"), command, reply("")))
        assertEquals("final", finish?.answer)
        assertEquals(State.DONE, watch.state(finish, 600_001, 600_000))
        val failed = watch.observe(frame(echo, reply("draft"), command.copy(status = CortexStepStatus.CORTEX_STEP_STATUS_ERROR), reply("")))
        assertEquals(State.FAILED, watch.state(failed, 0, 60_000))
        assertNull(watch.observe(frame(echo, reply("draft"), command.copy(status = CortexStepStatus.CORTEX_STEP_STATUS_RUNNING)))?.answer)
        val notify = Step(status = done, notify_user = CortexStepNotifyUser(notification_content = "sent"))
        assertEquals("sent", watch.observe(frame(echo, reply("earlier"), notify, command))?.answer)
    }

    @Test fun staleAndMissingReadsStillReachStallWithoutBorrowingAnOldReply() {
        assertEquals(State.RUNNING, watch.state(null, 30_000, 60_000, State.RUNNING))
        assertEquals(State.STALLED, watch.state(null, 60_000, 60_000, State.RUNNING))
        assertEquals(State.STALLED, watch.state(null, 90_000, 60_000, State.STALLED))
        assertEquals(State.NEEDS_APPROVAL, watch.state(null, 600_000, 60_000, State.NEEDS_APPROVAL))
        val idleEcho = watch.observe(frame(echo))
        assertEquals(State.STARTING, watch.state(idleEcho, 0, 60_000, State.RUNNING))
        assertEquals(State.STALLED, watch.state(idleEcho, 60_000, 60_000))
        assertEquals(State.DONE, watch.state(watch.observe(frame(echo, reply("late"))), 80_000, 60_000, State.STALLED))
    }

    @Test fun hundredsOfStepsAndNoBaselineUseBoundedPagesInBothDirections() {
        val tool = Step(type = CortexStepType.CORTEX_STEP_TYPE_RUN_COMMAND, status = done)
        val all = List(250) { tool } + echo + List(317) { tool } + reply("our final") + List(72) { tool }
        val window = AgyTaskWindow()
        var turn = watch.copy(baseline = -1)
        var calls = 0
        var result: AgyTaskObservation? = null
        while (result?.answer == null && calls++ < 24) {
            val bounds = window.bounds(turn.baseline, 0)
            assertEquals(64, bounds.end_index_exclusive - bounds.start_index)
            val chunk = all.subList(bounds.start_index, minOf(all.size, bounds.end_index_exclusive))
            val page = StepsUpdate(indices = chunk.indices.map { bounds.start_index + it },
                total_length = all.size, steps = chunk, page_bounds = bounds)
            result = window.observe(turn, AgentStateUpdate(status = idle, main_trajectory_update = TrajectoryUpdate(steps_update = page)))
            result?.let { turn = turn.copy(baseline = it.promptIndex) }
            if (result?.more == true) assertNull(result.answer)
        }
        assertEquals(250, result?.promptIndex)
        assertEquals("our final", result?.answer)
    }

    @Test fun continuationCannotJumpAGapOrTakeTheNextTurnsAnswer() {
        val window = AgyTaskWindow()
        val first = frame(echo, reply("ours")).copy(main_trajectory_update = TrajectoryUpdate(
            steps_update = StepsUpdate(indices = listOf(2, 3), steps = listOf(echo, reply("ours")), total_length = 6)))
        assertTrue(window.observe(watch, first)!!.more)
        assertNull(window.observe(watch, frame(reply("theirs"), start = 5)))
        assertTrue(window.observe(watch, first)!!.more)
        assertEquals("ours", window.observe(watch, frame(prompt, reply("theirs"), start = 4))?.answer)
        val malformed = first.copy(main_trajectory_update = TrajectoryUpdate(
            steps_update = StepsUpdate(indices = listOf(2, 5), steps = listOf(echo, reply("theirs")), total_length = 6)))
        assertNull(watch.observe(malformed))
    }

    @Test fun upgradeUsesAbsoluteIndicesAndExistingTagsWithoutAdoptingStaleOrAmbiguousTurns() {
        val task = JarvisTasks.Task("chat", ai.antigem.domain.model.AgentKind.AGY, "title", "continue",
            adopted = true, followUps = 0, turnAt = 100_000L)
        val dated = echo.copy(metadata = CortexStepMetadata(created_at = Timestamp(seconds = 99)))
        val current = frame(dated, reply("yes"), start = 130)
        val saved = legacyAgyTurn(task, current, cloud = true)!!
        assertEquals("mine", saved.clientId)
        assertEquals(130, saved.baseline)
        assertEquals("yes", saved.observe(current)?.answer)
        assertNull(legacyAgyTurn(task, frame(dated, dated, reply("wrong")), true))
        assertNull(legacyAgyTurn(task.copy(turnAt = 800_000L), current, true))
        assertNull(legacyAgyTurn(task.copy(goal = "different"), frame(echo, reply("wrong")), true))
        val follow = task.copy(followUps = 1, goal = "first request", note = "Follow-up: continue")
        assertEquals(130, legacyAgyTurn(follow, current, true)?.baseline)
        assertNull(legacyAgyTurn(follow, frame(echo, reply("undated")), true))
    }

    @Test fun shiftedPagesMayIncludeOldEditsBeforeTheCompleteTurn() {
        val page = StepsUpdate(indices = listOf(0, 100, 101), total_length = 102, steps = listOf(prompt, echo, reply("fresh")))
        fun read(p: StepsUpdate) = watch.observe(AgentStateUpdate(status = idle,
            main_trajectory_update = TrajectoryUpdate(steps_update = p)))
        assertEquals("fresh", read(page)?.answer)
        assertNull(read(page.copy(indices = listOf(0, 100, 100))))
        assertNull(read(page.copy(indices = listOf(0, 98, 101))))
        assertNull(read(page.copy(indices = listOf(102, 100, 101))))
        assertEquals("fresh", read(page.copy(indices = emptyList(), steps = listOf(echo, reply("fresh")),
            page_bounds = Slice(100, 164)))?.answer)
    }

    @Test fun turnHeadersAreOnlyHintsAndNeverProveOwnership() {
        val cold = watch.copy(baseline = -1)
        val window = AgyTaskWindow()
        val stale = frame(prompt, reply("older"), start = 0).copy(
            turns_update = TurnsUpdate(turns = listOf(TurnHeader(start_step_index = 350))),
            main_trajectory_update = TrajectoryUpdate(steps_update = StepsUpdate(
                indices = listOf(0, 1), total_length = 700, steps = listOf(prompt, reply("older")))))
        assertNull(window.observe(cold, stale))
        assertEquals(Slice(350, 414), window.bounds(-1, 0))
        assertNull(window.observe(cold, frame(prompt, reply("unrelated"), start = 350)))
        assertEquals("fresh", window.observe(cold, frame(echo, reply("fresh"), start = 350))?.answer)
    }

    @Test fun aReplacementTrajectoryMustReverifyThePromptBeforeContinuing() {
        val first = frame(echo, reply("ours")).copy(trajectory_id = "first",
            main_trajectory_update = TrajectoryUpdate(steps_update = StepsUpdate(
                indices = listOf(2, 3), total_length = 5, steps = listOf(echo, reply("ours")))))
        val window = AgyTaskWindow()
        assertTrue(window.observe(watch, first)!!.more)
        assertNull(window.observe(watch, frame(reply("unrelated"), start = 4).copy(trajectory_id = "replacement")))
        assertEquals(2, window.bounds(watch.baseline, 5).start_index)
    }

    @Test fun oldBackgroundToolDoesNotBlockLaterPagesAndQuietPollsBackOff() {
        val window = AgyTaskWindow()
        val bounds = window.bounds(2, 0)
        assertEquals(0L, window.pollDelay(false, bounds, 2, 5))
        assertEquals(15_000L, window.pollDelay(true, bounds, 2, 0))
        assertEquals(30_000L, window.pollDelay(true, bounds, 2, 2))
        val tool = Step(type = CortexStepType.CORTEX_STEP_TYPE_RUN_COMMAND, status = CortexStepStatus.CORTEX_STEP_STATUS_RUNNING)
        fun page(tool: Step) = AgentStateUpdate(status = idle, main_trajectory_update = TrajectoryUpdate(
            steps_update = StepsUpdate(indices = listOf(2, 3), total_length = 5, steps = listOf(echo, tool))))
        assertTrue(window.observe(watch, page(tool.copy(status = CortexStepStatus.CORTEX_STEP_STATUS_WAITING)))!!.waiting)
        assertEquals(15_000L, window.pollDelay(true, bounds, 2, 0))
        assertTrue(window.observe(watch, page(tool))!!.more)
        assertEquals(0L, window.pollDelay(true, bounds, 2, 0))
        val following = window.bounds(2, 0)
        assertEquals(4, following.start_index)
        assertEquals(15_000L, window.pollDelay(true, following, 2, 0))
        assertEquals("done", window.observe(watch, frame(reply("done"), start = 4))?.answer)
    }
}
