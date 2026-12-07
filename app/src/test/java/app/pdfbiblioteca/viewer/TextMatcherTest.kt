package app.pdfbiblioteca.viewer

import org.junit.Assert.assertEquals
import org.junit.Test

class TextMatcherTest {
    @Test fun fold_quitaAcentosYMayusculasSinCambiarLargo() {
        val s = "Facturación ÑANDÚ\nfin"
        assertEquals("facturacion nandu fin", TextMatcher.fold(s))
        assertEquals(s.length, TextMatcher.fold(s).length)
    }

    @Test fun find_ignoraAcentosMayusculasYSaltosDeLinea() {
        assertEquals(6, TextMatcher.find("Total\nFacturación anual", "facturacion"))
        assertEquals(0, TextMatcher.find("Total\nanual", "total anual"))
        assertEquals(-1, TextMatcher.find("nada aquí", "factura"))
    }

    @Test fun find_consultaVaciaNoEncuentra() {
        assertEquals(-1, TextMatcher.find("algo", "   "))
    }

    @Test fun snippet_recortaConPuntosSuspensivos() {
        val text = "a".repeat(100) + " clave " + "b".repeat(100)
        val i = TextMatcher.find(text, "clave")
        val s = TextMatcher.snippet(text, i, "clave".length, radius = 10)
        assertEquals("…" + "a".repeat(9) + " clave " + "b".repeat(9) + "…", s)
    }

    @Test fun snippet_sinRecorteAlBordeYConEspaciosNormalizados() {
        val text = "clave\n\nfinal"
        assertEquals("clave final", TextMatcher.snippet(text, 0, 5, radius = 40))
    }
}
