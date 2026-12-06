package app.pdfbiblioteca.library

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
abstract class DocumentDao {

    @Query("SELECT * FROM documents")
    abstract suspend fun all(): List<Document>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertAll(docs: List<Document>)

    @Update
    protected abstract suspend fun updateAll(docs: List<Document>)

    @Query("DELETE FROM documents WHERE id IN (:ids)")
    protected abstract suspend fun deleteByIds(ids: List<Long>)

    /** Aplica un plan de sincronización en una sola transacción. Borra en bloques para no pasar el límite de variables de SQLite. */
    @Transaction
    open suspend fun applySync(plan: SyncPlan) {
        plan.deleteIds.chunked(500).forEach { deleteByIds(it) }
        if (plan.updates.isNotEmpty()) updateAll(plan.updates)
        if (plan.inserts.isNotEmpty()) insertAll(plan.inserts)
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
}
