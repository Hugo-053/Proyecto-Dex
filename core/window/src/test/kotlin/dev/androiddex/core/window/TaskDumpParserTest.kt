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

    @Test
    fun prefersComponentPackageOverUidAffinity() {
        val dump = """
            * Task{aa #35 A=10236:dev.androiddex.desktop} displayId=50
              realActivity=ComponentInfo{dev.androiddex.app/dev.androiddex.feature.desktop.DesktopShellActivity}
            * Task{bb #33 A=1000:com.android.settings.root} displayId=50
              realActivity=ComponentInfo{com.android.settings/.Settings}
        """.trimIndent()

        val tasks = TaskDumpParser.parse(dump, requestedDisplayId = 50)

        assertEquals("dev.androiddex.app", tasks[0].packageName)
        assertEquals("com.android.settings", tasks[1].packageName)
    }

    @Test
    fun stripsUidFromAffinityWhenThereIsNoComponent() {
        val dump = "Task{aa #12 A=10236:dev.androiddex.desktop} displayId=50"

        val task = TaskDumpParser.parse(dump).single()

        assertEquals("dev.androiddex.desktop", task.packageName)
    }

    @Test
    fun keepsTheSectionDisplayWhenTheTaskIsListedAgainWithoutDisplayId() {
        // Reproduce el volcado real: la tarea aparece en el resumen del
        // display 52 y otra vez en la lista Z-order. Esa segunda copia no
        // repite displayId y antes heredaba el `mDisplayId=0` de la sección
        // siguiente, colándose como tarea del móvil.
        val dump = """
            ACTIVITY MANAGER ACTIVITIES (dumpsys activity activities)
            Display #52 (activities from top to bottom):
              * Task{bd899 #37 A=10236:dev.androiddex.desktop U=0}
                topResumedActivity=ActivityRecord{u0 dev.androiddex.app/dev.androiddex.feature.desktop.DesktopShellActivity t37}
                taskAffinity=10236:dev.androiddex.desktop
                mActivityComponent=dev.androiddex.app/dev.androiddex.feature.desktop.DesktopShellActivity
              Application tokens in top down Z order:
                * Task{bd899 #37 A=10236:dev.androiddex.desktop U=0}
                  bounds=[0,0][1920,1080]
            DisplayFrames w=1920 h=1080 r=0
            Display: mDisplayId=0
            Display #0 (activities from top to bottom):
              * Task{cc33 #33 A=1000:com.android.settings.root}
                mActivityComponent=com.android.settings/.homepage.SettingsHomepageActivity
        """.trimIndent()

        val desktop = TaskDumpParser.parse(dump, requestedDisplayId = 52)

        assertEquals(listOf(37), desktop.map { it.taskId })
        assertEquals("dev.androiddex.app", desktop.single().packageName)

        val phone = TaskDumpParser.parse(dump, requestedDisplayId = 0)

        assertEquals(listOf(33), phone.map { it.taskId })
    }
}
