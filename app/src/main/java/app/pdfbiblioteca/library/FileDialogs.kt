package app.pdfbiblioteca.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pdfbiblioteca.files.FileNames
import kotlinx.coroutines.launch

@Composable
fun RenameDialog(doc: Document, rename: suspend (Document, String) -> app.pdfbiblioteca.files.FileError?, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val initial = Formatters.displayName(doc.name)
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    var error by remember { mutableStateOf<String?>(null) }
    val invalid = value.text.isNotBlank() && FileNames.sanitize(value.text) == null
    var working by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = { if (!working) onDismiss() },
        title = { Text("Renombrar") },
        text = {
            LaunchedEffect(Unit) { focus.requestFocus() }
            OutlinedTextField(
                value = value,
                onValueChange = { value = it; error = null },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                singleLine = true,
                isError = error != null || invalid,
                supportingText = (error ?: if (invalid) "El nombre no es válido." else null)?.let { msg -> { Text(msg) } },
            )
        },
        confirmButton = {
            TextButton(
                enabled = !working && FileNames.sanitize(value.text) != null,
                onClick = {
                    if (value.text.trim() == initial) {
                        onDismiss()
                        return@TextButton
                    }
                    working = true
                    scope.launch {
                        val failure = rename(doc, value.text)
                        working = false
                        if (failure == null) onDismiss() else error = failure.message
                    }
                },
            ) { Text("Renombrar") }
        },
        dismissButton = { TextButton(enabled = !working, onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
fun DeleteForeverDialog(count: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("¿Borrar definitivamente?") },
        text = {
            Text(
                (if (count == 1) "1 archivo se borrará" else "$count archivos se borrarán") +
                    " del teléfono. No se puede deshacer.",
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Borrar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
fun AddToCollectionDialog(
    collections: List<CollectionWithCount>,
    onAdd: (Long) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember { mutableStateOf<Long?>(null) }
    var creating by remember { mutableStateOf(collections.isEmpty()) }
    var newName by remember { mutableStateOf("") }
    val nameError = if (creating && newName.isNotBlank()) collectionNameError(newName, collections) else null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Agregar a colección") },
        text = {
            Column {
                LazyColumn(Modifier.heightIn(max = 280.dp)) {
                    items(collections, key = { it.id }) { c ->
                        Row(
                            Modifier.fillMaxWidth().clickable { selected = c.id; creating = false },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = !creating && selected == c.id, onClick = { selected = c.id; creating = false })
                            Text(c.name, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().clickable { creating = true },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Start,
                ) {
                    RadioButton(selected = creating, onClick = { creating = true })
                    Text("Nueva colección…", style = MaterialTheme.typography.bodyLarge)
                }
                if (creating) {
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { focus.requestFocus() }
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp).focusRequester(focus),
                        singleLine = true,
                        placeholder = { Text("Nombre") },
                        isError = nameError != null,
                        supportingText = nameError?.let { msg -> { Text(msg) } },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = if (creating) newName.isNotBlank() && nameError == null else selected != null,
                onClick = {
                    if (creating) onCreate(newName) else selected?.let(onAdd)
                    onDismiss()
                },
            ) { Text("Agregar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** Une varios PDFs en uno nuevo. [initialName] es null mientras se calcula un nombre libre. */
@Composable
fun MergeDialog(
    docs: List<Document>,
    initialName: String?,
    onMerge: (List<Document>, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember(initialName) {
        val text = initialName.orEmpty()
        mutableStateOf(TextFieldValue(text, TextRange(0, text.length)))
    }
    val order = remember { mutableStateListOf<Document>().apply { addAll(docs) } }
    val ready = initialName != null
    val invalid = value.text.isNotBlank() && FileNames.sanitize(value.text) == null
    val focus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Unir PDFs") },
        text = {
            Column {
                LaunchedEffect(ready) { if (ready) focus.requestFocus() }
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    singleLine = true,
                    enabled = ready,
                    label = { Text("Nombre del PDF nuevo") },
                    isError = invalid,
                    supportingText = if (invalid) ({ Text("El nombre no es válido.") }) else null,
                )
                Spacer(Modifier.height(12.dp))
                Text("Orden:", style = MaterialTheme.typography.labelLarge)
                LazyColumn(Modifier.heightIn(max = 280.dp)) {
                    items(order.size, key = { order[it].id }) { i ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                order[i].name,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            IconButton(
                                enabled = i > 0,
                                onClick = { order.add(i - 1, order.removeAt(i)) },
                            ) { Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Subir") }
                            IconButton(
                                enabled = i < order.lastIndex,
                                onClick = { order.add(i + 1, order.removeAt(i)) },
                            ) { Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Bajar") }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Se guarda en la carpeta de «${order.firstOrNull()?.name.orEmpty()}»",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = ready && FileNames.sanitize(value.text) != null,
                onClick = { onMerge(order.toList(), value.text); onDismiss() },
            ) { Text("Unir") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
