package dev.androiddex.feature.desktop

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * QR de emparejamiento del enlace de sesión.
 *
 * Se genera en el móvil para no enviar la URL ni el PIN a ningún servicio
 * externo. El receptor puede escanearlo con la cámara del portátil o abrir el
 * enlace copiado con el botón de al lado.
 */
@Composable
internal fun PairingQrCode(
    content: String,
    modifier: Modifier = Modifier,
) {
    val bitmap = remember(content) { encodeQr(content) } ?: return
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = "Código QR del enlace de sesión",
        contentScale = ContentScale.Fit,
        modifier = modifier
            .background(Color.White)
            .padding(8.dp),
    )
}

private fun encodeQr(
    content: String,
    sizePx: Int = 512,
): Bitmap? = runCatching {
    val matrix = QRCodeWriter().encode(
        content,
        BarcodeFormat.QR_CODE,
        sizePx,
        sizePx,
        mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 2,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        ),
    )
    val pixels = IntArray(sizePx * sizePx)
    for (y in 0 until sizePx) {
        val row = y * sizePx
        for (x in 0 until sizePx) {
            pixels[row + x] = if (matrix[x, y]) {
                android.graphics.Color.BLACK
            } else {
                android.graphics.Color.WHITE
            }
        }
    }
    Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
        setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
    }
}.getOrNull()
