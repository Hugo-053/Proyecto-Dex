package dev.androiddex.core.system

/**
 * Métricas de una sesión de streaming.
 *
 * [bitrate] es la tasa que el encoder tiene configurada en este momento;
 * [measuredBitrate] es la tasa real de bytes enviados durante la última
 * ventana de muestreo. [uptimeSeconds] cuenta desde que arrancó el servidor.
 */
data class StreamStats(
    val connected: Boolean,
    val connections: Long,
    val frames: Long,
    val bytes: Long,
    val bitrate: Int,
    val measuredBitrate: Int,
    val fps: Int,
    val uptimeSeconds: Long,
)

/**
 * Parser del formato `clave=valor` que devuelve `STREAM_STATS` por stdin.
 *
 * El protocolo del helper es texto plano de una línea; este parser vive fuera
 * del cliente Shizuku para poder probarlo en la JVM sin Android.
 */
object StreamStatsParser {

    fun parse(line: String): StreamStats? {
        val values = line.trim()
            .split(Regex("\\s+"))
            .mapNotNull { token ->
                val separator = token.indexOf('=')
                if (separator <= 0 || separator == token.lastIndex) {
                    null
                } else {
                    token.substring(0, separator) to token.substring(separator + 1)
                }
            }
            .toMap()
        if (values.isEmpty()) return null

        val connected = when (values["connected"]) {
            "1", "true" -> true
            "0", "false" -> false
            else -> return null
        }
        return StreamStats(
            connected = connected,
            connections = values["connections"]?.toLongOrNull() ?: return null,
            frames = values["frames"]?.toLongOrNull() ?: return null,
            bytes = values["bytes"]?.toLongOrNull() ?: return null,
            bitrate = values["bitrate"]?.toIntOrNull() ?: return null,
            measuredBitrate = values["measured"]?.toIntOrNull() ?: return null,
            fps = values["fps"]?.toIntOrNull() ?: return null,
            uptimeSeconds = values["uptime"]?.toLongOrNull() ?: return null,
        )
    }
}
