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

    /** true si el bloque terminó bien; false (tras registrar el fallo) si lanzó una excepción. */
    private suspend fun guarded(what: String, block: suspend () -> Unit): Boolean =
        try {
            block()
            true
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo actualizar el índice ($what)", e)
            false
        }

    suspend fun rename(doc: Document, input: String): FileError? {
        val name = FileNames.sanitize(input) ?: return FileError.InvalidName
        return locked {
            try {
                when (val r = FileOps.rename(doc.path, name)) {
                    is FileOpResult.Failed -> r.error
                    is FileOpResult.Ok -> {
                        if (r.path == doc.path) return@locked null
                        try {
                            val indexed = guarded("renombrar ${doc.id}") { dao.movePath(doc.id, r.path, name) }
                            if (!indexed) {
                                // Sin índice actualizado el próximo sync borraría la fila (página, favorito, colecciones): se deshace en disco.
                                val undone = runCatching { FileOps.rename(r.path, File(doc.path).name) }.getOrNull() is FileOpResult.Ok
                                if (undone) {
                                    FileError.Failed
                                } else {
                                    Log.w(TAG, "No se pudo deshacer el renombrado: el archivo quedó en ${r.path} y la fila en ${doc.path}")
                                    FileError.IndexNotUpdated
                                }
                            } else {
                                null
                            }
                        } finally {
                            touched(old = listOf(doc.path), new = listOf(r.path))
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Renombrar falló", e)
                FileError.Failed
            }
        }
    }

    suspend fun move(docs: List<Document>, dir: String): BatchResult = locked {
        val failures = ArrayList<Pair<Document, FileError>>()
        val old = ArrayList<String>()
        val new = ArrayList<String>()
        try {
            for (doc in docs) {
                try {
                    when (val r = FileOps.move(doc.path, dir)) {
                        is FileOpResult.Failed -> failures += doc to r.error
                        is FileOpResult.Ok -> if (r.path != doc.path) {
                            val indexed = guarded("mover ${doc.id}") { dao.movePath(doc.id, r.path, File(r.path).name) }
                            if (indexed) {
                                old += doc.path
                                new += r.path
                            } else {
                                val undone = try {
                                    FileOps.move(r.path, File(doc.path).parent!!) is FileOpResult.Ok
                                } catch (e: Exception) {
                                    false
                                }
                                if (undone) {
                                    failures += doc to FileError.Failed
                                } else {
                                    Log.w(TAG, "No se pudo deshacer el movimiento: el archivo quedó en ${r.path} y la fila en ${doc.path}")
                                    old += doc.path
                                    new += r.path
                                    failures += doc to FileError.IndexNotUpdated
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Mover falló", e)
                    failures += doc to FileError.Failed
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
                            dao.insertFresh(
                                Document(
                                    path = r.path, name = f.name, sizeBytes = f.length(), modifiedAt = (f.lastModified() / 1000) * 1000,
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

    /** Después de que el usuario confirmó la papelera: saca las filas (solo si siguen en su ruta) y avisa. */
    suspend fun forgetDeleted(docs: List<Document>) = locked {
        try {
            guarded("olvidar ${docs.size} documentos") { docs.forEach { dao.deleteByIdAndPath(it.id, it.path) } }
        } finally {
            touched(old = docs.map { it.path }, new = emptyList())
        }
    }

    /** Borrado definitivo (sin papelera) bajo el candado del índice. Un archivo que ya faltaba cuenta como borrado solo si su fila sigue en esa ruta. */
    suspend fun deletePermanently(docs: List<Document>): BatchResult = locked {
        val failures = ArrayList<Pair<Document, FileError>>()
        val gone = ArrayList<Document>()
        try {
            for (doc in docs) {
                try {
                    val file = File(doc.path)
                    val owned = dao.byPath(doc.path)?.id == doc.id
                    val deleted = owned && (file.delete() || !file.exists())
                    if (deleted) gone += doc else failures += doc to FileError.Failed
                } catch (e: Exception) {
                    Log.w(TAG, "Borrar falló", e)
                    failures += doc to FileError.Failed
                }
            }
            if (gone.isNotEmpty()) guarded("olvidar ${gone.size} documentos") { gone.forEach { dao.deleteByIdAndPath(it.id, it.path) } }
        } finally {
            touched(old = gone.map { it.path }, new = emptyList())
        }
        BatchResult(gone.size, failures)
    }

    private fun touched(old: List<String>, new: List<String>) {
        val all = (old + new).toTypedArray()
        if (all.isNotEmpty()) MediaScannerConnection.scanFile(app, all, null, null)
        if (all.isNotEmpty()) app.notifyFilesChanged(all.toSet())
    }

    /**
     * Pone [temp] en lugar de [path] con un solo rename, si el archivo sigue como estaba al abrir el editor ([expected]).
     * Conserva la fila (favorito, colecciones); actualiza tamaño, fecha y páginas. Pase lo que pase, no queda el temporal.
     * Si la fila no se pudo actualizar no se deshace nada: la ruta no cambió y el próximo sync corrige tamaño y fecha.
     */
    suspend fun replaceWith(path: String, temp: File, expected: FileStamp, pageCount: Int): FileError? = locked {
        try {
            val file = File(path)
            when {
                !file.isFile -> FileError.NotFound
                FileStamp.of(file) != expected -> FileError.ChangedOutside
                !temp.renameTo(file) -> {
                    Log.w(TAG, "No se pudo renombrar el temporal sobre $path")
                    FileError.Failed
                }
                else -> {
                    guarded("reemplazar $path") {
                        dao.byPath(path)?.let {
                            dao.updateAfterEdit(it.id, file.length(), (file.lastModified() / 1000) * 1000, pageCount)
                        }
                    }
                    touched(old = listOf(path), new = emptyList())
                    null
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Reemplazar falló", e)
            FileError.Failed
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    /** Le da a [temp] el nombre [name] en su misma carpeta y agrega la fila. No pisa un archivo existente. Nunca deja el temporal. */
    suspend fun addNew(temp: File, name: String, pageCount: Int): FileOpResult = locked {
        try {
            val dst = File(temp.parentFile, name)
            when {
                dst.exists() -> FileOpResult.Failed(FileError.AlreadyExists)
                !temp.renameTo(dst) -> {
                    Log.w(TAG, "No se pudo renombrar el temporal a ${dst.path}")
                    FileOpResult.Failed(FileError.Failed)
                }
                else -> {
                    guarded("agregar ${dst.path}") {
                        val now = System.currentTimeMillis()
                        dao.insertFresh(
                            Document(
                                path = dst.path, name = dst.name, sizeBytes = dst.length(),
                                modifiedAt = (dst.lastModified() / 1000) * 1000,
                                addedAt = now, firstSeenAt = now, pageCount = pageCount,
                            )
                        )
                    }
                    touched(old = emptyList(), new = listOf(dst.path))
                    FileOpResult.Ok(dst.path)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Crear el PDF falló", e)
            FileOpResult.Failed(FileError.Failed)
        } finally {
            if (temp.exists()) temp.delete()
        }
    }



    private companion object {
        const val TAG = "FileActions"
    }
}
