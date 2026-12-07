package app.pdfbiblioteca.files

import android.media.MediaScannerConnection
import app.pdfbiblioteca.PdfBibliotecaApp
import app.pdfbiblioteca.library.Document
import app.pdfbiblioteca.library.LibraryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class BatchResult(val done: Int, val failures: List<Pair<Document, FileError>>) {
    /** Mensaje corto para el usuario, o null si todo salió bien. */
    fun summary(verb: String): String? = when {
        failures.isEmpty() -> null
        failures.size == 1 && done == 0 -> failures[0].second.message
        else -> "$done $verb, ${failures.size} con error: ${failures.first().second.message}"
    }
}

/** Coordina disco + índice + MediaStore + aviso al visor. */
class FileActions(private val app: PdfBibliotecaApp, private val repo: LibraryRepository) {
    private val dao get() = repo.documentsDao

    suspend fun rename(doc: Document, input: String): FileError? = withContext(Dispatchers.IO) {
        val name = FileNames.sanitize(input) ?: return@withContext FileError.InvalidName
        when (val r = FileOps.rename(doc.path, name)) {
            is FileOpResult.Failed -> r.error
            is FileOpResult.Ok -> {
                dao.movePath(doc.id, r.path, name)
                touched(old = listOf(doc.path), new = listOf(r.path))
                null
            }
        }
    }

    suspend fun move(docs: List<Document>, dir: String): BatchResult = withContext(Dispatchers.IO) {
        val failures = ArrayList<Pair<Document, FileError>>()
        val old = ArrayList<String>()
        val new = ArrayList<String>()
        for (doc in docs) {
            when (val r = FileOps.move(doc.path, dir)) {
                is FileOpResult.Failed -> failures += doc to r.error
                is FileOpResult.Ok -> {
                    dao.movePath(doc.id, r.path, File(r.path).name)
                    old += doc.path
                    new += r.path
                }
            }
        }
        touched(old, new)
        BatchResult(docs.size - failures.size, failures)
    }

    suspend fun copy(docs: List<Document>, dir: String): BatchResult = withContext(Dispatchers.IO) {
        val failures = ArrayList<Pair<Document, FileError>>()
        val new = ArrayList<String>()
        for (doc in docs) {
            when (val r = FileOps.copy(doc.path, dir)) {
                is FileOpResult.Failed -> failures += doc to r.error
                is FileOpResult.Ok -> {
                    val f = File(r.path)
                    val now = System.currentTimeMillis()
                    dao.insert(
                        Document(
                            path = r.path, name = f.name, sizeBytes = f.length(), modifiedAt = f.lastModified(),
                            addedAt = now, firstSeenAt = now, pageCount = doc.pageCount,
                        )
                    )
                    new += r.path
                }
            }
        }
        touched(emptyList(), new)
        BatchResult(docs.size - failures.size, failures)
    }

    /** Después de que el usuario confirmó la papelera (o el borrado definitivo): saca las filas y avisa. */
    suspend fun forgetDeleted(docs: List<Document>) = withContext(Dispatchers.IO) {
        dao.deleteAll(docs.map { it.id })
        touched(old = docs.map { it.path }, new = emptyList())
    }

    private fun touched(old: List<String>, new: List<String>) {
        val all = (old + new).toTypedArray()
        if (all.isNotEmpty()) MediaScannerConnection.scanFile(app, all, null, null)
        if (old.isNotEmpty()) app.notifyFilesChanged(old.toSet())
    }
}
