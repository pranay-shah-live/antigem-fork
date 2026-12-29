package ai.antigem.ui.chat

import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.MessageRole
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Replay the order of the loading and message flows on a cold cloud reopen.
 * Uses only synthetic rows. No hub, login or agent is needed. */
class CloudTailTest {
    private val chat = UUID.randomUUID().toString()
    private val history = listOf(
        ChatMessage("old", chat, MessageRole.USER, "first", stepIndex = 0),
        ChatMessage("reply", chat, MessageRole.ASSISTANT, "answer", stepIndex = 1)
    )
    private val pending = listOf(
        ChatMessage("local_next", chat, MessageRole.USER, "next", clientMessageId = "next"),
        ChatMessage("pending_next", chat, MessageRole.ASSISTANT, "", isStreaming = true)
    )

    private fun pick(rows: List<ChatMessage>, loading: Boolean, retry: Boolean = false) =
        ChatTails.pick(chat, AgentKind.AGY, rows, loading, cloud = true, keepForRetry = retry)

    private fun leave() { ChatTails.pick(null, null, emptyList(), false) }
    private fun onMain(action: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(action)

    private fun withCache(check: () -> Unit) {
        try {
            onMain {
                pick(history, loading = false)
                leave()
                assertEquals(history, pick(emptyList(), loading = true))
            }
            check()
        } finally {
            onMain {
                ChatTails.forget(chat)
                leave()
            }
        }
    }

    @Test fun loadingEndsBeforeIndexedMessagesWithoutDroppingEarlierRows() = withCache {
        onMain {
            assertEquals(history + pending, pick(pending, loading = true))
            assertEquals(history + pending, pick(pending, loading = false))
            assertTrue(ChatTails.isShowing(chat))
            val confirmed = pending.first().copy(id = "server", stepIndex = 2)
            assertEquals(history + confirmed, pick(history + confirmed, loading = false))
            assertFalse(ChatTails.isShowing(chat))
        }
    }

    @Test fun failedReadKeepsCachePastGraceButConfirmedEmptyChatReleasesIt() = withCache {
        onMain { pick(emptyList(), loading = false, retry = true) }
        SystemClock.sleep(1_000L) // past the ordinary 800 ms handover grace, off Main
        onMain {
            assertEquals(history, pick(emptyList(), loading = false, retry = true))
            assertFalse(ChatTails.awaitingAgent(chat))
            assertTrue(pick(emptyList(), loading = false).isEmpty())
            assertFalse(ChatTails.isShowing(chat))
        }
    }
}
