package ai.antigem.ui.chat

import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.Conversation
import ai.antigem.data.remote.BridgeInfo
import ai.antigem.data.remote.SlashCommandItem
import ai.antigem.i18n.L
import ai.antigem.ui.agents.AgentSheetHeader
import ai.antigem.ui.components.AppModalBottomSheet
import ai.antigem.ui.components.rememberChatCopy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

@Composable
internal fun sideQuestionCommand(vm: ChatViewModel): SlashCommandItem? {
    val chat = vm.currentConversation.collectAsState().value ?: return null
    if (chat.agent !in vm.enabledAgents.collectAsState().value) return null
    val claude by vm.claudeBackend.sideSession.collectAsState()
    val openCode by vm.openCodeBackend.status.collectAsState()
    val codex by vm.codexBackend.status.collectAsState()
    val agy by BridgeInfo.agyCli.collectAsState()
    val messages = vm.messages.collectAsState()
    val started by remember(messages, chat.id) { derivedStateOf { messages.value.any { it.conversationId == chat.id } } }
    return sideQuestionHint(supportsSideQuestions(chat, claude, openCode, agy, codex), started, chat.agent)
}

internal fun sideQuestionHint(supported: Boolean, started: Boolean, agent: AgentKind? = null): SlashCommandItem? =
    if (!supported) null else SlashCommandItem("btw", "/btw",
        when {
            !started -> L.chat.btw.firstMessage
            agent == AgentKind.CODEX -> L.chat.btw.codexHint
            else -> L.chat.btw.description
        }, type = "app", pinned = true)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SideQuestionSheet(controller: SideQuestionController, chat: Conversation?, visible: Boolean) {
    val state by controller.state.collectAsState()
    val target = state.target ?: return
    if (target.chat != chat?.id || target.agent != chat.agent || target.workspace != chat.workspaceUri ||
        !target.sameHost()) {
        LaunchedEffect(target) { if (controller.state.value.target == target) controller.reset() }
        return
    }
    if (!visible || !state.open) return
    AppModalBottomSheet(
        onDismissRequest = controller::hide,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        val focus = LocalFocusManager.current
        val input = remember { FocusRequester() }
        val list = rememberLazyListState()
        val copy = rememberChatCopy()
        val colors = MaterialTheme.colorScheme
        val waiting = state.pending != null
        val send = {
            if (state.draft.isNotBlank() && !waiting) {
                if (controller.open(target, state.draft)) focus.clearFocus()
                else ai.antigem.ui.components.AppToastHelper.showToast(L.chat.btw.unavailable)
            }
        }
        LaunchedEffect(Unit) {
            if (!waiting && state.history.isEmpty()) input.requestFocus()
        }
        LaunchedEffect(state.pending, state.history.lastOrNull()) {
            if (waiting || state.history.isNotEmpty()) list.scrollToItem(if (waiting) state.history.size else state.history.lastIndex)
        }
        Column(
            Modifier.fillMaxWidth().heightIn(max = 620.dp)
                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AgentSheetHeader(target.agent, L.chat.btw.title, "/btw", actions = {
                if (state.history.isNotEmpty() || waiting || state.failure != null) {
                    IconButton(onClick = controller::reset) { Icon(Icons.Outlined.DeleteOutline, L.chat.btw.clear) }
                }
                IconButton(onClick = controller::hide) { Icon(Icons.Outlined.Close, L.chat.btw.close) }
            })
            Text(
                when (target.agent) {
                    AgentKind.CODEX -> L.chat.btw.codexTools
                    AgentKind.CLAUDE -> L.chat.btw.followUps
                    else -> L.chat.btw.independent
                },
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
            )
            if (state.history.isNotEmpty() || waiting) {
                LazyColumn(Modifier.weight(1f, fill = false).fillMaxWidth(), state = list,
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(state.history) { exchange ->
                        Column {
                            SidePrompt(exchange.question)
                            // Deliberately inert. No live app, file, image, link or tool rendering.
                            SelectionContainer {
                                Text(exchange.answer.text, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyLarge)
                            }
                            if (exchange.answer.cleanupFailed) Text(L.chat.btw.agyCleanup, color = colors.error)
                            TextButton(onClick = { copy(L.chat.btw.title, exchange.answer.text) }) {
                                Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(L.chat.btw.copy)
                            }
                        }
                    }
                    state.pending?.let { text ->
                        item {
                            Column {
                                SidePrompt(text)
                                Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Text(L.chat.btw.waiting, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            }
            if (waiting && target.agent == AgentKind.CODEX) controller.codex?.let { CodexSideRequests(it) }
            state.failure?.let { failure ->
                Text(when (failure) {
                    SideFailure.STOPPED -> L.chat.btw.stopped
                    SideFailure.TIMEOUT -> L.chat.btw.timeout
                    SideFailure.FAILED -> L.chat.btw.failed
                    SideFailure.UNAVAILABLE -> L.chat.btw.unavailable
                }, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium,
                    color = if (failure == SideFailure.STOPPED) colors.onSurfaceVariant else colors.error)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = state.draft, onValueChange = controller::edit, enabled = !waiting,
                    modifier = Modifier.weight(1f).focusRequester(input),
                    shape = RoundedCornerShape(24.dp), maxLines = 4,
                    placeholder = { Text(L.chat.btw.hint) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() })
                )
                Spacer(Modifier.width(6.dp))
                if (waiting) {
                    FilledTonalIconButton(onClick = controller::stop) { Icon(Icons.Outlined.Stop, L.chat.btw.sideStop) }
                } else {
                    FilledIconButton(onClick = send, enabled = state.draft.isNotBlank()) {
                        Icon(Icons.AutoMirrored.Outlined.Send, L.common.send)
                    }
                }
            }
        }
    }
}

@Composable
private fun CodexSideRequests(side: ai.antigem.data.agent.side.CodexSideChat) {
    val requests = side.requests.collectAsState().value ?: return
    val approvals = ai.antigem.ui.codex.codexApprovalItems(requests.pending.filterNot { it.isQuestion },
        side.backend, requests.messages, side = true)
    val modifier = Modifier.heightIn(max = 260.dp)
    if (approvals.isNotEmpty()) {
        ai.antigem.ui.agents.AgentApprovalPanel(approvals, modifier)
        return
    }
    val expected = requests.pending.firstOrNull { it.isQuestion } ?: return
    val question = ai.antigem.ui.agents.findPendingQuestion(AgentKind.CODEX, requests.messages) ?: return
    ai.antigem.ui.agents.AgentQuestionPanel(question,
        onSubmit = { answers, _ -> side.backend.submitChoices(question.toolCall, answers, expected) },
        onSkip = { side.backend.submitChoices(question.toolCall, it, expected) },
        onCancel = { side.backend.cancelChoices(question.toolCall, expected) },
        modifier = modifier)
}

@Composable
private fun SidePrompt(text: String) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(16.dp)) {
        SelectionContainer { Text(text, Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) }
    }
}
