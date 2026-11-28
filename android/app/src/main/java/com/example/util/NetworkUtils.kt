package com.example.util

import android.content.Context
import android.os.Build
import android.provider.Settings
import com.example.model.HubTarget
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.Locale

object NetworkUtils {

    fun getFriendlyDeviceName(context: Context): String {
        val globalName = runCatching {
            Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
        }.getOrNull()?.trim()
        if (!globalName.isNullOrEmpty()) return globalName

        val btName = runCatching {
            Settings.Secure.getString(context.contentResolver, "bluetooth_name")
        }.getOrNull()?.trim()
        if (!btName.isNullOrEmpty()) return btName

        val model = Build.MODEL?.trim().orEmpty()
        return if (model.isNotEmpty()) model else "Android"
    }

    private val EXCLUDED_PREFIXES = listOf(
        "lo", "tun", "tap", "ppp", "vpn", "rmnet", "ccmni", "pdp", "dummy", "ipsec", "wg"
    )

    private val PREFERRED_PREFIXES = listOf(
        "wlan", "ap", "swlan", "softap", "p2p"
    )

    private val IPV4_REGEX = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")

    fun getLocalWifiOrHotspotIp(): String? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList() ?: return null
            var fallbackPrivateIp: String? = null

            for (ni in interfaces) {
                if (!ni.isUp || ni.isLoopback || ni.isVirtual) continue
                val name = ni.name.lowercase(Locale.US)
                if (EXCLUDED_PREFIXES.any { name.startsWith(it) }) continue

                val ipv4 = ni.inetAddresses.toList()
                    .filterIsInstance<Inet4Address>()
                    .firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress }
                    ?.hostAddress
                    ?: continue

                if (!isValidLanIpv4(ipv4)) continue

                if (PREFERRED_PREFIXES.any { name.startsWith(it) }) {
                    return ipv4
                }
                if (fallbackPrivateIp == null) {
                    fallbackPrivateIp = ipv4
                }
            }
            fallbackPrivateIp
        } catch (_: Exception) {
            null
        }
    }

    fun getBroadcastAddresses(): List<InetAddress> {
        val result = linkedSetOf<InetAddress>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            for (ni in interfaces) {
                if (!ni.isUp || ni.isLoopback || ni.isVirtual) continue
                val name = ni.name.lowercase(Locale.US)
                if (EXCLUDED_PREFIXES.any { name.startsWith(it) }) continue
                for (ifaceAddr in ni.interfaceAddresses) {
                    val broadcast = ifaceAddr.broadcast
                    if (broadcast is Inet4Address && !broadcast.isLoopbackAddress) {
                        result.add(broadcast)
                    }
                }
            }
        } catch (_: Exception) {
        }
        try {
            result.add(InetAddress.getByName("255.255.255.255"))
        } catch (_: Exception) {
        }
        return result.toList()
    }

    fun isValidLanIpv4(ip: String): Boolean {
        val trimmed = ip.trim()
        val match = IPV4_REGEX.matchEntire(trimmed) ?: return false
        val octets = (1..4).mapNotNull { match.groupValues[it].toIntOrNull() }
        if (octets.size != 4 || octets.any { it !in 0..255 }) return false
        if (octets[0] == 127 || octets[0] == 0) return false
        return true
    }

    fun parseManualHubAddress(input: String, defaultPort: Int = 8080): HubTarget? {
        val cleaned = input
            .trim()
            .removePrefix("http://")
            .removePrefix("ws://")
            .removePrefix("WENDYDROP_HUB:")
            .substringBefore('/')
            .trim()

        if (cleaned.isEmpty()) return null
        val parts = cleaned.split(':')
        val ip = parts[0].trim()
        if (!isValidLanIpv4(ip)) return null

        val port = if (parts.size >= 2) {
            parts[1].trim().toIntOrNull() ?: return null
        } else {
            defaultPort
        }
        if (port !in 1..65535) return null
        return HubTarget(ip = ip, port = port)
    }
}
