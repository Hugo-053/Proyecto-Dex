package dev.androiddex.feature.stream

/**
 * Contrato del motor de streaming.
 *
 * WebSocket/WebCodecs es el transporte LAN actual. WebRTC queda como evolución
 * futura si las métricas justifican audio, congestión o NAT; el contrato evita
 * acoplar la UI a una implementación concreta.
 */
interface StreamController {
    val isRunning: Boolean

    suspend fun start(): Result<Unit>

    suspend fun stop()
}

class StreamControllerStub : StreamController {
    override val isRunning: Boolean = false

    override suspend fun start(): Result<Unit> =
        Result.failure(UnsupportedOperationException("El controlador WebRTC futuro no está habilitado"))

    override suspend fun stop() = Unit
}
