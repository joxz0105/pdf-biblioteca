package app.pdfbiblioteca.files

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterOutputStream
import java.io.OutputStream

/** Escritura a un temporal que después se pone en su lugar con un solo rename. Bloqueante: llamar desde Dispatchers.IO. */
object SafeWrite {
    /**
     * Escribe con [write] un archivo oculto ".pdfb-N.part" en [dir] y lo sincroniza a disco. Devuelve el temporal:
     * quien llama lo renombra al destino (en la misma carpeta, así el cambio es un solo paso) o lo borra.
     * [onCreated] recibe la ruta antes de abrir el archivo (para registrarla). Si [write] falla, el temporal se borra y la excepción sigue. [write] puede cerrar el stream (PdfBox lo hace
     * al guardar): ese cierre solo vacía el búfer; el archivo se cierra después de sincronizarlo.
     */
    fun toTemp(dir: File, onCreated: (File) -> Unit = {}, write: (OutputStream) -> Unit): File {
        val temp = File(dir, ".pdfb-${System.nanoTime()}.part")
        onCreated(temp)
        try {
            FileOutputStream(temp).use { file ->
                val buffered = BufferedOutputStream(file, 64 * 1024)
                write(KeepOpen(buffered))
                buffered.flush()
                file.fd.sync()
            }
            return temp
        } catch (t: Throwable) {
            temp.delete()
            throw t
        }
    }

    private class KeepOpen(out: OutputStream) : FilterOutputStream(out) {
        override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
        override fun close() = flush()
    }
}
