package ai.antigem.ui.files

import ai.antigem.data.files.IncomingItem
import ai.antigem.data.homescreen.HomeIcons
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.Conversation
import ai.antigem.ui.chat.ChatViewModel
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

@Composable
internal fun ShareToChat(
    vm: ChatViewModel, files: List<IncomingItem>, back: () -> Unit,
    choose: (AgentKind, Conversation?, String) -> Unit
) {
    val chats by vm.conversations.collectAsState()
    val current by vm.currentConversation.collectAsState()
    val agents by vm.enabledAgents.collectAsState()
    var search by remember { mutableStateOf("") }
    var text by remember(files) { mutableStateOf(files.mapNotNull { it.text }.joinToString("\n")) }
    val matches = remember(chats, search, current) {
        chats.asSequence().filterNot { it.readOnly || it.archived }.filter { it.title.contains(search, true) || it.workspaceUri.contains(search, true) }
            .filterNot { it.id == current?.id && it.agent == current?.agent }.take(80).toList()
    }
    Dialog(onDismissRequest = back) {
        Surface(shape = MaterialTheme.shapes.extraLarge) {
            LazyColumn(Modifier.fillMaxWidth().imePadding(), contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text("Add to chat", style = MaterialTheme.typography.titleLarge)
                    Text("Attachments are copied to the selected host when you choose a chat. Review the draft before sending.",
                        style = MaterialTheme.typography.bodySmall)
                    files.filter { it.uri != null }.take(4).forEach {
                        Text(it.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (files.count { it.uri != null } > 4) Text("+ ${files.count { it.uri != null } - 4} more")
                    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Message") }, maxLines = 5)
                }
                if (files.any { it.uri != null } || text.isNotBlank()) {
                    current?.takeIf { it.agent in agents && !it.readOnly }?.let { c ->
                        item {
                            Button({ choose(c.agent, c, text) }, Modifier.fillMaxWidth()) {
                                Text("Current · ${c.title}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    item {
                        TextButton({
                            ai.antigem.ui.chat.ChatPresets.request.value = ai.antigem.ui.chat.PresetRequest(items = files, text = text)
                        }) { Text("Use a chat preset") }
                        Text("New chat")
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            agents.forEach { agent ->
                                OutlinedButton({ choose(agent, null, text) }, enabled = current != null) {
                                    Text(HomeIcons.agentLabel(agent))
                                }
                            }
                        }
                        OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Find a chat or project") })
                    }
                    items(matches) { chat ->
                        Surface(onClick = { choose(chat.agent, chat, text) }, shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainer) {
                            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                Text(chat.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(listOf(HomeIcons.agentLabel(chat.agent), chat.workspaceUri.substringAfterLast('/'))
                                    .filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                item { TextButton(back) { Text("Back") } }
            }
        }
    }
}
