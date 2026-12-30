package ai.antigem.data.agent.opencode

import ai.antigem.data.memory.MAX_CHAT_PAGE_BYTES
import ai.antigem.data.memory.MemoryPageTooLarge
import ai.antigem.domain.model.ChatMessage
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenCodeExportTest {
    private fun user(n: Int) = """{"type":"user","id":"u$n","time":{"created":$n},"text":"prompt $n"}"""
    private fun step(n: Int) = """{"type":"assistant","id":"a$n","time":{"created":$n},"content":[{"type":"text","text":"step $n"}]}"""
    private fun page(items: String, next: String = "") = OpenCodeJson.parseToJsonElement(
        """{"data":[$items],"cursor":{"next":"$next"}}"""
    ).jsonObject

    @Test fun retriesSameCursorAndKeepsToolResultsAcrossSplitTurns() = runBlocking {
        val batches = mutableListOf<List<ChatMessage>>()
        var requests = 0
        val tool = """{"type":"assistant","id":"a2","time":{"created":2},"content":[{"type":"tool","id":"t","name":"shell","state":{"status":"completed","input":{"command":"echo full"},"content":[{"type":"text","text":"full output"}]}}]}"""
        exportOpenCodePages("s", { batches.add(it) }) { path, cap ->
            assertFalse(path.contains("preview"))
            assertTrue(cap <= MAX_CHAT_PAGE_BYTES)
            when (++requests) {
                1 -> {
                    assertTrue(path.endsWith("limit=32&order=desc"))
                    Result.success(page("${step(5)},${user(4)},${step(3)}", "a+b/") to 400)
                }
                2 -> {
                    assertTrue(path.endsWith("limit=32&cursor=a%2Bb%2F"))
                    Result.failure(MemoryPageTooLarge())
                }
                else -> {
                    assertTrue(path.endsWith("limit=16&cursor=a%2Bb%2F"))
                    Result.success(page("$tool,${user(1)}") to 300)
                }
            }
        }
        val messages = batches.asReversed().flatten()
        assertEquals(listOf("u1", "a2", "u4", "a5"), messages.map { it.id })
        assertTrue(messages[1].content.contains("step 3"))
        assertEquals("full output", messages[1].toolCalls.single().output)
    }

    @Test fun oversizedReplyFlushesBeforeTheNextFetchWithoutDroppingSteps() = runBlocking {
        val batches = mutableListOf<List<ChatMessage>>()
        var index = 0
        exportOpenCodePages("s", { batches.add(it) }) { _, _ ->
            if (++index == 1) Result.success(page(step(3), "older") to 2_097_152)
            else {
                assertEquals("a3", batches.single().single().id)
                Result.success(page("${step(2)},${user(1)}") to 200)
            }
        }
        assertEquals(listOf("u1", "a2", "a3"), batches.asReversed().flatten().map { it.id })
    }

    @Test fun readsPastTenPagesAndKeepsOnlyTheImageName() = runBlocking {
        var remaining = 12
        val prompts = mutableListOf<String>()
        exportOpenCodePages("s", { messages ->
            val prompt = messages.single()
            prompts.add(prompt.content)
            if (remaining == 0) {
                val image = prompt.attachments.single()
                assertEquals("one.png", image.name)
                assertTrue(image.base64 == null)
            }
        }) { _, _ ->
            val n = --remaining
            val item = if (n > 0) user(n) else
                """{"type":"user","id":"u0","text":"prompt 0","files":[{"name":"one.png","mime":"image/png","data":"AAAA"}]}"""
            Result.success(page(item, if (n == 0) "" else "cursor$n") to 100)
        }
        assertEquals((11 downTo 0).map { "prompt $it" }, prompts)
    }

    @Test fun failedIdleMarkerStaysWithTheOlderAssistantStepWhenBatchFills() = runBlocking {
        val failure = """{"id":"failed","type":"idle","time":{"created":3},"outcome":"failed","error":{"message":"tool failed"}}"""
        val batches = mutableListOf<List<ChatMessage>>()
        exportOpenCodePages("s", { batches.add(it) }) { path, _ ->
            if (path.endsWith("order=desc")) Result.success(page("${step(4)},$failure", "older") to 2_097_152)
            else Result.success(page("${step(2)},${user(1)}") to 300)
        }
        val ordered = batches.asReversed().flatten()
        assertTrue(ordered[1].content.contains("tool failed"))
        assertFalse(ordered[2].content.contains("tool failed"))
    }

    @Test fun repeatedCursorAndSingleOversizedRecordFailInsteadOfTruncating() = runBlocking {
        var attempts = 0
        val repeated = runCatching {
            exportOpenCodePages("s", {}) { _, _ ->
                check(++attempts <= 3)
                Result.success(page(user(1), "same") to 100)
            }
        }.exceptionOrNull()
        assertTrue(repeated is IllegalStateException)
        assertEquals(2, attempts)
        val limits = mutableListOf<Int>()
        val oversized = runCatching {
            exportOpenCodePages("s", {}) { path, cap ->
                limits += path.substringAfter("limit=").substringBefore('&').toInt()
                if (limits.last() == 1) assertEquals(MAX_CHAT_PAGE_BYTES, cap)
                Result.failure(MemoryPageTooLarge())
            }
        }.exceptionOrNull()
        assertTrue(oversized is MemoryPageTooLarge)
        assertEquals(listOf(32, 16, 8, 4, 2, 1), limits)
    }
}
