package com.smenaday.app.core.export

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.core.graphics.set
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** Генерация QR-кода (ZXing) из строки-payload. */
object QrCodeGenerator {

    /**
     * Рендерит payload в Bitmap size×size.
     * @return null при ошибке кодирования.
     */
    fun generate(payload: String, size: Int = 2048): Bitmap? {
        return try {
            val hints = mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L,
                EncodeHintType.MARGIN to 2
            )
            val matrix = QRCodeWriter().encode(
                payload, BarcodeFormat.QR_CODE, size, size, hints
            )
            val bitmap = createBitmap(size, size, Bitmap.Config.RGB_565)
            for (x in 0 until size) {
                for (y in 0 until size) {
                    bitmap[x, y] = if (matrix[x, y]) Color.BLACK else Color.WHITE
                }
            }
            bitmap
        } catch (t: Throwable) {
            null
        }
    }
}
