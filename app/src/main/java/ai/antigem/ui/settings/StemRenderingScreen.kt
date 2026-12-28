package ai.antigem.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.antigem.data.context.GlobalContext
import ai.antigem.data.render.RenderBundle
import ai.antigem.data.render.RenderComponent
import ai.antigem.ui.components.MarkdownBlockView
import ai.antigem.ui.settings.components.settingsScroll
import ai.antigem.ui.components.parseMarkdownBlocks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ai.antigem.i18n.L
import ai.antigem.ui.settings.search.searchableSetting

import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.outlined.Description
import androidx.compose.ui.semantics.*

@Composable
internal fun StemRenderingScreen(section: SettingsSection, open: (SettingsSection) -> Unit) {
    val context = LocalContext.current
    remember(context) { RenderBundle.init(context) }
    val installed = RenderBundle.installed.homeValue()
    val active = RenderBundle.active.homeValue()
    val target = ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target?.title
    var format by rememberSaveable {
        mutableStateOf(RenderComponent.entries.firstOrNull { it.title == target } ?: RenderComponent.CHEM)
    }
    var guide by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().settingsScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(SettingsGap)) {
        when (section) {
            SettingsSection.STEM_BUNDLE -> BundleSettings(installed)
            SettingsSection.STEM_INSTRUCTIONS -> AgentInstructions()
            else -> {
                SettingsCardRow {
                    SearchableSetting(SettingsSection.STEM_RENDERING, L.settings.stemRendering.previewFormat,
                        keywords = "example source preview syntax diagram") {
                        SettingsChoice(L.settings.stemRendering.previewFormat, format,
                            RenderComponent.entries.map { it to it.title }) { format = it }
                    }
                    DiagramSample(format, format in active)
                }
                listOf(false, true).forEach { bundled ->
                    Column {
                        if (!bundled) SearchableSetting(SettingsSection.STEM_RENDERING, L.settings.stemRendering.whatToUse,
                            keywords = "STEM chemistry graphs geometry physics mermaid") {
                            SettingsGroupLabel(L.settings.stemRendering.whatToUse)
                        } else SettingsGroupLabel(L.settings.personal.bundle)
                        SettingsCardRow {
                            RenderComponent.entries.filter { it.fromBundle == bundled }.forEachIndexed { i, c ->
                                if (i > 0) SettingsRule()
                                val target = when (c) {
                                    RenderComponent.CHEM -> Modifier.searchableSetting(SettingsSection.STEM_RENDERING, L.render.bundle.chemicalEquations)
                                    RenderComponent.SMILES -> Modifier.searchableSetting(SettingsSection.STEM_RENDERING, L.render.bundle.moleculeStructures)
                                    RenderComponent.FUNCTION_PLOT -> Modifier.searchableSetting(SettingsSection.STEM_RENDERING, L.render.bundle.functionPlots)
                                    RenderComponent.JSXGRAPH -> Modifier.searchableSetting(SettingsSection.STEM_RENDERING, L.render.bundle.interactiveGeometry)
                                    RenderComponent.MATTER -> Modifier.searchableSetting(SettingsSection.STEM_RENDERING, L.render.bundle.physicsSimulations)
                                    RenderComponent.TIKZ -> Modifier.searchableSetting(SettingsSection.STEM_RENDERING, L.render.bundle.tikzCircuitsFigures)
                                    RenderComponent.MERMAID -> Modifier.searchableSetting(SettingsSection.STEM_RENDERING, L.render.bundle.offlineMermaid)
                                }
                                Box(target) {
                                    SettingsSwitch(c.title, c in active, {
                                        format = c
                                        RenderBundle.setEnabled(c, it)
                                    }, enabled = !bundled || installed,
                                        hint = if (bundled && !installed) L.settings.stemRendering.libraryVersionNeedsTheBundle(c.library, c.version) else null)
                                }
                            }
                        }
                    }
                }
                SettingsRowGroup(listOf(
                    SettingsRowItem(Icons.Outlined.CloudDownload, ai.antigem.ui.settings.home.homeAccents()[1], SettingsSection.STEM_BUNDLE.title) { open(SettingsSection.STEM_BUNDLE) },
                    SettingsRowItem(Icons.Outlined.Description, ai.antigem.ui.settings.home.homeAccents()[4], SettingsSection.STEM_INSTRUCTIONS.title) { open(SettingsSection.STEM_INSTRUCTIONS) },
                    SettingsRowItem(Icons.AutoMirrored.Outlined.MenuBook, ai.antigem.ui.settings.home.homeAccents()[0],
                        L.settings.stemRendering.guideSyntaxAndLiveExamples) { guide = true }
                ))
            }
        }
    }
    if (guide && LocalSettingsReady.current) StemGuideDialog(format, active) { guide = false }
}

@Composable
private fun BundleSettings(installed: Boolean) {
    val context = LocalContext.current
    val status by RenderBundle.status.collectAsState()
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    var cacheBytes by remember { mutableLongStateOf(-1L) }
    var cacheTick by remember { mutableIntStateOf(0) }
    if (LocalSettingsReady.current) LaunchedEffect(installed, cacheTick) {
        cacheBytes = withContext(Dispatchers.IO) { RenderBundle.cacheSizeBytes() }
    }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    SettingsCardRow {
        SettingsGroupLabel(L.settings.alpha.storage)
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SettingsDetailRow(RenderBundle.BUNDLE_TAG, if (installed) L.common.installed else L.common.notInstalled, monospace = false)
            SettingsDetailRow(L.settings.stemRendering.downloadBundle, mb(RenderBundle.BUNDLE_SIZE))
            SettingsDetailRow(L.settings.alpha.cache, mb(cacheBytes))
        }
    }
    SearchableSetting(SettingsSection.STEM_BUNDLE, L.settings.stemRendering.offlineBundle, keywords = "download remove tikz cache libraries") {
        SettingsCardRow {
            Column(Modifier.padding(16.dp)) {
                Text(L.settings.stemRendering.offlineBundle, style = MaterialTheme.typography.titleMedium)
                Text(L.settings.stemRendering.heavyOnThePhoneEachDiagram, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(10.dp))
                when (val s = status) {
                    is RenderBundle.Status.Downloading -> {
                        val fraction = if (s.total > 0) (s.done.toFloat() / s.total).coerceIn(0f, 1f) else 0f
                        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(L.settings.stemRendering.downloadingMbOfMb2(mb(s.done), mb(if (s.total > 0) s.total else RenderBundle.BUNDLE_SIZE)), fontSize = 12.sp, color = muted, modifier = Modifier.weight(1f))
                            TextButton(modifier = Modifier.searchableSetting(SettingsSection.STEM_BUNDLE, L.common.cancel), onClick = { RenderBundle.cancel() }) { Text(L.common.cancel) }
                        }
                    }
                    RenderBundle.Status.Extracting -> {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                        Text(L.settings.stemRendering.unpacking, fontSize = 12.sp, color = muted)
                    }
                    else -> {
                        if (s is RenderBundle.Status.Failed) {
                            Text(s.message, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.height(6.dp))
                        }
                        if (installed) {
                            SettingsActions {
                                TextButton(modifier = Modifier.searchableSetting(SettingsSection.STEM_BUNDLE, L.common.remove), onClick = { confirmRemove = true }) { Text(L.common.remove) }
                                TextButton(
                                    modifier = Modifier.searchableSetting(SettingsSection.STEM_BUNDLE, L.settings.alpha.clearCache),
                                    onClick = { RenderBundle.clearCache(); cacheTick++ },
                                    enabled = cacheBytes > 0
                                ) { Text(L.settings.alpha.clearCache) }
                            }
                        } else {
                            Button(modifier = Modifier.searchableSetting(SettingsSection.STEM_BUNDLE, L.settings.stemRendering.downloadBundle), onClick = { RenderBundle.download(context) }) {
                                Icon(Icons.Outlined.CloudDownload, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (s is RenderBundle.Status.Failed) L.common.tryAgain else L.settings.stemRendering.downloadBundle)
                            }
                        }
                    }
                }
            }
        }

    }
    ai.antigem.ui.settings.search.searchDependency(true, "settings.stemRendering.offlineBundle", L.settings.stemRendering.offlineBundle) {
        when (it) {
            "common.cancel" -> status !is RenderBundle.Status.Downloading
            "settings.alpha.clearCache", "common.remove" -> !installed
            "settings.stemRendering.downloadBundle" -> installed || status !is RenderBundle.Status.Idle
            else -> false
        }
    }
    if (confirmRemove && LocalSettingsPresented.current) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(L.settings.stemRendering.removeTheBundle) },
            text = { Text(L.settings.stemRendering.blocksThatNeedItShowAs) },
            confirmButton = {
                TextButton(onClick = { RenderBundle.remove(); confirmRemove = false; cacheTick++ }) { Text(L.common.remove) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(L.common.cancel) } }
        )
    }
}

private fun mb(bytes: Long): String = if (bytes < 0) L.settings.alpha.unknown else
    L.settings.alpha.megabytes("%.1f".format(bytes / 1_048_576.0))

@Composable
private fun AgentInstructions() {
    val tell by RenderBundle.tellAgents.collectAsState()
    val active by RenderBundle.active.collectAsState()
    var expanded by rememberSaveable { mutableStateOf(false) }
    SettingsCardRow {
        SearchableSetting(SettingsSection.STEM_INSTRUCTIONS, L.settings.stemRendering.tellAgentsAboutTheseBlocks,
            hint = L.settings.stemRendering.globalContextFirstMessageOfEach, keywords = "prompt instructions ai") {
            SettingsSwitch(L.settings.stemRendering.tellAgentsAboutTheseBlocks, tell, RenderBundle::setTellAgents,
                hint = L.settings.stemRendering.globalContextFirstMessageOfEach)
        }
    }
    SettingsCardRow {
        SettingsGroupLabel(L.settings.alpha.preview)
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            val canRead = GlobalContext.canReadAppFiles
            val prompt = remember(active, tell, canRead) { if (tell) RenderBundle.promptSection(canReadFiles = canRead) else null }
            if (prompt == null) Text(if (tell) L.settings.stemRendering.nothingSwitchedOn else L.settings.stemRendering.offNothingIsSent)
            else {
                Text(L.settings.stemRendering.aShortListOfTheBlocks(if (canRead) L.settings.stemRendering.andWhereTheFullGuideIs else ""),
                    style = MaterialTheme.typography.bodySmall)
                SearchableSetting(SettingsSection.STEM_INSTRUCTIONS, L.settings.stemRendering.showExactlyWhatIsSent) {
                    TextButton({ expanded = !expanded }, Modifier.semantics {
                        stateDescription = if (expanded) L.components.a11y.expanded else L.components.a11y.collapsed
                    }) {
                        Text(if (expanded) L.settings.stemRendering.hideTheText else L.settings.stemRendering.showExactlyWhatIsSent)
                    }
                }
                SettingsDisclosure(expanded) {
                    SelectionContainer { Text(prompt, fontFamily = FontFamily.Monospace) }
                }
            }
            ai.antigem.ui.settings.search.searchDependency(prompt == null, "settings.stemRendering.tellAgentsAboutTheseBlocks",
                L.settings.stemRendering.tellAgentsAboutTheseBlocks) { it == "settings.stemRendering.showExactlyWhatIsSent" }
        }
    }
}

/** The guide, drawn by the chat's own renderer: every example shows as it will in a chat. */
@Composable
private fun StemGuideDialog(initial: RenderComponent, active: Set<RenderComponent>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var format by rememberSaveable { mutableStateOf(initial) }
    val chapters by produceState<List<String>>(emptyList(), context) {
        value = withContext(Dispatchers.IO) {
            try { RenderBundle.guideText(context).split("\n## ") }
            catch (_: java.io.IOException) { listOf(L.common.failed) }
        }
    }
    val chapter = chapters.getOrNull(format.ordinal + 1).orEmpty()
    val enabled = format in active
    val blocks by produceState<List<ai.antigem.ui.components.MarkdownBlock>>(emptyList(), chapter, enabled) {
        value = emptyList()
        if (enabled && chapter.isNotBlank()) {
            value = withContext(Dispatchers.Default) { parseMarkdownBlocks("## " + chapter, emptyList()) }
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, L.common.close) }
                    Spacer(Modifier.width(6.dp))
                    Text(L.settings.stemRendering.stemDiagramsGuide, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                    item {
                        SettingsCardRow {
                            CompositionLocalProvider(ai.antigem.ui.components.LocalChatOverlays provides null) {
                                SettingsChoice(L.settings.alpha.diagram, format, RenderComponent.entries.map { it to it.title }) {
                                    format = it
                                }
                            }
                            SelectionContainer { Text(format.syntax(), Modifier.padding(16.dp), fontFamily = FontFamily.Monospace) }
                            if (format !in active) Text(if (format.fromBundle && !RenderBundle.installed.value)
                                L.settings.alpha.needsBundle else L.settings.stemRendering.allOffAtFirstSwitchedOff,
                                Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (chapters.size <= 1) item { Text(chapters.firstOrNull() ?: L.common.loading) }
                    else {
                        if (enabled) items(blocks) { block ->
                            SelectionContainer { MarkdownBlockView(block = block) }
                        } else item {
                            SelectionContainer { Text(chapter, Modifier.padding(16.dp), fontFamily = FontFamily.Monospace) }
                        }
                        items(listOf(chapters.first(), chapters.last())) { reference ->
                            SelectionContainer { Text(reference, Modifier.padding(16.dp)) }
                        }
                    }
                }
            }
        }
    }
}
