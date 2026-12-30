package ai.antigem.ui.components

import ai.antigem.i18n.L
import ai.antigem.theme.GeminiTheme
import ai.antigem.ui.components.feedselect.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ThinkingSelectionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun completedThoughtSelectsOnlyItsBodyAndReleasesSelectionWhenCollapsed() {
        val live = mutableStateOf(true)
        lateinit var feed: FeedSelectionState
        compose.setContent {
            GeminiTheme(darkTheme = false) {
                val list = rememberLazyListState()
                val keys = listOf("thought", "answer")
                feed = rememberFeedSelectionState(
                    indexOf = { keys.indexOf(it) }, keyAt = { keys.getOrNull(it) },
                    itemText = { if (it == "answer") "Outside" else null }, replyOf = { "answer" to "answer" }
                )
                FeedSelectionLayer(feed, list, Modifier.fillMaxSize()) {
                    LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
                        item("thought") {
                            CompositionLocalProvider(LocalFeedItem provides "thought", LocalFeedIsland provides "thought") {
                                ThinkingAccordion("Alpha\n\n```kt\nexample()\n```\n\nOmega", null, live.value)
                            }
                        }
                        item("answer") {
                            CompositionLocalProvider(LocalFeedItem provides "answer") {
                                MarkdownBlockView(MarkdownBlock.Paragraph("Outside"))
                            }
                        }
                    }
                }
            }
        }
        // Explicitly expand the live preview, then finish just this step.
        compose.onNodeWithText(L.components.thinkingAccordion.thinking).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Alpha").fetchSemanticsNodes().isNotEmpty() }
        fun press(word: String) {
            compose.onNodeWithText(word).performTouchInput { longClick(Offset(8f, center.y)) }
        }
        press("Alpha")
        compose.runOnIdle {
            assertNull(feed.range)
            live.value = false
        }
        press("Alpha")
        compose.runOnIdle {
            assertEquals("thought", feed.island)
            feed.selectAll()
            assertEquals(listOf("Alpha", "example()", "Omega"), feed.selectedText().lines().filter { it.isNotBlank() })
        }
        compose.onNodeWithText(L.components.thinkingAccordion.thinkingProcess).performClick()
        compose.runOnIdle { assertNull(feed.range) }
        press("Outside")
        compose.runOnIdle {
            assertNotNull(feed.range)
            assertNull(feed.island)
            feed.selectAll()
            assertEquals("Outside", feed.selectedText())
        }
    }
}
