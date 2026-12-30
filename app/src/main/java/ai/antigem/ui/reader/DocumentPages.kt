package ai.antigem.ui.reader

import ai.antigem.i18n.L
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlin.math.roundToInt

/** Coordinates belong to the actual page images, excluding fit margins and page gaps. */
internal class ReaderViewport {
    var zoom by mutableFloatStateOf(1f)
    var pan by mutableStateOf(Offset.Zero)
    var viewport: LayoutCoordinates? = null
    val pages = mutableMapOf<Int, LayoutCoordinates>()

    fun fit() { zoom = 1f; pan = Offset.Zero }

    private fun bounds(index: Int): Rect? {
        val host = viewport?.takeIf { it.isAttached } ?: return null
        val image = pages[index]?.takeIf { it.isAttached } ?: return null
        return host.localBoundingBoxOf(image, clipBounds = false).takeUnless { it.isEmpty }
    }

    fun hit(point: Offset) = pages.keys.firstOrNull { bounds(it)?.contains(point) == true }

    fun region(index: Int, a: Offset, b: Offset): Rect? {
        val page = bounds(index) ?: return null
        val size = viewport?.size ?: return null
        fun x(value: Float) = ((value.coerceIn(0f, size.width.toFloat()) - page.left) / page.width).coerceIn(0f, 1f)
        fun y(value: Float) = ((value.coerceIn(0f, size.height.toFloat()) - page.top) / page.height).coerceIn(0f, 1f)
        return Rect(x(minOf(a.x, b.x)), y(minOf(a.y, b.y)), x(maxOf(a.x, b.x)), y(maxOf(a.y, b.y)))
            .takeUnless { it.isEmpty }
    }

    fun visible(index: Int) = region(index, Offset.Zero, Offset(Float.MAX_VALUE, Float.MAX_VALUE))
}

private val night = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
    -1f,0f,0f,0f,255f, 0f,-1f,0f,0f,255f, 0f,0f,-1f,0f,255f, 0f,0f,0f,1f,0f
)))
private val sepia = ColorFilter.colorMatrix(ColorMatrix().apply { setToScale(1f, .94f, .81f, 1f) })

@Composable
internal fun DocumentPages(
    doc: ReaderDocument, view: ReaderViewport, list: LazyListState, pager: PagerState,
    continuous: Boolean, paper: Paper, match: PdfPage?, selecting: Boolean,
    area: PageArea?, onArea: (PageArea?) -> Unit
) {
    val select by rememberUpdatedState(onArea)
    val gestures = if (selecting) Modifier.pointerInput(view) {
        val threshold = 8.dp.toPx()
        awaitEachGesture {
            // Use the entire stroke, including the first contact and release coordinates.
            val down = awaitFirstDown(requireUnconsumed = false)
            val anchor = down.position
            val page = view.hit(anchor) ?: return@awaitEachGesture
            down.consume()
            select(null)
            do {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                if (change.isConsumed) { select(null); break }
                val rect = view.region(page, anchor, change.position)
                val image = view.pages[page]?.size
                select(if (rect != null && image != null &&
                    rect.width * image.width >= threshold && rect.height * image.height >= threshold) PageArea(page, rect) else null)
                change.consume()
            } while (change.pressed)
        }
    } else Modifier.pointerInput(view, continuous) {
        // Single-finger vertical motion and fling stay with LazyColumn. Only take over
        // for a pinch, or for panning an enlarged page in the horizontal pager.
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var pinching = false
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed } >= 2) pinching = true
                val old = view.zoom
                if (!pinching && old == 1f) continue
                val focus = event.calculateCentroid(useCurrent = false)
                if (focus == Offset.Unspecified) continue
                val delta = event.calculatePan()
                val scale = (old * event.calculateZoom()).coerceIn(1f, 6f)
                val ratio = scale / old
                val pivot = focus - Offset(size.width / 2f, size.height / 2f)
                val proposed = pivot + (view.pan - pivot) * ratio + delta
                val limitX = size.width * (scale - 1f) / 2
                val limitY = size.height * (scale - 1f) / 2
                view.pan = Offset(proposed.x.coerceIn(-limitX, limitX),
                    if (continuous) 0f else proposed.y.coerceIn(-limitY, limitY))
                if (pinching && continuous && (scale != old || delta.y != 0f)) {
                    val offset = (list.firstVisibleItemScrollOffset + focus.y) * ratio - focus.y - delta.y
                    list.requestScrollToItem(list.firstVisibleItemIndex, offset.roundToInt())
                }
                view.zoom = scale
                if (pinching || !continuous) event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }
    // Leave the system Back gesture at the sides. Scaling the viewport as one
    // layer preserves the scroll position and keeps both page edges reachable.
    val inset = if (selecting) Modifier.graphicsLayer {
        val scale = (1f - 56.dp.toPx() / size.width.coerceAtLeast(1f)).coerceIn(.76f, 1f)
        scaleX = scale
        scaleY = scale
    } else Modifier
    BoxWithConstraints(Modifier.fillMaxSize().then(inset).clipToBounds()
        .onGloballyPositioned { view.viewport = it }.then(gestures)) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        if (width == 0 || height == 0) return@BoxWithConstraints
        val pageContent: @Composable (Int) -> Unit = { index ->
            PageImage(doc, index, width, height, view, continuous, paper,
                match?.takeIf { it.index == index }?.highlights.orEmpty(),
                area?.takeIf { it.index == index }?.rect)
        }
        if (continuous) {
            LazyColumn(state = list, modifier = Modifier.fillMaxSize(), userScrollEnabled = !selecting,
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(doc.count, key = { it }) { index -> pageContent(index) }
            }
        } else {
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), pageSpacing = 6.dp,
                userScrollEnabled = !selecting && view.zoom == 1f) { index -> pageContent(index) }
        }
    }
}

@Composable
private fun PageImage(
    doc: ReaderDocument, index: Int, width: Int, height: Int, view: ReaderViewport,
    continuous: Boolean, paper: Paper, highlights: List<Rect>, selection: Rect?
) {
    var bitmap by remember(doc, index) { mutableStateOf(doc.cached(index)) }
    var failed by remember(doc, index) { mutableStateOf(false) }
    LaunchedEffect(doc, index) {
        if (bitmap == null) try { bitmap = doc.load(index) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    DisposableEffect(view, index) { onDispose { view.pages.remove(index) } }
    val loaded = bitmap
    val aspect = loaded?.let { it.width.toFloat() / it.height } ?: doc.ratio(index)
    // Resolve zoom in layout so vertical scrolling, accessibility bounds, and export
    // see the same page. Cap pathological page dimensions before creating constraints.
    Box(Modifier.fillMaxWidth().clipToBounds().layout { measurable, _ ->
        val baseWidth = if (continuous) width.toFloat() else minOf(width.toFloat(), height * aspect)
        val w = minOf(baseWidth * view.zoom, 32000f, 32000f * aspect).roundToInt().coerceAtLeast(1)
        val h = (w / aspect).roundToInt().coerceIn(1, 32000)
        val image = measurable.measure(Constraints.fixed(w, h))
        val boxHeight = if (continuous) h.coerceAtLeast(72.dp.roundToPx()) else height
        layout(width, boxHeight) {
            val dx = ((w - width) / 2f).coerceAtLeast(0f)
            val dy = ((h - boxHeight) / 2f).coerceAtLeast(0f)
            image.place(((width - w) / 2f + view.pan.x.coerceIn(-dx, dx)).roundToInt(),
                ((boxHeight - h) / 2f + view.pan.y.coerceIn(-dy, dy)).roundToInt())
        }
    }.onGloballyPositioned { view.pages[index] = it }, contentAlignment = Alignment.Center) {
        when {
            failed -> Text(L.capture.pdfFailed, Modifier.padding(12.dp), color = Color.White)
            loaded == null -> CircularProgressIndicator(Modifier.size(32.dp))
            else -> {
                val image = remember(loaded) { loaded.asImageBitmap() }
                Image(image, L.capture.pageOf(index + 1, doc.count), contentScale = ContentScale.FillBounds,
                    colorFilter = when (paper) {
                        Paper.NIGHT -> night
                        Paper.SEPIA -> sepia
                        Paper.ORIGINAL -> null
                    },
                    modifier = Modifier.fillMaxSize().drawWithContent {
                        drawContent()
                        for (r in highlights) drawRect(Color(0x77ffbd00),
                            Offset(r.left * size.width, r.top * size.height), Size(r.width * size.width, r.height * size.height))
                        if (selection != null) {
                            val origin = Offset(selection.left * size.width, selection.top * size.height)
                            val extent = Size(selection.width * size.width, selection.height * size.height)
                            drawRect(Color(0x402572ff), origin, extent)
                            drawRect(Color(0xff317eff), origin, extent, style = Stroke(2.dp.toPx()))
                        }
                    })
            }
        }
    }
}
