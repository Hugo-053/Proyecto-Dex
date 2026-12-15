package dev.androiddex.core.system

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Build
import android.util.Log
import android.view.Surface

/**
 * Creación de displays virtuales desde un proceso con uid de shell.
 *
 * scrcpy atribuye sus displays al paquete "com.android.shell"; sin esa
 * atribución HyperOS rechaza la creación. Se comparte esta lógica entre el
 * display de captura ([VirtualDisplaySession]) y el de streaming
 * ([H264StreamEncoder]).
 */
internal object ShellDisplays {

    fun shellContext(baseContext: Context, tag: String): Context =
        runCatching {
            baseContext.createPackageContext("com.android.shell", Context.CONTEXT_IGNORE_SECURITY)
        }.onSuccess {
            Log.i(tag, "Contexto de shell: ${it.packageName}")
        }.onFailure {
            Log.w(tag, "createPackageContext(com.android.shell) falló; usando ${baseContext.packageName}", it)
        }.getOrElse { baseContext }

    fun create(
        baseContext: Context,
        name: String,
        widthPx: Int,
        heightPx: Int,
        densityDpi: Int,
        surface: Surface,
        tag: String,
        extraFlags: Int = 0,
    ): VirtualDisplay {
        val context = shellContext(baseContext, tag)
        val displayManager = context.getSystemService(DisplayManager::class.java)
            ?: error("DisplayManager no disponible")
        val display = displayManager.createVirtualDisplay(
            name,
            widthPx,
            heightPx,
            densityDpi,
            surface,
            defaultFlags() or extraFlags,
        ) ?: error("DisplayManager devolvió null")
        Log.i(tag, "Display virtual creado: id=${display.display.displayId} ${widthPx}x$heightPx @ $densityDpi dpi")
        return display
    }

    fun defaultFlags(): Int {
        var flags = FLAG_PUBLIC or
            FLAG_PRESENTATION or
            FLAG_OWN_CONTENT_ONLY or
            FLAG_SUPPORTS_TOUCH or
            FLAG_ROTATES_WITH_CONTENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            flags = flags or
                FLAG_TRUSTED or
                FLAG_OWN_DISPLAY_GROUP or
                FLAG_ALWAYS_UNLOCKED or
                FLAG_TOUCH_FEEDBACK_DISABLED
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            flags = flags or FLAG_OWN_FOCUS or FLAG_DEVICE_DISPLAY_GROUP
        }
        return flags
    }

    // Valores internos de android.hardware.display.DisplayManager que no
    // están expuestos en el SDK público.
    private const val FLAG_PUBLIC = 1 shl 0
    private const val FLAG_PRESENTATION = 1 shl 1
    private const val FLAG_OWN_CONTENT_ONLY = 1 shl 3
    private const val FLAG_SUPPORTS_TOUCH = 1 shl 6
    private const val FLAG_ROTATES_WITH_CONTENT = 1 shl 7
    private const val FLAG_TRUSTED = 1 shl 10
    private const val FLAG_OWN_DISPLAY_GROUP = 1 shl 11
    private const val FLAG_ALWAYS_UNLOCKED = 1 shl 12
    private const val FLAG_TOUCH_FEEDBACK_DISABLED = 1 shl 13
    private const val FLAG_OWN_FOCUS = 1 shl 14
    private const val FLAG_DEVICE_DISPLAY_GROUP = 1 shl 15
}
