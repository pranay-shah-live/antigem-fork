// Adapted from Mangi-11/Eta 0fbbd4b, MarkdownContent.kt, GPL-3.0.
package ai.antigem.ui.components

import ai.antigem.theme.LocalChatType
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** Both layouts keep the feed's original header and data cell numbering. */
internal fun tablePart(row: Int, column: Int, columns: Int) = row.toLong() * (columns + 1L) + column

@Composable
internal fun ChatGridRow(
    values: List<String>, row: Int, widths: IntArray, alignments: List<TableAlignment>,
    ink: MessageInk, talkBack: Boolean
) {
    val density = LocalDensity.current
    val style = LocalChatType.current!!.table
    @Composable fun Cell(column: Int) {
        FormattedInlineText(
            text = values[column],
            style = style.copy(
                color = if (row == 0) ink.strong else ink.body,
                fontWeight = if (row == 0) FontWeight.Bold else FontWeight.Normal,
                textAlign = when (alignments.getOrNull(column)) {
                    TableAlignment.CENTER -> TextAlign.Center
                    TableAlignment.RIGHT -> TextAlign.End
                    else -> TextAlign.Start
                }
            ),
            feedPart = tablePart(row, column, widths.size),
            feedJoin = if (column == 0) "\n" else "\t",
            modifier = Modifier.width(with(density) { widths[column].toDp() }).fillMaxHeight()
                .drawBehind {
                    val stroke = .5.dp.toPx()
                    if (row == 0) drawRect(ink.tableHeader)
                    else drawRect(ink.border, size = Size(size.width, stroke))
                    if (column > 0) {
                        val x = if (layoutDirection == LayoutDirection.Rtl) size.width - stroke else 0f
                        drawRect(ink.border, Offset(x, 0f), Size(stroke, size.height))
                    }
                }.padding(horizontal = 12.dp, vertical = 9.dp)
                .then(if (talkBack) Modifier.semantics {
                    if (row == 0) heading()
                    collectionItemInfo = CollectionItemInfo(row, 1, column, 1)
                } else Modifier)
        )
    }
    Row(Modifier.height(IntrinsicSize.Min)) {
        for (column in widths.indices) Cell(column)
    }
}
