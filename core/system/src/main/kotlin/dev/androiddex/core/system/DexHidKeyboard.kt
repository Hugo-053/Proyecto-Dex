package dev.androiddex.core.system

import android.content.Context
import android.os.Build
import android.system.Os
import android.system.OsConstants
import android.util.Log
import java.io.FileDescriptor
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Teclado HID virtual creado con UHID (`/dev/uhid`) desde el helper (uid shell).
 *
 * Android lo trata como un teclado físico real: funciona en apps, IMEs,
 * juegos y WebViews que ignoran `KeyEvent` inyectados, y los modificadores y
 * la repetición los gestiona el propio framework.
 *
 * En Android 15+ (API 35) el teclado se asocia al display virtual con
 * `InputManager.addUniqueIdAssociationByPort` usando el nombre de puerto
 * (`phys`) como clave. Sin esa asociación los eventos irían al display
 * principal, por lo que en versiones anteriores no se usa UHID y
 * [DexStreamServer] recurre a la inyección de `KeyEvent`.
 *
 * Protocolo y descriptor de reporte derivados de scrcpy (Apache-2.0,
 * Genymobile/scrcpy, `app/src/uhid` y `app/src/hid/hid_keyboard.c`).
 */
class DexHidKeyboard(
    private val context: Context,
    private val displayUniqueId: String,
    private val tag: String = "AndroidDexHid",
) {

    private val report = HidKeyboardReport()
    private val lock = Any()
    private var descriptor: FileDescriptor? = null
    private var readerThread: Thread? = null
    private var closed = false
    private val inputPort = "androiddex:${Os.getpid()}"

    /** Crea el dispositivo UHID y lo asocia al display virtual. */
    fun open(): Boolean = synchronized(lock) {
        if (closed) return false
        if (descriptor != null) return true
        if (Build.VERSION.SDK_INT < DISPLAY_ASSOCIATION_MIN_API) {
            Log.i(
                tag,
                "UHID con display asociado requiere API $DISPLAY_ASSOCIATION_MIN_API " +
                    "(dispositivo en API ${Build.VERSION.SDK_INT})",
            )
            return false
        }
        val fd = try {
            Os.open("/dev/uhid", OsConstants.O_RDWR, 0)
        } catch (t: Throwable) {
            Log.w(tag, "No se pudo abrir /dev/uhid: ${t.message}")
            return false
        }
        try {
            writeAll(fd, buildCreate2())
        } catch (t: Throwable) {
            Log.w(tag, "UHID_CREATE2 falló: ${t.message}")
            closeQuietly(fd)
            return false
        }
        if (!associateDisplay()) {
            Log.w(tag, "No se pudo asociar el teclado HID al display; se descarta")
            closeQuietly(fd)
            return false
        }
        descriptor = fd
        startReader(fd)
        Log.i(tag, "Teclado HID listo: puerto=$inputPort display=$displayUniqueId")
        true
    }

    /** Devuelve false solo si no hay teclado abierto o falló la escritura. */
    fun keyDown(usage: Int): Boolean = synchronized(lock) {
        val fd = descriptor ?: return false
        val bytes = report.keyDown(usage) ?: return true
        writeInput(fd, bytes)
    }

    fun keyUp(usage: Int): Boolean = synchronized(lock) {
        val fd = descriptor ?: return false
        val bytes = report.keyUp(usage) ?: return true
        writeInput(fd, bytes)
    }

    /** Suelta todas las teclas y modificadores (pérdida de foco o desconexión). */
    fun releaseAll(): Boolean = synchronized(lock) {
        val fd = descriptor ?: return false
        val bytes = report.releaseAll() ?: return true
        writeInput(fd, bytes)
    }

    fun close() {
        val fd: FileDescriptor?
        val reader: Thread?
        synchronized(lock) {
            if (closed) return
            closed = true
            fd = descriptor
            descriptor = null
            reader = readerThread
            readerThread = null
        }
        if (fd != null) {
            runCatching { removeDisplayAssociation() }
            closeQuietly(fd)
        }
        reader?.interrupt()
        Log.i(tag, "Teclado HID cerrado")
    }

    private fun writeInput(fd: FileDescriptor, reportBytes: ByteArray): Boolean = try {
        writeAll(fd, buildInput2(reportBytes))
        true
    } catch (t: Throwable) {
        Log.w(tag, "No se pudo enviar el report HID: ${t.message}")
        false
    }

    private fun writeAll(fd: FileDescriptor, data: ByteArray) {
        var offset = 0
        while (offset < data.size) {
            val written = Os.write(fd, data, offset, data.size - offset)
            if (written <= 0) throw IllegalStateException("Escritura UHID vacía")
            offset += written
        }
    }

    private fun startReader(fd: FileDescriptor) {
        val thread = Thread({
            val buffer = ByteArray(UHID_EVENT_SIZE)
            try {
                while (!Thread.currentThread().isInterrupted) {
                    val read = Os.read(fd, buffer, 0, buffer.size)
                    if (read < 0) break
                    // Los eventos UHID_OUTPUT (LEDs) se drenan y se ignoran.
                }
            } catch (_: Throwable) {
                // Al cerrar el descriptor, read falla con EBADF: salida normal.
            }
        }, "AndroidDex-UhidReader").apply {
            isDaemon = true
            start()
        }
        readerThread = thread
    }

    private fun associateDisplay(): Boolean = runCatching {
        val manager = context.getSystemService(Context.INPUT_SERVICE)
            ?: throw IllegalStateException("InputManager no disponible")
        val method = manager.javaClass.getMethod(
            "addUniqueIdAssociationByPort",
            String::class.java,
            String::class.java,
        )
        method.invoke(manager, inputPort, displayUniqueId)
        true
    }.getOrElse {
        Log.w(tag, "addUniqueIdAssociationByPort falló: ${it.message}")
        false
    }

    private fun removeDisplayAssociation() {
        runCatching {
            val manager = context.getSystemService(Context.INPUT_SERVICE) ?: return
            val method = manager.javaClass.getMethod(
                "removeUniqueIdAssociationByPort",
                String::class.java,
            )
            method.invoke(manager, inputPort)
        }.onFailure {
            Log.w(tag, "removeUniqueIdAssociationByPort falló: ${it.message}")
        }
    }

    private fun closeQuietly(fd: FileDescriptor) {
        runCatching { Os.close(fd) }
    }

    /**
     * `struct uhid_create2_req` empaquetada en un `uhid_event`:
     * type(4) + name(128) + phys(64) + uniq(64) + rd_size(2) + bus(2) +
     * vendor(4) + product(4) + version(4) + country(4) + rd_data(rd_size).
     */
    private fun buildCreate2(): ByteArray {
        val buffer = ByteBuffer.allocate(CREATE2_FIXED_SIZE + HID_REPORT_DESCRIPTOR.size)
            .order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(UHID_CREATE2)
        putFixedAscii(buffer, DEVICE_NAME, 128, 127)
        putFixedAscii(buffer, inputPort, 64, 63)
        // uniq (64 bytes) queda a cero.
        buffer.position(4 + 128 + 64 + 64)
        buffer.putShort(HID_REPORT_DESCRIPTOR.size.toShort())
        buffer.putShort(BUS_VIRTUAL.toShort())
        buffer.putInt(VENDOR_ID)
        buffer.putInt(PRODUCT_ID)
        buffer.putInt(0) // version
        buffer.putInt(0) // country
        buffer.put(HID_REPORT_DESCRIPTOR)
        return buffer.array()
    }

    private fun putFixedAscii(
        buffer: ByteBuffer,
        value: String,
        fieldSize: Int,
        maxBytes: Int,
    ) {
        val bytes = value.toByteArray(Charsets.US_ASCII)
        buffer.put(bytes, 0, bytes.size.coerceAtMost(maxBytes))
        buffer.position(buffer.position() + (fieldSize - bytes.size.coerceAtMost(maxBytes)))
    }

    /** `struct uhid_input2_req`: type(4) + size(2) + data(size). */
    private fun buildInput2(reportBytes: ByteArray): ByteArray {
        val buffer = ByteBuffer.allocate(6 + reportBytes.size).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(UHID_INPUT2)
        buffer.putShort(reportBytes.size.toShort())
        buffer.put(reportBytes)
        return buffer.array()
    }

    companion object {
        /** `addUniqueIdAssociationByPort` existe desde Android 15 (API 35). */
        const val DISPLAY_ASSOCIATION_MIN_API = 35

        private const val UHID_INPUT2 = 12
        private const val UHID_CREATE2 = 11
        private const val BUS_VIRTUAL = 0x06
        private const val VENDOR_ID = 0
        private const val PRODUCT_ID = 0
        private const val DEVICE_NAME = "Android-Dex Keyboard"
        private const val CREATE2_FIXED_SIZE = 280
        private const val UHID_EVENT_SIZE = 4380

        /**
         * Descriptor de teclado boot (6KRO + LED) de scrcpy, con usages
         * 0x00..0x65 y 8 bytes de report de entrada.
         */
        private val HID_REPORT_DESCRIPTOR: ByteArray = intArrayOf(
            0x05, 0x01, // Usage Page (Generic Desktop)
            0x09, 0x06, // Usage (Keyboard)
            0xA1, 0x01, // Collection (Application)
            0x05, 0x07, // Usage Page (Key Codes)
            0x19, 0xE0, // Usage Minimum (224)
            0x29, 0xE7, // Usage Maximum (231)
            0x15, 0x00, // Logical Minimum (0)
            0x25, 0x01, // Logical Maximum (1)
            0x75, 0x01, // Report Size (1)
            0x95, 0x08, // Report Count (8)
            0x81, 0x02, // Input (Data, Variable, Absolute): Modifier byte
            0x75, 0x08, // Report Size (8)
            0x95, 0x01, // Report Count (1)
            0x81, 0x01, // Input (Constant): Reserved byte
            0x05, 0x08, // Usage Page (LEDs)
            0x19, 0x01, // Usage Minimum (1)
            0x29, 0x05, // Usage Maximum (5)
            0x75, 0x01, // Report Size (1)
            0x95, 0x05, // Report Count (5)
            0x91, 0x02, // Output (Data, Variable, Absolute): LED report
            0x75, 0x03, // Report Size (3)
            0x95, 0x01, // Report Count (1)
            0x91, 0x01, // Output (Constant): LED report padding
            0x05, 0x07, // Usage Page (Key Codes)
            0x19, 0x00, // Usage Minimum (0)
            0x29, 0x65, // Usage Maximum (101)
            0x15, 0x00, // Logical Minimum (0)
            0x25, 0x65, // Logical Maximum (101)
            0x75, 0x08, // Report Size (8)
            0x95, 0x06, // Report Count (6)
            0x81, 0x00, // Input (Data, Array): Keys
            0xC0, // End Collection
        ).map { it.toByte() }.toByteArray()
    }
}
