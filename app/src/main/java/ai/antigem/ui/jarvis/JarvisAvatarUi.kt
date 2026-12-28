package ai.antigem.ui.jarvis

import ai.antigem.ui.settings.components.SettingsActions
import ai.antigem.ui.settings.components.settingsFocusRing
import ai.antigem.data.jarvis.JarvisAvatar
import ai.antigem.i18n.L
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** The user's Jarvis pictures while the custom avatar is on (null = draw the robot). */
@Composable
internal fun jarvisAvatar(): JarvisAvatar.Images? = JarvisAvatar.shown.collectAsState().value

/** Draws a saved (already round) avatar picture as a disc of [radius] around [center]. */
internal fun DrawScope.drawAvatar(img: ImageBitmap, center: Offset, radius: Float, alpha: Float = 1f) {
    val d = (radius * 2f).roundToInt().coerceAtLeast(1)
    drawImage(
        img, IntOffset.Zero, IntSize(img.width, img.height),
        IntOffset((center.x - radius).roundToInt(), (center.y - radius).roundToInt()), IntSize(d, d),
        alpha = alpha.coerceIn(0f, 1f)
    )
}

private const val MAX_ZOOM = 6f

/**
 * Crop screen for a new or existing avatar picture: drag to move it, pinch (or the slider) to zoom, rotate in quarter
 * turns; the circle shows what the orb will show. [onSave] gets the (possibly rotated) original and the round result.
 * The home-screen icon dialog uses it too, with its own [title], [hint] and [render] (a launcher icon, not a circle).
 */
@Composable
internal fun AvatarCropDialog(
    source: Bitmap,
    onDismiss: () -> Unit,
    title: String = L.jarvis.settings.avatarAdjustTitle,
    hint: String = L.jarvis.settings.avatarAdjustHint,
    render: (src: Bitmap, viewport: Float, scale: Float, offX: Float, offY: Float) -> Bitmap = JarvisAvatar::renderRound,
    onSave: (source: Bitmap, round: Bitmap) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var src by remember { mutableStateOf(source) }
    var zoom by remember { mutableFloatStateOf(1f) }
    // Store pan in viewport units so resizing a floating window preserves the crop.
    var offset by remember { mutableStateOf(Offset.Zero) }
    var busy by remember { mutableStateOf(false) }
    val image = remember(src) { src.asImageBitmap() }
    Dialog(onDismissRequest = { if (!busy) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.padding(16.dp).widthIn(max = 420.dp)
        ) {
            BoxWithConstraints(Modifier.padding(16.dp)) {
                // fits a small or landscape screen too: the buttons below need about 230 dp
                val side = minOf(maxWidth, 320.dp, (maxHeight - 230.dp).coerceAtLeast(140.dp))
                val v = with(LocalDensity.current) { side.toPx() }.coerceAtLeast(1f)
                val base = v / minOf(src.width, src.height).coerceAtLeast(1)
                fun limit(z: Float) = Offset(
                    ((src.width * base * z / v - 1f) / 2f).coerceAtLeast(0f),
                    ((src.height * base * z / v - 1f) / 2f).coerceAtLeast(0f)
                )
                fun transform(z: Float, pan: Offset = Offset.Zero): Boolean {
                    if (busy) return false
                    val next = z.coerceIn(1f, MAX_ZOOM)
                    val max = limit(next)
                    val at = offset * (next / zoom) + pan
                    val moved = Offset(at.x.coerceIn(-max.x, max.x), at.y.coerceIn(-max.y, max.y))
                    if (zoom == next && moved == offset) return false
                    offset = moved
                    zoom = next
                    return true
                }
                // The picture moves physically under the crop circle, including in RTL.
                fun move(dx: Int, dy: Int): Boolean {
                    val max = limit(zoom)
                    return transform(zoom, Offset(dx * maxOf(.05f, max.x / 10), dy * maxOf(.05f, max.y / 10)))
                }
                fun position(value: Float, limit: Float) = if (limit <= 0f) 50
                    else (50f + 50f * value / limit).roundToInt().coerceIn(0, 100)
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth().semantics { heading() })
                    Canvas(
                        Modifier.size(side).clip(RoundedCornerShape(8.dp)).settingsFocusRing()
                            .onKeyEvent {
                                if (it.type != KeyEventType.KeyDown) false else when (it.key) {
                                    Key.DirectionLeft -> move(-1, 0)
                                    Key.DirectionRight -> move(1, 0)
                                    Key.DirectionUp -> move(0, -1)
                                    Key.DirectionDown -> move(0, 1)
                                    else -> false
                                }
                            }.semantics {
                                val max = limit(zoom)
                                contentDescription = L.components.a11y.image
                                stateDescription = L.settings.personal.pillPositionValue(
                                    position(offset.x, max.x), position(offset.y, max.y))
                                if (!busy) customActions = buildList {
                                    if (offset.x > -max.x) add(CustomAccessibilityAction(L.settings.extraKeys.moveLeft) { move(-1, 0) })
                                    if (offset.x < max.x) add(CustomAccessibilityAction(L.settings.extraKeys.moveRight) { move(1, 0) })
                                    if (offset.y > -max.y) add(CustomAccessibilityAction(L.settings.extraKeys.moveUp) { move(0, -1) })
                                    if (offset.y < max.y) add(CustomAccessibilityAction(L.settings.extraKeys.moveDown) { move(0, 1) })
                                }
                            }.focusable(enabled = !busy).pointerInput(src, v) {
                                detectTransformGestures { _, pan, gestureZoom, _ ->
                                    transform(zoom * gestureZoom, pan * (1f / v))
                                }
                            }
                    ) {
                        val s = base * zoom
                        val w = src.width * s
                        val h = src.height * s
                        drawImage(
                            image, IntOffset.Zero, IntSize(image.width, image.height),
                            IntOffset((size.width / 2f + offset.x * v - w / 2f).roundToInt(), (size.height / 2f + offset.y * v - h / 2f).roundToInt()),
                            IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1))
                        )
                        val circle = Path().apply { addOval(Rect(Offset.Zero, size)) }
                        clipPath(circle, ClipOp.Difference) { drawRect(Color.Black.copy(alpha = 0.6f)) }
                        drawCircle(Color.White.copy(alpha = 0.85f), radius = (size.minDimension / 2f - 1.dp.toPx()).coerceAtLeast(0f), style = Stroke(1.5.dp.toPx()))
                    }
                    Text(
                        hint, fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), modifier = Modifier.fillMaxWidth()
                    )
                    Slider(
                        value = zoom, valueRange = 1f..MAX_ZOOM, enabled = !busy,
                        modifier = Modifier.semantics {
                            contentDescription = L.settings.personal.cropZoom
                            stateDescription = L.settings.shell.percent((zoom * 100).roundToInt())
                        },
                        onValueChange = { transform(it) }
                    )
                    SettingsActions(Modifier.fillMaxWidth()) {
                        TextButton(enabled = !busy, onClick = {
                            busy = true
                            val current = src
                            scope.launch {
                                val turned = withContext(Dispatchers.Default) { JarvisAvatar.rotate90(current) }
                                if (turned != null) { src = turned; zoom = 1f; offset = Offset.Zero }
                                busy = false
                            }
                        }) { Text(L.jarvis.settings.avatarRotate) }
                        TextButton(enabled = !busy, onClick = { zoom = 1f; offset = Offset.Zero }) { Text(L.jarvis.settings.avatarReset) }
                    }
                    SettingsActions(Modifier.fillMaxWidth(), Arrangement.End) {
                        TextButton(enabled = !busy, onClick = onDismiss) { Text(L.common.cancel) }
                        Button(enabled = !busy, onClick = {
                            busy = true
                            val cur = src
                            val scale = base * zoom
                            val o = offset * v
                            scope.launch {
                                val round = withContext(Dispatchers.Default) {
                                    try { render(cur, v, scale, o.x, o.y) } catch (_: Throwable) { null }
                                }
                                if (round == null) {
                                    busy = false
                                    Toast.makeText(context, L.jarvis.settings.avatarCouldNotSave, Toast.LENGTH_SHORT).show()
                                } else {
                                    onSave(cur, round)
                                }
                            }
                        }) { Text(L.common.save) }
                    }
                }
            }
        }
    }
}
