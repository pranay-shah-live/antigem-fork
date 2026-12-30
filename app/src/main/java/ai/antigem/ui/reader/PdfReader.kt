package ai.antigem.ui.reader

import ai.antigem.i18n.L
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.IBinder
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A lazy page leaving composition cancels its wait. At most one new bitmap
 * crosses Binder at a time. Image nodes may still draw an evicted bitmap. */
internal class ReaderDocument(val service: IBinder, val source: File, first: PdfPage) {
    val count = first.count
    private val rendering = Mutex()
    private val cache = object : LruCache<Int, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: Int, value: Bitmap) = value.allocationByteCount
    }
    private val ratios = mutableMapOf<Int, Float>()
    val initialRatio = checkNotNull(first.bitmap).let {
        cache.put(first.index, it)
        it.width.toFloat() / it.height
    }
    fun ratio(index: Int) = ratios[index] ?: initialRatio
    fun cached(index: Int): Bitmap? = cache.get(index)
    suspend fun load(index: Int): Bitmap = rendering.withLock {
        cached(index) ?: checkNotNull(service.page(source, index).bitmap).also {
            ratios[index] = it.width.toFloat() / it.height
            cache.put(index, it)
        }
    }

    suspend fun find(query: String, start: Int, progress: (Int) -> Unit): PdfPage? {
        for (offset in 0 until count step 8) {
            currentCoroutineContext().ensureActive()
            val target = (start + offset) % count
            progress(target + 1)
            val result = service.page(source, target, query, minOf(8, count - offset))
            if (result.matches > 0) return result
        }
        return null
    }
}

internal enum class Paper { ORIGINAL, SEPIA, NIGHT }
internal data class PageArea(val index: Int, val rect: Rect)

@Composable
internal fun ColumnScope.PdfReader(
    doc: ReaderDocument, name: String, page: Int, onPage: (Int) -> Unit, close: () -> Unit,
    external: () -> Unit, saving: Boolean, share: (Int, Rect) -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("reader_view", Context.MODE_PRIVATE) }
    var continuous by remember { mutableStateOf(prefs.getBoolean("continuous", true)) }
    var paper by remember { mutableStateOf(Paper.entries.firstOrNull { it.name == prefs.getString("paper", null) } ?: Paper.ORIGINAL) }
    var options by remember { mutableStateOf(false) }
    var jumping by remember { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var match by remember { mutableStateOf<PdfPage?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var note by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current

    // Only recreate the scrolling surface when changing reading modes.
    key(continuous) {
        val list = rememberLazyListState(initialFirstVisibleItemIndex = page)
        val pager = rememberPagerState(initialPage = page) { doc.count }
        val view = remember { ReaderViewport() }
        var selecting by remember { mutableStateOf(false) }
        var area by remember { mutableStateOf<PageArea?>(null) }
        val current by remember {
            derivedStateOf {
                if (!continuous) pager.currentPage else {
                    val info = list.layoutInfo
                    val items = info.visibleItemsInfo
                    // Keep the destination of a page jump, including a short landscape
                    // page. Otherwise follow the page at the center of the viewport.
                    when {
                        list.firstVisibleItemScrollOffset == 0 -> list.firstVisibleItemIndex
                        !list.canScrollForward -> items.lastOrNull()?.index ?: list.firstVisibleItemIndex
                        else -> items.firstOrNull { it.offset + it.size > info.viewportEndOffset / 2 }
                            ?.index ?: list.firstVisibleItemIndex
                    }
                }
            }
        }
        LaunchedEffect(current) { onPage(current) }
        fun resetSelection() { selecting = false; area = null }
        fun go(target: Int, searchResult: Boolean = false) {
            if (!searchResult) {
                job?.cancel()
                match = null
                note = ""
            }
            resetSelection()
            view.fit()
            val next = target.coerceIn(0, doc.count - 1)
            if (continuous) list.requestScrollToItem(next)
            else scope.launch { pager.scrollToPage(next) }
        }
        fun clearSearch() {
            job?.cancel()
            job = null
            match = null
            note = ""
        }
        fun find() {
            if (job != null) { clearSearch(); return }
            val needle = query.trim()
            if (needle.isEmpty()) return
            keyboard?.hide()
            val start = if (match?.index == current) (current + 1) % doc.count else current
            job = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    val result = doc.find(needle, start) { note = L.capture.searchProgress(it) }
                    match = result
                    if (result == null) note = L.capture.noMatches
                    else {
                        go(result.index, searchResult = true)
                        note = L.capture.matchCount(result.matches)
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { note = L.capture.searchUnavailable }
                finally { if (job === coroutineContext.job) job = null }
            }
            job?.start()
        }
        BackHandler(selecting || search) {
            if (selecting) resetSelection() else { clearSearch(); search = false }
        }

        if (search) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ clearSearch(); search = false }) { Icon(Icons.Outlined.Close, L.common.close) }
                OutlinedTextField(query, { clearSearch(); query = it.take(128) },
                    Modifier.weight(1f).focusRequester(focus), placeholder = { Text(L.capture.find) },
                    singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { find() }))
                TextButton(::find, enabled = query.isNotBlank()) { Text(if (job == null) L.capture.findNext else L.common.cancel) }
            }
            if (note.isNotBlank() && (match == null || match?.index == current || job != null)) {
                Text(note, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall)
            }
        } else ReaderHeader(name, close, external) {
            if (Build.VERSION.SDK_INT >= 35) IconButton({ search = true }, enabled = !selecting) {
                Icon(Icons.Outlined.Search, L.capture.find)
            }
            IconButton({ options = true }, enabled = !selecting) { Icon(Icons.Outlined.Tune, L.capture.readingMode) }
        }

        Box(Modifier.weight(1f).fillMaxWidth().background(Color(0xff34363b))) {
            DocumentPages(doc, view, list, pager, continuous, paper, match, selecting, area) { area = it }
            if (saving) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        val selected = area
        val visible = view.zoom > 1f && selected == null
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val barWidth = maxWidth
            val compact = view.zoom > 1f || barWidth < with(LocalDensity.current) { 360.sp.toDp() }
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                if (selecting) {
                    IconButton({ resetSelection() }) { Icon(Icons.Outlined.Close, L.common.cancel) }
                    Text(if (selected == null) L.capture.dragRegion else L.capture.pageOf(selected.index + 1, doc.count),
                        Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                } else {
                    if (view.zoom > 1f) IconButton({ go(current) }) {
                        Icon(Icons.Outlined.FitScreen, L.capture.fitPage)
                    }
                    TextButton({ jumping = true }, modifier = Modifier.widthIn(max = barWidth * .3f)
                        .semantics { contentDescription = L.capture.goPage }) {
                        Text("${current + 1} / ${doc.count}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(16.dp))
                    }
                    val crop = {
                        keyboard?.hide()
                        job?.cancel()
                        selecting = true
                    }
                    if (compact) IconButton(crop) { Icon(Icons.Outlined.CropFree, L.capture.selectRegion) }
                    else TextButton(crop, modifier = Modifier.weight(1f, fill = false)) {
                        Icon(Icons.Outlined.CropFree, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(L.capture.selectRegion)
                    }
                }
                if (!selecting || selected != null) {
                    FilledTonalButton({
                        val index = selected?.index ?: current
                        val rect = selected?.rect ?: if (visible) view.visible(index) else Rect(0f, 0f, 1f, 1f)
                        if (rect != null) share(index, rect)
                    }, enabled = !saving && job == null,
                        modifier = Modifier.widthIn(max = barWidth * .49f), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
                        Text(when {
                            selected != null -> L.capture.askSelection
                            visible -> L.capture.askArea
                            else -> L.capture.askPage
                        }, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
        }

        if (jumping) PageDialog(current, doc.count, { jumping = false }) { jumping = false; go(it) }
        if (options) ReaderOptions(continuous, paper, { options = false }, { vertical ->
            if (vertical != continuous) {
                clearSearch()
                onPage(current)
                continuous = vertical
                prefs.edit().putBoolean("continuous", vertical).apply()
            }
        }, {
            paper = it
            prefs.edit().putString("paper", it.name).apply()
        })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PageDialog(current: Int, count: Int, dismiss: () -> Unit, go: (Int) -> Unit) {
    var input by remember { mutableStateOf("") }
    val target = input.toIntOrNull()?.takeIf { it in 1..count }
    val focus = remember { FocusRequester() }
    AlertDialog(onDismissRequest = dismiss, title = { Text(L.capture.goPage) },
        text = {
            LaunchedEffect(Unit) { focus.requestFocus() }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(input, { input = it.filter(Char::isDigit).take(7) },
                    Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
                    placeholder = { Text(L.capture.pageOf(current + 1, count)) },
                    isError = input.isNotEmpty() && target == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (target != null) go(target - 1) }))
                if (count > 1) {
                    val value = (target ?: current + 1).toFloat()
                    val slider = remember(count) { SliderState(value, 0, 1f..count.toFloat()) }
                    slider.value = value
                    Slider(state = slider, onValueChange = { input = it.roundToInt().toString() },
                        onValueChangeFinished = null, modifier = Modifier.semantics { contentDescription = L.capture.goPage })
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton({ go(current - 1) }, enabled = current > 0) {
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, null)
                        Text(L.capture.previous)
                    }
                    TextButton({ go(current + 1) }, enabled = current + 1 < count) {
                        Text(L.capture.nextPage)
                        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null)
                    }
                }
            }
        },
        confirmButton = { TextButton({ if (target != null) go(target - 1) }, enabled = target != null) { Text(L.capture.jump) } },
        dismissButton = { TextButton(dismiss) { Text(L.common.cancel) } })
}

@Composable
private fun ReaderOptions(
    continuous: Boolean, paper: Paper, dismiss: () -> Unit,
    mode: (Boolean) -> Unit, color: (Paper) -> Unit
) {
    AlertDialog(onDismissRequest = dismiss, title = { Text(L.capture.readingMode) },
        textContentColor = MaterialTheme.colorScheme.onSurface,
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (vertical in listOf(true, false)) {
                    Row(Modifier.fillMaxWidth().selectable(continuous == vertical, role = Role.RadioButton) { mode(vertical) }
                        .padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        RadioButton(continuous == vertical, null)
                        Column {
                            Text(if (vertical) L.capture.continuous else L.capture.singlePage,
                                style = MaterialTheme.typography.titleMedium)
                            Text(if (vertical) L.capture.verticalHint else L.capture.singleHint,
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                HorizontalDivider()
                Text(L.capture.pageColor, Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.titleSmall)
                for ((option, label) in listOf(Paper.ORIGINAL to L.capture.originalPaper,
                        Paper.SEPIA to L.capture.warmPaper, Paper.NIGHT to L.capture.nightPaper)) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .selectable(paper == option, role = Role.RadioButton) { color(option) },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        RadioButton(paper == option, null)
                        Text(label)
                    }
                }
            }
        }, confirmButton = { TextButton(dismiss) { Text(L.common.done) } })
}
