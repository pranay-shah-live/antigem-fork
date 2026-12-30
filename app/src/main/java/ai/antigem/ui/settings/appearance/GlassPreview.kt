package ai.antigem.ui.settings.appearance

import ai.antigem.i18n.L
import ai.antigem.theme.LocalUiSurfaceConfig
import ai.antigem.ui.components.uiGlassPanel
import ai.antigem.ui.settings.LocalSettingsPresented
import ai.antigem.ui.settings.components.SettingsPreview
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.BackdropEffectScope

/** A synthetic source can paint directly into the first blur pass. No scene capture,
 * window coordinates, post-layout state change or navigation-settled delay. */
private object Sunset : Backdrop {
    override val isCoordinatesDependent = false

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
        downscaleFactor: Float
    ) {
        val bounds = (density as? BackdropEffectScope)?.size ?: size
        sunset(bounds.width / downscaleFactor, bounds.height / downscaleFactor)
    }
}

// Let the sky, sun rings and ridges cross the lens rim. The same extra space
// supplies real detail for the blur kernel and the refracted pixels at the edge.
internal fun DrawScope.sunset(w: Float, h: Float) {
    val extent = maxOf(w, h)
    val sky = Brush.verticalGradient(
        listOf(Color(0xFF343185), Color(0xFFAD65BE), Color(0xFFFF8D79), Color(0xFFFFCE82)),
        startY = -.22f * h, endY = .75f * h
    )
    drawRect(sky, Offset(-extent, -extent), Size(3 * extent, 3 * extent))
    val sun = Offset(w * .68f, h * .38f)
    val gold = Color(0xFFFFE6A2)
    drawCircle(gold, h * .21f, sun)
    for (ring in 1..3) {
        drawCircle(gold.copy(alpha = .64f), h * (.21f + ring * .075f), sun, style = Stroke(h * .012f))
    }
    fun ridge(color: Color, start: Float, peak: Float, y: Float, end: Float) {
        drawPath(Path().apply {
            moveTo(-extent, h * start)
            lineTo(0f, h * start)
            lineTo(w * peak, h * y)
            lineTo(w, h * end)
            lineTo(w + extent, h * end)
            lineTo(w + extent, h + extent)
            lineTo(-extent, h + extent)
            close()
        }, color)
    }
    ridge(Color(0xFFE45A74), .57f, .26f, .28f, .91f)
    ridge(Color(0xFF7045A6), .56f, .42f, .82f, .38f)
    ridge(Color(0xFF253A87), .72f, .28f, .58f, 1.12f)
    ridge(Color(0xFF089DAE), 1.14f, .76f, .72f, .64f)
    ridge(Color(0xFF12305D), .89f, .48f, 1.04f, .81f)
}

@Composable
internal fun GlassPreview(level: String) {
    val config = LocalUiSurfaceConfig.current
    val style = when {
        !config.live -> L.settings.alpha.solid
        config.liquid != null -> L.settings.glass.liquid
        else -> L.settings.glass.standard
    }
    val description = if (!config.live) L.settings.glass.solidComparison else buildString {
        append(L.settings.glass.comparison(style, level))
        config.liquid?.let {
            append(" ").append(L.settings.glass.saturation).append(" ").append(L.settings.shell.percent(it.saturation))
            append(", ").append(L.settings.glass.refraction).append(" ").append(L.settings.glass.distance(it.refractionDp))
            append(", ").append(L.settings.glass.tint).append(" ").append(L.settings.shell.percent(it.tint))
        }
    }
    SettingsPreview(description) { GlassComparison(style, config.live && LocalSettingsPresented.current) }
}

@Composable
private fun GlassComparison(style: String, live: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (sample in listOf(false, true)) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))) {
                    val height = (maxWidth * .7f).coerceIn(88.dp, 112.dp)
                    val inset = (maxWidth * .09f).coerceIn(8.dp, 14.dp)
                    val shape = RoundedCornerShape(24.dp)
                    val panel = when {
                        !sample -> Modifier
                        live -> Modifier.uiGlassPanel(Sunset, shape)
                        else -> Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, shape)
                    }
                    Box(Modifier.fillMaxWidth().height(height).padding(inset)
                        .drawBehind { sunset(size.width, size.height) }.then(panel),
                        contentAlignment = Alignment.Center) {
                        if (sample) BasicText(L.settings.glass.specimen,
                            style = MaterialTheme.typography.titleLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                            autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 22.sp), maxLines = 1)
                    }
                }
                Text(if (sample) style else L.settings.glass.original,
                    Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
