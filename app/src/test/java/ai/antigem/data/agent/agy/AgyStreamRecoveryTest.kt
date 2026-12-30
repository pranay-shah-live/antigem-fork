package ai.antigem.data.agent.agy

import ai.antigem.data.remote.services.AgyRpcError
import com.squareup.wire.GrpcStatus
import exa.language_server_pb.ExecutorMetadatasUpdate
import exa.language_server_pb.Slice
import exa.language_server_pb.StepsUpdate
import exa.language_server_pb.TrajectoryUpdate
import java.io.IOException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgyStreamRecoveryTest {
    @Test fun liveSubscriptionFollowsNewStepsWithoutFetchingTheOlderPrefix() {
        for (count in listOf(0, 120, 160, 161, 500, 50_000)) {
            val page = AgyHistoryRequest(count, 120, 100)
            val bounds = page.steps
            val live = page.livePage("chat", "reader")
            assertEquals("chat", live.conversation_id)
            assertEquals("reader", live.subscriber_id)
            assertEquals(Slice(bounds.start_index, 0), live.step_page_bounds)
            assertEquals(Slice(84, 0), live.executor_metadatas_page_bounds)
            assertEquals(Slice(0, 1), live.generator_metadatas_page_bounds)
            assertEquals(bounds, page.steps)
            val end = bounds.end_index_exclusive
            fun clipped(total: Int, slice: Slice?) = page.clipped(TrajectoryUpdate(
                steps_update = StepsUpdate(total_length = total, page_bounds = slice)))
            assertFalse(clipped(end, bounds))
            // The live hub emits an empty delta with the real total at the first excluded step.
            assertTrue(clipped(end + 1, bounds))
            assertFalse(clipped(end + 100, live.step_page_bounds))
            assertTrue(page.clipped(TrajectoryUpdate(executor_metadatas_update =
                ExecutorMetadatasUpdate(total_length = 117, page_bounds = page.executors))))
        }
    }

    @Test fun correctedAndLegacyReadsKeepTheirOwnBounds() {
        val page = AgyHistoryRequest(0, 120, 0)
        assertTrue(page.adjust(500, 159, 0, -1))
        assertTrue(page.omitMetadataBounds())
        val live = page.livePage("chat", "second")
        assertEquals(Slice(380, 0), live.step_page_bounds)
        assertNull(live.executor_metadatas_page_bounds)
        assertNull(live.generator_metadatas_page_bounds)
    }

    @Test fun resumeAfterSilenceRequestsOneSnapshotEvenIfBothStreamsLookActive() {
        val guard = AgyResumeGuard()
        assertFalse(guard.resumed(1_000))
        guard.progressed(2_000)
        guard.hidden(3_000)
        assertTrue(guard.resumed(123_000))
        assertFalse(guard.resumed(123_001))
    }

    @Test fun shortOverlayOrCurrentLiveFramesDoNotReopenThePage() {
        val guard = AgyResumeGuard()
        guard.hidden(1_000)
        assertFalse(guard.resumed(4_000))
        guard.hidden(5_000)
        guard.progressed(64_500)
        assertFalse(guard.resumed(65_000))
        guard.hidden(66_000)
        guard.progressed(70_000)
        assertTrue(guard.resumed(126_000))
    }

    @Test fun foregroundChecksDoNotImplyAConnectionFailure() {
        for (away in listOf(3_000L, 14_000L, 15_000L, 120_000L)) {
            for (recentFrame in listOf(false, true)) {
                val guard = AgyResumeGuard()
                val recovery = AgyReadRecovery()
                guard.hidden(1_000)
                if (recentFrame) guard.progressed(1_000 + away - 100)
                if (guard.resumed(1_000 + away)) assertTrue(recovery.beginRefresh())
                assertEquals(away, guard.lastAbsenceMs)
                assertFalse(guard.resumed(1_001 + away))
                assertEquals(away >= 15_000 && !recentFrame, recovery.refreshingRead.value)
                assertFalse(recovery.isReconnecting.value)
                if (recovery.refreshingRead.value) assertFalse(recovery.beginRefresh())
                recovery.finish()
                assertFalse(recovery.refreshingRead.value)
                assertFalse(recovery.isReconnecting.value)
            }
        }
    }

    @Test fun lostReadEscalatesASilentRefreshAndCannotBeHiddenByAnotherResume() {
        val recovery = AgyReadRecovery()
        assertTrue(recovery.beginRefresh())
        recovery.retry()
        assertTrue(recovery.isReconnecting.value)
        assertFalse(recovery.refreshingRead.value)
        assertFalse(recovery.beginRefresh())
        recovery.finish()
        assertFalse(recovery.isReconnecting.value)
        assertTrue(recovery.beginRefresh())
        recovery.finish()
        assertFalse(recovery.refreshingRead.value)
    }

    @Test fun disconnectsBackOffAndStayCapped() {
        assertEquals(listOf(1000L, 2000L, 4000L, 8000L, 16000L, 30000L, 30000L),
            (0..6).map { liveReadRetryDelay(null, it) })
        assertEquals(1000L, liveReadRetryDelay(IOException(), 0))
        assertEquals(30000L, liveReadRetryDelay(AgyRpcError.DaemonOffline(), 100))
        assertEquals(2000L, liveReadRetryDelay(AgyRpcError.ServerError(GrpcStatus.UNAVAILABLE, "overflow"), 1))
    }

    @Test fun cancellationAndPermanentErrorsDoNotReopen() {
        assertNull(liveReadRetryDelay(CancellationException(), 0))
        assertNull(liveReadRetryDelay(AgyRpcError.ServerError(GrpcStatus.NOT_FOUND, "deleted"), 0))
        assertNull(liveReadRetryDelay(AgyRpcError.ServerError(GrpcStatus.PERMISSION_DENIED, "denied"), 0))
        assertEquals(1000L, liveReadRetryDelay(AgyRpcError.Unauthenticated(), 0))
        assertNull(liveReadRetryDelay(AgyRpcError.Unauthenticated(), 1))
    }

    @Test fun longTurnOutgrowsBothHintsButRetriesStayPaged() {
        for (tail in listOf(120, 270)) {
            val page = AgyHistoryRequest(1000, tail, 80)
            assertTrue(page.adjust(50_000, 1039, 500, 95))
            assertEquals(50_000 - tail, page.steps.start_index)
            assertEquals(50_040, page.steps.end_index_exclusive)
            assertTrue(page.adjust(50_000, 49_999, 500, 95))
            assertEquals(484, page.executors?.start_index)
            assertFalse(page.adjust(50_000, 49_999, 500, 499))
            assertTrue(page.omitMetadataBounds())
            assertFalse(page.omitMetadataBounds())
            assertEquals(50_000 - tail, page.steps.start_index)
        }
    }

    @Test fun compatibilityFallbackCannotLoopOrRemoveStepBounds() {
        val page = AgyHistoryRequest(10_000, 120, 0)
        assertTrue(page.adjust(25, -1, 0, -1))
        assertEquals(25, page.steps.end_index_exclusive)
        assertTrue(page.adjust(25, -1, 0, -1))
        assertTrue(runCatching { page.adjust(25, -1, 0, -1) }.exceptionOrNull() is IllegalStateException)
        assertEquals(25, page.steps.end_index_exclusive)
        assertFalse(AgyHistoryRequest(0, 120, 0).adjust(0, -1, 0, -1))
    }

    @Test fun cloudChecksAreBoundedAndRequireWorkOrAPendingSend() {
        val watch = AgyStreamWatchdog()
        assertFalse(watch.shouldCheckCloud(60_000L, 60_000L, running = false, pending = false))
        assertFalse(watch.shouldCheckCloud(61_000L, 9_000L, running = false, pending = true))
        assertTrue(watch.shouldCheckCloud(62_000L, 10_000L, running = false, pending = true))
        assertFalse(watch.shouldCheckCloud(63_000L, 11_000L, running = false, pending = true))
        assertFalse(watch.shouldCheckCloud(92_000L, 1_000L, running = true, pending = false))
        assertTrue(watch.shouldCheckCloud(122_000L, 31_000L, running = true, pending = false))
    }

    @Test fun quietBuildAndIdleChatDoNotCauseReads() {
        for (running in listOf(true, false)) {
            val watch = AgyStreamWatchdog()
            for (now in listOf(5_000L, 60_000L, 600_000L)) {
                assertFalse(watch.shouldRefresh(now, now, running, 99, running, 99))
                assertFalse(watch.shouldRefresh(now, now, running, 99, running, 98))
            }
        }
    }

    @Test fun aSustainedMismatchInEitherDirectionOrMissingStepsTriggersOneRead() {
        for (running in listOf(true, false)) {
            for (statusMismatch in listOf(true, false)) {
                val watch = AgyStreamWatchdog()
                val summaryRunning = if (statusMismatch) !running else running
                val count = if (statusMismatch) 50 else 51
                fun checkAt(now: Long, silent: Long = now, steps: Int = count) =
                    watch.shouldRefresh(now, silent, running, 50, summaryRunning, steps)

                assertFalse(checkAt(5_000))
                assertFalse(checkAt(9_000, silent = 500))
                assertFalse(checkAt(14_000))
                assertTrue(checkAt(18_000))
                assertFalse(checkAt(30_000))
                assertFalse(checkAt(80_000))
                assertFalse(checkAt(81_000, steps = count + 1))
                assertTrue(checkAt(85_000, steps = count + 2))
            }
        }
    }

    @Test fun cloudHistoryCanWakeEmptyOrGrowAgainAfterCorrectingTheBounds() {
        val page = AgyHistoryRequest(500, 120, 0, cloud = true)
        val empty = runCatching { page.adjust(0, -1, 0, -1) }.exceptionOrNull()
        assertTrue(empty is IncompleteCloudHistory)
        assertEquals(1_000L, liveReadRetryDelay(empty as Exception, 0))
        assertFalse(page.corrected)
        assertFalse(page.adjust(500, 499, 0, -1))
        assertTrue(page.adjust(800, 539, 0, -1))
        assertTrue(page.adjust(900, 839, 0, -1))
        val growing = runCatching { page.adjust(990, 839, 0, -1) }.exceptionOrNull()
        assertTrue(growing is IncompleteCloudHistory)
        assertEquals(8_000L, liveReadRetryDelay(growing as Exception, 3))
        assertFalse(AgyHistoryRequest(990, 120, 0, cloud = true).adjust(990, 989, 0, -1))
    }

    @Test fun oneColdProbeCannotTearDownAHealthyReaderOrCauseARefreshLoop() {
        val dog = AgyStreamWatchdog()
        fun check(count: Int, running: Boolean?) = dog.confirmCloudMismatch(42, true, count, running)
        assertFalse(check(0, false))
        assertFalse(check(42, false))
        assertFalse(check(42, true))
        assertFalse(check(43, true))
        assertFalse(check(0, null))
        assertFalse(check(43, true))
        assertTrue(check(44, true))
        repeat(5) { assertFalse(check(44, true)) }
        assertFalse(check(42, true))
        assertFalse(check(42, false))
        assertTrue(check(42, false))
    }

    @Test fun newLiveFramesInvalidateEarlierColdProbeEvidence() {
        val watch = AgyStreamWatchdog()
        assertTrue(watch.shouldCheckCloud(35_000, 35_000, running = true, pending = false))
        assertFalse(watch.confirmCloudMismatch(12, true, 12, false))
        // New live content came at 40 seconds, after the first disagreement.
        assertTrue(watch.shouldCheckCloud(72_000, 32_000, running = true, pending = false))
        assertFalse(watch.confirmCloudMismatch(13, true, 13, false))
        assertTrue(watch.shouldCheckCloud(104_000, 64_000, running = true, pending = false))
        assertTrue(watch.confirmCloudMismatch(13, true, 13, false))
    }
}
