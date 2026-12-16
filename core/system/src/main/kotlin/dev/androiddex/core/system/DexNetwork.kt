package dev.androiddex.core.system

import java.net.Inet4Address
import java.net.NetworkInterface

/** Utilidades de red locales; no abre sockets ni envía datos. */
object DexNetwork {

    /**
     * IPv4 locales ordenadas por utilidad para el receptor web.
     *
     * Wi-Fi, Ethernet y USB van primero; los datos móviles quedan al final.
     * No basta con ordenar por texto: con Wi-Fi y datos activos a la vez,
     * `10.x` (datos móviles) quedaba antes que `192.168.x` (Wi-Fi) y el PC
     * intentaba abrir una dirección que no puede alcanzar.
     */
    fun localIpv4Addresses(): List<String> = runCatching {
        val candidates = mutableListOf<Pair<String, String>>()
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .asSequence()
            .filter { it.isUp && !it.isLoopback }
            .forEach { network ->
                network.inetAddresses.toList()
                    .asSequence()
                    .filterIsInstance<Inet4Address>()
                    .filter { !it.isLoopbackAddress && !it.isLinkLocalAddress }
                    .mapNotNull { it.hostAddress }
                    .forEach { address ->
                        candidates += network.name.orEmpty() to address
                    }
            }
        orderAddresses(candidates)
    }.getOrDefault(emptyList())

    /**
     * Ordena direcciones por utilidad de emparejamiento (menor gana) y
     * elimina duplicados conservando la mejor interfaz para cada dirección.
     */
    internal fun orderAddresses(candidates: List<Pair<String, String>>): List<String> =
        candidates
            .sortedWith(
                compareBy(
                    { interfaceRank(it.first) },
                    { it.first },
                    { it.second },
                ),
            )
            .distinctBy { it.second }
            .map { it.second }

    /**
     * Prioridad de una interfaz para la URL de emparejamiento: una red
     * local (Wi-Fi, Ethernet, USB) es alcanzable desde el PC; los datos
     * móviles, casi nunca.
     */
    internal fun interfaceRank(name: String?): Int {
        val normalized = name?.trim()?.lowercase().orEmpty()
        return when {
            normalized.startsWith("wlan") -> 0
            normalized.startsWith("eth") -> 1
            normalized.startsWith("rndis") ||
                normalized.startsWith("usb") ||
                normalized.startsWith("ncm") -> 2
            normalized.startsWith("swlan") ||
                normalized.startsWith("softap") ||
                normalized.startsWith("ap") -> 3
            normalized.startsWith("tun") ||
                normalized.startsWith("ppp") ||
                normalized.startsWith("wg") ||
                normalized.startsWith("ipsec") -> 4
            normalized.startsWith("ccmni") ||
                normalized.startsWith("rmnet") ||
                normalized.startsWith("pdp") -> 9
            else -> 5
        }
    }
}
