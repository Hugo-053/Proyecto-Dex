package dev.androiddex.core.system

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Process
import android.util.Log

/**
 * Portapapeles del sistema usado por el helper con uid de shell.
 *
 * `Context.getSystemService` devuelve un [ClipboardManager] atribuido al
 * paquete "android". AppOps rechaza esa atribución porque no pertenece al uid
 * 2000, así que se construye el manager con un [ContextWrapper] que declara el
 * paquete real del uid shell (`com.android.shell` en AOSP y en la mayoría de
 * ROMs). Ese paquete tiene `READ_CLIPBOARD_IN_BACKGROUND`, por lo que el
 * helper puede leer lo que el usuario copió en otra app sin pedir permiso.
 *
 * Verificado en emulador API 37 con uid 2000: escritura y lectura correctas.
 */
internal class SystemClipboard(
    context: Context,
    private val tag: String = "AndroidDexClipboard",
) {

    private val callerPackage = resolveShellPackage(context)
    private val wrappedContext = object : ContextWrapper(context) {
        override fun getOpPackageName(): String = callerPackage
    }

    private val manager: ClipboardManager? = runCatching {
        // Constructor público en el framework pero oculto en el SDK.
        val constructor = ClipboardManager::class.java.getDeclaredConstructor(
            Context::class.java,
            Handler::class.java,
        )
        constructor.isAccessible = true
        constructor.newInstance(wrappedContext, null)
    }.recoverCatching {
        Log.w(tag, "No se pudo crear el ClipboardManager de shell; usando el del sistema", it)
        context.getSystemService(ClipboardManager::class.java)
    }.getOrNull()

    val isAvailable: Boolean get() = manager != null

    fun setText(text: String): Result<Unit> {
        val clipboard = manager
            ?: return Result.failure(IllegalStateException("Portapapeles no disponible"))
        return runCatching {
            clipboard.setPrimaryClip(
                ClipData.newPlainText(LABEL, text.take(MAX_TEXT_LENGTH)),
            )
        }.onFailure {
            Log.w(tag, "No se pudo escribir en el portapapeles", it)
        }
    }

    /**
     * Devuelve `Success(null)` si el portapapeles está vacío o no contiene
     * texto, y `Failure` si Android denegó la lectura.
     */
    fun readText(): Result<String?> {
        val clipboard = manager
            ?: return Result.failure(IllegalStateException("Portapapeles no disponible"))
        return runCatching {
            val clip = clipboard.primaryClip ?: return@runCatching null
            if (clip.itemCount == 0) return@runCatching null
            clip.getItemAt(0).coerceToText(wrappedContext)
                ?.toString()
                ?.take(MAX_TEXT_LENGTH)
                ?.takeIf { it.isNotEmpty() }
        }.onFailure {
            Log.w(tag, "No se pudo leer el portapapeles", it)
        }
    }

    private fun resolveShellPackage(context: Context): String {
        val uid = Process.myUid()
        val packages = runCatching {
            context.packageManager.getPackagesForUid(uid)?.toList()
        }.getOrNull().orEmpty()
        return packages.firstOrNull { it == AOSP_SHELL_PACKAGE }
            ?: packages.firstOrNull()
            ?: AOSP_SHELL_PACKAGE
    }

    companion object {
        /** Límite defensivo para no enviar frames WebSocket gigantes. */
        const val MAX_TEXT_LENGTH = 100_000

        private const val LABEL = "Android-Dex"
        private const val AOSP_SHELL_PACKAGE = "com.android.shell"
    }
}
