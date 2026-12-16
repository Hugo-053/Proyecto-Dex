package dev.androiddex.core.system

import android.content.Context
import android.util.Base64
import android.util.Log
import androidx.annotation.Keep
import java.io.BufferedReader
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.PrintStream

/**
 * Proceso auxiliar que se ejecuta con uid de shell.
 *
 * No depende de Shizuku.UserService: la app lo arranca con
 * `Shizuku.newProcess` y habla con él por stdin/stdout. Así se evita el fallo
 * de LoadedApk.makeApplication que sufre Shizuku 13.6.0 en Android 17
 * (RikkaApps/Shizuku#2800).
 *
 * Uso:
 *   CLASSPATH=<apk> app_process /system/bin \
 *       dev.androiddex.core.system.DexHelperMain
 */
@Keep
object DexHelperMain {

    private const val TAG = "AndroidDexHelper"

    @JvmStatic
    @Keep
    fun main(args: Array<String>) {
        if (android.os.Looper.getMainLooper() == null) {
            android.os.Looper.prepareMainLooper()
        }
        val output = PrintStream(FileOutputStream(FileDescriptor.out), true, "UTF-8")
        val appPackage = args.firstOrNull { it.startsWith("--app=") }
            ?.substringAfter('=')
            ?.takeIf { it.isNotBlank() }
            ?: "dev.androiddex.app"
        val context = runCatching { systemContext() }.getOrElse {
            Log.e(TAG, "No se pudo crear el contexto de sistema", it)
            output.println("ERR contexto: ${it.message}")
            return
        }
        val session = runCatching {
            VirtualDisplaySession(context, TAG)
        }.getOrElse {
            Log.e(TAG, "No se pudo crear la sesión de display", it)
            output.println("ERR contexto: ${it.message}")
            return
        }

        output.println("READY uid=${android.os.Process.myUid()} pid=${android.os.Process.myPid()} sdk=${android.os.Build.VERSION.SDK_INT}")

        val reader = BufferedReader(InputStreamReader(System.`in`, Charsets.UTF_8))
        val input = DexInputInjector(TAG)
        var streamServer: DexStreamServer? = null
        var shellPackage: String? = null
        var shellClass: String? = null
        try {
            while (true) {
                val line = reader.readLine() ?: break
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue

                val command = trimmed.substringBefore(' ')
                val rest = trimmed.substringAfter(' ', "").trim()
                val response = when (command.uppercase()) {
                    "PING" -> "OK uid=${android.os.Process.myUid()} pid=${android.os.Process.myPid()} " +
                        "display=${session.displayId}"

                    "CREATE" -> {
                        val parts = rest.split(' ')
                        if (parts.size < 3) {
                            "ERR uso: CREATE <ancho> <alto> <dpi>"
                        } else {
                            runCatching {
                                val id = session.create(
                                    name = "Android-Dex",
                                    widthPx = parts[0].toInt(),
                                    heightPx = parts[1].toInt(),
                                    densityDpi = parts[2].toInt(),
                                )
                                "OK $id"
                            }.getOrElse { "ERR ${it.message}" }
                        }
                    }

                    "RESIZE" -> {
                        val parts = rest.split(' ')
                        if (parts.size < 3) {
                            "ERR uso: RESIZE <ancho> <alto> <dpi>"
                        } else {
                            runCatching {
                                session.resize(parts[0].toInt(), parts[1].toInt(), parts[2].toInt())
                                "OK"
                            }.getOrElse { "ERR ${it.message}" }
                        }
                    }

                    "RELEASE" -> runCatching {
                        session.release()
                        "OK"
                    }.getOrElse { "ERR ${it.message}" }

                    "LAUNCH" -> {
                        val parts = rest.split(' ')
                        if (parts.size < 2) {
                            "ERR uso: LAUNCH <displayId> <paquete>"
                        } else {
                            runCatching {
                                val ok = session.launchApp(parts[0].toInt(), parts[1])
                                if (ok) "OK" else "ERR no se pudo lanzar ${parts[1]}"
                            }.getOrElse { "ERR ${it.message}" }
                        }
                    }

                    "LAUNCH_COMPONENT" -> {
                        val parts = rest.split(' ').filter { it.isNotBlank() }
                        if (parts.size < 3) {
                            "ERR uso: LAUNCH_COMPONENT <displayId> <paquete> <clase> [clave=valor]"
                        } else {
                            runCatching {
                                val ok = session.launchComponent(
                                    parts[0].toInt(),
                                    parts[1],
                                    parts[2],
                                    parseBooleanExtras(parts.drop(3)),
                                )
                                if (ok) "OK" else "ERR no se pudo lanzar ${parts[1]}"
                            }.getOrElse { "ERR ${it.message}" }
                        }
                    }

                    "CAPTURE" -> runCatching {
                        val png = session.capturePng()
                        if (png == null) {
                            "ERR sin frame"
                        } else {
                            "OK " + Base64.encodeToString(png, Base64.NO_WRAP)
                        }
                    }.getOrElse { "ERR ${it.message}" }

                    "TAP" -> {
                        val parts = rest.split(' ')
                        if (parts.size < 3) {
                            "ERR uso: TAP <displayId> <x> <y>"
                        } else {
                            val ok = input.tap(
                                parts[0].toIntOrNull() ?: -1,
                                parts[1].toFloatOrNull() ?: 0f,
                                parts[2].toFloatOrNull() ?: 0f,
                            )
                            if (ok) "OK" else "ERR no se pudo inyectar el tap"
                        }
                    }

                    "SWIPE" -> {
                        val parts = rest.split(' ')
                        if (parts.size < 5) {
                            "ERR uso: SWIPE <displayId> <x1> <y1> <x2> <y2> [ms]"
                        } else {
                            val ok = input.swipe(
                                parts[0].toIntOrNull() ?: -1,
                                parts[1].toFloatOrNull() ?: 0f,
                                parts[2].toFloatOrNull() ?: 0f,
                                parts[3].toFloatOrNull() ?: 0f,
                                parts[4].toFloatOrNull() ?: 0f,
                                parts.getOrNull(5)?.toLongOrNull() ?: 200L,
                            )
                            if (ok) "OK" else "ERR no se pudo inyectar el swipe"
                        }
                    }

                    "KEY" -> {
                        val parts = rest.split(' ')
                        if (parts.size < 2) {
                            "ERR uso: KEY <displayId> <keycode>"
                        } else {
                            val keyCode = keyCodeOf(parts[1])
                            if (keyCode == null) {
                                "ERR keycode desconocido: ${parts[1]}"
                            } else {
                                val ok = input.key(parts[0].toIntOrNull() ?: -1, keyCode)
                                if (ok) "OK" else "ERR no se pudo inyectar la tecla"
                            }
                        }
                    }

                    "TEXT" -> {
                        val displayId = rest.substringBefore(' ').toIntOrNull()
                        val text = rest.substringAfter(' ', "").trim()
                        if (displayId == null || text.isEmpty()) {
                            "ERR uso: TEXT <displayId> <texto>"
                        } else {
                            val ok = input.text(displayId, text)
                            if (ok) "OK" else "ERR no se pudo inyectar el texto"
                        }
                    }

                    "TASKS" -> runCatching {
                        val dump = execOutput("dumpsys activity activities")
                        "OK " + Base64.encodeToString(dump.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                    }.getOrElse { "ERR ${it.message}" }

                    "TASK_CLOSE" -> {
                        val taskId = rest.toIntOrNull()
                        if (taskId == null || taskId <= 0) {
                            "ERR uso: TASK_CLOSE <taskId>"
                        } else {
                            // `am task remove` no existe en API 29–37; el
                            // subcomando vigente para cerrar una tarea es
                            // `am stack remove` (el id de una tarea raíz
                            // coincide con el de su stack).
                            exec("am stack remove $taskId")
                        }
                    }

                    "TASK_RESIZE" -> {
                        val parts = rest.split(' ', limit = 2)
                        if (parts.size < 2 || parts[0].toIntOrNull()?.let { it <= 0 } != false) {
                            "ERR uso: TASK_RESIZE <taskId> <left>,<top>,<right>,<bottom>"
                        } else {
                            val taskId = parts[0].toInt()
                            val bounds = parts[1]
                            val values = bounds.split(',').mapNotNull { it.toIntOrNull() }
                            if (values.size != 4 || values[2] <= values[0] || values[3] <= values[1]) {
                                "ERR bounds inválidos"
                            } else {
                                exec("am task resize $taskId $bounds")
                            }
                        }
                    }

                    "SET_GLOBAL" -> {
                        val parts = rest.split(' ', limit = 2)
                        if (parts.size < 2) {
                            "ERR uso: SET_GLOBAL <clave> <valor>"
                        } else {
                            exec("settings put global ${shellQuote(parts[0])} ${shellQuote(parts[1])}")
                        }
                    }

                    "GET_GLOBAL" -> if (rest.isEmpty()) {
                        "ERR uso: GET_GLOBAL <clave>"
                    } else {
                        exec("settings get global ${shellQuote(rest)}")
                    }

                    "GET_PROP" -> if (rest.isEmpty()) {
                        "ERR uso: GET_PROP <clave>"
                    } else {
                        exec("getprop ${shellQuote(rest)}")
                    }

                    "SERVE" -> {
                        val tokens = rest.split(' ').filter { it.isNotBlank() }
                        val named = tokens.filter { it.contains('=') }
                            .associate { it.substringBefore('=') to it.substringAfter('=') }
                        val positional = tokens.filterNot { it.contains('=') }
                        val requestedPort = named["port"]?.toIntOrNull()
                            ?: positional.getOrNull(0)?.toIntOrNull()
                            ?: DexStreamServer.DEFAULT_PORT
                        val requestedPin = (named["pin"] ?: positional.getOrNull(1))
                            ?.takeIf { it.length >= 4 }
                        val requestedShellPackage = named["shell_pkg"] ?: positional.getOrNull(2)
                        val requestedShellClass = named["shell_cls"] ?: positional.getOrNull(3)
                        val requestedWidth = named["width"]?.toIntOrNull() ?: 1920
                        val requestedHeight = named["height"]?.toIntOrNull() ?: 1080
                        val requestedDpi = named["dpi"]?.toIntOrNull() ?: 240
                        if (streamServer?.isRunning == true) {
                            "OK ${streamServer.listenPort}"
                        } else {
                            runCatching {
                                val page = loadReceiverPage(context, appPackage)
                                val server = DexStreamServer(
                                    baseContext = context,
                                    page = page,
                                    port = requestedPort,
                                    width = requestedWidth,
                                    height = requestedHeight,
                                    densityDpi = requestedDpi,
                                    pinOverride = requestedPin,
                                    shellPackage = requestedShellPackage,
                                    shellClass = requestedShellClass,
                                )
                                if (server.start()) {
                                    streamServer = server
                                    shellPackage = requestedShellPackage
                                    shellClass = requestedShellClass
                                    // El receptor debe encontrar un escritorio, no
                                    // una pantalla negra, en cuanto se conecta.
                                    if (requestedShellPackage != null &&
                                        requestedShellClass != null &&
                                        server.displayId >= 0
                                    ) {
                                        runCatching {
                                            session.launchComponent(
                                                server.displayId,
                                                requestedShellPackage,
                                                requestedShellClass,
                                            )
                                        }.onFailure {
                                            Log.w(TAG, "No se pudo lanzar el shell de escritorio", it)
                                        }
                                    }
                                    "OK $requestedPort"
                                } else {
                                    "ERR no se pudo abrir el puerto $requestedPort"
                                }
                            }.getOrElse {
                                Log.e(TAG, "No se pudo iniciar el servidor de streaming", it)
                                "ERR ${it.message}"
                            }
                        }
                    }

                    "STREAM_INFO" -> {
                        val server = streamServer
                        if (server == null || !server.isRunning) {
                            "ERR streaming no iniciado"
                        } else {
                            "OK display=${server.displayId} port=${server.listenPort} " +
                                "scheme=${server.scheme} pin=${server.accessPin}"
                        }
                    }

                    "STREAM_STATS" -> {
                        val server = streamServer
                        when {
                            server == null || !server.isRunning -> "ERR streaming no iniciado"
                            else -> runCatching {
                                "OK " + server.statsLine()
                            }.getOrElse { "ERR ${it.message}" }
                        }
                    }

                    "STREAM_LAUNCH" -> {
                        val server = streamServer
                        when {
                            server == null || !server.isRunning -> "ERR streaming no iniciado"
                            rest.isEmpty() -> "ERR uso: STREAM_LAUNCH <paquete>"
                            else -> runCatching {
                                val displayId = server.displayId
                                if (displayId < 0) {
                                    "ERR display aún no disponible"
                                } else {
                                    val ok = session.launchApp(displayId, rest)
                                    server.requestKeyFrame()
                                    if (ok) "OK $displayId" else "ERR no se pudo lanzar $rest"
                                }
                            }.getOrElse { "ERR ${it.message}" }
                        }
                    }

                    "STREAM_LAUNCH_COMPONENT" -> {
                        val parts = rest.split(' ').filter { it.isNotBlank() }
                        val server = streamServer
                        when {
                            server == null || !server.isRunning -> "ERR streaming no iniciado"
                            parts.size < 2 ->
                                "ERR uso: STREAM_LAUNCH_COMPONENT <paquete> <clase> [clave=valor]"

                            server.displayId < 0 -> "ERR display aún no disponible"
                            else -> runCatching {
                                val displayId = server.displayId
                                val ok = session.launchComponent(
                                    displayId,
                                    parts[0],
                                    parts[1],
                                    parseBooleanExtras(parts.drop(2)),
                                )
                                server.requestKeyFrame()
                                if (ok) "OK $displayId" else "ERR no se pudo lanzar ${parts[0]}"
                            }.getOrElse { "ERR ${it.message}" }
                        }
                    }

                    "STREAM_HOME" -> {
                        val server = streamServer
                        val displayId = server?.displayId ?: -1
                        val shellPkg = shellPackage
                        val shellCls = shellClass
                        when {
                            server == null || !server.isRunning -> "ERR streaming no iniciado"
                            displayId < 0 -> "ERR display aún no disponible"
                            shellPkg != null && shellCls != null -> runCatching {
                                val ok = session.launchComponent(displayId, shellPkg, shellCls)
                                server.requestKeyFrame()
                                if (ok) "OK $displayId" else "ERR no se pudo abrir el escritorio"
                            }.getOrElse { "ERR ${it.message}" }

                            else -> {
                                val ok = input.key(displayId, android.view.KeyEvent.KEYCODE_HOME)
                                if (ok) "OK $displayId" else "ERR no se pudo inyectar HOME"
                            }
                        }
                    }

                    "STREAM_APPS" -> {
                        val server = streamServer
                        val displayId = server?.displayId ?: -1
                        val shellPkg = shellPackage
                        val shellCls = shellClass
                        when {
                            server == null || !server.isRunning -> "ERR streaming no iniciado"
                            displayId < 0 -> "ERR display aún no disponible"
                            shellPkg != null && shellCls != null -> runCatching {
                                val ok = session.launchComponent(
                                    displayId,
                                    shellPkg,
                                    shellCls,
                                    mapOf(DexDesktopContract.EXTRA_OPEN_DRAWER to true),
                                )
                                server.requestKeyFrame()
                                if (ok) "OK $displayId" else "ERR no se pudo abrir el cajón de apps"
                            }.getOrElse { "ERR ${it.message}" }

                            else -> "ERR el shell de escritorio no está configurado"
                        }
                    }

                    "SERVE_STOP" -> {
                        runCatching { streamServer?.stop() }
                        streamServer = null
                        "OK"
                    }

                    "INFO" -> "OK uid=${android.os.Process.myUid()} pid=${android.os.Process.myPid()} " +
                        "display=${session.displayId} size=${session.displayWidth}x${session.displayHeight} " +
                        "input=${input.isAvailable}"

                    "QUIT" -> {
                        output.println("OK adiós")
                        break
                    }

                    else -> "ERR comando desconocido: $command"
                }
                output.println(response.replace('\n', ' ').replace('\r', ' '))
            }
        } finally {
            runCatching { streamServer?.stop() }
            runCatching { session.release() }
            Log.i(TAG, "helper terminado")
        }
    }

    private fun loadReceiverPage(context: Context, appPackage: String): ByteArray =
        runCatching {
            context.createPackageContext(appPackage, Context.CONTEXT_IGNORE_SECURITY)
                .assets.open("receiver.html")
                .use { it.readBytes() }
        }.onFailure {
            Log.e(TAG, "No se pudo cargar receiver.html de $appPackage", it)
        }.getOrElse {
            (
                "<!doctype html><meta charset=\"utf-8\"><title>Android-Dex</title>" +
                    "<h1>Android-Dex</h1><p>No se pudo cargar la página del receptor.</p>"
                ).toByteArray()
        }

    private fun keyCodeOf(value: String): Int? {
        value.toIntOrNull()?.let { return it }
        val name = if (value.startsWith("KEYCODE_")) value else "KEYCODE_$value"
        return runCatching {
            Class.forName("android.view.KeyEvent")
                .getMethod("keyCodeFromString", String::class.java)
                .invoke(null, name) as Int
        }.getOrNull()?.takeIf { it != 0 }
    }

    private fun exec(command: String): String = runCatching {
        val text = execOutput(command)
        "OK ${text.trim()}"
    }.getOrElse { "ERR ${it.message}" }

    private fun execOutput(command: String): String {
        val process = ProcessBuilder("/system/bin/sh", "-c", command)
            .redirectErrorStream(true)
            .start()
        val text = process.inputStream.bufferedReader().use { it.readText() }
        val exit = process.waitFor()
        if (exit != 0) error("exit=$exit ${text.trim()}")
        return text
    }

    private fun shellQuote(value: String): String =
        "'" + value.replace("'", "'\\''") + "'"

    private fun parseBooleanExtras(tokens: List<String>): Map<String, Boolean> =
        tokens.mapNotNull { token ->
            val key = token.substringBefore('=', "").takeIf { it.isNotBlank() }
            val value = token.substringAfter('=', "").toBooleanStrictOrNull()
            if (key != null && value != null) key to value else null
        }.toMap()

    private fun systemContext(): Context {
        val activityThreadClass = Class.forName("android.app.ActivityThread")
        val activityThread = activityThreadClass
            .getMethod("systemMain")
            .invoke(null)
        return activityThreadClass
            .getMethod("getSystemContext")
            .invoke(activityThread) as Context
    }
}
