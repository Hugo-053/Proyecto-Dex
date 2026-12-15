package dev.androiddex.core.window

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskDumpParserTest {

    @Test
    fun parsesFullscreenAndFreeformTasksAcrossDumpLabels() {
        val dump = """
            RootTask{aa12 #1} type=home mode=fullscreen displayId=0
              Task{bb22 #42 A=com.android.chrome} mDisplayId=10 mWindowingMode=5
                mBounds=Rect(10, 20 - 900, 700)
              Task{cc33 #43} displayId=10 windowingMode=1
                realActivity=ComponentInfo{com.android.settings/.Settings}
                bounds=Rect(0,0,1920,1080)
        """.trimIndent()

        val tasks = TaskDumpParser.parse(dump, requestedDisplayId = 10)

        assertEquals(2, tasks.size)
        assertEquals(42, tasks[0].taskId)
        assertEquals("com.android.chrome", tasks[0].packageName)
        assertEquals(WindowMode.FREEFORM, tasks[0].mode)
        assertTrue(tasks[0].bounds != null)
        assertEquals(WindowMode.FULLSCREEN, tasks[1].mode)
        assertEquals("com.android.settings", tasks[1].packageName)
    }

    @Test
    fun ignoresUnknownDisplayOnlyWhenAFilterIsRequested() {
        val dump = "Task{aa #7 A=example.app}"

        assertTrue(TaskDumpParser.parse(dump).single().displayId < 0)
        assertTrue(TaskDumpParser.parse(dump, requestedDisplayId = 1).isEmpty())
    }

    @Test
    fun acceptsTheTaskPrefixPrintedBySomeOems() {
        val dump = "* Task{bb #9 A=com.example.app} mDisplayId=2"

        val task = TaskDumpParser.parse(dump).single()

        assertEquals(9, task.taskId)
        assertEquals("com.example.app", task.packageName)
        assertEquals(2, task.displayId)
    }
}
