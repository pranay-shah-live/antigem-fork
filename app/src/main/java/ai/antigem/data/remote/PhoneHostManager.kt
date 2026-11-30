package ai.antigem.data.remote

import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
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

    /** Reads the active bridge address, ports and token for the encrypted phone-agent pairing handshake. */
    fun getHostInfo(context: Context): HostInfo {
        val ips = getLocalIpAddresses()
        val authPrefs = ai.antigem.data.preferences.AuthPreferences(context)
        val token = authPrefs.getSecurityTokenSync()
        fun port(url: String, fallback: Int): Int = runCatching {
            java.net.URI(url).port.takeIf { it in 1..65535 } ?: fallback
        }.getOrDefault(fallback)
        val bridgePort = port(ai.antigem.data.preferences.AuthPreferences.currentBridgeHttpUrl, ai.antigem.BuildConfig.BRIDGE_PORT)
        val hubPort = port(ai.antigem.data.preferences.AuthPreferences.currentHubUrl, ai.antigem.BuildConfig.HUB_PORT)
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
