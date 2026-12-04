package dev.aigw.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkAddress
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * 取当前网络的局域网 IPv4 地址，用于「局域网」那条接入地址。
 *
 * 不能只看 [ConnectivityManager.getActiveNetwork]：在随身 WiFi / 热点这类设备上，
 * 上网出口是蜂窝（rmnet_*），活动网络指向它，取到的是运营商 CGNAT 地址
 * （10.x，每次拨号都会换），而真正的局域网口（AP）本身不在 ConnectivityManager
 * 的网络列表里，反而永远取不到。所以这里先枚举网卡、跳过蜂窝接口，只有一枚地址
 * 都取不到时才回退到活动网络（例如设备仅有蜂窝）。
 */
object LanAddresses {

    /** 蜂窝 / 隧道 / 虚拟接口前缀：这些都不是局域网访问入口。 */
    private val EXCLUDED_PREFIXES = listOf("rmnet", "ccmni", "pdp", "ppp", "tun", "clat", "dummy")

    fun current(context: Context): List<String> {
        val fromInterfaces = interfaceAddresses()
        if (fromInterfaces.isNotEmpty()) return fromInterfaces
        return activeNetworkAddresses(context)
    }

    /** 枚举所有网卡，收集局域网侧 IPv4 地址，私有网段排在前面。 */
    private fun interfaceAddresses(): List<String> {
        val addresses = LinkedHashSet<String>()
        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull()
            ?: return emptyList()
        for (nif in interfaces) {
            val name = runCatching { nif.name }.getOrNull().orEmpty()
            if (name.isEmpty() || EXCLUDED_PREFIXES.any { name.startsWith(it) }) continue
            if (!runCatching { nif.isUp }.getOrDefault(false)) continue
            val inetAddresses = runCatching { nif.inetAddresses }.getOrNull() ?: continue
            for (address in inetAddresses) {
                if (address !is Inet4Address) continue
                if (address.isLoopbackAddress || address.isLinkLocalAddress) continue
                val host = address.hostAddress?.takeIf { it.isNotEmpty() } ?: continue
                addresses.add(host)
            }
        }
        // 多网卡设备（同时有 USB 共享、以太网）时，让内网地址排在前面
        return addresses.sortedByDescending { isPrivateV4(it) }
    }

    /** 回退：系统认定的活动网络地址（设备只有蜂窝时）。 */
    private fun activeNetworkAddresses(context: Context): List<String> {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return emptyList()
        val network = manager.activeNetwork ?: return emptyList()
        val properties = manager.getLinkProperties(network) ?: return emptyList()
        return properties.linkAddresses
            .map(LinkAddress::getAddress)
            .filterIsInstance<Inet4Address>()
            .filterNot { it.isLoopbackAddress }
            .mapNotNull { it.hostAddress }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    private fun isPrivateV4(host: String): Boolean {
        val parts = host.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size != 4) return false
        return when {
            parts[0] == 10 -> true
            parts[0] == 192 && parts[1] == 168 -> true
            parts[0] == 172 && parts[1] in 16..31 -> true
            else -> false
        }
    }
}
