package ru.skyway.app.sharing

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

object QrRenderer {
    private const val SCALE = 6

    fun render(payload: ByteArray): BitMatrix {
        require(payload.size <= 2048)
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 4,
        )
        val modules = QRCodeWriter().encode(String(payload, Charsets.UTF_8), BarcodeFormat.QR_CODE, 0, 0, hints)
        return BitMatrix(modules.width * SCALE, modules.height * SCALE).apply {
            for (y in 0 until modules.height) {
                for (x in 0 until modules.width) {
                    if (modules[x, y]) setRegion(x * SCALE, y * SCALE, SCALE, SCALE)
                }
            }
        }
    }
}
