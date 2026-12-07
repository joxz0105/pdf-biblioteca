package app.pdfbiblioteca.library

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DocumentDaoTest {
    private lateinit var db: LibraryDatabase
    private lateinit var dao: DocumentDao

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LibraryDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.documents()
    }

    @After fun tearDown() = db.close()

    private fun doc(name: String, added: Long = 0, firstSeen: Long = 0, size: Long = 1, modified: Long = 0) =
        Document(path = "/s/$name", name = name, sizeBytes = size, modifiedAt = modified, addedAt = added, firstSeenAt = firstSeen)

    private fun insert(vararg d: Document) = runBlocking { dao.applySync(SyncPlan(d.toList(), emptyList(), emptyList())) }

    @Test fun busqueda_prefijoSinAcentosYPorPalabra() = runBlocking {
        insert(doc("Facturación_2024.pdf"), doc("contrato alquiler.pdf"))
        assertEquals(listOf("Facturación_2024.pdf"), dao.search(FtsQuery.build("factu")!!).first().map { it.name })
        assertEquals(listOf("Facturación_2024.pdf"), dao.search(FtsQuery.build("facturacion 2024")!!).first().map { it.name })
        assertEquals(listOf("contrato alquiler.pdf"), dao.search(FtsQuery.build("alq")!!).first().map { it.name })
        assertTrue(dao.search(FtsQuery.build("zzz")!!).first().isEmpty())
    }

    @Test fun recientes_soloAbiertosYOrdenDescendente() = runBlocking {
        insert(doc("a.pdf"), doc("b.pdf"), doc("c.pdf"))
        val all = dao.all().associateBy { it.name }
        dao.markOpened(all.getValue("a.pdf").id, 100)
        dao.markOpened(all.getValue("c.pdf").id, 200)
        assertEquals(listOf("c.pdf", "a.pdf"), dao.recents().first().map { it.name })
    }

    @Test fun nuevos_porFechaDeLlegadaOPorPrimeraVez() = runBlocking {
        insert(
            doc("viejo.pdf", added = 10, firstSeen = 10),
            doc("reciente.pdf", added = 500, firstSeen = 500),
            doc("descubierto.pdf", added = 10, firstSeen = 900),
        )
        val names = dao.newOnes(addedSince = 400, seenSince = 800).first().map { it.name }.toSet()
        assertEquals(setOf("reciente.pdf", "descubierto.pdf"), names)
    }

    @Test fun ordenes() = runBlocking {
        insert(doc("b.pdf", size = 5, modified = 1), doc("A.pdf", size = 9, modified = 3), doc("c.pdf", size = 1, modified = 2))
        assertEquals(listOf("A.pdf", "b.pdf", "c.pdf"), dao.allByName().first().map { it.name })
        assertEquals(listOf("A.pdf", "c.pdf", "b.pdf"), dao.allByDate().first().map { it.name })
        assertEquals(listOf("A.pdf", "b.pdf", "c.pdf"), dao.allBySize().first().map { it.name })
    }

    @Test fun applySync_actualizaYBorraTambienEnLaBusqueda() = runBlocking {
        insert(doc("uno.pdf"), doc("dos.pdf"))
        val all = dao.all().associateBy { it.name }
        val renamed = all.getValue("uno.pdf").copy(name = "primero.pdf")
        dao.applySync(SyncPlan(emptyList(), listOf(renamed), listOf(all.getValue("dos.pdf").id)))
        assertEquals(listOf("primero.pdf"), dao.all().map { it.name })
        assertTrue(dao.search(FtsQuery.build("dos")!!).first().isEmpty())
        assertEquals(1, dao.search(FtsQuery.build("primero")!!).first().size)
    }

    @Test fun porRuta_encuentraONulo() = runBlocking {
        insert(doc("a.pdf"))
        assertEquals("a.pdf", dao.byPath("/s/a.pdf")?.name)
        assertEquals(null, dao.byPath("/s/zzz.pdf"))
    }

    @Test fun ultimaPagina_seGuarda() = runBlocking {
        insert(doc("a.pdf"))
        val id = dao.all().single().id
        dao.setLastPage(id, 12)
        assertEquals(12, dao.all().single().lastPage)
    }

    @Test fun sincronizacion_noPisaPaginaNiApertura() = runBlocking {
        insert(doc("a.pdf"))
        val stale = dao.all().single()
        dao.markOpened(stale.id, 100)
        dao.setLastPage(stale.id, 7)
        dao.applySync(SyncPlan(emptyList(), listOf(stale.copy(name = "nuevo.pdf", modifiedAt = 5, pageCount = null)), emptyList()))
        val after = dao.all().single()
        assertEquals("nuevo.pdf", after.name)
        assertEquals(5L, after.modifiedAt)
        assertEquals(100L, after.lastOpenedAt)
        assertEquals(7, after.lastPage)
    }

    @Test fun setPageCount() = runBlocking {
        insert(doc("a.pdf"))
        val id = dao.all().single().id
        dao.setPageCount(id, 12)
        assertEquals(12, dao.all().single().pageCount)
    }
}
