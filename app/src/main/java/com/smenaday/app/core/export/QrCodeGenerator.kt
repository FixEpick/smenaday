package com.smenaday.app.core.export

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

/** Генерация QR-кода (ZXing) из строки-payload. */
object QrCodeGenerator {

    /**
     * Рендерит payload в Bitmap size×size.
     * @return null при ошибке кодирования.
     */
    fun generate(payload: String, size: Int = 512): Bitmap? {
        return try {
            val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, size, size)
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
            for (x in 0 until size) {
                for (y in 0 until size) {
                    bitmap.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
                }
            }
            bitmap
        } catch (t: Throwable) {
            null
        }
    }
}
