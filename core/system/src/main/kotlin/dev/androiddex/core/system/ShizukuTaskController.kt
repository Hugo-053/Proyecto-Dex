package dev.androiddex.core.system

import android.graphics.Rect
import dev.androiddex.core.window.TaskController
import dev.androiddex.core.window.TaskDumpParser
import dev.androiddex.core.window.TaskInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Implementación M2 basada en los comandos públicos de shell `am task`.
 *
 * La enumeración se parsea dentro del proceso de la app para que las
 * variaciones de texto de dumpsys queden aisladas de la UI. Si una ROM no
 * permite freeform, las operaciones de cierre/lanzamiento siguen funcionando
 * y resize devuelve el error real del sistema para activar el fallback.
 */
class ShizukuTaskController(
    private val clientProvider: () -> ShizukuHelperClient = {
        DexSessionManager.requireTaskClient()
    },
) : TaskController {

    override suspend fun listTasks(displayId: Int?): List<TaskInfo> = withContext(Dispatchers.IO) {
        val dump = clientProvider().taskDump() ?: return@withContext emptyList()
        TaskDumpParser.parse(dump, displayId)
    }

    override suspend fun launchApp(
        packageName: String,
        displayId: Int,
        bounds: Rect?,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val client = clientProvider()
        if (!client.launchApp(displayId, packageName)) {
            return@withContext Result.failure(
                IllegalStateException("No se pudo lanzar $packageName en el display $displayId"),
            )
        }
        if (bounds == null) {
            Result.success(Unit)
        } else {
            // `am start` es asíncrono: esperamos brevemente a que aparezca la
            // tarea y aplicamos el resize solo cuando el sistema ya conoce su id.
            var task: TaskInfo? = null
            repeat(5) {
                if (task == null) {
                    task = TaskDumpParser.parse(client.taskDump().orEmpty(), displayId)
                        .firstOrNull { it.packageName == packageName }
                    if (task == null) delay(100)
                }
            }
            val taskId = task?.taskId
                ?: return@withContext Result.failure(
                    IllegalStateException("No apareció la tarea de $packageName"),
                )
            if (client.resizeTask(
                    taskId,
                    bounds.left,
                    bounds.top,
                    bounds.right,
                    bounds.bottom,
                )
            ) {
                Result.success(Unit)
            } else {
                Result.failure(
                    UnsupportedOperationException(
                        "La ROM no permite redimensionar la tarea $taskId; se usará modo pantalla completa",
                    ),
                )
            }
        }
    }

    override suspend fun closeTask(taskId: Int): Result<Unit> = withContext(Dispatchers.IO) {
        if (clientProvider().closeTask(taskId)) Result.success(Unit)
        else Result.failure(IllegalStateException("No se pudo cerrar la tarea $taskId"))
    }

    override suspend fun resizeTask(taskId: Int, bounds: Rect): Result<Unit> = withContext(Dispatchers.IO) {
        val ok = clientProvider().resizeTask(
            taskId,
            bounds.left,
            bounds.top,
            bounds.right,
            bounds.bottom,
        )
        if (ok) Result.success(Unit)
        else Result.failure(
            UnsupportedOperationException(
                "La ROM no permite redimensionar la tarea $taskId; se usará modo pantalla completa",
            ),
        )
    }
}
