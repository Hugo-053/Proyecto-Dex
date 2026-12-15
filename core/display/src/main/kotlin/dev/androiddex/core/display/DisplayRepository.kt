package dev.androiddex.core.display

import android.content.Context
import android.hardware.display.DisplayManager
import android.util.DisplayMetrics
import android.view.Display

/**
 * Fuente única de verdad para las pantallas disponibles.
 *
 * En la Fase 0 solo enumera displays; los displays virtuales creados por el
 * helper privilegiado aparecerán aquí automáticamente.
 */
class DisplayRepository(private val context: Context) {

    fun listDisplays(): List<DisplayInfo> {
        val displayManager = context.getSystemService(DisplayManager::class.java)
        return displayManager.displays.map { display ->
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            display.getMetrics(metrics)

            DisplayInfo(
                id = display.displayId,
                name = display.name,
                widthPx = metrics.widthPixels,
                heightPx = metrics.heightPixels,
                densityDpi = metrics.densityDpi,
                refreshRate = display.refreshRate,
                isDefault = display.displayId == Display.DEFAULT_DISPLAY,
                isPresentation = display.flags and Display.FLAG_PRESENTATION != 0,
            )
        }
    }
}
