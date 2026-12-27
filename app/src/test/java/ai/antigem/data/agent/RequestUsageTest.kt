package ai.antigem.data.agent

import ai.antigem.data.agent.claude.ClaudeTranscript
import ai.antigem.data.agent.codex.CodexBridgeClient
import ai.antigem.data.agent.codex.CodexTranscript
import ai.antigem.data.agent.dsh.DshTranscript
import ai.antigem.data.agent.opencode.OpenCodeTranscript
import ai.antigem.domain.model.RequestUsage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Synthetic provider frames. No account, recordings or running bridge required. */
class RequestUsageTest {
    private fun row(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test
    fun codexKeepsTheLatestRequestSeparateFromTheReplyTotal() {
        val transcript = CodexTranscript("thread")
        transcript.apply("turn/started", row("""{"turn":{"id":"t"}}"""))
        transcript.apply("thread/tokenUsage/updated", row("""{"turnId":"t","tokenUsage":{
            "last":{"totalTokens":50},"total":{"totalTokens":150},"modelContextWindow":1000}}"""))
        transcript.apply("thread/tokenUsage/updated", row("""{"turnId":"t","timestampMs":101,"tokenUsage":{
            "last":{"totalTokens":64,"inputTokens":60,"cachedInputTokens":50,"outputTokens":4},
            "total":{"totalTokens":214},"modelContextWindow":1000}}"""))
        assertEquals(RequestUsage(64, 1000, 10, 4, cacheRead = 50, atMs = 101), transcript.requestUsage)
        val item = row("""{"turnId":"t","item":{"id":"c","type":"contextCompaction"}}""")
        transcript.apply("item/started", item)
        assertEquals(64L, transcript.requestUsage?.used)
        transcript.apply("item/completed", item)
        assertTrue(transcript.requestUsage!!.compacted)
        transcript.apply("thread/tokenUsage/updated", row("""{"turnId":"t","tokenUsage":{"last":{"totalTokens":6}}}"""))
        transcript.apply("item/completed", item)
        assertEquals(6L, transcript.requestUsage?.used)
        assertEquals(0L, transcript.requestUsage?.window)
        transcript.apply("item/completed", row("""{"turnId":"t","item":{"type":"agentMessage","id":"a","text":"done"}}"""))
        transcript.apply("turn/completed", row("""{"turn":{"id":"t","status":"completed"}}"""))
        val reply = transcript.toChatMessages("thread", emptySet(), null).last()
        assertEquals(114, reply.tokenUsage?.totalTokens)
        transcript.reset("next")
        assertNull(transcript.requestUsage)
    }

    @Test
    fun codexHistoryNeedsActualRequestMetadata() {
        val transcript = CodexTranscript("thread")
        transcript.loadHistory(listOf(row("""{"id":"t","status":"completed","items":[]}""")), false)
        transcript.applyMeta(CodexBridgeClient.parseTurnsMeta(row("""{"turns":{"t":{"usage":{"total_tokens":1111}}}}""")))
        assertNull(transcript.requestUsage)
        transcript.applyMeta(CodexBridgeClient.parseTurnsMeta(row("""{"turns":{"t":{"model":"m","last_request":{
            "total_tokens":50,"input_tokens":41,"cached_input_tokens":11,"output_tokens":9,
            "timestamp_ms":234,"model_context_window":1000}}}}""")))
        assertEquals(RequestUsage(50, 1000, 30, 9, cacheRead = 11, atMs = 234, model = "m"), transcript.requestUsage)
        transcript.apply("thread/tokenUsage/updated", row("""{"turnId":"t","tokenUsage":{"last":{"totalTokens":71}}}"""))
        assertEquals(234L, transcript.requestUsage?.atMs)
        transcript.loadHistory(listOf(row("""{"id":"t","status":"completed","items":[{"type":"contextCompaction","id":"c"}]}""")), false)
        assertTrue(transcript.requestUsage!!.compacted)
    }

    @Test
    fun openCodeUsesLastNonemptyStepAfterSummary() {
        val transcript = OpenCodeTranscript("session")
        val steps = listOf(
            row("""{"id":"a","type":"assistant","time":{"created":1},"tokens":{"input":120}}"""),
            row("""{"id":"b","type":"assistant","time":{"created":2},"model":{"providerID":"p","id":"m"},
                "tokens":{"input":2,"output":3,"reasoning":4,"cache":{"read":10,"write":5}}}"""),
            row("""{"id":"c","type":"assistant","time":{"created":3}}""")
        )
        transcript.loadHistory(steps.reversed(), false)
        assertEquals(RequestUsage(24, input = 2, output = 7, cacheRead = 10, cacheWrite = 5, atMs = 2, model = "p/m"),
            transcript.requestUsage)
        transcript.loadHistory(steps + row("""{"id":"s","type":"summary","time":{"created":4},"text":"short"}"""), false)
        assertTrue(transcript.requestUsage!!.compacted)
        transcript.apply("session.step.started", row("""{"assistantMessageID":"d","started":5}"""))
        transcript.apply("session.step.ended", row("""{"assistantMessageID":"d","tokens":{"input":9}}"""))
        assertEquals(9L, transcript.requestUsage?.used)
        transcript.apply("session.compaction.ended", row("{}"))
        assertTrue(transcript.requestUsage!!.compacted)
    }

    @Test
    fun claudeUsesOriginalTimeAndOnlyEvidenceForLifetimes() {
        fun message(id: String, minute: String, usage: String) = row("""{"type":"assistant","uuid":"$id",
            "timestamp":"2026-10-11T12:$minute:00.000Z","message":{"id":"$id","model":"m","usage":{$usage}}}""")
        val transcript = ClaudeTranscript()
        transcript.applyHistory(message("a", "01", """"cache_read_input_tokens":100"""))
        assertEquals(0L, transcript.cacheInfo?.ttlMs)
        transcript.applyHistory(message("b", "02", """"cache_creation_input_tokens":20,"cache_creation":{"ephemeral_1h_input_tokens":20}"""))
        val original = transcript.cacheInfo!!
        assertEquals(3_600_000L, original.ttlMs)
        transcript.applyLive(row("""{"type":"stream_event","event":{"type":"message_start",
            "message":{"id":"b","model":"m","usage":{"cache_read_input_tokens":55}}}}"""), replay = true)
        assertEquals(original, transcript.cacheInfo)
        transcript.applyHistory(message("c", "04", """"cache_read_input_tokens":200"""))
        assertEquals(original.anchorMs + 120_000, transcript.cacheInfo?.anchorMs)
        assertEquals(original.ttlMs, transcript.cacheInfo?.ttlMs)
        transcript.applyHistory(message("d", "05", """"cache_creation_input_tokens":30,"cache_creation":{"ephemeral_5m_input_tokens":30}"""))
        assertEquals(300_000L, transcript.cacheInfo?.ttlMs)
        transcript.applyHistory(message("e", "11", """"cache_read_input_tokens":10"""))
        assertEquals(0L, transcript.cacheInfo?.ttlMs)
        transcript.applyHistory(row("""{"type":"system","subtype":"compact_boundary"}"""))
        assertTrue(transcript.cacheInfo!!.compacted)
    }

    @Test
    fun cacheExpiryRequiresAnAnchorAndAReportedLifetime() {
        val reported = RequestUsage(cacheRead = 40, atMs = 1000, ttlMs = 300_000)
        assertEquals(1L, reported.remainingCacheMs(300_999))
        assertEquals(0L, reported.remainingCacheMs(301_000))
        assertEquals(0L, reported.remainingCacheMs(501_000))
        assertEquals(1L, reported.copy(ttlMs = 3_600_000).remainingCacheMs(3_600_999))
        assertNull(reported.copy(atMs = null).remainingCacheMs(10_000))
        assertNull(reported.copy(ttlMs = 0).remainingCacheMs(10_000))
        assertNull(reported.copy(compacted = true).remainingCacheMs(10_000))
        assertNull(RequestUsage().remainingCacheMs(10_000))
    }

    @Test
    fun deepSeekKeepsTheOriginalHitTimeAndDropsItOnCompaction() {
        val transcript = DshTranscript("chat")
        transcript.apply(row("""{"seq":1,"type":"request/context","data":{"contextWindow":512}}"""))
        transcript.apply(row("""{"seq":2,"type":"assistant/message","time":12345,"data":{
            "message":{"source":{"provider":"p","model":"m"}},"usage":{"inputTokens":8,"cacheReadTokens":4,"cacheWriteTokens":3}}}"""))
        assertEquals(12345L, transcript.contextInfo().atMs)
        assertEquals(15L, transcript.contextInfo().tokens)
        transcript.apply(row("""{"seq":3,"type":"compaction/end","data":{}}"""))
        assertTrue(transcript.contextInfo().compacted)
        assertNull(transcript.contextInfo().atMs)
    }
}
