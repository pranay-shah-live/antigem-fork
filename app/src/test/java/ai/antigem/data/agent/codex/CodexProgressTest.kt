package ai.antigem.data.agent.codex

import ai.antigem.domain.model.MessageRole
import ai.antigem.domain.model.ToolType
import ai.antigem.ui.chat.ChatFeedItem
import ai.antigem.ui.chat.StepGroups
import ai.antigem.ui.components.MarkdownBlock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test

class CodexProgressTest {
    private val transcript = CodexTranscript("thread", object : CodexTranscriptHost {
        override fun rawFileUrl(path: String) = "bridge:$path"
    })
    private val compact = buildJsonObject { put("id", "compact"); put("type", "contextCompaction") }
    private fun event(item: JsonObject, method: String = "item/completed") =
        transcript.apply(method, buildJsonObject { put("turnId", "turn"); put("item", item) })
    private fun rows() = transcript.toChatMessages("thread", emptySet(), null)

    @Test fun autoCompactChangesTheSameMarkerBeforeTheTurnEnds() {
        event(compact, "item/started")
        val current = rows().single()
        assertTrue(current.isStreaming)
        assertEquals(MessageRole.SUMMARY, current.role)
        assertNull(current.contextSummary)
        event(compact)
        assertFalse(event(compact, "item/started"))
        val done = rows().single()
        assertEquals(current.id, done.id)
        assertFalse(done.isStreaming)
        assertNotNull(done.contextSummary)
        assertTrue(transcript.isTurnActive)
    }

    @Test fun interruptedAndFailedCompactionNeverClaimSuccess() {
        event(compact, "item/started")
        transcript.settleAll()
        assertTrue(rows().isEmpty())
        event(JsonObject(compact + ("status" to kotlinx.serialization.json.JsonPrimitive("failed"))))
        assertTrue(rows().isEmpty())
        assertFalse(transcript.requestUsage?.compacted == true)
    }

    @Test fun historyRestoresLiveAndSettledMarkers() {
        fun turn(status: String) = buildJsonObject {
            put("id", "turn"); put("status", status); put("items", JsonArray(listOf(compact)))
        }
        transcript.loadHistory(listOf(turn("inProgress")), active = true)
        assertTrue(rows().single().isStreaming)
        transcript.loadHistory(listOf(turn("completed")), active = false)
        assertFalse(rows().single().isStreaming)
    }

    @Test fun idleHistoryDuringStartKeepsTheLocalPrompt() {
        transcript.addLocalPrompt("client", "hello", emptyList(), startsTurn = true)
        transcript.loadHistory(emptyList(), active = false)
        assertTrue(transcript.awaitingStart)
        assertTrue(transcript.isTurnActive)
        assertEquals("hello", rows().single().content)
        transcript.removeLocalPrompt("client")
        assertFalse(transcript.isTurnActive)
    }

    @Test fun readImagesFoldAsToolsAndGeneratedImagesStayStandalone() {
        for (i in 1..2) event(buildJsonObject {
            put("id", "read$i"); put("type", "imageView"); put("path", "/my folder/$i.png")
        })
        event(buildJsonObject {
            put("id", "generated"); put("type", "imageGeneration")
            put("status", "completed"); put("savedPath", "/generated.png")
        })
        val reply = rows().single()
        val tools = reply.toolCalls
        assertEquals(ToolType.VIEW_FILE, tools.first().toolType)
        assertEquals("bridge:/my folder/1.png", tools.first().images.single().url)
        assertTrue(tools.first().output.isEmpty())
        assertEquals("/generated.png", tools.last().output)
        val steps = tools.mapIndexed { i, call ->
            ChatFeedItem.AssistantBlock(reply.id, i, MarkdownBlock.AgentTool(call), i == 0, i == 2)
        }
        val folded = StepGroups.apply(steps, true, 2, emptySet(), listOf(reply))
        val group = folded.first() as ChatFeedItem.StepGroup
        assertEquals(steps.take(2), group.steps)
        assertEquals(listOf(group, steps.last()), folded)
        assertEquals(steps, StepGroups.apply(steps, true, 2, setOf(group.key), listOf(reply)).drop(1))
    }

    @Test fun structuredAndLegacyImageResultsBelongToTheirTools() {
        val image = buildJsonObject {
            put("type", "image"); put("mimeType", "image/png"); put("data", "AA==")
        }
        val caption = buildJsonObject { put("type", "text"); put("text", "caption") }
        event(buildJsonObject {
            put("type", "mcpToolCall"); put("id", "tool"); put("status", "completed")
            put("result", buildJsonObject { put("content", JsonArray(listOf(image, caption))) })
        })
        event(buildJsonObject {
            put("id", "shell"); put("type", "commandExecution"); put("status", "completed")
            put("aggregatedOutput", "file:///image.png")
        })
        val tools = rows().single().toolCalls
        assertEquals("caption", tools[0].output)
        assertEquals("data:image/png;base64,AA==", tools[0].images.single().localUri)
        assertEquals("", tools[1].output)
        assertEquals("/image.png", tools[1].images.single().path)
    }
}
