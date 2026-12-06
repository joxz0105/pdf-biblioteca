package app.pdfbiblioteca.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Log
import app.pdfbiblioteca.viewer.RenderMath
import app.pdfbiblioteca.viewer.SizedLruCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class ThumbnailStore(context: Context) {
    private val dir = File(context.cacheDir, "thumbs")
    private val memory = SizedLruCache<String, Bitmap>(8L * 1024 * 1024) { it.allocationByteCount.toLong() }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val dispatcher = Dispatchers.IO.limitedParallelism(2)

    private fun keyOf(doc: Document, widthPx: Int) = "${doc.id}_${doc.modifiedAt}_${doc.sizeBytes}_$widthPx"

    /** Solo consulta la caché en memoria (sin I/O), para evitar parpadeos al reciclar filas. */
    fun cached(doc: Document, widthPx: Int): Bitmap? = memory.get(keyOf(doc, widthPx))

    suspend fun load(doc: Document, widthPx: Int, onPageCount: suspend (Int) -> Unit): Bitmap? {
        val key = keyOf(doc, widthPx)
        memory.get(key)?.let { return it }
        val bitmap = withContext(dispatcher) {
            val file = File(dir, "$key.webp")
            val cached = if (file.exists()) {
                BitmapFactory.decodeFile(file.path) ?: run {
                    file.delete()
                    null
                }
            } else {
                null
            }
            cached ?: render(doc, widthPx, onPageCount)?.also { save(it, key) }
        }
        if (bitmap != null) memory.put(key, bitmap)
        return bitmap
    }

    private suspend fun render(doc: Document, widthPx: Int, onPageCount: suspend (Int) -> Unit): Bitmap? {
        try {
            ParcelFileDescriptor.open(File(doc.path), ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { renderer ->
                    val count = renderer.pageCount
                    if (count == 0) return null
                    if (doc.pageCount != count) onPageCount(count)
                    renderer.openPage(0).use { page ->
                        val rs = RenderMath.renderSize(page.width, page.height, widthPx)
                        val bmp = Bitmap.createBitmap(rs.width, rs.height, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        return bmp
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Thumbnail render failed for ${doc.path}", e)
            return null
        }
    }

    private fun save(bitmap: Bitmap, key: String) {
        var tmp: File? = null
        try {
            dir.mkdirs()
            val t = File.createTempFile(key, ".tmp", dir)
            tmp = t
            val compressed = FileOutputStream(t).use {
                bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 80, it)
            }
            if (compressed && t.renameTo(File(dir, "$key.webp"))) {
                tmp = null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Thumbnail save failed for $key", e)
        } finally {
            tmp?.delete()
        }
    }

    private companion object {
        const val TAG = "ThumbnailStore"
    }
}
