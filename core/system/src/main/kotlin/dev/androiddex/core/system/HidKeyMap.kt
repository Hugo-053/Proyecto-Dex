package dev.androiddex.core.system

/**
 * Traduce `KeyboardEvent.code` (W3C UI Events) al usage HID de la página
 * 0x07 (Keyboard/Keypad). Se usa la tecla física y no `event.key`, de modo
 * que el layout del teclado Android decide el carácter final (tildes, ñ,
 * teclas muertas, etc.), igual que un teclado USB real.
 *
 * El descriptor HID que crea [DexHidKeyboard] declara usages 0..0x65, así que
 * solo se mapean teclas dentro de ese rango. Las que queden fuera (multimedia,
 * teclado numérico especial) las resuelve el fallback de [AndroidKeyMap].
 *
 * Objeto puro (sin API de Android) para poder probarlo en JVM.
 */
object HidKeyMap {

    const val USAGE_LEFT_CTRL = 0xE0
    const val USAGE_LEFT_SHIFT = 0xE1
    const val USAGE_LEFT_ALT = 0xE2
    const val USAGE_LEFT_GUI = 0xE3
    const val USAGE_RIGHT_CTRL = 0xE4
    const val USAGE_RIGHT_SHIFT = 0xE5
    const val USAGE_RIGHT_ALT = 0xE6
    const val USAGE_RIGHT_GUI = 0xE7
    const val USAGE_V = 0x19

    private val USAGES: Map<String, Int> = buildMap {
        // Letras: KeyA..KeyZ -> 0x04..0x1D
        ('A'..'Z').forEachIndexed { index, letter ->
            put("Key$letter", 0x04 + index)
        }
        // Dígitos: Digit1..Digit9 -> 0x1E..0x26, Digit0 -> 0x27
        for (digit in 1..9) put("Digit$digit", 0x1E + (digit - 1))
        put("Digit0", 0x27)

        put("Enter", 0x28)
        put("Escape", 0x29)
        put("Backspace", 0x2A)
        put("Tab", 0x2B)
        put("Space", 0x2C)
        put("Minus", 0x2D)
        put("Equal", 0x2E)
        put("BracketLeft", 0x2F)
        put("BracketRight", 0x30)
        put("Backslash", 0x31)
        put("IntlHash", 0x32)
        put("Semicolon", 0x33)
        put("Quote", 0x34)
        put("Backquote", 0x35)
        put("Comma", 0x36)
        put("Period", 0x37)
        put("Slash", 0x38)
        put("CapsLock", 0x39)

        // F1..F12 -> 0x3A..0x45
        for (fn in 1..12) put("F$fn", 0x3A + (fn - 1))

        put("PrintScreen", 0x46)
        put("ScrollLock", 0x47)
        put("Pause", 0x48)
        put("Insert", 0x49)
        put("Home", 0x4A)
        put("PageUp", 0x4B)
        put("Delete", 0x4C)
        put("End", 0x4D)
        put("PageDown", 0x4E)
        put("ArrowRight", 0x4F)
        put("ArrowLeft", 0x50)
        put("ArrowDown", 0x51)
        put("ArrowUp", 0x52)
        put("NumLock", 0x53)
        put("NumpadDivide", 0x54)
        put("NumpadMultiply", 0x55)
        put("NumpadSubtract", 0x56)
        put("NumpadAdd", 0x57)
        put("NumpadEnter", 0x58)
        for (digit in 1..9) put("Numpad$digit", 0x59 + (digit - 1))
        put("Numpad0", 0x62)
        put("NumpadDecimal", 0x63)
        put("IntlBackslash", 0x64)
        put("ContextMenu", 0x65)

        put("ControlLeft", USAGE_LEFT_CTRL)
        put("ShiftLeft", USAGE_LEFT_SHIFT)
        put("AltLeft", USAGE_LEFT_ALT)
        put("MetaLeft", USAGE_LEFT_GUI)
        put("OSLeft", USAGE_LEFT_GUI)
        put("ControlRight", USAGE_RIGHT_CTRL)
        put("ShiftRight", USAGE_RIGHT_SHIFT)
        put("AltRight", USAGE_RIGHT_ALT)
        put("MetaRight", USAGE_RIGHT_GUI)
        put("OSRight", USAGE_RIGHT_GUI)
    }

    /** Usage HID para la tecla física [code], o null si no está soportada. */
    fun usageOf(code: String): Int? = USAGES[code]

    /** Índice del usage HID dentro de la lista de [usages] (para tests). */
    internal val supportedUsages: Set<Int> get() = USAGES.values.toSet()
}
