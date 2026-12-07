package app.pdfbiblioteca.files

import android.content.Context
import java.io.File

/** Temporales de guardado en curso. Si el proceso muere a mitad de un guardado, el próximo arranque los borra. */
class PendingTemps(context: Context) {
    private val prefs = context.getSharedPreferences("pending_temps", Context.MODE_PRIVATE)

    fun add(file: File) = synchronized(LOCK) {
        prefs.edit().putStringSet(KEY, current() + file.path).commit()
        Unit
    }

    fun remove(file: File) = synchronized(LOCK) {
        prefs.edit().putStringSet(KEY, current() - file.path).apply()
    }

    /** Borra los temporales registrados (solo si el nombre es de los nuestros) y vacía el registro. Bloqueante. */
    fun cleanUp() = synchronized(LOCK) {
        for (p in current()) {
            val f = File(p)
            if (NAME.matches(f.name)) runCatching { f.delete() }
        }
        prefs.edit().putStringSet(KEY, emptySet()).commit()
    }

    private fun current(): Set<String> = prefs.getStringSet(KEY, emptySet())?.toSet() ?: emptySet()

    private companion object {
        /** Compartido entre instancias: el registro es uno solo por proceso. */
        val LOCK = Any()
        const val KEY = "paths"
        val NAME = Regex("""^\.pdfb-\d+\.part$""")
    }
}
