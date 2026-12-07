package app.pdfbiblioteca.pages

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageEditsTest {
    private val five = PageEdits.initial(5)

    @Test fun quitar_porPaginaOriginal() {
        assertEquals(listOf(0, 2, 4), PageEdits.remove(five, setOf(1, 3)).map { it.source })
    }

    @Test fun rotar_sumaYDaLaVuelta() {
        var p = five
        repeat(5) { p = PageEdits.rotate(p, setOf(2)) }
        assertEquals(90, p[2].rotation)
        assertEquals(0, p[0].rotation)
        assertEquals(270, PageEdits.rotate(five, setOf(0), degrees = -90)[0].rotation)
    }

    @Test fun mover_haciaAdelanteYAtras() {
        assertEquals(listOf(1, 2, 0, 3, 4), PageEdits.move(five, 0, 2).map { it.source })
        assertEquals(listOf(4, 0, 1, 2, 3), PageEdits.move(five, 4, 0).map { it.source })
        assertEquals(five, PageEdits.move(five, 1, 9))
    }

    @Test fun soloSeleccionadas_conservaOrdenYGiro() {
        val edited = PageEdits.rotate(PageEdits.move(five, 4, 0), setOf(4))
        assertEquals(listOf(EditedPage(4, 90), EditedPage(1)), PageEdits.only(edited, setOf(1, 4)))
    }

    @Test fun sinCambios() {
        assertTrue(PageEdits.isUnchanged(five, 5))
        assertFalse(PageEdits.isUnchanged(PageEdits.move(five, 0, 1), 5))
        assertFalse(PageEdits.isUnchanged(PageEdits.remove(five, setOf(4)), 5))
        var p = five
        repeat(4) { p = PageEdits.rotate(p, setOf(0)) }
        assertTrue(PageEdits.isUnchanged(p, 5))
    }
}
