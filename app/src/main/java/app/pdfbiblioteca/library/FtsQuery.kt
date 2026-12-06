package app.pdfbiblioteca.library

/** Convierte lo que escribe el usuario en una consulta FTS4 segura: cada palabra como prefijo, en minúsculas (sin operadores). */
object FtsQuery {
    private val separators = Regex("[^\\p{L}\\p{N}]+")

    fun build(text: String): String? {
        val tokens = text.lowercase().split(separators).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return null
        return tokens.joinToString(" ") { "$it*" }
    }
}
