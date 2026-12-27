package ai.antigem.data.agent.agy

import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.remote.AgyBridgeService
import ai.antigem.i18n.L
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder

/** `GET /api/agy/web`: a one-time login link to agy's own web UI (through the bridge's proxy), opening a chat. */
class AgyWebLink(
    val success: Boolean,
    val webEnabled: Boolean,
    /** false: the hub is not running (the link would show an error page) */
    val hubOnline: Boolean,
    val url: String
) {
    companion object {
        private val login = Regex("""http://127\.0\.0\.1:([1-9][0-9]{0,4})/__antigem/login\?t=[A-Za-z0-9_-]{43}""")

        internal fun valid(url: String, port: Int, ttl: Int): Boolean =
            port in 1024..65535 && ttl in 1..120 && login.matchEntire(url)?.groupValues?.get(1)?.toIntOrNull() == port
    }
}

/**
 * Browser access to Antigravity's web UI. agy is patched to accept only the app's secret header, which its web page
 * cannot send, so the bridge serves the page through a proxy that adds it, open only to a browser that used a
 * one-time link from here (agy_ide_bridge/pkg/hub/webproxy.go).
 */
object AgyWebAccess {
    private val jsonType = "application/json".toMediaType()

    private val _enabled = MutableStateFlow<Boolean?>(null)
    /** The bridge's setting (null until read). */
    val enabled: StateFlow<Boolean?> = _enabled.asStateFlow()

    private fun base() = AuthPreferences.currentBridgeHttpUrl.trimEnd('/')

    private suspend fun execute(request: Request): JSONObject = withContext(Dispatchers.IO) {
        AgyBridgeService.instance.client.newCall(request).execute().use { r ->
            val text = r.body?.string().orEmpty()
            val isJson = text.trimStart().startsWith("{")
            when {
                r.code == 404 && !isJson -> error(L.agent.agyWebAccess.thisServerIsOlderThanThe)
                !isJson -> error(L.agent.agyWebAccess.theServerAnsweredHttpCode(r.code.toString()))
                else -> JSONObject(text)
            }
        }
    }

    /** A login link opening chat [cascadeId] (null: the web UI's home). "Off" and "hub not running" are answers, not failures. */
    suspend fun link(cascadeId: String?, bridge: String = base()): Result<AgyWebLink> = runCatching {
        val q = cascadeId?.takeIf { it.isNotBlank() }?.let { "?cascade=" + URLEncoder.encode(it, "UTF-8") }.orEmpty()
        check(bridge == base()) { L.agyAccess.targetChanged }
        val o = execute(Request.Builder().url(bridge + "/api/agy/web" + q).header("Cache-Control", "no-store").get().build())
        check(bridge == base()) { L.agyAccess.targetChanged }
        val link = AgyWebLink(
            success = o.optBoolean("success"),
            webEnabled = o.optBoolean("web_enabled"),
            hubOnline = o.optBoolean("hub_online", true),
            url = o.optString("url")
        )
        if (link.success) check(AgyWebLink.valid(link.url, o.optInt("port"), o.optInt("expires_in"))) {
            L.agyAccess.browserRetry
        }
        _enabled.value = link.webEnabled
        link
    }

    /** Reads the setting. */
    suspend fun refresh(bridge: String = base()): Result<Boolean> = runCatching {
        check(bridge == base()) { L.agyAccess.targetChanged }
        val o = execute(Request.Builder().url(bridge + "/api/agy/web/settings").get().build())
        check(bridge == base()) { L.agyAccess.targetChanged }
        if (!o.optBoolean("success")) error(o.optString("error").ifBlank { "the server did not answer" })
        o.optBoolean("enabled").also { _enabled.value = it }
    }

    /** Turns browser access on or off (off signs every browser out). */
    suspend fun setEnabled(on: Boolean, bridge: String = base()): Result<Boolean> = runCatching {
        check(bridge == base()) { L.agyAccess.targetChanged }
        val body = JSONObject().put("enabled", on).toString().toRequestBody(jsonType)
        val o = execute(Request.Builder().url(bridge + "/api/agy/web/settings").post(body).build())
        check(bridge == base()) { L.agyAccess.targetChanged }
        _enabled.value = o.optBoolean("enabled")
        if (!o.optBoolean("success")) error(o.optString("error").ifBlank { "the server did not answer" })
        o.optBoolean("enabled")
    }
}
