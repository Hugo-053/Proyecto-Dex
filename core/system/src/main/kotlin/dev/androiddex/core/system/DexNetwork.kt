package dev.androiddex.core.system

import java.net.Inet4Address
import java.net.NetworkInterface

/** Utilidades de red locales; no abre sockets ni envía datos. */
object DexNetwork {

    fun localIpv4Addresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .asSequence()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { network -> network.inetAddresses.toList().asSequence() }
            .filterIsInstance<Inet4Address>()
            .filter { !it.isLoopbackAddress && !it.isLinkLocalAddress }
            .map { it.hostAddress }
            .distinct()
            .sorted()
            .toList()
    }.getOrDefault(emptyList())
}
