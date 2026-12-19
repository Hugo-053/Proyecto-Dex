package dev.androiddex.core.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class DexWebServerTest {

    @Test
    fun `libera el cliente que no responde a los pings`() {
        val port = ServerSocket(0).use { it.localPort }
        val closed = CountDownLatch(1)
        val server = DexWebServer(
            port = port,
            page = "<html></html>".toByteArray(),
            heartbeatTickMs = 20,
            pingIntervalMs = 60,
            clientReadTimeoutMs = 200,
        )
        assertTrue(
            server.start(object : DexWebServer.Listener {
                override fun onOpen(client: DexWebServer.WebSocketClient) = Unit
                override fun onMessage(client: DexWebServer.WebSocketClient, text: String) = Unit
                override fun onClose(client: DexWebServer.WebSocketClient) {
                    closed.countDown()
                }
            }),
        )
        try {
            // Cliente zombie: completa el upgrade y nunca lee ni responde pings.
            val zombie = openWebSocket(port, "123456")
            assertEquals(101, handshakeStatus(zombie))
            assertTrue(waitUntil { server.hasClient() })

            // Mientras el zombie ocupa el único slot, un segundo receptor recibe 409.
            assertEquals(409, probeStatus(port))

            // Al superar el timeout de lectura, el servidor cierra el zombie y libera el slot.
            assertTrue(closed.await(3, TimeUnit.SECONDS))
            assertTrue(waitUntil { !server.hasClient() })
            assertEquals(101, probeStatus(port))
        } finally {
            server.stop()
        }
    }

    @Test
    fun `rechaza un segundo receptor mientras el primero está vivo`() {
        val port = ServerSocket(0).use { it.localPort }
        val server = DexWebServer(
            port = port,
            page = "<html></html>".toByteArray(),
            heartbeatTickMs = 20,
            pingIntervalMs = 60,
            clientReadTimeoutMs = 5_000,
        )
        assertTrue(server.start(object : DexWebServer.Listener {
            override fun onOpen(client: DexWebServer.WebSocketClient) = Unit
            override fun onMessage(client: DexWebServer.WebSocketClient, text: String) = Unit
            override fun onClose(client: DexWebServer.WebSocketClient) = Unit
        }))
        try {
            val first = openWebSocket(port, "123456")
            assertEquals(101, handshakeStatus(first))
            assertTrue(waitUntil { server.hasClient() })
            assertEquals(409, probeStatus(port))
            first.close()
        } finally {
            server.stop()
        }
    }

    @Test
    fun `un receptor inactivo no bloquea el slot para siempre`() {
        // Heartbeat desactivado a propósito: simula la lectura TLS bloqueada
        // que no desbloquea al cerrar el socket desde otro hilo.
        val port = ServerSocket(0).use { it.localPort }
        val server = DexWebServer(
            port = port,
            page = "<html></html>".toByteArray(),
            heartbeatTickMs = 60_000,
            pingIntervalMs = 60_000,
            clientReadTimeoutMs = 150,
        )
        assertTrue(server.start(object : DexWebServer.Listener {
            override fun onOpen(client: DexWebServer.WebSocketClient) = Unit
            override fun onMessage(client: DexWebServer.WebSocketClient, text: String) = Unit
            override fun onClose(client: DexWebServer.WebSocketClient) = Unit
        }))
        try {
            val zombie = openWebSocket(port, "123456")
            assertEquals(101, handshakeStatus(zombie))
            assertTrue(waitUntil { server.hasClient() })
            Thread.sleep(300)
            // El slot sigue ocupado por el cliente zombi, pero el nuevo
            // receptor autenticado lo sustituye en vez de recibir 409.
            assertEquals(101, probeStatus(port))
            zombie.close()
        } finally {
            server.stop()
        }
    }

    private fun openWebSocket(port: Int, pin: String): Socket {        val socket = Socket("127.0.0.1", port)
        socket.soTimeout = 2_000
        val request = buildString {
            append("GET /ws?pin=$pin HTTP/1.1\r\n")
            append("Host: 127.0.0.1:$port\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n")
            append("Sec-WebSocket-Version: 13\r\n")
            append("\r\n")
        }
        socket.getOutputStream().write(request.toByteArray(StandardCharsets.US_ASCII))
        socket.getOutputStream().flush()
        return socket
    }

    private fun handshakeStatus(socket: Socket): Int {
        val raw = readHandshake(socket)
        val firstLine = raw.lineSequence().firstOrNull() ?: ""
        return firstLine.split(' ').getOrNull(1)?.toIntOrNull() ?: -1
    }

    private fun probeStatus(port: Int): Int {
        val socket = openWebSocket(port, "123456")
        return try {
            handshakeStatus(socket)
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun readHandshake(socket: Socket): String {
        val input = socket.getInputStream()
        val bytes = ByteArrayOutputStream()
        var matched = 0
        while (bytes.size() < 4096) {
            val b = input.read()
            if (b < 0) break
            bytes.write(b)
            matched = when {
                (matched == 0 || matched == 2) && b == '\r'.code -> matched + 1
                (matched == 1 || matched == 3) && b == '\n'.code -> matched + 1
                else -> if (b == '\r'.code) 1 else 0
            }
            if (matched == 4) break
        }
        return bytes.toString(StandardCharsets.ISO_8859_1.name())
    }

    private fun waitUntil(timeoutMs: Long = 2_000, condition: () -> Boolean): Boolean {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        while (System.nanoTime() < deadline) {
            if (condition()) return true
            Thread.sleep(10)
        }
        return condition()
    }
}
