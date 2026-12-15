package dev.androiddex.core.system

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

enum class ShizukuStatus {
    NOT_RUNNING,
    PERMISSION_REQUIRED,
    READY,
    ERROR,
}

/**
 * Punto único de comprobación y solicitud de permisos de Shizuku.
 */
object ShizukuBridge {

    const val PERMISSION_REQUEST_CODE = 1001

    fun status(): ShizukuStatus = runCatching {
        when {
            !Shizuku.pingBinder() -> ShizukuStatus.NOT_RUNNING
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED ->
                ShizukuStatus.READY

            else -> ShizukuStatus.PERMISSION_REQUIRED
        }
    }.getOrDefault(ShizukuStatus.ERROR)

    /**
     * Lanza la solicitud de permiso de Shizuku.
     *
     * Devuelve false si el binder no está vivo o si la versión de Shizuku es
     * anterior a la 11 (en ese caso el permiso se concede desde ADB).
     */
    fun requestPermission(): Boolean = runCatching {
        if (Shizuku.isPreV11()) return@runCatching false
        Shizuku.requestPermission(PERMISSION_REQUEST_CODE)
        true
    }.getOrDefault(false)

    fun addPermissionResultListener(listener: Shizuku.OnRequestPermissionResultListener) {
        runCatching { Shizuku.addRequestPermissionResultListener(listener) }
    }

    fun removePermissionResultListener(listener: Shizuku.OnRequestPermissionResultListener) {
        runCatching { Shizuku.removeRequestPermissionResultListener(listener) }
    }
}
