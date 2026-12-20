// Adapted from Mangi-11/Eta 0fbbd4b, MarkdownStyle.kt and MarkdownContent.kt,
// GPL-3.0, 2026-12-15. AntiGem keeps one lazy item per parsed block.
package ai.antigem.ui.components

import ai.antigem.theme.ChatType
import ai.antigem.theme.LocalChatType
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.unit.LayoutDirection
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface

@Immutable
internal data class MessageInk(val base: Color, val primary: Color, val dark: Boolean, val thinking: Boolean) {
    private fun tint(light: Float, night: Float) = base.copy(alpha = if (dark) night else light)
    val body = if (thinking) tint(.56f, .66f) else tint(.86f, .88f)
    val strong = if (thinking) tint(.74f, .80f) else base.copy(alpha = .95f)
    val quote = if (thinking) tint(.52f, .62f) else tint(.76f, .80f)
    val secondary = if (thinking) tint(.44f, .54f) else tint(.52f, .65f)
    val marker = if (thinking) tint(.40f, .48f) else tint(.44f, .54f)
    val border = tint(.075f, .13f)
    val rule = tint(.065f, .11f)
    val quoteFill = tint(.034f, .065f)
    val rail = tint(.18f, .28f)
    val codeHeader = tint(.025f, .045f)
    val tableHeader = tint(.038f, .075f)
    val inlineFill = tint(.045f, .07f)
    val inlineText = lerp(if (dark) Color(0xFFD8C6FA) else Color(0xFF654187), primary, .15f)
        .copy(alpha = if (thinking) strong.alpha else 1f)
}

@Composable
internal fun messageInk(): MessageInk? {
    val type = LocalChatType.current ?: return null
    val colors = MaterialTheme.colorScheme
    val base = colors.onSurface.copy(alpha = 1f)
    val primary = colors.primary
    val surface = colors.surface
    return remember(type, base, primary, surface) {
        MessageInk(base, primary, surface.luminance() < .5f, type === ChatType.thinking)
    }
}

@Composable
internal fun Modifier.messagePanel(): Modifier {
    val colors = MaterialTheme.colorScheme
    return messagePanel(colors.surfaceContainer, messageInk()?.border ?: colors.onSurface.copy(alpha = .1f))
}

@Composable
internal fun Modifier.messagePanel(background: Color, border: Color) =
    squircleSurface(color = background, cornerRadius = 12.dp)
        .squircleBorder(width = .5.dp, color = border, cornerRadius = 12.dp)

// Shared rich views retain their own margins outside the chat.
@Composable
internal fun Modifier.blockMargin(vertical: Dp): Modifier =
    if (LocalChatType.current == null) padding(vertical = vertical) else this

internal val MarkdownBlock.isWork: Boolean
    get() = this is MarkdownBlock.AgentThought || this is MarkdownBlock.AgentTool

private val MarkdownBlock.listDepth: Int?
    get() = when (this) {
        is MarkdownBlock.Bullet -> indent
        is MarkdownBlock.Numbered -> indent
        is MarkdownBlock.Task -> indent
        else -> null
    }

internal val MarkdownBlock.continuation: Int
    get() = when (this) {
        is MarkdownBlock.Code -> indent
        is MarkdownBlock.Math -> indent
        is MarkdownBlock.Blockquote -> indent
        is MarkdownBlock.Alert -> indent
        is MarkdownBlock.Table -> indent
        is MarkdownBlock.Paragraph -> indent
        else -> 0
    }

@Composable
internal fun blockGap(previous: MarkdownBlock?, current: MarkdownBlock): Dp {
    val type = LocalChatType.current ?: return 0.dp
    return LocalDensity.current.markdownGap(previous, current, thinking = type === ChatType.thinking)
}

internal fun Density.markdownGap(previous: MarkdownBlock?, current: MarkdownBlock, thinking: Boolean): Dp {
    if (previous == null) return 0.dp
    val before = previous.listDepth
    val depth = current.listDepth
    if (before != null && depth != null && depth <= before) {
        return if (thinking) 4.dp else 6.dp
    }
    if (previous.isWork && current.isWork) return 0.dp
    val gap = when {
        current.continuation > 0 || (before != null && depth != null) -> {
            val structured = (previous.continuation > 0 && previous !is MarkdownBlock.Paragraph) ||
                (current.continuation > 0 && current !is MarkdownBlock.Paragraph)
            if (structured) (if (thinking) 6f else 8f) else (if (thinking) 3.5f else 5f)
        }
        else -> (if (thinking) .75f else 1f) * when {
            previous is MarkdownBlock.HorizontalRule || current is MarkdownBlock.HorizontalRule -> 16f
            previous is MarkdownBlock.Header && current is MarkdownBlock.Header -> 8f
            current is MarkdownBlock.Header -> when (current.level) {
                1 -> 22f
                2 -> 20f
                else -> 16f
            }
            previous is MarkdownBlock.Header -> if (current is MarkdownBlock.Math) 10f else 6f
            previous is MarkdownBlock.Math && current is MarkdownBlock.Math -> 12f
            previous is MarkdownBlock.Math || current is MarkdownBlock.Math -> 14f
            previous is MarkdownBlock.Paragraph && depth != null -> 8f
            previous is MarkdownBlock.Paragraph && current is MarkdownBlock.Paragraph -> 11f
            else -> 13f
        }
    }
    return gap.sp.toDp()
}

@Composable
internal fun Modifier.markerReveal(part: Long): Modifier {
    val block = LocalRevealBlock.current ?: return this
    val key = block.key(part)
    return graphicsLayer { alpha = if (key in block.clock.started.value) 1f else 0f }
}

// Keep AntiGem's selectable marker text and draw a consistent geometric mark over it.
internal fun Modifier.bullet(ink: MessageInk, depth: Int) =
    padding(end = 6.dp).widthIn(min = 14.dp).drawBehind {
        val diameter = (if (ink.thinking) 4.dp else 5.dp).toPx()
        val inset = 2.dp.toPx() + diameter / 2
        val center = Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - inset else inset, size.height * .52f)
        when (depth % 3) {
            0 -> drawCircle(ink.marker, diameter / 2, center)
            1 -> drawCircle(ink.marker, diameter / 2, center, style = Stroke(1.2.dp.toPx()))
            else -> {
                val side = (if (ink.thinking) 3.5.dp else 4.dp).toPx()
                drawRoundRect(ink.marker, center - Offset(side / 2, side / 2), Size(side, side), CornerRadius(1.dp.toPx()))
            }
        }
    }

@Composable
internal fun TaskMarker(checked: Boolean, ink: MessageInk) {
    val height = with(LocalDensity.current) { LocalChatType.current!!.body.lineHeight.toDp() }
    val shape = RoundedCornerShape(4.dp)
    Box(Modifier.markerReveal(0L).padding(end = 6.dp).height(height), contentAlignment = Alignment.CenterStart) {
        Box(
            Modifier.size(15.dp).clip(shape)
                .then(if (checked) Modifier.background(ink.primary) else Modifier.border(1.4.dp, ink.marker, shape)),
            contentAlignment = Alignment.Center
        ) {
            if (checked) Icon(rememberSymbolPainter(MiuixIcons.Symbol.Ok), null,
                Modifier.size(11.dp), tint = MaterialTheme.colorScheme.onPrimary)
        }
    }
}
