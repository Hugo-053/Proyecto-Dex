package dev.androiddex.core.system

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

/**
 * Servidor de escritorio remoto: sirve el receptor web, codifica el display
 * virtual en H.264 y traduce los eventos del navegador a input de Android.
 */
class DexStreamServer(
    private val baseContext: Context,
    private val page: ByteArray,
    private val port: Int = DEFAULT_PORT,
    private val width: Int = 1920,
    private val height: Int = 1080,
    private val densityDpi: Int = 240,
    private val bitrate: Int = 8_000_000,
    private val tag: String = "AndroidDexStream",
    enableTls: Boolean = true,
    pinOverride: String? = null,
    shellPackage: String? = null,
    shellClass: String? = null,
    encoderOverride: H264StreamEncoder? = null,
) {

    private val shellComponent: ComponentName? =
        if (!shellPackage.isNullOrBlank() && !shellClass.isNullOrBlank()) {
            ComponentName(shellPackage, shellClass)
        } else {
            null
        }

    private val sslContext = if (enableTls) TlsCertificate.createContext() else null
    private val pin = pinOverride ?: (100_000..999_999).random().toString()
    private val server = DexWebServer(port, page, tag, sslContext, pin)
    private val encoder = encoderOverride ?: H264StreamEncoder(
        baseContext = baseContext,
        width = width,
        height = height,
        densityDpi = densityDpi,
        bitrate = bitrate,
        tag = tag,
    )
    private val injector = DexInputInjector(tag)
    private val clipboard = SystemClipboard(baseContext, tag)

    // Teclado HID virtual (UHID). Se crea cuando el encoder ya tiene display
    // virtual con uniqueId; si no está disponible se inyectan KeyEvent.
    private val hidLock = Any()
    @Volatile private var hidKeyboard: DexHidKeyboard? = null
    @Volatile private var hidUnavailable = false
    private val fallbackMetaState = AtomicInteger(0)

    val scheme: String get() = if (sslContext != null) "https" else "http"
    val displayId: Int get() = encoder.displayId
    val listenPort: Int get() = port
    val accessPin: String get() = pin

    fun requestKeyFrame() = encoder.requestKeyFrame()

    private val encoderRunning = AtomicBoolean(false)
    @Volatile private var cachedConfig: H264Config? = null

    // Serializa config, reproducción de caché y frames en vivo para que un
    // receptor que se conecta nunca reciba un delta antes que su keyframe.
    private val sendLock = Any()

    // Últimos frames codificados. Al conectar un receptor se reproducen para
    // que vea el estado actual aunque la pantalla esté estática y el encoder
    // solo haya emitido un keyframe en el pasado.
    private val frameLock = Any()
    private val frameCache = ArrayDeque<ByteArray>()
    private var cachedFrameBytes = 0L
    private var cacheHasKeyFrame = false

    private var pointerDown = false
    private var pointerDownTime = 0L
    private val connections = AtomicLong(0)
    private val framesSent = AtomicLong(0)
    private val bytesSent = AtomicLong(0)

    @Volatile private var statsStartedAt = SystemClock.elapsedRealtime()
    private var lastStatsAt = 0L
    private var lastStatsFrames = 0L
    private var lastStatsBytes = 0L
    private var lastMeasuredFps = 0
    private var lastMeasuredBitrate = 0

    val isRunning: Boolean get() = server.isRunning

    @Synchronized
    fun start(): Boolean {
        if (server.isRunning) return true
        hidUnavailable = false
        statsStartedAt = SystemClock.elapsedRealtime()
        lastStatsAt = 0L
        lastStatsFrames = 0L
        lastStatsBytes = 0L
        lastMeasuredFps = 0
        lastMeasuredBitrate = 0
        val ok = server.start(object : DexWebServer.Listener {
            override fun onOpen(client: DexWebServer.WebSocketClient) {
                Log.i(tag, "Receptor conectado")
                connections.incrementAndGet()
                client.sendText(status("Preparando el display…"))
                if (!encoderRunning.get()) startEncoder()
                ensureHidKeyboard()
                sendSnapshotTo(client)
                // Aunque la caché esté vacía o el display esté quieto, el
                // receptor debe recibir un keyframe cuanto antes.
                encoder.requestKeyFrame()
            }

            override fun onMessage(client: DexWebServer.WebSocketClient, text: String) {
                handleMessage(text)
            }

            override fun onClose(client: DexWebServer.WebSocketClient) {
                // El display y la codificación siguen vivos para que las apps
                // no pierdan su estado si el receptor se reconecta. Las teclas
                // pulsadas sí se sueltan para no dejarlas "pegadas".
                Log.i(tag, "Receptor desconectado")
                hidKeyboard?.let { runCatching { it.releaseAll() } }
                fallbackMetaState.set(0)
            }
        })
        if (ok) {
            startEncoder()
            Log.i(tag, "Servidor de streaming listo en $scheme://0.0.0.0:$port " +
                "(display=${encoder.displayId})")
        }
        return ok
    }

    @Synchronized
    fun stop() {
        server.stop()
        stopEncoder()
    }

    private fun startEncoder() {
        if (!encoderRunning.compareAndSet(false, true)) return
        cachedConfig = null
        try {
            encoder.start(object : H264StreamEncoder.Listener {
                override fun onConfig(config: H264Config) {
                    cachedConfig = config
                    synchronized(sendLock) { sendConfig() }
                }

                override fun onFrame(data: ByteArray, keyFrame: Boolean, presentationTimeUs: Long) {
                    val flags = if (keyFrame) 1 else 0
                    val message = ByteArray(10 + data.size)
                    message[0] = 1
                    message[1] = flags.toByte()
                    for (i in 0 until 8) {
                        message[2 + i] = (presentationTimeUs ushr (56 - i * 8)).toByte()
                    }
                    System.arraycopy(data, 0, message, 10, data.size)

                    synchronized(sendLock) {
                        synchronized(frameLock) {
                            if (keyFrame) {
                                frameCache.clear()
                                cachedFrameBytes = 0L
                                cacheHasKeyFrame = true
                            }
                            if (cacheHasKeyFrame) {
                                frameCache.addLast(message)
                                cachedFrameBytes += message.size
                                if (frameCache.size > MAX_CACHED_FRAMES ||
                                    cachedFrameBytes > MAX_CACHED_BYTES
                                ) {
                                    frameCache.clear()
                                    cachedFrameBytes = 0L
                                    cacheHasKeyFrame = false
                                }
                            }
                        }
                        if (server.hasClient() && server.sendBinary(message)) {
                            framesSent.incrementAndGet()
                            bytesSent.addAndGet(data.size.toLong())
                        }
                    }
                }

                override fun onError(error: Throwable) {
                    Log.e(tag, "Encoder detenido por error", error)
                    server.sendText(error("El encoder falló: ${error.message}"))
                    stopHidKeyboard()
                    encoderRunning.set(false)
                }
            })
            ensureHidKeyboard()
        } catch (t: Throwable) {
            Log.e(tag, "No se pudo iniciar el encoder", t)
            server.sendText(error("No se pudo iniciar el streaming: ${t.message}"))
            stopHidKeyboard()
            encoderRunning.set(false)
        }
    }

    @Synchronized
    private fun stopEncoder() {
        stopHidKeyboard()
        if (!encoderRunning.getAndSet(false)) return
        try {
            encoder.stop()
        } catch (t: Throwable) {
            Log.w(tag, "No se pudo detener el encoder", t)
        }
        cachedConfig = null
        pointerDown = false
    }

    private fun sendConfig(client: DexWebServer.WebSocketClient? = null) {
        val config = cachedConfig ?: return
        val json = JSONObject()
            .put("type", "config")
            .put("codec", config.codec)
            .put("width", config.width)
            .put("height", config.height)
            .put("description", Base64.encodeToString(config.avcC, Base64.NO_WRAP))
            .toString()
        if (client != null) client.sendText(json) else server.sendText(json)
    }

    /**
     * Envía config y el GOP cacheado a un receptor recién conectado. Se hace
     * bajo [sendLock] para que ningún frame en vivo se cuele entre los frames
     * de la caché (rompería el orden de decodificación).
     */
    private fun sendSnapshotTo(client: DexWebServer.WebSocketClient) {
        synchronized(sendLock) {
            sendConfig(client)
            val frames = synchronized(frameLock) {
                if (!cacheHasKeyFrame) emptyList() else frameCache.toList()
            }
            if (frames.isNotEmpty()) {
                Log.i(tag, "Reproduciendo ${frames.size} frames en caché para el receptor")
                for (frame in frames) client.sendBinary(frame)
            }
        }
    }

    private fun handleMessage(text: String) {
        val json = try {
            JSONObject(text)
        } catch (t: Throwable) {
            Log.w(tag, "Mensaje JSON inválido: $text", t)
            return
        }
        val type = json.optString("type")
        // El portapapeles no depende del display virtual; el resto de acciones
        // de entrada sí necesitan un display válido.
        if (type == "clipboard") {
            handleClipboard(json)
            return
        }

        val displayId = encoder.displayId
        if (displayId < 0) return

        when (type) {
            "pointer" -> handlePointer(json, displayId)
            "scroll" -> {
                val x = (json.optDouble("x", 0.5).toFloat() * width).coerceIn(0f, width.toFloat())
                val y = (json.optDouble("y", 0.5).toFloat() * height).coerceIn(0f, height.toFloat())
                val amount = json.optDouble("dy", 0.0).toFloat()
                injector.scroll(displayId, x, y, amount)
            }
            "key" -> handleKey(json, displayId)
            "text" -> {
                val value = json.optString("text")
                if (value.isNotEmpty()) injector.text(displayId, value)
            }
            "ping" -> server.sendText(
                JSONObject()
                    .put("type", "pong")
                    .put("sentAt", json.optLong("sentAt", 0L))
                    .toString(),
            )
            "stats" -> server.sendText(statsJson())
            "quality" -> adjustQuality(json.optInt("queue", 0))
            "keyframe" -> encoder.requestKeyFrame()
            "home" -> launchShell(openDrawer = false)
            "apps" -> launchShell(openDrawer = true)
        }
    }

    /**
     * Puente de portapapeles entre el navegador y Android.
     *
     * Solo se atiende a mensajes del receptor ya autenticado por PIN. El texto
     * nunca se escribe en el log. Cuando el navegador pega, además de dejar el
     * texto en el portapapeles de Android se inyecta Ctrl+V en el display para
     * que el campo enfocado lo reciba sin pasos extra.
     */
    private fun handleClipboard(json: JSONObject) {
        when (json.optString("action")) {
            "set" -> {
                val text = json.optString("text")
                if (text.isEmpty()) {
                    sendClipboardError("El portapapeles está vacío")
                    return
                }
                if (clipboard.setText(text).isSuccess) {
                    val pasted = json.optBoolean("paste", false) && pasteWithKeyboard(encoder.displayId)
                    server.sendText(
                        JSONObject()
                            .put("type", "clipboard")
                            .put("action", "stored")
                            .put("pasted", pasted)
                            .toString(),
                    )
                } else {
                    sendClipboardError("Android rechazó la escritura en el portapapeles")
                }
            }

            "get" -> {
                val read = clipboard.readText()
                if (read.isFailure) {
                    sendClipboardError(
                        "Android no permitió leer el portapapeles; copia el texto en el móvil primero",
                    )
                    return
                }
                val text = read.getOrNull()
                if (text == null) {
                    server.sendText(
                        JSONObject()
                            .put("type", "clipboard")
                            .put("action", "empty")
                            .toString(),
                    )
                } else {
                    server.sendText(
                        JSONObject()
                            .put("type", "clipboard")
                            .put("action", "data")
                            .put("text", text)
                            .toString(),
                    )
                }
            }

            else -> Log.d(tag, "Acción de portapapeles no soportada: ${json.optString("action")}")
        }
    }

    private fun sendClipboardError(message: String) {
        server.sendText(
            JSONObject()
                .put("type", "clipboard")
                .put("action", "error")
                .put("message", message)
                .toString(),
        )
    }

    /**
     * Trae el shell de escritorio al frente del display del stream. Si no hay
     * shell configurado se inyecta HOME como aproximación.
     */
    private fun launchShell(openDrawer: Boolean) {
        val displayId = encoder.displayId
        if (displayId < 0) return
        val component = shellComponent
        if (component == null) {
            injector.key(displayId, KeyEvent.KEYCODE_HOME)
            return
        }
        val command = mutableListOf(
            "/system/bin/am",
            "start",
            "--display", displayId.toString(),
            "-f", "0x10000000", // FLAG_ACTIVITY_NEW_TASK
            "-n", component.flattenToShortString(),
            "--ei", DexDesktopContract.EXTRA_DISPLAY_ID, displayId.toString(),
        )
        if (openDrawer) {
            command += listOf("--ez", DexDesktopContract.EXTRA_OPEN_DRAWER, "true")
        }
        val launched = runCatching {
            val process = ProcessBuilder(command)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            val exit = process.waitFor()
            val ok = exit == 0 && !output.contains("Error", ignoreCase = true) &&
                !output.contains("Exception", ignoreCase = true)
            if (!ok) {
                Log.w(tag, "No se pudo abrir el shell (exit=$exit): $output")
            }
            ok
        }.getOrElse {
            Log.w(tag, "Fallo lanzando el shell", it)
            false
        }
        if (!launched) {
            injector.key(displayId, KeyEvent.KEYCODE_HOME)
        }
        requestKeyFrame()
    }

    private fun handlePointer(json: JSONObject, displayId: Int) {
        val x = (json.optDouble("x", 0.5).toFloat() * width).coerceIn(0f, width.toFloat())
        val y = (json.optDouble("y", 0.5).toFloat() * height).coerceIn(0f, height.toFloat())
        when (json.optString("action")) {
            "down" -> {
                pointerDown = true
                pointerDownTime = SystemClock.uptimeMillis()
                injector.pointer(displayId, MotionEvent.ACTION_DOWN, x, y, pointerDownTime)
            }
            "move" -> {
                if (pointerDown) {
                    injector.pointer(displayId, MotionEvent.ACTION_MOVE, x, y, pointerDownTime)
                }
            }
            "up", "cancel" -> {
                if (pointerDown) {
                    injector.pointer(displayId, MotionEvent.ACTION_UP, x, y, pointerDownTime)
                    pointerDown = false
                }
            }
        }
    }

    /**
     * Crea el teclado UHID cuando el encoder ya tiene display virtual. Es
     * idempotente y solo se intenta una vez si falla.
     */
    private fun ensureHidKeyboard() {
        if (hidKeyboard != null || hidUnavailable) return
        synchronized(hidLock) {
            if (hidKeyboard != null || hidUnavailable) return
            if (encoder.displayId < 0) return
            val uniqueId = encoder.displayUniqueId
            if (uniqueId.isNullOrBlank()) {
                Log.w(tag, "El display virtual no expone uniqueId; se usará KeyEvent")
                return
            }
            val keyboard = DexHidKeyboard(baseContext, uniqueId, tag)
            if (keyboard.open()) {
                hidKeyboard = keyboard
            } else {
                hidUnavailable = true
                Log.i(tag, "Teclado HID no disponible; se usa inyección de KeyEvent")
            }
        }
    }

    private fun stopHidKeyboard() {
        synchronized(hidLock) {
            hidKeyboard?.let { keyboard ->
                runCatching { keyboard.releaseAll() }
                runCatching { keyboard.close() }
            }
            hidKeyboard = null
        }
        fallbackMetaState.set(0)
    }

    /**
     * Teclado físico: el receptor manda `{type:'key', action:'down'|'up'|
     * 'release', code:'KeyA', key:'a'}` con `KeyboardEvent.code`. Con UHID
     * activo se reenvía tal cual al teclado virtual; si no, se traduce a
     * `KeyEvent` (con estado de modificadores) o a texto como último recurso.
     */
    private fun handleKey(json: JSONObject, displayId: Int) {
        val action = json.optString("action")
        if (action.isEmpty()) {
            // Compatibilidad con el mensaje antiguo {type:'key', key:'Enter'}.
            val keyCode = keyCodeOf(json.optString("key"))
            if (keyCode != null) {
                injector.key(displayId, keyCode)
            } else {
                Log.d(tag, "Tecla no mapeada: ${json.optString("key")}")
            }
            return
        }
        val code = json.optString("code")
        val hid = hidKeyboard
        when (action) {
            "release" -> {
                hid?.releaseAll()
                fallbackMetaState.set(0)
            }

            "down" -> {
                val usage = HidKeyMap.usageOf(code)
                if (hid != null) {
                    if (usage != null) {
                        hid.keyDown(usage)
                    } else {
                        typeKeyWithoutHidUsage(displayId, code, json.optString("key"))
                    }
                } else {
                    fallbackKeyDown(displayId, code, json.optString("key"))
                }
            }

            "up" -> {
                val usage = HidKeyMap.usageOf(code)
                if (hid != null) {
                    if (usage != null) hid.keyUp(usage)
                } else {
                    fallbackKeyUp(code)
                }
            }
        }
    }

    /** Teclas fuera del descriptor HID o texto de un teclado virtual. */
    private fun typeKeyWithoutHidUsage(displayId: Int, code: String, key: String) {
        val androidKeyCode = AndroidKeyMap.keyCodeOf(code)
        if (androidKeyCode != null) {
            injector.key(displayId, androidKeyCode)
            return
        }
        if (isPrintableKey(key)) {
            injector.text(displayId, key)
        }
    }

    private fun fallbackKeyDown(displayId: Int, code: String, key: String) {
        val meta = AndroidKeyMap.metaStateFor(code)
        if (meta != null) {
            fallbackMetaState.set(fallbackMetaState.get() or meta)
            return
        }
        val keyCode = AndroidKeyMap.keyCodeOf(code)
        if (keyCode != null) {
            injector.key(displayId, keyCode, fallbackMetaState.get())
            return
        }
        val blockingModifiers = fallbackMetaState.get() and
            (KeyEvent.META_CTRL_ON or KeyEvent.META_ALT_ON or KeyEvent.META_META_ON)
        if (blockingModifiers == 0 && isPrintableKey(key)) {
            injector.text(displayId, key)
        }
    }

    private fun fallbackKeyUp(code: String) {
        val meta = AndroidKeyMap.metaStateFor(code) ?: return
        fallbackMetaState.set(fallbackMetaState.get() and meta.inv())
    }

    private fun isPrintableKey(key: String): Boolean {
        if (key.isEmpty() || key.length > 4) return false
        return Character.codePointCount(key, 0, key.length) == 1
    }

    /**
     * Pega con Ctrl+V en el display. Con UHID se pulsa un Ctrl+V físico (el
     * camino que usan los campos que solo aceptan teclado real/IME); si no,
     * se inyecta el KeyEvent de siempre.
     */
    private fun pasteWithKeyboard(displayId: Int): Boolean {
        if (displayId < 0) return false
        val hid = hidKeyboard
        if (hid != null) {
            return hid.keyDown(HidKeyMap.USAGE_LEFT_CTRL) &&
                hid.keyDown(HidKeyMap.USAGE_V) &&
                hid.keyUp(HidKeyMap.USAGE_V) &&
                hid.keyUp(HidKeyMap.USAGE_LEFT_CTRL)
        }
        return injector.key(displayId, KeyEvent.KEYCODE_V, KeyEvent.META_CTRL_ON)
    }

    private fun keyCodeOf(key: String): Int? {
        NAMED_KEYS[key]?.let { return it }
        if (key.length == 1) {
            val char = key[0]
            when {
                char.isLetterOrDigit() -> {
                    val name = "KEYCODE_" + char.uppercaseChar()
                    return KeyEvent.keyCodeFromString(name).takeIf { it != 0 }
                }
                char == ' ' -> return KeyEvent.KEYCODE_SPACE
            }
        }
        val normalized = if (key.startsWith("KEYCODE_")) key else "KEYCODE_$key"
        return KeyEvent.keyCodeFromString(normalized).takeIf { it != 0 }
    }

    private fun status(message: String): String =
        JSONObject().put("type", "status").put("message", message).toString()

    private fun error(message: String): String =
        JSONObject().put("type", "error").put("message", message).toString()

    private fun adjustQuality(queueSize: Int) {
        val maximum = bitrate.coerceAtLeast(1_000_000)
        val target = when {
            queueSize >= 16 -> maximum / 4
            queueSize >= 8 -> maximum / 2
            else -> maximum
        }
        encoder.setBitrate(target)
    }

    /**
     * Instantánea coherente para el receptor y para la app. [fps] y
     * [StreamStats.measuredBitrate] se calculan sobre la ventana entre
     * llamadas, no sobre toda la sesión; así reflejan el estado actual.
     */
    @Synchronized
    fun statsSnapshot(): StreamStats {
        val now = SystemClock.elapsedRealtime()
        val frames = framesSent.get()
        val bytes = bytesSent.get()
        if (lastStatsAt == 0L) {
            lastStatsAt = now
            lastStatsFrames = frames
            lastStatsBytes = bytes
        } else {
            val deltaMs = now - lastStatsAt
            if (deltaMs >= MIN_STATS_WINDOW_MS) {
                val seconds = deltaMs / 1000.0
                lastMeasuredFps = ((frames - lastStatsFrames) / seconds)
                    .coerceIn(0.0, Int.MAX_VALUE.toDouble())
                    .roundToInt()
                lastMeasuredBitrate = (((bytes - lastStatsBytes) * 8L) / seconds)
                    .coerceIn(0.0, Int.MAX_VALUE.toDouble())
                    .roundToInt()
                lastStatsAt = now
                lastStatsFrames = frames
                lastStatsBytes = bytes
            }
        }
        return StreamStats(
            connected = server.hasClient(),
            connections = connections.get(),
            frames = frames,
            bytes = bytes,
            bitrate = encoder.activeBitrate,
            measuredBitrate = lastMeasuredBitrate,
            fps = lastMeasuredFps,
            uptimeSeconds = ((now - statsStartedAt) / 1000L).coerceAtLeast(0L),
        )
    }

    /** Línea compacta para el comando `STREAM_STATS` del helper. */
    fun statsLine(): String {
        val stats = statsSnapshot()
        return buildString {
            append("connected=").append(if (stats.connected) 1 else 0)
            append(" uptime=").append(stats.uptimeSeconds)
            append(" connections=").append(stats.connections)
            append(" frames=").append(stats.frames)
            append(" bytes=").append(stats.bytes)
            append(" fps=").append(stats.fps)
            append(" bitrate=").append(stats.bitrate)
            append(" measured=").append(stats.measuredBitrate)
        }
    }

    private fun statsJson(): String {
        val stats = statsSnapshot()
        return JSONObject()
            .put("type", "stats")
            .put("connected", stats.connected)
            .put("connections", stats.connections)
            .put("reconnects", (stats.connections - 1).coerceAtLeast(0))
            .put("frames", stats.frames)
            .put("bytes", stats.bytes)
            .put("bitrate", stats.bitrate)
            .put("measuredBitrate", stats.measuredBitrate)
            .put("fps", stats.fps)
            .put("uptimeSeconds", stats.uptimeSeconds)
            .toString()
    }

    companion object {
        const val DEFAULT_PORT = 8765
        private const val MAX_CACHED_FRAMES = 300
        private const val MAX_CACHED_BYTES = 16L * 1024 * 1024
        private const val MIN_STATS_WINDOW_MS = 500L

        private val NAMED_KEYS = mapOf(
            "Enter" to KeyEvent.KEYCODE_ENTER,
            "Backspace" to KeyEvent.KEYCODE_DEL,
            "Tab" to KeyEvent.KEYCODE_TAB,
            "Escape" to KeyEvent.KEYCODE_ESCAPE,
            "Delete" to KeyEvent.KEYCODE_FORWARD_DEL,
            "ArrowUp" to KeyEvent.KEYCODE_DPAD_UP,
            "ArrowDown" to KeyEvent.KEYCODE_DPAD_DOWN,
            "ArrowLeft" to KeyEvent.KEYCODE_DPAD_LEFT,
            "ArrowRight" to KeyEvent.KEYCODE_DPAD_RIGHT,
            "Home" to KeyEvent.KEYCODE_HOME,
            "End" to KeyEvent.KEYCODE_MOVE_END,
            "PageUp" to KeyEvent.KEYCODE_PAGE_UP,
            "PageDown" to KeyEvent.KEYCODE_PAGE_DOWN,
            "Insert" to KeyEvent.KEYCODE_INSERT,
            "ContextMenu" to KeyEvent.KEYCODE_MENU,
            "Back" to KeyEvent.KEYCODE_BACK,
            "Menu" to KeyEvent.KEYCODE_MENU,
            "AppSwitch" to KeyEvent.KEYCODE_APP_SWITCH,
            "F1" to KeyEvent.KEYCODE_F1,
            "F2" to KeyEvent.KEYCODE_F2,
            "F3" to KeyEvent.KEYCODE_F3,
            "F4" to KeyEvent.KEYCODE_F4,
            "F5" to KeyEvent.KEYCODE_F5,
            "F6" to KeyEvent.KEYCODE_F6,
            "F7" to KeyEvent.KEYCODE_F7,
            "F8" to KeyEvent.KEYCODE_F8,
            "F9" to KeyEvent.KEYCODE_F9,
            "F10" to KeyEvent.KEYCODE_F10,
            "F11" to KeyEvent.KEYCODE_F11,
            "F12" to KeyEvent.KEYCODE_F12,
        )
    }
}
