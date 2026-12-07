package app.pdfbiblioteca.pages

import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.Collections
import java.util.IdentityHashMap

enum class PageError(val message: String) {
    Protected("Este PDF está protegido: no se pueden editar sus páginas."),
    Unreadable("No se pudo leer el PDF: puede estar dañado."),
}

class PageException(val error: PageError, val fileName: String? = null) : Exception(error.message) {
    /** Con el nombre del archivo cuando se unen varios ("«X.pdf»: …"). */
    val userMessage: String get() = if (fileName == null) error.message else "«$fileName»: ${error.message}"
}

/** Escritura de PDFs con PdfBox. Bloqueante: llamar desde Dispatchers.IO. Los búferes de PdfBox van a archivos en [tempDir]. */
object PdfPages {
    /** Atributos que una página puede heredar de sus nodos padre en el árbol de páginas. */
    private val INHERITABLE = listOf(COSName.RESOURCES, COSName.MEDIA_BOX, COSName.CROP_BOX, COSName.ROTATE)

    /** Lo que se le quita a una página quitada para que, aunque algo la referencie, no arrastre datos. */
    private const val MAX_OUTLINE_ITEMS = 100_000

    private val DROPPED_KEYS = listOf(COSName.CONTENTS, COSName.RESOURCES, COSName.ANNOTS, COSName.getPDFName("Thumb"), COSName.getPDFName("B"), COSName.PARENT)

    /**
     * Escribe en [out] el PDF [src] con las páginas de [pages], en ese orden y con ese giro extra.
     * [expectedCount] es el número de páginas que vio el editor (PdfRenderer); si PdfBox cuenta otro, el archivo
     * no se entiende igual y no se toca. El árbol de páginas se rehace plano bajo la raíz, después de copiar a
     * cada página lo que heredaba (recursos, tamaño, giro) de nodos intermedios. Las páginas quitadas se vacían
     * y se podan marcadores, estructura etiquetada y campos de formulario que apuntaban a ellas.
     * Un fallo al leer se traduce a [PageException]; un fallo de escritura en [out] se propaga tal cual.
     * PdfBox cierra [out] al guardar.
     */
    fun writeEdited(src: File, expectedCount: Int, pages: List<EditedPage>, out: OutputStream, tempDir: File) {
        require(pages.isNotEmpty()) { "Un PDF necesita al menos una página" }
        require(pages.map { it.source }.toSet().size == pages.size) { "Páginas repetidas" }
        require(pages.all { it.rotation % 90 == 0 }) { "El giro debe ser múltiplo de 90" }
        load(src, tempDir).use { doc ->
            try {
                rebuild(doc, expectedCount, pages)
            } catch (e: IOException) {
                throw PageException(PageError.Unreadable)
            } catch (e: RuntimeException) {
                throw PageException(PageError.Unreadable)
            }
            doc.save(out)
        }
    }

    /**
     * Comprueba que [src] se puede editar y devuelve su número de páginas (contadas por el árbol real, como
     * [writeEdited]). Cifrado → [PageException] Protected; ilegible → Unreadable.
     */
    fun probe(src: File, tempDir: File): Int = load(src, tempDir).use { doc ->
        try {
            doc.pages.toList().size
        } catch (e: IOException) {
            throw PageException(PageError.Unreadable)
        } catch (e: RuntimeException) {
            throw PageException(PageError.Unreadable)
        }
    }

    private fun rebuild(doc: PDDocument, expectedCount: Int, pages: List<EditedPage>) {
        val originals = doc.pages.toList()
        if (originals.size != expectedCount) throw PageException(PageError.Unreadable)
        for (page in originals) materializeInherited(page.cosObject)
        val catalog = doc.documentCatalog.cosObject
        val root = catalog.getDictionaryObject(COSName.PAGES) as? COSDictionary
            ?: throw PageException(PageError.Unreadable)
        val kids = COSArray()
        for (p in pages) {
            val page = originals.getOrNull(p.source) ?: throw PageException(PageError.Unreadable)
            if (p.rotation != 0) page.rotation = (page.rotation + p.rotation).mod(360)
            page.cosObject.setItem(COSName.PARENT, root)
            kids.add(page.cosObject)
        }
        root.setItem(COSName.KIDS, kids)
        root.setInt(COSName.COUNT, pages.size)

        val kept = pages.map { it.source }.toSet()
        val dropped = originals.filterIndexed { i, _ -> i !in kept }.map { it.cosObject }
        if (dropped.isNotEmpty()) {
            val droppedIds = Collections.newSetFromMap(IdentityHashMap<COSBase, Boolean>()).apply { addAll(dropped) }
            pruneOutline(doc, droppedIds)
            catalog.removeItem(COSName.STRUCT_TREE_ROOT)
            catalog.removeItem(COSName.MARK_INFO)
            pruneForm(doc, droppedIds)
            for (d in dropped) for (key in DROPPED_KEYS) d.removeItem(key)
        }
        if (pages.map { it.source } != (0 until expectedCount).toList()) catalog.removeItem(COSName.getPDFName("PageLabels"))
    }

    private fun pruneOutline(doc: PDDocument, droppedIds: MutableSet<COSBase>) {
        val outline = doc.documentCatalog.documentOutline ?: return
        pruneChildren(doc, outline, droppedIds, Collections.newSetFromMap(IdentityHashMap()))
        if (outline.firstChild == null) doc.documentCatalog.cosObject.removeItem(COSName.OUTLINES)
    }

    /** [visited] (por identidad) corta ciclos de un índice dañado; [MAX_OUTLINE_ITEMS] es el tope de respaldo. */
    private fun pruneChildren(doc: PDDocument, node: PDOutlineNode, droppedIds: MutableSet<COSBase>, visited: MutableSet<COSDictionary>) {
        val keep = ArrayList<PDOutlineItem>()
        var child = node.firstChild
        while (child != null && visited.size < MAX_OUTLINE_ITEMS && visited.add(child.cosObject)) {
            val current = child
            child = current.nextSibling
            val target = runCatching { current.findDestinationPage(doc) }.getOrNull()
            if (target == null || target.cosObject !in droppedIds) keep += current
        }
        node.cosObject.removeItem(COSName.FIRST)
        node.cosObject.removeItem(COSName.LAST)
        node.cosObject.removeItem(COSName.COUNT)
        for (child in keep) {
            child.cosObject.removeItem(COSName.NEXT)
            child.cosObject.removeItem(COSName.PREV)
        }
        for (child in keep) {
            pruneChildren(doc, child, droppedIds, visited)
            node.addLast(child)
        }
    }

    private fun pruneForm(doc: PDDocument, droppedIds: MutableSet<COSBase>) {
        val form = doc.documentCatalog.getAcroForm(null) ?: return
        val fields = form.fields
        val remaining = fields.filterNot { f ->
            val widgets = f.widgets
            widgets.isNotEmpty() && widgets.all { w -> w.page?.cosObject?.let { it in droppedIds } == true }
        }
        if (remaining.size != fields.size) form.fields = remaining
    }

    /**
     * Une [sources] en ese orden y escribe el resultado en [out]. Devuelve el número de páginas.
     * Un fallo al leer un origen es [PageException] con su nombre; uno de escritura en [out] se propaga tal cual.
     * PdfBox cierra [out] al guardar.
     */
    fun merge(sources: List<File>, out: OutputStream, tempDir: File): Int {
        require(sources.size >= 2) { "Se unen al menos dos PDFs" }
        val opened = ArrayList<PDDocument>()
        try {
            PDDocument(memory(tempDir)).use { dest ->
                val merger = PDFMergerUtility()
                for (f in sources) {
                    // Cada origen queda abierto hasta guardar: el resultado lee de ellos al escribirse.
                    val doc = try {
                        load(f, tempDir)
                    } catch (e: PageException) {
                        throw PageException(e.error, f.name)
                    }
                    opened += doc
                    try {
                        merger.appendDocument(dest, doc)
                    } catch (e: IOException) {
                        throw PageException(PageError.Unreadable, f.name)
                    } catch (e: RuntimeException) {
                        throw PageException(PageError.Unreadable, f.name)
                    }
                }
                val count = dest.numberOfPages
                dest.save(out)
                return count
            }
        } finally {
            opened.forEach { runCatching { it.close() } }
        }
    }

    private fun memory(tempDir: File): MemoryUsageSetting = MemoryUsageSetting.setupTempFileOnly().setTempDir(tempDir)

    /** Abre con PdfBox. Cifrado (con o sin contraseña de apertura) → Protected; ilegible → Unreadable. */
    private fun load(f: File, tempDir: File): PDDocument {
        val doc = try {
            PDDocument.load(f, memory(tempDir))
        } catch (e: InvalidPasswordException) {
            throw PageException(PageError.Protected)
        } catch (e: IOException) {
            throw PageException(PageError.Unreadable)
        }
        if (doc.isEncrypted) {
            doc.close()
            throw PageException(PageError.Protected)
        }
        return doc
    }

    private fun materializeInherited(page: COSDictionary) {
        for (key in INHERITABLE) {
            if (page.getDictionaryObject(key) != null) continue
            inherited(page, key)?.let { page.setItem(key, it) }
        }
    }

    /** Valor de [key] en el primer nodo padre que lo tenga (con un tope por si el árbol tiene un ciclo). */
    private fun inherited(page: COSDictionary, key: COSName): COSBase? {
        var node = page.getDictionaryObject(COSName.PARENT, COSName.P) as? COSDictionary
        var depth = 0
        while (node != null && depth < 64) {
            node.getDictionaryObject(key)?.let { return it }
            node = node.getDictionaryObject(COSName.PARENT, COSName.P) as? COSDictionary
            depth++
        }
        return null
    }
}
