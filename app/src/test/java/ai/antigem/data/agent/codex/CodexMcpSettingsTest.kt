package ai.antigem.data.agent.codex

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class CodexMcpSettingsTest {
    private class Bridge(var servers: String = "{}") : CodexBridgeTransport {
        var address = "http://localhost"
        var failure: String? = null
        var status = """{"data":[]}"""
        val requests = mutableListOf<JsonObject>()
        val edits get() = requests.single { it["method"] == JsonPrimitive("config/batchWrite") }
            .getValue("params").jsonObject.getValue("edits").jsonArray.map { it.jsonObject }

        override fun baseHttpUrl() = address
        override val httpClient = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
            val rpc = Json.parseToJsonElement(body).jsonObject
            requests.add(rpc)
            val method = rpc.getValue("method").jsonPrimitive.content
            val result = when (method) {
                "config/read" -> """{"config":{"mcp_servers":$servers}}"""
                "mcpServerStatus/list" -> status
                "config/batchWrite", "config/mcpServer/reload" -> "{}"
                else -> error(method)
            }
            val reply = if (failure == method) """{"success":false,"error":"offline"}"""
                else """{"success":true,"result":$result}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(reply.toResponseBody()).build()
        }.build()
        override val wsClient get() = httpClient
        val mcp = CodexMcpSettings(CodexBridgeClient(this).forCurrentBridge(), CodexBackendHost.Default)
    }

    @Test fun timeoutValidation() {
        listOf("", "1", "60").forEach { assertTrue(validStartupSeconds(it)) }
        listOf("0", "-1", "0.5", "NaN", "2147483648").forEach { assertFalse(validStartupSeconds(it)) }
    }

    @Test fun blankInheritsAndRemoteOverrideIsNumeric() = runBlocking {
        val local = Bridge()
        local.mcp.local("demo", listOf("python"), emptyMap(), timeout = "").getOrThrow()
        assertFalse("startup_timeout_sec" in local.edits.single().getValue("value").jsonObject)
        val remote = Bridge()
        remote.mcp.remote("demo", "https://example.org", emptyMap(), timeout = "60").getOrThrow()
        assertEquals(JsonPrimitive(60), remote.edits.single().getValue("value").jsonObject["startup_timeout_sec"])
    }

    @Test fun clearingTimeoutOnlyDeletesThatKey() = runBlocking {
        val bridge = Bridge("""{"demo":{"command":"run","enabled":false,"startup_timeout_sec":60,"tool_timeout_sec":90}}""")
        val old = bridge.mcp.config().getValue("demo").jsonObject
        assertEquals("60", old.startupSeconds())
        bridge.mcp.local("demo", listOf("run"), emptyMap(), old, "").getOrThrow()
        val edit = bridge.edits.single()
        assertEquals(JsonPrimitive("mcp_servers.demo.startup_timeout_sec"), edit["keyPath"])
        assertEquals(JsonNull, edit["value"])
    }

    @Test fun editingCommandPreservesLegacyTimeoutAndDisabledState() = runBlocking {
        val bridge = Bridge("""{"demo":{"command":"run","enabled":false,"startup_timeout_ms":1250}}""")
        val old = bridge.mcp.config().getValue("demo").jsonObject
        assertEquals("1.25", old.startupSeconds())
        bridge.mcp.local("demo", listOf("other"), emptyMap(), old, old.startupSeconds()).getOrThrow()
        assertEquals(JsonPrimitive("mcp_servers.demo.command"), bridge.edits.single()["keyPath"])
    }

    @Test fun reloadFailureCanBeRetriedWithoutWritingAgain() = runBlocking {
        val bridge = Bridge()
        bridge.failure = "config/mcpServer/reload"
        val result = bridge.mcp.setEnabled("demo", true)
        assertTrue(result.exceptionOrNull() is CodexMcpSettings.ReloadFailed)
        bridge.failure = null
        bridge.mcp.reload().getOrThrow()
        assertEquals(1, bridge.edits.size)
    }

    @Test fun failedWriteNeverReloads() = runBlocking {
        val bridge = Bridge()
        bridge.failure = "config/batchWrite"
        val result = bridge.mcp.remove("demo")
        assertTrue(result.isFailure)
        assertFalse(result.exceptionOrNull() is CodexMcpSettings.ReloadFailed)
        assertEquals(1, bridge.requests.size)
    }

    @Test fun probeFailureKeepsConfigAndClearsStaleTargetStatus() = runBlocking {
        val bridge = Bridge("""{"a":{"command":"a"},"b":{"command":"b"}}""")
        bridge.status = """{"data":[{"name":"a","tools":{"one":{}}},{"name":"b","tools":{}}]}"""
        val initial = bridge.mcp.list().getOrThrow()
        assertEquals(1, initial.servers.first().toolCount)
        bridge.failure = "mcpServerStatus/list"
        val checked = bridge.mcp.list("a", initial.servers).getOrThrow()
        assertNotNull(checked.statusFailure)
        assertNull(checked.servers.first().status)
        assertEquals("connected", checked.servers.last().status)
        assertEquals(JsonPrimitive("a"), bridge.requests.last().getValue("params").jsonObject["serverName"])
    }

    @Test fun discoveryErrorsAndMissingRecordsAreNotConnected() = runBlocking {
        val bridge = Bridge("""{"a":{"command":"a"},"b":{"command":"b"},"c":{"enabled":false}}""")
        bridge.status = """{"data":[{"name":"a","runtimeStatus":"connected","tools":{},"toolsError":"timed out"}]}"""
        val servers = bridge.mcp.list().getOrThrow().servers
        assertEquals(listOf("failed", null, "disabled"), servers.map { it.status })
        assertEquals("timed out", servers.first().error)
    }

    @Test fun changedBridgeDoesNotReceiveTheEdit() = runBlocking {
        val bridge = Bridge()
        bridge.address = "http://other-host"
        assertTrue(bridge.mcp.setEnabled("demo", false).isFailure)
        assertTrue(bridge.requests.isEmpty())
    }
}
