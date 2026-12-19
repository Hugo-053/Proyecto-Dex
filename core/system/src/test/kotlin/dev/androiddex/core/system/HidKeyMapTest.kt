package dev.androiddex.core.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HidKeyMapTest {

    @Test
    fun `mapea letras digitos y signos segun USB HID`() {
        assertEquals(0x04, HidKeyMap.usageOf("KeyA"))
        assertEquals(0x19, HidKeyMap.usageOf("KeyV"))
        assertEquals(HidKeyMap.USAGE_V, HidKeyMap.usageOf("KeyV"))
        assertEquals(0x1D, HidKeyMap.usageOf("KeyZ"))
        assertEquals(0x1E, HidKeyMap.usageOf("Digit1"))
        assertEquals(0x27, HidKeyMap.usageOf("Digit0"))
        assertEquals(0x2D, HidKeyMap.usageOf("Minus"))
        assertEquals(0x38, HidKeyMap.usageOf("Slash"))
        assertEquals(0x39, HidKeyMap.usageOf("CapsLock"))
        assertEquals(0x64, HidKeyMap.usageOf("IntlBackslash"))
        assertEquals(0x65, HidKeyMap.usageOf("ContextMenu"))
    }

    @Test
    fun `mapea edicion navegacion funcion y teclado numerico`() {
        assertEquals(0x28, HidKeyMap.usageOf("Enter"))
        assertEquals(0x29, HidKeyMap.usageOf("Escape"))
        assertEquals(0x2A, HidKeyMap.usageOf("Backspace"))
        assertEquals(0x2B, HidKeyMap.usageOf("Tab"))
        assertEquals(0x2C, HidKeyMap.usageOf("Space"))
        assertEquals(0x3A, HidKeyMap.usageOf("F1"))
        assertEquals(0x45, HidKeyMap.usageOf("F12"))
        assertEquals(0x4C, HidKeyMap.usageOf("Delete"))
        assertEquals(0x4A, HidKeyMap.usageOf("Home"))
        assertEquals(0x4D, HidKeyMap.usageOf("End"))
        assertEquals(0x4B, HidKeyMap.usageOf("PageUp"))
        assertEquals(0x4E, HidKeyMap.usageOf("PageDown"))
        assertEquals(0x4F, HidKeyMap.usageOf("ArrowRight"))
        assertEquals(0x50, HidKeyMap.usageOf("ArrowLeft"))
        assertEquals(0x51, HidKeyMap.usageOf("ArrowDown"))
        assertEquals(0x52, HidKeyMap.usageOf("ArrowUp"))
        assertEquals(0x53, HidKeyMap.usageOf("NumLock"))
        assertEquals(0x58, HidKeyMap.usageOf("NumpadEnter"))
        assertEquals(0x59, HidKeyMap.usageOf("Numpad1"))
        assertEquals(0x62, HidKeyMap.usageOf("Numpad0"))
        assertEquals(0x63, HidKeyMap.usageOf("NumpadDecimal"))
    }

    @Test
    fun `mapea modificadores izquierdos y derechos`() {
        assertEquals(0xE0, HidKeyMap.usageOf("ControlLeft"))
        assertEquals(0xE1, HidKeyMap.usageOf("ShiftLeft"))
        assertEquals(0xE2, HidKeyMap.usageOf("AltLeft"))
        assertEquals(0xE3, HidKeyMap.usageOf("MetaLeft"))
        assertEquals(0xE3, HidKeyMap.usageOf("OSLeft"))
        assertEquals(0xE4, HidKeyMap.usageOf("ControlRight"))
        assertEquals(0xE5, HidKeyMap.usageOf("ShiftRight"))
        assertEquals(0xE6, HidKeyMap.usageOf("AltRight"))
        assertEquals(0xE7, HidKeyMap.usageOf("MetaRight"))
        assertEquals(0xE7, HidKeyMap.usageOf("OSRight"))
        assertTrue(HidKeyboardReport.isModifier(0xE0))
        assertTrue(HidKeyboardReport.isModifier(0xE7))
    }

    @Test
    fun `todos los usages caben en el descriptor HID`() {
        // El descriptor declara teclas 0x00..0x65 y modificadores 0xE0..0xE7.
        HidKeyMap.supportedUsages.forEach { usage ->
            assertTrue(
                "usage fuera de rango: 0x${usage.toString(16)}",
                usage in 0x04..0x65 || HidKeyboardReport.isModifier(usage),
            )
        }
        // Teclas fuera del descriptor no se mapean por HID (las cubre AndroidKeyMap).
        assertNull(HidKeyMap.usageOf("MediaPlayPause"))
        assertNull(HidKeyMap.usageOf("F13"))
        assertNull(HidKeyMap.usageOf("IntlYen"))
        assertNull(HidKeyMap.usageOf("Unknown"))
    }
}
