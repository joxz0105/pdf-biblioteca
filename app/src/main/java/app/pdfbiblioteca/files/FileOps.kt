package app.pdfbiblioteca.files

import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

enum class FileError(val message: String) {
    InvalidName("El nombre no es válido."),
    AlreadyExists("Ya existe un archivo con ese nombre en esa carpeta."),
    NotFound("El archivo ya no existe."),
    FolderNotFound("La carpeta de destino no existe."),
    NoSpace("No hay espacio suficiente."),
    ChangedOutside("El archivo cambió mientras lo editabas. Vuelve a abrirlo e inténtalo otra vez."),
    Failed("No se pudo completar la operación."),
    IndexNotUpdated("El archivo se cambió, pero la biblioteca no se pudo actualizar. Ábrelo desde su nueva ubicación."),
}

sealed interface FileOpResult {
    data class Ok(val path: String) : FileOpResult
    data class Failed(val error: FileError) : FileOpResult
}

/** Operaciones sobre java.io.File que nunca dejan un archivo a medias. Bloqueantes: llamar desde Dispatchers.IO. */
object FileOps {
    private const val TAG = "FileOps"

    fun rename(path: String, newName: String): FileOpResult {
        val src = File(path)
        if (!src.isFile) return FileOpResult.Failed(FileError.NotFound)
        val dst = File(src.parentFile, newName)
        if (dst.path == src.path) return FileOpResult.Ok(src.path)
        // Cambio solo de mayúsculas: en FAT/sdcardfs "existe" el mismo archivo; se renombra en dos pasos.
        if (dst.exists() && !dst.path.equals(src.path, ignoreCase = true)) return FileOpResult.Failed(FileError.AlreadyExists)
        if (dst.exists()) {
            // Un archivo con ese nombre exacto es otro distinto (almacenamiento sensible a mayúsculas): no pisarlo.
            if (src.parentFile?.list()?.contains(newName) == true) return FileOpResult.Failed(FileError.AlreadyExists)
            val mid = File(src.parentFile, ".${src.name}.renombrando")
            if (!src.renameTo(mid)) return FileOpResult.Failed(FileError.Failed)
            return if (mid.renameTo(dst)) FileOpResult.Ok(dst.path) else {
                if (!mid.renameTo(src)) Log.w(TAG, "Renombrado a medias: el archivo quedó en ${mid.path} (destino ${dst.path}, origen ${src.path})")
                FileOpResult.Failed(FileError.Failed)
            }
        }
        return if (src.renameTo(dst)) FileOpResult.Ok(dst.path) else FileOpResult.Failed(FileError.Failed)
    }

    fun move(path: String, targetDir: String): FileOpResult {
        val src = File(path)
        if (!src.isFile) return FileOpResult.Failed(FileError.NotFound)
        val dir = File(targetDir)
        if (!dir.isDirectory) return FileOpResult.Failed(FileError.FolderNotFound)
        val dst = File(dir, src.name)
        if (dst.path == src.path) return FileOpResult.Ok(src.path)
        if (dst.exists()) return FileOpResult.Failed(FileError.AlreadyExists)
        if (src.renameTo(dst)) return FileOpResult.Ok(dst.path)
        // Otro volumen (p. ej. tarjeta SD): copiar y después borrar el original.
        val copied = copyAtomically(src, dst)
        if (copied != null) return FileOpResult.Failed(copied)
        if (!src.delete()) {
            dst.delete()
            return FileOpResult.Failed(FileError.Failed)
        }
        return FileOpResult.Ok(dst.path)
    }

    /** Copia a la carpeta. Si ya hay un archivo con ese nombre (o es la misma carpeta), usa "X (copia).pdf". */
    fun copy(path: String, targetDir: String): FileOpResult {
        val src = File(path)
        if (!src.isFile) return FileOpResult.Failed(FileError.NotFound)
        val dir = File(targetDir)
        if (!dir.isDirectory) return FileOpResult.Failed(FileError.FolderNotFound)
        val name = if (File(dir, src.name).exists()) FileNames.copyName(src.name) { File(dir, it).exists() } else src.name
        val dst = File(dir, name)
        val error = copyAtomically(src, dst)
        return if (error == null) FileOpResult.Ok(dst.path) else FileOpResult.Failed(error)
    }

    /** null si salió bien. Copia a un temporal oculto en la carpeta destino y lo renombra al final. */
    private fun copyAtomically(src: File, dst: File): FileError? {
        val dir = dst.parentFile ?: return FileError.Failed
        if (!dir.isDirectory) return FileError.NotFound
        if (dir.usableSpace < src.length()) return FileError.NoSpace
        val part = File(dir, ".${dst.name}.part")
        return try {
            src.inputStream().use { input ->
                FileOutputStream(part).use { output ->
                    input.copyTo(output)
                    output.fd.sync() // en disco antes de que move borre el original
                }
            }
            part.setLastModified(src.lastModified())
            if (dst.exists()) return FileError.AlreadyExists
            if (part.renameTo(dst)) null else FileError.Failed
        } catch (e: IOException) {
            if (dir.usableSpace < src.length()) FileError.NoSpace else FileError.Failed
        } finally {
            if (part.exists()) part.delete()
        }
    }
}

/** Tamaño y fecha de un archivo, para saber si alguien lo cambió entre abrirlo y guardarlo. */
data class FileStamp(val length: Long, val lastModified: Long) {
    companion object {
        fun of(f: File) = FileStamp(f.length(), f.lastModified())
    }
}
