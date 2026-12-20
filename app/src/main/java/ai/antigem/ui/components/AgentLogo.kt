package ai.antigem.ui.components

import ai.antigem.R
import ai.antigem.domain.model.AgentKind
import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource

/**
 * Artwork that identifies an agent.
 *
 * - [Antigravity press icon](https://antigravity.google/press/)
 * - [Claude Code site icon](https://claude.com/icon.svg)
 * - [OpenCode transparent logos](https://opencode.ai/brand#logo)
 * - `codex-app-ga-logo` from [OpenAI's VS Code extension](https://marketplace.visualstudio.com/items?itemName=openai.chatgpt)
 * - [DeepSeek Harness site icon](https://www.deepseek.com/harness/favicon.svg)
 */
@Composable
internal fun AgentLogo(
    agent: AgentKind,
    modifier: Modifier = Modifier,
    background: Color = MaterialTheme.colorScheme.surface,
    contentDescription: String? = null,
    monochrome: Boolean = false
) {
    val logo = when (agent) {
        AgentKind.AGY -> R.drawable.agent_logo_antigravity
        AgentKind.CLAUDE -> R.drawable.agent_logo_claude_code
        AgentKind.OPENCODE -> if (background.luminance() < 0.2f) {
            R.drawable.agent_logo_opencode_on_dark
        } else {
            R.drawable.agent_logo_opencode_on_light
        }
        AgentKind.CODEX -> R.drawable.agent_logo_codex
        AgentKind.DSH -> R.drawable.agent_logo_deepseek_harness
        AgentKind.LOCAL -> null
    }
    if (logo == null) {
        val tint = if (monochrome) {
            (if (background.luminance() < .2f) Color.White else Color.Black).copy(alpha = .8f)
        } else agent.accent()
        Icon(Icons.Outlined.Memory, contentDescription, tint = tint, modifier = modifier)
    } else {
        Image(
            painterResource(logo), contentDescription, modifier = modifier,
            colorFilter = if (!monochrome) null else if (background.luminance() < .2f) onDark else onLight
        )
    }
}


// Soften repeated session marks in the color filter to avoid an extra alpha layer per row.
private fun greyLogo(offset: Float) = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
    .15f, .50f, .05f, 0f, offset,
    .15f, .50f, .05f, 0f, offset,
    .15f, .50f, .05f, 0f, offset,
    0f, 0f, 0f, .72f, 0f
)))

private val onDark = greyLogo(68f)
private val onLight = greyLogo(0f)
