package ru.skyway.app.sharing
import com.google.zxing.*
import com.google.zxing.common.*
import org.junit.Assert.*
import org.junit.Test
import ru.skyway.app.model.*
class QrRendererTest {
    @Test fun unicodeImageRoundTrip() {
        val f=Wire.json.decodeFromString<SearchResponse>(javaClass.getResource("/search-valid.json")!!.readText()).flights.first()
        val trip=SavedTrip("12345678-1234-1234-1234-123456789abc",f.copy(airline="я".repeat(48),baggage="ю".repeat(64)),"2026-11-05T00:00:00Z")
        val payload=TripCodec.encode(trip)
        val matrix=QrRenderer.render(payload)
        val pixels=IntArray(matrix.width*matrix.height) { i->if(matrix[i%matrix.width,i/matrix.width]) 0xff000000.toInt() else 0xffffffff.toInt() }
        val result=MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(matrix.width,matrix.height,pixels))))
        assertArrayEquals(payload,result.text.toByteArray(Charsets.UTF_8))
    }
}
