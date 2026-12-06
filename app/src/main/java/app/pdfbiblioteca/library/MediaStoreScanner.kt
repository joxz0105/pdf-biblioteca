package app.pdfbiblioteca.library

import android.content.Context
import android.provider.MediaStore
import java.io.File

/** Lee todos los PDFs del almacenamiento externo desde el índice de MediaStore (requiere "Acceso a todos los archivos"). */
class MediaStoreScanner(private val context: Context) {

    fun scan(): List<ScannedPdf> {
        val uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Files.FileColumns.DATA,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.DATE_ADDED,
            MediaStore.Files.FileColumns.MIME_TYPE,
        )
        val selection = "${MediaStore.Files.FileColumns.MIME_TYPE} = ? OR ${MediaStore.Files.FileColumns.DATA} LIKE ?"
        val args = arrayOf("application/pdf", "%.pdf")
        val out = ArrayList<ScannedPdf>()
        val cursor = context.contentResolver.query(uri, projection, selection, args, null)
            ?: throw IllegalStateException("MediaStore no disponible")
        cursor.use { c ->
            val iData = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATA)
            val iName = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
            val iSize = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
            val iMod = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)
            val iAdded = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_ADDED)
            val iMime = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE)
            while (c.moveToNext()) {
                val path = c.getString(iData) ?: continue
                // Una carpeta llamada "algo.pdf" coincide con el LIKE: sin tipo MIME, se descarta si es directorio.
                if (c.getString(iMime) == null && File(path).isDirectory) continue
                out += ScannedPdf(
                    path = path,
                    name = c.getString(iName) ?: File(path).name,
                    sizeBytes = c.getLong(iSize),
                    modifiedAt = c.getLong(iMod) * 1000,
                    addedAt = c.getLong(iAdded) * 1000,
                )
            }
        }
        return out
    }
}
