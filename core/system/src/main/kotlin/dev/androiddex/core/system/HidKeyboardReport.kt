package dev.androiddex.core.system

/**
 * Estado de un teclado HID (boot keyboard, 6KRO) y generación del report de
 * 8 bytes que espera el kernel:
 *
 * - byte 0: máscara de modificadores (bit 0 = Ctrl izq., 1 = Shift izq.,
 *   2 = Alt izq., 3 = GUI izq., 4..7 = equivalentes derechos).
 * - byte 1: reservado (0).
 * - bytes 2..7: hasta 6 usages de tecla pulsados; 0 = hueco libre.
 *
 * Si hay más de 6 teclas pulsadas se envía el estado de error rollover
 * (0x01 en los seis huecos), igual que un teclado físico.
 *
 * Clase pura (sin API de Android) para poder probarla en JVM.
 */
class HidKeyboardReport {

    private val pressed = LinkedHashSet<Int>()
    private var modifierBits = 0

    @Synchronized
    fun keyDown(usage: Int): ByteArray? {
        if (usage !in 0..0xFF || usage == 0) return null
        if (isModifier(usage)) {
            val bit = 1 shl (usage - MODIFIER_FIRST)
            val next = modifierBits or bit
            if (next == modifierBits) return null
            modifierBits = next
            return build()
        }
        return if (pressed.add(usage)) build() else null
    }

    @Synchronized
    fun keyUp(usage: Int): ByteArray? {
        if (usage !in 0..0xFF) return null
        if (isModifier(usage)) {
            val bit = 1 shl (usage - MODIFIER_FIRST)
            val next = modifierBits and bit.inv()
            if (next == modifierBits) return null
            modifierBits = next
            return build()
        }
        return if (pressed.remove(usage)) build() else null
    }

    /** Suelta todas las teclas y modificadores; null si ya estaba vacío. */
    @Synchronized
    fun releaseAll(): ByteArray? {
        if (pressed.isEmpty() && modifierBits == 0) return null
        pressed.clear()
        modifierBits = 0
        return build()
    }

    private fun build(): ByteArray {
        val report = ByteArray(REPORT_SIZE)
        report[0] = modifierBits.toByte()
        if (pressed.size > MAX_KEYS) {
            for (index in 0 until MAX_KEYS) {
                report[2 + index] = ERROR_ROLLOVER.toByte()
            }
        } else {
            var index = 0
            for (usage in pressed) {
                report[2 + index] = usage.toByte()
                index++
            }
        }
        return report
    }

    companion object {
        const val REPORT_SIZE = 8
        const val MAX_KEYS = 6
        const val ERROR_ROLLOVER = 0x01
        const val MODIFIER_FIRST = 0xE0
        const val MODIFIER_LAST = 0xE7

        fun isModifier(usage: Int): Boolean = usage in MODIFIER_FIRST..MODIFIER_LAST
    }
}
