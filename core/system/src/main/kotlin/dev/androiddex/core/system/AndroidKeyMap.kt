package dev.androiddex.core.system

import android.view.KeyEvent

/**
 * Equivalencias para el camino de respaldo (inyección de `KeyEvent` cuando
 * UHID no está disponible) y para teclas que no caben en el descriptor HID:
 * multimedia, volumen o teclado numérico especial.
 */
object AndroidKeyMap {

    private val KEYCODES: Map<String, Int> = buildMap {
        ('A'..'Z').forEachIndexed { index, letter ->
            put("Key$letter", KeyEvent.KEYCODE_A + index)
        }
        for (digit in 1..9) put("Digit$digit", KeyEvent.KEYCODE_1 + (digit - 1))
        put("Digit0", KeyEvent.KEYCODE_0)

        put("Enter", KeyEvent.KEYCODE_ENTER)
        put("NumpadEnter", KeyEvent.KEYCODE_NUMPAD_ENTER)
        put("Escape", KeyEvent.KEYCODE_ESCAPE)
        put("Backspace", KeyEvent.KEYCODE_DEL)
        put("Tab", KeyEvent.KEYCODE_TAB)
        put("Space", KeyEvent.KEYCODE_SPACE)
        put("Minus", KeyEvent.KEYCODE_MINUS)
        put("Equal", KeyEvent.KEYCODE_EQUALS)
        put("BracketLeft", KeyEvent.KEYCODE_LEFT_BRACKET)
        put("BracketRight", KeyEvent.KEYCODE_RIGHT_BRACKET)
        put("Backslash", KeyEvent.KEYCODE_BACKSLASH)
        put("IntlHash", KeyEvent.KEYCODE_POUND)
        put("Semicolon", KeyEvent.KEYCODE_SEMICOLON)
        put("Quote", KeyEvent.KEYCODE_APOSTROPHE)
        put("Backquote", KeyEvent.KEYCODE_GRAVE)
        put("Comma", KeyEvent.KEYCODE_COMMA)
        put("Period", KeyEvent.KEYCODE_PERIOD)
        put("Slash", KeyEvent.KEYCODE_SLASH)
        put("IntlBackslash", KeyEvent.KEYCODE_BACKSLASH)
        put("CapsLock", KeyEvent.KEYCODE_CAPS_LOCK)
        put("NumLock", KeyEvent.KEYCODE_NUM_LOCK)
        put("PrintScreen", KeyEvent.KEYCODE_SYSRQ)
        put("ScrollLock", KeyEvent.KEYCODE_SCROLL_LOCK)
        put("Pause", KeyEvent.KEYCODE_BREAK)
        put("Insert", KeyEvent.KEYCODE_INSERT)
        put("Home", KeyEvent.KEYCODE_MOVE_HOME)
        put("PageUp", KeyEvent.KEYCODE_PAGE_UP)
        put("Delete", KeyEvent.KEYCODE_FORWARD_DEL)
        put("End", KeyEvent.KEYCODE_MOVE_END)
        put("PageDown", KeyEvent.KEYCODE_PAGE_DOWN)
        put("ArrowRight", KeyEvent.KEYCODE_DPAD_RIGHT)
        put("ArrowLeft", KeyEvent.KEYCODE_DPAD_LEFT)
        put("ArrowDown", KeyEvent.KEYCODE_DPAD_DOWN)
        put("ArrowUp", KeyEvent.KEYCODE_DPAD_UP)
        put("ContextMenu", KeyEvent.KEYCODE_MENU)
        put("NumpadDivide", KeyEvent.KEYCODE_NUMPAD_DIVIDE)
        put("NumpadMultiply", KeyEvent.KEYCODE_NUMPAD_MULTIPLY)
        put("NumpadSubtract", KeyEvent.KEYCODE_NUMPAD_SUBTRACT)
        put("NumpadAdd", KeyEvent.KEYCODE_NUMPAD_ADD)
        put("NumpadDecimal", KeyEvent.KEYCODE_NUMPAD_DOT)
        put("NumpadComma", KeyEvent.KEYCODE_NUMPAD_COMMA)
        put("NumpadEqual", KeyEvent.KEYCODE_NUMPAD_EQUALS)
        for (digit in 0..9) put("Numpad$digit", KeyEvent.KEYCODE_NUMPAD_0 + digit)
        for (fn in 1..12) put("F$fn", KeyEvent.KEYCODE_F1 + (fn - 1))

        put("MediaPlayPause", KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        put("MediaStop", KeyEvent.KEYCODE_MEDIA_STOP)
        put("MediaTrackNext", KeyEvent.KEYCODE_MEDIA_NEXT)
        put("MediaTrackPrevious", KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        put("AudioVolumeUp", KeyEvent.KEYCODE_VOLUME_UP)
        put("AudioVolumeDown", KeyEvent.KEYCODE_VOLUME_DOWN)
        put("AudioVolumeMute", KeyEvent.KEYCODE_MUTE)
    }

    fun keyCodeOf(code: String): Int? = KEYCODES[code]

    /** Bit de `metaState` que activa [code] si es una tecla modificadora. */
    fun metaStateFor(code: String): Int? = when (code) {
        "ShiftLeft", "ShiftRight" -> KeyEvent.META_SHIFT_ON
        "ControlLeft", "ControlRight" -> KeyEvent.META_CTRL_ON
        "AltLeft", "AltRight" -> KeyEvent.META_ALT_ON
        "MetaLeft", "MetaRight", "OSLeft", "OSRight" -> KeyEvent.META_META_ON
        else -> null
    }
}
