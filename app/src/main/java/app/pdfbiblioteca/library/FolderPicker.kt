package app.pdfbiblioteca.library

import android.content.Context
import android.os.Environment
import android.os.storage.StorageManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Los mismos caracteres que rechaza FileNames.sanitize. */
private const val INVALID_NAME_CHARS = "/\\:*?\"<>|"

private data class StorageRoot(val dir: File, val label: String)

private fun storageRoots(context: Context): List<StorageRoot> {
    val roots = ArrayList<StorageRoot>()
    roots += StorageRoot(Environment.getExternalStorageDirectory(), "Teléfono")
    val manager = context.getSystemService(StorageManager::class.java)
    val cards = manager?.storageVolumes.orEmpty().filter {
        !it.isPrimary && it.state == Environment.MEDIA_MOUNTED && it.directory != null
    }
    cards.forEachIndexed { i, v ->
        roots += StorageRoot(v.directory!!, if (cards.size == 1) "Tarjeta SD" else "Tarjeta SD ${i + 1}")
    }
    return roots
}

private fun listFolders(dir: File, roots: List<StorageRoot>): List<File> {
    val hidden = roots.flatMap { listOf(File(it.dir, "Android/data"), File(it.dir, "Android/obb")) }
    return dir.listFiles { f -> f.isDirectory && !f.name.startsWith(".") && hidden.none { it.path == f.path } }
        ?.sortedBy { it.name.lowercase() }
        .orEmpty()
}

/** Selector de carpetas a pantalla completa. [onPick] recibe la ruta elegida. */
@Composable
fun FolderPicker(title: String, confirmLabel: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val roots by produceState<List<StorageRoot>?>(null) { value = withContext(Dispatchers.IO) { storageRoots(context) } }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            val rs = roots
            if (rs != null) PickerContent(rs, title, confirmLabel, onPick, onDismiss)
        }
    }
}

@Composable
private fun PickerContent(
    roots: List<StorageRoot>,
    title: String,
    confirmLabel: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    // null = pantalla de raíces (solo si hay más de una).
    var current by remember { mutableStateOf<File?>(if (roots.size == 1) roots[0].dir else null) }
    var refresh by remember { mutableIntStateOf(0) }
    var newFolder by remember { mutableStateOf(false) }

    fun shown(dir: File): String {
        val root = roots.filter { dir.path == it.dir.path || dir.path.startsWith(it.dir.path + "/") }
            .maxByOrNull { it.dir.path.length } ?: return dir.path
        return root.label + dir.path.removePrefix(root.dir.path)
    }

    fun goUp() {
        val dir = current
        when {
            dir == null -> onDismiss()
            roots.any { it.dir.path == dir.path } -> if (roots.size > 1) current = null else onDismiss()
            else -> current = dir.parentFile?.takeIf { p -> roots.any { p.path.startsWith(it.dir.path) } }
        }
    }

    // null mientras se lista: una lista vacía aún no significa "sin carpetas".
    val folders by produceState<List<File>?>(null, current, refresh) {
        val dir = current
        value = if (dir == null) emptyList() else withContext(Dispatchers.IO) { listFolders(dir, roots) }
    }

    BackHandler { goUp() }

    Scaffold(
        topBar = {
            Row(Modifier.statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = ::goUp) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atrás") }
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    Text(
                        current?.let(::shown) ?: "Almacenamiento",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(enabled = current != null, onClick = { newFolder = true }) { Text("Nueva carpeta") }
                    Button(enabled = current != null, onClick = { current?.let { onPick(it.path) } }) { Text(confirmLabel) }
                }
            }
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
            if (current == null) {
                items(roots, key = { it.dir.path }) { r ->
                    FolderRow(r.label, Icons.Default.Home) { current = r.dir }
                }
            } else {
                items(folders.orEmpty(), key = { it.path }) { f -> FolderRow(f.name, Icons.AutoMirrored.Filled.List) { current = f } }
            }
        }
    }

    if (newFolder) {
        NewFolderDialog(
            exists = { name -> folders?.any { it.name.equals(name, ignoreCase = true) } == true },
            onCreate = { name ->
                val parent = current
                if (parent == null) {
                    newFolder = false
                    true
                } else {
                    val dir = File(parent, name)
                    val ok = withContext(Dispatchers.IO) { dir.mkdir() }
                    refresh++
                    if (ok) {
                        current = dir
                        newFolder = false
                    }
                    ok
                }
            },
            onDismiss = { newFolder = false },
        )
    }
}

@Composable
private fun FolderRow(name: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(16.dp))
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
        }
        HorizontalDivider()
    }
}

@Composable
private fun NewFolderDialog(exists: (String) -> Boolean, onCreate: suspend (String) -> Boolean, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    val clean = name.trim()
    val error = when {
        clean.isEmpty() -> null
        clean.startsWith(".") || clean.any { it in INVALID_NAME_CHARS } -> "El nombre no es válido."
        exists(clean) -> "Ya existe una carpeta con ese nombre."
        failed -> "No se pudo crear la carpeta."
        else -> null
    }
    AlertDialog(
        onDismissRequest = { if (!working) onDismiss() },
        title = { Text("Nueva carpeta") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; failed = false },
                singleLine = true,
                isError = error != null,
                supportingText = error?.let { msg -> { Text(msg) } },
                placeholder = { Text("Nombre") },
            )
        },
        confirmButton = {
            TextButton(
                enabled = !working && clean.isNotEmpty() && error == null,
                onClick = {
                    working = true
                    scope.launch {
                        val ok = onCreate(clean)
                        working = false
                        if (!ok) failed = true
                    }
                },
            ) { Text("Crear") }
        },
        dismissButton = { TextButton(enabled = !working, onClick = onDismiss) { Text("Cancelar") } },
    )
}
