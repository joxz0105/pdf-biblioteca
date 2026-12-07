package app.pdfbiblioteca

import android.app.Application
import app.pdfbiblioteca.files.FileActions
import app.pdfbiblioteca.files.PendingTemps
import app.pdfbiblioteca.library.LibraryDatabase
import app.pdfbiblioteca.library.LibraryPrefs
import app.pdfbiblioteca.library.LibraryRepository
import app.pdfbiblioteca.library.MediaStoreScanner
import app.pdfbiblioteca.library.ThumbnailStore
import app.pdfbiblioteca.pages.PageJobs
import app.pdfbiblioteca.viewer.PdfText
import app.pdfbiblioteca.viewer.ViewerPrefs
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

class PdfBibliotecaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        // Restos de un proceso que murió con un PDF abierto.
        appScope.launch { runCatching { pendingTemps.cleanUp() } }
        appScope.launch { runCatching { PdfText.tempDir(applicationContext).listFiles()?.forEach { it.deleteRecursively() } } }
    }

    val library: LibraryRepository by lazy {
        LibraryRepository(this, LibraryDatabase.create(this), LibraryPrefs(this), MediaStoreScanner(this))
    }

    val thumbnails: ThumbnailStore by lazy { ThumbnailStore(this) }

    /** Para escrituras que deben terminar aunque la pantalla se cierre (p. ej. guardar la página). */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val viewerPrefs: ViewerPrefs by lazy { ViewerPrefs(this) }

    private val _fileEvents = MutableSharedFlow<Set<String>>(extraBufferCapacity = 16)
    /** Rutas (viejas) de archivos que la app renombró, movió o borró. El visor suelta lo que tenga abierto de ellas. */
    val fileEvents: SharedFlow<Set<String>> = _fileEvents.asSharedFlow()
    internal fun notifyFilesChanged(paths: Set<String>) { _fileEvents.tryEmit(paths) }

    val fileActions: FileActions by lazy { FileActions(this, library) }
    val pendingTemps: PendingTemps by lazy { PendingTemps(this) }
    val pageJobs: PageJobs by lazy { PageJobs(this) }
}
