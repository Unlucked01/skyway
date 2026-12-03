package ru.skyway.app.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Reads exactly one QR code from an image URI string (photo picker / content provider). */
interface QrImageReader {
    suspend fun read(uri: String): ByteArray
}

class MlKitQrImageReader(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : QrImageReader {

    override suspend fun read(uri: String): ByteArray {
        val parsed = Uri.parse(uri)
        val bitmap = withContext(ioDispatcher) { decodeBitmap(readBytes(parsed)) }
        return scan(bitmap)
    }

    // Read immediately under the picker's temporary grant; retain no external URI.
    private fun readBytes(uri: Uri): ByteArray {
        val stream = context.contentResolver.openInputStream(uri) ?: error("Не удалось прочитать изображение")
        return stream.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                require(output.size() + count <= MAX_IMAGE_BYTES) { "Изображение больше 20 МиБ" }
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
    }

    private fun decodeBitmap(bytes: ByteArray): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Повреждённое изображение" }
        var sampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > MAX_SIDE) sampleSize *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            ?: error("Изображение не читается")

        val exif = runCatching { ExifInterface(ByteArrayInputStream(bytes)) }.getOrNull()
        val transform = Matrix().apply {
            if (exif?.isFlipped == true) postScale(-1f, 1f)
            postRotate((exif?.rotationDegrees ?: 0).toFloat())
        }
        if (transform.isIdentity) return decoded
        val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, transform, true)
        if (rotated !== decoded) decoded.recycle()
        return rotated
    }

    private suspend fun scan(bitmap: Bitmap): ByteArray {
        val options = BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        val scanner = BarcodeScanning.getClient(options)
        return suspendCancellableCoroutine { continuation ->
            scanner.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { codes ->
                    if (!continuation.isActive) return@addOnSuccessListener
                    val values = codes.mapNotNull { it.rawValue }.distinct()
                    when (values.size) {
                        1 -> continuation.resume(values.single().toByteArray(Charsets.UTF_8))
                        0 -> continuation.resumeWithException(IllegalArgumentException("QR-код не найден"))
                        else -> continuation.resumeWithException(
                            IllegalArgumentException("Выберите изображение с одним QR-кодом"),
                        )
                    }
                }
                .addOnFailureListener {
                    if (continuation.isActive) {
                        continuation.resumeWithException(IllegalArgumentException("Не удалось распознать изображение"))
                    }
                }
                .addOnCompleteListener {
                    scanner.close()
                    bitmap.recycle()
                }
        }
    }

    private companion object {
        const val MAX_IMAGE_BYTES = 20 * 1024 * 1024
        const val MAX_SIDE = 2048
    }
}
