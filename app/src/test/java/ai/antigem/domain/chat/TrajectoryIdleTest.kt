package ai.antigem.domain.chat

import ai.antigem.domain.model.ChatAttachment
import ai.antigem.domain.model.MessageRole
import exa.language_server_pb.*
import org.junit.Assert.*
import org.junit.Test

class TrajectoryIdleTest {
    private val done = CortexStepStatus.CORTEX_STEP_STATUS_DONE
    private val prompt = Step(type = CortexStepType.CORTEX_STEP_TYPE_USER_INPUT,
        status = done, user_input = CortexStepUserInput(query = "Start"))
    private fun reply(text: String, output: Long, time: Long) = Step(
        type = CortexStepType.CORTEX_STEP_TYPE_PLANNER_RESPONSE,
        status = done, planner_response = CortexStepPlannerResponse(response = text),
        metadata = CortexStepMetadata(created_at = Timestamp(seconds = time),
            model_usage = ModelUsageStats(input_tokens = 10, output_tokens = output))
    )

    private fun frame(idle: Boolean, start: Int, vararg steps: Step) = AgentStateUpdate(
        conversation_id = "test",
        status = if (idle) CascadeRunStatus.CASCADE_RUN_STATUS_IDLE else CascadeRunStatus.CASCADE_RUN_STATUS_RUNNING,
        main_trajectory_update = if (steps.isEmpty()) null else TrajectoryUpdate(steps_update =
            StepsUpdate(indices = steps.indices.map { start + it }, steps = steps.toList(), total_length = start + steps.size))
    )

    @Test fun reopenedCloudChatKeepsOnlyOneCopyOfTheNewPromptThroughReplays() {
        val engine = TrajectoryEngine()
        val hello = prompt.copy(user_input = CortexStepUserInput(query = "hello"))
        val old = frame(true, 49_998, hello, reply("old answer", 3, 1))
        val attachment = ChatAttachment(name = "photo.png", path = "photo.png", isImage = true)
        engine.reset("test")
        // The composer is usable while the cached tail is still on screen.
        engine.submitUserPrompt("hello", listOf(attachment), "test", clientMessageId = "new")
        fun mine() = engine.toChatMessages().single { it.checkpointKey == "new" }.also {
            assertEquals("new", it.clientMessageId)
            assertEquals("hello", it.content)
            assertEquals(listOf(attachment), it.attachments)
        }
        val localId = mine().id
        assertNull(mine().stepIndex)
        engine.ingestAgentStateUpdate(old, initialPage = true)
        assertEquals(localId, mine().id)
        assertEquals(2, engine.toChatMessages().count { it.role == MessageRole.USER })
        engine.ingestAgentStateUpdate(frame(true, 49_999, reply("old answer", 3, 1)))
        engine.ingestAgentStateUpdate(frame(false, 50_000, prompt))
        assertEquals(localId, mine().id)
        assertFalse(engine.hasSeenClientTag("client_msg:new"))
        val echo = hello.copy(user_input = CortexStepUserInput(query = "hello", tags = listOf("client_msg:new")))
        repeat(2) {
            engine.ingestAgentStateUpdate(frame(false, 50_001, echo))
            assertEquals(50_001, mine().stepIndex)
            assertEquals("user_test_50001", mine().id)
            assertTrue(engine.hasSeenClientTag("client_msg:new"))
            engine.ingestAgentStateUpdate(old, initialPage = true)
            assertTrue(engine.isRunning)
            assertEquals(50_001, mine().stepIndex)
        }
        engine.allowRewind()
        engine.ingestAgentStateUpdate(old, initialPage = true)
        assertFalse(engine.toChatMessages().any { it.checkpointKey == "new" })
        assertEquals("old answer", engine.toChatMessages().last().content)
    }

    @Test fun explicitClientFieldSurvivesRunningWithoutAPromptAndMissingTags() {
        val engine = TrajectoryEngine()
        val old = frame(true, 0, prompt, reply("first", 1, 1))
        engine.ingestAgentStateUpdate(old)
        engine.submitUserPrompt("Start", convId = "test", clientMessageId = "next")
        engine.ingestAgentStateUpdate(old)
        engine.ingestAgentStateUpdate(frame(false, 0))
        assertEquals("local_next", engine.toChatMessages().last { it.role == MessageRole.USER }.id)
        val echo = prompt.copy(user_input = CortexStepUserInput(query = "Start", client_message_id = "next"))
        engine.ingestAgentStateUpdate(frame(false, 2, echo).copy(conversation_id = "other"))
        assertFalse(engine.hasSeenClientTag("client_msg:next"))
        engine.ingestAgentStateUpdate(frame(true, 0, prompt, reply("first", 1, 1), echo))
        assertTrue(engine.hasSeenClientTag("client_msg:next"))
        assertEquals(2, engine.toChatMessages().single { it.checkpointKey == "next" }.stepIndex)
        assertEquals(2, engine.toChatMessages().count { it.role == MessageRole.USER })
    }

    @Test fun anonymousEchoNeedsOneNewMatchingPromptAndTheSameAttachments() {
        val engine = TrajectoryEngine()
        engine.ingestAgentStateUpdate(frame(true, 0, prompt))
        engine.submitUserPrompt("Start", convId = "test", clientMessageId = "next")
        engine.ingestAgentStateUpdate(frame(true, 0, prompt))
        assertFalse(engine.hasSeenClientTag("client_msg:next"))
        engine.ingestAgentStateUpdate(frame(true, 1, prompt, prompt))
        assertFalse(engine.hasSeenClientTag("client_msg:next"))
        engine.ingestAgentStateUpdate(frame(true, 0, prompt, prompt))
        assertTrue(engine.hasSeenClientTag("client_msg:next"))
        assertEquals(1, engine.toChatMessages().single { it.checkpointKey == "next" }.stepIndex)

        engine.submitUserPrompt("Start", listOf(ChatAttachment(name = "x", path = "x")), "test", "file")
        engine.ingestAgentStateUpdate(frame(false, 2, prompt))
        assertFalse(engine.hasSeenClientTag("client_msg:file"))
        engine.stopAwaitingPrompt("unrelated", discard = true)
        assertTrue(engine.toChatMessages().any { it.checkpointKey == "file" })
        engine.stopAwaitingPrompt("file", discard = true)
        assertFalse(engine.toChatMessages().any { it.checkpointKey == "file" })
    }

    @Test fun uncertainWriteStopsTheSpinnerAndCanStillReceiveItsEcho() {
        val engine = TrajectoryEngine()
        engine.submitUserPrompt("hello", convId = "test", clientMessageId = "pending")
        engine.stopAwaitingPrompt("pending", discard = false)
        assertFalse(engine.toChatMessages().any { it.isStreaming })
        assertEquals("hello", engine.toChatMessages().single().content)
        val echo = prompt.copy(user_input = CortexStepUserInput(query = "hello", tags = listOf("client_msg:pending")))
        engine.ingestAgentStateUpdate(frame(true, 0, echo))
        assertEquals(0, engine.toChatMessages().single().stepIndex)
        engine.reset("other", force = true)
        assertTrue(engine.toChatMessages().isEmpty())
        assertFalse(engine.hasSeenClientTag("client_msg:pending"))
    }

    @Test fun aMatchingMessageFromAnotherClientDuringUploadDoesNotConfirmTheSend() {
        val engine = TrajectoryEngine()
        engine.ingestAgentStateUpdate(frame(true, 0, prompt))
        engine.submitUserPrompt("Start", convId = "test", clientMessageId = "upload", firstPossibleStep = null)
        engine.ingestAgentStateUpdate(frame(true, 1, prompt))
        assertFalse(engine.hasSeenClientTag("client_msg:upload"))
        engine.markPromptDispatch("upload", 1)
        engine.ingestAgentStateUpdate(frame(true, 0, prompt, prompt))
        assertFalse(engine.hasSeenClientTag("client_msg:upload"))
        engine.ingestAgentStateUpdate(frame(true, 2, prompt))
        assertEquals(2, engine.toChatMessages().single { it.checkpointKey == "upload" }.stepIndex)
    }

    @Test fun clippedStepCountCannotMasqueradeAsDeliveredContent() {
        val engine = TrajectoryEngine()
        engine.ingestAgentStateUpdate(frame(false, 499, prompt), initialPage = true)
        val clipped = StepsUpdate(total_length = 501, page_bounds = Slice(380, 500))
        engine.ingestAgentStateUpdate(frame(true, 0).copy(main_trajectory_update = TrajectoryUpdate(steps_update = clipped)))
        assertEquals(501, engine.totalStepsLength)
        assertEquals(500, engine.receivedStepsLength)
        engine.ingestAgentStateUpdate(frame(true, 500, reply("complete", 4, 1)))
        assertEquals(501, engine.receivedStepsLength)
        assertEquals("complete", engine.toChatMessages().last().content)
        engine.ingestAgentStateUpdate(frame(true, 0, prompt), initialPage = true)
        assertEquals(1, engine.receivedStepsLength)
        engine.reset("other", force = true)
        assertEquals(0, engine.receivedStepsLength)
    }

    @Test fun sparseEarlierPromptAnchorsAnEditedTailWithoutReorderingOrDuplication() {
        for (idle in listOf(true, false)) {
            val engine = TrajectoryEngine()
            engine.ingestAgentStateUpdate(frame(idle, 8, reply("draft", 1, 1)), initialPage = true)
            engine.ingestAgentStateUpdate(frame(idle, 8, reply("edited", 2, 2)))
            val earlier = frame(idle, 0).copy(main_trajectory_update = TrajectoryUpdate(steps_update =
                StepsUpdate(indices = listOf(0, 1, 4), steps = listOf(prompt, reply("first", 1, 1), prompt), total_length = 9)))
            repeat(2) {
                engine.ingestAgentStateUpdate(earlier)
                val rows = engine.toChatMessages()
                assertEquals(listOf("Start", "first", "Start", "edited"), rows.map { it.content })
                assertEquals("test_5", rows.last().id)
                assertEquals(!idle, rows.last().isStreaming)
            }
        }
    }

    @Test fun aNewPromptAfterAPromptlessPageKeepsItsPrecedingReply() {
        val engine = TrajectoryEngine()
        engine.ingestAgentStateUpdate(frame(true, 8, reply("previous", 1, 1)), initialPage = true)
        engine.ingestAgentStateUpdate(frame(true, 9, prompt, reply("next", 1, 2)))
        assertEquals(listOf("previous", "Start", "next"), engine.toChatMessages().map { it.content })
    }

    @Test fun checkpointAppearsOnlyWhenItsSummaryArrives() {
        val engine = TrajectoryEngine()
        val checkpoint = Step(type = CortexStepType.CORTEX_STEP_TYPE_CHECKPOINT, status = done,
            checkpoint = CortexStepCheckpoint())
        engine.ingestAgentStateUpdate(frame(true, 0, prompt, checkpoint))
        assertFalse(engine.toChatMessages().any { it.role == MessageRole.SUMMARY })
        assertEquals(listOf(1), engine.takeCheckpointsToLoad())
        engine.applyCheckpointDetails(1, CortexStepCheckpoint(session_summary = "Summary"))
        assertEquals("Summary", engine.toChatMessages().single { it.role == MessageRole.SUMMARY }.content)
    }

    @Test fun sparseReplayOfFirstPromptPreservesLatestReplyAndItsIdentity() {
        val engine = TrajectoryEngine()
        val answer = "Result\n\n| Test | Status |\n| --- | --- |\n| A | OK |\n\nDone"
        val full = frame(true, 0, prompt, reply("first", 1, 1), prompt, reply(answer, 3, 2))
        engine.ingestAgentStateUpdate(full, initialPage = true)
        val ids = engine.toChatMessages().map { it.id }
        val sparse = full.copy(main_trajectory_update = TrajectoryUpdate(steps_update =
            StepsUpdate(indices = listOf(0, 2), steps = listOf(prompt, prompt), total_length = 4)))
        repeat(3) {
            engine.ingestAgentStateUpdate(sparse)
            assertEquals(ids, engine.toChatMessages().map { it.id })
            assertEquals(answer, engine.toChatMessages().last().content)
            engine.ingestAgentStateUpdate(full)
        }
        // A genuine full replay after a rewind can still shorten the chat.
        engine.ingestAgentStateUpdate(frame(true, 0, prompt, reply("replacement", 2, 3)))
        assertEquals(2, engine.toChatMessages().size)
        assertEquals("replacement", engine.toChatMessages().last().content)
    }

    @Test fun promptReplayDuringStreamingDoesNotFinalizeOrSplitTheActiveReply() {
        val engine = TrajectoryEngine()
        engine.ingestAgentStateUpdate(frame(false, 0, prompt, reply("first", 1, 1), prompt, reply("live", 2, 2)))
        val before = engine.toChatMessages()
        engine.ingestAgentStateUpdate(frame(false, 0).copy(main_trajectory_update = TrajectoryUpdate(steps_update =
            StepsUpdate(indices = listOf(0), steps = listOf(prompt), total_length = 4))))
        assertTrue(engine.toChatMessages().last().isStreaming)
        engine.ingestAgentStateUpdate(frame(true, 4, reply("end", 3, 3)))
        val after = engine.toChatMessages()
        assertEquals(before.map { it.id }, after.map { it.id })
        assertEquals("live\n\nend", after.last().content)
    }

    @Test fun idleThenResumeAndReplay() {
        val engine = TrajectoryEngine(toolPreviews = true)
        engine.ingestAgentStateUpdate(frame(false, 0, prompt, reply("first", 3, 1)))
        engine.toChatMessages()
        engine.ingestAgentStateUpdate(frame(true, 0))
        for (field in listOf("activeStepsMap", "stepBlocksCache")) {
            val retained = TrajectoryProcessor::class.java.getDeclaredField(field).apply { isAccessible = true }.get(engine)
            assertTrue((retained as Map<*, *>).isEmpty())
        }
        val late = reply("late", 5, 2)
        engine.ingestAgentStateUpdate(frame(false, 2, late))
        assertEquals(8, engine.toChatMessages().last().tokenUsage?.outputTokens)
        repeat(2) { engine.ingestAgentStateUpdate(frame(true, 2, late)) }
        val messages = engine.toChatMessages()
        assertEquals(2, messages.size)
        val final = messages.last()
        assertEquals("first\n\nlate", final.content)
        assertEquals(1000L, final.createdAt)
        assertEquals(8, final.tokenUsage?.outputTokens)
        assertEquals(18, final.tokenUsage?.totalTokens)
        assertEquals(2, final.tokenUsage?.apiCalls?.size)
        assertFalse(final.isStreaming)
    }

    @Test fun reconnectReplacesTheLoadedTailAndFinishesOnlyTheMissedReply() {
        val engine = TrajectoryEngine(toolPreviews = true)
        engine.ingestAgentStateUpdate(frame(false, 49998, prompt, reply("older", 1, 1),
            prompt, reply("partial", 2, 2)), initialPage = true)
        val before = engine.toChatMessages()
        assertTrue(engine.isRunning)
        val newest = frame(true, 50000, prompt, reply("finished", 5, 3)).copy(fully_idle = true)
        repeat(2) {
            engine.ingestAgentStateUpdate(newest, initialPage = true)
            val messages = engine.toChatMessages()
            assertEquals(before.takeLast(2).map { it.id }, messages.map { it.id })
            assertEquals("finished", messages.last().content)
            assertEquals(50002, engine.totalStepsLength)
            assertFalse(messages.last().isStreaming)
            assertFalse(engine.isRunning)
        }
    }

    @Test fun unchangedToolIsReusedUntilItsOutputChanges() {
        val engine = TrajectoryEngine()
        fun tool(text: String) = Step(
            type = CortexStepType.CORTEX_STEP_TYPE_GENERIC, status = done,
            metadata = CortexStepMetadata(tool_call = ChatToolCall(name = "run_workflow")),
            generic = CortexStepGeneric(result = GenericStepResult(result = text))
        )
        engine.ingestAgentStateUpdate(frame(false, 0, prompt, tool("first")))
        val before = engine.toChatMessages()
        val first = before.last().toolCalls.single()
        val repeated = engine.toChatMessages()
        assertSame(before.first(), repeated.first())
        assertSame(first, repeated.last().toolCalls.single())
        engine.ingestAgentStateUpdate(frame(false, 1, tool("updated")))
        val after = engine.toChatMessages()
        assertEquals(before.map { it.id }, after.map { it.id })
        assertEquals(before.first().createdAt, after.first().createdAt)
        val updated = after.last().toolCalls.single()
        assertEquals(first.id, updated.id)
        assertEquals("updated", updated.output)
        assertEquals("first", first.output)
        engine.ingestAgentStateUpdate(frame(true, 0))
        val complete = engine.toChatMessages().last()
        assertFalse(complete.isStreaming)
        assertSame(complete, engine.toChatMessages().last())
    }

    @Test fun noticeLoadsFullTextOnlyOnRequest() {
        val engine = TrajectoryEngine(toolPreviews = true)
        val text = "abcdef".repeat(5000)
        val step = Step(type = CortexStepType.CORTEX_STEP_TYPE_SYSTEM_MESSAGE, status = done,
            system_message = CortexStepSystemMessage(message = text, render_info = StepRenderInfo(title = "Notice")))
        val card = engine.ingestStepsDirect(listOf(prompt, step), "test").last().toolCalls.single()
        assertTrue(card.detailPending)
        assertTrue(card.output.length < 6500)
        assertTrue(engine.askFullStep(1))
        assertTrue(engine.applyFullStep(1, listOf(step)))
        val opened = engine.toChatMessages().last().toolCalls.single()
        assertFalse(opened.detailPending)
        assertEquals(text, opened.output)
    }

    @Test fun cloudWakeCannotReplaceAConfirmedPromptWithOlderOrPartialContent() {
        val engine = TrajectoryEngine()
        val old = frame(true, 0, prompt, reply("original", 1, 1)).copy(trajectory_id = "old")
        engine.ingestAgentStateUpdate(old, initialPage = true)
        engine.submitUserPrompt("follow up", convId = "test", clientMessageId = "new", cloud = true)
        val echo = prompt.copy(user_input = CortexStepUserInput(query = "follow", client_message_id = "new"))
        engine.ingestAgentStateUpdate(frame(false, 2, echo).copy(trajectory_id = "new"))
        fun checkPrompt() {
            val mine = engine.toChatMessages().single { it.clientMessageId == "new" }
            assertEquals("follow up", mine.content)
            assertEquals(2, mine.stepIndex)
            assertTrue(engine.isRunning)
        }
        checkPrompt()
        engine.ingestAgentStateUpdate(old, initialPage = true)
        checkPrompt()
        engine.ingestAgentStateUpdate(frame(true, 0, prompt, reply("old", 1, 1), prompt), initialPage = true)
        checkPrompt()
        engine.ingestAgentStateUpdate(frame(false, 2, echo))
        checkPrompt()
        engine.ingestAgentStateUpdate(frame(true, 3, reply("finished", 1, 2)))
        assertEquals("finished", engine.toChatMessages().last().content)
        engine.allowRewind()
        engine.ingestAgentStateUpdate(old, initialPage = true)
        assertFalse(engine.toChatMessages().any { it.clientMessageId == "new" })
    }

    @Test fun truncatedPromptlessTailDoesNotAttachOldStepsToTheNextPrompt() {
        val engine = TrajectoryEngine()
        engine.ingestAgentStateUpdate(frame(true, 100, reply("discarded", 1, 1)), initialPage = true)
        engine.ingestAgentStateUpdate(frame(true, 2, reply("earlier", 1, 2)))
        engine.ingestAgentStateUpdate(frame(false, 3, prompt))
        engine.ingestAgentStateUpdate(frame(true, 4, reply("new", 1, 3)))
        assertEquals("new", engine.toChatMessages().last().content)
    }
}
