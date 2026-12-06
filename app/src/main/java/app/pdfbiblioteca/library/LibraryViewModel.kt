package app.pdfbiblioteca.library

import android.app.Application
import android.graphics.Bitmap
import android.util.Log
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.pdfbiblioteca.PdfBibliotecaApp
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
