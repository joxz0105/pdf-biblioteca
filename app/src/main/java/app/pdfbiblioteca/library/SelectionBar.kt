package app.pdfbiblioteca.library

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class SelectionActions(
    val onClose: () -> Unit,
    val onShare: () -> Unit,
    val onToggleFavorite: () -> Unit,
    val onDelete: () -> Unit,
    val onRename: () -> Unit,
    val onEditPages: () -> Unit,
    val onMerge: () -> Unit,
    val onMove: () -> Unit,
    val onCopy: () -> Unit,
    val onDuplicate: () -> Unit,
    val onAddToCollection: () -> Unit,
    /** Solo dentro de una colección. */
    val onRemoveFromCollection: (() -> Unit)? = null,
)

@Composable
fun SelectionBar(count: Int, allFavorite: Boolean, actions: SelectionActions) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = actions.onClose) { Icon(Icons.Default.Close, contentDescription = "Cancelar selección") }
            Text(
                if (count == 1) "1 seleccionado" else "$count seleccionados",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
            IconButton(onClick = actions.onShare) { Icon(Icons.Default.Share, contentDescription = "Compartir") }
            IconButton(onClick = actions.onToggleFavorite) {
                Icon(
                    if (allFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = "Favorito",
                )
            }
            IconButton(onClick = actions.onDelete) { Icon(Icons.Default.Delete, contentDescription = "Borrar") }
            var open by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { open = true }) { Icon(Icons.Default.MoreVert, contentDescription = "Más acciones") }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    if (count >= 2) {
                        DropdownMenuItem(text = { Text("Unir…") }, onClick = { open = false; actions.onMerge() })
                    }
                    if (count == 1) {
                        DropdownMenuItem(text = { Text("Editar páginas") }, onClick = { open = false; actions.onEditPages() })
                        DropdownMenuItem(text = { Text("Renombrar…") }, onClick = { open = false; actions.onRename() })
                    }
                    DropdownMenuItem(text = { Text("Mover a…") }, onClick = { open = false; actions.onMove() })
                    DropdownMenuItem(text = { Text("Copiar a…") }, onClick = { open = false; actions.onCopy() })
                    DropdownMenuItem(text = { Text("Duplicar") }, onClick = { open = false; actions.onDuplicate() })
                    DropdownMenuItem(
                        text = { Text("Agregar a colección…") },
                        onClick = { open = false; actions.onAddToCollection() },
                    )
                    actions.onRemoveFromCollection?.let { remove ->
                        DropdownMenuItem(text = { Text("Quitar de esta colección") }, onClick = { open = false; remove() })
                    }
                }
            }
        }
    }
}
