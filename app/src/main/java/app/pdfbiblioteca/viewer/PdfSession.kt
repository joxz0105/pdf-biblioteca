package app.pdfbiblioteca.viewer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

enum class OpenError { NotFound, PasswordProtected, Corrupt, Unknown }

val OpenError.userMessage: String
    get() = when (this) {
        OpenError.NotFound -> "No se encontró el archivo o no hay permiso para abrirlo."
        OpenError.PasswordProtected -> "Este PDF está protegido con contraseña. Aún no se pueden abrir PDFs protegidos."
        OpenError.Corrupt -> "No se puede abrir este PDF: el archivo está dañado o no es un PDF válido."
        OpenError.Unknown -> "Ocurrió un error inesperado al abrir el PDF."
    }

sealed interface OpenResult {
    data class Success(val session: PdfSession) : OpenResult
    data class Failure(val error: OpenError) : OpenResult
}

data class PageSize(val width: Int, val height: Int)

/** Un PDF abierto. Todo acceso a PdfRenderer ocurre en un único hilo dedicado. */
class PdfSession private constructor(
    private val fd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
    private val executor: ExecutorService,
    private val defaultPageSize: PageSize,
) : Closeable {

    val id: Int = nextId.incrementAndGet()

    private val dispatcher = executor.asCoroutineDispatcher()
    val pageCount: Int = renderer.pageCount
    private val sizes = arrayOfNulls<PageSize>(pageCount).also { it[0] = defaultPageSize }

    private val closed = AtomicBoolean(false)

    /** Tamaño conocido de la página; si aún no se ha renderizado, el de la primera página. */
    fun knownPageSize(index: Int): PageSize = sizes[index] ?: defaultPageSize

    suspend fun render(index: Int, targetWidthPx: Int): Bitmap = withContext(dispatcher) {
        check(!closed.get()) { "Sesión cerrada" }
        renderer.openPage(index).use { page ->
            sizes[index] = PageSize(page.width, page.height)
            val rs = RenderMath.renderSize(page.width, page.height, targetWidthPx)
            val bmp = Bitmap.createBitmap(rs.width, rs.height, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bmp
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        executor.execute {
            runCatching { renderer.close() }
            runCatching { fd.close() }
        }
        executor.shutdown()
    }

    companion object {
        private val nextId = java.util.concurrent.atomic.AtomicInteger()

        suspend fun open(context: Context, uri: Uri): OpenResult = withContext(Dispatchers.IO) {
            val fd = try {
                context.contentResolver.openFileDescriptor(uri, "r")
            } catch (e: CancellationException) {
                throw e
            } catch (e: FileNotFoundException) {
                null
            } catch (e: SecurityException) {
                null
            } catch (e: Exception) {
                null
            }
            if (fd == null) {
                return@withContext OpenResult.Failure(OpenError.NotFound)
            }
            val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "pdf-render") }
            val result = withContext(executor.asCoroutineDispatcher()) {
                var renderer: PdfRenderer? = null
                try {
                    val r = PdfRenderer(fd)
                    renderer = r
                    if (r.pageCount == 0) {
                        runCatching { r.close() }
                        runCatching { fd.close() }
                        OpenResult.Failure(OpenError.Corrupt)
                    } else {
                        val first = r.openPage(0).use { PageSize(it.width, it.height) }
                        OpenResult.Success(PdfSession(fd, r, executor, first))
                    }
                } catch (e: SecurityException) {
                    runCatching { renderer?.close() }
                    runCatching { fd.close() }
                    OpenResult.Failure(OpenError.PasswordProtected)
                } catch (e: IOException) {
                    runCatching { renderer?.close() }
                    runCatching { fd.close() }
                    OpenResult.Failure(OpenError.Corrupt)
                } catch (e: Exception) {
                    runCatching { renderer?.close() }
                    runCatching { fd.close() }
                    OpenResult.Failure(OpenError.Unknown)
                }
            }
            if (result is OpenResult.Failure) executor.shutdown()
            result
        }
    }
}
