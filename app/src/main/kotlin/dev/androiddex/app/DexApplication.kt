package dev.androiddex.app

import android.app.Application
import dev.androiddex.core.system.DexSessionManager

/**
 * Inicializa la sesión antes de que cualquier Activity o servicio la use.
 */
class DexApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        DexSessionManager.init(this)
    }
}
