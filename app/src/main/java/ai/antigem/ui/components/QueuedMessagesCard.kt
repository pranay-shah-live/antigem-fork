package ai.antigem.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.domain.model.QueuedMessage
import ai.antigem.theme.AppColors
import ai.antigem.i18n.L
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics

// Mangi-11/Eta 0fbbd4b, AgentChatInputBar.kt and AgentChatQueueStrip.kt, 2026-12-16, GPL-3.0.
internal fun queueEnter() = fadeIn(tween(160)) + expandVertically(
    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
    expandFrom = Alignment.Bottom
)

internal fun queueExit() = fadeOut(tween(100)) + shrinkVertically(tween(150), shrinkTowards = Alignment.Bottom)

/**
 * Messages sent while the agent was working, waiting to be delivered (above the input box).
 * Each row offers "Send now" (interrupts the current work and delivers it) and "Delete" when the agent allows them.
 */
@Composable
fun QueuedMessagesCard(
    messages: List<QueuedMessage>,
    onSendNow: (String) -> Unit,
    onDelete: (String) -> Unit,
    modifier: Modifier = Modifier,
    agy: Boolean = false
) {
    val talkBackOn = rememberTalkBackOn()
    AnimatedVisibility(
        visible = messages.isNotEmpty(),
        enter = queueEnter(),
        exit = queueExit(),
        modifier = modifier
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = .5f))
        ) {
            Column(modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = AppColors.textSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (messages.size == 1) L.components.queuedMessagesCard.n1QueuedMessage else L.components.queuedMessagesCard.messagescountQueuedMessages(messages.size),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.onBackground,
                        modifier = Modifier.semantics {
                            heading()
                            liveRegion = LiveRegionMode.Polite
                        }
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = when {
                            messages.any { it.needsRemoval } -> L.queue.removeCopy
                            agy && messages.any { it.canSendNow } -> L.queue.agySteerHint
                            agy -> L.queue.sending
                            else -> L.components.queuedMessagesCard.sendsWhenTheAgentIsDone
                        },
                        fontSize = 12.sp,
                        color = AppColors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 148.dp)) {
                    items(messages, key = { it.id }) { msg ->
                        QueuedRow(msg, talkBackOn, agy, onSendNow, onDelete)
                    }
                }
            }
        }
    }
}

@Composable
private fun QueuedRow(msg: QueuedMessage, talkBackOn: Boolean, agy: Boolean, onSendNow: (String) -> Unit, onDelete: (String) -> Unit) {
    var explain by remember(msg.id, msg.canSendNow) { mutableStateOf(false) }
    if (explain) {
        QueueWaitDialog(
            message = when {
                msg.needsRemoval -> L.queue.removeOriginal
                msg.isPending -> L.queue.promotionPending
                else -> L.queue.alreadyDelivering
            },
            onDismiss = { explain = false },
            action = L.queue.removeCopy.takeIf { msg.needsRemoval && msg.canDelete },
            onAction = { explain = false; onDelete(msg.id) }
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 36.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        // hidden instructions (Jarvis' note, expanded commands) are not part of what the user wrote
        val label = ai.antigem.data.remote.PromptExpansion.collapse(msg.text).trim().ifBlank {
            L.components.queuedMessagesCard.attachmentsCount(msg.attachmentCount)
        }
        val cleanLabel = label.replace(Regex("\\s+"), " ").trim()
        Text(
            text = cleanLabel,
            fontSize = 13.sp,
            color = if (msg.text.isBlank()) AppColors.textSecondary else AppColors.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 4.dp)
        )
        IconButton(
            onClick = { if (msg.canSendNow) onSendNow(msg.id) else explain = true },
            modifier = Modifier.a11yMinTouchTarget(talkBackOn).size(36.dp)
        ) {
            if (msg.isPending) CircularProgressIndicator(
                strokeWidth = 1.5.dp,
                color = AppColors.textSecondary,
                modifier = Modifier.size(28.dp).clearAndSetSemantics {}
            )
            Icon(
                imageVector = Icons.Rounded.ArrowUpward,
                contentDescription = when {
                    !msg.canSendNow -> L.queue.explainSend(cleanLabel.take(60))
                    agy -> L.queue.agySteerNow(cleanLabel.take(60))
                    else -> L.components.queuedMessagesCard.sendNowValue(cleanLabel.take(60))
                },
                tint = if (msg.canSendNow) AppColors.warning else AppColors.textSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
        if (msg.canDelete) {
            IconButton(
                onClick = { onDelete(msg.id) },
                modifier = Modifier.a11yMinTouchTarget(talkBackOn).size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = L.components.queuedMessagesCard.deleteValue(cleanLabel.take(60)),
                    tint = AppColors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/** Why a message the agent holds can't go yet. */
@Composable
private fun QueueWaitDialog(message: String, onDismiss: () -> Unit, action: String? = null, onAction: () -> Unit = {}) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Schedule, null) },
        title = { Text(L.queue.whyWaiting) },
        text = { Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) },
        confirmButton = {
            if (action != null) TextButton(onClick = onAction) { Text(action) }
            else TextButton(onClick = onDismiss) { Text(L.queue.backToQueue) }
        },
        dismissButton = {
            if (action != null) TextButton(onClick = onDismiss) { Text(L.common.close) }
        }
    )
}
