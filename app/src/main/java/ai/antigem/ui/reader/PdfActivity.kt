package ai.antigem.ui.reader

import ai.antigem.i18n.L
import ai.antigem.MainActivity
import ai.antigem.SafeComponentActivity
import ai.antigem.data.files.*
import ai.antigem.redirectToAlphaPreview
import ai.antigem.theme.GeminiTheme
import android.content.*
import android.graphics.Bitmap
import android.net.Uri
import android.os.*
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.*

class PdfActivity : SafeComponentActivity() {
    companion object {
        fun open(context: Context, uri: Uri, name: String) {
            context.startActivity(Intent(context, PdfActivity::class.java).setData(uri)
                .putExtra("name", name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private var worker by mutableStateOf<IBinder?>(null)
    private var failed by mutableStateOf(false)
    private var bound = false
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) { worker = service }
        override fun onServiceDisconnected(name: ComponentName) { failed = true; worker = null }
        override fun onNullBinding(name: ComponentName) { failed = true }
        override fun onBindingDied(name: ComponentName) { failed = true }
    }

    override fun onDestroy() {
        if (bound) unbindService(connection)
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (redirectToAlphaPreview()) return
        val uri = intent.data ?: return finish()
        val name = intent.getStringExtra("name") ?: "Document.pdf"
        bound = runCatching { bindService(Intent(this, PdfWorker::class.java), connection, Context.BIND_AUTO_CREATE) }.getOrDefault(false)
        failed = !bound
        setContent { GeminiTheme { Reader(uri, name) } }
    }

    @Composable
    private fun Reader(uri: Uri, name: String) {
        val prefs = remember { getSharedPreferences("reader_pages", MODE_PRIVATE) }
        val key = remember(uri) { java.util.UUID.nameUUIDFromBytes(uri.toString().toByteArray()).toString() }
        var file by remember { mutableStateOf<File?>(null) }
        var page by rememberSaveable { mutableIntStateOf(prefs.getInt(key, 0)) }
        var frame by remember { mutableStateOf<PdfPage?>(null) }
        var query by rememberSaveable { mutableStateOf("") }
        var highlights by remember { mutableStateOf<List<Rect>>(emptyList()) }
        var matched by remember { mutableStateOf(false) }
        var jump by remember { mutableStateOf("") }
        var searching by remember { mutableStateOf<Job?>(null) }
        var note by remember { mutableStateOf("") }
        var saving by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val service = worker
        val source = file
        val shown = frame?.takeIf { it.index == page && !failed }
        val bitmap = shown?.bitmap
        fun go(index: Int) {
            searching?.cancel()
            highlights = emptyList()
            matched = false
            note = ""
            page = index
        }
        LaunchedEffect(uri) {
            val temp = File(cacheDir, "reader/${java.util.UUID.randomUUID()}/source.pdf")
            try {
                withContext(Dispatchers.IO) {
                    temp.parentFile!!.mkdirs()
                    checkNotNull(contentResolver.openInputStream(uri)).use { input ->
                        temp.outputStream().use { out ->
                            val buffer = ByteArray(65536)
                            var total = 0L
                            while (true) {
                                ensureActive()
                                val n = input.read(buffer)
                                if (n < 0) break
                                total += n
                                require(total <= 256L * 1024 * 1024)
                                out.write(buffer, 0, n)
                            }
                        }
                    }
                }
                file = temp
                awaitCancellation()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
            finally { withContext(NonCancellable + Dispatchers.IO) { temp.parentFile?.deleteRecursively() } }
        }
        LaunchedEffect(source, service, page) {
            if (source == null || service == null || failed || shown != null) return@LaunchedEffect
            frame = null
            try {
                val result = service.page(source, page)
                frame = result
                page = result.index
                val edit = prefs.edit()
                if (!prefs.contains(key) && prefs.all.size >= 100) prefs.all.keys.firstOrNull()?.let { edit.remove(it) }
                edit.putInt(key, page).apply()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
        }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { finish() }) { Icon(Icons.Outlined.Close, L.capture.closePdf) }
                    Text(name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = {
                        FileOpener.view(this@PdfActivity, uri, name, true)?.let { Toast.makeText(this@PdfActivity, it, Toast.LENGTH_LONG).show() }
                    }) { Icon(Icons.Outlined.Launch, L.capture.openExternal) }
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    when {
                        failed -> Text(L.capture.pdfFailed, Modifier.padding(24.dp))
                        bitmap == null || service == null || source == null -> CircularProgressIndicator()
                        else -> key(page) {
                            PageCanvas(bitmap, highlights, { delta -> go((page + delta).coerceIn(0, checkNotNull(shown).count - 1)) }) { crop ->
                                if (!saving) scope.launch {
                                    saving = true
                                    try {
                                        val number = page + 1
                                        val area = Rect(
                                            (crop.left / bitmap.width).coerceIn(0f, 1f), (crop.top / bitmap.height).coerceIn(0f, 1f),
                                            (crop.right / bitmap.width).coerceIn(0f, 1f), (crop.bottom / bitmap.height).coerceIn(0f, 1f)
                                        )
                                        val item = withContext(Dispatchers.IO) { export(service, source, area, number) }
                                        if (!IncomingShare.offerIfFree(listOf(item))) {
                                            note = L.capture.pendingShare
                                            return@launch
                                        }
                                        startActivity(Intent(this@PdfActivity, MainActivity::class.java))
                                        finish()
                                    } catch (e: CancellationException) { throw e }
                                    catch (_: Exception) { note = L.capture.savePageFailed }
                                    finally { saving = false }
                                }
                            }
                        }
                    }
                }
                if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (shown != null && service != null && source != null) {
                    if (note.isNotBlank()) Text(note, Modifier.padding(horizontal = 16.dp))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically) {
                        TextButton({ go(page - 1) }, enabled = page > 0) { Text(L.capture.previous) }
                        OutlinedTextField(jump, { jump = it.filter(Char::isDigit).take(7) }, Modifier.width(108.dp),
                            placeholder = { Text("${page+1} / ${shown.count}") }, singleLine = true)
                        if (jump.isNotEmpty()) TextButton({
                            go(((jump.toIntOrNull() ?: 1) - 1).coerceIn(0, shown.count - 1))
                            jump = ""
                        }) { Text(L.capture.jump) }
                        TextButton({ go(page + 1) }, enabled = page + 1 < shown.count) { Text(L.capture.nextPage) }
                        if (Build.VERSION.SDK_INT >= 35) {
                            OutlinedTextField(query, { searching?.cancel(); query = it.take(128); note = ""; highlights = emptyList(); matched = false },
                                Modifier.width(170.dp), placeholder = { Text(L.capture.find) }, singleLine = true)
                            TextButton({
                                val old = searching
                                if (old != null) { old.cancel(); note = "" }
                                else searching = scope.launch {
                                    try {
                                        val start = if (matched) 1 else 0
                                        for (i in 0 until shown.count step 8) {
                                            val target = (page + start + i) % shown.count
                                            note = L.capture.searchProgress(target+1)
                                            val result = service.page(source, target, query.trim(), minOf(8, shown.count - i))
                                            if (result.matches > 0) {
                                                page = result.index
                                                matched = true
                                                highlights = result.highlights
                                                note = L.capture.matchCount(result.matches)
                                                return@launch
                                            }
                                        }
                                        note = L.capture.noMatches
                                    } catch (e: CancellationException) { throw e }
                                    catch (_: Exception) { note = L.capture.searchUnavailable }
                                    finally { searching = null }
                                }
                            }, enabled = query.isNotBlank()) { Text(if (searching == null) L.capture.findNext else L.common.cancel) }
                        }
                    }
                }
            }
        }
    }

    private suspend fun export(renderer: IBinder, source: File, crop: Rect, number: Int): IncomingItem {
        val dir = File(cacheDir, "page-shares").apply { mkdirs() }
        CacheJanitor.trim(dir, 32L * 1024 * 1024)
        val f = File.createTempFile("page-$number-", ".png", dir)
        // Re-render the selected PDF region at the page pixel budget, without upscaling the preview.
        try { renderer.page(source, number - 1, crop = crop, export = f) }
        catch (e: Exception) { f.delete(); throw e }
        return IncomingItem(FileProvider.getUriForFile(this, "$packageName.fileprovider", f), f.name, "image/png", f.length())
    }
}

@Composable
private fun PageCanvas(bitmap: Bitmap, highlights: List<Rect>, move: (Int) -> Unit, ask: (Rect) -> Unit) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var selecting by remember(size) { mutableStateOf(false) }
    var selection by remember(size) { mutableStateOf<Rect?>(null) }
    val outline = MaterialTheme.colorScheme.primary
    val fit = minOf(size.width.toFloat() / bitmap.width, size.height.toFloat() / bitmap.height)
    val factor = fit * zoom
    val w = bitmap.width * factor
    val h = bitmap.height * factor
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().onSizeChanged { size = it }
            .pointerInput(size, selecting) {
                if (selecting) {
                    val left = (size.width - w) / 2 + pan.x
                    val top = (size.height - h) / 2 + pan.y
                    fun bounded(point: Offset) = Offset(
                        point.x.coerceIn(maxOf(0f, left), minOf(size.width.toFloat(), left + w)),
                        point.y.coerceIn(maxOf(0f, top), minOf(size.height.toFloat(), top + h))
                    )
                    var anchor = Offset.Zero
                    detectDragGestures(
                        onDragStart = { anchor = bounded(it); selection = null },
                        onDragCancel = { selection = null }
                    ) { change, _ ->
                        change.consume()
                        val end = bounded(change.position)
                        selection = Rect(minOf(anchor.x, end.x), minOf(anchor.y, end.y),
                            maxOf(anchor.x, end.x), maxOf(anchor.y, end.y))
                            .takeIf { it.width >= 8.dp.toPx() && it.height >= 8.dp.toPx() }
                    }
                    return@pointerInput
                }
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var distance = 0f
                    var paging = zoom == 1f
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.size > 1) paging = false
                        val drag = event.calculatePan()
                        if (paging) distance += drag.y
                        val center = event.calculateCentroid(useCurrent = false)
                        if (center == Offset.Unspecified) continue
                        val scale = event.calculateZoom()
                        val next = (zoom * scale).coerceIn(1f, 6f)
                        val pivot = center - Offset(size.width / 2f, size.height / 2f)
                        val offset = pivot + (pan - pivot) * (next / zoom) + drag
                        val x = ((bitmap.width * fit * next - size.width) / 2).coerceAtLeast(0f)
                        val y = ((bitmap.height * fit * next - size.height) / 2).coerceAtLeast(0f)
                        pan = Offset(offset.x.coerceIn(-x, x), offset.y.coerceIn(-y, y))
                        zoom = next
                        event.changes.forEach { if (it.positionChange() != Offset.Zero) it.consume() }
                    } while (event.changes.any { it.pressed })
                    if (paging && kotlin.math.abs(distance) > 60.dp.toPx()) move(if (distance < 0) 1 else -1)
                }
            }) {
            Image(bitmap.asImageBitmap(), L.capture.page, Modifier.fillMaxSize().graphicsLayer {
                scaleX = zoom
                scaleY = zoom
                translationX = pan.x
                translationY = pan.y
            }.drawWithContent {
                drawContent()
                val width = bitmap.width * fit
                val height = bitmap.height * fit
                for (match in highlights) {
                    drawRect(androidx.compose.ui.graphics.Color(0x66FFBD00),
                        Offset((this.size.width - width) / 2 + match.left * width,
                            (this.size.height - height) / 2 + match.top * height),
                        Size(match.width * width, match.height * height))
                }
            })
            selection?.let { region ->
                androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                    drawRect(outline.copy(alpha = .16f), region.topLeft, region.size)
                    drawRect(outline, region.topLeft, region.size, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                }
            }
        }
        if (selecting && selection == null) Text(L.capture.dragRegion, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            if (zoom > 1f && !selecting) TextButton({ zoom = 1f; pan = Offset.Zero }) { Text(L.capture.fitPage) }
            TextButton({
                selecting = !selecting
                selection = null
            }, enabled = factor > 0) { Text(if (selecting) L.common.cancel else L.capture.selectRegion) }
            FilledTonalButton({
                val x = (w - size.width) / 2 - pan.x
                val y = (h - size.height) / 2 - pan.y
                val area = selection ?: Rect(0f, 0f, size.width.toFloat(), size.height.toFloat())
                ask(Rect(maxOf(x + area.left, 0f) / factor, maxOf(y + area.top, 0f) / factor,
                    minOf(w, x + area.right) / factor, minOf(h, y + area.bottom) / factor))
            }, enabled = factor > 0 && (!selecting || selection != null)) {
                Text(when {
                    selecting -> L.capture.askSelection
                    zoom > 1f -> L.capture.askArea
                    else -> L.capture.askPage
                })
            }
        }
    }
}
