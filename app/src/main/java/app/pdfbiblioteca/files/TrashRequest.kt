package app.pdfbiblioteca.files

import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.provider.MediaStore
import java.io.File

/** Borrado con la papelera de Android: el sistema pide confirmación y el archivo se puede recuperar por un tiempo. */
object TrashRequest {

    /** IntentSender del diálogo del sistema, o null si algún archivo no está en MediaStore (entonces se usa el borrado definitivo). */
    fun create(context: Context, paths: List<String>): IntentSender? {
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val ids = HashMap<String, Long>()
        paths.chunked(500).forEach { chunk ->
            val selection = "${MediaStore.Files.FileColumns.DATA} IN (${chunk.joinToString(",") { "?" }})"
            context.contentResolver.query(
                collection,
                arrayOf(MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.DATA),
                selection, chunk.toTypedArray(), null,
            )?.use { c ->
                while (c.moveToNext()) ids[c.getString(1)] = c.getLong(0)
            }
        }
        if (paths.any { it !in ids }) return null
        val uris = paths.map { ContentUris.withAppendedId(collection, ids.getValue(it)) }
        // Si el sistema rechaza la solicitud (p. ej. un tipo de archivo que no acepta), se usa el borrado definitivo.
        return runCatching { MediaStore.createTrashRequest(context.contentResolver, uris, true).intentSender }.getOrNull()
    }

    /** Borrado definitivo (sin papelera). Devuelve las rutas que sí se borraron. Bloqueante. */
    fun deletePermanently(paths: List<String>): List<String> = paths.filter { File(it).delete() || !File(it).exists() }
}
