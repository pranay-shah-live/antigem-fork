package ai.antigem.data.websync.sync

import android.content.Context
import ai.antigem.data.local.LocalPtySession
import ai.antigem.data.local.LocalTerminalManager
import ai.antigem.data.websync.server.WebSyncServer
import ai.antigem.data.websync.server.WebSyncWsCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket

/**
 * Multiplexes `/ws/web-sync/terminal` to [LocalTerminalManager] PTY sessions on the phone.
 * Streams terminal transcript deltas and accepts keyboard input + resize from the desktop browser.
 */
class WebSyncTerminalRelay(private val context: Context) : WebSyncServer.TerminalBridge {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun handleTerminalWebSocket(
        sessionId: String?,
        socket: Socket,
        input: InputStream,
        output: OutputStream,
        secWebSocketKey: String
    ) {
        val writeLock = Any()
        val accept = WebSyncWsCodec.acceptKey(secWebSocketKey)
        val upgrade = "HTTP/1.1 101 Switching Protocols\r\n" +
            "Upgrade: websocket\r\n" +
            "Connection: Upgrade\r\n" +
            "Sec-WebSocket-Accept: $accept\r\n\r\n"
        synchronized(writeLock) {
            output.write(upgrade.toByteArray(Charsets.US_ASCII))
            output.flush()
        }

        val currentId = LocalTerminalManager.activeSessionId.value
        var activeSession: LocalPtySession? = LocalTerminalManager.sessions.value
            .firstOrNull { it.id == sessionId }
            ?: LocalTerminalManager.sessions.value.firstOrNull { it.id == currentId }
            ?: LocalTerminalManager.sessions.value.firstOrNull()

        fun sendJson(obj: JSONObject) {
            runCatching { WebSyncWsCodec.writeText(output, writeLock, obj.toString()) }
        }

        fun sendSessionList() {
            val arr = JSONArray()
            LocalTerminalManager.sessions.value.forEach { s ->
                arr.put(JSONObject().apply {
                    put("id", s.id)
                    put("title", s.title.value)
                    put("isExited", s.isExited.value)
                    put("active", s.id == activeSession?.id)
                })
            }
            sendJson(JSONObject().put("type", "sessions").put("sessions", arr))
        }

        sendSessionList()

        // Stream transcript updates for the selected PTY session
        var lastTranscript = ""
        val pollJob: Job = scope.launch {
            while (isActive && !socket.isClosed) {
                val s = activeSession
                if (s != null) {
                    val screen = s.terminalSession.emulator?.screen
                    val text = runCatching { screen?.transcriptTextWithFullLinesJoined ?: "" }.getOrDefault("")
                    if (text != lastTranscript) {
                        val delta = if (lastTranscript.isNotEmpty() && text.startsWith(lastTranscript)) {
                            text.substring(lastTranscript.length)
                        } else {
                            // Full screen refresh if scrollback wrapped
                            "\u001b[2J\u001b[H$text"
                        }
                        lastTranscript = text
                        if (delta.isNotEmpty()) {
                            sendJson(
                                JSONObject()
                                    .put("type", "output")
                                    .put("sessionId", s.id)
                                    .put("data", delta)
                            )
                        }
                    }
                    if (s.isExited.value) {
                        sendJson(JSONObject().put("type", "exited").put("sessionId", s.id))
                    }
                }
                delay(60)
            }
        }

        try {
            while (!socket.isClosed) {
                val frame = WebSyncWsCodec.readMessage(input) { pong ->
                    runCatching { WebSyncWsCodec.writeFrame(output, writeLock, WebSyncWsCodec.OPCODE_PONG, pong) }
                } ?: break
                if (frame.opcode == WebSyncWsCodec.OPCODE_CLOSE) break
                if (frame.opcode != WebSyncWsCodec.OPCODE_TEXT) continue

                val msg = runCatching { JSONObject(String(frame.payload, Charsets.UTF_8)) }.getOrNull() ?: continue
                when (msg.optString("type")) {
                    "input" -> {
                        val data = msg.optString("data")
                        if (data.isNotEmpty()) activeSession?.write(data)
                    }
                    "resize" -> {
                        val cols = msg.optInt("cols", 120).coerceIn(20, 400)
                        val rows = msg.optInt("rows", 36).coerceIn(5, 200)
                        activeSession?.terminalSession?.updateSize(cols, rows, 0, 0)
                    }
                    "select" -> {
                        val targetId = msg.optString("sessionId")
                        val found = LocalTerminalManager.sessions.value.firstOrNull { it.id == targetId }
                        if (found != null) {
                            activeSession = found
                            lastTranscript = ""
                            sendSessionList()
                        }
                    }
                    "create" -> {
                        val cwd = msg.optString("cwd").takeIf { it.isNotBlank() }
                        val beforeIds = LocalTerminalManager.sessions.value.map { it.id }.toSet()
                        LocalTerminalManager.createNewSession(context.applicationContext, workingDir = cwd)
                        activeSession = LocalTerminalManager.sessions.value.firstOrNull { it.id !in beforeIds }
                            ?: LocalTerminalManager.sessions.value.lastOrNull()
                        lastTranscript = ""
                        sendSessionList()
                    }
                    "close" -> {
                        val targetId = msg.optString("sessionId")
                        if (targetId.isNotBlank()) {
                            LocalTerminalManager.closeSession(targetId)
                            if (activeSession?.id == targetId) {
                                activeSession = LocalTerminalManager.sessions.value.firstOrNull()
                                lastTranscript = ""
                            }
                            sendSessionList()
                        }
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            pollJob.cancel()
            runCatching { socket.close() }
        }
    }
}
