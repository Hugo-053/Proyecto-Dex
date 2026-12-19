package dev.androiddex.core.system

import android.util.Log
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException

/**
 * Servidor HTTP + WebSocket mínimo para el receptor web.
 *
 * - `GET /` sirve la página del receptor.
 * - `GET /health` responde `ok` (diagnóstico).
 * - `WS /ws` transporta configuración H.264, frames binarios y eventos de
 *   entrada en JSON.
 *
 * Se implementa a mano para no añadir dependencias al proceso auxiliar y
 * porque el protocolo que necesitamos es muy pequeño.
 */
class DexWebServer(
    private val port: Int,
    private val page: ByteArray,
    private val tag: String = "AndroidDexWeb",
    private val sslContext: SSLContext? = null,
    private val pin: String? = null,
    private val heartbeatTickMs: Long = HEARTBEAT_TICK_MS,
    private val pingIntervalMs: Long = PING_INTERVAL_MS,
    private val clientReadTimeoutMs: Long = CLIENT_READ_TIMEOUT_MS,
) {

    interface Listener {
        fun onOpen(client: WebSocketClient)
        fun onMessage(client: WebSocketClient, text: String)
        fun onClose(client: WebSocketClient)
    }

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var listener: Listener? = null
    @Volatile private var client: WebSocketClient? = null

    val isRunning: Boolean get() = running.get()

    @Synchronized
    fun start(listener: Listener): Boolean {
        if (running.get()) return true
        this.listener = listener
        return try {
            val socket = if (sslContext != null) {
                sslContext.serverSocketFactory.createServerSocket() as ServerSocket
            } else {
                ServerSocket()
            }
            socket.reuseAddress = true
            socket.bind(InetSocketAddress("0.0.0.0", port))
            serverSocket = socket
            running.set(true)
            acceptThread = Thread({ acceptLoop(socket) }, "AndroidDex-Web-Accept").apply {
                isDaemon = true
                start()
            }
            val scheme = if (sslContext != null) "https" else "http"
            Log.i(tag, "Servidor escuchando en $scheme://0.0.0.0:$port")
            true
        } catch (t: Throwable) {
            Log.e(tag, "No se pudo abrir el puerto $port", t)
            running.set(false)
            false
        }
    }

    @Synchronized
    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptThread = null
        client?.forceClose()
        client = null
    }

    fun sendText(text: String): Boolean = client?.sendText(text) ?: false

    fun sendBinary(data: ByteArray): Boolean = client?.sendBinary(data) ?: false

    fun hasClient(): Boolean = client?.isOpen == true

    private fun acceptLoop(server: ServerSocket) {
        while (running.get()) {
            val socket = try {
                server.accept()
            } catch (t: Throwable) {
                if (running.get()) Log.w(tag, "accept falló", t)
                break
            }
            Thread({ handleConnection(socket) }, "AndroidDex-Web-Conn").apply {
                isDaemon = true
                start()
            }
        }
    }

    private fun handleConnection(socket: Socket) {
        try {
            socket.tcpNoDelay = true
            socket.soTimeout = 10_000
            val input = BufferedInputStream(socket.getInputStream())
            val output = BufferedOutputStream(socket.getOutputStream())

            val request = readRequest(input) ?: return
            val path = request.path.substringBefore('?')
            val upgrade = request.headers["upgrade"]?.equals("websocket", ignoreCase = true) == true
            val key = request.headers["sec-websocket-key"]

            if (upgrade && path == "/ws" && key != null) {
                val query = request.path.substringAfter('?', "")
                val providedPin = query.split('&')
                    .firstOrNull { it.startsWith("pin=") }
                    ?.substringAfter('=')
                if (pin != null && providedPin != pin) {
                    // Pequeña espera para frenar el sondeo de PINs por fuerza bruta.
                    runCatching { Thread.sleep(400) }
                    writeHttp(
                        output,
                        401,
                        "text/plain; charset=utf-8",
                        "PIN incorrecto\n".toByteArray(),
                    )
                    return
                }
                val existing = client
                if (existing?.isOpen == true) {
                    // Un cliente vivo responde a los pings del servidor cada
                    // PING_INTERVAL_MS, así que un silencio mayor que el
                    // timeout de lectura indica una conexión muerta (cambio de
                    // red, navegador cerrado, socket TLS bloqueado) que no
                    // llegó a liberar el slot. En ese caso el nuevo receptor
                    // autenticado toma el relevo en vez de quedar rechazado.
                    if (existing.idleMs() < clientReadTimeoutMs) {
                        writeHttp(
                            output,
                            409,
                            "text/plain; charset=utf-8",
                            "Ya hay un receptor conectado".toByteArray(),
                        )
                        return
                    }
                    Log.i(tag, "Sustituyendo receptor inactivo (${existing.idleMs()} ms sin datos)")
                    existing.forceClose()
                }
                val accept = Base64.getEncoder().encodeToString(
                    MessageDigest.getInstance("SHA-1").digest(
                        (key + WS_GUID).toByteArray(StandardCharsets.US_ASCII),
                    ),
                )
                val headers = buildString {
                    append("HTTP/1.1 101 Switching Protocols\r\n")
                    append("Upgrade: websocket\r\n")
                    append("Connection: Upgrade\r\n")
                    append("Sec-WebSocket-Accept: ").append(accept).append("\r\n")
                    append("\r\n")
                }
                output.write(headers.toByteArray(StandardCharsets.US_ASCII))
                output.flush()
                // Los clientes vivos responden a los pings del servidor cada
                // PING_INTERVAL_MS. Si no llega nada en CLIENT_READ_TIMEOUT_MS,
                // la conexión está muerta (cambio de red, proceso cerrado) y
                // se libera el único slot de receptor.
                socket.soTimeout = clientReadTimeoutMs.toInt()

                val ws = WebSocketClient(
                    socket,
                    input,
                    output,
                    tag,
                    heartbeatTickMs,
                    pingIntervalMs,
                    clientReadTimeoutMs,
                )
                client = ws
                listener?.onOpen(ws)
                ws.readLoop(
                    onText = { text -> listener?.onMessage(ws, text) },
                    onClosed = {
                        if (client === ws) client = null
                        listener?.onClose(ws)
                    },
                )
                return
            }

            when {
                path == "/" || path == "/index.html" -> {
                    writeHttp(output, 200, "text/html; charset=utf-8", page)
                }
                path == "/health" -> {
                    writeHttp(output, 200, "text/plain; charset=utf-8", "ok\n".toByteArray())
                }
                path == "/favicon.ico" -> {
                    writeHttp(output, 204, "text/plain", ByteArray(0))
                }
                else -> {
                    writeHttp(output, 404, "text/plain; charset=utf-8", "No encontrado\n".toByteArray())
                }
            }
        } catch (t: Throwable) {
            when (t) {
                is SSLException -> Log.d(tag, "TLS: ${t.message}")
                is java.net.SocketTimeoutException -> Log.d(tag, "Conexión agotada")
                else -> if (running.get()) Log.w(tag, "Conexión HTTP falló: ${t.message}")
            }
        } finally {
            runCatching { socket.close() }
        }
    }

    private data class HttpRequest(val path: String, val headers: Map<String, String>)

    private fun readRequest(input: InputStream): HttpRequest? {
        val buffer = ByteArrayOutputStream()
        var matched = 0
        while (buffer.size() < 16 * 1024) {
            val b = input.read()
            if (b < 0) return null
            buffer.write(b)
            matched = when {
                (matched == 0 || matched == 2) && b == '\r'.code -> matched + 1
                (matched == 1 || matched == 3) && b == '\n'.code -> matched + 1
                else -> if (b == '\r'.code) 1 else 0
            }
            if (matched == 4) break
        }
        val text = buffer.toString(StandardCharsets.ISO_8859_1.name())
        val lines = text.split("\r\n")
        val requestLine = lines.firstOrNull() ?: return null
        val parts = requestLine.split(' ')
        if (parts.size < 2) return null
        val headers = HashMap<String, String>()
        for (line in lines.drop(1)) {
            val index = line.indexOf(':')
            if (index > 0) {
                headers[line.substring(0, index).trim().lowercase()] = line.substring(index + 1).trim()
            }
        }
        return HttpRequest(parts[1], headers)
    }

    private fun writeHttp(output: OutputStream, code: Int, contentType: String, body: ByteArray) {
        val reason = when (code) {
            200 -> "OK"
            204 -> "No Content"
            401 -> "Unauthorized"
            404 -> "Not Found"
            409 -> "Conflict"
            else -> "Error"
        }
        val headers = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n")
            append("\r\n")
        }
        output.write(headers.toByteArray(StandardCharsets.US_ASCII))
        if (body.isNotEmpty()) output.write(body)
        output.flush()
    }

    class WebSocketClient(
        private val socket: Socket,
        private val input: InputStream,
        private val output: OutputStream,
        private val tag: String,
        private val heartbeatTickMs: Long = HEARTBEAT_TICK_MS,
        private val pingIntervalMs: Long = PING_INTERVAL_MS,
        private val clientReadTimeoutMs: Long = CLIENT_READ_TIMEOUT_MS,
    ) {
        @Volatile var isOpen = true
            private set

        private val writeLock = Any()
        private val closed = AtomicBoolean(false)
        @Volatile private var heartbeatThread: Thread? = null
        @Volatile private var lastInboundAtNanos = System.nanoTime()

        fun sendText(text: String): Boolean {
            val data = text.toByteArray(StandardCharsets.UTF_8)
            return runCatching {
                sendFrame(0x1, data)
                true
            }.getOrDefault(false)
        }

        fun sendBinary(data: ByteArray): Boolean = runCatching {
            sendFrame(0x2, data)
            true
        }.getOrDefault(false)

        fun sendPing() {
            runCatching { sendFrame(0x9, ByteArray(0)) }
        }

        /** Milisegundos desde el último frame recibido del receptor. */
        fun idleMs(): Long = (System.nanoTime() - lastInboundAtNanos) / 1_000_000

        fun close() {
            if (!closed.compareAndSet(false, true)) return
            runCatching { sendFrame(0x8, ByteArray(0)) }
            isOpen = false
            heartbeatThread?.interrupt()
            runCatching { socket.close() }
        }

        private fun abort() {
            if (!closed.compareAndSet(false, true)) return
            isOpen = false
            runCatching { socket.close() }
        }

        /**
         * Corta la conexión sin intentar enviar el frame de cierre. Se usa
         * cuando el socket ya está muerto: escribir en él puede bloquearse
         * durante los reintentos TCP.
         */
        fun forceClose() = abort()

        fun readLoop(onText: (String) -> Unit, onClosed: () -> Unit) {
            var fragmentedOpcode = -1
            var fragment = ByteArrayOutputStream()
            val pingIntervalNanos = pingIntervalMs * 1_000_000
            val readTimeoutNanos = clientReadTimeoutMs * 1_000_000
            val notified = AtomicBoolean(false)
            val notifyClosed = {
                // Cierra el slot una sola vez, tanto si lo detecta el hilo de
                // lectura como el heartbeat (una lectura TLS bloqueada puede
                // no desbloquearse al cerrar el socket desde otro hilo).
                if (notified.compareAndSet(false, true)) onClosed()
            }
            val heartbeat = Thread({
                var lastPingAt = System.nanoTime()
                while (isOpen) {
                    if (runCatching { Thread.sleep(heartbeatTickMs) }.isFailure) break
                    if (!isOpen) break
                    val now = System.nanoTime()
                    if (now - lastInboundAtNanos >= readTimeoutNanos) {
                        // Respaldo por si el SO_TIMEOUT del socket TLS no
                        // dispara en alguna ROM: libera el slot igualmente.
                        Log.i(tag, "Cliente WebSocket inactivo")
                        abort()
                        notifyClosed()
                        break
                    }
                    if (now - lastPingAt >= pingIntervalNanos) {
                        sendPing()
                        lastPingAt = now
                    }
                }
            }, "AndroidDex-Web-Ping").apply {
                isDaemon = true
                start()
            }
            heartbeatThread = heartbeat
            try {
                while (isOpen) {
                    val first = input.read()
                    if (first < 0) break
                    lastInboundAtNanos = System.nanoTime()
                    val second = input.read()
                    if (second < 0) break
                    val fin = first and 0x80 != 0
                    val opcode = first and 0x0F
                    val masked = second and 0x80 != 0
                    var length = (second and 0x7F).toLong()
                    if (length == 126L) {
                        length = readUInt16(input).toLong()
                    } else if (length == 127L) {
                        length = readUInt64(input)
                    }
                    if (length < 0 || length > MAX_PAYLOAD) {
                        Log.w(tag, "Frame WebSocket demasiado grande: $length")
                        break
                    }
                    val mask = if (masked) {
                        val bytes = ByteArray(4)
                        readFully(input, bytes)
                        bytes
                    } else {
                        null
                    }
                    val payload = ByteArray(length.toInt())
                    readFully(input, payload)
                    if (mask != null) {
                        for (i in payload.indices) {
                            payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
                        }
                    }

                    when (opcode) {
                        0x0 -> {
                            if (fragmentedOpcode == -1) continue
                            fragment.write(payload)
                            if (fin) {
                                val data = fragment.toByteArray()
                                if (fragmentedOpcode == 0x1) onText(String(data, StandardCharsets.UTF_8))
                                fragmentedOpcode = -1
                                fragment = ByteArrayOutputStream()
                            }
                        }
                        0x1, 0x2 -> {
                            if (!fin) {
                                fragmentedOpcode = opcode
                                fragment = ByteArrayOutputStream()
                                fragment.write(payload)
                            } else if (opcode == 0x1) {
                                onText(String(payload, StandardCharsets.UTF_8))
                            }
                        }
                        0x8 -> {
                            sendFrame(0x8, payload)
                            break
                        }
                        0x9 -> sendFrame(0xA, payload)
                        0xA -> Unit
                        else -> Log.w(tag, "Opcode WebSocket no soportado: $opcode")
                    }
                }
            } catch (t: Throwable) {
                when {
                    t is EOFException -> Unit
                    t is SocketTimeoutException -> Log.i(tag, "Cliente WebSocket inactivo")
                    isOpen -> Log.w(tag, "Lectura WebSocket terminó: ${t.message}")
                }
            } finally {
                isOpen = false
                heartbeat.interrupt()
                runCatching { socket.close() }
                notifyClosed()
            }
        }

        private fun sendFrame(opcode: Int, payload: ByteArray) {
            synchronized(writeLock) { sendFrameLocked(opcode, payload) }
        }

        private fun sendFrameLocked(opcode: Int, payload: ByteArray) {
            val header = ByteArrayOutputStream()
            header.write(0x80 or opcode)
            when {
                payload.size < 126 -> header.write(payload.size)
                payload.size <= 0xFFFF -> {
                    header.write(126)
                    header.write((payload.size shr 8) and 0xFF)
                    header.write(payload.size and 0xFF)
                }
                else -> {
                    header.write(127)
                    for (shift in 56 downTo 0 step 8) {
                        header.write(((payload.size.toLong() shr shift) and 0xFF).toInt())
                    }
                }
            }
            output.write(header.toByteArray())
            if (payload.isNotEmpty()) output.write(payload)
            output.flush()
        }

        private fun readUInt16(input: InputStream): Int {
            val b = ByteArray(2)
            readFully(input, b)
            return ((b[0].toInt() and 0xFF) shl 8) or (b[1].toInt() and 0xFF)
        }

        private fun readUInt64(input: InputStream): Long {
            val b = ByteArray(8)
            readFully(input, b)
            var value = 0L
            for (byte in b) value = (value shl 8) or (byte.toLong() and 0xFF)
            return value
        }

        private fun readFully(input: InputStream, target: ByteArray) {
            var offset = 0
            while (offset < target.size) {
                val read = input.read(target, offset, target.size - offset)
                if (read < 0) throw EOFException()
                offset += read
            }
        }
    }

    companion object {
        private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        private const val MAX_PAYLOAD = 4 * 1024 * 1024
        private const val HEARTBEAT_TICK_MS = 1_000L
        private const val PING_INTERVAL_MS = 5_000L
        private const val CLIENT_READ_TIMEOUT_MS = 15_000L
        private const val PING_INTERVAL_NANOS = PING_INTERVAL_MS * 1_000_000
        private const val CLIENT_READ_TIMEOUT_NANOS = CLIENT_READ_TIMEOUT_MS * 1_000_000
    }
}
