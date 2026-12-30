package ai.antigem.data.jarvis

import ai.antigem.data.jarvis.JarvisTasks.State
import ai.antigem.data.remote.PromptExpansion
import ai.antigem.domain.chat.TrajectoryProcessor
import exa.language_server_pb.AgentStateUpdate
import exa.language_server_pb.CascadeRunStatus
import exa.language_server_pb.CortexStepStatus
import exa.language_server_pb.CortexStepType
import exa.language_server_pb.Slice
import exa.language_server_pb.Step
import exa.language_server_pb.StepsUpdate
import exa.language_server_pb.StopReason
import java.security.MessageDigest

/** Persist the identity of a send, never another copy of its hidden prompt. A negative
 * baseline means history was unavailable: only the explicit echo is trustworthy. */
data class AgyTaskTurn(val clientId: String, val baseline: Int, val promptDigest: String, val cloud: Boolean) {
    companion object {
        private const val CLOUD_START_GRACE_MS = 120_000L

        fun digest(text: String): String = MessageDigest.getInstance("SHA-256")
            .digest(PromptExpansion.collapse(text).trim().toByteArray()).joinToString("") { "%02x".format(it) }
    }

    /** Elapsed time can warn about a silent task, but can never prove a send finished. */
    internal fun state(
        observation: AgyTaskObservation?, quietMs: Long, stallMs: Long, previous: State = State.STARTING
    ): State = when {
        observation?.error != null -> State.FAILED
        observation?.answer != null -> State.DONE
        observation?.waiting == true -> State.NEEDS_APPROVAL
        observation == null && previous == State.NEEDS_APPROVAL -> previous
        stallMs > 0 && quietMs >= stallMs && (observation != null || previous != State.STARTING ||
            !cloud || quietMs >= CLOUD_START_GRACE_MS) -> State.STALLED
        observation == null -> previous
        observation.running -> State.RUNNING
        else -> State.STARTING // idle echo alone is not an answer, even after a long wake-up
    }

    internal fun observe(frame: AgentStateUpdate): AgyTaskObservation? =
        AgyTaskWindow().observe(this, frame)?.takeUnless { it.more }

    internal fun promptOffset(page: StepsUpdate, start: Int): Int? {
        val tagged = page.steps.indexOfFirst { step ->
            val input = step.user_input ?: return@indexOfFirst false
            input.client_message_id == clientId || "client_msg:$clientId" in input.tags
        }
        if (tagged >= 0) return tagged
        if (baseline < 0 || start > baseline) return null
        return page.steps.indices.singleOrNull { i ->
            if (start + i < baseline) return@singleOrNull false
            val input = page.steps[i].user_input ?: return@singleOrNull false
            input.client_message_id.isBlank() && input.tags.none { it.startsWith("client_msg:") } &&
                digest(TrajectoryProcessor.extractUserText(input)) == promptDigest
        }
    }
}

internal data class AgyTaskObservation(
    val promptIndex: Int,
    val signature: String,
    val running: Boolean,
    val waiting: Boolean,
    val answer: String? = null,
    val error: String? = null,
    val more: Boolean = false
)

internal fun StepsUpdate.pageStart(): Int? {
    if (steps.isEmpty()) return null
    val start = indices.firstOrNull() ?: page_bounds?.start_index ?: 0
    if (start < 0 || start > total_length - steps.size) return null
    if (indices.isNotEmpty() && (indices.size != steps.size || indices.indices.any { indices[it] != start + it })) return null
    return start
}

/** A shifted snapshot can contain older edits before a contiguous page.
 * Only a suffix that includes the prompt or the next verified index is useful. */
private fun StepsUpdate.contiguousSuffix(): StepsUpdate? {
    if (indices.isEmpty()) return this
    if (indices.size != steps.size) return null
    var from = 0
    for (i in 1 until indices.size) {
        if (indices[i] <= indices[i - 1]) return null
        if (indices[i] != indices[i - 1] + 1) from = i
    }
    return if (from == 0) this else copy(steps = steps.drop(from), indices = indices.drop(from))
}

/** One cursor per send. Advance only across a gap-free run of steps starting
 * at the verified prompt. Retain no tool output or page between polls. A new process
 * verifies the persisted prompt again before it can use a later answer. */
internal class AgyTaskWindow {
    private companion object { const val PAGE = 64 }
    private var searchEnd: Int? = null
    private var prompt = -1
    private var next = -1
    private var trajectoryId = ""
    private var prefixResult: Result? = null

    fun bounds(baseline: Int, count: Int): Slice {
        val search = searchEnd
        val start = when {
            next >= 0 -> next
            search != null -> (search - PAGE).coerceAtLeast(baseline.coerceAtLeast(0))
            baseline >= 0 -> baseline
            else -> (count - PAGE).coerceAtLeast(0)
        }
        return Slice(start, start.coerceAtMost(Int.MAX_VALUE - PAGE) + PAGE)
    }

    /** Catch up on the next tick only if the next request actually moves.
     * A repeated clipped page or stalled approval backs off like any other read. */
    fun pollDelay(cloud: Boolean, requested: Slice, baseline: Int, misses: Int): Long = when {
        !cloud -> 0L
        (next >= 0 || searchEnd != null) && bounds(baseline, 0) != requested && misses < 8 -> 0L
        misses > 1 -> 30_000L
        else -> 15_000L
    }

    private fun reset() {
        next = -1
        prompt = -1
        prefixResult = null
        searchEnd = null
    }

    /** A cold send may have no baseline. Locate the echo from the newest page
     * backwards, including when the initial sidebar count was zero. */
    fun seek(frame: AgentStateUpdate) {
        val page = frame.main_trajectory_update?.steps_update ?: return
        val start = page.pageStart() ?: return
        val end = start + page.steps.size
        searchEnd = when {
            searchEnd == null && end < page.total_length -> {
                // A turn header is a paging hint only. The input still has to match.
                val latest = frame.turns_update?.turns?.lastOrNull()?.start_step_index
                if (latest != null && latest in end until page.total_length) {
                    latest.coerceAtMost(Int.MAX_VALUE - PAGE) + PAGE
                } else page.total_length
            }
            start > 0 -> start
            else -> null
        }
    }

    fun observe(turn: AgyTaskTurn, frame: AgentStateUpdate): AgyTaskObservation? {
        val trajectory = frame.main_trajectory_update ?: return null
        val page = trajectory.steps_update?.contiguousSuffix() ?: return null
        val start = page.pageStart() ?: run {
            // A clipped or stale count must not trap the cursor beyond the end.
            if (page.total_length in 1..next) reset()
            return null
        }
        val steps = page.steps
        val end = start + steps.size
        if (frame.trajectory_id.isNotBlank()) {
            if (trajectoryId.isNotBlank() && frame.trajectory_id != trajectoryId) reset()
            trajectoryId = frame.trajectory_id
        }
        val from = if (next >= 0 && start > prompt) {
            if (next !in start until end) {
                reset()
                return null
            }
            next - start
        } else {
            if (next >= 0) reset()
            val offset = turn.promptOffset(page, start)
            if (offset == null) {
                if (turn.baseline < 0 || start > turn.baseline || end < page.total_length) seek(frame)
                return null
            }
            searchEnd = null
            prompt = start + offset
            offset + 1
        }
        val until = (from until steps.size).firstOrNull {
            steps[it].user_input != null || steps[it].type == CortexStepType.CORTEX_STEP_TYPE_USER_INPUT
        } ?: steps.size
        val current = until == steps.size
        val more = current && end < page.total_length
        val chunk = steps.subList(from, until)
        val waiting = current && ((!more && trajectory.waiting_steps.isNotEmpty()) || chunk.any {
            it.status == CortexStepStatus.CORTEX_STEP_STATUS_WAITING ||
                (it.requested_interaction != null && it.status != CortexStepStatus.CORTEX_STEP_STATUS_DONE)
        })
        val running = current && (frame.status == CascadeRunStatus.CASCADE_RUN_STATUS_RUNNING ||
            frame.status == CascadeRunStatus.CASCADE_RUN_STATUS_BUSY || frame.status == CascadeRunStatus.CASCADE_RUN_STATUS_CANCELING)
        val idle = !current || frame.fully_idle || frame.status == CascadeRunStatus.CASCADE_RUN_STATUS_IDLE
        // Hash only this bounded window. In-place changes to a tool count as progress.
        val recent = chunk.subList((chunk.size - PAGE).coerceAtLeast(0), chunk.size)
        val signature = "$prompt:${start + until}:${recent.hashCode()}:$running:$waiting"
        val progress = AgyTaskObservation(prompt, signature, running, waiting, more = more)
        if (more) {
            // A background command can still be marked running hundreds of
            // steps later. Follow the turn past it, but never skip an approval.
            if (!waiting) {
                prefixResult = result(chunk) ?: prefixResult
                next = end
            }
            return progress
        }
        if (running || waiting || !idle) return progress
        val final = result(chunk) ?: prefixResult ?: return progress
        return progress.copy(answer = final.answer, error = final.error)
    }

    private fun Step.active() = status == CortexStepStatus.CORTEX_STEP_STATUS_GENERATING ||
        status == CortexStepStatus.CORTEX_STEP_STATUS_RUNNING || status == CortexStepStatus.CORTEX_STEP_STATUS_WAITING ||
        status == CortexStepStatus.CORTEX_STEP_STATUS_PENDING || status == CortexStepStatus.CORTEX_STEP_STATUS_QUEUED

    private data class Result(val answer: String? = null, val error: String? = null)

    /** Ignore trailing bookkeeping and completed tools, but never cross an error
     * or publish planner commentary, partial text, or an unfinished response. */
    private fun result(steps: List<Step>): Result? {
        for (step in steps.asReversed()) {
            if (step.type == CortexStepType.CORTEX_STEP_TYPE_CHECKPOINT || step.checkpoint != null ||
                TrajectoryProcessor.isInternalStep(step)) continue
            val response = step.planner_response
            if (step.error_message != null || step.status == CortexStepStatus.CORTEX_STEP_STATUS_ERROR ||
                step.status == CortexStepStatus.CORTEX_STEP_STATUS_CANCELED ||
                step.status == CortexStepStatus.CORTEX_STEP_STATUS_INTERRUPTED ||
                response?.stop_reason == StopReason.STOP_REASON_ERROR) {
                val error = step.error_message?.error ?: step.error
                return Result(error = error?.user_error_message?.takeIf { it.isNotBlank() }
                    ?: error?.short_error?.takeIf { it.isNotBlank() } ?: "Antigravity stopped before replying.")
            }
            if (step.active()) return Result()
            if (step.status != CortexStepStatus.CORTEX_STEP_STATUS_DONE) continue
            if (response?.stop_reason == StopReason.STOP_REASON_PARTIAL ||
                response?.stop_reason == StopReason.STOP_REASON_INCOMPLETE) return Result()
            if (response != null && (response.tool_calls.isNotEmpty() ||
                    response.stop_reason == StopReason.STOP_REASON_FUNCTION_CALL)) continue
            val answer = JarvisText.report(response?.response ?: step.notify_user?.notification_content)
            if (answer.isNotBlank()) return Result(answer = answer)
        }
        return null
    }
}

/** Builds before beta.9 saved the time after the send returned, not a client ID.
 * A unique nearby input may already have a hub-assigned ID. Never adopt an
 * arbitrary last reply on the basis of a stale idle summary. */
internal fun legacyAgyTurn(task: JarvisTasks.Task, frame: AgentStateUpdate, cloud: Boolean): AgyTaskTurn? {
    val page = frame.main_trajectory_update?.steps_update?.contiguousSuffix() ?: return null
    val start = page.pageStart() ?: return null
    val inputs = page.steps.indices.filter { page.steps[it].user_input != null }
    val first = !task.adopted && task.followUps == 0
    val index = if (first) {
        if (start != 0) return null
        inputs.firstOrNull()
    } else {
        val preview = when {
            task.adopted && task.followUps == 0 -> task.goal
            task.note.startsWith("Follow-up: ") -> task.note.removePrefix("Follow-up: ")
            else -> ""
        }
        inputs.singleOrNull { i ->
            val step = page.steps[i]
            val stamp = step.metadata?.created_at
            val time = stamp?.let { it.seconds * 1000L + it.nanos / 1_000_000L }
            val text = PromptExpansion.collapse(TrajectoryProcessor.extractUserText(step.user_input)).trim()
            val limit = if (task.followUps == 0) 600 else 60
            val matches = preview.isNotBlank() && text.take(limit) == preview
            when {
                time == null || time <= 0 -> matches && task.adopted && task.followUps == 0
                time - task.turnAt !in -15_000L..120_000L -> false
                else -> preview.isBlank() || matches
            }
        }
    } ?: return null
    val input = page.steps[index].user_input ?: return null
    val client = input.client_message_id.ifBlank {
        input.tags.firstOrNull { it.startsWith("client_msg:") }?.removePrefix("client_msg:").orEmpty()
    }.ifBlank { "legacy-${task.id}" }
    return AgyTaskTurn(client, start + index, AgyTaskTurn.digest(TrajectoryProcessor.extractUserText(input)), cloud)
}
