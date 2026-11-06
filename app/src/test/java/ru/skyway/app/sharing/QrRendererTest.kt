package ru.skyway.app.sharing

import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import org.junit.Assert.assertArrayEquals
import org.junit.Test
import ru.skyway.app.model.TripCodec
import ru.skyway.app.testing.Fixtures

class QrRendererTest {
    @Test
    fun unicodeImageRoundTrip() {
        val base = Fixtures.trip
        val trip = base.copy(flight = base.flight.copy(airline = "я".repeat(48), baggage = "ю".repeat(64)))
        val payload = TripCodec.encode(trip)

        val matrix = QrRenderer.render(payload)
        val pixels = IntArray(matrix.width * matrix.height) { index ->
            if (matrix[index % matrix.width, index / matrix.width]) 0xff000000.toInt() else 0xffffffff.toInt()
        }
        val source = RGBLuminanceSource(matrix.width, matrix.height, pixels)
        val result = MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(source)))

        assertArrayEquals(payload, result.text.toByteArray(Charsets.UTF_8))
    }
}
