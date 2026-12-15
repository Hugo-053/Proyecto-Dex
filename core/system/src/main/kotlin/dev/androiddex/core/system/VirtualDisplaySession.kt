package dev.androiddex.core.system

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import java.io.ByteArrayOutputStream

/**
 * Crea y controla un display virtual desde un proceso con uid de shell.
 *
 * La usa [DexHelperMain], el proceso auxiliar lanzado con Shizuku.newProcess.
 */
class VirtualDisplaySession(
    private val baseContext: Context,
    private val tag: String = "AndroidDexDisplay",
) {

    private val shellContext: Context by lazy {
        // scrcpy atribuye sus displays al paquete "com.android.shell"; sin esa
        // atribución HyperOS rechaza la creación del display.
        runCatching {
            baseContext.createPackageContext("com.android.shell", Context.CONTEXT_IGNORE_SECURITY)
        }.onSuccess {
            Log.i(tag, "Contexto de shell: ${it.packageName}")
        }.onFailure {
            Log.w(tag, "createPackageContext(com.android.shell) falló; usando ${baseContext.packageName}", it)
        }.getOrElse { baseContext }
    }

    private val captureLock = Any()
    private var latestImage: Image? = null

    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null

    var displayWidth = 0
        private set
    var displayHeight = 0
        private set

    val displayId: Int
        @Synchronized get() = virtualDisplay?.display?.displayId ?: -1

    @Synchronized
    fun create(
        name: String,
        widthPx: Int,
        heightPx: Int,
        densityDpi: Int,
        flags: Int = 0,
    ): Int {
        releaseLocked()
        require(widthPx > 0 && heightPx > 0 && densityDpi > 0) {
            "Dimensiones inválidas: ${widthPx}x$heightPx @ $densityDpi dpi"
        }

        val reader = ImageReader.newInstance(widthPx, heightPx, PixelFormat.RGBA_8888, 4)
        val thread = startCaptureThread(reader)

        val display = try {
            ShellDisplays.create(
                baseContext = baseContext,
                name = name,
                widthPx = widthPx,
                heightPx = heightPx,
                densityDpi = densityDpi,
                surface = reader.surface,
                tag = tag,
                extraFlags = flags,
            )
        } catch (t: Throwable) {
            reader.close()
            thread.quitSafely()
            throw t
        }

        virtualDisplay = display
        imageReader = reader
        captureThread = thread
        displayWidth = widthPx
        displayHeight = heightPx

        val id = display.display.displayId
        return id
    }

    @Synchronized
    fun resize(widthPx: Int, heightPx: Int, densityDpi: Int) {
        val display = virtualDisplay ?: error("No hay display virtual activo")
        require(widthPx > 0 && heightPx > 0 && densityDpi > 0) {
            "Dimensiones inválidas: ${widthPx}x$heightPx @ $densityDpi dpi"
        }
        val oldReader = imageReader ?: error("No hay ImageReader activo")
        val oldThread = captureThread

        // ImageReader no es redimensionable: se reemplaza por uno nuevo y se
        // engancha su Surface al VirtualDisplay existente. Además hay que
        // cambiar el tamaño lógico del display; si no, el contenido sigue
        // renderizándose a la resolución anterior.
        val newReader = ImageReader.newInstance(widthPx, heightPx, PixelFormat.RGBA_8888, 4)
        val newThread = startCaptureThread(newReader)
        display.resize(widthPx, heightPx, densityDpi)
        display.setSurface(newReader.surface)

        oldReader.setOnImageAvailableListener(null, null)
        synchronized(captureLock) {
            latestImage?.close()
            latestImage = null
        }
        oldReader.close()
        oldThread?.quitSafely()

        imageReader = newReader
        captureThread = newThread
        displayWidth = widthPx
        displayHeight = heightPx
        Log.i(tag, "Display virtual redimensionado a ${widthPx}x$heightPx @ $densityDpi dpi")
    }

    @Synchronized
    fun release() {
        releaseLocked()
    }

    fun captureBitmap(): Bitmap? {
        synchronized(captureLock) {
            val image = latestImage ?: return null
            val width = image.width
            val height = image.height
            val plane = image.planes.firstOrNull() ?: return null
            val buffer = plane.buffer
            buffer.rewind()
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * width
            val paddedWidth = width + rowPadding / pixelStride
            val padded = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888)
            padded.copyPixelsFromBuffer(buffer)
            return if (paddedWidth != width) {
                Bitmap.createBitmap(padded, 0, 0, width, height).also { padded.recycle() }
            } else {
                padded
            }
        }
    }

    fun capturePng(): ByteArray? {
        val bitmap = captureBitmap() ?: return null
        return try {
            ByteArrayOutputStream().use { output ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
                output.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
    }

    fun launchApp(displayId: Int, packageName: String): Boolean {
        val intent = try {
            shellContext.packageManager.getLaunchIntentForPackage(packageName)
        } catch (t: Throwable) {
            Log.w(tag, "No se pudo resolver $packageName", t)
            null
        } ?: return false
        return startOnDisplay(displayId, intent, packageName)
    }

    fun launchComponent(
        displayId: Int,
        packageName: String,
        className: String,
        booleanExtras: Map<String, Boolean> = emptyMap(),
    ): Boolean {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(packageName, className))
        return startOnDisplay(displayId, intent, packageName, booleanExtras)
    }

    private fun startOnDisplay(
        displayId: Int,
        intent: Intent,
        packageName: String,
        booleanExtras: Map<String, Boolean> = emptyMap(),
    ): Boolean {
        val component = intent.component
        if (component == null) {
            Log.w(tag, "El intent de $packageName no tiene componente")
            return false
        }
        // No usamos startActivity desde Java: el contexto de sistema pertenece
        // al paquete "android" y ActivityTaskManager rechaza el arranque con
        // "package=android does not belong to uid=2000". `am` sí se ejecuta
        // con la identidad de com.android.shell y admite --display.
        val command = mutableListOf(
            "/system/bin/am", "start",
            "--display", displayId.toString(),
            "-f", "0x10000000", // FLAG_ACTIVITY_NEW_TASK
            "-n", component.flattenToShortString(),
            // El shell no puede confiar en defaultDisplay: en un proceso con
            // actividad en un display secundario puede seguir devolviendo 0.
            "--ei", DexDesktopContract.EXTRA_DISPLAY_ID, displayId.toString(),
        )
        intent.action?.let { command += listOf("-a", it) }
        intent.categories?.forEach { command += listOf("-c", it) }
        booleanExtras.forEach { (key, value) ->
            command += listOf("--ez", key, value.toString())
        }

        return runCatching {
            val process = ProcessBuilder(command)
                .redirectErrorStream(true)
                .start()
            val text = process.inputStream.bufferedReader().use { it.readText() }
            val exit = process.waitFor()
            val ok = exit == 0 && !text.contains("Error", ignoreCase = true) &&
                !text.contains("Exception", ignoreCase = true)
            if (!ok) {
                Log.w(tag, "am start falló para $packageName (exit=$exit): $text")
            }
            ok
        }.getOrElse {
            Log.w(tag, "am start falló para $packageName", it)
            false
        }
    }

    private fun startCaptureThread(reader: ImageReader): HandlerThread {
        val thread = HandlerThread("AndroidDex-Capture").apply { start() }
        reader.setOnImageAvailableListener({ source ->
            val image = try {
                source.acquireLatestImage()
            } catch (t: Throwable) {
                Log.w(tag, "No se pudo adquirir el frame", t)
                null
            } ?: return@setOnImageAvailableListener
            synchronized(captureLock) {
                latestImage?.close()
                latestImage = image
            }
        }, Handler(thread.looper))
        return thread
    }

    private fun releaseLocked() {
        imageReader?.setOnImageAvailableListener(null, null)
        imageReader?.close()
        imageReader = null
        captureThread?.quitSafely()
        captureThread = null
        synchronized(captureLock) {
            latestImage?.close()
            latestImage = null
        }
        virtualDisplay?.release()
        virtualDisplay = null
        displayWidth = 0
        displayHeight = 0
    }
}
