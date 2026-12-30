package ai.antigem.ui.chat

import ai.antigem.data.agent.ChatSessionStore
import ai.antigem.data.agent.codex.*
import ai.antigem.data.agent.side.*
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.domain.model.AgentKind
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CodexSideChatTest {
    private class Settings : CodexSettings {
        override val permissionMode = MutableStateFlow(CodexPolicy.MODE_ASK)
        override val model = MutableStateFlow("fixture")
        override val effort = MutableStateFlow("low")
        override fun setModel(id: String) = Unit
        override fun setEffort(effort: String) = Unit
        override fun setPermissionMode(mode: String) = Unit
    }

    private class Bridge : CodexBridgeTransport {
        val methods = mutableListOf<String>()
        val targets = mutableListOf<String>()
        var acceptBoundary = true
        override fun baseHttpUrl() = "http://localhost"
        override val httpClient = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
            val rpc = Json.parseToJsonElement(body).jsonObject
            val method = rpc.getValue("method").jsonPrimitive.content
            methods += method
            val params = rpc.getValue("params").jsonObject
            targets += params.getValue("threadId").jsonPrimitive.content
            val result = when (method) {
                "thread/fork" -> """{"thread":{"id":"child","forkedFromId":"parent","ephemeral":true}}"""
                "turn/start" -> """{"turn":{"id":"turn","status":"inProgress"}}"""
                "turn/interrupt" -> {
                    assertEquals("turn", params.getValue("turnId").jsonPrimitive.content)
                    "{}"
                }
                "thread/inject_items", "thread/unsubscribe" -> "{}"
                else -> error(method)
            }
            val response = if (!acceptBoundary && method == "thread/inject_items") """{"success":false,"error":"unsupported"}"""
                else """{"success":true,"result":$result}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(response.toResponseBody()).build()
        }.build()
        override val wsClient get() = httpClient
    }

    private val target = SideTarget(AgentKind.CODEX, "parent", "", "fixture",
        AuthPreferences.currentBridgeHttpUrl, AuthPreferences.currentHubUrl, AuthPreferences.pcOverride?.pcId)

    private fun TestScope.controller(bridge: Bridge): SideQuestionController {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backend = CodexChatBackend(backgroundScope, ChatSessionStore(), Settings(), CodexBridgeClient(bridge, dispatcher),
            mainDispatcher = dispatcher, worker = dispatcher)
        return SideQuestionController(this, { target }, CodexSideChat(this, backend))
    }

    @Test fun followUpReusesChildAndStopAddressesOnlyItsTurn() = runTest {
        val bridge = Bridge()
        val panel = controller(bridge)
        panel.open(target, "first")
        runCurrent()
        val backend = panel.codex!!.backend
        val session = checkNotNull(backend.sideThread)
        assertEquals("child", session.id)
        session.notification("turn/started", Json.parseToJsonElement("""{"turn":{"id":"turn"}}""").jsonObject)
        session.notification("item/completed", Json.parseToJsonElement(
            """{"turnId":"turn","item":{"type":"agentMessage","id":"msg","text":"side reply"}}"""
        ).jsonObject)
        session.notification("turn/completed", Json.parseToJsonElement("""{"turn":{"id":"turn","status":"completed"}}""").jsonObject)
        runCurrent()
        assertEquals("side reply", panel.state.value.history.single().answer.text)
        panel.hide()
        panel.open(target, "follow up")
        runCurrent()
        assertSame(session, backend.sideThread)
        panel.stop()
        runCurrent()
        assertEquals(listOf("thread/fork", "thread/inject_items", "turn/start", "turn/start", "turn/interrupt", "thread/unsubscribe"), bridge.methods)
        assertEquals(listOf("parent") + List(5) { "child" }, bridge.targets)
        assertTrue(backend.messages.value.isEmpty())
        assertNull(backend.sideThread)
    }

    @Test fun unsupportedBoundaryClosesChildWithoutSendingAnything() = runTest {
        val bridge = Bridge().apply { acceptBoundary = false }
        val panel = controller(bridge)
        panel.open(target, "private")
        runCurrent()
        assertEquals(listOf("thread/fork", "thread/inject_items", "thread/unsubscribe"), bridge.methods)
        assertEquals("private", panel.state.value.draft)
        assertTrue(panel.state.value.history.isEmpty())
    }
}
