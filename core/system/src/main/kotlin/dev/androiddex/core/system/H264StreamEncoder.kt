package dev.androiddex.core.system

import android.content.Context
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import java.nio.ByteBuffer

data class H264Config(
    val codec: String,
    val width: Int,
    val height: Int,
    val avcC: ByteArray,
)

/**
 * Codifica un display virtual con MediaCodec (H.264) y entrega NALs en
 * formato AVCC, listas para WebCodecs.
 *
 * El display escribe directamente en la Surface de entrada del encoder, igual
 * que scrcpy, así que no hay copias de frames por CPU.
 */
class H264StreamEncoder(
    private val baseContext: Context,
    private val width: Int = 1920,
    private val height: Int = 1080,
    private val densityDpi: Int = 240,
    private val bitrate: Int = 8_000_000,
    private val frameRate: Int = 60,
    private val tag: String = "AndroidDexEncoder",
    private val displayFactory: ((Surface) -> VirtualDisplay)? = null,
) {

    interface Listener {
        fun onConfig(config: H264Config)
        fun onFrame(data: ByteArray, keyFrame: Boolean, presentationTimeUs: Long)
        fun onError(error: Throwable)
    }

    private val running = java.util.concurrent.atomic.AtomicBoolean(false)
    private var codec: MediaCodec? = null
    private var inputSurface: Surface? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var drainThread: Thread? = null
    @Volatile private var currentBitrate = bitrate

    private var sps: ByteArray? = null
    private var pps: ByteArray? = null
    private var configSent = false

    val displayId: Int
        get() = virtualDisplay?.display?.displayId ?: -1

    /**
     * `uniqueId` del display virtual (`Display.getUniqueId()`, @TestApi), que
     * es la clave para asociar el teclado UHID al display en API 35+.
     */
    val displayUniqueId: String?
        get() = runCatching {
            virtualDisplay?.display?.let { display ->
                display.javaClass.getMethod("getUniqueId").invoke(display) as? String
            }
        }.getOrNull()

    val activeBitrate: Int get() = currentBitrate

    @Synchronized
    fun start(listener: Listener) {
        check(!running.get()) { "El encoder ya está en marcha" }
        running.set(true)
        configSent = false
        sps = null
        pps = null
        currentBitrate = bitrate

        val mediaCodec = try {
            createCodec()
        } catch (t: Throwable) {
            running.set(false)
            throw t
        }
        codec = mediaCodec
        val surface = mediaCodec.createInputSurface()
        inputSurface = surface
        mediaCodec.start()

        drainThread = Thread({ drainLoop(listener) }, "AndroidDex-Encode").apply {
            isDaemon = true
            start()
        }

        try {
            virtualDisplay = displayFactory?.invoke(surface) ?: ShellDisplays.create(
                baseContext = baseContext,
                name = "Android-Dex Stream",
                widthPx = width,
                heightPx = height,
                densityDpi = densityDpi,
                surface = surface,
                tag = tag,
            )
        } catch (t: Throwable) {
            Log.e(tag, "No se pudo crear el display de streaming", t)
            stop()
            throw t
        }
        Log.i(tag, "Streaming iniciado: display=${displayId} ${width}x$height @ $densityDpi dpi, " +
            "${bitrate / 1_000_000} Mbps, ${frameRate} fps")
    }

    fun requestKeyFrame() {
        runCatching {
            val params = Bundle().apply {
                putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
            }
            codec?.setParameters(params)
        }.onFailure {
            Log.w(tag, "No se pudo pedir keyframe", it)
        }
    }

    /**
     * Ajuste de bitrate en caliente. Algunos codecs OEM ignoran el parámetro;
     * en ese caso se conserva el valor anterior y el stream sigue operativo.
     */
    fun setBitrate(target: Int): Boolean {
        val value = target.coerceIn(MIN_BITRATE, MAX_BITRATE)
        if (value == currentBitrate) return true
        return runCatching {
            codec?.setParameters(Bundle().apply {
                putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, value)
            }) ?: return false
            currentBitrate = value
            true
        }.onFailure {
            Log.w(tag, "El codec no aceptó bitrate=$value", it)
        }.getOrDefault(false)
    }

    @Synchronized
    fun stop() {
        if (!running.getAndSet(false)) return
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { inputSurface?.release() }
        inputSurface = null
        drainThread?.let { thread ->
            runCatching { thread.join(1500) }
        }
        drainThread = null
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        codec = null
        Log.i(tag, "Streaming detenido")
    }

    private fun createCodec(): MediaCodec {
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val format = newFormat(cbr = true)
        return try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec
        } catch (t: Throwable) {
            Log.w(tag, "CBR rechazado, probando VBR", t)
            runCatching { codec.reset() }
            codec.configure(newFormat(cbr = false), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec
        }
    }

    private fun newFormat(cbr: Boolean): MediaFormat =
        MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface,
            )
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, frameRate)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            // Sin frames nuevos (pantalla estática) el encoder no emite nada;
            // repetir el último frame mantiene vivo el stream y evita que el
            // receptor se quede en negro hasta que algo se mueva.
            setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000L)
            if (cbr) {
                setInteger(
                    MediaFormat.KEY_BITRATE_MODE,
                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR,
                )
            }
        }

    private fun drainLoop(listener: Listener) {
        val bufferInfo = MediaCodec.BufferInfo()
        val start = SystemClock.elapsedRealtime()
        var frames = 0
        try {
            while (running.get()) {
                val codec = this.codec ?: break
                when (val index = codec.dequeueOutputBuffer(bufferInfo, 10_000)) {
                    MediaCodec.INFO_TRY_AGAIN_LATER -> Unit

                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        readCodecSpecificData(codec.outputFormat)
                        emitConfigIfReady(listener)
                    }

                    else -> if (index >= 0) {
                        val buffer = codec.getOutputBuffer(index)
                        if (buffer != null && bufferInfo.size > 0) {
                            buffer.position(bufferInfo.offset)
                            buffer.limit(bufferInfo.offset + bufferInfo.size)
                            val bytes = ByteArray(bufferInfo.size)
                            buffer.get(bytes)
                            if (handleOutput(bytes, bufferInfo, listener)) frames++
                        }
                        codec.releaseOutputBuffer(index, false)
                        if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                }
                if (frames == 60) {
                    val elapsed = (SystemClock.elapsedRealtime() - start).coerceAtLeast(1)
                    Log.i(tag, "Encoder: ${frames * 1000 / elapsed} fps")
                    frames = 0
                }
            }
        } catch (t: Throwable) {
            if (running.get()) {
                Log.e(tag, "Fallo en el hilo del encoder", t)
                listener.onError(t)
            }
        }
    }

    private fun readCodecSpecificData(format: MediaFormat) {
        for (key in listOf("csd-0", "csd-1", "csd-2")) {
            val data = format.getByteBuffer(key)?.let { buffer ->
                val copy = ByteArray(buffer.remaining())
                buffer.get(copy)
                copy
            } ?: continue
            collectParameterSets(data)
        }
    }

    private fun collectParameterSets(data: ByteArray) {
        val nals = splitAnnexB(data)
        if (nals.isEmpty()) {
            when (data.firstOrNull()?.toInt()?.and(0x1F)) {
                7 -> sps = data
                8 -> pps = data
            }
            return
        }
        for (nal in nals) {
            when (nal.firstOrNull()?.toInt()?.and(0x1F)) {
                7 -> sps = nal
                8 -> pps = nal
            }
        }
    }

    private fun emitConfigIfReady(listener: Listener) {
        if (configSent) return
        val sps = this.sps ?: return
        val pps = this.pps ?: return
        if (sps.size < 4) return
        val avcC = buildAvcC(sps, pps)
        val codecName = "avc1.%02X%02X%02X".format(sps[1], sps[2], sps[3])
        configSent = true
        Log.i(tag, "Config H.264: $codecName avcC=${avcC.size} bytes")
        listener.onConfig(H264Config(codecName, width, height, avcC))
    }

    private fun handleOutput(
        data: ByteArray,
        bufferInfo: MediaCodec.BufferInfo,
        listener: Listener,
    ): Boolean {
        val keyFrame = bufferInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
        val nals = splitAnnexB(data)
        if (nals.isEmpty()) return false

        // El encoder puede incluir SPS/PPS dentro del primer keyframe.
        val frameNals = ArrayList<ByteArray>(nals.size)
        for (nal in nals) {
            when (nal.firstOrNull()?.toInt()?.and(0x1F)) {
                7 -> sps = nal
                8 -> pps = nal
                else -> frameNals.add(nal)
            }
        }
        emitConfigIfReady(listener)
        if (frameNals.isEmpty()) return false

        val out = ByteArray(frameNals.sumOf { 4 + it.size })
        var offset = 0
        for (nal in frameNals) {
            val size = nal.size
            out[offset] = (size ushr 24).toByte()
            out[offset + 1] = (size ushr 16).toByte()
            out[offset + 2] = (size ushr 8).toByte()
            out[offset + 3] = size.toByte()
            System.arraycopy(nal, 0, out, offset + 4, size)
            offset += 4 + size
        }
        listener.onFrame(out, keyFrame, bufferInfo.presentationTimeUs)
        return true
    }

    private fun splitAnnexB(data: ByteArray): List<ByteArray> {
        if (data.isEmpty()) return emptyList()
        val starts = ArrayList<Int>()
        var i = 0
        while (i + 2 < data.size) {
            if (data[i] == 0.toByte() && data[i + 1] == 0.toByte() && data[i + 2] == 1.toByte()) {
                starts.add(i)
                i += 3
            } else {
                i++
            }
        }
        if (starts.isEmpty()) {
            return listOf(data.copyOf())
        }
        val nals = ArrayList<ByteArray>(starts.size)
        for ((position, start) in starts.withIndex()) {
            val bodyStart = start + 3
            val bodyEnd = if (position + 1 < starts.size) starts[position + 1] else data.size
            var end = bodyEnd
            // Los start codes de 4 bytes dejan un 0x00 al final del NAL anterior.
            while (end > bodyStart && data[end - 1] == 0.toByte()) end--
            if (end > bodyStart) {
                nals.add(data.copyOfRange(bodyStart, end))
            }
        }
        return nals
    }

    private fun buildAvcC(sps: ByteArray, pps: ByteArray): ByteArray {
        val size = 11 + sps.size + pps.size
        val out = ByteArray(size)
        out[0] = 1
        out[1] = sps[1]
        out[2] = sps[2]
        out[3] = sps[3]
        out[4] = 0xFF.toByte() // lengthSizeMinusOne = 3
        out[5] = 0xE1.toByte() // numOfSequenceParameterSets = 1
        out[6] = (sps.size shr 8).toByte()
        out[7] = sps.size.toByte()
        System.arraycopy(sps, 0, out, 8, sps.size)
        var offset = 8 + sps.size
        out[offset++] = 1 // numOfPictureParameterSets
        out[offset++] = (pps.size shr 8).toByte()
        out[offset++] = pps.size.toByte()
        System.arraycopy(pps, 0, out, offset, pps.size)
        return out
    }

    private fun ByteBuffer.remainingBytes(): ByteArray {
        val copy = ByteArray(remaining())
        get(copy)
        return copy
    }

    private companion object {
        const val MIN_BITRATE = 1_500_000
        const val MAX_BITRATE = 8_000_000
    }
}
