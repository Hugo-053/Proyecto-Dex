package dev.androiddex.core.system

import android.content.ComponentName
import android.content.Context
import android.util.Base64
import android.util.Log
import java.io.BufferedInputStream
import java.io.BufferedWriter
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import moe.shizuku.server.IRemoteProcess
import moe.shizuku.server.IShizukuService
import rikka.shizuku.Shizuku

sealed interface DexHelperState {
    data object Disconnected : DexHelperState
    data object Starting : DexHelperState
    data class Connected(val info: String) : DexHelperState
    data class Failed(val message: String) : DexHelperState
}

/**
 * Arranca [DexHelperMain] con `Shizuku.newProcess` y se comunica con él por
 * stdin/stdout.
 *
 * Se usa este camino en lugar de Shizuku.UserService porque el starter de
 * Shizuku 13.6.0 revienta en Android 17 al llamar LoadedApk.makeApplication
 * (RikkaApps/Shizuku#2800).
 */
class ShizukuHelperClient(context: Context) {

    private val appContext = context.applicationContext

    private val _state = MutableStateFlow<DexHelperState>(DexHelperState.Disconnected)
    val state: StateFlow<DexHelperState> = _state.asStateFlow()

    private var process: Process? = null
    private var reader: java.io.BufferedReader? = null
    private var writer: BufferedWriter? = null
    private var stderrThread: Thread? = null
    private val stderrRunning = AtomicBoolean(false)

    @Synchronized
    fun start(): Boolean {
        if (isAlive) return true
        if (process != null) cleanup()
        if (!Shizuku.pingBinder()) {
            _state.value = DexHelperState.Disconnected
            return false
        }

        _state.value = DexHelperState.Starting

        return runCatching {
            val binder = Shizuku.getBinder()
                ?: throw IllegalStateException("Shizuku binder no disponible")
            val service = IShizukuService.Stub.asInterface(binder)
            val apkPath = appContext.applicationInfo.sourceDir
            val command = "CLASSPATH='$apkPath' exec /system/bin/app_process /system/bin " +
                "--nice-name='androiddex-helper' dev.androiddex.core.system.DexHelperMain " +
                "--app='${appContext.packageName}'"
            Log.i(TAG, "Lanzando helper: $command")

            val remote = service.newProcess(
                arrayOf("/system/bin/sh", "-c", command),
                null,
                null,
            )
            val remoteProcess = RemoteProcess(remote)
            process = remoteProcess

            reader = remoteProcess.inputStream
                .let { BufferedInputStream(it) }
                .reader(Charsets.UTF_8)
                .buffered()

            writer = BufferedWriter(
                OutputStreamWriter(remoteProcess.outputStream, Charsets.UTF_8),
            )

            startStderrDrain(remoteProcess.errorStream)

            val ready = readLine(READY_TIMEOUT_MS)
                ?: throw IllegalStateException("El helper terminó sin enviar READY")
            if (!ready.startsWith("READY")) {
                throw IllegalStateException("Respuesta inesperada del helper: $ready")
            }
            Log.i(TAG, "Helper listo: $ready")
            _state.value = DexHelperState.Connected(ready.removePrefix("READY").trim())
            true
        }.getOrElse {
            Log.e(TAG, "No se pudo arrancar el helper", it)
            _state.value = DexHelperState.Failed(it.message ?: it.javaClass.simpleName)
            cleanup()
            false
        }
    }

    @Synchronized
    fun stop() {
        runCatching {
            writer?.let { out ->
                out.write("QUIT\n")
                out.flush()
            }
        }
        runCatching { process?.destroy() }
        cleanup()
        _state.value = DexHelperState.Disconnected
    }

    /**
     * El proceso remoto sigue vivo.
     *
     * Se usa [IRemoteProcess.alive] en lugar de [Process.isAlive]: el método
     * de Java llama a `exitValue()`, que a través de Binder no lanza
     * `IllegalThreadStateException` como espera y devolvía `false` con el
     * helper vivo. Eso hacía que el watchdog lo relanzara cada 5 s.
     */
    val isAlive: Boolean
        get() = runCatching { (process as? RemoteProcess)?.alive() == true }.getOrDefault(false)

    @Synchronized
    fun createDisplay(width: Int = 1920, height: Int = 1080, dpi: Int = 240): Int? {
        val response = command("CREATE $width $height $dpi") ?: return null
        return parseOk(response)?.trim()?.toIntOrNull()
    }

    @Synchronized
    fun resizeDisplay(width: Int, height: Int, dpi: Int): Boolean {
        val response = command("RESIZE $width $height $dpi") ?: return false
        return parseOk(response) != null
    }

    @Synchronized
    fun releaseDisplay(): Boolean {
        val response = command("RELEASE") ?: return false
        return parseOk(response) != null
    }

    @Synchronized
    fun launchApp(displayId: Int, packageName: String): Boolean {
        val response = command("LAUNCH $displayId $packageName") ?: return false
        return parseOk(response) != null
    }

    @Synchronized
    fun capturePng(): ByteArray? {
        val response = command("CAPTURE") ?: return null
        val payload = parseOk(response) ?: return null
        if (payload.isBlank()) return null
        return runCatching {
            Base64.decode(payload, Base64.DEFAULT)
        }.getOrNull()
    }

    @Synchronized
    fun info(): String? {
        val response = command("INFO") ?: return null
        return parseOk(response)
    }

    @Synchronized
    fun startStreamServer(
        port: Int = DexStreamServer.DEFAULT_PORT,
        shellComponent: ComponentName? = null,
        width: Int = 1920,
        height: Int = 1080,
        densityDpi: Int = 240,
        pin: String? = null,
    ): Boolean {
        val line = buildString {
            // Argumentos con nombre: el PIN es opcional y el orden posicional
            // hacía que el paquete del shell se interpretara como PIN.
            append("SERVE port=").append(port)
            append(" width=").append(width)
            append(" height=").append(height)
            append(" dpi=").append(densityDpi)
            if (!pin.isNullOrBlank()) append(" pin=").append(pin)
            if (shellComponent != null) {
                append(" shell_pkg=").append(shellComponent.packageName)
                append(" shell_cls=").append(shellComponent.className)
            }
        }
        val response = command(line) ?: return false
        return parseOk(response) != null
    }

    @Synchronized
    fun stopStreamServer(): Boolean {
        val response = command("SERVE_STOP") ?: return false
        return parseOk(response) != null
    }

    @Synchronized
    fun streamInfo(): String? {
        val response = command("STREAM_INFO") ?: return null
        return parseOk(response)
    }

    @Synchronized
    fun streamStats(): StreamStats? {
        val response = command("STREAM_STATS") ?: return null
        val payload = parseOk(response) ?: return null
        return StreamStatsParser.parse(payload)
    }

    @Synchronized
    fun launchOnStream(packageName: String): Boolean {
        val response = command("STREAM_LAUNCH $packageName") ?: return false
        return parseOk(response) != null
    }

    @Synchronized
    fun launchComponent(
        displayId: Int,
        component: ComponentName,
        booleanExtras: Map<String, Boolean> = emptyMap(),
    ): Boolean {
        val line = buildString {
            append("LAUNCH_COMPONENT ").append(displayId).append(' ')
            append(component.packageName).append(' ').append(component.className)
            booleanExtras.forEach { (key, value) ->
                append(' ').append(key).append('=').append(value)
            }
        }
        val response = command(line) ?: return false
        return parseOk(response) != null
    }

    @Synchronized
    fun launchComponentOnStream(
        component: ComponentName,
        booleanExtras: Map<String, Boolean> = emptyMap(),
    ): Boolean {
        val line = buildString {
            append("STREAM_LAUNCH_COMPONENT ")
            append(component.packageName).append(' ').append(component.className)
            booleanExtras.forEach { (key, value) ->
                append(' ').append(key).append('=').append(value)
            }
        }
        val response = command(line) ?: return false
        return parseOk(response) != null
    }

    /** Devuelve el volcado bruto de tareas para que la capa de ventanas lo parse. */
    @Synchronized
    fun taskDump(): String? {
        val response = command("TASKS") ?: return null
        val payload = parseOk(response) ?: return null
        return runCatching {
            String(Base64.decode(payload, Base64.NO_WRAP), Charsets.UTF_8)
        }.getOrNull()
    }

    @Synchronized
    fun closeTask(taskId: Int): Boolean {
        require(taskId > 0) { "taskId inválido" }
        return parseOk(command("TASK_CLOSE $taskId") ?: return false) != null
    }

    @Synchronized
    fun resizeTask(taskId: Int, left: Int, top: Int, right: Int, bottom: Int): Boolean {
        require(taskId > 0) { "taskId inválido" }
        require(right > left && bottom > top) { "bounds inválidos" }
        val bounds = "$left,$top,$right,$bottom"
        return parseOk(command("TASK_RESIZE $taskId $bounds") ?: return false) != null
    }

    @Synchronized
    fun streamHome(): Boolean {
        val response = command("STREAM_HOME") ?: return false
        return parseOk(response) != null
    }

    @Synchronized
    fun streamApps(): Boolean {
        val response = command("STREAM_APPS") ?: return false
        return parseOk(response) != null
    }

    @Synchronized
    fun setGlobalSetting(key: String, value: String): Boolean {
        val response = command("SET_GLOBAL $key $value") ?: return false
        return parseOk(response) != null
    }

    private fun startStderrDrain(stream: InputStream?) {
        if (stream == null) return
        stderrRunning.set(true)
        stderrThread = Thread({
            runCatching {
                stream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.forEach { line ->
                        if (line.isNotBlank()) Log.i(TAG, "stderr: $line")
                    }
                }
            }
            stderrRunning.set(false)
        }, "AndroidDex-Helper-Stderr").apply {
            isDaemon = true
            start()
        }
    }

    private fun command(line: String): String? {
        val out = writer ?: return null
        return runCatching {
            out.write(line)
            out.write("\n")
            out.flush()
            val response = readLine()
            if (response == null) {
                Log.w(TAG, "El helper cerró la conexión tras: $line")
                cleanup()
                _state.value = DexHelperState.Failed("El helper terminó")
            }
            response
        }.getOrElse {
            Log.e(TAG, "Fallo enviando '$line'", it)
            cleanup()
            _state.value = DexHelperState.Failed(it.message ?: "error de E/S")
            null
        }
    }

    /**
     * Lee una respuesta con límite de tiempo. Si el helper no contesta, se
     * cierra el proceso para no dejar el hilo bloqueado para siempre.
     */
    private fun readLine(timeoutMs: Long = COMMAND_TIMEOUT_MS): String? {
        val input = reader ?: return null
        var result: String? = null
        var failure: Throwable? = null
        val thread = Thread({
            try {
                result = input.readLine()
            } catch (t: Throwable) {
                failure = t
            }
        }, "AndroidDex-Helper-Read").apply {
            isDaemon = true
            start()
        }
        thread.join(timeoutMs)
        failure?.let { throw it }
        if (thread.isAlive) {
            throw java.io.IOException(
                "El helper no respondió en ${timeoutMs / 1000} s",
            )
        }
        return result
    }

    private fun parseOk(response: String): String? {
        if (!response.startsWith("OK")) {
            Log.w(TAG, "Respuesta de error: $response")
            return null
        }
        return response.removePrefix("OK").trim()
    }

    private fun cleanup() {
        runCatching { reader?.close() }
        runCatching { writer?.close() }
        runCatching { process?.destroy() }
        reader = null
        writer = null
        process = null
        stderrThread = null
    }

    /**
     * Envoltorio mínimo sobre IRemoteProcess para no depender de la clase
     * interna ShizukuRemoteProcess (que no es pública).
     */
    private class RemoteProcess(private val remote: IRemoteProcess) : Process() {
        private val stdin: OutputStream by lazy {
            android.os.ParcelFileDescriptor.AutoCloseOutputStream(remote.outputStream)
        }
        private val stdout: InputStream by lazy {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(remote.inputStream)
        }
        private val stderr: InputStream by lazy {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(remote.errorStream)
        }

        override fun getOutputStream(): OutputStream = stdin
        override fun getInputStream(): InputStream = stdout
        override fun getErrorStream(): InputStream = stderr
        override fun waitFor(): Int = remote.waitFor()
        override fun exitValue(): Int = remote.exitValue()

        fun alive(): Boolean = runCatching { remote.alive() }.getOrDefault(false)
        override fun destroy() {
            runCatching { remote.destroy() }
        }
    }

    companion object {
        private const val TAG = "AndroidDexHelperClient"
        private const val READY_TIMEOUT_MS = 20_000L
        private const val COMMAND_TIMEOUT_MS = 30_000L
    }
}
