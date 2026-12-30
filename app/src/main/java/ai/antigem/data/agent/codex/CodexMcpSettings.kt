package ai.antigem.data.agent.codex

import ai.antigem.data.agent.opencode.a
import ai.antigem.data.agent.opencode.bool
import ai.antigem.data.agent.opencode.o
import ai.antigem.data.agent.opencode.obj
import ai.antigem.data.agent.opencode.str
import ai.antigem.i18n.L
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.*

/** One visit to the selected bridge's Codex user configuration. Status is global, not chat-specific. */
internal class CodexMcpSettings(private val client: CodexBridgeClient, private val host: CodexBackendHost) {
    data class Server(val name: String, val config: JsonObject, val status: String?, val error: String?, val toolCount: Int)
    data class Inventory(val servers: List<Server>, val statusFailure: Throwable?)
    class ReloadFailed(cause: Throwable) : Exception(cause.message, cause)

    suspend fun config(): JsonObject {
        val result = client.rpc("config/read", buildJsonObject { put("includeLayers", false) }).getOrThrow()
        val config = checkNotNull(result.obj().o("config")) { L.settings.shell.unavailable }
        return config.o("mcp_servers") ?: JsonObject(emptyMap())
    }

    suspend fun list(only: String? = null, previous: List<Server> = emptyList()): Result<Inventory> = runCatching {
        val cfg = config()
        val targets = cfg.filter { (name, entry) -> (only == null || only == name) && entry.obj().bool("enabled") != false }
        val live = mutableMapOf<String, JsonObject>()
        val probe = runCatching {
            if (targets.isNotEmpty()) {
                var cursor: String? = null
                val seen = mutableSetOf<String>()
                // Allow for a slow custom startup without changing Codex's server timeout.
                val seconds = targets.values.maxOfOrNull { it.obj().startupSeconds().toDoubleOrNull() ?: 0.0 } ?: 0.0
                val budget = (seconds * 1000 + 10_000).toLong().coerceIn(60_000L, 140_000L)
                do {
                    val page = client.rpc("mcpServerStatus/list", buildJsonObject {
                        put("detail", "toolsAndAuthOnly")
                        only?.let { put("serverName", it) }
                        cursor?.let { put("cursor", it) }
                    }, timeoutMs = budget).getOrThrow().obj()
                    val data = checkNotNull(page.a("data")) { L.codex.mcp.statusUnavailable }
                    for (item in data) {
                        val server = item.obj() ?: continue
                        live[server.str("name") ?: continue] = server
                    }
                    if (only != null && only in live) break
                    cursor = page.str("nextCursor")?.takeIf { it.isNotBlank() }
                    cursor?.let { check(seen.add(it)) { L.codex.mcp.statusUnavailable } }
                } while (cursor != null)
            }
        }
        currentCoroutineContext().ensureActive()
        val prior = previous.associateBy { it.name }
        Inventory(cfg.keys.sorted().map { name ->
            val config = cfg.o(name) ?: JsonObject(emptyMap())
            // A scoped check must not reset the other rows or reuse a stale result for the target.
            if (only != null && only != name && name !in live) {
                prior[name]?.takeIf { it.config == config }?.let { return@map it }
            }
            val st = live[name]
            val error = st.str("toolsError")?.takeIf { it.isNotBlank() }
            val runtime = st.str("runtimeStatus")
            val status = when {
                config.bool("enabled") == false -> "disabled"
                runtime == "authenticationRequired" -> runtime
                error != null -> "failed"
                runtime != null -> runtime
                st.str("authStatus") == "notLoggedIn" -> "authenticationRequired"
                st.o("tools") != null -> "connected"
                else -> null
            }
            val detail = when {
                status == "disabled" -> null
                only == name && st == null -> probe.exceptionOrNull()?.message
                else -> error
            }
            Server(name, config, status, detail, st.o("tools")?.size ?: 0)
        }, probe.exceptionOrNull())
    }

    suspend fun reload(): Result<Unit> = client.rpc("config/mcpServer/reload").map { Unit }

    private suspend fun write(name: String, edits: Map<String, JsonElement>) {
        check(name.isNotBlank() && '.' !in name) { L.settings.mcpDeviceId.serverChanged }
        client.rpc("config/batchWrite", buildJsonObject {
            put("edits", buildJsonArray {
                edits.forEach { (suffix, value) ->
                    add(buildJsonObject {
                        put("keyPath", "mcp_servers.$name$suffix")
                        put("value", value)
                        put("mergeStrategy", "replace")
                    })
                }
            })
            put("reloadUserConfig", true)
        }).getOrThrow()
        reload().exceptionOrNull()?.let { throw ReloadFailed(it) }
    }

    suspend fun remove(name: String) = runCatching { write(name, mapOf("" to JsonNull)) }

    suspend fun setEnabled(name: String, enabled: Boolean) = runCatching {
        write(name, mapOf(".enabled" to JsonPrimitive(enabled)))
    }

    suspend fun local(
        name: String, command: List<String>, env: Map<String, String>,
        previous: JsonObject? = null, timeout: String? = null
    ): Result<Unit> = runCatching {
        require(command.isNotEmpty())
        save(name, previous, timeout, buildJsonObject {
            put("command", command.first())
            if (command.size > 1) put("args", JsonArray(command.drop(1).map { JsonPrimitive(it) }))
            if (env.isNotEmpty()) put("env", JsonObject(env.mapValues { JsonPrimitive(it.value) }))
        })
    }

    suspend fun remote(
        name: String, url: String, headers: Map<String, String>,
        previous: JsonObject? = null, timeout: String? = null, refreshDeviceId: Boolean = false
    ): Result<Unit> = runCatching {
        if (refreshDeviceId) {
            check(host.isLocalAppMcpEndpoint(url) && previous.str("url") == url &&
                previous.o("env_http_headers").orEmpty().keys.none(host::isMcpDeviceIdHeader)) {
                L.settings.mcpDeviceId.serverChanged
            }
        }
        save(name, previous, timeout, buildJsonObject {
            put("url", url)
            if (headers.isNotEmpty()) put("http_headers", JsonObject(headers.mapValues { JsonPrimitive(it.value) }))
        })
    }

    // null means this caller has no timeout control. An explicitly cleared field restores inheritance.
    private suspend fun save(name: String, previous: JsonObject?, timeout: String?, fields: JsonObject) {
        val current = config().o(name)
        check(current == previous) { L.settings.mcpDeviceId.serverChanged }
        val next = buildJsonObject {
            fields.forEach { (key, value) -> put(key, value) }
            if (timeout == null || timeout == previous.startupSeconds()) {
                previous?.get("startup_timeout_sec")?.let { put("startup_timeout_sec", it) }
                previous?.get("startup_timeout_ms")?.let { put("startup_timeout_ms", it) }
            } else if (timeout.isNotBlank()) {
                require(validStartupSeconds(timeout))
                put("startup_timeout_sec", JsonPrimitive(timeout.toInt()))
            }
        }
        if (previous == null || previous.str("url") != fields.str("url")) {
            // Never carry hidden auth settings to a different endpoint or transport.
            write(name, mapOf("" to buildJsonObject {
                previous?.get("enabled")?.let { put("enabled", it) }
                next.forEach { (key, value) -> put(key, value) }
            }))
        } else {
            // Only touch editor-owned keys. Never copy unrelated effective settings into user config.
            val keys = if ("url" in fields) listOf("url", "http_headers") else listOf("command", "args", "env")
            val edits = (keys + listOf("startup_timeout_sec", "startup_timeout_ms"))
                .filter { key ->
                    val old = previous[key]
                    val empty = old == JsonNull || (old is JsonArray && old.isEmpty()) || (old is JsonObject && old.isEmpty())
                    old != next[key] && !(empty && key !in next)
                }
                .associate { ".$it" to (next[it] ?: JsonNull) }
            if (edits.isEmpty()) reload().exceptionOrNull()?.let { throw ReloadFailed(it) }
            else write(name, edits)
        }
    }
}

internal fun JsonObject?.startupSeconds(): String =
    str("startup_timeout_sec")?.removeSuffix(".0")
        ?: str("startup_timeout_ms")?.toLongOrNull()?.let { (it / 1000.0).toString().removeSuffix(".0") }.orEmpty()

internal fun validStartupSeconds(value: String): Boolean =
    value.isEmpty() || (value.all { it in '0'..'9' } && (value.toIntOrNull() ?: 0) > 0)
