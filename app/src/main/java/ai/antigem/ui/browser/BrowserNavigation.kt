package ai.antigem.ui.browser

/**
 * A tab can be attached by Compose before its posted load runs, or created by the load itself.
 * The posted action owns the navigation in either case. Keep credentials out of the tab model.
 */
internal class BrowserNavigation {
    private var pending: Any? = null

    val awaitingLoad get() = pending != null

    fun reserve(): Any = Any().also { pending = it }

    fun claim(ticket: Any): Boolean {
        if (ticket !== pending) return false
        pending = null
        return true
    }

    fun cancel() {
        pending = null
    }
}

// AGY and OpenCode both exchange a single-use loopback URL for a browser cookie.
private val loginUrl = Regex("""(?i)(https?://(?:127(?:\.\d{1,3}){3}|localhost):\d+/)(?:__antigem/login\?[^\s"'<>]+|auth/connect/[^\s"'<>]+)""")

internal fun containsBrowserLogin(text: String): Boolean =
    (text.contains("/__antigem/login", ignoreCase = true) || text.contains("/auth/connect/", ignoreCase = true)) &&
        loginUrl.containsMatchIn(text)

internal fun browserPublicText(text: String): String {
    if (!containsBrowserLogin(text)) return text
    return loginUrl.replace(text) { it.groupValues[1] }
}
