package ai.antigem.domain.model

/**
 * One model request, separate from the aggregate [TokenUsage] on a reply. Zero counts for
 * [used] and [window] mean unknown. A cache read does not imply any particular lifetime.
 */
data class RequestUsage(
    val used: Long = 0,
    val window: Long = 0,
    val input: Long = 0,
    val output: Long = 0,
    val cacheRead: Long = 0,
    val cacheWrite: Long = 0,
    val atMs: Long? = null,
    val ttlMs: Long = 0,
    val model: String? = null,
    val compacted: Boolean = false,
    val estimated: Boolean = false
) {
    /** Never start a countdown just because a chat was reopened or a report was replayed. */
    fun remainingCacheMs(nowMs: Long): Long? {
        val start = atMs?.takeIf { it > 0 && it <= nowMs } ?: return null
        if (compacted || ttlMs <= 0 || (cacheRead <= 0 && cacheWrite <= 0)) return null
        return (ttlMs - (nowMs - start)).coerceAtLeast(0)
    }
}
