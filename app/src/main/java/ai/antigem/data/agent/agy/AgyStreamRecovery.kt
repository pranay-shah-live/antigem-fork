package ai.antigem.data.agent.agy

import ai.antigem.data.remote.services.AgyRpcError
import com.squareup.wire.GrpcStatus
import exa.language_server_pb.AgentStatePageUpdateRequest
import exa.language_server_pb.Slice
import exa.language_server_pb.TrajectoryUpdate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException

/** Each subscription starts with a snapshot. Recalculate its bounds after every disconnect.
 * The sidebar can be behind the stream, or ahead of it if events were missed. */
internal class AgyHistoryRequest(
    val count: Int,
    private val tail: Int,
    executorCount: Int,
    private val cloud: Boolean = false
) {
    var steps = historyPage(count, tail)
        private set
    var executors: Slice? = if (executorCount > 64) Slice(executorCount - 16, executorCount.coerceAtMost(Int.MAX_VALUE - 16) + 16) else Slice(0, 64)
        private set
    private var correctedExecutors = false
    var corrected = false
        private set

    // "initial" bounds also filter future deltas. Only after validating the bounded
    // snapshot, keep its left edge and open the right edge (zero in the hub protocol).
    fun livePage(chat: String, subscriber: String) = AgentStatePageUpdateRequest(
        conversation_id = chat,
        subscriber_id = subscriber,
        step_page_bounds = Slice(start_index = steps.start_index),
        executor_metadatas_page_bounds = executors?.let { Slice(start_index = it.start_index) },
        generator_metadatas_page_bounds = executors?.let { Slice(0, 1) }
    )

    // Older hubs can reject the page update. A clipped subscription still sends
    // total_length and status changes, even though it no longer sends new steps.
    fun clipped(update: TrajectoryUpdate): Boolean {
        val su = update.steps_update
        val meta = update.executor_metadatas_update
        fun outside(bounds: Slice?, total: Int) =
            bounds != null && bounds.end_index_exclusive in 1 until total
        return (su != null && outside(su.page_bounds, su.total_length)) ||
            (executors != null && meta != null && outside(meta.page_bounds, meta.total_length))
    }

    /** Older hubs can reject the metadata bounds. Never remove the step bounds. */
    fun omitMetadataBounds(): Boolean {
        if (executors == null) return false
        executors = null
        return true
    }

    /** True means discard this snapshot and try the corrected slice. Each fallback is finite. */
    fun adjust(total: Int, lastStep: Int, executorTotal: Int, lastExecutor: Int): Boolean {
        if (cloud && total == 0 && count > 0) throw IncompleteCloudHistory()
        if ((total == 0 && count > 0) || lastStep < total - 1) {
            if (!corrected && total > 0) {
                val next = if (total <= tail) Slice(0, total) else historyPage(total, tail)
                corrected = true
                if (next != steps) {
                    steps = next
                    return true
                }
            }
            if (omitMetadataBounds()) return true
            if (cloud) throw IncompleteCloudHistory()
            error("The hub did not return the requested history page")
        }
        if (executors == null || lastExecutor >= executorTotal - 1) return false
        // A long turn can outgrow a previously valid executor hint.
        val exact = Slice((executorTotal - 16).coerceAtLeast(0), executorTotal)
        executors = if (!correctedExecutors && executors != exact) exact else null
        correctedExecutors = true
        return true
    }
}

/** The VM is still restoring the page, or the turn outgrew both bounded reads. */
internal class IncompleteCloudHistory : IOException("Cloud history is still loading")

/** Only the read subscription is retried. A closed stream is not a turn completion. */
internal fun liveReadRetryDelay(failure: Exception?, attempt: Int): Long? {
    val transient = when (failure) {
        null, is IOException, is AgyRpcError.DaemonOffline -> true
        is AgyRpcError.Unauthenticated -> attempt == 0 // the transport just invalidated the token
        is AgyRpcError.ServerError -> when (failure.status) {
            GrpcStatus.CANCELLED, GrpcStatus.DEADLINE_EXCEEDED, GrpcStatus.UNAVAILABLE,
            GrpcStatus.ABORTED, GrpcStatus.INTERNAL, GrpcStatus.UNKNOWN, GrpcStatus.RESOURCE_EXHAUSTED -> true
            else -> false
        }
        else -> false
    }
    return if (transient) (1_000L shl attempt.coerceIn(0, 5)).coerceAtMost(30_000L) else null
}

/** One per open chat. A quiet tool is fine. Require independent evidence of a missed
 * update and probe an unchanged disagreement only once (e.g. background work). */
internal class AgyStreamWatchdog {
    private var lastCloudCheck = -1L
    private var cloudMismatch: Boolean? = null
    private var refreshedCloud: Pair<Int, Boolean>? = null

    /** A non-waking probe can see a different generation of the VM. Require
     * two independent disagreements and never spin on the same stale answer. */
    fun confirmCloudMismatch(steps: Int, running: Boolean, count: Int, probeRunning: Boolean?): Boolean {
        if (count <= 0 || count < steps || probeRunning == null || (count == steps && running == probeRunning)) {
            cloudMismatch = null
            if (count == steps && running == probeRunning) refreshedCloud = null
            return false
        }
        val mismatch = count to probeRunning
        if (cloudMismatch != probeRunning || refreshedCloud == mismatch) {
            cloudMismatch = probeRunning
            return false
        }
        refreshedCloud = mismatch
        cloudMismatch = null
        return true
    }

    /** Both feeds can miss the same cloud update. Probe one step only when
     * expecting work, never on an idle chat or while frames keep arriving. */
    fun shouldCheckCloud(now: Long, silentMs: Long, running: Boolean, pending: Boolean): Boolean {
        if (!pending && !running) return false
        if (silentMs < (if (pending) 10_000L else 30_000L)) return false
        if (lastCloudCheck >= 0 && now - lastCloudCheck < 30_000L) return false
        // Progress since the last probe invalidates the first disagreement.
        if (now - silentMs > lastCloudCheck) cloudMismatch = null
        lastCloudCheck = now
        return true
    }

    private var mismatchSince = -1L
    private var lastProbe = -1L
    private var probedSteps = -1
    private var probedRunning = false

    fun resetTimer() {
        mismatchSince = -1L
    }

    fun shouldRefresh(
        now: Long, silentMs: Long, running: Boolean, steps: Int, summaryRunning: Boolean, summarySteps: Int
    ): Boolean {
        if (running == summaryRunning && steps >= summarySteps) {
            resetTimer()
            probedSteps = -1
            return false
        }
        if (silentMs < 5_000L || (probedRunning == summaryRunning && summarySteps == probedSteps)) {
            resetTimer()
            return false
        }
        if (mismatchSince < 0) mismatchSince = now
        if (now - mismatchSince < 4_000L || (lastProbe >= 0 && now - lastProbe < 20_000L)) return false
        lastProbe = now
        probedSteps = summarySteps
        probedRunning = summaryRunning
        resetTimer()
        return true
    }
}

/** Keep automatic delivery paused until the new page arrives. A routine resume
 * read does not mean the write connection failed or require a reconnect banner. */
internal class AgyReadRecovery {
    private val refreshing = MutableStateFlow(false)
    private val retrying = MutableStateFlow(false)
    val refreshingRead = refreshing.asStateFlow()
    val isReconnecting = retrying.asStateFlow()

    fun beginRefresh(): Boolean {
        if (retrying.value || refreshing.value) return false
        refreshing.value = true
        return true
    }

    fun retry() {
        retrying.value = true
        refreshing.value = false
    }

    fun finish() {
        refreshing.value = false
        retrying.value = false
    }
}

/** Main-thread state for one selected chat. A surviving ViewModel can outlive its Activity.
 * A foreground event is consumed once, including when the two chat windows share it. */
internal class AgyResumeGuard {
    private var hiddenAt: Long? = null
    private var progressAt: Long? = null
    var lastAbsenceMs: Long? = null
        private set

    fun hidden(now: Long) {
        hiddenAt = now
    }

    fun progressed(now: Long) {
        progressAt = now
    }

    fun resumed(now: Long): Boolean {
        lastAbsenceMs = hiddenAt?.let { now - it }
        val left = hiddenAt ?: return false
        hiddenAt = null
        if (now - left < 15_000L) return false
        // Live frames still arriving as the window opens already cover the gap.
        return progressAt?.let { now - it >= 5_000L } ?: true
    }
}
