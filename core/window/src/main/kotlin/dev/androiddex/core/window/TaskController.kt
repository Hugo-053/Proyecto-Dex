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
