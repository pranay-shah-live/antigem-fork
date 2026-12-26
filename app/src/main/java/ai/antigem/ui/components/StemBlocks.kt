package ai.antigem.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

/** STEM offline rendering is removed in Antigem Lite; show the block as labeled source code. */
@Composable
fun StemBlockView(
    kind: StemKind,
    code: String,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") complete: Boolean = true
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.small
    ) {
        Text(
            text = "${kind.label}\n$code",
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(10.dp)
        )
    }
}

