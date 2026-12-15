package dev.androiddex.core.system

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

/**
 * Contrato entre la capa de sistema y los componentes de la app que no puede
 * referenciar directamente (el módulo `:app` depende de este módulo, no al
 * revés).
 */
object DexDesktopContract {

    /** Extra booleano que abre el cajón de apps del shell de escritorio. */
    const val EXTRA_OPEN_DRAWER = "open_drawer"

    /**
     * Display en el que se lanzó el shell.
     *
     * `WindowManager.defaultDisplay` puede devolver el display 0 aunque la
     * Activity viva en un display virtual; el lanzador sí conoce el id y lo
     * pasa explícitamente.
     */
    const val EXTRA_DISPLAY_ID = "dev.androiddex.extra.DISPLAY_ID"

    /** Clase del servicio en primer plano que mantiene viva la sesión. */
    const val SESSION_SERVICE_CLASS = "dev.androiddex.app.DexSessionService"

    /** Acción de la notificación para detener la sesión. */
    const val ACTION_STOP_SESSION = "dev.androiddex.app.action.STOP_SESSION"

    fun startSessionService(context: Context) {
        val intent = Intent().setClassName(context.packageName, SESSION_SERVICE_CLASS)
        ContextCompat.startForegroundService(context, intent)
    }

    fun stopSessionService(context: Context) {
        context.stopService(Intent().setClassName(context.packageName, SESSION_SERVICE_CLASS))
    }
}
