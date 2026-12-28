package ai.antigem.ui.settings

import ai.antigem.data.render.RenderComponent
import ai.antigem.i18n.L
import ai.antigem.theme.ChatType
import ai.antigem.theme.LocalChatScheme
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Short examples in the syntax accepted by assets/render/GUIDE.md. No WebView or network in Settings. */
internal fun RenderComponent.syntax() = when (this) {
    RenderComponent.CHEM -> "\\ce{2H2 + O2 -> 2H2O}"
    RenderComponent.SMILES -> "C1CCCCC1"
    RenderComponent.FUNCTION_PLOT -> """{"data":[{"fn":"x^2"}]}"""
    RenderComponent.JSXGRAPH -> "board.create('circle', [[0,0], 3]);"
    RenderComponent.MATTER -> "Matter.Composite.add(world,\n  Matter.Bodies.circle(width / 2, 40, 12));"
    RenderComponent.TIKZ -> "\\begin{tikzpicture}\n\\draw (0,0) rectangle (2,1);\n\\end{tikzpicture}"
    RenderComponent.MERMAID -> "graph LR; A --> B"
}

@Composable
internal fun DiagramSample(format: RenderComponent, enabled: Boolean) {
    val colors = LocalChatScheme.current.material
    val labels = L.settings.stemRendering
    val result = if (!enabled) L.common.off + ". " + format.syntax() else when (format) {
        RenderComponent.CHEM -> labels.water
        RenderComponent.SMILES -> labels.cyclohexane
        RenderComponent.FUNCTION_PLOT -> labels.parabola
        RenderComponent.JSXGRAPH -> labels.circle
        RenderComponent.MATTER -> labels.ball
        RenderComponent.TIKZ -> labels.rectangle
        RenderComponent.MERMAID -> labels.flow
    }
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp)
        .background(if (enabled) colors.surface else colors.surfaceContainerHigh, RoundedCornerShape(12.dp))
        .heightIn(min = 88.dp).padding(10.dp)
        .clearAndSetSemantics { contentDescription = format.title + ". " + result },
        contentAlignment = if (enabled) Alignment.Center else Alignment.CenterStart) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            when {
                !enabled -> Text(format.syntax(), style = ChatType.answer.code, color = colors.onSurface)
                format == RenderComponent.CHEM -> Text("2H₂ + O₂ → 2H₂O", fontSize = 19.sp,
                    lineHeight = 25.sp, color = colors.onSurface)
                format == RenderComponent.MERMAID -> Row(verticalAlignment = Alignment.CenterVertically) {
                    @Composable fun node(label: String) {
                        Box(Modifier.background(colors.primaryContainer).border(1.dp, colors.primary)
                            .padding(horizontal = 14.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                            Text(label, color = colors.onPrimaryContainer)
                        }
                    }
                    node("A")
                    Canvas(Modifier.width(48.dp).height(16.dp)) {
                        val tip = Offset(size.width, center.y)
                        val stroke = 1.5.dp.toPx()
                        drawLine(colors.onSurfaceVariant, Offset(0f, center.y), tip, stroke)
                        drawLine(colors.onSurfaceVariant, tip - Offset(7.dp.toPx(), 4.dp.toPx()), tip, stroke)
                        drawLine(colors.onSurfaceVariant, tip - Offset(7.dp.toPx(), -4.dp.toPx()), tip, stroke)
                    }
                    node("B")
                }
                else -> Canvas(Modifier.fillMaxWidth().height(68.dp)) {
                    val u = minOf(size.width / 5, size.height / 2.6f)
                    val pen = 1.75.dp.toPx()
                    fun p(x: Float, y: Float) = center + Offset(x * u, y * u)
                    val axis = colors.onSurface.copy(alpha = .38f)
                    if (format == RenderComponent.FUNCTION_PLOT || format == RenderComponent.JSXGRAPH) {
                        val baseline = if (format == RenderComponent.FUNCTION_PLOT) .85f else 0f
                        for (i in -4..4) {
                            val x = i * .5f
                            drawLine(axis.copy(alpha = .09f), p(x, -1.2f), p(x, 1.2f), 1.dp.toPx())
                        }
                        drawLine(axis, p(-2.2f, baseline), p(2.2f, baseline), 1.dp.toPx())
                        drawLine(axis, p(0f, -1.2f), p(0f, 1.2f), 1.dp.toPx())
                    }
                    when (format) {
                        RenderComponent.SMILES -> {
                            fun point(i: Int) = p(cos(i * PI / 3).toFloat(), sin(i * PI / 3).toFloat())
                            repeat(6) { drawLine(colors.onSurface, point(it), point(it + 1), pen) }
                        }
                        RenderComponent.FUNCTION_PLOT -> {
                            val curve = Path().apply {
                                val left = p(-1.4f, -1.11f)
                                val bottom = p(0f, 2.81f)
                                val right = p(1.4f, -1.11f)
                                moveTo(left.x, left.y)
                                quadraticBezierTo(bottom.x, bottom.y, right.x, right.y)
                            }
                            drawPath(curve, colors.primary, style = Stroke(pen))
                        }
                        RenderComponent.JSXGRAPH -> {
                            drawCircle(colors.primary, .95f * u, style = Stroke(pen))
                            drawCircle(colors.tertiary, 3.dp.toPx())
                        }
                        RenderComponent.MATTER -> drawCircle(colors.primary, u * .46f, p(0f, -.45f))
                        RenderComponent.TIKZ -> drawRect(colors.onSurface, p(-1.6f, -.8f), Size(3.2f * u, 1.6f * u),
                            style = Stroke(pen))
                        else -> Unit
                    }
                }
            }
        }
    }
}
