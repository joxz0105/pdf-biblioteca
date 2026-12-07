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
class CollectionDaoTest {
    private lateinit var db: LibraryDatabase
    private lateinit var dao: DocumentDao
    private lateinit var cols: CollectionDao

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LibraryDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.documents()
        cols = db.collections()
    }

    @After fun tearDown() = db.close()

    private fun doc(name: String, added: Long = 0, firstSeen: Long = 0, size: Long = 1, modified: Long = 0) =
        Document(path = "/s/$name", name = name, sizeBytes = size, modifiedAt = modified, addedAt = added, firstSeenAt = firstSeen)

    private fun insert(vararg d: Document) = runBlocking { dao.applySync(SyncPlan(d.toList(), emptyList(), emptyList())) }

    @Test fun coleccion_crearAgregarContarYListar() = runBlocking {
        insert(doc("b.pdf"), doc("a.pdf"), doc("c.pdf"))
        val ids = dao.all().associate { it.name to it.id }
        val c = cols.create("Trabajo", now = 1)
        cols.add(c, listOf(ids.getValue("b.pdf"), ids.getValue("a.pdf")))
        cols.add(c, listOf(ids.getValue("a.pdf"))) // repetido: se ignora
        assertEquals(listOf(CollectionWithCount(c, "Trabajo", 2)), cols.all().first())
        assertEquals(listOf("a.pdf", "b.pdf"), cols.documents(c).first().map { it.name })
    }

    @Test fun coleccion_quitarRenombrarYBorrarNoBorraDocumentos() = runBlocking {
        insert(doc("a.pdf"))
        val id = dao.all().single().id
        val c = cols.create("X", now = 1)
        cols.add(c, listOf(id))
        cols.remove(c, listOf(id))
        assertEquals(0, cols.all().first().single().count)
        cols.rename(c, "Y")
        assertEquals("Y", cols.all().first().single().name)
        cols.delete(c)
        assertTrue(cols.all().first().isEmpty())
        assertEquals(1, dao.all().size)
    }

    @Test fun borrarDocumento_loSacaDeLasColecciones() = runBlocking {
        insert(doc("a.pdf"), doc("b.pdf"))
        val ids = dao.all().associate { it.name to it.id }
        val c = cols.create("X", now = 1)
        cols.add(c, ids.values.toList())
        dao.deleteAll(listOf(ids.getValue("a.pdf")))
        assertEquals(listOf("b.pdf"), cols.documents(c).first().map { it.name })
    }

    @Test fun coleccion_nuevaEstaVacia() = runBlocking {
        val c = cols.create("Vacía", now = 1)
        assertTrue(cols.documents(c).first().isEmpty())
        assertEquals(0, cols.all().first().single().count)
    }
}
