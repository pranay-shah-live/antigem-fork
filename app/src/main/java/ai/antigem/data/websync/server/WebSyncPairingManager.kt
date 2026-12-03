package ai.antigem.data.websync.server

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Manages WhatsApp-Web-style pairing sessions:
 * - Desktop browser calls `POST /api/web-sync/pair/init` -> receives `pairSessionId`, `challenge`, `code`.
 * - Desktop renders QR `{ v: 1, id, challenge }`.
 * - Phone scans QR (or user enters the 6-digit fallback code on desktop).
 * - On approval, browser receives `claimToken` and exchanges it for an `HttpOnly` session cookie.
 */
class WebSyncPairingManager(private val sessionStore: WebSyncSessionStore) {

    enum class Status { PENDING, APPROVED, CLAIMED, DENIED, EXPIRED, LOCKED }

    data class PairSession(
        val pairSessionId: String,
        val challenge: String,
        val code: String,
        val deviceName: String,
        val browser: String,
        val os: String,
        val ip: String,
        val createdAt: Long,
        val expiresAt: Long,
        @Volatile var status: Status = Status.PENDING,
        @Volatile var failedAttempts: Int = 0,
        @Volatile var claimToken: String? = null
    )

    data class PendingRequestUi(
        val pairSessionId: String,
        val deviceName: String,
        val browser: String,
        val os: String,
        val ip: String,
        val code: String,
        val expiresAt: Long
    )

    sealed class VerifyCodeOutcome {
        data class Success(val issued: WebSyncSessionStore.IssuedSession) : VerifyCodeOutcome()
        object NotFound : VerifyCodeOutcome()
        object Expired : VerifyCodeOutcome()
        object Locked : VerifyCodeOutcome()
        data class WrongCode(val remainingAttempts: Int) : VerifyCodeOutcome()
    }

    companion object {
        const val TTL_MS = 120_000L
        const val MAX_CODE_ATTEMPTS = 3
        private const val MAX_ACTIVE_PENDING = 20
    }

    private val rng = SecureRandom()
    private val sessions = ConcurrentHashMap<String, PairSession>()
    private val listeners = ConcurrentHashMap<String, MutableList<(PairSession) -> Unit>>()

    private val _pendingForPhone = MutableStateFlow<List<PendingRequestUi>>(emptyList())
    val pendingForPhone: StateFlow<List<PendingRequestUi>> = _pendingForPhone.asStateFlow()

    fun initPairing(
        deviceName: String,
        browser: String,
        os: String,
        ip: String
    ): PairSession {
        pruneExpired()
        if (sessions.size >= MAX_ACTIVE_PENDING) {
            val oldest = sessions.values.minByOrNull { it.createdAt }
            if (oldest != null) sessions.remove(oldest.pairSessionId)
        }
        val now = System.currentTimeMillis()
        val pairSession = PairSession(
            pairSessionId = UUID.randomUUID().toString(),
            challenge = randomHex(16),
            code = "%06d".format(rng.nextInt(1_000_000)),
            deviceName = deviceName.ifBlank { "Desktop Browser" }.take(80),
            browser = browser.ifBlank { "Browser" }.take(40),
            os = os.take(40),
            ip = ip.take(64),
            createdAt = now,
            expiresAt = now + TTL_MS
        )
        sessions[pairSession.pairSessionId] = pairSession
        publishPending()
        return pairSession
    }

    /** Called by the Android phone after scanning the desktop's QR code or tapping Approve. */
    fun approveFromPhone(pairSessionId: String, expectedChallenge: String? = null): Boolean {
        pruneExpired()
        val session = sessions[pairSessionId] ?: return false
        synchronized(session) {
            if (session.status != Status.PENDING) return false
            if (System.currentTimeMillis() > session.expiresAt) {
                session.status = Status.EXPIRED
                publishPending()
                return false
            }
            if (expectedChallenge != null && !constantTimeEquals(expectedChallenge, session.challenge)) {
                return false
            }
            session.claimToken = randomHex(24)
            session.status = Status.APPROVED
        }
        publishPending()
        notifyListeners(session)
        return true
    }

    fun denyFromPhone(pairSessionId: String): Boolean {
        val session = sessions[pairSessionId] ?: return false
        synchronized(session) {
            if (session.status != Status.PENDING) return false
            session.status = Status.DENIED
        }
        publishPending()
        notifyListeners(session)
        return true
    }

    /** Flow A: Browser exchanges its one-time `claimToken` for an authenticated session. */
    fun claimApprovedSession(pairSessionId: String, claimToken: String): WebSyncSessionStore.IssuedSession? {
        pruneExpired()
        val session = sessions[pairSessionId] ?: return null
        synchronized(session) {
            if (session.status != Status.APPROVED) return null
            val expected = session.claimToken ?: return null
            if (!constantTimeEquals(claimToken, expected)) return null
            session.status = Status.CLAIMED
            session.claimToken = null
        }
        sessions.remove(pairSessionId)
        listeners.remove(pairSessionId)
        publishPending()
        return sessionStore.createSession(session.deviceName, session.browser, session.os, session.ip)
    }

    /** Flow B: Browser submits the 6-digit code shown on the phone. */
    fun verifyCode(pairSessionId: String, code: String): VerifyCodeOutcome {
        pruneExpired()
        val session = sessions[pairSessionId] ?: return VerifyCodeOutcome.NotFound
        val digits = code.filter(Char::isDigit)
        synchronized(session) {
            if (System.currentTimeMillis() > session.expiresAt) {
                session.status = Status.EXPIRED
                publishPending()
                return VerifyCodeOutcome.Expired
            }
            if (session.status == Status.LOCKED) return VerifyCodeOutcome.Locked
            if (session.status != Status.PENDING) return VerifyCodeOutcome.NotFound

            if (!constantTimeEquals(digits, session.code)) {
                session.failedAttempts++
                if (session.failedAttempts >= MAX_CODE_ATTEMPTS) {
                    session.status = Status.LOCKED
                    publishPending()
                    notifyListeners(session)
                    return VerifyCodeOutcome.Locked
                }
                return VerifyCodeOutcome.WrongCode(MAX_CODE_ATTEMPTS - session.failedAttempts)
            }
            session.status = Status.CLAIMED
        }
        sessions.remove(pairSessionId)
        listeners.remove(pairSessionId)
        publishPending()
        return VerifyCodeOutcome.Success(
            sessionStore.createSession(session.deviceName, session.browser, session.os, session.ip)
        )
    }

    fun getStatus(pairSessionId: String): PairSession? {
        pruneExpired()
        return sessions[pairSessionId]
    }

    fun addStatusListener(pairSessionId: String, cb: (PairSession) -> Unit) {
        val list = listeners.computeIfAbsent(pairSessionId) { mutableListOf() }
        synchronized(list) { list.add(cb) }
    }

    fun removeStatusListener(pairSessionId: String, cb: (PairSession) -> Unit) {
        val list = listeners[pairSessionId] ?: return
        synchronized(list) { list.remove(cb) }
    }

    fun pruneExpired() {
        val now = System.currentTimeMillis()
        var changed = false
        val it = sessions.entries.iterator()
        while (it.hasNext()) {
            val s = it.next().value
            if (now > s.expiresAt && (s.status == Status.PENDING || s.status == Status.APPROVED)) {
                s.status = Status.EXPIRED
                notifyListeners(s)
                it.remove()
                listeners.remove(s.pairSessionId)
                changed = true
            } else if (now - s.expiresAt > 60_000L) {
                it.remove()
                listeners.remove(s.pairSessionId)
                changed = true
            }
        }
        if (changed) publishPending()
    }

    private fun notifyListeners(session: PairSession) {
        val list = listeners[session.pairSessionId] ?: return
        val copy = synchronized(list) { list.toList() }
        copy.forEach { runCatching { it(session) } }
    }

    private fun publishPending() {
        val now = System.currentTimeMillis()
        _pendingForPhone.value = sessions.values
            .filter { it.status == Status.PENDING && now <= it.expiresAt }
            .sortedByDescending { it.createdAt }
            .map {
                PendingRequestUi(
                    pairSessionId = it.pairSessionId,
                    deviceName = it.deviceName,
                    browser = it.browser,
                    os = it.os,
                    ip = it.ip,
                    code = it.code,
                    expiresAt = it.expiresAt
                )
            }
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        return MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
    }

    private fun randomHex(numBytes: Int): String {
        val b = ByteArray(numBytes)
        rng.nextBytes(b)
        return b.joinToString("") { "%02x".format(it) }
    }
}
