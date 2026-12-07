package app.pdfbiblioteca.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FileNamesTest {
    @Test fun sanitize_agregaPdfYRecorta() {
        assertEquals("Informe final.pdf", FileNames.sanitize("  Informe final  "))
        assertEquals("Informe.pdf", FileNames.sanitize("Informe.PDF"))
    }

    @Test fun sanitize_rechazaVaciosYSeparadores() {
        assertNull(FileNames.sanitize("   "))
        assertNull(FileNames.sanitize(".pdf"))
        assertNull(FileNames.sanitize("a/b"))
        assertNull(FileNames.sanitize(".."))
    }

    @Test fun sanitize_rechazaOcultosYCaracteresDeFat() {
        assertNull(FileNames.sanitize(".oculto"))
        assertNull(FileNames.sanitize("a:b"))
        for (c in "\\:*?\"<>|") assertNull("a${c}b", FileNames.sanitize("a${c}b"))
    }

    @Test fun copyName_primeraYSiguientes() {
        assertEquals("Doc (copia).pdf", FileNames.copyName("Doc.pdf") { false })
        val taken = setOf("Doc (copia).pdf", "Doc (copia 2).pdf")
        assertEquals("Doc (copia 3).pdf", FileNames.copyName("Doc.pdf") { it in taken })
    }

    @Test fun suffixedName_buscaElPrimeroLibre() {
        val taken = setOf("Doc (editado).pdf")
        assertEquals("Doc (editado 2).pdf", FileNames.suffixedName("Doc.pdf", "editado") { it in taken })
        assertEquals("Doc (unido).pdf", FileNames.suffixedName("Doc.PDF", "unido") { false })
    }

    @Test fun sanitize_rechazaNombresDemasiadoLargos() {
        assertNull(FileNames.sanitize("a".repeat(252)))
        assertEquals("a".repeat(251) + ".pdf", FileNames.sanitize("a".repeat(251)))
    }
}
