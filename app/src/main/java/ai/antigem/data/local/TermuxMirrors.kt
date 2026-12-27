package ai.antigem.data.local

import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.x11.X11DesktopManager
import ai.antigem.i18n.L
import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File
import java.io.IOException

internal data class TermuxMirror(val id: String, val host: String, val region: String, val url: String) {
    val secure get() = url.startsWith("https://")
}

internal data class MirrorCatalog(val selected: String, val current: String, val mirrors: List<TermuxMirror>) {
    val regions = mirrors.map { it.region }.filter { it.isNotEmpty() }.distinct()
    fun contains(id: String) = id == "all" || id in regions || mirrors.any { it.id == id }

    // A mirror may be listed in multiple regions. Keep its actual file ID when a region is selected.
    fun filtered(region: String, query: String, choice: String): List<TermuxMirror> {
        val term = query.trim()
        return mirrors.asSequence()
            .filter { region == "all" || it.region == region }
            .filter { it.host.contains(term, true) || it.id.contains(term, true) }
            .sortedBy { when {
                it.id == choice -> 0
                it.id == "default" -> 1
                it.host == current -> 2
                else -> 3
            } }
            .distinctBy { it.url }
            .toList()
    }
}

internal data class MirrorResult(val id: String, val ms: Long, val bytesPerSecond: Long, val sample: Int, val samples: Int)

/** Only the phone's Termux prefix. Never dispatch through the active IDE server, SSH or chroot. */
internal object TermuxMirrors {
    data class Change(val running: Boolean = false, val error: String? = null, val current: String? = null)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _change = MutableStateFlow(Change())
    val change = _change.asStateFlow()
    val applying get() = _change.value.running

    fun failure(code: Int?): String = when (code) {
        3 -> L.mirrors.invalid
        4 -> L.settings.terminal.updateBusy
        5 -> L.mirrors.restored
        6 -> L.mirrors.restoreFailed
        else -> L.mirrors.unavailable
    }

    private suspend fun command(
        app: Context,
        args: List<String>,
        receive: suspend (JSONObject) -> Unit = {}
    ): Unit = withContext(Dispatchers.IO) {
        val bridge = LocalServerManager.bundledBridge(app, currentCoroutineContext().job)
        val paths = LocalEnvironmentManager.termuxShellPaths(app)
        val builder = ProcessBuilder(listOf(bridge.path, "termux-mirrors") + args)
            .directory(File(paths.getValue("HOME"))).redirectErrorStream(true)
        builder.environment().apply {
            putAll(paths)
            put("TERMUX_MAIN_PACKAGE_NAME", app.packageName)
            put("LANG", "en_US.UTF-8")
            remove("LD_PRELOAD")
        }
        ensureActive()
        val process = builder.start()
        // A blocked read cannot observe cancellation until the probe process closes its pipe.
        val cleanup = launch(start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { process.destroy() }
        }
        try {
            process.outputStream.close()
            process.inputStream.bufferedReader().use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    ensureActive()
                    if (line.startsWith("{")) receive(JSONObject(line))
                }
            }
            val code = process.waitFor()
            ensureActive()
            if (code != 0) throw MirrorFailure(failure(code))
        } finally {
            cleanup.cancel()
        }
    }

    private class MirrorFailure(message: String) : IOException(message)

    suspend fun catalog(app: Context): MirrorCatalog {
        var result: MirrorCatalog? = null
        command(app, listOf("list")) { obj ->
            val entries = obj.getJSONArray("mirrors")
            val items = List(entries.length()) { index ->
                val row = entries.getJSONObject(index)
                TermuxMirror(row.getString("id"), row.getString("host"), row.getString("region"), row.getString("main"))
            }
            result = MirrorCatalog(obj.getString("selected"), obj.getString("current"), items)
        }
        return result ?: throw MirrorFailure(failure(null))
    }

    suspend fun test(app: Context, candidates: List<TermuxMirror>, report: (MirrorResult) -> Unit) {
        command(app, listOf("test") + candidates.filter { it.secure }.map { it.id }) { obj ->
            val result = MirrorResult(obj.getString("id"), obj.getLong("ms"), obj.optLong("bps"),
                obj.optInt("sample"), obj.optInt("count"))
            withContext(Dispatchers.Main.immediate) { report(result) }
        }
    }

    /** The Settings change survives rotation. Cancelling a speed check never cancels a package refresh. */
    fun apply(context: Context, prefs: AuthPreferences, id: String) {
        val previous = _change.value
        if (previous.running || !_change.compareAndSet(previous, Change(running = true))) return
        val app = context.applicationContext
        scope.launch {
            try {
                LocalEnvironmentManager.awaitDefaultPackages()
                check(TermuxSystemUpdate.available(app, prefs)) { L.settings.terminal.updateUnavailable }
                check(!TermuxSystemUpdate.state.value.running && !TermuxApiInstall.state.value.running &&
                    X11DesktopManager.state.value.task == null) { L.settings.terminal.updateBusy }
                var host = ""
                command(app, listOf("apply", id)) { host = it.getString("current") }
                check(host.isNotBlank()) { L.mirrors.invalid }
                _change.value = Change(current = host)
            } catch (e: Exception) {
                _change.value = Change(error = when (e) {
                    is MirrorFailure, is IllegalStateException -> e.message ?: L.mirrors.unavailable
                    else -> L.mirrors.unavailable
                })
            }
        }
    }
}
