package ai.antigem.data.remote.services

import ai.antigem.data.agent.side.SideAnswer
import ai.antigem.data.agent.side.SideTarget
import exa.language_server_pb.*
import exa.language_server_pb.CortexTrajectoryType.CORTEX_TRAJECTORY_TYPE_SIDE_QUESTION
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/** The hub's dedicated side trajectory. Never send to the parent or use ForkConversation. */
internal object AgySideQuestion {
    fun start(parent: String, child: String): StartCascadeRequest {
        require(child.isNotBlank() && parent.isNotBlank() && child != parent)
        return StartCascadeRequest(
            cascade_id = child,
            source = CortexTrajectorySource.CORTEX_TRAJECTORY_SOURCE_CASCADE_CLIENT,
            trajectory_type = CORTEX_TRAJECTORY_TYPE_SIDE_QUESTION,
            base_trajectory_identifier = BaseTrajectoryIdentifier(cascade_id = parent)
        )
    }

    fun prompt(parent: String, child: String, model: Model, messageId: String, question: String): SendUserCascadeMessageRequest {
        require(child.isNotBlank() && parent.isNotBlank() && child != parent)
        return SendUserCascadeMessageRequest(
            cascade_id = child,
            items = listOf(TextOrScopeItem(text = "Answer this side question directly using only the conversation context. Tools are disabled.\n\n$question")),
            client_message_id = messageId,
            tags = listOf(AgyChatService.clientMsgTag(messageId)),
            cascade_config = CascadeConfig(
                planner_config = CascadePlannerConfig(
                    requested_model = ModelOrAlias(model = model),
                    conversational = CascadeConversationalPlannerConfig(override_cascade_id_for_prompt = parent),
                    tool_config = CascadeToolConfig(force_disable_tool_calling = true)
                )
            )
        )
    }

    suspend fun ask(target: SideTarget, question: String, stillCurrent: () -> Boolean): SideAnswer {
        AgyChatService.instance.providerError(false)?.let { throw it }
        val model = Model.valueOf(AgyModelService.resolveModelEnum(target.model))
        val hub = settingsClient(target.hub)
        val child = UUID.randomUUID().toString()
        val messageId = UUID.randomUUID().toString()
        val reply = SideTrajectory(child, messageId)
        check(stillCurrent())
        var sent = false
        var removed = false
        try {
            val created = hub.StartCascade().executeSafely(start(target.chat, child)).getOrThrow()
            check(created.cascade_id.isEmpty() || created.cascade_id == child)
            val request = StreamAgentStateUpdatesRequest(
                conversation_id = child, subscriber_id = UUID.randomUUID().toString(),
                trajectory_verbosity = ClientTrajectoryVerbosity.CLIENTTRAJECTORYVERBOSITY_CLIENT_TRAJECTORY_VERBOSITY_PROD_UI,
                initial_steps_page_bounds = Slice(0, 1),
                initial_executor_metadatas_page_bounds = Slice(0, 1),
                initial_generator_metadatas_page_bounds = Slice(0, 1)
            )
            // Confirm a native side trajectory before the first model request. An old
            // hub ignoring the type must never receive the question.
            val first = withTimeout(12_000) {
                hub.StreamAgentStateUpdates().asFlowSafely(request).first { it.update?.main_trajectory_update != null }.update!!
            }
            check(first.conversation_id.isBlank() || first.conversation_id == child)
            check(first.main_trajectory_update?.trajectory_type == CORTEX_TRAJECTORY_TYPE_SIDE_QUESTION)
            check(stillCurrent())
            val offset = first.main_trajectory_update?.steps_update?.total_length ?: 0
            sent = true
            hub.SendUserCascadeMessage().executeSafely(prompt(target.chat, child, model, messageId, question)).getOrThrow()
            hub.StreamAgentStateUpdates().asFlowSafely(request.copy(
                subscriber_id = UUID.randomUUID().toString(),
                initial_steps_page_bounds = Slice(offset, offset + 64)
            )).first { it.update?.let(reply::accept) == true }
        } finally {
            // Cancellation is always scoped to the owned child, even on a chat switch.
            withContext(NonCancellable) {
                if (sent && reply.text == null) withTimeoutOrNull(3_000) {
                    hub.CancelCascadeInvocation().executeSafely(CancelCascadeInvocationRequest(cascade_id = child))
                }
                removed = withTimeoutOrNull(5_000) {
                    hub.DeleteCascadeTrajectory().executeSafely(DeleteCascadeTrajectoryRequest(cascade_id = child)).isSuccess
                } == true
            }
        }
        return SideAnswer(checkNotNull(reply.text), cleanupFailed = !removed)
    }
}

/** Ignore inherited answers, including partial, sparse replays from a still-running parent. */
internal class SideTrajectory(private val child: String, private val messageId: String) {
    private var boundary: Int? = null
    var text: String? = null
        private set

    fun accept(update: AgentStateUpdate): Boolean {
        check(update.conversation_id.isBlank() || update.conversation_id == child)
        val trajectory = update.main_trajectory_update ?: return false
        check(trajectory.trajectory_type == CORTEX_TRAJECTORY_TYPE_SIDE_QUESTION ||
            trajectory.trajectory_type == CortexTrajectoryType.CORTEX_TRAJECTORY_TYPE_UNSPECIFIED)
        if (boundary != null) check(trajectory.last_step_error == null && trajectory.waiting_steps.isEmpty())
        val page = trajectory.steps_update ?: return false
        for ((i, step) in page.steps.withIndex()) {
            val index = page.indices.getOrNull(i) ?: i
            val input = step.user_input
            if (input != null && (input.client_message_id == messageId || AgyChatService.clientMsgTag(messageId) in input.tags)) {
                boundary = index
            }
            if (index <= (boundary ?: continue)) continue
            check(step.error_message == null && step.status != CortexStepStatus.CORTEX_STEP_STATUS_ERROR &&
                step.status != CortexStepStatus.CORTEX_STEP_STATUS_WAITING)
            val answer = step.planner_response ?: continue
            check(answer.tool_calls.isEmpty())
            if (step.status == CortexStepStatus.CORTEX_STEP_STATUS_DONE) {
                text = answer.modified_response.ifBlank { answer.response }.trim().ifBlank { error("Empty side answer") }
                return true
            }
        }
        return false
    }
}
