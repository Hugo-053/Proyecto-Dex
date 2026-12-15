package dev.androiddex.core.system

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Sesión de escritorio remoto activa.
 */
data class RemoteDesktopSession(
    val displayId: Int,
    val port: Int,
    val pin: String,
    val scheme: String,
)

/**
 * Punto único de acceso al helper con identidad shell.
 *
 * Vive en el proceso de la app, sobrevive a la recreación de Activities y es
 * usado por la pantalla de control, el servicio en primer plano y el shell de
 * escritorio que se muestra en un display conectado.
 */
object DexSessionManager {

    private const val TAG = "AndroidDexSession"
    private const val PREFS_NAME = "dex_session"
    private const val KEY_ACTIVE = "active"
    private const val KEY_PIN = "pin"
    private const val KEY_SCHEME = "scheme"
    private const val KEY_SHELL_PACKAGE = "shell_package"
    private const val KEY_SHELL_CLASS = "shell_class"
    private const val WATCHDOG_INTERVAL_MS = 5_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()

    @Volatile private var appContext: Context? = null
    @Volatile private var client: ShizukuHelperClient? = null
    @Volatile private var shellComponent: ComponentName? = null
    @Volatile private var displaySettings: DexDisplaySettings = DexDisplaySettings()
    @Volatile private var wanted = false

    private val _remoteDesktop = MutableStateFlow<RemoteDesktopSession?>(null)
    val remoteDesktop: StateFlow<RemoteDesktopSession?> = _remoteDesktop.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    val helperState: StateFlow<DexHelperState>
        get() = requireClient().state

    /**
     * Debe llamarse una vez desde `Application.onCreate`.
     */
    fun init(context: Context) {
        if (appContext != null) return
        synchronized(lock) {
            if (appContext != null) return
            val application = context.applicationContext
            appContext = application
            client = ShizukuHelperClient(application)
            displaySettings = DexSettings.load(application)
            scope.launch { watchdogLoop() }
        }
    }

    private fun requireClient(): ShizukuHelperClient =
        client ?: error("DexSessionManager.init(context) no se ha llamado")

    /** Punto de inyección para las implementaciones de :core:window. */
    internal fun requireTaskClient(): ShizukuHelperClient = requireClient()

    fun connect(): Boolean = synchronized(lock) {
        val helper = requireClient()
        if (helper.isAlive && helper.state.value is DexHelperState.Connected) return true
        helper.start()
    }

    fun isConnected(): Boolean {
        val helper = client ?: return false
        return helper.isAlive && helper.state.value is DexHelperState.Connected
    }

    /**
     * Arranca el helper, el servidor HTTPS/WSS y el shell de escritorio.
     * Devuelve null si algo falla; el motivo queda en [lastError].
     */
    fun startRemoteDesktop(
        shellComponent: ComponentName,
        settings: DexDisplaySettings = DexDisplaySettings(),
    ): RemoteDesktopSession? = synchronized(lock) {
        _lastError.value = null
        this.shellComponent = shellComponent
        displaySettings = settings
        val helper = requireClient()

        if (!helper.start()) {
            _lastError.value = (helper.state.value as? DexHelperState.Failed)?.message
                ?: "No se pudo conectar con el helper de Shizuku"
            return null
        }
        if (!helper.startStreamServer(
                port = settings.port,
                shellComponent = shellComponent,
                width = settings.width,
                height = settings.height,
                densityDpi = settings.densityDpi,
            )
        ) {
            _lastError.value =
                "No se pudo iniciar el servidor de streaming en el puerto ${settings.port}"
            return null
        }
        val session = parseSession(helper.streamInfo())
        if (session == null) {
            _lastError.value = "El servidor no devolvió la información de la sesión"
            runCatching { helper.stopStreamServer() }
            return null
        }
        persist(session)
        wanted = true
        _remoteDesktop.value = session
        session
    }

    fun stopRemoteDesktop() {
        synchronized(lock) {
            wanted = false
            runCatching { requireClient().stopStreamServer() }
                .onFailure { Log.w(TAG, "No se pudo parar el servidor", it) }
            _remoteDesktop.value = null
            _lastError.value = null
            prefs()?.edit()?.putBoolean(KEY_ACTIVE, false)?.apply()
        }
    }

    /**
     * Parada completa: servidor, helper y sesión.
     */
    fun shutdown() {
        synchronized(lock) {
            wanted = false
            runCatching { requireClient().stopStreamServer() }
            runCatching { requireClient().stop() }
            shellComponent = null
            _remoteDesktop.value = null
            _lastError.value = null
            prefs()?.edit()?.putBoolean(KEY_ACTIVE, false)?.apply()
        }
    }

    /**
     * Reconstruye una sesión que estaba activa cuando Android terminó el
     * proceso. Solo se llama desde una Activity/servicio iniciado por el
     * usuario, respetando las restricciones de arranque en segundo plano.
     */
    fun restorePersistedSession(): Boolean = synchronized(lock) {
        if (_remoteDesktop.value != null && wanted) return true
        val preferences = prefs() ?: return false
        if (!preferences.getBoolean(KEY_ACTIVE, false)) return false
        val packageName = preferences.getString(KEY_SHELL_PACKAGE, null)
            ?: return false.also { _lastError.value = "Falta el paquete del shell guardado" }
        val className = preferences.getString(KEY_SHELL_CLASS, null)
            ?: return false.also { _lastError.value = "Falta la clase del shell guardada" }
        val persistedPin = preferences.getString(KEY_PIN, null)
        shellComponent = ComponentName(packageName, className)
        displaySettings = DexSettings.load(appContext ?: return false)
        val helper = requireClient()
        if (!helper.start()) {
            _lastError.value = (helper.state.value as? DexHelperState.Failed)?.message
                ?: "No se pudo restaurar el helper de Shizuku"
            return false
        }
        wanted = true
        if (!helper.startStreamServer(
                port = displaySettings.port,
                shellComponent = shellComponent,
                width = displaySettings.width,
                height = displaySettings.height,
                densityDpi = displaySettings.densityDpi,
                pin = persistedPin,
            )
        ) {
            wanted = false
            _lastError.value = "No se pudo restaurar el servidor de streaming"
            return false
        }
        val restored = parseSession(helper.streamInfo())
        if (restored == null) {
            wanted = false
            _lastError.value = "El servidor restaurado no devolvió la sesión"
            return false
        }
        // El helper conserva el PIN cuando se le pasa el persistido, pero si
        // una versión antigua generó otro, las prefs deben reflejar el real.
        persist(restored)
        _remoteDesktop.value = restored
        _lastError.value = null
        true
    }

    fun launchOnStream(packageName: String): Boolean = synchronized(lock) {
        requireClient().launchOnStream(packageName)
    }

    /** Lanza una app de usuario en un display conectado, sin crear un virtual display. */
    fun launchOnDisplay(displayId: Int, packageName: String): Boolean = synchronized(lock) {
        val helper = requireClient()
        if (!helper.start()) return false
        helper.launchApp(displayId, packageName)
    }

    /** Abre el shell directamente en un display conectado, sin streaming. */
    fun openDesktopOnDisplay(
        displayId: Int,
        component: ComponentName,
        openDrawer: Boolean = false,
    ): Boolean = synchronized(lock) {
        _lastError.value = null
        val helper = requireClient()
        if (!helper.start()) {
            _lastError.value = (helper.state.value as? DexHelperState.Failed)?.message
                ?: "No se pudo conectar con Shizuku"
            return false
        }
        val opened = helper.launchComponent(
            displayId = displayId,
            component = component,
            booleanExtras = mapOf(DexDesktopContract.EXTRA_OPEN_DRAWER to openDrawer),
        )
        if (!opened) _lastError.value = "Android no pudo abrir el escritorio en el display $displayId"
        opened
    }

    fun launchComponentOnStream(
        component: ComponentName,
        openDrawer: Boolean = false,
    ): Boolean = synchronized(lock) {
        requireClient().launchComponentOnStream(
            component,
            mapOf(DexDesktopContract.EXTRA_OPEN_DRAWER to openDrawer),
        )
    }

    fun home(): Boolean = synchronized(lock) {
        val session = _remoteDesktop.value ?: return false
        val component = shellComponent ?: return false
        requireClient().launchComponent(session.displayId, component)
    }

    fun openApps(): Boolean = synchronized(lock) {
        val session = _remoteDesktop.value ?: return false
        val component = shellComponent ?: return false
        requireClient().launchComponent(
            session.displayId,
            component,
            mapOf(DexDesktopContract.EXTRA_OPEN_DRAWER to true),
        )
    }

    /**
     * Métricas de la sesión activa. Devuelve null si no hay sesión o si el
     * helper no responde; la UI debe tratar ambos casos como "sin datos".
     */
    fun streamStats(): StreamStats? {
        // La consulta al helper puede tardar; no se retiene el lock del gestor
        // para no bloquear al watchdog ni a los cambios de sesión.
        val helper = synchronized(lock) {
            if (_remoteDesktop.value == null) return null
            requireClient()
        }
        return helper.streamStats()
    }

    /** Puerto de la sesión activa (o el guardado, si aún no hay sesión). */
    fun activeSettings(): DexDisplaySettings = displaySettings

    private fun persist(session: RemoteDesktopSession) {
        prefs()?.edit()
            ?.putBoolean(KEY_ACTIVE, true)
            ?.putString(KEY_PIN, session.pin)
            ?.putString(KEY_SCHEME, session.scheme)
            ?.putString(KEY_SHELL_PACKAGE, shellComponent?.packageName)
            ?.putString(KEY_SHELL_CLASS, shellComponent?.className)
            ?.apply()
    }

    private fun prefs(): SharedPreferences? =
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun parseSession(info: String?): RemoteDesktopSession? {
        if (info == null) return null
        val match = SESSION_REGEX.find(info) ?: return null
        return RemoteDesktopSession(
            displayId = match.groupValues[1].toIntOrNull() ?: return null,
            port = match.groupValues[2].toIntOrNull() ?: return null,
            scheme = match.groupValues[3].ifBlank { "https" },
            pin = match.groupValues[4],
        )
    }

    private suspend fun watchdogLoop() {
        while (true) {
            delay(WATCHDOG_INTERVAL_MS)
            val helper = client ?: continue
            if (!wanted) continue
            if (helper.isAlive && helper.state.value is DexHelperState.Connected) continue
            if (ShizukuBridge.status() != ShizukuStatus.READY) continue

            Log.i(TAG, "Helper caído; intentando reconectar la sesión")
            val reconnected = runCatching {
                synchronized(lock) { helper.start() }
            }.getOrDefault(false)
            if (!reconnected) continue

            val previous = _remoteDesktop.value ?: continue
            val component = shellComponent ?: continue
            val settings = displaySettings
            runCatching {
                synchronized(lock) {
                    if (!helper.startStreamServer(
                            port = previous.port,
                            shellComponent = component,
                            width = settings.width,
                            height = settings.height,
                            densityDpi = settings.densityDpi,
                            pin = previous.pin,
                        )
                    ) {
                        Log.w(TAG, "No se pudo reiniciar el servidor tras reconectar")
                        return@runCatching
                    }
                    val restored = parseSession(helper.streamInfo()) ?: return@runCatching
                    persist(restored)
                    _remoteDesktop.value = restored
                    Log.i(TAG, "Sesión restaurada: display=${restored.displayId}")
                }
            }.onFailure {
                Log.e(TAG, "No se pudo restaurar la sesión", it)
                _lastError.value = "Se perdió la sesión: ${it.message}"
            }
        }
    }

    private val SESSION_REGEX =
        Regex("""display=(-?\d+)\s+port=(\d+)\s+scheme=(\w+)\s+pin=(\d+)""")
}
