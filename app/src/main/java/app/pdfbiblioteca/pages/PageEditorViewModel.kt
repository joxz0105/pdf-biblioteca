package app.pdfbiblioteca.pages

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.pdfbiblioteca.PdfBibliotecaApp
import app.pdfbiblioteca.files.FileStamp
import app.pdfbiblioteca.library.Formatters
import app.pdfbiblioteca.viewer.OpenError
import app.pdfbiblioteca.viewer.OpenResult
import app.pdfbiblioteca.viewer.PageSize
import app.pdfbiblioteca.viewer.PdfSession
import app.pdfbiblioteca.viewer.PdfText
import app.pdfbiblioteca.viewer.SizedLruCache
import app.pdfbiblioteca.viewer.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface EditorState {
    data object Idle : EditorState
    data object Loading : EditorState
    data class Error(val message: String) : EditorState
    data class Ready(
        val name: String,
        val originalCount: Int,
        val pages: List<EditedPage>,
        val selection: Set<Int>,
        val canUndo: Boolean,
        val changed: Boolean,
    ) : EditorState
}

/** Una sola instancia por Activity: `open` y `close` marcan el inicio y el fin de cada edición. */
class PageEditorViewModel(app: Application) : AndroidViewModel(app) {

    private val pdfApp = app as PdfBibliotecaApp
    private val pageJobs = pdfApp.pageJobs

    private val _state = MutableStateFlow<EditorState>(EditorState.Idle)
    val state: StateFlow<EditorState> = _state.asStateFlow()

    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    private val _saved = Channel<String>(Channel.BUFFERED)
    val saved: Flow<String> = _saved.receiveAsFlow()

    private var path: String? = null
    private var stamp: FileStamp? = null
    private var session: PdfSession? = null
    private var openJob: Job? = null
    private var sessionId = 0
    private val undoStack = ArrayDeque<List<EditedPage>>()

    private val cache = SizedLruCache<Pair<Int, Int>, Bitmap>(Runtime.getRuntime().maxMemory() / 8) {
        it.allocationByteCount.toLong()
    }

    fun open(path: String) {
        if (this.path == path && _state.value !is EditorState.Error) return
        close()
        this.path = path
        _state.value = EditorState.Loading
        openJob = viewModelScope.launch {
            val opened = withContext(NonCancellable) {
                val loaded = withContext(Dispatchers.IO) { load(path) }
                if (!this@launch.isActive || this@PageEditorViewModel.path != path) {
                    (loaded.result as? OpenResult.Success)?.session?.close()
                    null
                } else {
                    loaded
                }
            } ?: return@launch
            val result = opened.result
            when {
                opened.refusal != null -> _state.value = EditorState.Error(opened.refusal)
                result is OpenResult.Success -> {
                    stamp = opened.stamp
                    session = result.session
                    val count = result.session.pageCount
                    _state.value = EditorState.Ready(
                        name = Formatters.displayName(File(path).name),
                        originalCount = count,
                        pages = PageEdits.initial(count),
                        selection = emptySet(),
                        canUndo = false,
                        changed = false,
                    )
                }
                result is OpenResult.Failure -> _state.value = EditorState.Error(
                    if (result.error == OpenError.PasswordProtected) PageError.Protected.message else result.error.userMessage,
                )
            }
        }
    }

    private class Loaded(val stamp: FileStamp, val result: OpenResult, val refusal: String?)

    /** Abre el visor y comprueba con PdfBox que el archivo se podrá editar y guardar. Bloqueante (IO). */
    private suspend fun load(path: String): Loaded {
        val file = File(path)
        val stampNow = FileStamp.of(file)
        val probed = runCatching { PdfPages.probe(file, PdfText.tempDir(pdfApp).apply { mkdirs() }) }
        val result = PdfSession.open(pdfApp, Uri.fromFile(file))
        if (result !is OpenResult.Success) return Loaded(stampNow, result, null)
        val failure = probed.exceptionOrNull()
        val refusal = when {
            failure is PageException -> failure.userMessage
            failure != null -> PageError.Unreadable.message
            probed.getOrNull() != result.session.pageCount -> PageError.Unreadable.message
            else -> null
        }
        if (refusal != null) result.session.close()
        return Loaded(stampNow, result, refusal)
    }

    fun close() {
        sessionId++
        _busy.value = null
        openJob?.cancel()
        openJob = null
        session?.close()
        session = null
        path = null
        stamp = null
        cache.clear()
        undoStack.clear()
        _state.value = EditorState.Idle
    }

    // Miniaturas

    fun cachedThumb(source: Int, widthPx: Int): Bitmap? = cache.get(source to widthPx)

    suspend fun thumbnail(source: Int, widthPx: Int): Bitmap? {
        cache.get(source to widthPx)?.let { return it }
        val s = session ?: return null
        return try {
            val bmp = s.render(source, widthPx)
            if (session === s) {
                cache.put(source to widthPx, bmp)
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

    fun pageSize(source: Int): PageSize = session?.knownPageSize(source) ?: PageSize(3, 4)

    // Edición

    private fun ready(): EditorState.Ready? = _state.value as? EditorState.Ready

    private fun pushHistory(pages: List<EditedPage>) {
        undoStack.addLast(pages)
        while (undoStack.size > MAX_HISTORY) undoStack.removeFirst()
    }

    private fun withPages(r: EditorState.Ready, pages: List<EditedPage>, selection: Set<Int> = r.selection) =
        r.copy(
            pages = pages,
            selection = selection,
            canUndo = undoStack.isNotEmpty(),
            changed = !PageEdits.isUnchanged(pages, r.originalCount),
        )

    fun toggle(source: Int) {
        val r = ready() ?: return
        _state.value = r.copy(selection = if (source in r.selection) r.selection - source else r.selection + source)
    }

    fun selectAll() {
        val r = ready() ?: return
        _state.value = r.copy(selection = r.pages.map { it.source }.toSet())
    }

    fun clearSelection() {
        val r = ready() ?: return
        if (r.selection.isNotEmpty()) _state.value = r.copy(selection = emptySet())
    }

    fun rotateSelected() {
        val r = ready() ?: return
        if (r.selection.isEmpty()) return
        pushHistory(r.pages)
        _state.value = withPages(r, PageEdits.rotate(r.pages, r.selection))
    }

    fun removeSelected() {
        val r = ready() ?: return
        if (r.selection.isEmpty()) return
        if (r.pages.all { it.source in r.selection }) {
            _messages.trySend("Un PDF necesita al menos una página.")
            return
        }
        pushHistory(r.pages)
        _state.value = withPages(r, PageEdits.remove(r.pages, r.selection), emptySet())
    }

    fun beginDrag() {
        val r = ready() ?: return
        pushHistory(r.pages)
        _state.value = r.copy(canUndo = true)
    }

    fun dragMove(from: Int, to: Int) {
        val r = ready() ?: return
        val moved = PageEdits.move(r.pages, from, to)
        if (moved === r.pages) return
        _state.value = withPages(r, moved)
    }

    fun undo() {
        val r = ready() ?: return
        val previous = undoStack.removeLastOrNull() ?: return
        val present = previous.map { it.source }.toSet()
        _state.value = withPages(r, previous, r.selection.filter { it in present }.toSet())
    }

    // Guardar

    suspend fun freeName(label: String): String {
        val p = path ?: return label
        return pageJobs.freeName(p, label)
    }

    fun replaceOriginal() {
        val r = ready() ?: return
        val p = path ?: return
        val st = stamp ?: return
        runJob("Guardando…") { current ->
            when (val res = pageJobs.replace(p, st, r.originalCount, r.pages)) {
                is JobResult.Ok -> if (current()) _saved.trySend(p)
                is JobResult.Failed -> if (current()) _messages.trySend(res.message)
            }
        }
    }

    fun saveAsNew(name: String) {
        val r = ready() ?: return
        val p = path ?: return
        runJob("Guardando…") { current ->
            when (val res = pageJobs.saveAsNew(p, r.originalCount, r.pages, name)) {
                is JobResult.Ok -> if (current()) _saved.trySend(res.path)
                is JobResult.Failed -> if (current()) _messages.trySend(res.message)
            }
        }
    }

    fun extractSelected(name: String) {
        val r = ready() ?: return
        val p = path ?: return
        if (r.selection.isEmpty()) return
        runJob("Extrayendo…") { current ->
            when (val res = pageJobs.saveAsNew(p, r.originalCount, PageEdits.only(r.pages, r.selection), name)) {
                is JobResult.Ok -> if (current()) {
                    _messages.trySend("Se creó «${File(res.path).name}»")
                    clearSelection()
                }
                is JobResult.Failed -> if (current()) _messages.trySend(res.message)
            }
        }
    }

    /** [block] recibe `current()`: false si la sesión de edición cambió mientras corría el trabajo (se ignora el resultado). */
    private fun runJob(label: String, block: suspend (current: () -> Boolean) -> Unit) {
        if (_busy.value != null) return
        _busy.value = label
        val id = sessionId
        viewModelScope.launch {
            try {
                block { sessionId == id }
            } finally {
                if (sessionId == id) _busy.value = null
            }
        }
    }

    override fun onCleared() {
        close()
    }

    private companion object {
        const val MAX_HISTORY = 50
    }
}
