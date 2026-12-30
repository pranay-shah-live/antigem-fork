package ai.antigem.ui.chat

import ai.antigem.data.agent.agy.AgyAccessTarget
import ai.antigem.data.daemon.IdeDaemonManager
import ai.antigem.data.files.IncomingItem
import ai.antigem.data.homescreen.*
import ai.antigem.data.remote.HostFileUri
import ai.antigem.domain.model.*
import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.pm.ShortcutInfoCompat
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal data class PresetRequest(val id: String? = null, val items: List<IncomingItem> = emptyList(), val text: String = "", val origin: List<IncomingItem>? = null)

internal object ChatPresets {
    val request = MutableStateFlow<PresetRequest?>(null)
    private val codec = Json { ignoreUnknownKeys = true }
    private fun storage(context: Context) = context.getSharedPreferences("chat-presets", Context.MODE_PRIVATE)
    fun list(context: Context) = storage(context).all.values.mapNotNull { value ->
        runCatching { codec.decodeFromString<ChatPreset>(value as String) }.getOrNull()?.takeIf { it.valid() }
    }.sortedBy { it.name.lowercase() }
    fun write(context: Context, preset: ChatPreset, remove: Boolean = false) {
        val editor = storage(context).edit()
        if (remove) editor.remove(preset.id) else editor.putString(preset.id, codec.encodeToString(preset))
        editor.apply()
    }
    fun pin(context: Context, preset: ChatPreset) {
        HomeShortcuts.pin(context, ShortcutInfoCompat.Builder(context, "preset:${preset.id}")
            .setShortLabel(preset.name).setIcon(HomeIcons.action(context, HomeAction.NEW_CHAT))
            .setIntent(HomeLinks.intent(context, HomeLinks.Target.Quick("preset", preset.id))).build())
    }
}

internal fun ChatViewModel.modeFor(agent: AgentKind) = when (agent) {
    AgentKind.CLAUDE -> claudeBackend.permissionMode.value
    AgentKind.CODEX -> codexBackend.permissionMode.value
    AgentKind.OPENCODE -> openCodeBackend.permissionMode.value
    AgentKind.DSH -> dshBackend.approvalMode.value
    AgentKind.AGY -> globalSecuritySettings.value?.let { "${it.autoExecutionPolicy} · ${it.nonWorkspaceFileAccessPolicy} · ${it.artifactReviewMode}" }.orEmpty()
    AgentKind.LOCAL -> ""
}

private fun ChatViewModel.modelsFor(agent: AgentKind) = when (agent) {
    AgentKind.CLAUDE -> claudeBackend.availableModels.value
    AgentKind.CODEX -> codexBackend.availableModels.value
    AgentKind.OPENCODE -> openCodeBackend.availableModels.value
    AgentKind.DSH -> dshBackend.availableModels.value
    AgentKind.AGY -> agyBackend.enabledModels.value
    AgentKind.LOCAL -> localBackend.availableModels.value
}

@Composable
internal fun PresetHost(vm: ChatViewModel, onOpen: () -> Unit) {
    val pending by ChatPresets.request.collectAsState()
    val request = pending ?: return
    key(request) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val chat by vm.currentConversation.collectAsState()
        val model by vm.selectedModelId.collectAsState()
        var presets by remember { mutableStateOf(ChatPresets.list(context)) }
        var editing by remember { mutableStateOf<ChatPreset?>(null) }
        var remove by remember { mutableStateOf<ChatPreset?>(null) }
        var chosen by remember { mutableStateOf(presets.firstOrNull { it.id == request.id }) }
        var error by remember { mutableStateOf(if (request.id != null && chosen == null) "Preset no longer available" else "") }
        var busy by remember { mutableStateOf(false) }

        fun close() {
            if (busy) return
            when {
                editing != null -> editing = null
                chosen != null && request.id == null -> chosen = null
                else -> ChatPresets.request.value = null
            }
        }

        fun perform(block: suspend () -> Unit) {
            if (busy) return
            busy = true
            error = ""
            scope.launch {
                try { block() }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { error = e.message ?: "Preset unavailable" }
                finally { busy = false }
            }
        }

        val edit = editing
        val preset = chosen
        Dialog(onDismissRequest = ::close) {
            Surface(shape = MaterialTheme.shapes.extraLarge) {
                LazyColumn(Modifier.fillMaxWidth().imePadding(), contentPadding = PaddingValues(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Text(if (edit != null) "Edit preset" else preset?.name ?: "Chat presets", style = MaterialTheme.typography.titleLarge)
                        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                        if (busy) LinearProgressIndicator()
                    }
                    if (edit != null) {
                        item {
                            Text("${HomeIcons.agentLabel(edit.agent)} · ${edit.hostName}")
                            Text(edit.project ?: "Current project", style = MaterialTheme.typography.bodySmall)
                            OutlinedTextField(edit.name, { editing = edit.copy(name = it.take(48)) }, label = { Text("Name") }, singleLine = true)
                            OutlinedTextField(edit.instructions, { editing = edit.copy(instructions = it.take(12000)) }, label = { Text("Instructions") }, minLines = 3, maxLines = 8)
                            OutlinedTextField(edit.tools, { editing = edit.copy(tools = it.take(1000)) }, label = { Text("Preferred tools") }, maxLines = 3)
                            Text("Tool preferences are included in the message. Existing access rules still apply.", style = MaterialTheme.typography.bodySmall)
                            if (edit.model.isNotEmpty()) FilterChip(true, { editing = edit.copy(model = "") }, { Text("Model · ${edit.model} ×") })
                            if (edit.project != null) FilterChip(true, { editing = edit.copy(project = null) }, { Text("Use saved project ×") })
                            if (edit.permissionMode.isNotEmpty()) FilterChip(true, { editing = edit.copy(permissionMode = "") },
                                { Text("Require matching permissions · ${edit.permissionMode} ×") })
                            Button({
                                ChatPresets.write(context, edit)
                                presets = ChatPresets.list(context)
                                editing = null
                            }, enabled = edit.valid()) { Text("Save preset") }
                        }
                    } else if (preset != null) {
                        item {
                            Text("${HomeIcons.agentLabel(preset.agent)} · ${preset.model.ifBlank { "Current model" }}")
                            Text("${preset.hostName} · ${preset.project ?: "Current project"}")
                            if (preset.permissionMode.isNotBlank()) Text("Required mode · ${preset.permissionMode}", style = MaterialTheme.typography.bodySmall)
                            Text(preset.compose(request.text))
                            request.items.filter { it.uri != null }.map { it.name }.forEach { Text(it) }
                            Text("Opens a new draft and selects the project and model. Files are copied to this host.", style = MaterialTheme.typography.bodySmall)
                            Button({
                                perform {
                                    val target = AgyAccessTarget.capture(vm.authPreferences)
                                    check(request.origin == null || ai.antigem.data.files.IncomingShare.pending.value === request.origin) { "Shared files changed. Choose them again." }
                                    check(target.ownerKey("") == preset.owner) { "Reconnect to ${preset.hostName} first" }
                                    check(preset.agent in vm.enabledAgents.value) { "Enable this agent first" }
                                    check(vm.currentConversation.value != null && vm.sharedDraft.value == null) { "Wait for chat startup or a pending share" }
                                    check(preset.model.isBlank() || vm.modelsFor(preset.agent).any { it.id == preset.model }) { "Model unavailable. Open this agent and check its models." }
                                    check(preset.permissionMode.isBlank() || vm.modeFor(preset.agent) == preset.permissionMode) { "Permission mode changed. Review it in the agent controls." }
                                    val project = preset.project?.let { path ->
                                        IdeDaemonManager.projects.value.firstOrNull { HostFileUri.sameFolder(it.path, path) }
                                            ?: throw IllegalStateException("Project unavailable. Open it first.")
                                    }
                                    if (project != null) IdeDaemonManager.setActiveProject(project)
                                    vm.startNewChat(preset.agent)
                                    val new = checkNotNull(vm.currentConversation.value)
                                    check(new.agent == preset.agent && !new.isCloud) { "Select a local or connected project first" }
                                    if (preset.model.isNotBlank()) vm.selectModel(preset.model)
                                    check(preset.permissionMode.isBlank() || vm.modeFor(preset.agent) == preset.permissionMode) { "New chat uses different permissions. Check the agent controls." }
                                    if (project != null) check(HostFileUri.sameFolder(new.workspaceUri, project.path)) { "Project changed" }
                                    onOpen()
                                    vm.stageShare(preset.agent, new.id, request.items, preset.compose(request.text))
                                    request.origin?.let { ai.antigem.data.files.IncomingShare.clearIf(it) }
                                    ChatPresets.request.value = null
                                }
                            }, enabled = !busy) { Text("Open draft") }
                        }
                    } else {
                        item {
                            Text("Save the current chat’s agent, model and project with reusable instructions.", style = MaterialTheme.typography.bodyMedium)
                            Button({
                                val source = chat ?: return@Button
                                val selected = model
                                perform {
                                    val target = AgyAccessTarget.capture(vm.authPreferences)
                                    check(source.id == vm.currentConversation.value?.id) { "Chat changed" }
                                    editing = ChatPreset(UUID.randomUUID().toString(), "", source.agent, selected,
                                        target.ownerKey(""), target.label, source.workspaceUri.takeIf { it.isNotBlank() && source.agent != AgentKind.LOCAL }
                                            ?.let { HostFileUri.toPath(it) }, "", permissionMode = vm.modeFor(source.agent))
                                }
                            }, enabled = !busy && chat?.isCloud == false && presets.size < 64) { Text("Create from current chat") }
                        }
                        items(presets, key = { it.id }) { p ->
                            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                    Text(p.name, style = MaterialTheme.typography.titleMedium)
                                    Text("${HomeIcons.agentLabel(p.agent)} · ${p.hostName}", style = MaterialTheme.typography.bodySmall)
                                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                                        TextButton({ chosen = p; error = "" }) { Text("Use") }
                                        TextButton({ editing = p }) { Text("Edit") }
                                        TextButton({ ChatPresets.pin(context, p) }) { Text("Pin") }
                                        TextButton({ remove = p }) { Text("Delete") }
                                    }
                                }
                            }
                        }
                    }
                    item { TextButton(::close) { Text("Back") } }
                }
            }
        }
        remove?.let { p ->
            AlertDialog(onDismissRequest = { remove = null }, title = { Text("Delete ${p.name}?") },
                confirmButton = { TextButton({ ChatPresets.write(context, p, true); presets = ChatPresets.list(context); remove = null }) { Text("Delete") } },
                dismissButton = { TextButton({ remove = null }) { Text("Cancel") } })
        }
    }
}
