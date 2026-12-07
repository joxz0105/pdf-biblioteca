package app.pdfbiblioteca.library

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), LibraryDatabase::class.java)

    @Test fun migra1a2_conservaDocumentosYCreaColecciones() {
        helper.createDatabase("m.db", 1).use { db ->
            db.execSQL(
                "INSERT INTO documents (id, path, name, sizeBytes, modifiedAt, addedAt, firstSeenAt, lastPage, favorite) " +
                    "VALUES (7, '/s/a.pdf', 'a.pdf', 1, 2, 3, 3, 5, 1)"
            )
        }
        helper.runMigrationsAndValidate("m.db", 2, true, LibraryDatabase.MIGRATION_1_2).use { db ->
            db.query("SELECT lastPage, favorite FROM documents WHERE id = 7").use { c ->
                c.moveToFirst()
                assertEquals(5, c.getInt(0))
                assertEquals(1, c.getInt(1))
            }
            db.execSQL("INSERT INTO collections (id, name, createdAt) VALUES (1, 'X', 0)")
            db.execSQL("INSERT INTO document_collections (documentId, collectionId) VALUES (7, 1)")
        }
    }
}
