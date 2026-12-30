package ai.antigem.domain.model

import kotlinx.serialization.Serializable

/** Portable organization metadata. Folder IDs are independent of workspace paths and display names. */
@Serializable
data class ChatFolder(val id: String, val name: String, val icon: String = "folder", val color: Int = 0) {
    fun valid() = id.matches(ID) && name.isNotBlank() && name.length <= 64 &&
        name.none { it.isISOControl() } && icon in icons && color in 0..7

    companion object {
        private val ID = Regex("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
        val icons = listOf("folder", "code", "work", "star", "book", "science", "idea", "chat", "home", "art")
    }
}

/** One active set of account and execution-host namespaces. An empty membership means General. */
class ChatFolderIndex(
    val folders: List<ChatFolder>,
    private val assignments: Map<AgentKind, Map<String, String>>
) {
    val byId = folders.associateBy { it.id }
    fun folder(agent: AgentKind, chat: String): String? = assignments[agent]?.get(chat)?.takeIf { it in byId }

    companion object {
        val Empty = ChatFolderIndex(emptyList(), emptyMap())
    }
}
