package ai.antigem.ui.components

import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.RequestUsage
import ai.antigem.i18n.L
import ai.antigem.theme.AppColors
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.Locale

internal class UsageControls(
    val context: String,
    val fraction: Double?,
    val cache: String,
    val openContext: () -> Unit,
    val openCache: () -> Unit
)

@Composable
internal fun AgentMenuScope.UsageActions(controls: UsageControls) {
    val colors = MaterialTheme.colorScheme
    val tint = when {
        (controls.fraction ?: 0.0) >= .92 -> colors.error
        (controls.fraction ?: 0.0) >= .75 -> AppColors.warning
        else -> colors.onSurfaceVariant
    }
    Action(L.local.chatUi.context, Icons.Outlined.DataUsage, controls.context, tint,
        chip = ChipOrder.Context, onClick = controls.openContext)
    Action(L.claude.chatControls.promptCache, Icons.Outlined.Timer, controls.cache,
        chip = ChipOrder.Extra, onClick = controls.openCache)
}

/** Avoid invalidating the composer on every streaming text delta. */
@Composable
internal fun hasChatMessages(messages: StateFlow<List<ChatMessage>>): Boolean {
    val present = remember(messages) { messages.map { it.isNotEmpty() }.distinctUntilChanged() }
    return present.collectAsState(messages.value.isNotEmpty()).value
}

private fun shortCount(n: Long) = when {
    n >= 1_000_000 -> String.format(Locale.US, "%.1fM", n / 1_000_000.0)
    n >= 1000 -> String.format(Locale.US, "%.1fk", n / 1000.0)
    else -> n.toString()
}

private fun count(n: Long) = "%,d".format(n)

@Composable
internal fun ContextReading(usage: RequestUsage, hasMessages: Boolean) {
    val used = usage.used
    val limit = usage.window
    if (used > 0 && limit > 0) {
        val fraction = used.toDouble() / limit
        ContextMeter(
            L.claude.chatControls.compacttokensOfCompacttokens2TokensUsed(
                count(used), count(limit), (fraction * 100).toInt()
            ), fraction
        )
    } else {
        if (limit > 0) ContextTokenRow(L.claude.chatControls.contextWindow, count(limit))
        if (used > 0) Text(L.dsh.chatUi.tokensTokens(count(used)), fontSize = 13.sp)
        else Text(when {
            usage.compacted -> L.chatUsage.compacted
            hasMessages -> L.chatUsage.noUsage
            else -> L.chatUsage.waitForUsage
        }, fontSize = 13.sp)
    }
    if (usage.estimated && used > 0) {
        Text(L.components.tokenUsageDetails.tokenCountsAreEstimates, fontSize = 12.sp)
    }
}

/**
 * Own the dialogs outside both instances of AgentMenuScope. A menu closes before the chosen
 * dialog opens. Agents with refresh, sizing, or compaction controls keep their context dropdown.
 */
@Composable
internal fun rememberUsageControls(
    usage: RequestUsage,
    hasMessages: Boolean,
    onOpenContext: (() -> Unit)? = null
): UsageControls {
    val chat = LocalChatKey.current
    var showCache by remember(chat, usage.model) { mutableStateOf(false) }
    var showContext by remember(chat, usage.model) { mutableStateOf(false) }
    var now by remember(usage.atMs) { mutableLongStateOf(System.currentTimeMillis()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Use the original timestamp on resume. Only a visible timer or open details need a clock.
    LaunchedEffect(lifecycle, usage.atMs, usage.ttlMs, showCache) {
        val start = usage.atMs ?: return@LaunchedEffect
        if (start <= 0 || (!showCache && usage.ttlMs <= 0)) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = System.currentTimeMillis()
                if (!showCache && (usage.remainingCacheMs(now) ?: 0) <= 0) break
                delay(60_000L - (now - start).coerceAtLeast(0) % 60_000L)
            }
        }
    }
    val fraction = if (usage.used > 0 && usage.window > 0) usage.used.toDouble() / usage.window else null
    val contextLabel = when {
        fraction != null -> "${(fraction * 100).toInt()}%"
        usage.used > 0 -> L.chatUsage.used(shortCount(usage.used))
        usage.window > 0 -> L.chatUsage.limit(shortCount(usage.window))
        !hasMessages || usage.compacted -> L.chatUsage.waiting
        else -> L.chatUsage.unavailable
    }
    val remaining = usage.remainingCacheMs(now)
    val cacheLabel = when {
        usage.compacted -> L.chatUsage.waiting
        remaining != null && remaining > 0 -> L.chatUsage.cacheTime((remaining + 59_999L) / 60_000L)
        remaining != null -> L.chatUsage.expired
        usage.cacheRead > 0 -> L.chatUsage.cacheRead(shortCount(usage.cacheRead))
        usage.cacheWrite > 0 -> L.chatUsage.cacheWrite(shortCount(usage.cacheWrite))
        else -> L.chatUsage.unavailable
    }
    if (onOpenContext == null) {
        ContextDropdown(showContext, { showContext = false }) {
            ContextReading(usage, hasMessages)
            if (usage.used > 0) {
                if (usage.input > 0) ContextTokenRow(L.dsh.chatUi.newInput, count(usage.input))
                CacheRows(usage)
                if (usage.output > 0) ContextTokenRow(L.dsh.chatUi.replyTokens, count(usage.output))
                Text(L.dsh.chatUi.fromLastRequest, fontSize = 12.sp)
            }
        }
    }
    if (showCache) {
        AlertDialog(
            onDismissRequest = { showCache = false },
            title = { Text(L.claude.chatControls.promptCache) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        usage.compacted -> Text(L.chatUsage.compacted)
                        usage.cacheRead <= 0 && usage.cacheWrite <= 0 -> Text(L.chatUsage.cacheUnavailable)
                        else -> {
                            CacheRows(usage)
                            Text(L.dsh.chatUi.fromLastRequest)
                            val at = usage.atMs
                            if (usage.cacheRead > 0 && at != null && at > 0 && at <= now) {
                                val age = (now - at) / 60_000L
                                Text(if (age == 0L) L.chatUsage.recentHit else L.chatUsage.lastHit(age))
                            }
                            if (remaining == null) Text(L.chatUsage.expiryUnknown)
                            else {
                                Text(cacheLabel)
                                Text(L.chatUsage.cacheEstimate(usage.ttlMs / 60_000L))
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showCache = false }) { Text(L.common.ok) } }
        )
    }
    return UsageControls(
        (if (usage.estimated && usage.used > 0) "≈" else "") + contextLabel, fraction, cacheLabel,
        onOpenContext ?: { showContext = true }, { showCache = true }
    )
}

@Composable
private fun CacheRows(usage: RequestUsage) {
    if (usage.cacheRead > 0) ContextTokenRow(L.dsh.chatUi.cacheRead, count(usage.cacheRead))
    if (usage.cacheWrite > 0) ContextTokenRow(L.dsh.chatUi.cacheWrite, count(usage.cacheWrite))
}
