package app.pdfbiblioteca.viewer

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ViewerState {
    data object Idle : ViewerState
    data object Loading : ViewerState
    data class Ready(val session: PdfSession) : ViewerState
    data class Error(val error: OpenError) : ViewerState
}

private data class PageKey(val index: Int, val widthPx: Int)

class ViewerViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow<ViewerState>(ViewerState.Idle)
    val state: StateFlow<ViewerState> = _state.asStateFlow()

    private val cache = SizedLruCache<PageKey, Bitmap>(Runtime.getRuntime().maxMemory() / 4) {
        it.allocationByteCount.toLong()
    }

    private var currentUri: Uri? = null
    private var openJob: Job? = null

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
    }

    fun open(uri: Uri) {
        if (uri == currentUri && state.value !is ViewerState.Error) return
        closeCurrent()
        currentUri = uri
        _state.value = ViewerState.Loading
        openJob = viewModelScope.launch {
            val result = withContext(NonCancellable) {
                val r = PdfSession.open(getApplication(), uri)
                if (!this@launch.isActive || currentUri != uri) {
                    (r as? OpenResult.Success)?.session?.close()
                    null
                } else {
                    r
                }
            } ?: return@launch
            _state.value = when (result) {
                is OpenResult.Success -> ViewerState.Ready(result.session)
                is OpenResult.Failure -> ViewerState.Error(result.error)
            }
        }
    }

    fun close() {
        closeCurrent()
        _state.value = ViewerState.Idle
    }

    fun cachedBitmap(index: Int, widthPx: Int): Bitmap? = cache.get(PageKey(index, widthPx))

    suspend fun pageBitmap(index: Int, widthPx: Int): Bitmap? {
        val key = PageKey(index, widthPx)
        cache.get(key)?.let { return it }
        val session = (state.value as? ViewerState.Ready)?.session ?: return null
        return try {
            val bmp = session.render(index, widthPx)
            if ((state.value as? ViewerState.Ready)?.session === session) {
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

    private fun closeCurrent() {
        openJob?.cancel()
        openJob = null
        currentUri = null
        (state.value as? ViewerState.Ready)?.session?.close()
        cache.clear()
    }

    override fun onCleared() {
        closeCurrent()
        getApplication<Application>().unregisterComponentCallbacks(memoryCallbacks)
    }
}
