// Grid metrics and disclosure motion adapted from Mangi-11/Eta 0fbbd4b,
// MarkdownContent.kt and AgentWorkProcess.kt, GPL-3.0, 2026-12-28.
package ai.antigem.ui.components

import ai.antigem.i18n.L
import ai.antigem.theme.LocalChatType
import ai.antigem.theme.ThemeManager
import ai.antigem.ui.components.feedselect.LocalFeedItem
import ai.antigem.ui.foundation.LocalReducedMotion
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip

private val TableStateSaver = mapSaver<ChatTableState>(
    save = {
        mapOf("cards" to it.cards, "rows" to it.showAllRows, "fields" to it.expandFields,
            "exceptions" to it.exceptions.toIntArray())
    },
    restore = {
        ChatTableState(it["cards"] as Boolean?, it["rows"] as Boolean, it["fields"] as Boolean,
            (it["exceptions"] as IntArray).toSet())
    }
)

@Composable
internal fun ChatTable(
    headers: List<String>, rows: List<List<String>>, alignments: List<TableAlignment>,
    ink: MessageInk, talkBack: Boolean, modifier: Modifier
) {
    // The lazy item owns this state. Appending cells to a streamed answer must not reset it.
    var state by rememberSaveable(LocalFeedItem.current, headers, stateSaver = TableStateSaver) {
        mutableStateOf(ChatTableState())
    }
    val work = LocalWorkContext.current
    val change = { next: ChatTableState ->
        if (state != next) {
            work?.onExpand?.invoke()
            state = next
        }
    }
    val scroll = rememberScrollState()
    val reduced = LocalReducedMotion.current
    val long = rows.size > TablePreviewRows
    val tail = updateTransition(long && state.showAllRows, label = "Table rows")
    // Keep departing rows until the exit ends, and leave folded rows out of text measurement.
    val includeTail = tail.currentState || tail.targetState || tail.isRunning
    val visible = if (long && !includeTail) rows.subList(0, TablePreviewRows) else rows
    val columns = headers.size
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val available = constraints.maxWidth
        if (available == 0) return@BoxWithConstraints
        val canChange = constraints.hasBoundedWidth && columns >= 3 && rows.isNotEmpty()
        val widths = if (canChange && state.cards == true) null else {
            rememberGridWidths(headers, visible, ink, available, canChange && state.cards == null)
        }
        val cards = widths == null
        val switchable = canChange && (cards || state.cards != null)
        val scrollable = constraints.hasBoundedWidth && widths != null && widths.sum() > available
        val pinFirst = scrollable && columns >= 3 && maxWidth >= 144.dp
        Column(Modifier.fillMaxWidth()) {
            if (switchable) {
                ChatTableToolbar(
                    rows = rows.size, columns = columns, cards = cards,
                    allExpanded = state.allExpanded(rows.size),
                    onMode = { if (it != cards) change(state.copy(cards = it)) },
                    onToggleAll = { change(state.toggleAll(rows.size).copy(cards = true)) }
                )
            }
            val surface = if (cards) Modifier.fillMaxWidth() else Modifier
                .squircleBorder(width = .5.dp, color = ink.border, cornerRadius = 12.dp)
                .squircleClip(cornerRadius = 12.dp)
                .then(if (scrollable) Modifier.horizontalScroll(scroll) else Modifier)
                // Keep the row origins stationary. Only the clipped cells after the identifier move.
                .then(if (pinFirst) Modifier.offset { IntOffset(scroll.value, 0) } else Modifier)
            val collection = if (!talkBack) Modifier else Modifier.semantics {
                val count = if (tail.targetState) rows.size else minOf(TablePreviewRows, rows.size)
                collectionInfo = if (cards) CollectionInfo(count, 1) else CollectionInfo(count + 1, columns)
            }
            // Mount just one representation. A crossfade would register every feed part twice.
            Column(surface.then(collection)) {
                if (widths != null) {
                    ChatGridRow(headers, 0, widths, alignments, ink, talkBack, if (pinFirst) scroll else null)
                }
                val renderRow: @Composable (Int) -> Unit = { index ->
                    if (widths != null) {
                        ChatGridRow(visible[index], index + 1, widths, alignments, ink, talkBack,
                            if (pinFirst) scroll else null)
                    } else {
                        ChatRowCard(
                            headers = headers, row = visible[index], index = index, ink = ink, talkBack = talkBack,
                            expanded = state.expanded(index),
                            onToggle = { change(state.toggleRow(index).copy(cards = true)) },
                            modifier = Modifier.padding(top = if (index == 0) 0.dp else 8.dp)
                        )
                    }
                }
                repeat(minOf(visible.size, TablePreviewRows)) { renderRow(it) }
                if (long) {
                    tail.AnimatedVisibility(
                        visible = { it },
                        enter = if (reduced) EnterTransition.None else WorkEnter,
                        exit = if (reduced) ExitTransition.None else WorkExit
                    ) {
                        // User-requested rows open with the disclosure, without replaying the typing effect.
                        CompositionLocalProvider(LocalRevealBlock provides null) {
                            Column(if (tail.targetState) Modifier else Modifier.clearAndSetSemantics { }) {
                                for (index in TablePreviewRows until visible.size) renderRow(index)
                            }
                        }
                    }
                }
            }
            if (long) {
                TableDisclosure(
                    label = if (state.showAllRows) L.components.markdown.tableFewerRows
                        else L.components.markdown.tableShowAllRows(rows.size),
                    expanded = state.showAllRows, talkBack = talkBack,
                    onClick = { change(state.copy(showAllRows = !state.showAllRows)) },
                    centered = true
                )
            }
        }
    }
}

/** Measure the actual styled text once for both the layout decision and the grid.
 * Inline content's alternate text can be a very different width from the displayed formula. */
@Composable
private fun rememberGridWidths(
    headers: List<String>, rows: List<List<String>>, ink: MessageInk, available: Int, adaptive: Boolean
): IntArray? {
    val style = LocalChatType.current!!.table
    val handler = LocalFileLinkHandler.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    return remember(headers, rows, ink, available, adaptive, style, handler, density, measurer, ThemeManager.colors) {
        with(density) {
            val heading = style.copy(fontWeight = FontWeight.Bold)
            val padding = 2 * 12.dp.roundToPx()
            val maximum = 260.dp.roundToPx()
            val limit = Constraints(maxWidth = maximum - padding)
            chatGridWidths(headers.size, rows.size, available, 72.dp.roundToPx(), maximum, adaptive) { r, c ->
                val value = if (r == 0) headers[c] else rows[r - 1][c]
                val rich = MarkdownTextCache.styled(value, false, ink.dark, density, handler, ink)
                val text = rich.annotatedString
                val placeholders = if (rich.inlineContent.isEmpty()) emptyList() else {
                    text.getStringAnnotations("androidx.compose.foundation.text.inlineContent", 0, text.length)
                        .mapNotNull { span ->
                            rich.inlineContent[span.item]?.let { AnnotatedString.Range(it.placeholder, span.start, span.end) }
                        }
                }
                padding + measurer.measure(
                    text, style = if (r == 0) heading else style, placeholders = placeholders,
                    softWrap = false, constraints = limit
                ).size.width
            }
        }
    }
}
