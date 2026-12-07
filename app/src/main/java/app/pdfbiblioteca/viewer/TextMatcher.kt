package app.pdfbiblioteca.viewer

import java.text.Normalizer

/** Búsqueda insensible a mayúsculas, acentos y saltos de línea. `fold` conserva el largo, así los índices sirven en el texto original. */
object TextMatcher {

    fun fold(text: String): String {
        val out = CharArray(text.length)
        for (i in text.indices) out[i] = foldChar(text[i])
        return String(out)
    }

    /** Índice (en el texto original) de la primera coincidencia, o -1. */
    fun find(text: String, query: String): Int {
        val q = fold(query.trim()).replace(Regex(" +"), " ")
        if (q.isEmpty()) return -1
        return fold(text).indexOf(q)
    }

    /** Fragmento alrededor de la coincidencia, en una sola línea, con "…" donde se recorta. */
    fun snippet(text: String, index: Int, length: Int, radius: Int = 40): String {
        val start = (index - radius).coerceAtLeast(0)
        val end = (index + length + radius).coerceAtMost(text.length)
        val body = text.substring(start, end).replace(Regex("\\s+"), " ").trim()
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < text.length) "…" else ""
        return prefix + body + suffix
    }

    private fun foldChar(c: Char): Char {
        if (c.isWhitespace()) return ' '
        val base = if (c.code < 128) c else Normalizer.normalize(c.toString(), Normalizer.Form.NFD)[0]
        return base.lowercaseChar()
    }
}
