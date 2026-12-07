package app.pdfbiblioteca.files

object FileNames {
    private const val MAX_BYTES = 255

    /** Nombre válido terminado en .pdf, o null. Se quita un ".pdf" escrito por el usuario y se vuelve a poner. */
    fun sanitize(input: String): String? {
        val base = input.trim().removeSuffixIgnoreCase(".pdf").trim()
        if (base.isEmpty() || base == "." || base == "..") return null
        if (base.startsWith('.')) return null
        // '/' y NUL no existen en rutas; el resto lo rechazan FAT/exFAT (tarjetas SD).
        if (base.any { it == '/' || it == '\u0000' || it in "\\:*?\"<>|" }) return null
        val name = "$base.pdf"
        return if (name.toByteArray(Charsets.UTF_8).size > MAX_BYTES) null else name
    }

    /** "Doc.pdf" → "Doc (copia).pdf", "Doc (copia 2).pdf", … el primero libre. */
    fun copyName(name: String, taken: (String) -> Boolean): String = suffixedName(name, "copia", taken)

    /** "Doc.pdf" + "editado" → "Doc (editado).pdf", "Doc (editado 2).pdf", … el primero libre. */
    fun suffixedName(name: String, label: String, taken: (String) -> Boolean): String {
        val base = name.removeSuffixIgnoreCase(".pdf")
        var n = 1
        while (true) {
            val candidate = if (n == 1) "$base ($label).pdf" else "$base ($label $n).pdf"
            if (!taken(candidate)) return candidate
            n++
        }
    }

    private fun String.removeSuffixIgnoreCase(suffix: String): String =
        if (endsWith(suffix, ignoreCase = true)) dropLast(suffix.length) else this
}
