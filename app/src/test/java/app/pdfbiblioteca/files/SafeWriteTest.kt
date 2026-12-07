package app.pdfbiblioteca.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class SafeWriteTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun toTemp_escribeTodoAunqueElEscritorCierreElStream() {
        val t = SafeWrite.toTemp(tmp.root) { out ->
            out.write("hola".toByteArray())
            out.close() // PdfBox cierra el stream al guardar
        }
        assertTrue(t.name.startsWith(".pdfb-"))
        assertTrue(t.name.endsWith(".part"))
        assertEquals(tmp.root, t.parentFile)
        assertEquals("hola", t.readText())
    }

    @Test fun toTemp_siFallaNoDejaNada() {
        try {
            SafeWrite.toTemp(tmp.root) { out ->
                out.write(1)
                throw IOException("disco lleno")
            }
            fail("Se esperaba IOException")
        } catch (e: IOException) {
            assertEquals("disco lleno", e.message)
        }
        assertEquals(0, tmp.root.listFiles()!!.size)
    }
}
