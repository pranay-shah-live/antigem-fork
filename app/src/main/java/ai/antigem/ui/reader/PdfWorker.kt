package ai.antigem.ui.reader

import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.*
import androidx.compose.ui.geometry.Rect
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One transaction owns one seekable descriptor. No document state is shared between readers.
 * Only the current page crosses Binder, as a PNG through a caller-owned descriptor. */
class PdfWorker : Service() {
    override fun onBind(intent: Intent): IBinder = object : Binder() {
        @Synchronized
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code != PAGE || reply == null) return super.onTransact(code, data, reply, flags)
            val input = data.readFileDescriptor() ?: return false
            input.use {
                val index = data.readInt()
                val query = data.readString()
                val batch = data.readInt().coerceIn(1, 8)
                val crop = Rect(data.readFloat(), data.readFloat(), data.readFloat(), data.readFloat())
                val bounds = ArrayList<Rect>()
                val output = data.readFileDescriptor() ?: return false
                output.use {
                    val result = try {
                        PdfRenderer(input).use { pdf ->
                            val count = pdf.pageCount
                            require(count > 0)
                            val page = index.coerceIn(0, count - 1)
                            if (query != null && Build.VERSION.SDK_INT >= 35) {
                                var found = Triple(count, page, 0)
                                for (offset in 0 until minOf(count, batch)) {
                                    val target = (page + offset) % count
                                    pdf.openPage(target).use { p ->
                                        val matches = p.searchText(query)
                                        if (matches.isNotEmpty()) {
                                            found = Triple(count, target, matches.size)
                                            matches.asSequence().flatMap { it.bounds.asSequence() }.take(256).forEach { r ->
                                                bounds.add(Rect(r.left / p.width, r.top / p.height,
                                                    r.right / p.width, r.bottom / p.height))
                                            }
                                        }
                                    }
                                    if (found.third > 0) break
                                }
                                found
                            } else {
                                pdf.openPage(page).use { p ->
                                    require(crop.left in 0f..1f && crop.top in 0f..1f && crop.right in crop.left..1f && crop.bottom in crop.top..1f)
                                    val w = p.width.toDouble() * crop.width
                                    val h = p.height.toDouble() * crop.height
                                    require(w > 0 && h > 0)
                                    val scale = minOf(2400 / maxOf(w, h), sqrt(2_000_000 / (w * h)))
                                    val bitmap = Bitmap.createBitmap((w * scale).toInt().coerceAtLeast(1),
                                        (h * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                                    try {
                                        bitmap.eraseColor(Color.WHITE)
                                        val transform = android.graphics.Matrix().apply {
                                            setTranslate(-crop.left * p.width, -crop.top * p.height)
                                            postScale((bitmap.width / w).toFloat(), (bitmap.height / h).toFloat())
                                        }
                                        p.render(bitmap, null, transform, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                        ParcelFileDescriptor.AutoCloseOutputStream(output).use { stream ->
                                            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
                                        }
                                    } finally { bitmap.recycle() }
                                    Triple(count, page, 0)
                                }
                            }
                        }
                    } catch (_: Exception) { Triple(0, 0, 0) }
                    reply.writeInt(result.first)
                    reply.writeInt(result.second)
                    reply.writeInt(result.third)
                    reply.writeInt(bounds.size)
                    bounds.forEach { r ->
                        reply.writeFloat(r.left)
                        reply.writeFloat(r.top)
                        reply.writeFloat(r.right)
                        reply.writeFloat(r.bottom)
                    }
                }
            }
            return true
        }
    }
}

private const val PAGE = IBinder.FIRST_CALL_TRANSACTION
internal data class PdfPage(val count: Int, val index: Int, val matches: Int, val bitmap: Bitmap?, val highlights: List<Rect>)

internal suspend fun IBinder.page(
    file: java.io.File, index: Int, query: String? = null, batch: Int = 1,
    crop: Rect = Rect(0f, 0f, 1f, 1f), export: java.io.File? = null
): PdfPage =
    withContext(Dispatchers.IO) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        val dest = export ?: java.io.File.createTempFile("frame", ".png", file.parentFile)
        try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { input ->
                ParcelFileDescriptor.open(dest, ParcelFileDescriptor.MODE_WRITE_ONLY).use { output ->
                    data.writeFileDescriptor(input.fileDescriptor)
                    data.writeInt(index)
                    data.writeString(query)
                    data.writeInt(batch)
                    data.writeFloat(crop.left)
                    data.writeFloat(crop.top)
                    data.writeFloat(crop.right)
                    data.writeFloat(crop.bottom)
                    data.writeFileDescriptor(output.fileDescriptor)
                    check(transact(PAGE, data, reply, 0))
                }
            }
            val count = reply.readInt()
            val actual = reply.readInt()
            val matches = reply.readInt()
            require(count > 0 && actual in 0 until count)
            val highlights = List(reply.readInt().coerceIn(0, 256)) {
                Rect(reply.readFloat(), reply.readFloat(), reply.readFloat(), reply.readFloat())
            }.filter { it.left in 0f..1f && it.right in it.left..1f && it.top in 0f..1f && it.bottom in it.top..1f }
            val image = if (query != null) null else {
                val options = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeFile(dest.path, options)
                require(options.outWidth in 1..2400 && options.outHeight in 1..2400 &&
                    options.outWidth.toLong() * options.outHeight <= 2_000_000)
                if (export == null) checkNotNull(android.graphics.BitmapFactory.decodeFile(dest.path)) else null
            }
            PdfPage(count, actual, matches, image, highlights)
        } finally {
            data.recycle()
            reply.recycle()
            if (export == null) dest.delete()
        }
    }
