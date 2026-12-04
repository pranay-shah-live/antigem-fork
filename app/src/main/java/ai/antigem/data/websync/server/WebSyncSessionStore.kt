package ai.antigem.data.websync.server

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

/**
 * Persistent store of paired desktop browser sessions for Web Sync.
 * Raw session tokens are never stored; only SHA-256 hashes are persisted.
 */
class WebSyncSessionStore(context: Context) {

    data class LinkedBrowser(
        val sessionId: String,
        val deviceName: String,
        val browser: String,
        val os: String,
        val ip: String,
        val tokenHash: String,
        val csrfToken: String,
        val createdAt: Long,
        val lastSeenAt: Long
    ) {
        fun toPublicJson(isOnline: Boolean): JSONObject = JSONObject().apply {
            put("sessionId", sessionId)
            put("deviceName", deviceName)
            put("browser", browser)
            put("os", os)
            put("ip", ip)
            put("createdAt", createdAt)
            put("lastSeenAt", lastSeenAt)
            put("isOnline", isOnline)
        }

        internal fun toStorageJson(): JSONObject = JSONObject().apply {
            put("sessionId", sessionId)
            put("deviceName", deviceName)
            put("browser", browser)
            put("os", os)
            put("ip", ip)
            put("tokenHash", tokenHash)
            put("csrfToken", csrfToken)
            put("createdAt", createdAt)
            put("lastSeenAt", lastSeenAt)
        }

        companion object {
            fun fromJson(o: JSONObject): LinkedBrowser? = runCatching {
                LinkedBrowser(
                    sessionId = o.getString("sessionId"),
                    deviceName = o.optString("deviceName", "Desktop Browser"),
                    browser = o.optString("browser", "Browser"),
                    os = o.optString("os", ""),
                    ip = o.optString("ip", ""),
                    tokenHash = o.getString("tokenHash"),
                    csrfToken = o.getString("csrfToken"),
                    createdAt = o.optLong("createdAt", 0L),
                    lastSeenAt = o.optLong("lastSeenAt", 0L)
                )
            }.getOrNull()
        }
    }

    data class IssuedSession(
        val browser: LinkedBrowser,
        val rawSessionToken: String
    )

    companion object {
        private const val PREFS_NAME = "antigem_web_sync_sessions"
        private const val KEY_SESSIONS = "linked_browsers_json"
        const val COOKIE_NAME = "ag_websync"
    }

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()
    private val rng = SecureRandom()

    private val _sessions = MutableStateFlow<List<LinkedBrowser>>(loadFromPrefs())
    val sessions: StateFlow<List<LinkedBrowser>> = _sessions.asStateFlow()

    var onSessionRevoked: ((String) -> Unit)? = null

    fun createSession(
        deviceName: String,
        browser: String,
        os: String,
        ip: String
    ): IssuedSession {
        val rawToken = randomHex(32)
        val csrfToken = randomHex(24)
        val now = System.currentTimeMillis()
        val entry = LinkedBrowser(
            sessionId = UUID.randomUUID().toString(),
            deviceName = deviceName.ifBlank { "Desktop Browser" }.take(80),
            browser = browser.ifBlank { "Browser" }.take(40),
            os = os.take(40),
            ip = ip.take(64),
            tokenHash = sha256Hex(rawToken),
            csrfToken = csrfToken,
            createdAt = now,
            lastSeenAt = now
        )
        synchronized(lock) {
            val next = _sessions.value + entry
            saveLocked(next)
        }
        return IssuedSession(entry, rawToken)
    }

    /** Constant-time lookup by raw `ag_websync` cookie token. */
    fun authenticateCookie(rawToken: String?): LinkedBrowser? {
        if (rawToken.isNullOrBlank()) return null
        val presentedHash = sha256Hex(rawToken).toByteArray(Charsets.UTF_8)
        val list = _sessions.value
        var matched: LinkedBrowser? = null
        for (item in list) {
            if (MessageDigest.isEqual(presentedHash, item.tokenHash.toByteArray(Charsets.UTF_8))) {
                matched = item
            }
        }
        return matched
    }

    fun verifyCsrf(session: LinkedBrowser, presentedCsrf: String?): Boolean {
        if (presentedCsrf.isNullOrBlank()) return false
        return MessageDigest.isEqual(
            presentedCsrf.toByteArray(Charsets.UTF_8),
            session.csrfToken.toByteArray(Charsets.UTF_8)
        )
    }

    fun touchSession(sessionId: String, ip: String) {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val cur = _sessions.value
            val idx = cur.indexOfFirst { it.sessionId == sessionId }
            if (idx < 0) return
            val existing = cur[idx]
            // Avoid writing prefs on every single request; throttle to 60s unless IP changed.
            if (now - existing.lastSeenAt < 60_000L && (ip.isBlank() || ip == existing.ip)) return
            val updated = existing.copy(
                lastSeenAt = now,
                ip = ip.ifBlank { existing.ip }
            )
            val next = cur.toMutableList().apply { set(idx, updated) }
            saveLocked(next)
        }
    }

    fun revokeSession(sessionId: String): Boolean {
        val removed: Boolean
        synchronized(lock) {
            val cur = _sessions.value
            val next = cur.filterNot { it.sessionId == sessionId }
            removed = next.size != cur.size
            if (removed) saveLocked(next)
        }
        if (removed) onSessionRevoked?.invoke(sessionId)
        return removed
    }

    fun revokeAll() {
        val ids: List<String>
        synchronized(lock) {
            ids = _sessions.value.map { it.sessionId }
            saveLocked(emptyList())
        }
        ids.forEach { onSessionRevoked?.invoke(it) }
    }

    private fun loadFromPrefs(): List<LinkedBrowser> {
        val raw = prefs.getString(KEY_SESSIONS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { LinkedBrowser.fromJson(it) }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveLocked(list: List<LinkedBrowser>) {
        _sessions.value = list
        val arr = JSONArray().apply { list.forEach { put(it.toStorageJson()) } }
        prefs.edit().putString(KEY_SESSIONS, arr.toString()).apply()
    }

    private fun randomHex(numBytes: Int): String {
        val b = ByteArray(numBytes)
        rng.nextBytes(b)
        return b.joinToString("") { "%02x".format(it) }
    }

    private fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
