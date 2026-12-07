package app.pdfbiblioteca.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySyncTest {
    private val now = 1_000_000L

    private fun scanned(path: String, size: Long = 10, modified: Long = 5, added: Long = 3) =
        ScannedPdf(path = path, name = path.substringAfterLast('/'), sizeBytes = size, modifiedAt = modified, addedAt = added)

    private fun doc(id: Long, path: String, size: Long = 10, modified: Long = 5, pageCount: Int? = 4) =
        Document(id = id, path = path, name = path.substringAfterLast('/'), sizeBytes = size, modifiedAt = modified,
            addedAt = 3, firstSeenAt = 3, pageCount = pageCount)

    @Test fun primeraSincronizacion_firstSeenEsLaFechaDelArchivo() {
        val plan = LibrarySync.plan(emptyList(), listOf(scanned("/a/x.pdf", added = 42)), now)
        assertEquals(1, plan.inserts.size)
        assertEquals(42L, plan.inserts[0].firstSeenAt)
    }

    @Test fun sincronizacionPosterior_nuevoUsaAhora() {
        val plan = LibrarySync.plan(listOf(doc(1, "/a/x.pdf")), listOf(scanned("/a/x.pdf"), scanned("/a/y.pdf")), now)
        assertEquals(listOf("/a/y.pdf"), plan.inserts.map { it.path })
        assertEquals(now, plan.inserts[0].firstSeenAt)
        assertTrue(plan.updates.isEmpty())
        assertTrue(plan.deleteIds.isEmpty())
    }

    @Test fun sinCambios_planVacio() {
        val plan = LibrarySync.plan(listOf(doc(1, "/a/x.pdf")), listOf(scanned("/a/x.pdf")), now)
        assertTrue(plan.isEmpty)
    }

    @Test fun modificado_actualizaYReiniciaPaginas() {
        val plan = LibrarySync.plan(listOf(doc(1, "/a/x.pdf")), listOf(scanned("/a/x.pdf", size = 99, modified = 6)), now)
        assertEquals(1, plan.updates.size)
        assertEquals(1L, plan.updates[0].id)
        assertEquals(99L, plan.updates[0].sizeBytes)
        assertNull(plan.updates[0].pageCount)
    }

    @Test fun soloCambiaTamano_conservaPaginas() {
        val plan = LibrarySync.plan(listOf(doc(1, "/a/x.pdf")), listOf(scanned("/a/x.pdf", size = 99)), now)
        assertEquals(4, plan.updates[0].pageCount)
    }

    @Test fun desaparecido_seBorra() {
        val plan = LibrarySync.plan(listOf(doc(1, "/a/x.pdf"), doc(2, "/a/y.pdf")), listOf(scanned("/a/x.pdf")), now)
        assertEquals(listOf(2L), plan.deleteIds)
    }

    @Test fun rutasDuplicadas_seInsertanUnaVez() {
        val plan = LibrarySync.plan(emptyList(), listOf(scanned("/a/x.pdf"), scanned("/a/x.pdf")), now)
        assertEquals(1, plan.inserts.size)
    }

    @Test fun archivoQueExisteAunqueMediaStoreNoLoListe_seConserva() {
        val plan = LibrarySync.plan(listOf(doc(1, "/a/movido.pdf")), emptyList(), now, exists = { it == "/a/movido.pdf" })
        assertTrue(plan.deleteIds.isEmpty())
    }

    @Test fun listadoPeroInexistente_noSeAgregaYSeBorraSiEstaba() {
        val plan = LibrarySync.plan(
            listOf(doc(1, "/a/viejo.pdf")),
            listOf(scanned("/a/fantasma.pdf")),
            now,
            exists = { false },
        )
        assertTrue(plan.inserts.isEmpty())
        assertEquals(listOf(1L), plan.deleteIds)
    }

    @Test fun yaIndexadoYListado_noSeConsultaElDisco() {
        val plan = LibrarySync.plan(
            listOf(doc(1, "/a/a.pdf")),
            listOf(scanned("/a/a.pdf")),
            now,
            exists = { error("no debe consultarse") },
        )
        assertTrue(plan.deleteIds.isEmpty())
    }
}
