package ai.antigem.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Placeholder containers normally drop the incoming minimum width. The inner editor
 * can then shrink to its last glyph and clamp the insertion cursor against it, despite
 * empty space in the field. Pass the available width through without imposing the
 * placeholder's minimum height or changing text, selection, IME composition or scrolling.
 */
@Composable
internal fun FieldViewport(field: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth(), propagateMinConstraints = true) { field() }
}
