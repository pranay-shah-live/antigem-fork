package ai.antigem.ui.components

import ai.antigem.i18n.L
import ai.antigem.theme.ChatType
import ai.antigem.theme.LocalChatType
import ai.antigem.ui.components.feedselect.*
import ai.antigem.ui.foundation.LocalReducedMotion
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ChatTableUiTest {
    @get:Rule val compose = createComposeRule()

    private fun table(rows: Int = 7, columns: Int = 10) = MarkdownBlock.Table(
        headers = List(columns) { "Field ${it + 1}" },
        rows = List(rows) { r -> List(columns) { c -> "R${r + 1}C${c + 1}" } },
        alignments = List(columns) { TableAlignment.LEFT }
    )

    @Composable
    private fun Sample(block: MarkdownBlock.Table, large: Boolean = false, reduced: Boolean = true) {
        MaterialTheme {
            CompositionLocalProvider(
                LocalChatType provides ChatType.answer,
                LocalTalkBackOn provides true,
                LocalReducedMotion provides reduced,
                LocalDensity provides Density(LocalDensity.current.density, if (large) 1.7f else 1f),
                LocalLayoutDirection provides if (large) LayoutDirection.Rtl else LayoutDirection.Ltr
            ) {
                Column(Modifier.width(280.dp).verticalScroll(rememberScrollState())) {
                    MarkdownTableView(block)
                }
            }
        }
    }

    private fun action(label: String) = compose.onNodeWithContentDescription(label)
    private fun value(text: String) = compose.onNodeWithText(text, useUnmergedTree = true)

    @Test fun singleCardChoiceSurvivesGridStreamingAndRestoration() {
        val restoration = StateRestorationTester(compose)
        var rows by mutableIntStateOf(7)
        restoration.setContent { Sample(table(rows), large = true) }
        action(L.components.markdown.tableGrid).assertIsSelected()
        action(L.components.markdown.tableCards).performClick()
        action(L.components.markdown.tableCards).assertIsSelected()
        value("R1C10").assertDoesNotExist()
        action(L.components.markdown.tableRow(1) + ", " + L.components.markdown.tableMoreFields(6)).performClick()
        compose.runOnIdle { rows++ }
        restoration.emulateSavedInstanceStateRestore()
        action(L.components.markdown.tableCards).assertIsSelected()
        value("R1C10").assertExists()
        value("R2C10").assertDoesNotExist()
        action(L.components.markdown.tableGrid).performClick()
        action(L.components.markdown.tableGrid).assertIsSelected()
        value("R2C10").assertExists()
        compose.runOnIdle { rows++ }
        restoration.emulateSavedInstanceStateRestore()
        action(L.components.markdown.tableGrid).assertIsSelected()
        action(L.components.markdown.tableCards).performClick()
        value("R1C10").assertExists()
        value("R2C10").assertDoesNotExist()
    }

    @Test fun expandAllIncludesFoldedRowsAndFoldingIsIndependentOfFields() {
        compose.setContent { Sample(table()) }
        action(L.components.markdown.tableCards).performClick()
        value("R6C1").assertDoesNotExist()
        action(L.components.markdown.tableExpandAll).performClick()
        value("R1C10").assertExists()
        value("R7C10").assertExists()
        action(L.components.markdown.tableCollapseAll).performClick()
        value("R1C10").assertDoesNotExist()
        action(L.components.markdown.tableShowAllRows(7)).performClick()
        value("R7C1").assertExists()
        value("R7C10").assertDoesNotExist()
        action(L.components.markdown.tableFewerRows).performClick()
        value("R6C1").assertDoesNotExist()
    }

    @Test fun disclosureAnimatesBelowTheTappedRowAndCanReverse() {
        compose.setContent { Sample(table(rows = 2), reduced = false) }
        action(L.components.markdown.tableCards).performClick()
        fun top(text: String) = value(text).fetchSemanticsNode().positionInRoot.y
        val first = top("R1C1")
        val second = top("R2C1")
        val prefix = L.components.markdown.tableRow(1) + ", "
        compose.mainClock.autoAdvance = false
        try {
            action(prefix + L.components.markdown.tableMoreFields(6)).performClick()
            compose.mainClock.advanceTimeBy(96)
            assertEquals(first, top("R1C1"), 1f)
            assertTrue(top("R2C1") > second)
            action(prefix + L.components.markdown.tableHideFields).performClick()
        } finally {
            compose.mainClock.autoAdvance = true
        }
        value("R1C10").assertDoesNotExist()
        assertEquals(second, top("R2C1"), 1f)
    }

    @Test fun fourColumnCardsShowEveryValueWithoutAnExtraAction() {
        compose.setContent { Sample(table(rows = 2, columns = 4)) }
        action(L.components.markdown.tableCards).performClick()
        action(L.components.markdown.tableCards).assertIsSelected()
        value("R2C4").assertExists()
        action(L.components.markdown.tableExpandAll).assertDoesNotExist()
    }

    @Test fun wideTablesOpenInGridAndScrollTheFirstColumnOffscreenWithItsHeader() {
        compose.setContent { Sample(table(rows = 2)) }
        action(L.components.markdown.tableGrid).assertIsSelected()
        value("Field 1").assertIsDisplayed()
        value("R1C1").assertIsDisplayed()
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(10_000f, 0f) }
        value("Field 10").assertIsDisplayed()
        value("R1C10").assertIsDisplayed()
        value("Field 1").assertIsNotDisplayed()
        value("R1C1").assertIsNotDisplayed()
    }

    @Test fun twoColumnsRetainTheGridEvenWithLargeText() {
        compose.setContent { Sample(table(rows = 2, columns = 2), large = true) }
        action(L.components.markdown.tableCards).assertDoesNotExist()
        value("Field 1").assertExists()
        value("R2C2").assertExists()
    }

    @Test fun partialSelectionCopiesOnlyTheValueAndSelectAllIncludesHiddenCells() {
        val block = table()
        lateinit var selection: FeedSelectionState
        compose.setContent {
            selection = rememberFeedSelectionState(
                indexOf = { 0 }, keyAt = { "table" }, itemText = { block.feedPlainText { it } },
                replyOf = { "table" to "table" }, preferWholeItemText = { true }
            )
            CompositionLocalProvider(LocalFeedItem provides "table", LocalFeedSelection provides selection) {
                Sample(block)
            }
        }
        compose.runOnIdle {
            val start = FeedAnchor("table", tablePart(1, 1, 10), 0)
            selection.begin(FeedRange(start, start.copy(offset = 4)), handles = false, island = null)
            assertEquals("R1C2", selection.selectedText())
            selection.selectAll()
            assertEquals(block.feedPlainText { it }, selection.selectedText())
        }
    }
}
