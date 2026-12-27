package ai.antigem.data.agent.codex

import ai.antigem.domain.model.AgentKind
import ai.antigem.ui.chat.withoutHiddenChats
import ai.antigem.ui.drawer.HistoryFilter
import ai.antigem.ui.drawer.HistoryInput
import ai.antigem.ui.drawer.HistoryOptions
import ai.antigem.ui.drawer.HistoryRow
import ai.antigem.ui.drawer.HistorySnapshot
import ai.antigem.ui.drawer.HistorySource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test

class CodexSubagentsTest {
    private fun json(text: String) = Json.parseToJsonElement(text).jsonObject
    private fun thread(text: String) = requireNotNull(codexConversation(json(text), false))
    private val root = thread("""{"id":"main","name":"Chat","cwd":"/project","source":"appServer"}""")
    private val child = thread("""{"id":"worker","parentThreadId":"main","agentNickname":"Atlas","agentRole":"explorer"}""")
    private val nested = thread("""{"id":"deep","source":{"subAgent":{"thread_spawn":{
        "parent_thread_id":"worker","agent_nickname":"Iris","agent_role":"worker","depth":2}}}}""")

    @Test fun bothThreadShapesKeepTheActualParent() {
        assertEquals("main", child.parentConversationId)
        assertEquals("Atlas", child.subagentRole)
        assertEquals("explorer", child.subagentTypeName)
        assertEquals("worker", nested.parentConversationId)
        assertEquals("Iris", nested.subagentRole)
        assertEquals(2, nested.nestingDepth)
        val other = thread("""{"id":"c","parentThreadId":"","source":{"subAgent":{
            "threadSpawn":{"parentThreadId":"main","agentPath":"/root/check"}}}}""")
        assertEquals("main", other.parentConversationId)
        assertEquals("check", other.subagentRole)
        assertNull(thread("""{"id":"copy","sessionId":"main","forkedFromId":"main"}""").parentConversationId)
        assertNull(codexConversation(json("""{"id":"review","source":{"subAgent":"review"}}"""), false))
        assertNull(codexConversation(json("""{"id":"compact","source":{"subAgent":"compact"}}"""), false))
        assertNull(codexConversation(json("""{"id":"title","ephemeral":true}"""), false))
    }

    @Test fun creationEventsAndLaterListPagesProduceOneExpandableChild() {
        val index = CodexSubagents()
        val activity = json("""{"type":"subAgentActivity","kind":"started","agentThreadId":"worker","agentPath":"/root/research"}""")
        val spawn = codexSpawns("main", activity).single()
        assertEquals(true, spawn.active)
        assertTrue(index.discover("main", spawn, 10))
        assertFalse(index.discover("main", spawn, 11))
        val live = index.merge(listOf(root))
        assertEquals("research", live.last().subagentRole)
        val collapsed = HistorySnapshot.build(HistoryInput(live))
        assertEquals(1, (collapsed.rows["main"] as HistoryRow.Session).children)
        assertNull(collapsed.rows["worker"])
        index.remember(child)
        index.remember(nested)
        val rows = index.merge(listOf(root, child, child))
        assertEquals(3, rows.size)
        val options = HistoryOptions(parents = setOf("main", "worker"),
            filter = HistoryFilter(source = HistorySource.Agent(AgentKind.CODEX), folder = "/project"))
        val expanded = HistorySnapshot.build(HistoryInput(rows, options = options), collapsed)
        assertEquals("Atlas", (expanded.rows["worker"] as HistoryRow.Session).chat.subagentRole)
        assertEquals(2, (expanded.rows["deep"] as HistoryRow.Session).depth)
        assertEquals(listOf("worker", "main"), expanded.navigation.ancestors("deep"))
        assertEquals(3, index.merge(listOf(root)).size)
        assertEquals(3, index.merge(emptyList(), selected = root).size)
        assertTrue(rows.withoutHiddenChats(setOf("main")).isEmpty())
    }

    @Test fun onlyTheSenderCanClaimSpawnReceivers() {
        val item = json("""{"type":"collabAgentToolCall","id":"task","tool":"spawnAgent","status":"completed",
            "senderThreadId":"main","receiverThreadIds":["worker","main","worker"],
            "agentsStates":{"worker":{"status":"running"}}}""")
        assertEquals(listOf(CodexSpawn("worker", null, true)), codexSpawns("main", item))
        assertTrue(codexSpawns("copy", item).isEmpty())
        for (tool in listOf("wait", "sendInput", "listAgents", "closeAgent")) {
            assertTrue(codexSpawns("main", json("""{"type":"collabAgentToolCall","tool":"$tool","receiverThreadIds":["other"]}""")).isEmpty())
        }
        val transcript = CodexTranscript("main")
        transcript.apply("item/completed", buildJsonObject { put("turnId", "turn"); put("item", item) })
        val card = transcript.toChatMessages("main", emptySet(), null).single().toolCalls.single()
        assertEquals("worker", card.linkedConversationId)
    }

    @Test fun historyFiltersUnrelatedThreadsAndRemovalCannotBeUndoneByReplay() {
        val index = CodexSubagents()
        val unrelated = child.copy(id = "other", parentConversationId = "outside")
        val family = CodexSubagents.descendants(root.id, listOf(nested, unrelated, child))
        assertEquals(listOf(child, nested), family)
        family.forEach { index.remember(it) }
        assertFalse(index.remember(root.copy(parentConversationId = "deep")))
        index.archive(child.id, true)
        val archived = index.merge(listOf(root))
        assertEquals(1, HistorySnapshot.build(HistoryInput(archived)).count)
        assertEquals(setOf("worker", "deep"), index.forget("worker"))
        assertFalse(index.remember(child))
        assertEquals(listOf(root), index.merge(listOf(root, child, nested)))
        index.clear()
        assertTrue(index.remember(child))
    }
}
