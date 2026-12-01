package com.obsidian.tvbrowser.server

import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkUtils {

    fun findLocalIpv4Address(): String? {
        val candidates = ArrayList<Pair<Int, String>>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
                val name = nif.name.lowercase()
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        val priority = when {
                            name.startsWith("wlan") || name.startsWith("eth") || name.startsWith("en") -> 3
                            addr.isSiteLocalAddress -> 2
                            else -> 1
                        }
                        candidates.add(priority to ip)
                    }
                }
            }
        }
        return candidates.maxByOrNull { it.first }?.second
    }
}
