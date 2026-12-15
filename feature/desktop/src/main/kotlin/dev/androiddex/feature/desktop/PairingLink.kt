package dev.androiddex.feature.desktop

/**
 * Construye la URL de emparejamiento que se muestra y se codifica en el QR.
 *
 * El PIN viaja en el fragmento (`#pin`): no se envía al servidor en la
 * petición inicial de la página y el receptor lo borra de la barra de
 * direcciones tras guardarlo en `sessionStorage`.
 */
internal object PairingLink {

    fun build(scheme: String, host: String, port: Int, pin: String): String {
        require(host.isNotBlank()) { "host vacío" }
        require(port in 1..65535) { "puerto inválido" }
        require(pin.isNotBlank()) { "pin vacío" }
        val normalizedScheme = when (scheme.lowercase()) {
            "http" -> "http"
            else -> "https"
        }
        return "$normalizedScheme://$host:$port/#${pin.trim()}"
    }
}
