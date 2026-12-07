package app.pdfbiblioteca.viewer

import android.content.Context

class ViewerPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("viewer", Context.MODE_PRIVATE)

    var nightMode: Boolean
        get() = prefs.getBoolean(KEY_NIGHT, false)
        set(value) = prefs.edit().putBoolean(KEY_NIGHT, value).apply()

    private companion object {
        const val KEY_NIGHT = "night_mode"
    }
}
