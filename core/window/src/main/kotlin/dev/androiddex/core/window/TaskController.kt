package dev.androiddex.core.window

import android.graphics.Rect

enum class WindowMode {
    FULLSCREEN,
    FREEFORM,
}

/**
 * Vista mínima de una tarea del sistema.
 */
data class TaskInfo(
    val taskId: Int,
    val displayId: Int,
    val packageName: String?,
    val bounds: Rect?,
    val mode: WindowMode,
)

/**
 * Parser tolerante del volcado de tareas que devuelve `dumpsys activity`.
 *
 * Las etiquetas exactas han cambiado entre versiones de Android y capas OEM;
 * por eso el parser trabaja por bloques y acepta tanto `mDisplayId` como
 * `displayId`, además de los dos formatos habituales de Rect.
 */
object TaskDumpParser {

    private val taskStart = Regex("""(?m)^\s*(?:[*-]\s*)?Task\{[^#]*#(\d+)[^}]*\}""")
    private val displaySection = Regex("""(?m)^\s*Display #(-?\d+)\b""")
    private val componentPackage = Regex(
        """(?:realActivity=ComponentInfo\{|mActivityComponent=|baseIntent=Intent \{[^}]*cmp=(?:ComponentInfo\{)?)([A-Za-z0-9_][A-Za-z0-9_.]*)/""",
    )
    private val affinityPackage = Regex("""\bA=(?:\d+:)?([A-Za-z0-9_][A-Za-z0-9_.]*)""")
    private val displayId = Regex("""(?:mDisplayId|displayId)\s*[=:]\s*(-?\d+)""")
    private val bounds = Regex("""(?:mBounds|bounds)\s*[=:]\s*Rect\(([-\d]+),\s*([-\d]+)\s*[-,]\s*([-\d]+),\s*([-\d]+)\)""")
    private val windowingMode = Regex("""(?:mWindowingMode|windowingMode)\s*[=:]\s*(\d+)""")

    fun parse(dump: String, requestedDisplayId: Int? = null): List<TaskInfo> {
        val sections = displaySection.findAll(dump).toList()
        val starts = taskStart.findAll(dump).toList()
        return starts.mapIndexedNotNull { index, match ->
            // El mismo Task aparece varias veces en el volcado (resumen,
            // lista Z-order y estado del supervisor). El bloque termina en el
            // siguiente Task o en la siguiente sección `Display #N`: sin ese
            // corte, una tarea del display 52 heredaba el `displayId=0` que
            // imprime la sección siguiente.
            val nextTask = starts.getOrNull(index + 1)?.range?.first ?: dump.length
            val nextSection = sections.firstOrNull { it.range.first > match.range.first }
                ?.range?.first ?: dump.length
            val block = dump.substring(match.range.first, minOf(nextTask, nextSection))
            val taskId = match.groupValues[1].toIntOrNull() ?: return@mapIndexedNotNull null
            val sectionDisplay = sections.lastOrNull { it.range.first < match.range.first }
                ?.groupValues?.getOrNull(1)?.toIntOrNull()
            val display = sectionDisplay
                ?: displayId.find(block)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: DisplayDefaults.UNKNOWN_DISPLAY
            if (requestedDisplayId != null && display != requestedDisplayId) return@mapIndexedNotNull null

            val packageValue = componentPackage.find(block)?.groupValues?.getOrNull(1)
                // La afinidad puede llevar el uid delante (`A=10236:pkg`); no
                // es un nombre de paquete y antes se colaba como etiqueta.
                ?: affinityPackage.find(block)?.groupValues?.getOrNull(1)
            val rect = bounds.find(block)?.let { value ->
                Rect(
                    value.groupValues[1].toInt(),
                    value.groupValues[2].toInt(),
                    value.groupValues[3].toInt(),
                    value.groupValues[4].toInt(),
                )
            }
            val mode = when (windowingMode.find(block)?.groupValues?.getOrNull(1)?.toIntOrNull()) {
                5 -> WindowMode.FREEFORM
                else -> WindowMode.FULLSCREEN
            }
            TaskInfo(taskId, display, packageValue, rect, mode)
        }.distinctBy { it.taskId }
    }

    private object DisplayDefaults {
        const val UNKNOWN_DISPLAY = -1
    }
}

/**
 * Contrato para gestionar ventanas y tareas.
 *
 * La implementación real vivirá en :core:system y usará Shizuku. El resto de
 * la app solo conoce esta interfaz, de modo que el shell funciona en modo
 * degradado cuando Shizuku no está disponible.
 */
interface TaskController {
    suspend fun listTasks(displayId: Int? = null): List<TaskInfo>

    suspend fun launchApp(
        packageName: String,
        displayId: Int,
        bounds: Rect? = null,
    ): Result<Unit>

    suspend fun closeTask(taskId: Int): Result<Unit>

    suspend fun resizeTask(taskId: Int, bounds: Rect): Result<Unit>
}

object UnavailableTaskController : TaskController {
    private fun unavailable(): Result<Unit> =
        Result.failure(UnsupportedOperationException("Shizuku no está disponible"))

    override suspend fun listTasks(displayId: Int?): List<TaskInfo> = emptyList()

    override suspend fun launchApp(
        packageName: String,
        displayId: Int,
        bounds: Rect?,
    ): Result<Unit> = unavailable()

    override suspend fun closeTask(taskId: Int): Result<Unit> = unavailable()

    override suspend fun resizeTask(taskId: Int, bounds: Rect): Result<Unit> = unavailable()
}
