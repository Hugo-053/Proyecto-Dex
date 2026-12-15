package dev.androiddex.feature.stream

/**
 * Contrato del motor de streaming.
 *
 * La implementación WebRTC se añadirá en el spike de Fase 0. De momento el
 * esqueleto solo fija la API para que el resto de módulos no dependan de
 * detalles del transporte.
 */
interface StreamController {
    val isRunning: Boolean

    suspend fun start(): Result<Unit>

    suspend fun stop()
}

class StreamControllerStub : StreamController {
    override val isRunning: Boolean = false

    override suspend fun start(): Result<Unit> =
        Result.failure(UnsupportedOperationException("Streaming WebRTC aún no implementado"))

    override suspend fun stop() = Unit
}
