package dev.androiddex.core.system

import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyEvent
import android.view.MotionEvent

/**
 * Inyecta eventos en un display concreto desde el proceso auxiliar (uid shell).
 *
 * Se usa el binder del servicio `input` / InputManagerGlobal en lugar de
 * lanzar el binario `input` por cada evento: un proceso por evento añade
 * decenas de ms y hace que el arrastre de ratón sea inutilizable.
 *
 * En Android 17 `InputManager.getInstance()` desapareció; se prueban varias
 * rutas en orden hasta encontrar una que funcione.
 */
class DexInputInjector(private val tag: String = "AndroidDexInput") {

    private val injector: ((InputEvent) -> Boolean)? by lazy { createInjector() }

    private val motionSetDisplay by lazy {
        runCatching {
            MotionEvent::class.java.getMethod("setDisplayId", Int::class.javaPrimitiveType)
        }.getOrNull()
    }

    private val keySetDisplay by lazy {
        runCatching {
            KeyEvent::class.java.getMethod("setDisplayId", Int::class.javaPrimitiveType)
        }.getOrNull()
    }

    val isAvailable: Boolean get() = injector != null

    fun tap(displayId: Int, x: Float, y: Float): Boolean {
        val now = SystemClock.uptimeMillis()
        val down = motion(displayId, MotionEvent.ACTION_DOWN, x, y, now)
        val up = motion(displayId, MotionEvent.ACTION_UP, x, y, now + 40)
        val okDown = inject(down)
        down.recycle()
        val okUp = inject(up)
        up.recycle()
        return okDown && okUp
    }

    fun swipe(displayId: Int, x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long): Boolean {
        val start = SystemClock.uptimeMillis()
        var ok = inject(motion(displayId, MotionEvent.ACTION_DOWN, x1, y1, start))
        val steps = (durationMs / 16).coerceAtLeast(1).toInt()
        for (i in 1..steps) {
            val t = i.toFloat() / steps
            val event = motion(
                displayId,
                MotionEvent.ACTION_MOVE,
                x1 + (x2 - x1) * t,
                y1 + (y2 - y1) * t,
                start + durationMs * i / steps,
            )
            if (!inject(event)) ok = false
            event.recycle()
        }
        val end = motion(displayId, MotionEvent.ACTION_UP, x2, y2, start + durationMs)
        if (!inject(end)) ok = false
        end.recycle()
        return ok
    }

    fun pointer(displayId: Int, action: Int, x: Float, y: Float, downTime: Long): Boolean {
        val event = motion(displayId, action, x, y, SystemClock.uptimeMillis(), downTime)
        val ok = inject(event)
        event.recycle()
        return ok
    }

    fun key(displayId: Int, keyCode: Int, metaState: Int = 0): Boolean {
        if (injector == null) return false
        val now = SystemClock.uptimeMillis()
        val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, metaState)
        val up = KeyEvent(now, now + 20, KeyEvent.ACTION_UP, keyCode, 0, metaState)
        keySetDisplay?.invoke(down, displayId)
        keySetDisplay?.invoke(up, displayId)
        down.source = InputDevice.SOURCE_KEYBOARD
        up.source = InputDevice.SOURCE_KEYBOARD
        return inject(down) && inject(up)
    }

    fun scroll(displayId: Int, x: Float, y: Float, amount: Float): Boolean {
        if (injector == null) return false
        val now = SystemClock.uptimeMillis()
        val properties = arrayOf(MotionEvent.PointerProperties().apply {
            id = 0
            toolType = MotionEvent.TOOL_TYPE_MOUSE
        })
        val coords = arrayOf(MotionEvent.PointerCoords().apply {
            this.x = x
            this.y = y
            pressure = 1f
            size = 1f
            setAxisValue(MotionEvent.AXIS_VSCROLL, amount)
        })
        val event = MotionEvent.obtain(
            now, now, MotionEvent.ACTION_SCROLL, 1, properties, coords,
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0,
        )
        motionSetDisplay?.invoke(event, displayId)
        val ok = inject(event)
        event.recycle()
        return ok
    }

    fun text(displayId: Int, text: String): Boolean {
        if (injector == null || text.isEmpty()) return false
        val events = runCatching {
            android.view.KeyCharacterMap.load(android.view.KeyCharacterMap.VIRTUAL_KEYBOARD)
                .getEvents(text.toCharArray())
        }.getOrNull()
        if (!events.isNullOrEmpty()) {
            var ok = true
            for (event in events) {
                keySetDisplay?.invoke(event, displayId)
                if (event.source == InputDevice.SOURCE_UNKNOWN) {
                    event.source = InputDevice.SOURCE_KEYBOARD
                }
                if (!inject(event)) ok = false
            }
            return ok
        }
        // Caracteres que el teclado virtual no puede representar (por ejemplo
        // emoji o CJK): se delega en el binario input.
        return runCatching {
            val process = ProcessBuilder(
                "/system/bin/input", "-d", displayId.toString(), "text", text,
            ).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            val exit = process.waitFor()
            if (exit != 0) Log.w(tag, "input text falló (exit=$exit): $output")
            exit == 0
        }.getOrElse {
            Log.w(tag, "input text falló", it)
            false
        }
    }

    private fun motion(
        displayId: Int,
        action: Int,
        x: Float,
        y: Float,
        eventTime: Long,
        downTime: Long = eventTime,
    ): MotionEvent {
        val event = MotionEvent.obtain(downTime, eventTime, action, x, y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        motionSetDisplay?.invoke(event, displayId)
        return event
    }

    private fun inject(event: InputEvent): Boolean {
        val fn = injector ?: return false
        return runCatching { fn(event) }.getOrElse {
            Log.w(tag, "injectInputEvent falló", it)
            false
        }
    }

    private fun createInjector(): ((InputEvent) -> Boolean)? {
        // Android 15+: android.hardware.input.InputManagerGlobal
        runCatching {
            val clazz = Class.forName("android.hardware.input.InputManagerGlobal")
            val instance = clazz.getMethod("getInstance").invoke(null)
            val method = clazz.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
            Log.i(tag, "Usando InputManagerGlobal.injectInputEvent")
            return { event -> method.invoke(instance, event, 0) as? Boolean ?: true }
        }.onFailure {
            Log.i(tag, "InputManagerGlobal no utilizable: ${it.message}")
        }

        // Ruta clásica (Android <= 14)
        runCatching {
            val clazz = Class.forName("android.hardware.input.InputManager")
            val instance = clazz.getMethod("getInstance").invoke(null)
            val method = clazz.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
            Log.i(tag, "Usando InputManager.injectInputEvent")
            return { event -> method.invoke(instance, event, 0) as? Boolean ?: true }
        }.onFailure {
            Log.i(tag, "InputManager no utilizable: ${it.message}")
        }

        // Binder directo al servicio input: IInputManager.Stub.asInterface(...)
        runCatching {
            val binder = Class.forName("android.os.ServiceManager")
                .getMethod("getService", String::class.java)
                .invoke(null, "input") as? IBinder
                ?: throw IllegalStateException("Servicio input no encontrado")
            val stub = Class.forName("android.hardware.input.IInputManager\$Stub")
            val manager = stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
                ?: throw IllegalStateException("IInputManager nulo")
            val method = Class.forName("android.hardware.input.IInputManager")
                .getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
            Log.i(tag, "Usando IInputManager.injectInputEvent vía ServiceManager")
            return { event -> method.invoke(manager, event, 0) as? Boolean ?: true }
        }.onFailure {
            Log.w(tag, "No se pudo conectar al servicio input", it)
        }

        return null
    }
}
