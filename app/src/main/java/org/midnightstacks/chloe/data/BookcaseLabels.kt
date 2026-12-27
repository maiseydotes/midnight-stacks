package org.midnightstacks.chloe.data

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import java.io.OutputStream
import java.util.UUID

object BookcaseLabels {
    fun code(id: String): String = "midnightstacks://bookcase/$id"

    fun parse(value: String): String? {
        val uri = runCatching { Uri.parse(value) }.getOrNull() ?: return null
        if (uri.scheme != "midnightstacks" || uri.host != "bookcase" || uri.pathSegments.size != 1) return null
        val id = uri.pathSegments[0]
        return runCatching { UUID.fromString(id).toString() }.getOrNull()
    }

    fun writePdf(places: List<Bookcase>, rooms: List<RoomPlace>, output: OutputStream) {
        val document = PdfDocument()
        val writer = MultiFormatWriter()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        places.forEachIndexed { index, place ->
            val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, index + 1).create())
            val canvas = page.canvas
            canvas.drawColor(Color.WHITE)
            val matrix = writer.encode(code(place.id), BarcodeFormat.QR_CODE, 380, 380)
            val pixels = IntArray(380 * 380) { offset -> if (matrix[offset % 380, offset / 380]) Color.BLACK else Color.WHITE }
            val bitmap = Bitmap.createBitmap(pixels, 380, 380, Bitmap.Config.ARGB_8888)
            canvas.drawBitmap(bitmap, 108f, 170f, paint)
            paint.color = Color.BLACK
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 30f
            canvas.drawText(rooms.firstOrNull { it.id == place.roomId }?.name ?: "Room", 297f, 110f, paint)
            canvas.drawText(place.name, 297f, 625f, paint)
            paint.textSize = 12f
            canvas.drawText("Midnight Stacks bookcase label", 297f, 652f, paint)
            document.finishPage(page)
            bitmap.recycle()
        }
        document.writeTo(output)
        document.close()
    }
}
