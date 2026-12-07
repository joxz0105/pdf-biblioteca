package app.pdfbiblioteca.viewer

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfTextTest {
    private lateinit var context: Context
    private lateinit var file: File

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        file = File(context.cacheDir, "prueba.pdf")
        PDDocument().use { doc ->
            listOf("Primera pagina sin nada", "Resumen de Facturación anual", "Otra Facturación más").forEach { line ->
                val page = PDPage()
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(72f, 700f)
                    cs.showText(line)
                    cs.endText()
                }
            }
            doc.save(file)
        }
    }

    @Test fun textoDeUnaPagina() = runBlocking {
        val text = PdfText.open(context, Uri.fromFile(file))
        assertNotNull(text)
        text!!.use { assertTrue(it.pageText(1).contains("Facturación")) }
    }

    @Test fun busqueda_devuelvePaginasConFragmento() = runBlocking {
        PdfText.open(context, Uri.fromFile(file))!!.use { t ->
            val hits = t.search("facturacion").toList()
            assertEquals(listOf(1, 2), hits.map { it.pageIndex })
            assertTrue(hits[0].snippet.contains("Facturación"))
        }
    }
}
