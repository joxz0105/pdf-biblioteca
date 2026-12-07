package app.pdfbiblioteca.pages

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfPagesTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var tempDir: File

    @Before fun setUp() {
        PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext<Context>())
        tempDir = tmp.newFolder("pdfbox")
    }

    private fun addLabeledPage(doc: PDDocument, label: String) {
        val page = PDPage()
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            cs.beginText()
            cs.setFont(PDType1Font.HELVETICA, 12f)
            cs.newLineAtOffset(20f, 300f)
            cs.showText(label)
            cs.endText()
        }
    }

    private fun pdf(name: String, labels: List<String>, configure: (PDDocument) -> Unit = {}): File {
        val f = File(tmp.root, name)
        PDDocument().use { doc ->
            labels.forEach { addLabeledPage(doc, it) }
            configure(doc)
            doc.save(f)
        }
        return f
    }

    // Se quitan los espacios y saltos: en páginas giradas el extractor parte las etiquetas en varias líneas.
    private fun texts(f: File): List<String> = PDDocument.load(f).use { d ->
        (1..d.numberOfPages).map { i -> PDFTextStripper().apply { startPage = i; endPage = i }.getText(d).filter { !it.isWhitespace() } }
    }

    private fun write(src: File, count: Int, pages: List<EditedPage>): File {
        val out = File(tmp.root, "salida.pdf")
        out.outputStream().use { PdfPages.writeEdited(src, count, pages, it, tempDir) }
        return out
    }

    private fun expectError(error: PageError, block: () -> Unit) {
        try {
            block()
            fail("Se esperaba $error")
        } catch (e: PageException) {
            assertEquals(error, e.error)
        }
    }

    @Test fun reordenaYQuita() {
        val src = pdf("a.pdf", listOf("A1", "A2", "A3", "A4"))
        val out = write(src, 4, listOf(EditedPage(3), EditedPage(0), EditedPage(2)))
        assertEquals(listOf("A4", "A1", "A3"), texts(out))
    }

    @Test fun rotar_sumaAlGiroQueYaTenia() {
        val src = pdf("a.pdf", listOf("A1", "A2")) { it.getPage(1).rotation = 90 }
        val out = write(src, 2, listOf(EditedPage(0, 90), EditedPage(1, 270)))
        PDDocument.load(out).use {
            assertEquals(90, it.getPage(0).rotation)
            assertEquals(0, it.getPage(1).rotation)
        }
    }

    @Test fun arbolAnidado_conservaAtributosHeredados() {
        val src = pdf("anidado.pdf", listOf("A1", "A2", "A3")) { doc ->
            // Las páginas pasan a un nodo intermedio que les hereda MediaBox y Rotate.
            val root = doc.documentCatalog.cosObject.getDictionaryObject(COSName.PAGES) as COSDictionary
            val kids = root.getDictionaryObject(COSName.KIDS) as COSArray
            val mid = COSDictionary().apply {
                setItem(COSName.TYPE, COSName.PAGES)
                setItem(COSName.PARENT, root)
                setItem(COSName.KIDS, kids)
                setInt(COSName.COUNT, kids.size())
                setItem(COSName.MEDIA_BOX, PDRectangle(0f, 0f, 300f, 400f).cosArray)
                setInt(COSName.ROTATE, 180)
            }
            // Los recursos (Helvetica como /F1 en las tres páginas) pasan al nodo intermedio.
            mid.setItem(COSName.RESOURCES, (kids.getObject(0) as COSDictionary).getDictionaryObject(COSName.RESOURCES))
            for (i in 0 until kids.size()) {
                val page = kids.getObject(i) as COSDictionary
                page.removeItem(COSName.RESOURCES)
                page.setItem(COSName.PARENT, mid)
                page.removeItem(COSName.MEDIA_BOX)
                page.removeItem(COSName.ROTATE)
            }
            root.setItem(COSName.KIDS, COSArray().apply { add(mid) })
        }
        val out = write(src, 3, listOf(EditedPage(2), EditedPage(0, 90)))
        assertEquals(listOf("A3", "A1"), texts(out))
        PDDocument.load(out).use {
            assertEquals(300f, it.getPage(0).mediaBox.width)
            assertEquals(400f, it.getPage(0).mediaBox.height)
            assertEquals(180, it.getPage(0).rotation)
            assertEquals(270, it.getPage(1).rotation)
        }
    }

    @Test fun quitar_noDejaLaPaginaEnElArchivo() {
        val src = pdf("o.pdf", listOf("A1", "A2", "A3")) { doc ->
            val outline = PDDocumentOutline()
            doc.documentCatalog.documentOutline = outline
            for (i in 0 until 3) {
                outline.addLast(PDOutlineItem().apply {
                    title = "T${i + 1}"
                    destination = PDPageFitDestination().apply { page = doc.getPage(i) }
                })
            }
        }
        val out = write(src, 3, listOf(EditedPage(0), EditedPage(2)))
        PDDocument.load(out).use { doc ->
            assertEquals(listOf("T1", "T3"), doc.documentCatalog.documentOutline.children().map { it.title })
            val inTree = doc.pages.map { it.cosObject }
            val strays = doc.document.objects.map { it.getObject() }.filterIsInstance<COSDictionary>()
                .filter { it.getCOSName(COSName.TYPE) == COSName.PAGE && inTree.none { p -> p === it } }
            assertEquals(emptyList<COSDictionary>(), strays)
        }
    }

    @Test fun quitar_paginaReferenciadaPorUnEnlace_quedaVacia() {
        val src = pdf("l.pdf", listOf("A1", "A2")) { doc ->
            doc.getPage(0).annotations = listOf(PDAnnotationLink().apply {
                rectangle = PDRectangle(0f, 0f, 50f, 50f)
                destination = PDPageFitDestination().apply { page = doc.getPage(1) }
            })
        }
        val out = write(src, 2, listOf(EditedPage(0)))
        PDDocument.load(out).use { doc ->
            val inTree = doc.pages.map { it.cosObject }
            val strays = doc.document.objects.map { it.getObject() }.filterIsInstance<COSDictionary>()
                .filter { it.getCOSName(COSName.TYPE) == COSName.PAGE && inTree.none { p -> p === it } }
            for (d in strays) {
                assertEquals(null, d.getDictionaryObject(COSName.CONTENTS))
                assertEquals(null, d.getDictionaryObject(COSName.RESOURCES))
            }
        }
    }

    @Test fun cantidadDistintaALaEsperada_falla() {
        val src = pdf("a.pdf", listOf("A1", "A2"))
        expectError(PageError.Unreadable) { write(src, 5, listOf(EditedPage(0))) }
    }

    @Test fun protegido_noSeEdita() {
        val src = pdf("p.pdf", listOf("A1")) { doc ->
            doc.protect(StandardProtectionPolicy("dueño", "", AccessPermission()).apply { encryptionKeyLength = 128 })
        }
        expectError(PageError.Protected) { write(src, 1, listOf(EditedPage(0))) }
    }

    @Test fun probe_cuentaPaginas() {
        val src = pdf("p3.pdf", listOf("A", "B", "C"))
        assertEquals(3, PdfPages.probe(src, tempDir))
    }

    @Test fun probe_protegido() {
        val src = pdf("p.pdf", listOf("A1")) { doc ->
            doc.protect(StandardProtectionPolicy("dueño", "", AccessPermission()).apply { encryptionKeyLength = 128 })
        }
        expectError(PageError.Protected) { PdfPages.probe(src, tempDir) }
    }

    @Test fun probe_conContrasenaDeApertura() {
        val src = pdf("u.pdf", listOf("A1")) { doc ->
            doc.protect(StandardProtectionPolicy("dueño", "abrir", AccessPermission()).apply { encryptionKeyLength = 128 })
        }
        expectError(PageError.Protected) { PdfPages.probe(src, tempDir) }
    }

    @Test fun unir_enElOrdenDado() {
        val a = pdf("a.pdf", listOf("A1", "A2"))
        val b = pdf("b.pdf", listOf("B1"))
        val out = File(tmp.root, "unido.pdf")
        val count = out.outputStream().use { PdfPages.merge(listOf(b, a), it, tempDir) }
        assertEquals(3, count)
        assertEquals(listOf("B1", "A1", "A2"), texts(out))
    }
}
