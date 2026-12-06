package app.pdfbiblioteca.library

import android.content.Context

class LibraryPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("library", Context.MODE_PRIVATE)

    /** Última vez que el usuario abrió la pestaña "Nuevos" (0 = nunca, antes de la primera sincronización). */
    var newTabSeenAt: Long
        get() = prefs.getLong(KEY_NEW_SEEN, 0L)
        set(value) = prefs.edit().putLong(KEY_NEW_SEEN, value).apply()

    private companion object {
        const val KEY_NEW_SEEN = "new_tab_seen_at"
    }
}
