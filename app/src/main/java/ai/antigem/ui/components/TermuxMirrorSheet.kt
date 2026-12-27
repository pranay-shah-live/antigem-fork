package ai.antigem.ui.components

import ai.antigem.data.local.MirrorCatalog
import ai.antigem.data.local.MirrorResult
import ai.antigem.data.local.TermuxMirror
import ai.antigem.data.local.TermuxMirrors
import ai.antigem.i18n.L
import android.net.ConnectivityManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale

private fun regionName(id: String): String = when (id) {
    "all" -> L.mirrors.all
    "asia" -> L.mirrors.asia
    "chinese_mainland" -> L.mirrors.china
    "europe" -> L.mirrors.europe
    "north_america" -> L.mirrors.northAmerica
    "south_america" -> L.mirrors.southAmerica
    "oceania" -> L.mirrors.oceania
    "russia" -> L.mirrors.russia
    else -> id.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

internal fun mirrorLabel(id: String?): String = when {
    id == "default" -> L.mirrors.official
    id != null && '/' in id -> id.substringAfter('/')
    else -> L.mirrors.automatic + " · " + regionName(id ?: "all")
}

/** Both entry points use the same picker. Selection stays local until the bottom action is pressed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TermuxMirrorSheet(
    setup: Boolean, initial: String? = null, onDismiss: () -> Unit, onChoose: (String) -> Unit
) {
    val app = LocalContext.current.applicationContext
    var catalog by remember { mutableStateOf<MirrorCatalog?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        failed = false
        try {
            catalog = TermuxMirrors.catalog(app)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    AppModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        val loaded = catalog
        if (loaded == null) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(L.mirrors.title, style = MaterialTheme.typography.titleLarge)
                if (failed) Text(L.mirrors.unavailable, color = MaterialTheme.colorScheme.error)
                else LinearProgressIndicator(Modifier.fillMaxWidth())
                Row(Modifier.align(Alignment.End)) {
                    TextButton(onClick = onDismiss) { Text(L.common.cancel) }
                    if (failed) TextButton(onClick = { attempt++ }) { Text(L.common.retry) }
                }
            }
        } else {
            MirrorChoices(loaded, setup, initial ?: loaded.selected, onDismiss, onChoose)
        }
    }
}

@Composable
private fun MirrorChoices(
    catalog: MirrorCatalog, setup: Boolean, initial: String, dismiss: () -> Unit, choose: (String) -> Unit
) {
    val app = LocalContext.current.applicationContext
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    val text = L.mirrors
    val colors = MaterialTheme.colorScheme
    var choice by rememberSaveable { mutableStateOf(initial) }
    var region by rememberSaveable { mutableStateOf(initial.takeIf { it in catalog.regions } ?: "all") }
    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val rows = remember(catalog, region, query) { catalog.filtered(region, query, initial) }
    val candidates = remember(rows) { rows.filter { it.secure } }
    val results = remember { mutableStateMapOf<String, MirrorResult>() }
    var job by remember { mutableStateOf<Job?>(null) }
    var testFailed by remember { mutableStateOf(false) }
    val testing = job != null
    val finished = !testing && results.isNotEmpty()
    val ranked = if (finished) rows.sortedWith(
        compareByDescending<TermuxMirror> { results[it.id]?.bytesPerSecond ?: 0L }
            .thenBy { results[it.id]?.ms?.takeIf { ms -> ms > 0 } ?: Long.MAX_VALUE }
    ) else rows
    val reachable = results.values.count { it.ms > 0 }
    val sampling = testing && results.size == candidates.size && reachable > 0
    val samples = results.values.count { it.sample > 0 }
    val showAuto = query.isBlank()
    val valid = (showAuto && region == choice) || rows.any { it.id == choice }

    fun resetTest() {
        job?.cancel()
        job = null
        results.clear()
        testFailed = false
    }
    fun startTest() {
        resetTest()
        focus.clearFocus()
        job = scope.launch {
            try {
                list.scrollToItem(0)
                TermuxMirrors.test(app, candidates) { result -> results[result.id] = result }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                testFailed = true
            } finally {
                if (job === coroutineContext[Job]) job = null
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(text.metered) },
        text = { Text(text.meteredHint) },
        confirmButton = { TextButton(onClick = { confirm = false; startTest() }) { Text(text.test) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(L.common.cancel) } }
    )

    Column(Modifier.fillMaxWidth().fillMaxHeight(.90f)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(text.title, Modifier.weight(1f).semantics { heading() }, fontSize = 20.sp,
                lineHeight = 25.sp, fontWeight = FontWeight.SemiBold)
            FilledTonalButton(
                enabled = testing || candidates.isNotEmpty(),
                onClick = {
                    if (testing) resetTest() else {
                        focus.clearFocus()
                        val metered = runCatching {
                            app.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered
                        }.getOrNull() != false
                        if (metered) confirm = true else startTest()
                    }
                }, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Icon(if (testing) Icons.Outlined.Stop else Icons.Outlined.NetworkCheck, null, Modifier.size(19.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (testing) L.common.stop else text.test)
            }
        }
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f).selectableGroup(),
            state = list, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
        ) {
            item(key = "controls") {
                if (setup || catalog.current.isNotBlank()) Text(
                    if (setup) text.setupNote else text.source(catalog.current),
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant
                )
                Row(Modifier.padding(vertical = 10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it; resetTest() }, enabled = !testing,
                        singleLine = true, modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp),
                        label = { Text(text.find) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                        trailingIcon = if (query.isEmpty()) null else ({
                            IconButton(onClick = { query = ""; resetTest() }) {
                                Icon(Icons.Outlined.Close, L.common.clear)
                            }
                        })
                    )
                    Box(Modifier.weight(.86f)) {
                        OutlinedButton(
                            onClick = { focus.clearFocus(); menu = true }, enabled = !testing,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp), shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(regionName(region), Modifier.weight(1f), fontSize = 14.sp, lineHeight = 18.sp)
                            Icon(Icons.Outlined.ArrowDropDown, null, Modifier.size(20.dp))
                        }
                        AppDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            for (group in listOf("all") + catalog.regions) {
                                DropdownMenuItem(
                                    text = { Text(regionName(group)) },
                                    onClick = { region = group; menu = false; resetTest() },
                                    trailingIcon = {
                                        if (region == group) Icon(Icons.Outlined.Check, null)
                                        else Text(catalog.mirrors.count { it.region == group || group == "all" }.toString())
                                    }
                                )
                            }
                        }
                    }
                }
                val message = when {
                    testFailed -> text.testFailed
                    sampling -> text.sampling(samples, minOf(3, reachable))
                    testing -> text.checking(results.size, candidates.size)
                    rows.isEmpty() -> L.files.fileExplorer.noMatches
                    finished && reachable == 0 -> text.noResults
                    finished -> text.results(reachable)
                    else -> text.testHint(candidates.size)
                }
                Text(message, Modifier.fillMaxWidth().padding(bottom = 8.dp).semantics {
                    if (!testing) liveRegion = LiveRegionMode.Polite
                }, fontSize = 13.sp, lineHeight = 18.sp,
                    color = if (testFailed || (finished && reachable == 0)) colors.error else colors.onSurfaceVariant)
                if (testing) {
                    if (sampling) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else LinearProgressIndicator(progress = { results.size.toFloat() / candidates.size.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth())
                }
            }
            if (showAuto) item(key = "auto") {
                MirrorRow(
                    title = if (region == "all") text.automatic else mirrorLabel(region),
                    detail = if (region == "all") text.rotate else text.rotateRegion(regionName(region)),
                    selected = choice == region
                ) { focus.clearFocus(); choice = region }
            }
            items(ranked, key = { it.id }) { mirror ->
                val measurement = results[mirror.id]
                val fastest = finished && (measurement?.bytesPerSecond ?: 0L) > 0L && ranked.firstOrNull() == mirror
                val detail = buildList {
                    add(if (mirror.id == "default") text.official else regionName(mirror.region))
                    if (!setup && mirror.host == catalog.current) add(text.current)
                    if (!mirror.secure) add(text.http)
                    if (fastest) add(text.fastest)
                    if (measurement?.ms == 0L) add(text.unreachable)
                    if (measurement != null && measurement.sample > 0 && measurement.bytesPerSecond <= 0L) add(text.noSample)
                }.joinToString(" · ")
                MirrorRow(mirror.host, detail, choice == mirror.id, measurement) {
                    focus.clearFocus()
                    choice = mirror.id
                }
            }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton(onClick = dismiss) { Text(L.common.cancel) }
            Button(onClick = { choose(choice) }, enabled = !testing && valid && catalog.contains(choice),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Text(if (setup) text.setupApply else text.apply)
            }
        }
    }
}

@Composable
private fun MirrorRow(
    title: String, detail: String, selected: Boolean, result: MirrorResult? = null, select: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    HorizontalDivider(color = colors.onSurface.copy(alpha = .14f), thickness = .5.dp)
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp)
        .selectable(selected, role = Role.RadioButton, onClick = select).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RadioButton(selected, onClick = null)
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium,
                color = if (selected) colors.primary else colors.onSurface)
            Text(detail, fontSize = 12.sp, lineHeight = 17.sp, color = colors.onSurfaceVariant)
        }
        if (result != null && result.ms > 0) Column(horizontalAlignment = Alignment.End) {
            if (result.bytesPerSecond > 0) {
                val rate = if (result.bytesPerSecond >= 100_000) {
                    L.mirrors.megabytes(String.format(Locale.getDefault(), "%.1f", result.bytesPerSecond / 1_000_000.0))
                } else L.mirrors.kilobytes((result.bytesPerSecond / 1000).coerceAtLeast(1))
                Text(rate, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.primary)
            }
            Text(L.mirrors.latency(result.ms), fontSize = 12.sp, color = colors.onSurfaceVariant)
        }
    }
}
