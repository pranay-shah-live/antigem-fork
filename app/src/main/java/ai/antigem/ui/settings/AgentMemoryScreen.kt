package ai.antigem.ui.settings

import ai.antigem.ui.settings.components.SettingsDialogText
import ai.antigem.ui.settings.components.SettingsActions
import ai.antigem.ui.settings.search.SearchList
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import ai.antigem.ui.settings.components.settingsScroll
import ai.antigem.ui.settings.agents.AgentCard
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import ai.antigem.data.memory.AgentMemory
import ai.antigem.data.memory.MemoryBridgeClient
import ai.antigem.domain.model.AgentKind
import ai.antigem.ui.components.bouncyVerticalScroll
import ai.antigem.ui.components.label
import ai.antigem.ui.settings.components.SettingsSwitch
import ai.antigem.ui.settings.components.SettingsCheckbox
import ai.antigem.ui.settings.components.SettingsStepper
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import ai.antigem.i18n.L
import ai.antigem.ui.settings.search.searchableSetting

@Composable
internal fun AgentMemoryScreen(open: (SettingsSection) -> Unit) {
    val enabled by AgentMemory.enabled.collectAsState()
    val agents by AgentMemory.agents.collectAsState()
    val listLimit by AgentMemory.listLimit.collectAsState()
    val saveHistory by AgentMemory.saveHistory.collectAsState()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    ai.antigem.ui.settings.search.searchDependency(!enabled, "settings.agentMemory.agentMemory", L.settings.agentMemory.agentMemory) {
        it.startsWith("settings.agentMemory.")
    }
    Column(Modifier.fillMaxSize().settingsScroll(rememberScrollState()).padding(16.dp)) {
        // ----- master switch -----
        Surface(shape = RoundedCornerShape(16.dp), color = ai.antigem.ui.settings.components.settingsCardColor(), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                SettingsSwitch(L.settings.agentMemory.agentMemory, enabled, AgentMemory::setEnabled,
                    hint = L.settings.agentMemory.sharedByEveryAgent, horizontalPadding = 0.dp,
                    modifier = Modifier.searchableSetting(SettingsSection.AGENT_MEMORY, L.settings.agentMemory.agentMemory,
                        hint = L.settings.agentMemory.sharedByEveryAgent, keywords = "remember notes enable"))
                Spacer(Modifier.height(8.dp))
                Text(
                    L.settings.agentMemory.agentsSaveShortMemoriesInTheir,
                    fontSize = 13.sp, lineHeight = 18.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    L.settings.agentMemory.storedByTheBridgeNextTo,
                    fontSize = 11.5.sp, lineHeight = 15.sp, color = muted
                )
            }
        }

        if (enabled) {
            // ----- per agent -----
            Spacer(Modifier.height(12.dp))
            Text(L.settings.agentMemory.useWith, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.searchableSetting(SettingsSection.AGENT_MEMORY, L.settings.agentMemory.useWith, hint = L.settings.agentMemory.aWeakModelMayNotFollow, keywords = "per agent claude codex"))
            Text(
                L.settings.agentMemory.aWeakModelMayNotFollow,
                fontSize = 12.sp, lineHeight = 16.sp, color = muted
            )
            Spacer(Modifier.height(10.dp))
            Surface(shape = RoundedCornerShape(16.dp), color = ai.antigem.ui.settings.components.settingsCardColor(), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                    AgentKind.entries.forEach { agent ->
                        SettingsCheckbox(agent.label(), agent in agents, { AgentMemory.setAgent(agent, it) },
                            horizontalPadding = 0.dp)
                    }
                }
            }

            // ----- how many are listed -----
            Spacer(Modifier.height(12.dp))
            Surface(shape = RoundedCornerShape(16.dp), color = ai.antigem.ui.settings.components.settingsCardColor(), modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.searchableSetting(SettingsSection.AGENT_MEMORY, L.settings.agentMemory.memoriesListedPerChat,
                    hint = L.settings.agentMemory.memoriesSetToAlwaysAreAlways, keywords = "limit count number").padding(16.dp)) {
                    SettingsStepper(L.settings.agentMemory.memoriesListedPerChat,
                        L.settings.agentMemory.memoriesSetToAlwaysAreAlways, listLimit, 0,
                        AgentMemory.MAX_LIST_LIMIT, AgentMemory::setListLimit)
                }
            }

            // ----- chat history -----
            Spacer(Modifier.height(12.dp))
            Surface(shape = RoundedCornerShape(16.dp), color = ai.antigem.ui.settings.components.settingsCardColor(), modifier = Modifier.fillMaxWidth()) {
                SettingsSwitch(L.settings.agentMemory.saveChatHistory, saveHistory, AgentMemory::setSaveHistory,
                    hint = L.settings.agentMemory.aCleanedCopyOfEveryChat,
                    modifier = Modifier.searchableSetting(SettingsSection.AGENT_MEMORY, L.settings.agentMemory.saveChatHistory,
                        hint = L.settings.agentMemory.aCleanedCopyOfEveryChat, keywords = "history save chats"))
            }
        }
        Spacer(Modifier.height(12.dp))
        ai.antigem.ui.settings.home.DirectoryLinks(
            SettingsSection.MEMORY_LIST to Icons.Outlined.Memory,
            SettingsSection.AGENT_HISTORY to Icons.Outlined.History, open = open
        )
    }
}

@Composable
internal fun ManageMemories() = SettingsRecords { endpoint -> MemoryList(endpoint) }

@Composable
private fun MemoryList(endpoint: ai.antigem.data.files.storage.StorageEndpoint) {
    val enabled by AgentMemory.enabled.collectAsState()
    val changes by AgentMemory.changes.collectAsState()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    var reload by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var root by remember { mutableStateOf("") }
    var memories by remember { mutableStateOf<List<MemoryBridgeClient.Memory>>(emptyList()) }

    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<MemoryBridgeClient.SearchResult?>(null) }

    // A memory with a blank id is a new one.
    var editing by remember { mutableStateOf<MemoryBridgeClient.Memory?>(null) }

    var listed by remember(endpoint, changes, reload) { mutableStateOf(false) }
    if (LocalSettingsReady.current) LaunchedEffect(endpoint, changes, reload) {
        if (listed) return@LaunchedEffect
        loading = true
        val r = endpoint.forCurrentHost { MemoryBridgeClient.list() }
        ensureActive()
        r.onSuccess { (folder, list) -> root = folder; memories = list; loadError = null }
            .onFailure { loadError = it.message ?: L.settings.agentMemory.couldNotReachTheBridge }
        loading = false
        listed = true
    }

    var searched by remember(endpoint, changes, reload, query) { mutableStateOf(false) }
    if (LocalSettingsReady.current) LaunchedEffect(endpoint, query, changes, reload) {
        if (searched) return@LaunchedEffect
        val q = query.trim()
        if (q.isEmpty()) {
            results = null; searchError = null; searching = false
            return@LaunchedEffect
        }
        results = null
        searchError = null
        searching = true
        delay(300)
        val r = endpoint.forCurrentHost { MemoryBridgeClient.search(q) }
        ensureActive()
        r.onSuccess { results = it; searchError = null }
            .onFailure { searchError = it.message ?: L.settings.agentMemory.searchFailed }
        searching = false
        searched = true
    }

    val knownProjects = remember(memories) {
        memories.filter { it.isProject && it.project.isNotBlank() }.map { it.project }.distinct()
            .sortedBy { it.trimEnd('/').substringAfterLast('/').lowercase() }
    }

    val always = remember(memories) { memories.filter { it.isAlways }.sortedByDescending { it.updated } }
    val global = remember(memories) { memories.filter { !it.isAlways && !it.isProject }.sortedByDescending { it.updated } }
    val projects = remember(memories) {
        memories.filter { !it.isAlways && it.isProject }
            .groupBy { it.projectDir.ifBlank { it.project } }
            .values
            .map { group -> group.sortedByDescending { it.updated } }
            .sortedBy { it.first().projectName.lowercase() }
    }
    // All searchable controls belong to this first item. Records are composed only when visible.
    SearchList(keyFor = { "memoryControls" }) {
        item("memoryControls", "filter") {
            AgentCard {
                SettingsActions(Modifier.fillMaxWidth().searchableSetting(SettingsSection.MEMORY_LIST,
                    L.settings.agentMemory.memories, keywords = "add search edit"), Arrangement.SpaceBetween) {
                    Text(L.settings.agentMemory.memories, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    FilledTonalButton(modifier = Modifier.searchableSetting(SettingsSection.MEMORY_LIST, L.common.add,
                        keywords = "memory"), onClick = { editing = MemoryBridgeClient.Memory() }) {
                        Icon(Icons.Outlined.Add, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(L.common.add)
                    }
                }
                Text(if (enabled) L.settings.agentMemory.tapOneToEditIt else L.settings.agentMemory.keptWhileMemoryIsOffAgents,
                    fontSize = 12.sp, lineHeight = 16.sp, color = muted)
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    label = { Text(L.settings.agentMemory.searchMemoriesAndPastChats) },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = if (query.isNotEmpty()) ({ IconButton(onClick = { query = "" }) {
                        Icon(Icons.Outlined.Close, L.common.clear)
                    } }) else null,
                    modifier = Modifier.fillMaxWidth().searchableSetting(SettingsSection.MEMORY_LIST,
                        L.settings.agentMemory.searchMemoriesAndPastChats)
                )
                Box(Modifier.fillMaxWidth().height(4.dp)) {
                    if (loading || searching) LinearProgressIndicator(Modifier.fillMaxWidth().semantics {
                        contentDescription = L.common.loading
                    })
                }
            }
        }
        fun memoryGroup(key: String, title: String, subtitle: String?, records: List<MemoryBridgeClient.Memory>) {
            if (records.isEmpty()) return
            item("heading:$key", "heading") { GroupHeader(title, subtitle) }
            items(records, key = { "memory:$key:${it.id}:${it.path}" }, contentType = { "memory" }) { memory ->
                MemoryCard(memory, onClick = { editing = memory })
                Spacer(Modifier.height(8.dp))
            }
        }
        val problem = if (query.isNotBlank()) searchError else loadError
        if (problem != null) item("error", "error") {
            AgentCard { ErrorText(problem); TextButton(onClick = { reload++ }) { Text(L.common.tryAgain) } }
        }
        if (query.isNotBlank()) {
            results?.let { r ->
                val chats = if (enabled) r.history else emptyList()
                if (r.memories.isEmpty() && chats.isEmpty() && !searching) item("noResults", "empty") {
                    Text(L.settings.agentMemory.nothingFound, fontSize = 12.5.sp, color = muted, modifier = Modifier.padding(vertical = 8.dp))
                }
                memoryGroup("results", L.settings.agentMemory.memories, null, r.memories)
                if (chats.isNotEmpty()) {
                    item("pastChats", "heading") {
                        GroupHeader(L.settings.agentMemory.pastChats, L.settings.agentMemory.openSavedChatsToEditOr)
                    }
                    itemsIndexed(chats, key = { index, hit -> "chat:$index:${hit.chatId}" }) { _, hit ->
                        HistoryCard(hit)
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        } else {
            if (memories.isEmpty() && !loading && loadError == null) item("noMemories", "empty") {
                Text(L.settings.agentMemory.noMemoriesYetAgentsSaveThem, fontSize = 12.5.sp, color = muted,
                    modifier = Modifier.padding(vertical = 8.dp))
            }
            memoryGroup("always", L.common.always, L.settings.agentMemory.everyChatGetsTheseInFull, always)
            memoryGroup("global", L.common.global, L.settings.agentMemory.listedInAnyProjectWhenRelevant, global)
            projects.forEach { group ->
                val first = group.first()
                memoryGroup("project:" + first.projectDir.ifBlank { first.project },
                    L.settings.agentMemory.projectValue(first.projectName.ifBlank { L.settings.agentHistory.noProjectFolder }),
                    first.project.ifBlank { null }, group)
            }
            if (root.isNotBlank()) item("storage", "footer") {
                Text(L.settings.agentMemory.storedByTheBridgeInRoot(root), fontSize = 11.5.sp, lineHeight = 15.sp, color = muted)
            }
        }
    }

    editing?.let { m ->
        MemoryEditor(
            endpoint = endpoint, memory = m,
            knownProjects = knownProjects,
            onDone = { editing = null },
            onDismiss = { editing = null }
        )
    }
}

@Composable
private fun GroupHeader(title: String, subtitle: String?) {
    Spacer(Modifier.height(14.dp))
    Text(title, Modifier.semantics { heading() }, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    if (!subtitle.isNullOrBlank()) {
        Text(
            subtitle, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun ErrorText(text: String) {
    Text(
        text, fontSize = 12.5.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(vertical = 8.dp)
    )
}

@Composable
private fun MemoryCard(m: MemoryBridgeClient.Memory, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = ai.antigem.ui.settings.components.settingsCardColor(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(m.name.ifBlank { L.common.untitled }, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (m.description.isNotBlank()) {
                Text(
                    m.description.trim(), fontSize = 12.5.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = muted
                )
            }
            Spacer(Modifier.height(6.dp))
            SettingsActions(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MemoryChip(if (m.isAlways) L.common.always else L.settings.agentMemory.passive, highlight = m.isAlways)
                MemoryChip(if (m.isProject) m.projectName.ifBlank { L.settings.agentMemory.oneProject } else L.common.allProjects, highlight = false)
            }
            val meta = listOfNotNull(formatDay(m.updated), savedBy(m.agent)).joinToString("  ·  ")
            if (meta.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(meta, fontSize = 11.5.sp, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun HistoryCard(h: MemoryBridgeClient.HistoryHit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ai.antigem.ui.settings.components.settingsCardColor(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(h.title.ifBlank { L.settings.agentMemory.untitledChat }, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(
                h.agent.takeIf { it.isNotBlank() }?.let { agentLabel(it) },
                h.project.trimEnd('/').substringAfterLast('/').takeIf { it.isNotBlank() },
                formatDay(h.updated)
            ).joinToString("  ·  ")
            if (meta.isNotEmpty()) Text(meta, fontSize = 11.5.sp, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (h.snippet.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(h.snippet.trim(), fontSize = 12.5.sp, lineHeight = 17.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun MemoryChip(label: String, highlight: Boolean) {
    val c = if (highlight) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    Text(
        label, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = c, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(c.copy(alpha = 0.13f)).padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemoryEditor(
    endpoint: ai.antigem.data.files.storage.StorageEndpoint,
    memory: MemoryBridgeClient.Memory,
    knownProjects: List<String>,
    onDone: () -> Unit,
    onDismiss: () -> Unit
) {
    val isNew = memory.id.isBlank()
    var name by remember { mutableStateOf(memory.name) }
    var description by remember { mutableStateOf(memory.description) }
    var text by remember { mutableStateOf(memory.text) }
    var always by remember { mutableStateOf(memory.isAlways) }
    var oneProject by remember { mutableStateOf(memory.isProject) }
    var project by remember { mutableStateOf(memory.project) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val closeEditor = ai.antigem.ui.settings.agents.rememberEditorClose(
        name != memory.name || description != memory.description || text != memory.text ||
            always != memory.isAlways || oneProject != memory.isProject || project != memory.project,
        saving, onDismiss
    )
    AlertDialog(
        onDismissRequest = closeEditor,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.fillMaxWidth(0.94f).widthIn(max = 560.dp),
        title = { Text(if (isNew) L.settings.agentMemory.newMemory else L.settings.agentMemory.editMemory, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, singleLine = true,
                    label = { Text(L.common.name) }, placeholder = { Text(L.settings.agentMemory.shortName) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = description, onValueChange = { description = it }, singleLine = true,
                    label = { Text(L.settings.agentMemory.description) }, placeholder = { Text(L.settings.agentMemory.oneLineWhatItIsAbout) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    label = { Text(L.settings.agentMemory.whatTheAgentsShouldRemember) },
                    minLines = 6, maxLines = 14,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(14.dp))
                Text(L.settings.agentMemory.mode, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                MemoryOption(L.common.always, L.settings.agentMemory.everyChatGetsItInFull, always) { always = true }
                MemoryOption(L.settings.agentMemory.passive, L.settings.agentMemory.listedWhenRelevantTheAgentReads, !always) { always = false }
                Spacer(Modifier.height(10.dp))
                Text(L.settings.agentMemory.scope, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                MemoryOption(L.common.allProjects, L.settings.agentMemory.anyChatCanGetIt, !oneProject) { oneProject = false }
                MemoryOption(L.settings.agentMemory.oneProject, L.settings.agentMemory.onlyChatsInThatProjectFolder, oneProject) { oneProject = true }
                if (oneProject) {
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = project, onValueChange = { project = it }, singleLine = true,
                        label = { Text(L.settings.agentMemory.projectFolder) }, placeholder = { Text("/path/to/project") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (knownProjects.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            knownProjects.forEach { p ->
                                FilterChip(
                                    selected = p == project.trim(),
                                    onClick = { project = p },
                                    label = {
                                        Text(
                                            p.trimEnd('/').substringAfterLast('/').ifBlank { p },
                                            fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
                error?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(it, fontSize = 12.5.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !saving && name.isNotBlank() && text.isNotBlank() && (!oneProject || project.isNotBlank()),
                onClick = {
                    saving = true
                    error = null
                    scope.launch {
                        endpoint.forCurrentHost {
                            MemoryBridgeClient.save(
                                id = memory.id.ifBlank { null },
                                file = name.trim(),
                                scope = if (oneProject) "project" else "global",
                                project = if (oneProject) project.trim() else null,
                                mode = if (always) "always" else "passive",
                                description = description.trim(),
                                text = text.trim()
                            )
                        }.onSuccess {
                            AgentMemory.changed()
                            onDone()
                        }.onFailure {
                            error = it.message ?: L.settings.agentMemory.couldNotSaveTheMemory
                            saving = false
                        }
                    }
                }
            ) { Text(if (saving) L.common.saving else L.common.save) }
        },
        dismissButton = {
            SettingsActions(horizontalArrangement = Arrangement.End) {
                if (!isNew) {
                    TextButton(onClick = { confirmDelete = true }, enabled = !saving) {
                        Text(L.common.delete, color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = closeEditor, enabled = !saving) { Text(L.common.cancel) }
            }
        }
    )

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(L.settings.language.deleteTitle(memory.name.ifBlank { L.common.untitled })) },
            text = { SettingsDialogText(L.settings.agentMemory.agentsWillNoLongerGetIt) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    saving = true
                    error = null
                    scope.launch {
                        endpoint.forCurrentHost { MemoryBridgeClient.delete(memory.id) }.onSuccess {
                            AgentMemory.changed()
                            onDone()
                        }.onFailure {
                            error = it.message ?: L.settings.agentMemory.couldNotDeleteTheMemory
                            saving = false
                        }
                    }
                }) { Text(L.common.delete, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(L.common.cancel) } }
        )
    }
}

@Composable
private fun MemoryOption(title: String, subtitle: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .heightIn(min = 48.dp).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.size(48.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp)
            Text(subtitle, fontSize = 11.5.sp, lineHeight = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** "Claude Code" for "claude", "Antigravity" for "agy", …; the raw name for anything else. */
private fun agentLabel(agent: String): String =
    AgentKind.entries.firstOrNull { it.name.equals(agent, ignoreCase = true) }?.label() ?: agent

private fun savedBy(agent: String): String? = when {
    agent.isBlank() -> null
    agent.equals("user", ignoreCase = true) -> L.settings.agentMemory.addedByYou
    else -> L.settings.agentMemory.savedByAgentlabel(agentLabel(agent))
}

/** "18 Nov 2026", or null when the bridge sent no time. */
private fun formatDay(ms: Long): String? =
    if (ms <= 0) null else SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(ms))
