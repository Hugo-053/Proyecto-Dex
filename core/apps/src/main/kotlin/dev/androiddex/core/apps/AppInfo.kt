package dev.androiddex.core.apps

import android.graphics.Bitmap

/**
 * App lanzable instalada en el dispositivo.
 *
 * [icon] se carga ya rasterizado a un tamaño pequeño para que el shell de
 * escritorio pueda pintarlo sin tocar el PackageManager en cada recomposición.
 */
data class AppInfo(
    val packageName: String,
    val label: String,
    val icon: Bitmap? = null,
)
