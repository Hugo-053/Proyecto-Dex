package dev.androiddex.feature.desktop

import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.androiddex.core.display.DisplayInfo
import dev.androiddex.core.display.DisplayRepository
import dev.androiddex.core.system.DexDesktopContract
import dev.androiddex.core.system.DexHelperState
import dev.androiddex.core.system.DexSessionManager
import dev.androiddex.core.system.ShizukuBridge
import dev.androiddex.core.system.ShizukuStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

@Composable
fun DesktopScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val displayManager = remember(context) {
        context.getSystemService(DisplayManager::class.java)
    } ?: error("DisplayManager no disponible")

    var shizukuStatus by remember { mutableStateOf(ShizukuBridge.status()) }
    var displays by remember { mutableStateOf(emptyList<DisplayInfo>()) }
    var loading by remember { mutableStateOf(true) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var busyDisplayId by remember { mutableIntStateOf(-1) }
    var actionLog by remember { mutableStateOf("") }
    val helperState by DexSessionManager.helperState.collectAsState()
    val managerError by DexSessionManager.lastError.collectAsState()

    val permissionListener = remember {
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == ShizukuBridge.PERMISSION_REQUEST_CODE) {
                shizukuStatus = if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    ShizukuStatus.READY
                } else {
                    ShizukuStatus.PERMISSION_REQUIRED
                }
                refreshKey++
            }
        }
    }

    DisposableEffect(Unit) {
        ShizukuBridge.addPermissionResultListener(permissionListener)
        onDispose { ShizukuBridge.removePermissionResultListener(permissionListener) }
    }

    DisposableEffect(displayManager) {
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) { refreshKey++ }
            override fun onDisplayRemoved(displayId: Int) { refreshKey++ }
            override fun onDisplayChanged(displayId: Int) { refreshKey++ }
        }
        displayManager.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
        onDispose { displayManager.unregisterDisplayListener(listener) }
    }

    LaunchedEffect(refreshKey) {
        loading = true
        displays = withContext(Dispatchers.IO) { DisplayRepository(context).listDisplays() }
        shizukuStatus = ShizukuBridge.status()
        loading = false
    }

    LaunchedEffect(shizukuStatus) {
        if (shizukuStatus == ShizukuStatus.READY) {
            withContext(Dispatchers.IO) { DexSessionManager.connect() }
        }
    }

    val externalDisplays = displays.filterNot { it.isDefault }

    fun openDesktop(display: DisplayInfo) {
        if (busyDisplayId >= 0) return
        scope.launch {
            busyDisplayId = display.id
            actionLog = ""
            DexDesktopContract.startSessionService(context)
            val opened = withContext(Dispatchers.IO) {
                DexSessionManager.openDesktopOnDisplay(
                    displayId = display.id,
                    component = DesktopShellActivity.component(context),
                )
            }
            if (opened) {
                actionLog = "Escritorio abierto en ${display.name} (${display.widthPx}×${display.heightPx})."
            } else {
                DexDesktopContract.stopSessionService(context)
                actionLog = DexSessionManager.lastError.value ?: "No se pudo abrir el escritorio en esa pantalla."
            }
            busyDisplayId = -1
        }
    }

    MaterialTheme {
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text("Android-Dex", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Escritorio local para monitor o TV. El contenido se ejecuta en Android y aparece directamente en la pantalla externa.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            item {
                StatusCard(
                    title = "Shizuku",
                    value = when (shizukuStatus) {
                        ShizukuStatus.READY -> "Listo"
                        ShizukuStatus.NOT_RUNNING -> "No está en marcha"
                        ShizukuStatus.PERMISSION_REQUIRED -> "Falta conceder permiso"
                        ShizukuStatus.ERROR -> "No disponible en esta ROM"
                    },
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
                            Button(onClick = { ShizukuBridge.requestPermission() }) {
                                Text("Conceder permiso")
                            }
                        }
                        if (shizukuStatus == ShizukuStatus.NOT_RUNNING) {
                            TextButton(onClick = {
                                context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
                                    ?.let { intent -> context.startActivity(intent) }
                            }) { Text("Abrir Shizuku") }
                        }
                        TextButton(onClick = { refreshKey++ }) { Text("Actualizar") }
                    }
                }
            }

            item {
                StatusCard(
                    title = "Conectar pantalla",
                    value = if (externalDisplays.isEmpty()) "Sin pantalla externa" else "${externalDisplays.size} detectada(s)",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "En el televisor abre Screen Mirroring/Miracast. En el Poco, usa Ajustes rápidos > Emitir/Cast y conecta ambos. Después pulsa Actualizar.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "Este POCO no saca vídeo por USB-C/HDMI; la conexión directa necesita una pantalla inalámbrica compatible.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { refreshKey++ }, enabled = !loading) {
                            Text(if (loading) "Buscando pantallas…" else "Actualizar pantallas")
                        }
                    }
                }
            }

            if (externalDisplays.isEmpty() && !loading) {
                item {
                    Text(
                        "Conecta primero el televisor desde los ajustes del sistema. Android-Dex no crea una señal de vídeo por sí sola.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            items(externalDisplays, key = { it.id }) { display ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(display.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Display ${display.id} · ${display.widthPx}×${display.heightPx} px · ${display.refreshRate} Hz",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            if (display.isPresentation) "Apto para contenido externo" else "Android no lo marca como pantalla de presentación",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Button(
                            onClick = { openDesktop(display) },
                            enabled = shizukuStatus == ShizukuStatus.READY && busyDisplayId < 0 && display.isPresentation,
                        ) {
                            Text(if (busyDisplayId == display.id) "Abriendo…" else "Abrir escritorio aquí")
                        }
                    }
                }
            }

            if (actionLog.isNotEmpty() || managerError != null) {
                item {
                    Text(
                        actionLog.ifEmpty { managerError.orEmpty() },
                        color = if (managerError != null && actionLog.isEmpty()) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            item {
                StatusCard(title = "Helper", value = when (helperState) {
                    is DexHelperState.Connected -> "Conectado"
                    DexHelperState.Starting -> "Iniciando"
                    DexHelperState.Disconnected -> "Desconectado"
                    is DexHelperState.Failed -> "Error"
                }) {
                    val detail = when (helperState) {
                        is DexHelperState.Connected -> (helperState as DexHelperState.Connected).info
                        is DexHelperState.Failed -> (helperState as DexHelperState.Failed).message
                        DexHelperState.Starting -> "Arrancando el helper con permisos de shell…"
                        DexHelperState.Disconnected -> "Concede el permiso de Shizuku para controlar las apps en la pantalla externa."
                    }
                    Text(detail, modifier = Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
                }
            }

            if (loading) item { Text("Buscando displays…", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun StatusCard(
    title: String,
    value: String,
    actions: @Composable () -> Unit = {},
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(value, style = MaterialTheme.typography.bodyMedium)
            }
            actions()
        }
    }
}
