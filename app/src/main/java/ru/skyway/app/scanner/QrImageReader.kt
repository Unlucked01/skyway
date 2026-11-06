package ru.skyway.app.scanner
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.*
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

suspend fun readQrImage(context:Context,uri:Uri):ByteArray = withContext(Dispatchers.IO) {
    val limit=20*1024*1024
    val bytes=context.contentResolver.openInputStream(uri)?.use { stream ->
        val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192)
        while(true) { val n=stream.read(buffer);if(n<0) break;require(out.size()+n<=limit) { "Изображение больше 20 МиБ" };out.write(buffer,0,n) }
        out.toByteArray()
    } ?: error("Не удалось прочитать изображение")
    val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
    BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
    require(bounds.outWidth>0 && bounds.outHeight>0) { "Повреждённое изображение" }
    var sample=1;while(maxOf(bounds.outWidth,bounds.outHeight)/sample>2048) sample*=2
    val decoded=BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply { inSampleSize=sample }) ?: error("Изображение не читается")
    val exif=runCatching { ExifInterface(java.io.ByteArrayInputStream(bytes)) }.getOrNull()
    val transform=Matrix().apply { if(exif?.isFlipped==true) postScale(-1f,1f);postRotate((exif?.rotationDegrees?:0).toFloat()) }
    val bitmap=if(transform.isIdentity) decoded else Bitmap.createBitmap(decoded,0,0,decoded.width,decoded.height,transform,true).also { if(it!==decoded) decoded.recycle() }
    val scanner=BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build())
    // Read immediately under the picker's temporary grant; retain no external URI.
    suspendCancellableCoroutine { cont ->
        scanner.process(InputImage.fromBitmap(bitmap,0)).addOnSuccessListener { codes ->
            if(cont.isActive) {
                val raw=codes.mapNotNull { it.rawValue }.distinct()
                if(raw.size==1) cont.resume(raw.single().toByteArray(Charsets.UTF_8))
                else cont.resumeWithException(IllegalArgumentException(if(raw.isEmpty()) "QR-код не найден" else "Выберите изображение с одним QR-кодом"))
            }
        }.addOnFailureListener { if(cont.isActive) cont.resumeWithException(IllegalArgumentException("Не удалось распознать изображение")) }
            .addOnCompleteListener { scanner.close();bitmap.recycle() }
    }
}
