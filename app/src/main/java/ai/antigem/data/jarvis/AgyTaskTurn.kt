package ai.antigem.data.jarvis

import ai.antigem.data.jarvis.JarvisTasks.State
import ai.antigem.data.remote.PromptExpansion
import ai.antigem.domain.chat.TrajectoryProcessor
import exa.language_server_pb.AgentStateUpdate
import exa.language_server_pb.CascadeRunStatus
import exa.language_server_pb.CortexStepStatus
import exa.language_server_pb.CortexStepType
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
    internal fun state(observation: AgyTaskObservation?, quietMs: Long, stallMs: Long): State = when {
        observation?.error != null -> State.FAILED
        observation?.answer != null -> State.DONE
        observation?.waiting == true -> State.NEEDS_APPROVAL
        stallMs > 0 && quietMs >= stallMs && (observation != null || !cloud || quietMs >= CLOUD_START_GRACE_MS) -> State.STALLED
        observation == null -> State.STARTING
        else -> State.RUNNING
    }

    /** Only a fresh snapshot with a contiguous tail can prove completion. The hub
     * may ignore page bounds, or replay the previous turn while waking a VM. */
    internal fun observe(frame: AgentStateUpdate): AgyTaskObservation? {
        val trajectory = frame.main_trajectory_update ?: return null
        val page = trajectory.steps_update ?: return null
        val steps = page.steps
        if (steps.isEmpty()) return null
        val start = page.total_length - steps.size
        if (start < 0 || (page.indices.isEmpty() && start != 0)) return null
        if (page.indices.isNotEmpty() && (page.indices.size != steps.size ||
                page.indices.indices.any { page.indices[it] != start + it })) return null
        val tagged = steps.indexOfFirst { step ->
            val input = step.user_input ?: return@indexOfFirst false
            input.client_message_id == clientId || "client_msg:$clientId" in input.tags
        }
        val prompt = if (tagged >= 0) tagged else {
            if (baseline < 0 || start > baseline) return null
            // An older hub may omit both fields. Reject another client's send and
            // ambiguous repeated text, even if the summary claims a run finished.
            steps.indices.singleOrNull { i ->
                if (start + i < baseline) return@singleOrNull false
                val input = steps[i].user_input ?: return@singleOrNull false
                input.client_message_id.isBlank() && input.tags.none { it.startsWith("client_msg:") } &&
                    digest(TrajectoryProcessor.extractUserText(input)) == promptDigest
            } ?: return null
        }
        val next = (prompt + 1 until steps.size).firstOrNull {
            steps[it].user_input != null || steps[it].type == CortexStepType.CORTEX_STEP_TYPE_USER_INPUT
        } ?: steps.size
        val turn = steps.subList(prompt + 1, next)
        val latest = next == steps.size
        val waiting = latest && (trajectory.waiting_steps.isNotEmpty() || turn.any {
            it.status == CortexStepStatus.CORTEX_STEP_STATUS_WAITING ||
                (it.requested_interaction != null && it.status != CortexStepStatus.CORTEX_STEP_STATUS_DONE)
        })
        val running = latest && (frame.status == CascadeRunStatus.CASCADE_RUN_STATUS_RUNNING ||
            frame.status == CascadeRunStatus.CASCADE_RUN_STATUS_BUSY || frame.status == CascadeRunStatus.CASCADE_RUN_STATUS_CANCELING)
        val idle = !latest || frame.fully_idle || frame.status == CascadeRunStatus.CASCADE_RUN_STATUS_IDLE
        val signature = "${start + prompt}:${turn.size}:${turn.hashCode()}:$running:$waiting"
        val progress = AgyTaskObservation(start + prompt, signature, running, waiting)
        if (running || waiting || !idle || turn.isEmpty()) return progress
        val last = turn.lastOrNull {
            it.type != CortexStepType.CORTEX_STEP_TYPE_CHECKPOINT && it.checkpoint == null && !TrajectoryProcessor.isInternalStep(it)
        } ?: return progress
        val error = last.error_message?.error ?: last.error
        if (last.error_message != null || last.status == CortexStepStatus.CORTEX_STEP_STATUS_ERROR ||
            last.status == CortexStepStatus.CORTEX_STEP_STATUS_CANCELED ||
            last.status == CortexStepStatus.CORTEX_STEP_STATUS_INTERRUPTED ||
            last.planner_response?.stop_reason == StopReason.STOP_REASON_ERROR) {
            return progress.copy(error = error?.user_error_message?.takeIf { it.isNotBlank() }
                ?: error?.short_error?.takeIf { it.isNotBlank() } ?: "Antigravity stopped before replying.")
        }
        if (last.status != CortexStepStatus.CORTEX_STEP_STATUS_DONE) return progress
        // Planner commentary followed by a tool call is not the final answer.
        val response = last.planner_response
        if (response != null && (response.tool_calls.isNotEmpty() ||
                response.stop_reason == StopReason.STOP_REASON_FUNCTION_CALL ||
                response.stop_reason == StopReason.STOP_REASON_PARTIAL ||
                response.stop_reason == StopReason.STOP_REASON_INCOMPLETE)) return progress
        val answer = JarvisText.report(response?.response ?: last.notify_user?.notification_content)
        return if (answer.isBlank()) progress else progress.copy(answer = answer)
    }
}

internal data class AgyTaskObservation(
    val promptIndex: Int,
    val signature: String,
    val running: Boolean,
    val waiting: Boolean,
    val answer: String? = null,
    val error: String? = null
)
