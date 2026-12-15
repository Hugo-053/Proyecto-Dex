package dev.androiddex.feature.desktop

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.androiddex.core.system.DexDesktopContract
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Escritorio que se lanza directamente en un display secundario conectado.
 *
 * El helper la arranca con `am start --display <id>` en un display conectado;
 * por eso la Activity es accesible desde el uid shell (exported). No tiene
 * launcher propio: la entrada del usuario sigue siendo la app del móvil.
 */
class DesktopShellActivity : ComponentActivity() {

    private val drawerOpen = MutableStateFlow(false)
    private val displayId = MutableStateFlow(NO_DISPLAY)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        drawerOpen.value = intent?.getBooleanExtra(EXTRA_OPEN_DRAWER, false) == true
        displayId.value = resolveDisplayId(intent)
        setContent {
            val currentDisplay by displayId.collectAsState()
            DesktopShellScreen(drawerOpen = drawerOpen, displayId = currentDisplay)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        drawerOpen.value = intent.getBooleanExtra(EXTRA_OPEN_DRAWER, false)
        displayId.value = resolveDisplayId(intent)
    }

    /**
     * El display con el que se lanzó la Activity.
     *
     * `WindowManager.defaultDisplay` puede devolver 0 aunque la ventana viva
     * en un display virtual; el lanzador conoce el id y lo pasa como extra.
     * Si falta (arranque antiguo o restaurado por el sistema), se consulta el
     * display de la ventana ya asociada y, en último término, el de defecto.
     */
    private fun resolveDisplayId(intent: Intent?): Int {
        val fromIntent = intent?.getIntExtra(EXTRA_DISPLAY_ID, NO_DISPLAY) ?: NO_DISPLAY
        return if (fromIntent >= 0) fromIntent else currentDisplayId()
    }

    private fun currentDisplayId(): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display?.let { return it.displayId }
        }
        @Suppress("DEPRECATION")
        return windowManager.defaultDisplay.displayId
    }

    companion object {
        private const val EXTRA_OPEN_DRAWER = DexDesktopContract.EXTRA_OPEN_DRAWER
        private const val EXTRA_DISPLAY_ID = DexDesktopContract.EXTRA_DISPLAY_ID
        private const val NO_DISPLAY = -1

        fun component(context: Context): ComponentName =
            ComponentName(context.packageName, DesktopShellActivity::class.java.name)
    }
}
