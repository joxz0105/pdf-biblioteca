package app.pdfbiblioteca

import android.app.Application
import app.pdfbiblioteca.library.LibraryDatabase
import app.pdfbiblioteca.library.LibraryPrefs
import app.pdfbiblioteca.library.LibraryRepository
import app.pdfbiblioteca.library.MediaStoreScanner
import app.pdfbiblioteca.library.ThumbnailStore
import app.pdfbiblioteca.viewer.PdfText
import app.pdfbiblioteca.viewer.ViewerPrefs
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class PdfBibliotecaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        // Restos de un proceso que murió con un PDF abierto.
        appScope.launch { runCatching { PdfText.tempDir(applicationContext).listFiles()?.forEach { it.deleteRecursively() } } }
    }

    val library: LibraryRepository by lazy {
        LibraryRepository(this, LibraryDatabase.create(this), LibraryPrefs(this), MediaStoreScanner(this))
    }

    val thumbnails: ThumbnailStore by lazy { ThumbnailStore(this) }

    /** Para escrituras que deben terminar aunque la pantalla se cierre (p. ej. guardar la página). */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val viewerPrefs: ViewerPrefs by lazy { ViewerPrefs(this) }
}
