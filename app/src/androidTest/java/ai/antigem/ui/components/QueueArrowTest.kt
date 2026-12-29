package ai.antigem.ui.components

import ai.antigem.data.agent.queue.*
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.QueuedMessage
import ai.antigem.i18n.L
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Synthetic rows only. No hub, device account or real chat. */
class QueueArrowTest {
    @get:Rule val compose = createComposeRule()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val key = QueueKey(AgentKind.AGY, "chat", "local")
    private val storage = object : QueueStorage {
        override fun settings() = QueueSettings(automatic = false)
        override fun configure(settings: QueueSettings) = Unit
        override suspend fun load() = emptyList<ChatQueue>()
        override suspend fun save(queues: List<ChatQueue>, persist: Boolean) = emptyList<PendingMessage>()
    }

    @After fun close() = scope.cancel()

    @Test fun blockedArrowFollowsTheLiveReasonAndRequiresANewTapToSend() {
        var target = QueueTarget(key, busy = true, available = true, blockedBy = QueueBlock.APPROVAL)
        val deliveries = mutableListOf<QueueDelivery>()
        var reviewed = false
        var retried: QueueKey? = null
        lateinit var manager: MessageQueueManager
        compose.runOnIdle {
            manager = MessageQueueManager(scope, storage, { target }, { _, delivery ->
                deliveries += delivery
                delivery.accepted()
            }, { error("Unexpected storage failure") })
            manager.enqueueIfNeeded("selected", emptyList())
        }
        compose.setContent {
            MaterialTheme {
                manager.view.collectAsState().value?.let { view ->
                    AppQueueCard(manager, view, enabled = true, hasQuestion = false, agentStatus = null,
                        onRetryRead = { retried = it }, onAgentStatus = {},
                        onReviewRequest = { reviewed = true }, onShowAgentQueue = {}, onShowContext = {})
                }
            }
        }
        fun tapBlocked() = compose.onNodeWithContentDescription(L.queue.explainSend("selected")).assertIsEnabled().performClick()
        tapBlocked()
        compose.onNodeWithText(L.queue.reviewRequest).performClick()
        compose.runOnIdle {
            assertTrue(reviewed)
            target = target.copy(available = false, blockedBy = QueueBlock.READ_FAILED)
            manager.refresh()
        }
        tapBlocked()
        compose.onNodeWithText(L.common.retry).performClick()
        compose.runOnIdle { assertEquals(key, retried) }
        tapBlocked()
        val turn = QueueTurn(key.chat, "now")
        compose.runOnIdle {
            target = QueueTarget(key, busy = true, available = true, canSendNow = true, turn = turn, canSteer = true)
            manager.refresh()
        }
        compose.onNodeWithText(L.queue.readyAgain).assertIsDisplayed()
        compose.onNodeWithText(L.queue.backToQueue).performClick()
        compose.runOnIdle { assertTrue(deliveries.isEmpty()) }
        compose.onNodeWithContentDescription(L.queue.agySteerNow("selected")).performClick()
        compose.runOnIdle { assertEquals(turn, deliveries.single().steerTurn) }
    }

    @Test fun nativeNextStepRowOnlyExplainsAndAnEarlyTapUsesTheSelectedId() {
        val sends = mutableListOf<String>()
        val rows = listOf(
            QueuedMessage("pending", "waiting", canDelete = false, isPending = true),
            QueuedMessage("scheduled", "next", canSendNow = false)
        )
        compose.setContent {
            MaterialTheme {
                QueuedMessagesCard(rows, onSendNow = { sends += it }, onDelete = { fail() }, agy = true)
            }
        }
        compose.onNodeWithContentDescription(L.queue.explainSend("next")).assertIsEnabled().performClick()
        compose.onNodeWithText(L.queue.alreadyDelivering).assertIsDisplayed()
        compose.onNodeWithText(L.queue.backToQueue).performClick()
        compose.onNodeWithContentDescription(L.queue.agySteerNow("waiting")).performClick()
        compose.runOnIdle { assertEquals(listOf("pending"), sends) }
    }
}
