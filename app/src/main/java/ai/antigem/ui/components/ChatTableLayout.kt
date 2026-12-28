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
    // null opens in Grid until the user chooses a view for this table.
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
 * Widths in pixels, including cell padding. Wide grids scroll at their natural column widths.
 * Row zero is the header. The caller supplies only the rows being presented.
 */
internal inline fun chatGridWidths(
    columns: Int,
    rows: Int,
    available: Int,
    minimum: Int,
    maximum: Int,
    cellWidth: (row: Int, column: Int) -> Int
): IntArray {
    val widths = IntArray(columns) { minimum }
    for (r in 0..rows) {
        for (c in widths.indices) {
            if (widths[c] == maximum) continue
            widths[c] = cellWidth(r, c).coerceIn(widths[c], maximum)
        }
    }
    val total = widths.sumOf { it.toLong() }
    if (total in 1L until available.toLong() && available != Int.MAX_VALUE) {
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
