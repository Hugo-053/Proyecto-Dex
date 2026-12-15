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

    private val taskStart = Regex("""(?m)^\s*(?:[*-]\s*)?Task\{[^#]*#(\d+)[^}]*}""")
    private val packageName = Regex("""(?:\bA=|realActivity=(?:ComponentInfo\{)?|baseIntent=Intent \{[^}]*cmp=(?:ComponentInfo\{)?)([A-Za-z0-9_][A-Za-z0-9_.]*)""")
    private val displayId = Regex("""(?:mDisplayId|displayId)\s*[=:]\s*(-?\d+)""")
    private val bounds = Regex("""(?:mBounds|bounds)\s*[=:]\s*Rect\(([-\d]+),\s*([-\d]+)\s*[-,]\s*([-\d]+),\s*([-\d]+)\)""")
    private val windowingMode = Regex("""(?:mWindowingMode|windowingMode)\s*[=:]\s*(\d+)""")

    fun parse(dump: String, requestedDisplayId: Int? = null): List<TaskInfo> {
        val starts = taskStart.findAll(dump).toList()
        return starts.mapIndexedNotNull { index, match ->
            val blockEnd = starts.getOrNull(index + 1)?.range?.first ?: dump.length
            val block = dump.substring(match.range.first, blockEnd)
            val taskId = match.groupValues[1].toIntOrNull() ?: return@mapIndexedNotNull null
            val display = displayId.find(block)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: DisplayDefaults.UNKNOWN_DISPLAY
            if (requestedDisplayId != null && display != requestedDisplayId) return@mapIndexedNotNull null

            val packageValue = packageName.find(block)?.groupValues?.getOrNull(1)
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
