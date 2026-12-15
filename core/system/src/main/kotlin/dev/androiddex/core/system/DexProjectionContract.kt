package dev.androiddex.core.system

import android.content.Context
import android.content.Intent

/** Contrato sin dependencia de :app para el servicio MediaProjection. */
object DexProjectionContract {

    const val SERVICE_CLASS = "dev.androiddex.app.DexProjectionService"
    const val ACTION_START = "dev.androiddex.app.action.START_PROJECTION"
    const val ACTION_STOP = "dev.androiddex.app.action.STOP_PROJECTION"
    const val EXTRA_RESULT_CODE = "result_code"
    const val EXTRA_DATA = "projection_data"

    fun stop(context: Context) {
        context.startService(
            Intent().setClassName(context.packageName, SERVICE_CLASS)
                .setAction(ACTION_STOP),
        )
    }
}
