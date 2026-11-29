package ai.antigem.data.remote

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Exposes the phone's running bridge to remote clients (such as the AntiGem VS Code extension).
 */
object PhoneHostManager {
    private const val TAG = "PhoneHostManager"

    data class HostInfo(
        val deviceId: String,
        val deviceName: String,
        val addresses: List<String>,
        val bridgePort: Int,
        val hubPort: Int,
        val token: String
    ) {
        fun toJson(): String {
            return JSONObject().apply {
                put("v", 1)
                put("id", deviceId)
                put("name", deviceName)
                put("addresses", JSONArray(addresses))
                put("bridgePort", bridgePort)
                put("hubPort", hubPort)
                put("token", token)
            }.toString()
        }
    }

    /** Finds active IPv4 network addresses (wlan, tailscale, etc) */
    fun getLocalIpAddresses(): List<String> {
        val ips = mutableListOf<String>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (iface.isLoopback || !iface.isUp) continue
                val addresses = iface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val addr = addresses.nextElement()
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        ips.add(addr.hostAddress ?: continue)
                    }
                }
            }
        } catch (e: Exception) {
            RemoteLogger.error(TAG, "Failed to get local IP addresses", e.message)
        }
        if (!ips.contains("127.0.0.1")) {
            ips.add("127.0.0.1")
        }
        return ips
    }

    /** Reads the local bridge CSRF token from internal storage or Termux home */
    fun readLocalToken(context: Context): String {
        val candidates = listOf(
            File(context.filesDir, ".antigem_bridge/csrf_token.txt"),
            File(context.filesDir, "usr/var/run/csrf_token.txt"),
            File("/data/data/com.termux/files/home/.antigem_bridge/csrf_token.txt"),
            File(context.getExternalFilesDir(null), ".antigem_bridge/csrf_token.txt")
        )

        for (file in candidates) {
            try {
                if (file.exists()) {
                    val t = file.readText().trim()
                    if (t.isNotBlank()) return t
                }
            } catch (_: Exception) {}
        }
        return ""
    }

    /** Generates the HostInfo payload for remote clients to attach */
    fun getHostInfo(context: Context, bridgePort: Int = 1244, hubPort: Int = 1245): HostInfo {
        val ips = getLocalIpAddresses()
        val token = readLocalToken(context)
        val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
        val deviceId = "antigem-phone-${Build.SERIAL.takeIf { it != "unknown" } ?: Build.MODEL.hashCode().toString()}"

        RemoteLogger.info(TAG, "Generated HostInfo", "port=$bridgePort, ips=$ips, hasToken=${token.isNotBlank()}")

        return HostInfo(
            deviceId = deviceId,
            deviceName = deviceName,
            addresses = ips,
            bridgePort = bridgePort,
            hubPort = hubPort,
            token = token
        )
    }
}
