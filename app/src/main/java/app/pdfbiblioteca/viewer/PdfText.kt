package app.pdfbiblioteca.viewer

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File

data class SearchHit(val pageIndex: Int, val snippet: String)

/** Texto de un PDF con PdfBox. Un `PDDocument` no es thread-safe: todo acceso pasa por `lock`. */
class PdfText private constructor(private val doc: PDDocument, val pageCount: Int) : Closeable {
    private val lock = Mutex()
    private var closed = false

    suspend fun pageText(index: Int): String = withContext(Dispatchers.IO) {
        lock.withLock { extract(index) }
    }

    /** Una coincidencia por página (la primera), en orden. Se cancela entre páginas. */
    fun search(query: String): Flow<SearchHit> = flow {
        for (i in 0 until pageCount) {
            currentCoroutineContext().ensureActive()
            val text = lock.withLock { extract(i) }
            val at = TextMatcher.find(text, query)
            if (at >= 0) emit(SearchHit(i, TextMatcher.snippet(text, at, query.trim().length)))
        }
    }.flowOn(Dispatchers.IO)

    private fun extract(index: Int): String {
        check(!closed) { "PdfText cerrado" }
        val stripper = PDFTextStripper()
        stripper.startPage = index + 1
        stripper.endPage = index + 1
        return stripper.getText(doc)
    }

    override fun close() {
        runBlocking {
            lock.withLock {
                if (!closed) {
                    closed = true
                    runCatching { doc.close() }
                }
            }
        }
    }

    companion object {
        /** Carpeta de archivos temporales de PdfBox (se limpia al arrancar la app). */
        fun tempDir(context: Context): File = File(context.cacheDir, "pdfbox")

        /** null si no se puede leer (dañado, protegido, sin permiso). */
        suspend fun open(context: Context, uri: Uri): PdfText? = withContext(Dispatchers.IO) {
            try {
                val dir = tempDir(context).apply { mkdirs() }
                val memory = MemoryUsageSetting.setupTempFileOnly().setTempDir(dir)
                val path = uri.path
                // Con una ruta real (PDFs de la biblioteca) se lee el archivo directo, sin copiarlo entero al caché.
                val doc = if (uri.scheme == "file" && path != null) {
                    PDDocument.load(File(path), memory)
                } else {
                    context.contentResolver.openInputStream(uri)?.use { input -> PDDocument.load(input, memory) }
                        ?: return@withContext null
                }
                try {
                    PdfText(doc, doc.numberOfPages)
                } catch (e: Throwable) {
                    runCatching { doc.close() }
                    throw e
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } catch (e: OutOfMemoryError) {
                null
            }
        }
    }
}
