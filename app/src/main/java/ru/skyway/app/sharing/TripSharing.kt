package ru.skyway.app.sharing
import android.content.Context
import android.content.Intent
import android.content.ClipData
import android.graphics.*
import android.net.Uri
import androidx.core.content.FileProvider
import ru.skyway.app.model.*
import java.io.File
import java.util.UUID

fun qrBitmap(trip:SavedTrip):Bitmap {
    val m=QrRenderer.render(TripCodec.encode(trip))
    val pixels=IntArray(m.width*m.height) { i->if(m[i%m.width,i/m.width]) Color.BLACK else Color.WHITE }
    return Bitmap.createBitmap(pixels,m.width,m.height,Bitmap.Config.ARGB_8888)
}
fun exportTrip(context:Context,trip:SavedTrip):Uri {
    val dir=File(context.cacheDir,"exports").apply { mkdirs() }
    dir.listFiles()?.filter { System.currentTimeMillis()-it.lastModified()>7*86400000L }?.forEach { it.delete() }
    val qr=qrBitmap(trip);val width=maxOf(qr.width,1000);val output=Bitmap.createBitmap(width,qr.height+400,Bitmap.Config.ARGB_8888)
    val canvas=Canvas(output);canvas.drawColor(Color.WHITE)
    val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.BLACK;textSize=38f }
    canvas.drawText("SkyWay · ${trip.flight.origin.iata} → ${trip.flight.destination.iata}",40f,60f,paint)
    paint.textSize=28f
    canvas.drawText("${trip.flight.flightNumber} · ${trip.flight.priceLabel()}",40f,112f,paint)
    canvas.drawText(localTime(trip.flight.departureUtc,trip.flight.origin.timezone),40f,158f,paint)
    canvas.drawText("Получено ${trip.flight.fetchedAt}",40f,204f,paint)
    canvas.drawText("План поездки. Билет не приобретён",40f,250f,paint)
    canvas.drawBitmap(qr,(width-qr.width)/2f,320f,null)
    val file=File(dir,"skyway-${UUID.randomUUID()}.png")
    file.outputStream().use { output.compress(Bitmap.CompressFormat.PNG,100,it) }
    qr.recycle();output.recycle()
    return FileProvider.getUriForFile(context,"${context.packageName}.files",file)
}
fun shareTrip(context:Context,uri:Uri) {
    val send=Intent(Intent.ACTION_SEND).apply {
        type="image/png";putExtra(Intent.EXTRA_STREAM,uri)
        clipData=ClipData.newUri(context.contentResolver,"План поездки SkyWay",uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send,"Поделиться поездкой"))
}
