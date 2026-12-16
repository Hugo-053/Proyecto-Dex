package dev.androiddex.feature.desktop

import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.androiddex.core.display.DisplayInfo
import dev.androiddex.core.display.DisplayRepository
import dev.androiddex.core.system.DexDesktopContract
import dev.androiddex.core.system.DexDisplaySettings
import dev.androiddex.core.system.DexHelperState
import dev.androiddex.core.system.DexNetwork
import dev.androiddex.core.system.DexSessionManager
import dev.androiddex.core.system.DexSettings
import dev.androiddex.core.system.ShizukuBridge
import dev.androiddex.core.system.ShizukuStatus
import dev.androiddex.core.system.StreamStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.util.Locale

private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
private const val STATS_POLL_MS = 2_000L
private const val ADDRESS_POLL_MS = 5_000L

@Composable
fun DesktopScreen(
    modifier: Modifier = Modifier,
    mirrorActive: Boolean = false,
    mirrorMessage: String? = null,
    onStartMirror: () -> Unit = {},
    onStopMirror: () -> Unit = {},
) {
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
    val remoteSession by DexSessionManager.remoteDesktop.collectAsState()
    var remoteSettings by remember(context) { mutableStateOf(DexSettings.load(context)) }
    var portInput by remember(remoteSettings.port) { mutableStateOf(remoteSettings.port.toString()) }
    var remoteBusy by remember { mutableStateOf(false) }
    var remoteMessage by remember { mutableStateOf<String?>(null) }
    var localAddresses by remember { mutableStateOf(emptyList<String>()) }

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
        localAddresses = withContext(Dispatchers.IO) { DexNetwork.localIpv4Addresses() }
        shizukuStatus = ShizukuBridge.status()
        loading = false
    }

    // La IP de Wi-Fi puede cambiar por DHCP mientras la sesión sigue viva;
    // la URL y el QR deben seguir mostrando una dirección alcanzable.
    LaunchedEffect(remoteSession) {
        if (remoteSession == null) return@LaunchedEffect
        while (true) {
            val latest = withContext(Dispatchers.IO) { DexNetwork.localIpv4Addresses() }
            if (latest != localAddresses) localAddresses = latest
            delay(ADDRESS_POLL_MS)
        }
    }

    LaunchedEffect(shizukuStatus) {
        if (shizukuStatus == ShizukuStatus.READY) {
            val restored = withContext(Dispatchers.IO) {
                DexSessionManager.connect()
                DexSessionManager.restorePersistedSession()
            }
            if (restored) DexDesktopContract.startSessionService(context)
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

    fun startRemote() {
        if (remoteBusy || remoteSession != null) return
        val port = portInput.toIntOrNull()
        if (port == null || port !in DexDisplaySettings.MIN_PORT..DexDisplaySettings.MAX_PORT) {
            remoteMessage = "El puerto debe estar entre ${DexDisplaySettings.MIN_PORT} y ${DexDisplaySettings.MAX_PORT}."
            return
        }
        scope.launch {
            remoteBusy = true
            remoteMessage = null
            val settings = remoteSettings.copy(port = port)
            DexSettings.save(context, settings)
            DexDesktopContract.startSessionService(context)
            val session = withContext(Dispatchers.IO) {
                DexSessionManager.startRemoteDesktop(
                    shellComponent = DesktopShellActivity.component(context),
                    settings = settings,
                )
            }
            if (session == null) {
                DexDesktopContract.stopSessionService(context)
                remoteMessage = DexSessionManager.lastError.value ?: "No se pudo iniciar el escritorio remoto."
            }
            remoteSettings = settings
            remoteBusy = false
        }
    }

    fun stopRemote() {
        scope.launch {
            remoteBusy = true
            withContext(Dispatchers.IO) { DexSessionManager.stopRemoteDesktop() }
            DexDesktopContract.stopSessionService(context)
            remoteBusy = false
            remoteMessage = "Sesión remota detenida."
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
                RemoteDesktopCard(
                    settings = remoteSettings,
                    portInput = portInput,
                    session = remoteSession,
                    addresses = localAddresses,
                    busy = remoteBusy,
                    message = remoteMessage,
                    canStart = shizukuStatus == ShizukuStatus.READY,
                    onPresetSelected = { preset ->
                        remoteSettings = remoteSettings.copy(
                            width = preset.width,
                            height = preset.height,
                            densityDpi = preset.densityDpi,
                        )
                    },
                    onPortChanged = { value -> portInput = value },
                    onStart = ::startRemote,
                    onStop = ::stopRemote,
                )
            }

            item {
                StatusCard(
                    title = "Modo espejo",
                    value = if (mirrorActive) "Activo" else "Fallback MediaProjection",
                ) {
                    Text(
                        mirrorMessage ?: "Comparte temporalmente la pantalla del móvil cuando no puedas crear un display virtual. Android mostrará su propio diálogo de consentimiento.",
                        modifier = Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onStartMirror, enabled = !mirrorActive) {
                            Text("Iniciar espejo")
                        }
                        if (mirrorActive) {
                            TextButton(onClick = onStopMirror) { Text("Detener") }
                        }
                    }
                }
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
private fun RemoteDesktopCard(
    settings: DexDisplaySettings,
    portInput: String,
    session: dev.androiddex.core.system.RemoteDesktopSession?,
    addresses: List<String>,
    busy: Boolean,
    message: String?,
    canStart: Boolean,
    onPresetSelected: (DexDisplaySettings) -> Unit,
    onPortChanged: (String) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val context = LocalContext.current
    val clipboardManager: ClipboardManager? =
        context.getSystemService(ClipboardManager::class.java)
    StatusCard(
        title = "Escritorio remoto",
        value = when {
            busy -> "Trabajando…"
            session != null -> "Activo"
            else -> "Detenido"
        },
    ) {
        Text(
            "Abre la URL en Chrome o Edge del mismo Wi‑Fi. El PIN solo protege esta sesión local.",
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DexDisplaySettings.PRESETS.forEach { preset ->
                TextButton(
                    onClick = { onPresetSelected(preset) },
                    enabled = session == null && !busy,
                ) {
                    Text(
                        preset.resolutionLabel,
                        color = if (preset.width == settings.width && preset.height == settings.height) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
            }
        }
        OutlinedTextField(
            value = portInput,
            onValueChange = onPortChanged,
            label = { Text("Puerto") },
            singleLine = true,
            enabled = session == null && !busy,
            modifier = Modifier.fillMaxWidth(),
        )
        session?.let { active ->
            val host = addresses.firstOrNull()
            val url = host?.let {
                PairingLink.build(active.scheme, it, active.port, active.pin)
            }
            var showQr by rememberSaveable(active.pin) { mutableStateOf(false) }
            var serverStats by remember(active.pin) { mutableStateOf<StreamStats?>(null) }

            LaunchedEffect(active.pin) {
                while (true) {
                    serverStats = withContext(Dispatchers.IO) {
                        DexSessionManager.streamStats()
                    }
                    delay(STATS_POLL_MS)
                }
            }

            Text(
                "Emparejamiento",
                modifier = Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.titleSmall,
            )
            if (url != null) {
                SelectionContainer {
                    Text(
                        url,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val copied = runCatching {
                                clipboardManager?.setPrimaryClip(
                                    ClipData.newPlainText("Android-Dex", url),
                                )
                            }.isSuccess
                            Toast.makeText(
                                context,
                                if (copied) "URL copiada" else "No se pudo copiar la URL",
                                Toast.LENGTH_SHORT,
                            ).show()
                        },
                        enabled = clipboardManager != null,
                    ) { Text("Copiar URL") }
                    TextButton(onClick = { showQr = !showQr }) {
                        Text(if (showQr) "Ocultar QR" else "Mostrar QR")
                    }
                }
                if (showQr) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        PairingQrCode(
                            content = url,
                            modifier = Modifier.size(220.dp),
                        )
                        Text(
                            "Escanea el QR desde el PC o abre la URL. El certificado es autofirmado: acepta el aviso del navegador.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                Text(
                    "Sin dirección IPv4 local. Conecta el móvil y el PC a la misma Wi‑Fi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Text(
                "PIN: ${active.pin} · Display ${active.displayId} · ${active.scheme.uppercase()}",
                style = MaterialTheme.typography.bodySmall,
            )
            serverStats?.let { stats ->
                val receiver = if (stats.connected) "conectado" else "esperando receptor"
                val reconnects = (stats.connections - 1).coerceAtLeast(0)
                Text(
                    "Receptor: $receiver · sesión ${formatUptime(stats.uptimeSeconds)} · " +
                        "${stats.fps} fps · ${formatBitrate(stats.measuredBitrate)}" +
                        if (reconnects > 0) " · $reconnects reconexión(es)" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (stats.connected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
        if (message != null) {
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onStart, enabled = canStart && session == null && !busy) {
                Text(if (busy) "Iniciando…" else "Iniciar escritorio")
            }
            if (session != null) TextButton(onClick = onStop, enabled = !busy) { Text("Detener") }
        }
    }
}

private fun formatUptime(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    val hours = safe / 3600
    val minutes = (safe % 3600) / 60
    val secs = safe % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, secs)
    }
}

private fun formatBitrate(bitsPerSecond: Int): String = when {
    bitsPerSecond <= 0 -> "—"
    bitsPerSecond >= 1_000_000 ->
        String.format(Locale.US, "%.1f Mbps", bitsPerSecond / 1_000_000.0)

    else -> String.format(Locale.US, "%d kbps", bitsPerSecond / 1_000)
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
