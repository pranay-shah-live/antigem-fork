package ai.antigem.ui.components

internal const val TablePreviewRows = 5
internal const val TableSummaryColumns = 4

/** Keep short fields aligned. A wide field can borrow space from shorter neighbors.
 * Return null when the labels and values need a vertical layout. */
internal fun tableSummaryWidths(natural: IntArray, available: Int, gap: Int): IntArray? {
    var space = available - gap * (natural.size - 1)
    if (natural.sumOf { it.toLong() } > space) return null
    val widths = IntArray(natural.size)
    var remaining = natural.size
    for (index in natural.indices.sortedByDescending { natural[it] }) {
        val width = maxOf(natural[index], space / remaining)
        widths[index] = width
        space -= width
        remaining--
    }
    return widths
}

/** A choice belongs to one Markdown block. Only exceptions to the bulk choice need saving. */
internal data class ChatTableState(
    val cards: Boolean? = null,
    val showAllRows: Boolean = false,
    val expandFields: Boolean = false,
    val exceptions: Set<Int> = emptySet()
) {
    fun expanded(row: Int): Boolean = expandFields != (row in exceptions)

    fun toggleRow(row: Int): ChatTableState =
        copy(exceptions = if (row in exceptions) exceptions - row else exceptions + row)

    fun allExpanded(rowCount: Int): Boolean {
        if (rowCount > TablePreviewRows && !showAllRows) return false
        val changed = exceptions.count { it in 0 until rowCount }
        return if (expandFields) changed == 0 else changed == rowCount
    }

    fun toggleAll(rowCount: Int): ChatTableState {
        val open = !allExpanded(rowCount)
        return copy(showAllRows = open, expandFields = open, exceptions = emptySet())
    }
}

/**
 * Widths in pixels, including cell padding. A null result selects cards. Stop as soon as
 * overflow is certain so a ten-column table on a phone needs no speculative text layouts.
 * Row zero is the header. The caller supplies only the rows being presented.
 */
internal inline fun chatGridWidths(
    columns: Int,
    rows: Int,
    available: Int,
    minimum: Int,
    maximum: Int,
    allowCards: Boolean,
    cellWidth: (row: Int, column: Int) -> Int
): IntArray? {
    val adaptive = allowCards && rows > 0 && columns >= 3
    var total = columns.toLong() * minimum
    if (adaptive && total > available) return null
    val widths = IntArray(columns) { minimum }
    for (r in 0..rows) {
        for (c in widths.indices) {
            if (widths[c] == maximum) continue
            val measured = cellWidth(r, c).coerceIn(widths[c], maximum)
            total += measured - widths[c]
            widths[c] = measured
            if (adaptive && total > available) return null
        }
    }
    if (total > available && columns >= 3 && available >= 2 * minimum) {
        // Leave room to see a whole value alongside the pinned identifier, even in split screen.
        widths[0] = widths[0].coerceAtMost(available / 2)
        for (c in 1 until columns) widths[c] = widths[c].coerceAtMost(available - widths[0])
    } else if (total in 1L until available.toLong() && available != Int.MAX_VALUE) {
        var remaining = available - total.toInt()
        for (c in widths.indices) {
            val share = if (c == columns - 1) remaining else ((available - total) * widths[c] / total).toInt()
            val add = share.coerceAtMost(maximum - widths[c])
            widths[c] += add
            remaining -= add
        }
    }
    return widths
}
