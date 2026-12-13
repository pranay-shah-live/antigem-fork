package ai.antigem.data.websync.server

import android.content.Context
import android.util.Log
import ai.antigem.data.security.LocalPorts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Single-origin HTTP/1.1 + RFC 6455 WebSocket gateway for Web Sync.
 * Runs inside [ai.antigem.data.service.AntiGemService] so desktop browsers can steer the
 * Android app even when MainActivity is backgrounded or closed.
 */
class WebSyncServer private constructor(context: Context) {

    interface SyncBridge {
        suspend fun buildSnapshotJson(): JSONObject
        suspend fun handleCommand(action: String, payload: JSONObject): CommandResult
        fun onClientConnected(client: WsClient)
        fun onClientDisconnected(client: WsClient)
        fun onClientMessage(client: WsClient, text: String)
    }

    interface TerminalBridge {
        fun handleTerminalWebSocket(
            sessionId: String?,
            socket: Socket,
            input: InputStream,
            output: OutputStream,
            secWebSocketKey: String
        )
    }

    data class CommandResult(
        val ok: Boolean,
        val error: String? = null,
        val data: JSONObject? = null
    )

    class WsClient(
        val sessionId: String,
        private val socket: Socket,
        private val output: OutputStream,
        private val writeLock: Any = Any()
    ) {
        @Volatile
        var lastAckedSeq: Long = 0L

        fun sendText(text: String): Boolean = runCatching {
            if (socket.isClosed) return false
            WebSyncWsCodec.writeText(output, writeLock, text)
            true
        }.getOrDefault(false)

        fun close() {
            runCatching {
                WebSyncWsCodec.writeFrame(output, writeLock, WebSyncWsCodec.OPCODE_CLOSE, ByteArray(0))
            }
            runCatching { socket.close() }
        }
    }

    private class HttpRequest(
        val method: String,
        val rawPath: String,
        val path: String,
        val query: Map<String, String>,
        val headers: Map<String, String>,
        val bodyBytes: ByteArray
    ) {
        val bodyText: String get() = String(bodyBytes, Charsets.UTF_8)
    }

    companion object {
        private const val TAG = "WebSyncServer"
        const val DEFAULT_PORT = 8443
        private const val MAX_HEADER_BYTES = 64 * 1024
        private const val MAX_BODY_BYTES = 256L * 1024 * 1024

        @Volatile
        private var instanceRef: WebSyncServer? = null

        fun getInstance(context: Context): WebSyncServer {
            return instanceRef ?: synchronized(this) {
                instanceRef ?: WebSyncServer(context.applicationContext).also { instanceRef = it }
            }
        }

        fun peekInstance(): WebSyncServer? = instanceRef
    }

    private val appContext = context.applicationContext
    val sessionStore = WebSyncSessionStore(appContext)
    val pairingManager = WebSyncPairingManager(sessionStore)
    private val proxy = WebSyncProxy(appContext)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clientPool = Executors.newCachedThreadPool()
    private val lifecycleLock = Any()
    private var acceptJob: Job? = null
    private var serverSocket: ServerSocket? = null

    /** Bumped on every start/stop so a winding-down accept loop can never clobber a newer one. */
    @Volatile
    private var generation = 0

    private val activeClients = ConcurrentHashMap<WsClient, Boolean>()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _boundPort = MutableStateFlow(DEFAULT_PORT)
    val boundPort: StateFlow<Int> = _boundPort.asStateFlow()

    private val _onlineSessionIds = MutableStateFlow<Set<String>>(emptySet())
    val onlineSessionIds: StateFlow<Set<String>> = _onlineSessionIds.asStateFlow()

    private val _activeClientCount = MutableStateFlow(0)
    val activeClientCount: StateFlow<Int> = _activeClientCount.asStateFlow()

    @Volatile
    var syncBridge: SyncBridge? = null

    @Volatile
    var terminalBridge: TerminalBridge? = null

    init {
        sessionStore.onSessionRevoked = { revokedId ->
            activeClients.keys.filter { it.sessionId == revokedId }.forEach { client ->
                activeClients.remove(client)
                syncBridge?.onClientDisconnected(client)
                client.close()
            }
            refreshOnlineCounts()
        }
    }

    fun start(preferredPort: Int = DEFAULT_PORT) {
        synchronized(lifecycleLock) {
            if (_isRunning.value) return
            val myGeneration = ++generation
            acceptJob = scope.launch {
                var boundSocket: ServerSocket? = null
                try {
                    val bindAddr = InetAddress.getByName("0.0.0.0")
                    var port = preferredPort
                    for (attempt in 0..5) {
                        try {
                            boundSocket = ServerSocket(port, 50, bindAddr)
                            break
                        } catch (_: Exception) {
                            port++
                        }
                    }
                    val finalSock = boundSocket ?: ServerSocket(0, 50, bindAddr)
                    boundSocket = finalSock
                    synchronized(lifecycleLock) {
                        // stop() (or another start) happened while we were binding.
                        if (generation != myGeneration) {
                            runCatching { finalSock.close() }
                            return@launch
                        }
                        serverSocket = finalSock
                        _boundPort.value = finalSock.localPort
                        LocalPorts.add(finalSock.localPort)
                        _isRunning.value = true
                    }
                    Log.i(TAG, "WebSyncServer listening on 0.0.0.0:${finalSock.localPort}")

                    while (generation == myGeneration && !finalSock.isClosed) {
                        val client = finalSock.accept()
                        clientPool.execute { handleConnection(client) }
                    }
                } catch (e: Exception) {
                    if (generation == myGeneration && _isRunning.value) {
                        Log.e(TAG, "Accept loop error", e)
                    }
                } finally {
                    runCatching { boundSocket?.close() }
                    synchronized(lifecycleLock) {
                        // An old loop must never clear the state of a newer one.
                        if (generation == myGeneration) {
                            _isRunning.value = false
                            serverSocket = null
                        }
                    }
                }
            }
        }
    }

    fun stop() {
        synchronized(lifecycleLock) {
            generation++
            _isRunning.value = false
            acceptJob?.cancel()
            acceptJob = null
            activeClients.keys.forEach { it.close() }
            activeClients.clear()
            refreshOnlineCounts()
            runCatching { serverSocket?.close() }
            serverSocket = null
        }
        Log.i(TAG, "WebSyncServer stopped")
    }

    fun broadcastText(text: String) {
        val dead = mutableListOf<WsClient>()
        for (client in activeClients.keys) {
            if (!client.sendText(text)) {
                dead.add(client)
            }
        }
        if (dead.isNotEmpty()) {
            dead.forEach {
                activeClients.remove(it)
                syncBridge?.onClientDisconnected(it)
                it.close()
            }
            refreshOnlineCounts()
        }
    }

    /** Returns categorized IPv4 addresses reachable by desktop browsers on the same network. */
    fun getReachableUrls(): List<Pair<String, String>> {
        val port = _boundPort.value
        val results = mutableListOf<Pair<String, String>>()
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (iface.isLoopback || !iface.isUp) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        val label = when {
                            ip.startsWith("100.") || iface.name.startsWith("tun") || iface.name.startsWith("wg") -> "VPN / Tailscale (${iface.name})"
                            iface.name.startsWith("wlan") -> "Wi-Fi (${iface.name})"
                            iface.name.startsWith("eth") -> "Ethernet (${iface.name})"
                            else -> iface.name
                        }
                        results.add(label to "http://$ip:$port")
                    }
                }
            }
        }
        results.add("USB (adb forward)" to "http://localhost:$port")
        return results
    }

    private fun handleConnection(socket: Socket) {
        try {
            socket.soTimeout = 0
            val input = BufferedInputStream(socket.getInputStream(), 16 * 1024)
            val output = socket.getOutputStream()
            val req = readHttpRequest(input) ?: run {
                socket.close()
                return
            }
            val remoteIp = socket.inetAddress?.hostAddress.orEmpty()

            if (isWebSocketUpgrade(req)) {
                handleWebSocket(req, remoteIp, socket, input, output)
                return
            }

            handleHttp(req, remoteIp, output)
            socket.close()
        } catch (_: Exception) {
            runCatching { socket.close() }
        }
    }

    private fun handleWebSocket(
        req: HttpRequest,
        remoteIp: String,
        socket: Socket,
        input: InputStream,
        output: OutputStream
    ) {
        if (!isSameOriginWebSocket(req)) {
            writeJson(output, 403, JSONObject().put("error", "Cross-origin WebSocket rejected"))
            socket.close()
            return
        }
        val wsKey = req.headers["sec-websocket-key"].orEmpty()
        if (wsKey.isBlank()) {
            writeJson(output, 400, JSONObject().put("error", "Missing Sec-WebSocket-Key"))
            socket.close()
            return
        }

        // Unauthenticated pairing status channel
        if (req.path == "/ws/web-sync-pair") {
            val pairId = req.query["id"].orEmpty()
            val pairSession = pairingManager.getStatus(pairId)
            if (pairSession == null) {
                writeJson(output, 404, JSONObject().put("error", "Pairing session not found"))
                socket.close()
                return
            }
            servePairingWebSocket(pairSession, socket, input, output, wsKey)
            return
        }

        val session = authenticateRequest(req)
        if (session == null) {
            writeJson(output, 401, JSONObject().put("error", "Authentication required"))
            socket.close()
            return
        }
        sessionStore.touchSession(session.sessionId, remoteIp)

        // Proxy WebSocket to bridge/hub
        val proxyTarget = proxy.resolveTarget(req.path)
        if (proxyTarget != null) {
            proxy.proxyWebSocket(proxyTarget, req.rawPath, socket, input, output, wsKey)
            return
        }

        // Terminal PTY WebSocket
        if (req.path == "/ws/web-sync/terminal") {
            val tb = terminalBridge
            if (tb == null) {
                writeJson(output, 503, JSONObject().put("error", "Terminal relay unavailable"))
                socket.close()
                return
            }
            tb.handleTerminalWebSocket(req.query["sessionId"], socket, input, output, wsKey)
            return
        }

        // Main unified state sync WebSocket
        if (req.path == "/ws/web-sync") {
            serveSyncWebSocket(session, socket, input, output, wsKey)
            return
        }

        writeJson(output, 404, JSONObject().put("error", "Unknown WebSocket route"))
        socket.close()
    }

    private fun servePairingWebSocket(
        pairSession: WebSyncPairingManager.PairSession,
        socket: Socket,
        input: InputStream,
        output: OutputStream,
        wsKey: String
    ) {
        val writeLock = Any()
        completeWsHandshake(output, writeLock, wsKey)

        fun pushState(s: WebSyncPairingManager.PairSession) {
            val payload = JSONObject().apply {
                put("type", "pair_status")
                put("pairSessionId", s.pairSessionId)
                put("status", s.status.name.lowercase())
                if (s.status == WebSyncPairingManager.Status.APPROVED && s.claimToken != null) {
                    put("claimToken", s.claimToken)
                }
            }
            runCatching { WebSyncWsCodec.writeText(output, writeLock, payload.toString()) }
        }

        val listener: (WebSyncPairingManager.PairSession) -> Unit = { updated -> pushState(updated) }
        pairingManager.addStatusListener(pairSession.pairSessionId, listener)
        pushState(pairSession)

        try {
            while (!socket.isClosed) {
                val frame = WebSyncWsCodec.readMessage(input) { pong ->
                    runCatching { WebSyncWsCodec.writeFrame(output, writeLock, WebSyncWsCodec.OPCODE_PONG, pong) }
                } ?: break
                if (frame.opcode == WebSyncWsCodec.OPCODE_CLOSE) break
            }
        } catch (_: Exception) {
        } finally {
            pairingManager.removeStatusListener(pairSession.pairSessionId, listener)
            runCatching { socket.close() }
        }
    }

    private fun serveSyncWebSocket(
        session: WebSyncSessionStore.LinkedBrowser,
        socket: Socket,
        input: InputStream,
        output: OutputStream,
        wsKey: String
    ) {
        val writeLock = Any()
        completeWsHandshake(output, writeLock, wsKey)

        var client: WsClient? = null

        try {
            while (!socket.isClosed) {
                val frame = WebSyncWsCodec.readMessage(input) { pong ->
                    runCatching { WebSyncWsCodec.writeFrame(output, writeLock, WebSyncWsCodec.OPCODE_PONG, pong) }
                } ?: break

                if (frame.opcode == WebSyncWsCodec.OPCODE_CLOSE) break

                // Register client only after successful websocket handshake
                if (client == null && frame.opcode == WebSyncWsCodec.OPCODE_TEXT) {
                    val text = String(frame.payload, Charsets.UTF_8)
                    if (text.startsWith("{\"type\":\"hello\"}")) {
                        client = WsClient(session.sessionId, socket, output, writeLock)
                        activeClients[client] = true
                        refreshOnlineCounts()
                        syncBridge?.onClientConnected(client)
                    } else {
                        // Invalid initial message, drop connection
                        break
                    }
                }

                if (client != null && frame.opcode == WebSyncWsCodec.OPCODE_TEXT) {
                    val text = String(frame.payload, Charsets.UTF_8)
                    syncBridge?.onClientMessage(client!!, text)
                }
            }
        } catch (_: Exception) {
        } finally {
            client?.let {
                if (activeClients.remove(it) == true) {
                    refreshOnlineCounts()
                }
                syncBridge?.onClientDisconnected(it)
                try { it.close() } catch (_: Exception) {}
            }
        }
    }

    private fun handleHttp(req: HttpRequest, remoteIp: String, output: OutputStream) {
        // Health
        if (req.method == "GET" && req.path == "/api/web-sync/health") {
            writeJson(output, 200, JSONObject().put("status", "ok").put("port", _boundPort.value))
            return
        }

        // Unauthenticated pairing endpoints
        if (req.path.startsWith("/api/web-sync/pair/")) {
            handlePairingHttp(req, remoteIp, output)
            return
        }

        // Static UI assets (served unauthenticated so pairing UI can load)
        if (!req.path.startsWith("/api/") && !req.path.startsWith("/proxy/")) {
            serveStaticAsset(req.path, output)
            return
        }

        // Authenticated routes
        val session = authenticateRequest(req)
        if (session == null) {
            writeJson(output, 401, JSONObject().put("error", "Authentication required"))
            return
        }
        sessionStore.touchSession(session.sessionId, remoteIp)

        // CSRF protection for mutating calls
        if (req.method in MUTATING_METHODS) {
            val csrf = req.headers["x-websync-csrf"]
            if (!sessionStore.verifyCsrf(session, csrf)) {
                writeJson(output, 403, JSONObject().put("error", "Invalid CSRF token"))
                return
            }
        }

        // Loopback proxy routes
        val proxyTarget = proxy.resolveTarget(req.path)
        if (proxyTarget != null) {
            proxy.proxyHttp(proxyTarget, req.method, req.rawPath, req.headers, req.bodyBytes, output)
            return
        }

        when {
            req.method == "GET" && req.path == "/api/web-sync/auth/me" -> {
                writeJson(
                    output,
                    200,
                    session.toPublicJson(session.sessionId in _onlineSessionIds.value)
                        .put("csrfToken", session.csrfToken)
                )
            }
            req.method == "POST" && req.path == "/api/web-sync/auth/logout" -> {
                sessionStore.revokeSession(session.sessionId)
                writeJson(
                    output,
                    200,
                    JSONObject().put("ok", true),
                    extraHeaders = listOf("Set-Cookie: ${WebSyncSessionStore.COOKIE_NAME}=; HttpOnly; SameSite=Strict; Path=/; Max-Age=0")
                )
            }
            req.method == "GET" && req.path == "/api/web-sync/sessions" -> {
                val online = _onlineSessionIds.value
                val arr = JSONArray().apply {
                    sessionStore.sessions.value.forEach { put(it.toPublicJson(it.sessionId in online)) }
                }
                writeJson(output, 200, JSONObject().put("sessions", arr))
            }
            req.method == "DELETE" && req.path.startsWith("/api/web-sync/sessions/") -> {
                val targetId = req.path.removePrefix("/api/web-sync/sessions/").trim('/')
                val ok = sessionStore.revokeSession(targetId)
                writeJson(output, if (ok) 200 else 404, JSONObject().put("ok", ok))
            }
            req.method == "GET" && req.path == "/api/web-sync/snapshot" -> {
                val snap = runBlocking { syncBridge?.buildSnapshotJson() } ?: JSONObject().put("error", "State coordinator not ready")
                writeJson(output, 200, snap)
            }
            req.method == "POST" && req.path == "/api/web-sync/cmd" -> {
                val body = runCatching { JSONObject(req.bodyText) }.getOrNull()
                val action = body?.optString("action").orEmpty()
                val payload = body?.optJSONObject("payload") ?: JSONObject()
                if (action.isBlank()) {
                    writeJson(output, 400, JSONObject().put("error", "Missing action"))
                    return
                }
                val res = runBlocking { syncBridge?.handleCommand(action, payload) }
                    ?: CommandResult(false, "State coordinator not ready")
                val outJson = JSONObject().put("ok", res.ok)
                if (res.error != null) outJson.put("error", res.error)
                if (res.data != null) outJson.put("data", res.data)
                writeJson(output, if (res.ok) 200 else 400, outJson)
            }
            else -> {
                writeJson(output, 404, JSONObject().put("error", "Not found"))
            }
        }
    }

    private fun handlePairingHttp(req: HttpRequest, remoteIp: String, output: OutputStream) {
        when {
            req.method == "POST" && req.path == "/api/web-sync/pair/init" -> {
                val body = runCatching { JSONObject(req.bodyText) }.getOrNull() ?: JSONObject()
                val ua = req.headers["user-agent"].orEmpty()
                val session = pairingManager.initPairing(
                    deviceName = body.optString("deviceName", "Desktop Browser"),
                    browser = body.optString("browser", guessBrowser(ua)),
                    os = body.optString("os", guessOs(ua)),
                    ip = remoteIp
                )
                writeJson(
                    output,
                    200,
                    JSONObject()
                        .put("pairSessionId", session.pairSessionId)
                        .put("challenge", session.challenge)
                        .put("expiresInSec", (WebSyncPairingManager.TTL_MS / 1000).toInt())
                )
            }
            req.method == "GET" && req.path == "/api/web-sync/pair/status" -> {
                val id = req.query["id"].orEmpty()
                val s = pairingManager.getStatus(id)
                if (s == null) {
                    writeJson(output, 404, JSONObject().put("status", "expired"))
                    return
                }
                val resp = JSONObject()
                    .put("pairSessionId", s.pairSessionId)
                    .put("status", s.status.name.lowercase())
                if (s.status == WebSyncPairingManager.Status.APPROVED && s.claimToken != null) {
                    resp.put("claimToken", s.claimToken)
                }
                writeJson(output, 200, resp)
            }
            req.method == "POST" && req.path == "/api/web-sync/pair/claim" -> {
                val body = runCatching { JSONObject(req.bodyText) }.getOrNull() ?: JSONObject()
                val id = body.optString("pairSessionId")
                val claimToken = body.optString("claimToken")
                val issued = pairingManager.claimApprovedSession(id, claimToken)
                if (issued == null) {
                    writeJson(output, 403, JSONObject().put("error", "Pairing claim invalid or expired"))
                    return
                }
                writeJson(
                    output,
                    200,
                    JSONObject()
                        .put("sessionId", issued.browser.sessionId)
                        .put("csrfToken", issued.browser.csrfToken)
                        .put("deviceName", issued.browser.deviceName),
                    extraHeaders = listOf(sessionCookieHeader(issued.rawSessionToken))
                )
            }
            req.method == "POST" && req.path == "/api/web-sync/pair/verify-code" -> {
                val body = runCatching { JSONObject(req.bodyText) }.getOrNull() ?: JSONObject()
                val id = body.optString("pairSessionId")
                val code = body.optString("code")
                when (val outcome = pairingManager.verifyCode(id, code)) {
                    is WebSyncPairingManager.VerifyCodeOutcome.Success -> {
                        val issued = outcome.issued
                        writeJson(
                            output,
                            200,
                            JSONObject()
                                .put("sessionId", issued.browser.sessionId)
                                .put("csrfToken", issued.browser.csrfToken)
                                .put("deviceName", issued.browser.deviceName),
                            extraHeaders = listOf(sessionCookieHeader(issued.rawSessionToken))
                        )
                    }
                    is WebSyncPairingManager.VerifyCodeOutcome.WrongCode -> {
                        writeJson(
                            output,
                            403,
                            JSONObject()
                                .put("error", "Wrong pairing code")
                                .put("remainingAttempts", outcome.remainingAttempts)
                        )
                    }
                    WebSyncPairingManager.VerifyCodeOutcome.Locked -> {
                        writeJson(output, 423, JSONObject().put("error", "Too many attempts; start a new pairing"))
                    }
                    WebSyncPairingManager.VerifyCodeOutcome.Expired,
                    WebSyncPairingManager.VerifyCodeOutcome.NotFound -> {
                        writeJson(output, 410, JSONObject().put("error", "Pairing session expired"))
                    }
                }
            }
            else -> writeJson(output, 404, JSONObject().put("error", "Not found"))
        }
    }

    private fun serveStaticAsset(reqPath: String, output: OutputStream) {
        val clean = reqPath.trimStart('/').ifEmpty { "index.html" }
        if (clean.contains("..")) {
            writeText(output, 403, "Forbidden", "text/plain")
            return
        }
        val assetPath = "web-sync/$clean"
        val bytes = readAssetOrNull(assetPath)
            ?: if (!clean.contains('.')) readAssetOrNull("web-sync/index.html") else null
        if (bytes != null) {
            val mime = guessMimeType(if (clean.contains('.')) clean else "index.html")
            writeBytes(output, 200, bytes, mime)
            return
        }
        if (clean == "index.html" || !clean.contains('.')) {
            val placeholder = """
                <!doctype html>
                <html><head><meta charset="utf-8"><title>AntiGem Web Sync</title></head>
                <body style="font-family:system-ui;background:#0e1116;color:#e6edf3;display:grid;place-items:center;height:100vh;margin:0">
                  <div style="text-align:center;max-width:440px;padding:24px">
                    <h2>AntiGem Web Sync Gateway Ready</h2>
                    <p style="opacity:.75">Backend gateway is active on port ${_boundPort.value}. Desktop web UI bundle (assets/web-sync/) is mounted.</p>
                  </div>
                </body></html>
            """.trimIndent()
            writeText(output, 200, placeholder, "text/html; charset=utf-8")
            return
        }
        writeText(output, 404, "Not found", "text/plain")
    }

    private fun readAssetOrNull(path: String): ByteArray? = runCatching {
        appContext.assets.open(path).use { it.readBytes() }
    }.getOrNull()

    private fun authenticateRequest(req: HttpRequest): WebSyncSessionStore.LinkedBrowser? {
        val cookieHeader = req.headers["cookie"] ?: return null
        val token = cookieHeader.split(';')
            .map { it.trim() }
            .firstOrNull { it.startsWith("${WebSyncSessionStore.COOKIE_NAME}=") }
            ?.substringAfter('=')
            ?.trim()
        return sessionStore.authenticateCookie(token)
    }

    private fun isSameOriginWebSocket(req: HttpRequest): Boolean {
        val origin = req.headers["origin"] ?: return true
        val host = req.headers["host"] ?: return false
        val originHost = runCatching { URI(origin).let { if (it.port > 0) "${it.host}:${it.port}" else it.host } }.getOrNull()
            ?: return false
        return originHost.equals(host, ignoreCase = true)
    }

    private fun isWebSocketUpgrade(req: HttpRequest): Boolean =
        req.headers["upgrade"]?.equals("websocket", ignoreCase = true) == true

    private fun completeWsHandshake(output: OutputStream, writeLock: Any, wsKey: String) {
        val accept = WebSyncWsCodec.acceptKey(wsKey)
        val resp = "HTTP/1.1 101 Switching Protocols\r\n" +
            "Upgrade: websocket\r\n" +
            "Connection: Upgrade\r\n" +
            "Sec-WebSocket-Accept: $accept\r\n\r\n"
        synchronized(writeLock) {
            output.write(resp.toByteArray(Charsets.US_ASCII))
            output.flush()
        }
    }

    private fun refreshOnlineCounts() {
        val ids = activeClients.keys.map { it.sessionId }.toSet()
        _onlineSessionIds.value = ids
        _activeClientCount.value = activeClients.size
    }

    private fun sessionCookieHeader(rawToken: String): String =
        "Set-Cookie: ${WebSyncSessionStore.COOKIE_NAME}=$rawToken; HttpOnly; SameSite=Strict; Path=/"

    private fun readHttpRequest(input: InputStream): HttpRequest? {
        val head = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) return null
            head.write(b)
            if (head.size() > MAX_HEADER_BYTES) throw java.io.IOException("Headers too large")
            val arr = head.toByteArray()
            val n = arr.size
            val crlf = n >= 4 && arr[n - 4] == '\r'.code.toByte() && arr[n - 3] == '\n'.code.toByte() &&
                arr[n - 2] == '\r'.code.toByte() && arr[n - 1] == '\n'.code.toByte()
            val lf = n >= 2 && arr[n - 2] == '\n'.code.toByte() && arr[n - 1] == '\n'.code.toByte()
            if (crlf || lf) break
        }
        val lines = String(head.toByteArray(), Charsets.UTF_8).split('\n').map { it.trimEnd('\r') }
        val parts = lines.firstOrNull()?.split(' ')?.takeIf { it.size >= 2 } ?: return null
        val method = parts[0].uppercase()
        val rawPath = parts[1]
        val pathOnly = rawPath.substringBefore('?')
        val query = parseQuery(rawPath.substringAfter('?', ""))
        val headers = mutableMapOf<String, String>()
        for (line in lines.drop(1)) {
            val idx = line.indexOf(':')
            if (idx > 0) headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
        }
        val length = headers["content-length"]?.toLongOrNull() ?: 0L
        if (length < 0 || length > MAX_BODY_BYTES) throw java.io.IOException("Body too large")
        val bodyBytes = if (length > 0) readExactly(input, length.toInt()) else ByteArray(0)
        return HttpRequest(method, rawPath, pathOnly, query, headers, bodyBytes)
    }

    private fun readExactly(input: InputStream, len: Int): ByteArray {
        val buf = ByteArray(len)
        var off = 0
        while (off < len) {
            val r = input.read(buf, off, len - off)
            if (r == -1) throw EOFException("Unexpected EOF")
            off += r
        }
        return buf
    }

    private fun parseQuery(qs: String): Map<String, String> {
        if (qs.isBlank()) return emptyMap()
        val out = mutableMapOf<String, String>()
        qs.split('&').forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                out[k] = v
            }
        }
        return out
    }

    private fun writeJson(
        out: OutputStream,
        status: Int,
        json: JSONObject,
        extraHeaders: List<String> = emptyList()
    ) {
        writeBytes(out, status, json.toString().toByteArray(Charsets.UTF_8), "application/json; charset=utf-8", extraHeaders)
    }

    private fun writeText(out: OutputStream, status: Int, text: String, contentType: String) {
        writeBytes(out, status, text.toByteArray(Charsets.UTF_8), contentType)
    }

    private fun writeBytes(
        out: OutputStream,
        status: Int,
        bytes: ByteArray,
        contentType: String,
        extraHeaders: List<String> = emptyList()
    ) {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 ").append(status).append(" OK\r\n")
        sb.append("Content-Type: ").append(contentType).append("\r\n")
        sb.append("Content-Length: ").append(bytes.size).append("\r\n")
        sb.append("Cache-Control: no-store\r\n")
        extraHeaders.forEach { sb.append(it).append("\r\n") }
        sb.append("Connection: close\r\n\r\n")
        out.write(sb.toString().toByteArray(Charsets.US_ASCII))
        out.write(bytes)
        out.flush()
    }

    private fun guessMimeType(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase()) {
        "html" -> "text/html; charset=utf-8"
        "js", "mjs" -> "application/javascript; charset=utf-8"
        "css" -> "text/css; charset=utf-8"
        "json" -> "application/json; charset=utf-8"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "woff2" -> "font/woff2"
        else -> "application/octet-stream"
    }

    private fun guessBrowser(ua: String): String = when {
        ua.contains("Edg/", ignoreCase = true) -> "Edge"
        ua.contains("Firefox/", ignoreCase = true) -> "Firefox"
        ua.contains("Chrome/", ignoreCase = true) -> "Chrome"
        ua.contains("Safari/", ignoreCase = true) -> "Safari"
        else -> "Browser"
    }

    private fun guessOs(ua: String): String = when {
        ua.contains("Windows", ignoreCase = true) -> "Windows"
        ua.contains("Mac OS", ignoreCase = true) -> "macOS"
        ua.contains("Linux", ignoreCase = true) -> "Linux"
        else -> "Desktop"
    }

    private val MUTATING_METHODS = setOf("POST", "PUT", "PATCH", "DELETE")
}
