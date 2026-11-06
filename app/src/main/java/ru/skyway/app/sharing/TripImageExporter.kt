package ru.skyway.app.sharing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.skyway.app.model.SavedTrip
import ru.skyway.app.model.TripCodec
import ru.skyway.app.model.localTime
import ru.skyway.app.model.priceLabel
import java.io.File
import java.io.OutputStream
import java.util.UUID

/** Renders a trip as a QR / PNG card and places it in app cache or a user-chosen document. */
interface TripImageExporter {
    suspend fun qrImage(trip: SavedTrip): ImageBitmap

    /** Writes the PNG into app cache and returns a FileProvider content:// URI for ACTION_SEND. */
    suspend fun exportForSharing(trip: SavedTrip): Uri

    /** Writes the PNG into a document the user picked via ACTION_CREATE_DOCUMENT. */
    suspend fun saveTo(trip: SavedTrip, target: Uri)

    fun suggestedFileName(trip: SavedTrip): String =
        "skyway-${trip.flight.origin.iata}-${trip.flight.destination.iata}-${trip.flight.flightNumber}.png"
}

class AndroidTripImageExporter(private val context: Context) : TripImageExporter {

    override suspend fun qrImage(trip: SavedTrip): ImageBitmap = withContext(Dispatchers.Default) {
        qrBitmap(trip).asImageBitmap()
    }

    override suspend fun exportForSharing(trip: SavedTrip): Uri = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, EXPORT_DIRECTORY).apply { mkdirs() }
        directory.listFiles()
            ?.filter { System.currentTimeMillis() - it.lastModified() > MAX_EXPORT_AGE_MILLIS }
            ?.forEach { it.delete() }
        val file = File(directory, "skyway-${UUID.randomUUID()}.png")
        file.outputStream().use { writePng(trip, it) }
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    }

    override suspend fun saveTo(trip: SavedTrip, target: Uri) = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.openOutputStream(target, "wt")
            ?: error("Не удалось открыть файл для записи")
        stream.use { writePng(trip, it) }
    }

    private fun writePng(trip: SavedTrip, output: OutputStream) {
        val card = renderCard(trip)
        try {
            check(card.compress(Bitmap.CompressFormat.PNG, 100, output)) { "PNG не записан" }
        } finally {
            card.recycle()
        }
    }

    private fun renderCard(trip: SavedTrip): Bitmap {
        val flight = trip.flight
        val qr = qrBitmap(trip)
        val width = maxOf(qr.width, 1000)
        val card = createBitmap(width, qr.height + 400)
        val canvas = Canvas(card)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 38f
        }
        canvas.drawText("SkyWay · ${flight.origin.iata} → ${flight.destination.iata}", 40f, 60f, paint)
        paint.textSize = 28f
        canvas.drawText("${flight.flightNumber} · ${flight.priceLabel()}", 40f, 112f, paint)
        canvas.drawText(localTime(flight.departureUtc, flight.origin.timezone), 40f, 158f, paint)
        canvas.drawText("Получено ${flight.fetchedAt}", 40f, 204f, paint)
        canvas.drawText("План поездки. Билет не приобретён", 40f, 250f, paint)
        canvas.drawBitmap(qr, (width - qr.width) / 2f, 320f, null)
        qr.recycle()
        return card
    }

    private fun qrBitmap(trip: SavedTrip): Bitmap {
        val matrix = QrRenderer.render(TripCodec.encode(trip))
        val pixels = IntArray(matrix.width * matrix.height) { index ->
            if (matrix[index % matrix.width, index / matrix.width]) Color.BLACK else Color.WHITE
        }
        return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
    }

    private companion object {
        const val EXPORT_DIRECTORY = "exports"
        const val MAX_EXPORT_AGE_MILLIS = 7 * 86_400_000L
    }
}
