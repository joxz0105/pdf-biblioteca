package app.pdfbiblioteca.library

import android.app.Application
import android.graphics.Bitmap
import android.util.Log
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.pdfbiblioteca.PdfBibliotecaApp
import app.pdfbiblioteca.files.BatchResult
import app.pdfbiblioteca.files.FileError
import android.content.IntentSender
import app.pdfbiblioteca.files.TrashRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.update
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibraryTab(val label: String) { Recent("Recientes"), New("Nuevos"), All("Todos") }

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class LibraryViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = (app as PdfBibliotecaApp).library
    private val thumbnails = (app as PdfBibliotecaApp).thumbnails
    private val fileActions = (app as PdfBibliotecaApp).fileActions

    private val _hasPermission = MutableStateFlow(Environment.isExternalStorageManager())
    val hasPermission: StateFlow<Boolean> = _hasPermission.asStateFlow()

    private val _tab = MutableStateFlow(LibraryTab.Recent)
    val tab: StateFlow<LibraryTab> = _tab.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _sort = MutableStateFlow(SortOrder.Name)
    val sort: StateFlow<SortOrder> = _sort.asStateFlow()

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    /** null = cargando. */
    val documents: StateFlow<List<Document>?> =
        combine(_hasPermission, _tab, _query, _sort) { perm, tab, q, sort -> Quad(perm, tab, q, sort) }
            .flatMapLatest { (perm, tab, q, sort) ->
                when {
                    !perm -> flowOf(emptyList())
                    q.isNotBlank() -> repo.search(q)
                    tab == LibraryTab.Recent -> repo.recents()
                    tab == LibraryTab.New -> repo.newOnes()
                    else -> repo.all(sort)
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _selection = MutableStateFlow<Set<Long>>(emptySet())
    val selection: StateFlow<Set<Long>> = _selection.asStateFlow()

    // Canal con búfer: un mensaje emitido mientras la pantalla no colecta se entrega después.
    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    // Contador: dos lotes solapados no apagan la barra de progreso antes de tiempo.
    private val _busyCount = MutableStateFlow(0)
    val busy: Flow<Boolean> = _busyCount.map { it > 0 }

    // Estado del borrado: vive aquí para sobrevivir a la rotación mientras el sistema muestra su diálogo.
    private val _pendingTrash = MutableStateFlow<List<Document>?>(null)
    private val _trashSender = MutableStateFlow<IntentSender?>(null)
    /** Diálogo del sistema (papelera) por lanzar; la UI lo lanza y llama a [trashSenderLaunched]. */
    val trashSender: StateFlow<IntentSender?> = _trashSender.asStateFlow()
    private val _foreverDocs = MutableStateFlow<List<Document>?>(null)
    /** Documentos a la espera de confirmar el borrado definitivo. */
    val foreverDocs: StateFlow<List<Document>?> = _foreverDocs.asStateFlow()

    val collections: StateFlow<List<CollectionWithCount>> =
        repo.collections().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            _hasPermission.collectLatest { granted ->
                if (granted) {
                    sync()
                    repo.changes().debounce(2_000).collect { sync() }
                }
            }
        }
    }

    /** Llamar en cada ON_RESUME: detecta si el permiso cambió y resincroniza lo ocurrido mientras la app no estaba visible. */
    fun onResume() {
        val granted = Environment.isExternalStorageManager()
        if (granted && _hasPermission.value) viewModelScope.launch { sync() }
        _hasPermission.value = granted
    }

    fun selectTab(tab: LibraryTab) {
        _tab.value = tab
        if (tab == LibraryTab.New) repo.markNewTabSeen()
    }

    fun setQuery(text: String) { _query.value = text }

    fun setSort(order: SortOrder) { _sort.value = order }

    fun toggleSelect(doc: Document) {
        _selection.update { if (doc.id in it) it - doc.id else it + doc.id }
    }

    fun clearSelection() { _selection.value = emptySet() }

    /** Quita de la selección los ids que ya no están en la lista visible. */
    fun retainSelection(visible: List<Document>) {
        val ids = visible.mapTo(HashSet()) { it.id }
        _selection.update { sel -> if (ids.containsAll(sel)) sel else sel.filterTo(HashSet()) { it in ids } }
    }

    fun selectedDocuments(): List<Document> {
        val sel = _selection.value
        return documents.value.orEmpty().filter { it.id in sel }
    }

    /** Devuelve el error (el diálogo lo muestra) o null si salió bien; en ese caso limpia la selección. */
    suspend fun rename(doc: Document, name: String): FileError? {
        val error = fileActions.rename(doc, name)
        if (error == null) clearSelection()
        return error
    }

    fun move(dir: String) {
        val docs = selectedDocuments()
        if (docs.isEmpty()) return
        runBatch {
            val r = fileActions.move(docs, dir)
            r.summary("movidos") ?: if (r.done == 1) "1 movido" else "${r.done} movidos"
        }
    }

    fun copy(dir: String) {
        val docs = selectedDocuments()
        if (docs.isEmpty()) return
        runBatch {
            val r = fileActions.copy(docs, dir)
            r.summary("copiados") ?: if (r.done == 1) "1 copiado" else "${r.done} copiados"
        }
    }

    /** Copia cada documento en su propia carpeta. */
    fun duplicate() {
        val docs = selectedDocuments()
        if (docs.isEmpty()) return
        runBatch {
            var done = 0
            val failures = ArrayList<Pair<Document, FileError>>()
            for ((dir, group) in docs.groupBy { File(it.path).parent }) {
                if (dir == null) {
                    group.forEach { failures += it to FileError.FolderNotFound }
                    continue
                }
                val r = fileActions.copy(group, dir)
                done += r.done
                failures += r.failures
            }
            BatchResult(done, failures).summary("duplicados") ?: if (done == 1) "Duplicado" else "$done duplicados"
        }
    }

    private fun runBatch(block: suspend () -> String) {
        clearSelection()
        viewModelScope.launch {
            _busyCount.update { it + 1 }
            try {
                _messages.send(block())
            } finally {
                _busyCount.update { it - 1 }
            }
        }
    }

    fun setFavoriteSelected(value: Boolean) {
        val ids = _selection.value.toList()
        if (ids.isEmpty()) return
        clearSelection()
        viewModelScope.launch { repo.setFavorite(ids, value) }
    }

    fun addSelectedToCollection(collectionId: Long) {
        val ids = _selection.value.toList()
        val name = collections.value.firstOrNull { it.id == collectionId }?.name ?: return
        if (ids.isEmpty()) return
        clearSelection()
        viewModelScope.launch {
            repo.addToCollection(collectionId, ids)
            _messages.send("Agregado a «$name»")
        }
    }

    fun createCollectionAndAdd(name: String) {
        val ids = _selection.value.toList()
        val clean = name.trim()
        if (ids.isEmpty() || clean.isEmpty()) return
        clearSelection()
        viewModelScope.launch {
            val id = repo.createCollection(clean)
            repo.addToCollection(id, ids)
            _messages.send("Agregado a «$clean»")
        }
    }

    /** Borra la selección: papelera del sistema si todos están en MediaStore; si no, pide confirmar el borrado definitivo. */
    fun deleteSelected() {
        val target = selectedDocuments()
        if (target.isEmpty()) return
        clearSelection()
        viewModelScope.launch {
            val context = getApplication<Application>()
            val sender = try {
                withContext(Dispatchers.IO) { TrashRequest.create(context, target.map { it.path }) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Trash request failed", e)
                _messages.send("No se pudo borrar. Intenta de nuevo.")
                return@launch
            }
            if (sender != null) {
                _pendingTrash.value = target
                _trashSender.value = sender
            } else {
                _foreverDocs.value = target
            }
        }
    }

    fun trashSenderLaunched() { _trashSender.value = null }

    /** Resultado del diálogo de la papelera: con OK saca las filas del índice. */
    fun onTrashResult(ok: Boolean) {
        val docs = _pendingTrash.value
        _pendingTrash.value = null
        if (!ok || docs.isNullOrEmpty()) return
        forgetDeleted(docs, if (docs.size == 1) "Movido a la papelera" else "${docs.size} movidos a la papelera")
    }

    fun dismissDeleteForever() { _foreverDocs.value = null }

    fun confirmDeleteForever() {
        val target = _foreverDocs.value ?: return
        _foreverDocs.value = null
        viewModelScope.launch {
            val deleted = withContext(Dispatchers.IO) { TrashRequest.deletePermanently(target.map { it.path }).toSet() }
            val gone = target.filter { it.path in deleted }
            val failed = target.size - gone.size
            val message = when {
                failed > 0 && gone.isEmpty() -> "No se pudo borrar ($failed con error)"
                failed > 0 -> "${if (gone.size == 1) "1 borrado" else "${gone.size} borrados"}, $failed con error"
                gone.size == 1 -> "Borrado"
                else -> "${gone.size} borrados"
            }
            forgetDeleted(gone, message)
        }
    }

    /** Saca las filas del índice (si hay) y muestra [message] aunque no haya ninguna. */
    private fun forgetDeleted(docs: List<Document>, message: String) {
        viewModelScope.launch {
            if (docs.isNotEmpty()) fileActions.forgetDeleted(docs)
            _messages.send(message)
        }
    }

    fun opened(doc: Document) {
        viewModelScope.launch { repo.markOpened(doc.id) }
    }

    suspend fun thumbnail(doc: Document, widthPx: Int): Bitmap? =
        thumbnails.load(doc, widthPx) { count -> repo.setPageCount(doc.id, count) }

    fun cachedThumbnail(doc: Document, widthPx: Int): Bitmap? = thumbnails.cached(doc, widthPx)

    private suspend fun sync() {
        _syncing.value = true
        try {
            repo.sync()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Si falla (p. ej. MediaStore no disponible), se conserva el índice actual y se reintenta en el próximo cambio o al volver.
            Log.w(TAG, "Library sync failed", e)
        } finally {
            _syncing.value = false
        }
    }

    private companion object {
        const val TAG = "LibraryViewModel"
    }

    private data class Quad(val perm: Boolean, val tab: LibraryTab, val q: String, val sort: SortOrder)
}
