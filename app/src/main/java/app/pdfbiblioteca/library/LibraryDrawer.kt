package app.pdfbiblioteca.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun LibraryDrawerSheet(
    source: LibrarySource,
    collections: List<CollectionWithCount>,
    favoritesCount: Int,
    onSelect: (LibrarySource) -> Unit,
    onNewCollection: () -> Unit,
) {
    ModalDrawerSheet {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("PDF Biblioteca", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(16.dp))
            NavigationDrawerItem(
                label = { Text("Biblioteca") },
                icon = { Icon(Icons.Default.Home, contentDescription = null) },
                selected = source is LibrarySource.Main,
                onClick = { onSelect(LibrarySource.Main) },
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            NavigationDrawerItem(
                label = { Text("Favoritos") },
                icon = { Icon(Icons.Default.Favorite, contentDescription = null) },
                badge = { Text(favoritesCount.toString()) },
                selected = source is LibrarySource.Favorites,
                onClick = { onSelect(LibrarySource.Favorites) },
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp, horizontal = 16.dp))
            Text(
                "Colecciones",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp),
            )
            collections.forEach { c ->
                NavigationDrawerItem(
                    label = { Text(c.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
                    badge = { Text(c.count.toString()) },
                    selected = (source as? LibrarySource.Collection)?.id == c.id,
                    onClick = { onSelect(LibrarySource.Collection(c.id, c.name)) },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
            NavigationDrawerItem(
                label = { Text("Nueva colección") },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                selected = false,
                onClick = onNewCollection,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
    }
}

/** Fila con el título de la fuente (Favoritos o el nombre de la colección); en una colección lleva el menú ⋮. */
@Composable
fun SourceTitleRow(title: String, isCollection: Boolean, onRename: () -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(vertical = 12.dp),
        )
        if (isCollection) {
            var open by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { open = true }) { Icon(Icons.Default.MoreVert, contentDescription = "Opciones de la colección") }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    DropdownMenuItem(text = { Text("Renombrar colección…") }, onClick = { open = false; onRename() })
                    DropdownMenuItem(text = { Text("Borrar colección") }, onClick = { open = false; onDelete() })
                }
            }
        }
    }
}

/** Crear (initial vacío) o renombrar ([excludeId] = la colección que se renombra). */
@Composable
fun CollectionNameDialog(
    title: String,
    confirmLabel: String,
    initial: String,
    collections: List<CollectionWithCount>,
    excludeId: Long?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    // El error solo se muestra tras escribir algo; el botón se deshabilita con cualquier error.
    var touched by remember { mutableStateOf(false) }
    val error = collectionNameError(value.text, collections, excludeId)
    val focus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LaunchedEffect(Unit) { focus.requestFocus() }
            OutlinedTextField(
                value = value,
                onValueChange = { value = it; touched = true },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                singleLine = true,
                placeholder = { Text("Nombre") },
                isError = touched && error != null,
                supportingText = if (touched && error != null) ({ Text(error) }) else null,
            )
        },
        confirmButton = {
            TextButton(enabled = error == null, onClick = { onConfirm(value.text); onDismiss() }) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
fun DeleteCollectionDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Borrar colección") },
        text = { Text("Se borra solo la colección; los PDFs quedan en el teléfono.") },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text("Borrar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
