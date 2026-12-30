package ai.antigem.data.agent.codex

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CodexQueueActionsTest {
    @Test fun tapsBeforeAndDuringTheRpcShareOneReservation() = runTest {
        val actions = CodexQueueActions()
        val worker = StandardTestDispatcher(testScheduler)
        val response = CompletableDeferred<Unit>()
        val calls = mutableListOf<String>()
        actions.launchOnce(this, worker, "chat", "item") {
            calls += "first"
            response.await()
        }
        actions.launchOnce(this, worker, "chat", "item") { calls += "double tap" }
        runCurrent()
        actions.launchOnce(this, worker, "chat", "item") { calls += "delete during send" }
        actions.launchOnce(this, worker, "other", "item") { calls += "other chat" }
        actions.launchOnce(this, worker, "chat", "second") { calls += "other item" }
        runCurrent()
        assertEquals(listOf("first", "other chat", "other item"), calls)
        response.complete(Unit)
        runCurrent()
        actions.launchOnce(this, worker, "chat", "item") { calls += "retry" }
        runCurrent()
        assertEquals("retry", calls.last())
    }

    @Test fun cancellationBeforeStartupReleasesTheRow() = runTest {
        val actions = CodexQueueActions()
        val worker = StandardTestDispatcher(testScheduler)
        val job = Job()
        var attempts = 0
        actions.launchOnce(CoroutineScope(job), worker, "chat", "item") { error("cancelled") }
        job.cancel()
        runCurrent()
        actions.launchOnce(this, worker, "chat", "item") { attempts++ }
        runCurrent()
        assertEquals(1, attempts)
    }
}
