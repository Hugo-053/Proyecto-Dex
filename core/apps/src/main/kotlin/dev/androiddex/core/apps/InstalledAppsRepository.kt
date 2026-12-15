package dev.androiddex.core.apps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Build

/**
 * Catálogo de apps con actividad de lanzador.
 *
 * El manifiesto de la app declara el <queries> correspondiente para que
 * funcione con la visibilidad de paquetes de Android 11+.
 */
class InstalledAppsRepository(private val context: Context) {

    fun listLaunchableApps(): List<AppInfo> {
        val packageManager = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(0L),
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(intent, 0)
        }

        return resolveInfos
            .asSequence()
            .mapNotNull { resolveInfo ->
                val activityInfo = resolveInfo.activityInfo ?: return@mapNotNull null
                AppInfo(
                    packageName = activityInfo.packageName,
                    label = resolveInfo.loadLabel(packageManager).toString()
                        .ifBlank { activityInfo.packageName },
                    icon = runCatching {
                        rasterize(resolveInfo.loadIcon(packageManager))
                    }.getOrNull(),
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
            .toList()
    }

    private fun rasterize(drawable: Drawable): Bitmap {
        val size = ICON_SIZE_PX
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        return bitmap
    }

    private companion object {
        const val ICON_SIZE_PX = 96
    }
}
