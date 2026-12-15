package dev.androiddex.core.system

import android.content.Context

/**
 * Preferencias del escritorio remoto que se aplican al crear la sesión.
 */
data class DexDisplaySettings(
    val width: Int = 1920,
    val height: Int = 1080,
    val densityDpi: Int = 240,
    val port: Int = DexStreamServer.DEFAULT_PORT,
) {
    val resolutionLabel: String get() = "${width}×${height}"

    companion object {
        val PRESETS = listOf(
            DexDisplaySettings(width = 1920, height = 1080, densityDpi = 240),
            DexDisplaySettings(width = 1600, height = 900, densityDpi = 240),
            DexDisplaySettings(width = 1280, height = 720, densityDpi = 240),
        )
        const val MIN_PORT = 1024
        const val MAX_PORT = 65535
    }
}

/**
 * Almacenamiento local de los ajustes de sesión (sin telemetría ni nube).
 */
object DexSettings {

    private const val PREFS_NAME = "dex_settings"
    private const val KEY_WIDTH = "width"
    private const val KEY_HEIGHT = "height"
    private const val KEY_DPI = "dpi"
    private const val KEY_PORT = "port"

    fun load(context: Context): DexDisplaySettings {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return DexDisplaySettings(
            width = prefs.getInt(KEY_WIDTH, 1920).coerceIn(640, 3840),
            height = prefs.getInt(KEY_HEIGHT, 1080).coerceIn(480, 2160),
            densityDpi = prefs.getInt(KEY_DPI, 240).coerceIn(120, 640),
            port = prefs.getInt(KEY_PORT, DexStreamServer.DEFAULT_PORT)
                .coerceIn(DexDisplaySettings.MIN_PORT, DexDisplaySettings.MAX_PORT),
        )
    }

    fun save(context: Context, settings: DexDisplaySettings) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_WIDTH, settings.width)
            .putInt(KEY_HEIGHT, settings.height)
            .putInt(KEY_DPI, settings.densityDpi)
            .putInt(KEY_PORT, settings.port)
            .apply()
    }
}
