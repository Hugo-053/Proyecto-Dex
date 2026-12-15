package dev.androiddex.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import dev.androiddex.app.ui.theme.AndroidDexTheme
import dev.androiddex.core.system.DexProjectionContract
import dev.androiddex.feature.desktop.DesktopScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1002)
        }
        enableEdgeToEdge()
        setContent {
            AndroidDexTheme {
                var mirrorActive by remember { mutableStateOf(false) }
                var mirrorMessage by remember { mutableStateOf<String?>(null) }
                val projectionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartActivityForResult(),
                ) { result ->
                    val data = result.data
                    if (result.resultCode == Activity.RESULT_OK && data != null) {
                        val serviceIntent = Intent(this, DexProjectionService::class.java)
                            .setAction(DexProjectionContract.ACTION_START)
                            .putExtra(DexProjectionContract.EXTRA_RESULT_CODE, result.resultCode)
                            .putExtra(DexProjectionContract.EXTRA_DATA, data)
                        ContextCompat.startForegroundService(this, serviceIntent)
                        mirrorActive = true
                        mirrorMessage = "Espejo activo. Abre la URL que muestra la notificación de sesión."
                    } else {
                        mirrorMessage = "El permiso de captura fue cancelado."
                    }
                }
                DesktopScreen(
                    modifier = Modifier.fillMaxSize(),
                    mirrorActive = mirrorActive,
                    mirrorMessage = mirrorMessage,
                    onStartMirror = {
                        val manager = getSystemService(MediaProjectionManager::class.java)
                        if (manager == null) {
                            mirrorMessage = "MediaProjection no está disponible en esta ROM."
                        } else {
                            projectionLauncher.launch(manager.createScreenCaptureIntent())
                        }
                    },
                    onStopMirror = {
                        DexProjectionContract.stop(this)
                        mirrorActive = false
                        mirrorMessage = "Espejo detenido."
                    },
                )
            }
        }
    }
}
