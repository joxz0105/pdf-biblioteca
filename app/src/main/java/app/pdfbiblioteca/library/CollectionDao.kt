package app.pdfbiblioteca.library

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
abstract class CollectionDao {

    @Query(
        "SELECT c.id AS id, c.name AS name, COUNT(dc.documentId) AS count FROM collections c " +
            "LEFT JOIN document_collections dc ON dc.collectionId = c.id GROUP BY c.id ORDER BY c.name COLLATE NOCASE ASC"
    )
    abstract fun all(): Flow<List<CollectionWithCount>>

    @Insert
    protected abstract suspend fun insert(c: DocCollection): Long

    suspend fun create(name: String, now: Long): Long = insert(DocCollection(name = name, createdAt = now))

    @Query("UPDATE collections SET name = :name WHERE id = :id")
    abstract suspend fun rename(id: Long, name: String)

    /** Borra solo la agrupación; los documentos quedan. */
    @Query("DELETE FROM collections WHERE id = :id")
    abstract suspend fun delete(id: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertLinks(links: List<DocumentCollection>)

    suspend fun add(collectionId: Long, ids: List<Long>) = insertLinks(ids.map { DocumentCollection(it, collectionId) })

    @Query("DELETE FROM document_collections WHERE collectionId = :collectionId AND documentId IN (:ids)")
    abstract suspend fun remove(collectionId: Long, ids: List<Long>)

    @Query(
        "SELECT d.* FROM documents d JOIN document_collections dc ON dc.documentId = d.id " +
            "WHERE dc.collectionId = :collectionId ORDER BY d.name COLLATE NOCASE ASC"
    )
    abstract fun documents(collectionId: Long): Flow<List<Document>>
}
