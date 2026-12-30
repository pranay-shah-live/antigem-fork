package ai.antigem.ui.settings.chat

import ai.antigem.domain.model.TokenUsage
import ai.antigem.domain.model.ToolCall
import ai.antigem.domain.model.ToolType
import ai.antigem.i18n.L
import ai.antigem.theme.AppFontScale
import ai.antigem.theme.ChatType
import ai.antigem.theme.EtaSurface
import ai.antigem.theme.LocalAppFontScale
import ai.antigem.theme.LocalChatScheme
import ai.antigem.theme.LocalChatType
import ai.antigem.ui.chat.ChatFeedItem
import ai.antigem.ui.chat.StepGroupPill
import ai.antigem.ui.components.*
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.components.SettingsPreview
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

/** Only the feed specimen inherits the message scale. Settings labels and trials keep the app scale. */
@Composable
private fun MessageViewport(chatScale: Float, content: @Composable ColumnScope.() -> Unit) {
    val density = LocalDensity.current
    val scale = AppFontScale.forMessages(density.fontScale, LocalAppFontScale.current, chatScale)
    EtaSurface(LocalChatScheme.current) {
        CompositionLocalProvider(
            LocalDensity provides Density(density.density, scale),
            LocalChatType provides ChatType.answer,
            LocalChatPage provides null
        ) {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp), content = content)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReplySample(showStats: Boolean, showCost: Boolean, chatScale: Float) {
    val usage = remember { TokenUsage(promptTokens = 96, outputTokens = 32, cachedTokens = 48,
        durationMs = 2000L, costUsd = .003) }
    val cost = usage.costUsd?.takeIf { showCost && it > 0 }?.let(::formatCost)
    val reply = L.settings.personal.sampleReply
    val description = if (showStats) "$reply ${replyUsageLabel(usage, cost, null)}" else reply
    SettingsPreview(description) {
        MessageViewport(chatScale) {
            Text(reply, style = ChatType.answer.body, color = messageInk()?.body ?: MaterialTheme.colorScheme.onSurface)
            if (showStats) FlowRow(
                Modifier.fillMaxWidth().padding(top = 6.dp).heightIn(min = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                itemVerticalAlignment = Alignment.CenterVertically
            ) { ReplyUsageMetrics(usage, cost, compact = false) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StepsSample(grouped: Boolean, threshold: Int, chatScale: Float) {
    val file = L.settings.alpha.exampleFile
    val query = L.settings.personal.sampleQuery
    val steps = remember(file, query) {
        listOf(ToolType.VIEW_FILE to file, ToolType.GREP_SEARCH to query, ToolType.EDIT_FILE to file)
            .mapIndexed { index, (type, target) ->
                val call = ToolCall(id = "preview-$index", toolType = type, command = target, status = "SUCCESS")
                ChatFeedItem.AssistantBlock("preview", index, MarkdownBlock.AgentTool(call), index == 0, index == 2)
            }
    }
    val folded = grouped && steps.size >= threshold
    var expanded by remember(grouped, threshold) { mutableStateOf(false) }
    val verbs = listOf(L.components.agentToolCallCard.readFile, L.components.agentToolCallCard.searchedCode,
        L.components.agentToolCallCard.editedFile)
    val state = if (expanded) L.components.a11y.expanded else L.components.a11y.collapsed
    val summary = buildList {
        if (folded) add(L.settings.personal.threeSteps + ", " + state)
        if (!folded || expanded) steps.forEachIndexed { index, step ->
            add(verbs[index] + " " + (step.block as MarkdownBlock.AgentTool).toolCall.command)
        }
        if (grouped && !folded) add(L.settings.alpha.folds(threshold))
    }.joinToString(". ")
    SettingsPreview(description = summary, actions = if (!folded) null else ({
        SearchableSetting(SettingsSection.AGENT_STEPS, L.settings.alpha.tryExpand) {
            TextButton({ expanded = !expanded }, Modifier.semantics { stateDescription = state }) {
                Text(if (expanded) L.settings.alpha.collapse else L.settings.alpha.tryExpand)
            }
        }
    })) {
        MessageViewport(chatScale) {
            if (folded) StepGroupPill(
                ChatFeedItem.StepGroup("preview", steps, expanded, live = false, startedAt = 0, endedAt = 0),
                onToggle = null
            )
            if (!folded || expanded) steps.forEachIndexed { index, step ->
                val tool = (step.block as MarkdownBlock.AgentTool).toolCall
                val icon = when (tool.toolType) {
                    ToolType.VIEW_FILE -> Icons.Default.Description
                    ToolType.EDIT_FILE -> Icons.Default.Edit
                    else -> Icons.Default.Search
                }
                // A real tool card would install detail requests, file actions and expansion state.
                CompositionLocalProvider(LocalWorkStep provides WorkStep(step.key, false, index < steps.lastIndex)) {
                    Row(Modifier.fillMaxWidth().workConnector(false).heightIn(min = 34.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                            Icon(icon, null, Modifier.size(14.dp), tint = toolIconTint(tool.toolType))
                        }
                        Spacer(Modifier.width(8.dp))
                        FlowRow(Modifier.weight(1f).padding(vertical = 3.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                            Text(verbs[index], style = ChatType.thinking.body, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(tool.command, style = if (tool.toolType == ToolType.GREP_SEARCH)
                                ChatType.thinking.body else ChatType.thinking.code,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        WorkChevron(false)
                    }
                }
            }
        }
        if (grouped && !folded) Text(L.settings.alpha.folds(threshold),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
