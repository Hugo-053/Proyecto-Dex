package dev.androiddex.feature.desktop

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        drawerOpen.value = intent?.getBooleanExtra(EXTRA_OPEN_DRAWER, false) == true
        val displayId = currentDisplayId()
        setContent {
            DesktopShellScreen(drawerOpen = drawerOpen, displayId = displayId)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        drawerOpen.value = intent.getBooleanExtra(EXTRA_OPEN_DRAWER, false)
    }

    @Suppress("DEPRECATION")
    private fun currentDisplayId(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        display?.displayId ?: Display.DEFAULT_DISPLAY
    } else {
        windowManager.defaultDisplay.displayId
    }

    companion object {
        private const val EXTRA_OPEN_DRAWER = DexDesktopContract.EXTRA_OPEN_DRAWER

        fun component(context: Context): ComponentName =
            ComponentName(context.packageName, DesktopShellActivity::class.java.name)
    }
}
