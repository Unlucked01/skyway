package ru.skyway.app.sharing
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.common.BitMatrix
object QrRenderer {
    fun render(payload:ByteArray):BitMatrix {
        require(payload.size<=2048)
        val small=QRCodeWriter().encode(String(payload,Charsets.UTF_8),BarcodeFormat.QR_CODE,0,0,
            mapOf(EncodeHintType.CHARACTER_SET to "UTF-8",EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,EncodeHintType.MARGIN to 4))
        val scale=6
        return BitMatrix(small.width*scale,small.height*scale).apply {
            for(y in 0 until small.height) for(x in 0 until small.width) if(small[x,y]) setRegion(x*scale,y*scale,scale,scale)
        }
    }
}
