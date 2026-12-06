package ai.antigem.data.jarvis

import android.content.Context
import android.content.SharedPreferences
import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.MessageRole
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Jarvis' replies that the app added to a normal chat (Jarvis called in with "/jarvis …", see [JarvisGuest]).
 *
 * A chat's message list belongs to its agent (Claude Code, OpenCode, Codex, DeepSeek Harness, Antigravity), so the app
 * cannot write into the agent's own transcript. These messages are kept here, tagged `author = "jarvis"`, and merged
 * into the chat on screen ([ai.antigem.ui.chat.ChatViewModel.messages]). They survive a restart; the agent itself never
 * sees them, so its own memory of the conversation stays exactly as it was.
 */
object JarvisChatNotes {
    /** The tag on every app-added Jarvis message (`ChatMessage.author`). */
    const val AUTHOR = "jarvis"

    /** A reply is cut to this many characters (the end of a reply holds its conclusion). */
    const val RESULT_MAX = 4000

    /** How many Jarvis replies one chat keeps; the oldest are dropped. */
    private const val MAX_PER_CHAT = 200
    private const val KEY = "notes"

    private val json = Json { ignoreUnknownKeys = true }

    private var sp: SharedPreferences? = null
    private val _notes = MutableStateFlow<Map<String, List<ChatMessage>>>(emptyMap())

    /** chat id → Jarvis' replies in that chat, oldest first. */
    val notes: StateFlow<Map<String, List<ChatMessage>>> = _notes.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (sp != null) return
        val p = context.applicationContext.getSharedPreferences("jarvis_chat_notes", Context.MODE_PRIVATE)
        sp = p
        _notes.value = runCatching { load(p) }.getOrDefault(emptyMap())
    }

    /** Adds Jarvis' answer in [chatId] (at once, so it shows while the chat is open). */
    @Synchronized
    fun add(chatId: String, text: String) {
        val body = text.trim()
        if (chatId.isBlank() || body.isEmpty()) return
        val msg = ChatMessage(
            id = UUID.randomUUID().toString(),
            conversationId = chatId,
            role = MessageRole.ASSISTANT,
            content = body.take(RESULT_MAX),
            author = AUTHOR
        )
        val next = (_notes.value[chatId].orEmpty() + msg).takeLast(MAX_PER_CHAT)
        _notes.value = _notes.value + (chatId to next)
        save()
    }

    /** Forgets every Jarvis reply in [chatId] (the chat was deleted or cleared). */
    @Synchronized
    fun clear(chatId: String) {
        if (!_notes.value.containsKey(chatId)) return
        _notes.value = _notes.value - chatId
        save()
    }

    private fun load(p: SharedPreferences): Map<String, List<ChatMessage>> {
        val raw = p.getString(KEY, null)?.takeIf { it.isNotBlank() } ?: return emptyMap()
        val obj = JSONObject(raw)
        val out = LinkedHashMap<String, List<ChatMessage>>()
        for (k in obj.keys()) {
            val arr = obj.optJSONArray(k) ?: continue
            val list = (0 until arr.length()).mapNotNull { i ->
                runCatching { json.decodeFromString(ChatMessage.serializer(), arr.getString(i)) }.getOrNull()
            }
            if (list.isNotEmpty()) out[k] = list
        }
        return out
    }

    private fun save() {
        val e = sp?.edit() ?: return
        val obj = JSONObject()
        _notes.value.forEach { (chatId, list) ->
            val arr = JSONArray()
            list.forEach { arr.put(json.encodeToString(ChatMessage.serializer(), it)) }
            obj.put(chatId, arr)
        }
        e.putString(KEY, obj.toString())
        e.apply()
    }
}