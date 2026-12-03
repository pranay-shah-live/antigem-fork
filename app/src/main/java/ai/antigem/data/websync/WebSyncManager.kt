package ai.antigem.data.websync

import android.app.Application
import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import ai.antigem.data.websync.server.WebSyncServer
import ai.antigem.data.websync.sync.WebSyncStateCoordinator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide lifecycle controller for Web Sync, invoked by [ai.antigem.data.service.AntiGemService]
 * and the upcoming Web Sync settings UI (Phase 3).
 */
object WebSyncManager {

    private const val PREFS = "antigem_web_sync_prefs"
    private const val KEY_ENABLED = "web_sync_enabled"
    private const val KEY_PORT = "web_sync_port"

    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    @Volatile
    private var coordinator: WebSyncStateCoordinator? = null

    @Volatile
    private var nsdManager: NsdManager? = null

    @Volatile
    private var nsdListener: NsdManager.RegistrationListener? = null

    fun isEnabled(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val v = prefs.getBoolean(KEY_ENABLED, false)
        _enabled.value = v
        return v
    }

    fun getPort(context: Context): Int {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_PORT, WebSyncServer.DEFAULT_PORT).coerceIn(1024, 65535)
    }

    fun setPort(context: Context, port: Int) {
        val clamped = port.coerceIn(1024, 65535)
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_PORT, clamped).apply()
    }

    fun setEnabled(context: Context, enable: Boolean) {
        val app = context.applicationContext
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, enable).apply()
        _enabled.value = enable
        if (enable) start(app) else stop()
    }

    fun startIfEnabled(context: Context) {
        if (isEnabled(context)) {
            start(context)
        }
    }

    @Synchronized
    fun start(context: Context) {
        val app = context.applicationContext as? Application ?: return
        val server = WebSyncServer.getInstance(app)
        if (coordinator == null) {
            coordinator = WebSyncStateCoordinator(app, server)
        }
        coordinator?.start()
        val port = getPort(app)
        server.start(port)
        registerMdns(app, port)
    }

    @Synchronized
    fun stop() {
        unregisterMdns()
        coordinator?.stop()
        WebSyncServer.peekInstance()?.stop()
    }

    private fun registerMdns(context: Context, port: Int) {
        unregisterMdns()
        runCatching {
            val nsd = context.getSystemService(NsdManager::class.java) ?: return
            val info = NsdServiceInfo().apply {
                serviceName = "antigem"
                serviceType = "_http._tcp."
                setPort(port)
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) = Unit
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            }
            nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
            nsdManager = nsd
            nsdListener = listener
        }
    }

    private fun unregisterMdns() {
        val listener = nsdListener ?: return
        val nsd = nsdManager
        nsdListener = null
        nsdManager = null
        runCatching { nsd?.unregisterService(listener) }
    }
}
