package app.pdfbiblioteca.files

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

object ShareIntents {
    fun forPaths(context: Context, paths: List<String>): Intent {
        require(paths.isNotEmpty()) { "paths vacío" }
        val uris = paths.map { FileProvider.getUriForFile(context, "${context.packageName}.files", File(it)) }
        val send = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList<Uri>(uris))
        }
        send.type = "application/pdf"
        send.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, if (uris.size == 1) "Compartir PDF" else "Compartir ${uris.size} PDFs")
    }
}
