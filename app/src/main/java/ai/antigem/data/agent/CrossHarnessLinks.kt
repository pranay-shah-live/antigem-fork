package ai.antigem.data.agent

import ai.antigem.domain.model.Conversation
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.remote.AgyHubClient
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/**
 * Lightweight cross-harness parent-child link map loaded from `$HOME/.antigem/chat-links.json` on the hub.
 *
 * Format: flat JSON object mapping child conversation ID -> parent conversation ID:
 * `{ "<childId>": "<parentId>" }`
 *
 * Allows CLI-spawned chats from another harness (e.g. `codex exec`, `opencode run`, `claude -p`)
 * to nest cleanly under the calling chat in the Sessions drawer using the existing fork/sub-chat UI,
 * with zero Jarvis or MCP involvement.
 */
object CrossHarnessLinks {
    private const val LINKS_RELATIVE_PATH = ".antigem/chat-links.json"
    private const val MIN_REFRESH_INTERVAL_MS = 3_000L

    private val _parentByChild = MutableStateFlow<Map<String, String>>(emptyMap())
    val parentByChild: StateFlow<Map<String, String>> = _parentByChild.asStateFlow()

    @Volatile
    private var lastRefreshMs: Long = 0L

    @Volatile
    private var lastHubUrl: String = ""

    /**
     * Resolves a conversation's effective parent ID: native same-harness [Conversation.parentConversationId]
     * first, falling back to the cross-harness link map if present.
     */
    fun effectiveParentId(conv: Conversation, links: Map<String, String>): String? =
        conv.parentConversationId?.takeIf { it.isNotBlank() && it != conv.id }
            ?: links[conv.id]?.takeIf { it.isNotBlank() && it != conv.id }


    /**
     * Hydrates [Conversation.parentConversationId] from [links] for chats that lack a native parent.
     * Returns the same list instance when nothing changes to avoid unnecessary recompositions.
     */
    fun hydrate(
        conversations: List<Conversation>,
        links: Map<String, String> = parentByChild.value
    ): List<Conversation> {
        if (links.isEmpty() || conversations.isEmpty()) return conversations
        var changed = false
        val out = conversations.map { conv ->
            val effective = effectiveParentId(conv, links)
            if (effective != null && effective != conv.parentConversationId) {
                changed = true
                conv.copy(parentConversationId = effective)
            } else {
                conv
            }
        }
        return if (changed) out else conversations
    }

    /**
     * Refreshes the in-memory link map from `$HOME/.antigem/chat-links.json` over the existing hub connection.
     * Silently keeps the previous map (or empty) if the file does not exist or the hub is unreachable.
     */
    suspend fun refresh(
        agyHubClient: AgyHubClient,
        hubUrl: String = AuthPreferences.currentHubUrl,
        force: Boolean = false
    ) {
        val now = System.currentTimeMillis()
        if (!force && hubUrl == lastHubUrl && now - lastRefreshMs < MIN_REFRESH_INTERVAL_MS) return
        lastRefreshMs = now
        lastHubUrl = hubUrl

        val homeUri = agyHubClient.getLocalUserInfo(hubUrl).getOrNull()?.second
            ?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() } ?: return
        val fileUri = "$homeUri/$LINKS_RELATIVE_PATH"
        val b64 = agyHubClient.readFileAsBase64(uri = fileUri, hubUrl = hubUrl).getOrNull() ?: return
        val parsed = runCatching {
            val json = String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
            val obj = JSONObject(json)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val child = keys.next().trim()
                    val parent = obj.optString(child).trim()
                    if (child.isNotEmpty() && parent.isNotEmpty() && child != parent) {
                        put(child, parent)
                    }
                }
            }
        }.getOrNull() ?: return

        if (parsed != _parentByChild.value) {
            _parentByChild.value = parsed
        }
    }

    /**
     * Records a child -> parent cross-harness link immediately in memory and persists it to
     * `$HOME/.antigem/chat-links.json` on the hub (best effort).
     */
    suspend fun addLink(
        childId: String,
        parentId: String,
        agyHubClient: AgyHubClient,
        hubUrl: String = AuthPreferences.currentHubUrl
    ) {
        val child = childId.trim()
        val parent = parentId.trim()
        if (child.isEmpty() || parent.isEmpty() || child == parent) return

        // Update in-memory immediately so the drawer nests without waiting for a refresh cycle
        _parentByChild.value = _parentByChild.value + (child to parent)

        val homeUri = agyHubClient.getLocalUserInfo(hubUrl).getOrNull()?.second
            ?.trim()?.trimEnd('/')?.takeIf { it.isNotBlank() } ?: return
        val fileUri = "$homeUri/$LINKS_RELATIVE_PATH"

        // Read latest map from disk to avoid clobbering links written by CLI tools
        val merged = LinkedHashMap<String, String>()
        val existingB64 = agyHubClient.readFileAsBase64(uri = fileUri, hubUrl = hubUrl).getOrNull()
        if (existingB64 != null) {
            runCatching {
                val obj = JSONObject(String(Base64.decode(existingB64, Base64.DEFAULT), Charsets.UTF_8))
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next().trim()
                    val v = obj.optString(k).trim()
                    if (k.isNotEmpty() && v.isNotEmpty() && k != v) merged[k] = v
                }
            }
        } else {
            merged.putAll(_parentByChild.value)
        }
        merged[child] = parent

        val out = JSONObject()
        merged.forEach { (k, v) -> out.put(k, v) }
        val encoded = Base64.encodeToString(out.toString(2).toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        agyHubClient.writeFile(uri = fileUri, base64Content = encoded, overwrite = true, hubUrl = hubUrl)
        _parentByChild.value = merged
    }
}
