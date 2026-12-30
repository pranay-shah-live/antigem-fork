package ai.antigem.data.remote

/**
 * Keeps AntiGem phone-tools MCP entries aligned with the active app's loopback port and device key across
 * agent config files (JSON, JSONC, and TOML), without reformatting files or touching unrelated MCP servers.
 */
internal object McpConfigSync {

    /** Every loopback MCP port an install of this app may have used: full app release/debug, Lite release/debug. */
    val KNOWN_MCP_PORTS: Set<Int> = setOf(8767, 8768, 8777, 8778)

    /** Agent config files relative to a home directory (phone-local or remote SSH server). */
    val TARGET_PATHS: List<String> = listOf(
        ".gemini/config/mcp_config.json",
        ".gemini/antigravity/mcp_config.json",
        ".claude.json",
        ".config/opencode/opencode.json",
        ".config/opencode/opencode.jsonc",
        ".antigem_bridge/opencode/opencode.json",
        ".codex/config.toml",
        ".dsh/config.json"
    )

    private data class SpanEdit(val start: Int, val end: Int, val replacement: String)

    /**
     * Rewrites matching AntiGem loopback MCP entries in [content] to use [targetPort] and (when non-blank)
     * [deviceKey]. Returns `null` when nothing needed changing.
     */
    fun rewrite(content: String, relativePath: String, targetPort: Int, deviceKey: String): String? =
        if (relativePath.endsWith(".toml", ignoreCase = true)) {
            rewriteToml(content, targetPort, deviceKey)
        } else {
            rewriteJson(content, targetPort, deviceKey)
        }

    /** Returns the `(start, end)` offset of the port digits in [rawUrl] if it targets a known AntiGem endpoint. */
    private fun findBridgePortRange(rawUrl: String): IntRange? {
        val normalized = rawUrl.replace("\\/", "/")
        val scheme = "http://127.0.0.1:"
        if (!normalized.startsWith(scheme, ignoreCase = false)) return null
        val afterHost = normalized.substring(scheme.length)
        val colonEnd = afterHost.indexOf('/')
        if (colonEnd <= 0) return null
        val portStr = afterHost.substring(0, colonEnd)
        val port = portStr.toIntOrNull() ?: return null
        if (port !in KNOWN_MCP_PORTS) return null
        val pathAndRest = afterHost.substring(colonEnd)
        val path = pathAndRest.substringBefore('?').substringBefore('#')
        if (path !in McpDeviceId.bridgePaths) return null

        val rawIdx = rawUrl.indexOf("127.0.0.1:")
        if (rawIdx < 0) return null
        val portStart = rawIdx + "127.0.0.1:".length
        return portStart until (portStart + portStr.length)
    }

    private fun escapeJson(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"")

    private fun applyEdits(text: String, edits: List<SpanEdit>): String? {
        if (edits.isEmpty()) return null
        val sb = StringBuilder(text)
        for (edit in edits.sortedByDescending { it.start }) {
            sb.replace(edit.start, edit.end, edit.replacement)
        }
        return sb.toString()
    }

    // ---------------------------------------------------------------------------------------------------------
    // JSON / JSONC (preserves formatting, comments, key order, and escaped slashes)
    // ---------------------------------------------------------------------------------------------------------

    private data class JsonProp(
        val key: String,
        val valueRaw: String?,
        val valueStart: Int,
        val valueEnd: Int,
        val objectStart: Int,
        val objectEnd: Int
    )

    private fun rewriteJson(text: String, targetPort: Int, deviceKey: String): String? {
        val edits = mutableListOf<SpanEdit>()
        val len = text.length
        val portStr = targetPort.toString()
        val escapedKey = escapeJson(deviceKey)

        fun skipWsAndComments(from: Int): Int {
            var i = from
            while (i < len) {
                val c = text[i]
                when {
                    c == ' ' || c == '\t' || c == '\r' || c == '\n' || c == ',' -> i++
                    c == '/' && i + 1 < len && text[i + 1] == '/' -> {
                        i += 2
                        while (i < len && text[i] != '\n') i++
                    }
                    c == '/' && i + 1 < len && text[i + 1] == '*' -> {
                        i += 2
                        while (i + 1 < len && !(text[i] == '*' && text[i + 1] == '/')) i++
                        i = if (i + 1 < len) i + 2 else len
                    }
                    else -> return i
                }
            }
            return i
        }

        fun scanStringEnd(startQuote: Int): Int {
            var i = startQuote + 1
            while (i < len) {
                val c = text[i]
                if (c == '\\') { i += 2; continue }
                if (c == '"') return i
                i++
            }
            return -1
        }

        fun scanCompoundEnd(start: Int, open: Char, close: Char): Int {
            var i = start
            var depth = 0
            while (i < len) {
                val c = text[i]
                when {
                    c == '"' -> {
                        val end = scanStringEnd(i)
                        if (end < 0) return -1
                        i = end + 1
                    }
                    c == '/' && i + 1 < len && text[i + 1] == '/' -> {
                        i += 2
                        while (i < len && text[i] != '\n') i++
                    }
                    c == '/' && i + 1 < len && text[i + 1] == '*' -> {
                        i += 2
                        while (i + 1 < len && !(text[i] == '*' && text[i + 1] == '/')) i++
                        i = if (i + 1 < len) i + 2 else len
                    }
                    c == open -> { depth++; i++ }
                    c == close -> {
                        depth--
                        if (depth == 0) return i
                        i++
                    }
                    else -> i++
                }
            }
            return -1
        }

        fun parseObjectProps(objStart: Int, objEnd: Int): List<JsonProp> {
            val props = mutableListOf<JsonProp>()
            var i = skipWsAndComments(objStart + 1)
            while (i < objEnd) {
                if (text[i] != '"') { i++; continue }
                val keyEnd = scanStringEnd(i)
                if (keyEnd < 0 || keyEnd >= objEnd) break
                val key = text.substring(i + 1, keyEnd)
                i = skipWsAndComments(keyEnd + 1)
                if (i >= objEnd || text[i] != ':') continue
                i = skipWsAndComments(i + 1)
                if (i >= objEnd) break
                when (text[i]) {
                    '"' -> {
                        val valEnd = scanStringEnd(i)
                        if (valEnd < 0 || valEnd >= objEnd) break
                        props += JsonProp(key, text.substring(i + 1, valEnd), i + 1, valEnd, -1, -1)
                        i = skipWsAndComments(valEnd + 1)
                    }
                    '{' -> {
                        val end = scanCompoundEnd(i, '{', '}')
                        if (end < 0 || end > objEnd) break
                        props += JsonProp(key, null, -1, -1, i, end)
                        i = skipWsAndComments(end + 1)
                    }
                    '[' -> {
                        val end = scanCompoundEnd(i, '[', ']')
                        if (end < 0 || end > objEnd) break
                        i = skipWsAndComments(end + 1)
                    }
                    else -> {
                        while (i < objEnd && text[i] != ',' && text[i] != '}' && !text[i].isWhitespace()) i++
                        i = skipWsAndComments(i)
                    }
                }
            }
            return props
        }

        fun visitObject(objStart: Int, objEnd: Int) {
            val props = parseObjectProps(objStart, objEnd)
            val urlProp = props.firstOrNull { (it.key == "url" || it.key == "serverUrl") && it.valueRaw != null }
            val portRange = urlProp?.valueRaw?.let(::findBridgePortRange)
            if (urlProp != null && portRange != null) {
                val raw = urlProp.valueRaw!!
                if (raw.substring(portRange) != portStr) {
                    edits += SpanEdit(urlProp.valueStart + portRange.first, urlProp.valueStart + portRange.last + 1, portStr)
                }
                if (deviceKey.isNotBlank()) {
                    val headersProp = props.firstOrNull { it.key == "headers" && it.objectStart >= 0 }
                    if (headersProp != null) {
                        for (h in parseObjectProps(headersProp.objectStart, headersProp.objectEnd)) {
                            if (McpDeviceId.isHeader(h.key) && h.valueRaw != null && h.valueRaw != escapedKey) {
                                edits += SpanEdit(h.valueStart, h.valueEnd, escapedKey)
                            }
                        }
                    }
                }
                return
            }
            for (p in props) {
                if (p.objectStart >= 0) {
                    visitObject(p.objectStart, p.objectEnd)
                }
            }
        }

        // Also scan objects nested inside JSON arrays.
        var i = 0
        while (i < len) {
            when (text[i]) {
                '"' -> {
                    val end = scanStringEnd(i)
                    if (end < 0) break
                    i = end + 1
                }
                '/' -> {
                    if (i + 1 < len && text[i + 1] == '/') {
                        i += 2
                        while (i < len && text[i] != '\n') i++
                    } else if (i + 1 < len && text[i + 1] == '*') {
                        i += 2
                        while (i + 1 < len && !(text[i] == '*' && text[i + 1] == '/')) i++
                        i = if (i + 1 < len) i + 2 else len
                    } else {
                        i++
                    }
                }
                '{' -> {
                    val end = scanCompoundEnd(i, '{', '}')
                    if (end < 0) break
                    visitObject(i, end)
                    i = end + 1
                }
                else -> i++
            }
        }

        return applyEdits(text, edits)
    }

    // ---------------------------------------------------------------------------------------------------------
    // TOML (Codex config.toml)
    // ---------------------------------------------------------------------------------------------------------

    private val sectionHeaderRegex = Regex("""^\s*\[\s*mcp_servers\.([^\.\[\]\s"]+|"[^"]+")(?:\.(http_headers))?\s*\]\s*(?:#.*)?$""")
    private val anySectionRegex = Regex("""^\s*\[[^\]]+\]\s*(?:#.*)?$""")
    private val kvLineRegex = Regex("""^(\s*)([A-Za-z0-9_-]+)(\s*=\s*)(["'])(.*?)\4(\s*(?:#.*)?)$""")

    private fun rewriteToml(text: String, targetPort: Int, deviceKey: String): String? {
        val lines = text.split('\n')
        val matchedServers = mutableSetOf<String>()

        // Pass 1: identify [mcp_servers.<name>] tables pointing at a known AntiGem endpoint.
        var currentServer: String? = null
        var inHeaders = false
        for (line in lines) {
            val sec = sectionHeaderRegex.matchEntire(line)
            if (sec != null) {
                currentServer = sec.groupValues[1]
                inHeaders = sec.groupValues[2] == "http_headers"
                continue
            }
            if (anySectionRegex.matches(line)) {
                currentServer = null
                inHeaders = false
                continue
            }
            val server = currentServer ?: continue
            if (inHeaders) continue
            val kv = kvLineRegex.matchEntire(line) ?: continue
            if (kv.groupValues[2] == "url" && findBridgePortRange(kv.groupValues[5]) != null) {
                matchedServers += server
            }
        }
        if (matchedServers.isEmpty()) return null

        // Pass 2: rewrite only matching server tables and their http_headers sub-tables.
        val portStr = targetPort.toString()
        var changed = false
        currentServer = null
        inHeaders = false
        val out = lines.map { line ->
            val sec = sectionHeaderRegex.matchEntire(line)
            if (sec != null) {
                currentServer = sec.groupValues[1]
                inHeaders = sec.groupValues[2] == "http_headers"
                return@map line
            }
            if (anySectionRegex.matches(line)) {
                currentServer = null
                inHeaders = false
                return@map line
            }
            val server = currentServer ?: return@map line
            if (server !in matchedServers) return@map line
            val kv = kvLineRegex.matchEntire(line) ?: return@map line
            val indent = kv.groupValues[1]
            val key = kv.groupValues[2]
            val eq = kv.groupValues[3]
            val quote = kv.groupValues[4]
            val value = kv.groupValues[5]
            val tail = kv.groupValues[6]

            when {
                !inHeaders && key == "url" -> {
                    val range = findBridgePortRange(value) ?: return@map line
                    if (value.substring(range) == portStr) return@map line
                    changed = true
                    "$indent$key$eq$quote${value.replaceRange(range, portStr)}$quote$tail"
                }
                inHeaders && McpDeviceId.isHeader(key) && deviceKey.isNotBlank() -> {
                    val encoded = if (quote == "\"") escapeJson(deviceKey) else deviceKey
                    if (value == encoded) return@map line
                    changed = true
                    "$indent$key$eq$quote$encoded$quote$tail"
                }
                else -> line
            }
        }
        return if (changed) out.joinToString("\n") else null
    }
}
