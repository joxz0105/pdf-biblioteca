package app.pdfbiblioteca.library

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class DocumentDao {

    @Query("SELECT * FROM documents")
    abstract suspend fun all(): List<Document>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertAll(docs: List<Document>)

    @Query(
        "UPDATE documents SET name = :name, sizeBytes = :sizeBytes, modifiedAt = :modifiedAt, pageCount = :pageCount " +
            "WHERE id = :id"
    )
    protected abstract suspend fun updateFileInfo(id: Long, name: String, sizeBytes: Long, modifiedAt: Long, pageCount: Int?)

    @Query("SELECT * FROM documents WHERE path = :path LIMIT 1")
    abstract suspend fun byPath(path: String): Document?

    @Query("UPDATE documents SET lastPage = :page WHERE id = :id")
    abstract suspend fun setLastPage(id: Long, page: Int)

    @Query("DELETE FROM documents WHERE id IN (:ids)")
    protected abstract suspend fun deleteByIds(ids: List<Long>)

    /** Aplica un plan de sincronización en una sola transacción. Borra en bloques para no pasar el límite de variables de SQLite. */
    @Transaction
    open suspend fun applySync(plan: SyncPlan) {
        plan.deleteIds.chunked(500).forEach { deleteByIds(it) }
        // Solo los datos del archivo: no pisa lastPage, lastOpenedAt ni favorite escritos mientras se escaneaba.
        plan.updates.forEach { updateFileInfo(it.id, it.name, it.sizeBytes, it.modifiedAt, it.pageCount) }
        if (plan.inserts.isNotEmpty()) insertAll(plan.inserts)
    }

    @Query("SELECT * FROM documents WHERE favorite = 1 ORDER BY name COLLATE NOCASE ASC")
    abstract fun favorites(): Flow<List<Document>>

    @Query("UPDATE documents SET favorite = :value WHERE id IN (:ids)")
    abstract suspend fun setFavorite(ids: List<Long>, value: Boolean)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insert(doc: Document): Long

    @Query("DELETE FROM documents WHERE path = :path AND id != :keepId")
    protected abstract suspend fun deleteOtherAtPath(path: String, keepId: Long)

    @Query("UPDATE documents SET path = :path, name = :name WHERE id = :id")
    protected abstract suspend fun updatePath(id: Long, path: String, name: String)

    /** Cambia la ruta conservando la fila (página, favorito, colecciones). Una fila vieja en la ruta destino se descarta. */
    @Transaction
    open suspend fun movePath(id: Long, path: String, name: String) {
        deleteOtherAtPath(path, id)
        updatePath(id, path, name)
    }

    /** Borra la fila solo si sigue en esa ruta (si el documento se movió mientras tanto, no se toca). */
    @Query("DELETE FROM documents WHERE id = :id AND path = :path")
    abstract suspend fun deleteByIdAndPath(id: Long, path: String)

    @Transaction
    open suspend fun deleteAll(ids: List<Long>) {
        ids.chunked(500).forEach { deleteByIds(it) }
    }

    @Query("SELECT * FROM documents WHERE lastOpenedAt IS NOT NULL ORDER BY lastOpenedAt DESC LIMIT 100")
    abstract fun recents(): Flow<List<Document>>

    @Query("SELECT * FROM documents WHERE addedAt >= :addedSince OR firstSeenAt > :seenSince ORDER BY addedAt DESC")
    abstract fun newOnes(addedSince: Long, seenSince: Long): Flow<List<Document>>

    @Query("SELECT * FROM documents ORDER BY name COLLATE NOCASE ASC")
    abstract fun allByName(): Flow<List<Document>>

    @Query("SELECT * FROM documents ORDER BY modifiedAt DESC, name COLLATE NOCASE ASC")
    abstract fun allByDate(): Flow<List<Document>>

    @Query("SELECT * FROM documents ORDER BY sizeBytes DESC, name COLLATE NOCASE ASC")
    abstract fun allBySize(): Flow<List<Document>>

    @Query(
        "SELECT documents.* FROM documents JOIN documents_fts ON documents.id = documents_fts.rowid " +
            "WHERE documents_fts MATCH :match ORDER BY documents.name COLLATE NOCASE ASC"
    )
    abstract fun search(match: String): Flow<List<Document>>

    @Query("UPDATE documents SET lastOpenedAt = :at WHERE id = :id")
    abstract suspend fun markOpened(id: Long, at: Long)

    @Query("UPDATE documents SET pageCount = :count WHERE id = :id")
    abstract suspend fun setPageCount(id: Long, count: Int)

    /** Después de reemplazar el archivo por una versión editada: datos nuevos, misma fila; la página recordada no pasa del final. */
    @Query(
        "UPDATE documents SET sizeBytes = :sizeBytes, modifiedAt = :modifiedAt, pageCount = :pageCount, " +
            "lastPage = MIN(lastPage, :pageCount - 1) WHERE id = :id"
    )
    abstract suspend fun updateAfterEdit(id: Long, sizeBytes: Long, modifiedAt: Long, pageCount: Int)

    @Query("DELETE FROM documents WHERE path = :path")
    protected abstract suspend fun deleteAtPath(path: String)

    /** Inserta un archivo recién creado. Una fila vieja en esa ruta (de un archivo que ya no existe) se descarta. */
    @Transaction
    open suspend fun insertFresh(doc: Document): Long {
        deleteAtPath(doc.path)
        return insert(doc)
    }
}
