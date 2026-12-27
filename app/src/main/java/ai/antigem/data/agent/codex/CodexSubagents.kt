package ai.antigem.data.agent.codex

import ai.antigem.data.agent.PromptText
import ai.antigem.data.agent.opencode.a
import ai.antigem.data.agent.opencode.bool
import ai.antigem.data.agent.opencode.long
import ai.antigem.data.agent.opencode.o
import ai.antigem.data.agent.opencode.str
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.Conversation
import ai.antigem.i18n.L
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

private fun JsonObject?.field(vararg names: String): String? =
    names.firstNotNullOfOrNull { key -> str(key)?.trim()?.takeIf(String::isNotEmpty) }

private fun String.agentName() = trimEnd('/').substringAfterLast('/').takeIf { it.isNotBlank() && it != "root" }

/** The v2 thread wrapper uses camelCase, but persisted SessionSource payloads use snake_case. */
internal fun codexConversation(t: JsonObject, archived: Boolean): Conversation? {
    val id = t.field("id") ?: return null
    val source = t.o("source")
    val sub = source.o("subAgent") ?: source.o("sub_agent")
    val spawn = sub.o("thread_spawn") ?: sub.o("threadSpawn")
    val subKind = source.field("subAgent", "sub_agent")
    if (subKind in setOf("review", "compact", "memory_consolidation", "memoryConsolidation") ||
        sub?.containsKey("other") == true ||
        t.str("source") in setOf("subAgentReview", "subAgentCompact", "subAgentOther")) return null
    val parent = (t.field("parentThreadId", "parent_thread_id") ?: spawn.field("parent_thread_id", "parentThreadId"))
        ?.takeUnless { it == id }
    // A session ID, agent path or fork source alone is never a parent thread ID.
    if (parent == null && (sub != null || subKind != null || t.bool("ephemeral") == true)) return null
    val role = t.field("agentRole", "agent_role") ?: spawn.field("agent_role", "agentRole")
    val label = t.field("agentNickname", "agent_nickname") ?: spawn.field("agent_nickname", "agentNickname")
        ?: (t.field("agentPath", "agent_path") ?: spawn.field("agent_path", "agentPath"))?.agentName() ?: role
    val title = t.str("name")?.let(PromptText::cleanTitle)?.takeIf(String::isNotBlank)
        ?: t.str("preview")?.let(PromptText::cleanTitle)?.lineSequence()?.firstOrNull { it.isNotBlank() }
            ?.trim()?.let { if (it.length > 60) it.take(60) + "…" else it }
        ?: if (parent == null) "New Chat" else label ?: L.drawer.chatHistoryDrawer.subagent
    val created = t.long("createdAt") ?: t.long("created_at") ?: 0L
    val cwd = t.str("cwd").orEmpty()
    return Conversation(
        id = id, sessionId = id, title = title, agent = AgentKind.CODEX, archived = archived,
        modelId = t.str("model").orEmpty(), createdAt = created * 1000,
        updatedAt = (t.long("updatedAt") ?: t.long("updated_at") ?: created) * 1000,
        isRunning = t.o("status").str("type") == "active",
        workspaceUri = if (cwd.isBlank()) "" else "file://$cwd",
        parentConversationId = parent, subagentRole = label.takeIf { parent != null },
        subagentTypeName = role.takeIf { parent != null },
        nestingDepth = if (parent == null) 0 else (spawn.long("depth") ?: 1L).coerceIn(1, 32).toInt()
    )
}

internal data class CodexSpawn(val id: String, val name: String?, val active: Boolean?)

/** A wait, message, interrupt or list can refer to a sibling. Only creation identifies a parent. */
internal fun codexSpawns(parent: String, item: JsonObject): List<CodexSpawn> {
    val type = item.str("type")
    if (type != "subAgentActivity" && type != "collabAgentToolCall") return emptyList()
    val name = item.field("agentNickname", "agent_nickname") ?: item.field("agentPath", "agent_path")?.agentName()
        ?: item.field("agentRole", "agent_role")
    return when (type) {
        "subAgentActivity" -> {
            val id = item.field("agentThreadId", "agent_thread_id")?.takeUnless { it == parent } ?: return emptyList()
            val active = when (item.str("kind")) {
                "started" -> true
                "completed", "interrupted" -> false
                else -> return emptyList()
            }
            listOf(CodexSpawn(id, name, active))
        }
        "collabAgentToolCall" -> {
            if (item.str("tool") !in setOf("spawnAgent", "spawn_agent") || item.str("status") == "failed") return emptyList()
            val sender = item.field("senderThreadId", "sender_thread_id")
            if (sender != null && sender != parent) return emptyList()
            val states = item.o("agentsStates") ?: item.o("agents_states")
            val ids = (item.a("receiverThreadIds") ?: item.a("receiver_thread_ids")).orEmpty()
                .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
                .ifEmpty { states?.keys.orEmpty().toList() }
            ids.distinct().filter { it.isNotBlank() && it != parent }.map { id ->
                val state = states.o(id)
                val active = when (state.str("status")) {
                    "running", "pendingInit" -> true
                    "completed", "errored", "shutdown", "notFound" -> false
                    else -> null
                }
                CodexSpawn(id, state.field("agentNickname", "agent_nickname") ?: name, active)
            }
        }
        else -> emptyList()
    }
}

/** Worker-owned metadata for children missing from a limited or lagging thread/list page.
 * Never retain transcript items, tool prompts or results here. */
internal class CodexSubagents {
    private val children = linkedMapOf<String, Conversation>()
    private val deleted = linkedSetOf<String>()

    fun clear() {
        children.clear()
        deleted.clear()
    }

    fun contains(id: String) = id in children

    fun forget(id: String): Set<String> {
        val gone = descendants(id, children.values).mapTo(hashSetOf(id)) { it.id }
        children.keys.removeAll(gone)
        deleted.addAll(gone)
        while (deleted.size > 256) deleted.remove(deleted.first())
        return gone
    }

    fun archive(id: String, value: Boolean) {
        children[id]?.let { children[id] = it.copy(archived = value) }
    }

    fun remember(chat: Conversation): Boolean {
        val parent = chat.parentConversationId ?: return false
        if (chat.id in deleted || parent in deleted || parent == chat.id) return false
        var next = parent
        var depth = 0
        while (next in children) {
            next = children[next]?.parentConversationId ?: break
            if (next == chat.id || ++depth > 32) return false
        }
        val previous = children[chat.id]
        val merged = chat.copy(
            subagentRole = chat.subagentRole ?: previous?.subagentRole,
            subagentTypeName = chat.subagentTypeName ?: previous?.subagentTypeName
        )
        if (previous == merged) return false
        children[chat.id] = merged
        if (children.size > 512) children.remove(children.keys.first())
        return true
    }

    fun discover(parent: String, spawn: CodexSpawn, time: Long): Boolean {
        val known = children[spawn.id]
        if (known != null) {
            if (known.parentConversationId != parent || known.subagentRole != null || spawn.name == null) return false
            return remember(known.copy(subagentRole = spawn.name))
        }
        return remember(Conversation(
            id = spawn.id, sessionId = spawn.id, agent = AgentKind.CODEX, parentConversationId = parent,
            title = spawn.name ?: L.drawer.chatHistoryDrawer.subagent, subagentRole = spawn.name,
            nestingDepth = (children[parent]?.nestingDepth ?: 0) + 1,
            createdAt = time, updatedAt = time
        ))
    }

    /** Real thread metadata wins over the live placeholder. Omitted children stay with
     * their listed parent, never as independent chats after the parent leaves history. */
    fun merge(list: List<Conversation>, selected: Conversation? = null): List<Conversation> {
        val rows = linkedMapOf<String, Conversation>()
        for (chat in list) {
            if (chat.id in deleted || chat.id in rows) continue
            val child = children[chat.id]
            rows[chat.id] = if (child == null) chat else chat.copy(
                parentConversationId = chat.parentConversationId ?: child.parentConversationId,
                subagentRole = chat.subagentRole ?: child.subagentRole,
                subagentTypeName = chat.subagentTypeName ?: child.subagentTypeName,
                nestingDepth = maxOf(chat.nestingDepth, child.nestingDepth)
            )
        }
        if (children.isNotEmpty()) {
            // Heavy activity in other chats can push the open parent off the first page.
            if (selected != null && selected.agent == AgentKind.CODEX && selected.id !in deleted &&
                selected.id !in rows && selected.parentConversationId == null &&
                children.values.any { it.parentConversationId == selected.id }) rows[selected.id] = selected
            val byParent = children.values.groupBy { it.parentConversationId }
            val todo = ArrayDeque(rows.keys)
            while (todo.isNotEmpty()) {
                for (child in byParent[todo.removeFirst()].orEmpty()) {
                    if (child.id in rows) continue
                    rows[child.id] = child
                    todo.addLast(child.id)
                }
            }
        }
        return rows.values.toList()
    }

    companion object {
        /** Only follow explicit parent links, including when a server ignores ancestorThreadId. */
        fun descendants(parent: String, rows: Collection<Conversation>): List<Conversation> {
            val byParent = rows.groupBy { it.parentConversationId }
            val seen = hashSetOf(parent)
            val todo = ArrayDeque<String>().apply { add(parent) }
            val result = mutableListOf<Conversation>()
            while (todo.isNotEmpty()) {
                for (child in byParent[todo.removeFirst()].orEmpty()) {
                    if (!seen.add(child.id)) continue
                    result.add(child)
                    todo.addLast(child.id)
                }
            }
            return result
        }
    }
}
