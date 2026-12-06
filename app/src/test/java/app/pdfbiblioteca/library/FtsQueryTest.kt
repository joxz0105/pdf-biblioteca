package app.pdfbiblioteca.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FtsQueryTest {
    @Test fun vacioOSoloSimbolos_esNull() {
        assertNull(FtsQuery.build(""))
        assertNull(FtsQuery.build("   "))
        assertNull(FtsQuery.build("--_.."))
    }

    @Test fun cadaPalabraEsPrefijo() {
        assertEquals("factura* 2024*", FtsQuery.build("  Factura 2024 "))
    }

    @Test fun separaPorSimbolosYQuitaOperadores() {
        assertEquals("a* b*", FtsQuery.build("a-b"))
        assertEquals("x* or* y*", FtsQuery.build("\"x\" OR y"))
    }

    @Test fun conservaAcentos() {
        assertEquals("facturación*", FtsQuery.build("Facturación"))
    }
}
