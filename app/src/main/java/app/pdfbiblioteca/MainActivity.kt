package app.pdfbiblioteca

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.pdfbiblioteca.library.LibraryScreen
import app.pdfbiblioteca.ui.theme.PdfBibliotecaTheme
import app.pdfbiblioteca.viewer.ViewerScreen

class MainActivity : ComponentActivity() {

    private var openUri by mutableStateOf<Uri?>(null)
    private var openedFromOtherApp = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState != null) {
            openUri = savedInstanceState.getParcelable(KEY_URI, Uri::class.java)
            openedFromOtherApp = savedInstanceState.getBoolean(KEY_EXTERNAL)
        } else {
            handleIntent(intent)
        }
        setContent {
            PdfBibliotecaTheme {
                val uri = openUri
                if (uri == null) {
                    LibraryScreen(
                        onOpenDocument = { docUri ->
                            openedFromOtherApp = false
                            openUri = docUri
                        },
                        onOpenPicked = { picked ->
                            runCatching {
                                contentResolver.takePersistableUriPermission(picked, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            openedFromOtherApp = false
                            openUri = picked
                        },
                    )
                } else {
                    ViewerScreen(uri = uri, onBack = {
                        if (openedFromOtherApp) finish() else openUri = null
                    })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            intent.data?.let {
                openedFromOtherApp = true
                openUri = it
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putParcelable(KEY_URI, openUri)
        outState.putBoolean(KEY_EXTERNAL, openedFromOtherApp)
    }

    private companion object {
        const val KEY_URI = "open_uri"
        const val KEY_EXTERNAL = "opened_external"
    }
}
