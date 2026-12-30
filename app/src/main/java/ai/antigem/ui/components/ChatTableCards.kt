package ai.antigem.ui.components

import ai.antigem.i18n.L
import ai.antigem.theme.LocalChatType
import ai.antigem.ui.foundation.LocalReducedMotion
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChatRowCard(
    headers: List<String>, row: List<String>, index: Int,
    ink: MessageInk, talkBack: Boolean, expanded: Boolean, onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extra = headers.size - TableSummaryColumns
    val style = LocalChatType.current!!.table
    val first = row.first()
    val label = headers.first()
    Column(
        modifier.fillMaxWidth().messagePanel()
            .padding(horizontal = 14.dp).padding(top = 11.dp, bottom = if (extra > 0) 0.dp else 12.dp)
    ) {
        FlowRow(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                heading()
                if (talkBack) collectionItemInfo = CollectionItemInfo(index, 1, 0, 1)
            },
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            // A row named "Model A" already includes its "Model" label.
            if (label.isNotBlank() && !first.startsWith(label + " ", ignoreCase = true)) {
                FormattedInlineText(label, style = style.copy(color = ink.secondary, fontSize = 12.sp))
            }
            FormattedInlineText(
                first.ifBlank { L.components.markdown.tableRow(index + 1) },
                style = style.copy(color = ink.strong, fontWeight = FontWeight.SemiBold),
                feedPart = if (first.isBlank()) -1L else tablePart(index + 1, 0, headers.size)
            )
        }
        Spacer(Modifier.height(8.dp))
        CardFields(headers, row, index, ink, summary = true)
        if (extra > 0) {
            val reduced = LocalReducedMotion.current
            // The button stays under the user's finger as the remaining fields open below it.
            TableDisclosure(
                label = if (expanded) L.components.markdown.tableHideFields
                    else L.components.markdown.tableMoreFields(extra),
                expanded = expanded, talkBack = talkBack, row = index + 1, onClick = onToggle
            )
            AnimatedVisibility(
                visible = expanded,
                enter = if (reduced) EnterTransition.None else WorkEnter,
                exit = if (reduced) ExitTransition.None else WorkExit
            ) {
                Column(if (expanded) Modifier else Modifier.clearAndSetSemantics { }) {
                    HorizontalDivider(thickness = .5.dp, color = ink.border)
                    Spacer(Modifier.height(10.dp))
                    CompositionLocalProvider(LocalRevealBlock provides null) {
                        CardFields(headers, row, index, ink, summary = false)
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun CardFields(headers: List<String>, row: List<String>, index: Int, ink: MessageInk, summary: Boolean) {
    val start = if (summary) 1 else TableSummaryColumns
    val end = if (summary) minOf(headers.size, TableSummaryColumns) else headers.size
    val count = end - start
    val style = LocalChatType.current!!.table
    val labelStyle = style.copy(fontSize = 12.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            for (c in start until end) {
                Column(Modifier.semantics(mergeDescendants = true) { }) {
                    // Repeated field labels are metadata. Only the original cell joins the feed selection.
                    FormattedInlineText(headers[c].ifBlank { L.components.markdown.columnValue(c + 1) },
                        style = labelStyle)
                    if (row[c].isBlank()) {
                        Text("—", Modifier.clearAndSetSemantics { contentDescription = L.components.markdown.tableEmpty },
                            style = style, color = ink.secondary)
                    } else {
                        FormattedInlineText(row[c], style = style.copy(color = ink.body),
                            feedPart = tablePart(index + 1, c, headers.size), feedJoin = "\t")
                    }
                }
            }
            if (summary) repeat(count - 1) { Spacer(Modifier.background(ink.border)) }
        }
    ) { children, constraints ->
        val width = constraints.maxWidth
        val gap = 20.dp.roundToPx()
        val vertical = 10.dp.roundToPx()
        val natural = IntArray(count) { children[it].maxIntrinsicWidth(Constraints.Infinity) }
        val summaryWidths = if (summary) tableSummaryWidths(natural, width, gap) else null
        val pair = (width - gap) / 2
        val columns = when {
            summaryWidths != null -> count
            !summary && count > 1 && headers.size <= 10 && pair >= 100.sp.roundToPx() &&
                natural.all { it <= pair * 2 } -> 2
            else -> 1
        }
        val fields = List(count) { i ->
            val cellWidth = summaryWidths?.get(i) ?: if (columns == 2) pair else width
            children[i].measure(Constraints.fixedWidth(cellWidth))
        }
        val heights = IntArray((count + columns - 1) / columns)
        fields.forEachIndexed { i, cell -> heights[i / columns] = maxOf(heights[i / columns], cell.height) }
        val dividers = if (summaryWidths == null) emptyList() else {
            val line = Constraints.fixed(.5.dp.roundToPx().coerceAtLeast(1), heights[0])
            List(count - 1) { children[count + it].measure(line) }
        }
        layout(width, heights.sum() + (heights.size - 1) * vertical) {
            var y = 0
            var x = 0
            fields.forEachIndexed { i, cell ->
                if (i > 0 && i % columns == 0) {
                    y += heights[i / columns - 1] + vertical
                    x = 0
                }
                cell.placeRelative(x, y)
                x += cell.width + gap
                dividers.getOrNull(i)?.placeRelative(x - gap / 2, y)
            }
        }
    }
}
