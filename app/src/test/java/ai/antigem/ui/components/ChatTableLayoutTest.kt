package ai.antigem.ui.components

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatTableLayoutTest {
    @Test fun overflowKeepsEveryColumnEvenWhenMinimumWidthsExceedTheViewport() {
        val wide = chatGridWidths(10, 5, 320, 72, 260) { row, column ->
            if (row == 5 && column == 9) 180 else 40
        }
        assertArrayEquals(IntArray(10) { if (it == 9) 180 else 72 }, wide)
        assertArrayEquals(intArrayOf(260, 260),
            chatGridWidths(2, 4, 320, 72, 260) { _, _ -> 320 })
        assertArrayEquals(intArrayOf(72, 72, 72),
            chatGridWidths(3, 0, 180, 72, 260) { _, _ -> 40 })
    }

    @Test fun theWidestCellInAnyVisibleRowCountsEvenJustPastAnExactFit() {
        fun size(available: Int) = chatGridWidths(3, 3, available, 72, 260) { row, column ->
            when {
                row == 0 && column == 1 -> 85
                row == 3 && column == 2 -> 136
                else -> 50
            }
        }
        assertArrayEquals(intArrayOf(72, 85, 136), size(293))
        assertArrayEquals(intArrayOf(72, 85, 136), size(292))
        assertEquals(340, size(340).sum())
    }

    @Test fun wideGridUsesTheSameWidthLimitsForEveryColumn() {
        val widths = chatGridWidths(5, 2, 300, 72, 260) { _, _ -> 280 }
        assertArrayEquals(IntArray(5) { 260 }, widths)
        val tiny = chatGridWidths(5, 2, 110, 72, 260) { _, _ -> 50 }
        assertTrue(tiny.all { it == 72 })
    }

    @Test fun cardSummaryBorrowsSpaceAndStacksWhenItCannotFit() {
        assertArrayEquals(intArrayOf(118, 61, 61),
            tableSummaryWidths(intArrayOf(118, 37, 45), 280, 20))
        assertNull(tableSummaryWidths(intArrayOf(118, 37, 45), 239, 20))
        assertArrayEquals(intArrayOf(70, 70, 70),
            tableSummaryWidths(intArrayOf(25, 25, 50), 250, 20))
    }

    @Test fun oneTapOpensEveryFieldIncludingFoldedRowsAndSubsequentStreamedRows() {
        val partial = ChatTableState().toggleRow(2)
        assertTrue(partial.expanded(2))
        assertFalse(partial.expanded(1))
        val open = partial.toggleAll(7)
        assertTrue(open.showAllRows)
        assertTrue(open.allExpanded(8))
        assertTrue((0..7).all(open::expanded))
        val mixed = open.toggleRow(0).copy(cards = false).copy(cards = true)
        assertFalse(mixed.expanded(0))
        assertTrue(mixed.expanded(7))
        assertFalse(mixed.allExpanded(8))
        val closed = mixed.toggleAll(8).toggleAll(8)
        assertFalse(closed.showAllRows)
        assertTrue((0..7).none(closed::expanded))
    }

    @Test fun openingOnlyThePreviewDoesNotCountAsOpeningEveryRow() {
        val openPreview = (0 until TablePreviewRows).fold(ChatTableState()) { state, i -> state.toggleRow(i) }
        assertTrue(openPreview.allExpanded(TablePreviewRows))
        assertFalse(openPreview.allExpanded(TablePreviewRows + 1))
        assertTrue(openPreview.toggleAll(TablePreviewRows + 1).expanded(TablePreviewRows))
    }
}
