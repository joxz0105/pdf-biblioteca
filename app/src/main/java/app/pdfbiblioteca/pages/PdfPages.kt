package app.pdfbiblioteca.pages

import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import java.io.File
import java.io.IOException
import java.io.OutputStream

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

    /**
     * Escribe en [out] el PDF [src] con las páginas de [pages], en ese orden y con ese giro extra.
     * [expectedCount] es el número de páginas que vio el editor (PdfRenderer); si PdfBox cuenta otro, el archivo
     * no se entiende igual y no se toca. El árbol de páginas se rehace plano bajo la raíz, después de copiar a
     * cada página lo que heredaba (recursos, tamaño, giro) de nodos intermedios.
     */
    fun writeEdited(src: File, expectedCount: Int, pages: List<EditedPage>, out: OutputStream, tempDir: File) {
        require(pages.isNotEmpty()) { "Un PDF necesita al menos una página" }
        require(pages.map { it.source }.toSet().size == pages.size) { "Páginas repetidas" }
        load(src, tempDir).use { doc ->
            if (doc.numberOfPages != expectedCount) throw PageException(PageError.Unreadable)
            val originals = (0 until expectedCount).map { doc.getPage(it) }
            for (page in originals) materializeInherited(page.cosObject)
            val root = doc.documentCatalog.cosObject.getDictionaryObject(COSName.PAGES) as? COSDictionary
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
            doc.save(out)
        }
    }

    /** Une [sources] en ese orden y escribe el resultado en [out]. Devuelve el número de páginas. */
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
                    merger.appendDocument(dest, doc)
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
