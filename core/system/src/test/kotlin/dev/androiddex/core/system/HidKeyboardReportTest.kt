package dev.androiddex.core.system

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HidKeyboardReportTest {

    @Test
    fun `envia la tecla pulsada en el primer hueco`() {
        val report = HidKeyboardReport()
        val bytes = report.keyDown(HidKeyMap.usageOf("KeyA")!!)
        assertArrayEquals(byteArrayOf(0, 0, 0x04, 0, 0, 0, 0, 0), bytes)
    }

    @Test
    fun `modificadores van en el byte de mascara y no ocupan hueco`() {
        val report = HidKeyboardReport()
        val shift = report.keyDown(HidKeyMap.USAGE_LEFT_SHIFT)!!
        assertEquals(0x02, shift[0].toInt())
        assertArrayEquals(ByteArray(6), shift.copyOfRange(2, 8))

        val a = report.keyDown(HidKeyMap.usageOf("KeyA")!!)!!
        assertEquals(0x02, a[0].toInt())
        assertEquals(0x04, a[2].toInt())

        val releaseShift = report.keyUp(HidKeyMap.USAGE_LEFT_SHIFT)!!
        assertEquals(0x00, releaseShift[0].toInt())
        assertEquals(0x04, releaseShift[2].toInt())
    }

    @Test
    fun `ignora pulsaciones y sueltas repetidas`() {
        val report = HidKeyboardReport()
        assertNull(report.keyUp(0x04))
        assertNull(report.releaseAll())
        report.keyDown(HidKeyMap.USAGE_LEFT_CTRL)
        assertNull(report.keyDown(HidKeyMap.USAGE_LEFT_CTRL))
        val a = report.keyDown(HidKeyMap.usageOf("KeyA")!!)
        assertNull(report.keyDown(HidKeyMap.usageOf("KeyA")!!))
        assertEquals(0x01, a!![0].toInt())
    }

    @Test
    fun `seis teclas caben y la septima activa error rollover`() {
        val report = HidKeyboardReport()
        val usages = listOf("KeyA", "KeyB", "KeyC", "KeyD", "KeyE", "KeyF").map {
            HidKeyMap.usageOf(it)!!
        }
        usages.forEach { report.keyDown(it) }
        val full = report.keyUp(HidKeyMap.usageOf("KeyF")!!)!!
        assertEquals(0, full[0].toInt())
        report.keyDown(HidKeyMap.usageOf("KeyF")!!)

        val seventh = report.keyDown(HidKeyMap.usageOf("KeyG")!!)!!
        for (index in 2 until 8) {
            assertEquals(HidKeyboardReport.ERROR_ROLLOVER, seventh[index].toInt())
        }

        // Al soltar una vuelve el report normal con las seis restantes.
        val back = report.keyUp(HidKeyMap.usageOf("KeyA")!!)!!
        val keys = back.copyOfRange(2, 8).map { it.toInt() }
        assertEquals(listOf(0x05, 0x06, 0x07, 0x08, 0x09, 0x0A), keys)
    }

    @Test
    fun `releaseAll suelta modificadores y teclas`() {
        val report = HidKeyboardReport()
        report.keyDown(HidKeyMap.USAGE_LEFT_SHIFT)
        report.keyDown(HidKeyMap.usageOf("KeyA")!!)
        assertArrayEquals(ByteArray(8), report.releaseAll())
        assertNull(report.releaseAll())
    }

    @Test
    fun `ignora usages fuera de rango o cero`() {
        val report = HidKeyboardReport()
        assertNull(report.keyDown(0))
        assertNull(report.keyDown(-1))
        assertNull(report.keyDown(0x100))
    }
}
