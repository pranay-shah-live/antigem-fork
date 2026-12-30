package ai.antigem.ui.chat

import ai.antigem.i18n.L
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
        var error by remember { mutableStateOf(if (request.id != null && chosen == null) L.capture.presetGone else "") }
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
                catch (e: Exception) { error = e.message ?: L.capture.presetUnavailable }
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
                        Text(if (edit != null) L.capture.editPreset else preset?.name ?: L.capture.presetList, style = MaterialTheme.typography.titleLarge)
                        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                        if (busy) LinearProgressIndicator()
                    }
                    if (edit != null) {
                        item {
                            Text("${HomeIcons.agentLabel(edit.agent)} · ${edit.hostName}")
                            Text(edit.project ?: L.capture.currentProject, style = MaterialTheme.typography.bodySmall)
                            OutlinedTextField(edit.name, { editing = edit.copy(name = it.take(48)) }, label = { Text(L.capture.name) }, singleLine = true)
                            OutlinedTextField(edit.instructions, { editing = edit.copy(instructions = it.take(12000)) }, label = { Text(L.capture.instructions) }, minLines = 3, maxLines = 8)
                            OutlinedTextField(edit.tools, { editing = edit.copy(tools = it.take(1000)) }, label = { Text(L.capture.tools) }, maxLines = 3)
                            Text(L.capture.toolHint, style = MaterialTheme.typography.bodySmall)
                            if (edit.model.isNotEmpty()) FilterChip(true, { editing = edit.copy(model = "") }, { Text(L.capture.modelChoice(edit.model)) })
                            if (edit.project != null) FilterChip(true, { editing = edit.copy(project = null) }, { Text(L.capture.savedProject) })
                            if (edit.permissionMode.isNotEmpty()) FilterChip(true, { editing = edit.copy(permissionMode = "") },
                                { Text(L.capture.modeChoice(edit.permissionMode)) })
                            Button({
                                ChatPresets.write(context, edit)
                                presets = ChatPresets.list(context)
                                editing = null
                            }, enabled = edit.valid()) { Text(L.capture.savePreset) }
                        }
                    } else if (preset != null) {
                        item {
                            Text("${HomeIcons.agentLabel(preset.agent)} · ${preset.model.ifBlank { L.capture.currentModel }}")
                            Text("${preset.hostName} · ${preset.project ?: L.capture.currentProject}")
                            if (preset.permissionMode.isNotBlank()) Text(L.capture.requiredMode(preset.permissionMode), style = MaterialTheme.typography.bodySmall)
                            Text(preset.compose(request.text))
                            request.items.filter { it.uri != null }.map { it.name }.forEach { Text(it) }
                            Text(L.capture.presetHint, style = MaterialTheme.typography.bodySmall)
                            Button({
                                perform {
                                    val target = AgyAccessTarget.capture(vm.authPreferences)
                                    check(request.origin == null || ai.antigem.data.files.IncomingShare.pending.value === request.origin) { L.capture.sharedFilesChanged }
                                    check(target.ownerKey("") == preset.owner) { L.capture.reconnect(preset.hostName) }
                                    check(preset.agent in vm.enabledAgents.value) { L.capture.enableAgent }
                                    check(vm.currentConversation.value != null && vm.sharedDraft.value == null) { L.capture.waitForChat }
                                    check(preset.model.isBlank() || vm.modelsFor(preset.agent).any { it.id == preset.model }) { L.capture.modelUnavailable }
                                    check(preset.permissionMode.isBlank() || vm.modeFor(preset.agent) == preset.permissionMode) { L.capture.modeChanged }
                                    val project = preset.project?.let { path ->
                                        IdeDaemonManager.projects.value.firstOrNull { HostFileUri.sameFolder(it.path, path) }
                                            ?: throw IllegalStateException(L.capture.projectUnavailable)
                                    }
                                    if (project != null) IdeDaemonManager.setActiveProject(project)
                                    vm.startNewChat(preset.agent)
                                    val new = checkNotNull(vm.currentConversation.value)
                                    check(new.agent == preset.agent && !new.isCloud) { L.capture.selectProject }
                                    if (preset.model.isNotBlank()) vm.selectModel(preset.model)
                                    check(preset.permissionMode.isBlank() || vm.modeFor(preset.agent) == preset.permissionMode) { L.capture.newChatPermissions }
                                    if (project != null) check(HostFileUri.sameFolder(new.workspaceUri, project.path)) { L.capture.projectChanged }
                                    onOpen()
                                    vm.stageShare(preset.agent, new.id, request.items, preset.compose(request.text))
                                    request.origin?.let { ai.antigem.data.files.IncomingShare.clearIf(it) }
                                    ChatPresets.request.value = null
                                }
                            }, enabled = !busy) { Text(L.capture.openDraft) }
                        }
                    } else {
                        item {
                            Text(L.capture.presetCreateHint, style = MaterialTheme.typography.bodyMedium)
                            Button({
                                val source = chat ?: return@Button
                                val selected = model
                                perform {
                                    val target = AgyAccessTarget.capture(vm.authPreferences)
                                    check(source.id == vm.currentConversation.value?.id) { L.capture.chatChanged }
                                    editing = ChatPreset(UUID.randomUUID().toString(), "", source.agent, selected,
                                        target.ownerKey(""), target.label, source.workspaceUri.takeIf { it.isNotBlank() && source.agent != AgentKind.LOCAL }
                                            ?.let { HostFileUri.toPath(it) }, "", permissionMode = vm.modeFor(source.agent))
                                }
                            }, enabled = !busy && chat?.isCloud == false && presets.size < 64) { Text(L.capture.fromChat) }
                        }
                        items(presets, key = { it.id }) { p ->
                            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                    Text(p.name, style = MaterialTheme.typography.titleMedium)
                                    Text("${HomeIcons.agentLabel(p.agent)} · ${p.hostName}", style = MaterialTheme.typography.bodySmall)
                                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                                        TextButton({ chosen = p; error = "" }) { Text(L.capture.usePresetAction) }
                                        TextButton({ editing = p }) { Text(L.common.edit) }
                                        TextButton({ ChatPresets.pin(context, p) }) { Text(L.capture.pin) }
                                        TextButton({ remove = p }) { Text(L.common.delete) }
                                    }
                                }
                            }
                        }
                    }
                    item { TextButton(::close) { Text(L.common.back) } }
                }
            }
        }
        remove?.let { p ->
            AlertDialog(onDismissRequest = { remove = null }, title = { Text(L.capture.deletePreset(p.name)) },
                confirmButton = { TextButton({ ChatPresets.write(context, p, true); presets = ChatPresets.list(context); remove = null }) { Text(L.common.delete) } },
                dismissButton = { TextButton({ remove = null }) { Text(L.common.cancel) } })
        }
    }
}
