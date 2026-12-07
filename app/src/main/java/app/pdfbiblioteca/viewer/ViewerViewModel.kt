package app.pdfbiblioteca.viewer

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.pdfbiblioteca.PdfBibliotecaApp
import app.pdfbiblioteca.library.Formatters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable

sealed interface ViewerState {
    data object Idle : ViewerState
    data object Loading : ViewerState
    data class Ready(val session: PdfSession, val title: String, val initialPage: Int) : ViewerState
    data class Error(val error: OpenError) : ViewerState
}

data class SearchState(
    val query: String = "",
    val hits: List<SearchHit> = emptyList(),
    val running: Boolean = false,
    val selected: Int = -1,
    val failed: Boolean = false,
    /** Sube con cada selección para que Anterior/Siguiente vuelvan a desplazar aunque haya un solo resultado. */
    val jump: Int = 0,
)

enum class CopyResult { Copied, Empty, Failed }

private data class PageKey(val sessionId: Int, val index: Int, val widthPx: Int)

/** Un documento abierto, o estacionado para volver a él al instante. Solo se toca desde el hilo principal. */
private class OpenDoc(
    val uri: Uri,
    val session: PdfSession,
    val title: String,
    val documentId: Long?,
    var page: Int,
) : Closeable {
    override fun close() = session.close()
}

/** Datos del archivo del documento abierto, para el diálogo "Información". */
data class FileDetails(val folder: String, val path: String, val sizeBytes: Long, val modified: Long, val pages: Int)

private data class DocInfo(val title: String, val documentId: Long?, val lastPage: Int)

class ViewerViewModel(app: Application) : AndroidViewModel(app) {

    private val pdfApp = app as PdfBibliotecaApp
    private val library = pdfApp.library
    private val prefs = pdfApp.viewerPrefs

    private val _state = MutableStateFlow<ViewerState>(ViewerState.Idle)
    val state: StateFlow<ViewerState> = _state.asStateFlow()

    private val _nightMode = MutableStateFlow(false)
    val nightMode: StateFlow<Boolean> = _nightMode.asStateFlow()

    private val cache = SizedLruCache<PageKey, Bitmap>(Runtime.getRuntime().maxMemory() / 4) {
        it.allocationByteCount.toLong()
    }

    private val parked = ParkingSlot<Uri, OpenDoc>()
    private var current: OpenDoc? = null
    private var currentUri: Uri? = null
    private var openJob: Job? = null
    private var saveJob: Job? = null

    private var text: PdfText? = null
    private var textUri: Uri? = null
    private val textLock = Mutex()

    private val _search = MutableStateFlow<SearchState?>(null)
    val search: StateFlow<SearchState?> = _search.asStateFlow()
    private var searchJob: Job? = null

    /** Texto del documento actual (se abre la primera vez que se pide). null si no se puede leer. */
    private suspend fun textForCurrent(): PdfText? = textLock.withLock {
        val uri = currentUri ?: return@withLock null
        if (textUri == uri) text?.let { return@withLock it }
        closeText()
        // NonCancellable: si no, withContext descartaría un PdfText ya abierto sin cerrarlo.
        val opened = withContext(NonCancellable) { PdfText.open(getApplication(), uri) } ?: return@withLock null
        if (currentUri != uri || !currentCoroutineContext().isActive) {
            pdfApp.appScope.launch { opened.close() }
            currentCoroutineContext().ensureActive()
            return@withLock null
        }
        text = opened
        textUri = uri
        opened
    }

    private fun closeText() {
        val old = text ?: return
        text = null
        textUri = null
        pdfApp.appScope.launch { old.close() }
    }

    fun openSearch() {
        if (_search.value == null) _search.value = SearchState()
    }

    fun closeSearch() {
        searchJob?.cancel()
        searchJob = null
        _search.value = null
    }

    fun runSearch(query: String) {
        searchJob?.cancel()
        if (query.isBlank()) {
            _search.value = SearchState(query = query)
            return
        }
        _search.value = SearchState(query = query, running = true)
        searchJob = viewModelScope.launch {
            try {
                val t = textForCurrent()
                if (t == null) {
                    _search.update { it?.copy(failed = true, running = false) }
                    return@launch
                }
                t.search(query).collect { hit ->
                    _search.update {
                        it?.copy(
                            hits = it.hits + hit,
                            selected = if (it.selected < 0) 0 else it.selected,
                            jump = if (it.selected < 0) it.jump + 1 else it.jump,
                        )
                    }
                }
                _search.update { it?.copy(running = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _search.update { it?.copy(failed = true, running = false) }
            } catch (e: OutOfMemoryError) {
                _search.update { it?.copy(failed = true, running = false) }
            }
        }
    }

    fun moveHit(delta: Int) {
        _search.update {
            if (it == null || it.hits.isEmpty()) it
            else it.copy(selected = (it.selected + delta).mod(it.hits.size), jump = it.jump + 1)
        }
    }

    suspend fun copyPageText(page: Int): CopyResult {
        val content = try {
            textForCurrent()?.pageText(page)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } catch (e: OutOfMemoryError) {
            null
        } ?: return CopyResult.Failed
        if (content.isBlank()) return CopyResult.Empty
        return withContext(Dispatchers.Main) {
            val clipboard = getApplication<Application>().getSystemService(ClipboardManager::class.java)
            try {
                clipboard.setPrimaryClip(ClipData.newPlainText("Página ${page + 1}", content.trim()))
                CopyResult.Copied
            } catch (e: Exception) {
                CopyResult.Failed
            }
        }
    }

    @Suppress("DEPRECATION")
    private val memoryCallbacks = object : ComponentCallbacks2 {
        override fun onTrimMemory(level: Int) {
            if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) cache.clear()
            else cache.trimTo(cache.size / 2)
        }
        override fun onConfigurationChanged(newConfig: Configuration) = Unit
        override fun onLowMemory() = cache.clear()
    }

    init {
        app.registerComponentCallbacks(memoryCallbacks)
        viewModelScope.launch { _nightMode.value = withContext(Dispatchers.IO) { prefs.nightMode } }
        // Suelta lo que la app renombró, movió o borró: el documento estacionado y el texto abierto.
        viewModelScope.launch {
            pdfApp.fileEvents.collect { paths ->
                parked.evictIf { it.scheme == "file" && it.path in paths }
                textLock.withLock {
                    val tu = textUri
                    if (tu != null && tu.scheme == "file" && tu.path in paths) closeText()
                }
                purgeCache()
            }
        }
    }

    /** Ruta real del documento abierto, o null si no es un archivo (por ejemplo, un content://). */
    fun currentPath(): String? = currentUri?.takeIf { it.scheme == "file" }?.path

    /** Lee tamaño y fecha del archivo en IO. null si el documento no tiene ruta real. */
    suspend fun fileDetails(pages: Int): FileDetails? {
        val path = currentPath() ?: return null
        return withContext(Dispatchers.IO) {
            val f = java.io.File(path)
            if (!f.isFile) return@withContext null
            FileDetails(f.parent ?: "", path, f.length(), f.lastModified(), pages)
        }
    }

    /** [fresh]: el archivo acaba de reescribirse; no se reutiliza ni el documento abierto ni el estacionado. */
    fun open(uri: Uri, fresh: Boolean = false) {
        if (!fresh && uri == currentUri && state.value !is ViewerState.Error) return
        // Primero se saca del slot (si estaba), después se estaciona el actual: así se puede alternar entre dos documentos.
        val reused = if (fresh) null else parked.take(uri)
        if (fresh) {
            parked.evictIf { it == uri }
            val doc = current
            if (doc != null && doc.uri == uri) {
                closeSearch()
                closeText()
                openJob?.cancel()
                openJob = null
                currentUri = null
                current = null
                flushPage(doc)
                doc.close()
            }
        }
        leaveCurrent()
        currentUri = uri
        if (reused != null) {
            current = reused
            purgeCache()
            _state.value = ViewerState.Ready(reused.session, reused.title, reused.page)
            return
        }
        purgeCache()
        _state.value = ViewerState.Loading
        openJob = viewModelScope.launch {
            val opened = withContext(NonCancellable) {
                val pair = coroutineScope {
                    val session = async { PdfSession.open(getApplication(), uri) }
                    val info = async { loadInfo(uri) }
                    session.await() to info.await()
                }
                if (!this@launch.isActive || currentUri != uri) {
                    (pair.first as? OpenResult.Success)?.session?.close()
                    null
                } else {
                    pair
                }
            } ?: return@launch
            val (result, info) = opened
            _state.value = when (result) {
                is OpenResult.Success -> {
                    val page = info.lastPage.coerceIn(0, result.session.pageCount - 1)
                    current = OpenDoc(uri, result.session, info.title, info.documentId, page)
                    ViewerState.Ready(result.session, info.title, page)
                }
                is OpenResult.Failure -> ViewerState.Error(result.error)
            }
        }
    }

    /** Vuelve a la biblioteca. El documento queda estacionado para reabrirlo al instante. */
    fun close() {
        leaveCurrent()
        purgeCache()
        _state.value = ViewerState.Idle
    }

    /** La UI informa la primera página visible (base 0). Se guarda con un pequeño retraso. */
    fun onPageChanged(session: PdfSession, page: Int) {
        val doc = current?.takeIf { it.session === session } ?: return
        if (doc.page == page) return
        doc.page = page
        val id = doc.documentId ?: return
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(SAVE_DELAY_MS)
            try {
                library.saveLastPage(id, page)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo guardar la página", e)
            }
        }
    }

    fun toggleNightMode() {
        val value = !_nightMode.value
        _nightMode.value = value
        pdfApp.appScope.launch { prefs.nightMode = value }
    }

    fun cachedBitmap(session: PdfSession, index: Int, widthPx: Int): Bitmap? =
        cache.get(PageKey(session.id, index, widthPx))

    suspend fun pageBitmap(session: PdfSession, index: Int, widthPx: Int): Bitmap? {
        val key = PageKey(session.id, index, widthPx)
        cache.get(key)?.let { return it }
        if (current?.session !== session) return null
        return try {
            val bmp = session.render(index, widthPx)
            if (current?.session === session) {
                cache.put(key, bmp)
                bmp
            } else {
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private fun leaveCurrent() {
        closeSearch()
        closeText()
        openJob?.cancel()
        openJob = null
        currentUri = null
        val doc = current ?: return
        current = null
        flushPage(doc)
        parked.park(doc.uri, doc)
        // El llamador hace purgeCache() después de fijar `current`, para no borrar los bitmaps del documento reutilizado.
    }

    /** Guarda ya la página del documento que se deja (sobrevive al cierre del ViewModel). */
    private fun flushPage(doc: OpenDoc) {
        saveJob?.cancel()
        saveJob = null
        val id = doc.documentId ?: return
        val page = doc.page
        pdfApp.appScope.launch { runCatching { library.saveLastPage(id, page) } }
    }

    /** Quita del caché los bitmaps de sesiones que ya no están ni abiertas ni estacionadas. */
    private fun purgeCache() {
        val keep = setOfNotNull(current?.session?.id, parked.peek()?.session?.id)
        cache.removeIf { it.sessionId !in keep }
    }

    private suspend fun loadInfo(uri: Uri): DocInfo = withContext(Dispatchers.IO) {
        val doc = try {
            library.documentForUri(uri)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val title = doc?.let { Formatters.displayName(it.name) } ?: displayNameOf(uri)
        DocInfo(title, doc?.id, doc?.lastPage ?: 0)
    }

    private fun displayNameOf(uri: Uri): String {
        val name = runCatching {
            getApplication<Application>().contentResolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: uri.lastPathSegment ?: "PDF"
        return Formatters.displayName(name)
    }

    override fun onCleared() {
        closeSearch()
        closeText()
        current?.let { flushPage(it); it.close() }
        current = null
        parked.clear()
        cache.clear()
        getApplication<Application>().unregisterComponentCallbacks(memoryCallbacks)
    }

    private companion object {
        const val TAG = "ViewerViewModel"
        const val SAVE_DELAY_MS = 600L
    }
}
