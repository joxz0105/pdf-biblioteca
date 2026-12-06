package app.pdfbiblioteca

import android.app.Application
import app.pdfbiblioteca.library.LibraryDatabase
import app.pdfbiblioteca.library.LibraryPrefs
import app.pdfbiblioteca.library.LibraryRepository
import app.pdfbiblioteca.library.MediaStoreScanner
import app.pdfbiblioteca.library.ThumbnailStore

class PdfBibliotecaApp : Application() {
    val library: LibraryRepository by lazy {
        LibraryRepository(this, LibraryDatabase.create(this), LibraryPrefs(this), MediaStoreScanner(this))
    }

    val thumbnails: ThumbnailStore by lazy { ThumbnailStore(this) }
}
