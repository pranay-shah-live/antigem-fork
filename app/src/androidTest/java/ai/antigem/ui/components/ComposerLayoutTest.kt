package ai.antigem.ui.components

import ai.antigem.i18n.L
import ai.antigem.ui.ide.GitPushButton
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ComposerLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun editorKeepsSpaceAfterTheLastGlyphAndPreservesSelection() {
        val state = TextFieldState()
        var result: TextLayoutResult? = null
        compose.setContent {
            BasicTextField(state, modifier = Modifier.width(280.dp).testTag("editor"),
                onTextLayout = { layout -> result = layout() },
                decorator = { inner -> Box { FieldViewport(inner) } })
        }
        val node = compose.onNodeWithTag("editor")
        node.performClick()
        node.performTextInput("iiiiWWWWffff")
        compose.runOnIdle {
            val layout = requireNotNull(result)
            assertEquals(state.text.length, state.selection.end)
            assertTrue(layout.getCursorRect(state.selection.end).right < layout.size.width)
        }
        node.performTextInputSelection(TextRange(4, 8))
        node.performTextInput("X")
        compose.runOnIdle { assertEquals("iiiiXffff", state.text.toString()) }
    }

    @Test fun pushIconAndBadgeAreOneButtonWithTheFullCount() {
        var taps = 0
        compose.setContent { MaterialTheme { GitPushButton(125) { taps++ } } }
        val button = compose.onNodeWithContentDescription("${L.ide.gitSourceControlView.push} (125)")
        button.assertHasClickAction().assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        button.performTouchInput { click(center.copy(x = width * .25f)) }
        button.performTouchInput { click(center.copy(x = width * .80f)) }
        compose.runOnIdle { assertEquals(2, taps) }
    }
}
