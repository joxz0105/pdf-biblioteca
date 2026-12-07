package app.pdfbiblioteca.pages

/** Una página del resultado: su índice en el PDF original (base 0) y el giro extra en grados (0, 90, 180 o 270). */
data class EditedPage(val source: Int, val rotation: Int = 0)

/**
 * Operaciones puras sobre la lista editada. Cada una devuelve una lista nueva. Las selecciones son conjuntos de
 * `source`: no cambian al reordenar, porque una página original aparece a lo sumo una vez.
 */
object PageEdits {
    fun initial(count: Int): List<EditedPage> = List(count) { EditedPage(it) }

    fun remove(pages: List<EditedPage>, sources: Set<Int>): List<EditedPage> = pages.filter { it.source !in sources }

    fun rotate(pages: List<EditedPage>, sources: Set<Int>, degrees: Int = 90): List<EditedPage> =
        pages.map { if (it.source in sources) it.copy(rotation = (it.rotation + degrees).mod(360)) else it }

    /** Mueve la página de la posición [from] a la posición [to]. Posiciones fuera de rango: sin cambios. */
    fun move(pages: List<EditedPage>, from: Int, to: Int): List<EditedPage> {
        if (from == to || from !in pages.indices || to !in pages.indices) return pages
        val list = pages.toMutableList()
        list.add(to, list.removeAt(from))
        return list
    }

    /** Las páginas seleccionadas, en el orden y con el giro actuales (para extraer). */
    fun only(pages: List<EditedPage>, sources: Set<Int>): List<EditedPage> = pages.filter { it.source in sources }

    fun isUnchanged(pages: List<EditedPage>, originalCount: Int): Boolean =
        pages.size == originalCount && pages.withIndex().all { (i, p) -> p.source == i && p.rotation == 0 }
}
