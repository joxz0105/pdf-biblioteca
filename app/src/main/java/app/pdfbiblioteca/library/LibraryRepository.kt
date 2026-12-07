package app.pdfbiblioteca.library

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class SortOrder(val label: String) { Name("Nombre"), Date("Fecha"), Size("Tamaño") }

class LibraryRepository(
    private val context: Context,
    db: LibraryDatabase,
    private val prefs: LibraryPrefs,
    private val scanner: MediaStoreScanner,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.documents()
    private val collectionsDao = db.collections()
    internal val documentsDao get() = dao
    private val syncMutex = Mutex()
    private val seenSince: Long = prefs.newTabSeenAt.let { if (it == 0L) Long.MAX_VALUE else it }

    /**
     * Candado del índice: lo toma sync() y las operaciones de archivo (disco + fila). No es reentrante,
     * así que dentro del bloque no se puede llamar a sync().
     */
    internal suspend fun <T> withIndexLock(block: suspend () -> T): T = syncMutex.withLock { block() }

    /** Compara MediaStore con el índice y aplica las diferencias. Seguro de llamar varias veces (se serializa). */
    suspend fun sync() = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val now = clock()
            val existing = dao.all()
            val plan = LibrarySync.plan(existing, scanner.scan(), now, exists = { File(it).exists() })
            if (existing.isEmpty() && prefs.newTabSeenAt == 0L) prefs.newTabSeenAt = now
            if (!plan.isEmpty) dao.applySync(plan)
        }
    }

    /** Emite cada vez que MediaStore informa un cambio en archivos externos. */
    fun changes(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        context.contentResolver.registerContentObserver(
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL), true, observer,
        )
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }

    fun recents(): Flow<List<Document>> = dao.recents()

    fun newOnes(): Flow<List<Document>> = dao.newOnes(addedSince = clock() - SEVEN_DAYS, seenSince = seenSince)

    fun all(sort: SortOrder): Flow<List<Document>> = when (sort) {
        SortOrder.Name -> dao.allByName()
        SortOrder.Date -> dao.allByDate()
        SortOrder.Size -> dao.allBySize()
    }

    fun search(text: String): Flow<List<Document>> =
        FtsQuery.build(text)?.let { dao.search(it) } ?: flowOf(emptyList())

    fun favorites(): Flow<List<Document>> = dao.favorites()

    suspend fun setFavorite(ids: List<Long>, value: Boolean) = dao.setFavorite(ids, value)

    fun collections(): Flow<List<CollectionWithCount>> = collectionsDao.all()

    suspend fun createCollection(name: String): Long = collectionsDao.create(name.trim(), clock())

    suspend fun renameCollection(id: Long, name: String) = collectionsDao.rename(id, name)

    suspend fun deleteCollection(id: Long) = collectionsDao.delete(id)

    suspend fun addToCollection(collectionId: Long, ids: List<Long>) = collectionsDao.add(collectionId, ids)

    suspend fun removeFromCollection(collectionId: Long, ids: List<Long>) = collectionsDao.remove(collectionId, ids)

    fun collectionDocuments(id: Long): Flow<List<Document>> = collectionsDao.documents(id)

    suspend fun markOpened(id: Long) = dao.markOpened(id, clock())

    suspend fun setPageCount(id: Long, count: Int) = dao.setPageCount(id, count)

    /** Documento de la biblioteca para un `file://` (los PDFs abiertos desde la biblioteca); null para otros URIs. */
    suspend fun documentForUri(uri: Uri): Document? =
        if (uri.scheme == "file") uri.path?.let { dao.byPath(it) } else null

    suspend fun saveLastPage(id: Long, page: Int) = dao.setLastPage(id, page)

    /** Se guarda para la próxima sesión; la sesión actual sigue usando `seenSince`. */
    fun markNewTabSeen() {
        prefs.newTabSeenAt = clock()
    }

    private companion object {
        const val SEVEN_DAYS = 7L * 24 * 60 * 60 * 1000
    }
}
