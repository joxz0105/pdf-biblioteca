package app.pdfbiblioteca.library

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class FormattersTest {
    private val zone = ZoneOffset.UTC
    private fun at(y: Int, m: Int, d: Int, h: Int = 12) = LocalDateTime.of(y, m, d, h, 0).toInstant(zone).toEpochMilli()

    @Test fun tamanos() {
        assertEquals("500 B", Formatters.size(500))
        assertEquals("2 KB", Formatters.size(2048))
        assertEquals("1,2 MB", Formatters.size(1_258_291))
        assertEquals("3,0 GB", Formatters.size(3L * 1024 * 1024 * 1024))
    }

    @Test fun fechas() {
        val now = at(2026, 12, 6, 15)
        assertEquals("Hoy", Formatters.date(at(2026, 12, 6, 1), now, zone))
        assertEquals("Ayer", Formatters.date(at(2026, 12, 5), now, zone))
        assertEquals("3 sep", Formatters.date(at(2026, 9, 3), now, zone))
        assertEquals("28 ene 2025", Formatters.date(at(2025, 1, 28), now, zone))
    }

    @Test fun nombreSinExtension() {
        assertEquals("Contrato", Formatters.displayName("Contrato.pdf"))
        assertEquals("Informe", Formatters.displayName("Informe.PDF"))
        assertEquals("notas.txt", Formatters.displayName("notas.txt"))
    }
}
