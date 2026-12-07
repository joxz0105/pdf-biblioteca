package app.pdfbiblioteca.pages

import android.util.Log
import app.pdfbiblioteca.PdfBibliotecaApp
import app.pdfbiblioteca.files.FileError
import app.pdfbiblioteca.files.FileNames
import app.pdfbiblioteca.files.FileOpResult
import app.pdfbiblioteca.files.FileStamp
import app.pdfbiblioteca.files.SafeWrite
import app.pdfbiblioteca.viewer.PdfText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.OutputStream

sealed interface JobResult {
    data class Ok(val path: String) : JobResult
    data class Failed(val message: String) : JobResult
}

/**
 * Guardados de la edición de páginas. El PDF nuevo se escribe a un temporal en la carpeta destino, fuera del candado
 * del índice (puede tardar), y FileActions lo confirma (rename + fila) bajo el candado. Todo corre en NonCancellable:
 * si la pantalla se cierra, el trabajo termina igual y no deja temporales.
 */
class PageJobs(private val app: PdfBibliotecaApp) {

    /** Cambia el original por la versión editada. [stamp] es como estaba el archivo cuando se abrió el editor. */
    suspend fun replace(path: String, stamp: FileStamp, originalCount: Int, pages: List<EditedPage>): JobResult = job {
        val src = File(path)
        val dir = src.parentFile ?: return@job failed(FileError.NotFound)
        if (!src.isFile) return@job failed(FileError.NotFound)
        val temp = writeTemp(dir, src.length()) { PdfPages.writeEdited(src, originalCount, pages, it, tempDir()) }
        try {
            app.fileActions.replaceWith(path, temp, stamp, pages.size)?.let { failed(it) } ?: JobResult.Ok(path)
        } finally {
            app.pendingTemps.remove(temp)
        }
    }

    /** Guarda [pages] de [path] como un PDF nuevo llamado [name] en la misma carpeta ("Guardar como nuevo" y "Extraer"). */
    suspend fun saveAsNew(path: String, originalCount: Int, pages: List<EditedPage>, name: String): JobResult = job {
        val src = File(path)
        val dir = src.parentFile ?: return@job failed(FileError.NotFound)
        if (!src.isFile) return@job failed(FileError.NotFound)
        val clean = FileNames.sanitize(name) ?: return@job failed(FileError.InvalidName)
        if (File(dir, clean).exists()) return@job failed(FileError.AlreadyExists)
        val temp = writeTemp(dir, src.length()) { PdfPages.writeEdited(src, originalCount, pages, it, tempDir()) }
        commitNew(temp, clean, pages.size)
    }

    /** Une [paths] en ese orden en un PDF nuevo llamado [name], en la carpeta del primero. */
    suspend fun merge(paths: List<String>, name: String): JobResult = job {
        val sources = paths.map(::File)
        val dir = sources.first().parentFile ?: return@job failed(FileError.NotFound)
        sources.firstOrNull { !it.isFile }?.let { return@job JobResult.Failed("«${it.name}»: ${FileError.NotFound.message}") }
        val clean = FileNames.sanitize(name) ?: return@job failed(FileError.InvalidName)
        if (File(dir, clean).exists()) return@job failed(FileError.AlreadyExists)
        var count = 0
        val temp = writeTemp(dir, sources.sumOf { it.length() }) { count = PdfPages.merge(sources, it, tempDir()) }
        commitNew(temp, clean, count)
    }

    /** Nombre libre "X (label)" (sin ".pdf") en la carpeta de [path], para proponerlo en un diálogo. */
    suspend fun freeName(path: String, label: String): String = withContext(Dispatchers.IO) {
        val src = File(path)
        val dir = src.parentFile
        FileNames.suffixedName(src.name, label) { dir != null && File(dir, it).exists() }.removeSuffix(".pdf")
    }

    private suspend fun commitNew(temp: File, name: String, pageCount: Int): JobResult =
        try {
            when (val r = app.fileActions.addNew(temp, name, pageCount)) {
                is FileOpResult.Ok -> JobResult.Ok(r.path)
                is FileOpResult.Failed -> failed(r.error)
            }
        } finally {
            app.pendingTemps.remove(temp)
        }

    private class NoSpaceLeft : Exception()

    /** Revisa el espacio libre antes (aprox. el tamaño de los originales) y después de un fallo de escritura. */
    private fun writeTemp(dir: File, estimate: Long, write: (OutputStream) -> Unit): File {
        if (dir.usableSpace < estimate + SPACE_MARGIN) throw NoSpaceLeft()
        return try {
            SafeWrite.toTemp(dir, app.pendingTemps::add, write)
        } catch (e: IOException) {
            if (dir.usableSpace < estimate + SPACE_MARGIN) throw NoSpaceLeft() else throw e
        }
    }

    private fun tempDir(): File = PdfText.tempDir(app).apply { mkdirs() }

    private fun failed(error: FileError) = JobResult.Failed(error.message)

    private suspend fun job(block: suspend () -> JobResult): JobResult = withContext(NonCancellable + Dispatchers.IO) {
        try {
            block()
        } catch (e: PageException) {
            JobResult.Failed(e.userMessage)
        } catch (e: NoSpaceLeft) {
            failed(FileError.NoSpace)
        } catch (e: OutOfMemoryError) {
            JobResult.Failed("El PDF es demasiado grande para editarlo en este teléfono.")
        } catch (e: Exception) {
            Log.w(TAG, "Guardar el PDF falló", e)
            JobResult.Failed("No se pudo guardar el PDF.")
        }
    }

    private companion object {
        const val TAG = "PageJobs"
        const val SPACE_MARGIN = 1L shl 20
    }
}
