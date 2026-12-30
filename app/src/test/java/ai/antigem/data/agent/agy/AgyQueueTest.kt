package ai.antigem.data.agent.agy

import ai.antigem.data.agent.queue.QueueTurn
import ai.antigem.domain.chat.TrajectoryEngine
import ai.antigem.domain.chat.TrajectoryProcessor.QueuedEntry
import exa.language_server_pb.*
import exa.language_server_pb.MessageDeliveryStrategy.MESSAGE_DELIVERY_STRATEGY_NEXT_INVOCATION as NEXT
import exa.language_server_pb.MessageDeliveryStrategy.MESSAGE_DELIVERY_STRATEGY_WHEN_IDLE as IDLE
import org.junit.Assert.*
import org.junit.Test

class AgyQueueTest {
    @Test fun handoffShowsOnlyOneCopyWhenTheStreamBeatsTheDeleteResponse() {
        val handoff = QueueHandoff("original", "client_msg:new")
        assertNull(handoff.replacedId(setOf("client_msg:other")) { false })
        assertEquals("original", handoff.replacedId(setOf("client_msg:new")) { false })
        assertEquals("original", handoff.replacedId(emptySet()) { it == "client_msg:new" })
    }

    @Test fun onlyTheManualSteerBypassesTheNormalWaitForIdle() {
        assertEquals(NEXT, agyDeliveryStrategy(queued = false, steer = null))
        assertEquals(IDLE, agyDeliveryStrategy(queued = true, steer = null))
        assertEquals(NEXT, agyDeliveryStrategy(queued = true, steer = QueueTurn("chat", "turn")))
    }

    @Test fun anEarlyTapFollowsTheClientIdEvenWhenTheHubOmitsTags() {
        val media = Media(uri = "artifact://sample", mime_type = "image/png")
        val command = TextOrScopeItem(item = ContextScopeItem(
            slash_command = SlashCommandScopeItem(info = SlashCommandInfo(name = "goal"))
        ))
        fun message(id: String, client: String): AgentMessage {
            val input = CortexStepUserInput(
                client_message_id = client, media = listOf(media),
                items = listOf(command, TextOrScopeItem(text = "same text"))
            )
            return AgentMessage(id = id, delivery_strategy = IDLE,
                step_payload = Step.ADAPTER.encodeByteString(Step(user_input = input)))
        }
        val engine = TrajectoryEngine()
        engine.ingestAgentStateUpdate(AgentStateUpdate(conversation_id = "chat",
            pending_agent_messages_update = PendingAgentMessagesUpdate(
                indices = listOf(0, 1), total_length = 2,
                pending_agent_messages = listOf(message("a", "other"), message("b", "mine"))
            )))
        val rows = engine.queuedMessages()
        val chosen = rows.promotable("client_msg:mine", true, engine::hasSeenClientTag)!!
        assertEquals("b", chosen.id)
        assertEquals(listOf(command), chosen.commandItems)
        assertEquals("same text", chosen.plainText)
        assertEquals(listOf(media), chosen.media)
        assertEquals("a", rows.promotable("a", false, engine::hasSeenClientTag)?.id)
    }

    @Test fun missingAmbiguousOrAlreadyDeliveredRowsAreNeverResent() {
        val tag = "client_msg:mine"
        val item = QueuedEntry("server", "again", emptyList(), IDLE, listOf(tag))
        assertNull(listOf(item).promotable("missing", false) { false })
        assertNull(listOf(item).promotable("again", true) { false })
        assertNull(listOf(item, item.copy(id = "other")).promotable(tag, true) { false })
        assertNull(listOf(item).promotable("server", false) { it == tag })
        assertNull(listOf(item.copy(deliveryStrategy = NEXT)).promotable("server", false) { false })
        assertNull(listOf(item.copy(deliveryStrategy = NEXT)).promotable(tag, true) { false })
    }
}
