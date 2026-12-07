package app.pdfbiblioteca.files

import android.media.MediaScannerConnection
import android.util.Log
import app.pdfbiblioteca.PdfBibliotecaApp
import app.pdfbiblioteca.library.Document
import app.pdfbiblioteca.library.LibraryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File

data class BatchResult(val done: Int, val failures: List<Pair<Document, FileError>>) {
    /** Mensaje corto para el usuario, o null si todo salió bien. */
    fun summary(verb: String): String? = when {
        failures.isEmpty() -> null
        failures.size == 1 && done == 0 -> failures[0].second.message
        else -> "$done ${if (done == 1) verb.removeSuffix("s") else verb}, ${failures.size} con error: ${failures.first().second.message}"
    }
}

/**
 * Coordina disco + índice + MediaStore + aviso al visor.
 *
 * Cada operación corre bajo el candado del índice (el mismo de sync()) y en NonCancellable: ni un sync ni una
 * cancelación pueden caer entre el cambio en disco y la actualización de la fila. Dentro del candado no se llama
 * a sync() (el Mutex no es reentrante). Un fallo de una llamada al DAO se registra y no aborta el lote.
 */
class FileActions(private val app: PdfBibliotecaApp, private val repo: LibraryRepository) {
    private val dao get() = repo.documentsDao

    private suspend fun <T> locked(block: suspend () -> T): T =
        repo.withIndexLock { withContext(NonCancellable + Dispatchers.IO) { block() } }

    private suspend fun guarded(what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo actualizar el índice ($what); el archivo ya cambió en disco", e)
        }
    }

    suspend fun rename(doc: Document, input: String): FileError? {
        val name = FileNames.sanitize(input) ?: return FileError.InvalidName
        return locked {
            when (val r = FileOps.rename(doc.path, name)) {
                is FileOpResult.Failed -> r.error
                is FileOpResult.Ok -> {
                    if (r.path != doc.path) {
                        try {
                            guarded("renombrar ${doc.id}") { dao.movePath(doc.id, r.path, name) }
                        } finally {
                            touched(old = listOf(doc.path), new = listOf(r.path))
                        }
                    }
                    null
                }
            }
        }
    }

    suspend fun move(docs: List<Document>, dir: String): BatchResult = locked {
        val failures = ArrayList<Pair<Document, FileError>>()
        val old = ArrayList<String>()
        val new = ArrayList<String>()
        try {
            for (doc in docs) {
                when (val r = FileOps.move(doc.path, dir)) {
                    is FileOpResult.Failed -> failures += doc to r.error
                    is FileOpResult.Ok -> if (r.path != doc.path) {
                        old += doc.path
                        new += r.path
                        guarded("mover ${doc.id}") { dao.movePath(doc.id, r.path, File(r.path).name) }
                    }
                }
            }
        } finally {
            touched(old, new)
        }
        BatchResult(docs.size - failures.size, failures)
    }

    suspend fun copy(docs: List<Document>, dir: String): BatchResult = locked {
        val failures = ArrayList<Pair<Document, FileError>>()
        val new = ArrayList<String>()
        try {
            for (doc in docs) {
                when (val r = FileOps.copy(doc.path, dir)) {
                    is FileOpResult.Failed -> failures += doc to r.error
                    is FileOpResult.Ok -> {
                        new += r.path
                        guarded("copiar ${doc.id}") {
                            val f = File(r.path)
                            val now = System.currentTimeMillis()
                            dao.insert(
                                Document(
                                    path = r.path, name = f.name, sizeBytes = f.length(), modifiedAt = f.lastModified(),
                                    addedAt = now, firstSeenAt = now, pageCount = doc.pageCount,
                                )
                            )
                        }
                    }
                }
            }
        } finally {
            touched(emptyList(), new)
        }
        BatchResult(docs.size - failures.size, failures)
    }

    /** Después de que el usuario confirmó la papelera (o el borrado definitivo): saca las filas y avisa. */
    suspend fun forgetDeleted(docs: List<Document>) = locked {
        try {
            guarded("olvidar ${docs.size} documentos") { dao.deleteAll(docs.map { it.id }) }
        } finally {
            touched(old = docs.map { it.path }, new = emptyList())
        }
    }

    private fun touched(old: List<String>, new: List<String>) {
        val all = (old + new).toTypedArray()
        if (all.isNotEmpty()) MediaScannerConnection.scanFile(app, all, null, null)
        if (old.isNotEmpty()) app.notifyFilesChanged(old.toSet())
    }

    private companion object {
        const val TAG = "FileActions"
    }
}
