package dev.androiddex.core.display

/**
 * Descripción mínima de una pantalla conocida por el sistema.
 */
data class DisplayInfo(
    val id: Int,
    val name: String,
    val widthPx: Int,
    val heightPx: Int,
    val densityDpi: Int,
    val refreshRate: Float,
    val isDefault: Boolean,
    val isPresentation: Boolean,
)
