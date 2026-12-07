package app.pdfbiblioteca.pages

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import app.pdfbiblioteca.files.FileNames
import kotlinx.coroutines.launch

private val GRID_PADDING = 8.dp

private sealed interface EditorDialog {
    data object Discard : EditorDialog
    data object Save : EditorDialog
    data class SaveAsNew(val proposed: String) : EditorDialog
    data class Extract(val proposed: String, val count: Int) : EditorDialog
}

/** [p] está en coordenadas de la cuadrícula; los offsets de los ítems no incluyen el contentPadding, así que se resta [pad] (inicio y arriba). */
private fun LazyGridState.itemAt(p: Offset, pad: Float): LazyGridItemInfo? = itemAtContent(Offset(p.x - pad, p.y - pad))

private fun LazyGridState.itemAtContent(p: Offset): LazyGridItemInfo? = layoutInfo.visibleItemsInfo.firstOrNull {
    p.x >= it.offset.x && p.x < it.offset.x + it.size.width && p.y >= it.offset.y && p.y < it.offset.y + it.size.height
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageEditorScreen(path: String, onClose: () -> Unit, onSaved: (String) -> Unit) {
    val app = LocalContext.current.applicationContext as Application
    val vm: PageEditorViewModel = viewModel { PageEditorViewModel(app) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val state by vm.state.collectAsState()
    val busy by vm.busy.collectAsState()
    var dialog by remember { mutableStateOf<EditorDialog?>(null) }

    LaunchedEffect(path) { vm.open(path) }
    val currentOnSaved by rememberUpdatedState(onSaved)
    LaunchedEffect(Unit) { vm.saved.collect { vm.close(); currentOnSaved(it) } }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val exit = { vm.close(); onClose() }
    val ready = state as? EditorState.Ready
    val back = {
        when {
            busy != null -> Unit
            ready != null && ready.selection.isNotEmpty() -> vm.clearSelection()
            ready != null && ready.changed -> dialog = EditorDialog.Discard
            else -> exit()
        }
    }
    BackHandler { back() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            if (ready != null) {
                Column(Modifier.statusBarsPadding()) {
                    TopAppBar(
                        windowInsets = WindowInsets(0, 0, 0, 0),
                        navigationIcon = {
                            IconButton(onClick = { back() }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atrás")
                            }
                        },
                        title = {
                            if (ready.selection.isNotEmpty()) {
                                val n = ready.selection.size
                                Text(if (n == 1) "1 seleccionada" else "$n seleccionadas")
                            } else {
                                Column {
                                    Text("Editar páginas")
                                    Text(
                                        ready.name,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        },
                        actions = {
                            TextButton(enabled = ready.canUndo, onClick = { vm.undo() }) { Text("Deshacer") }
                            TextButton(enabled = ready.changed, onClick = { dialog = EditorDialog.Save }) { Text("Guardar") }
                        },
                    )
                }
            }
        },
        bottomBar = {
            if (ready != null && ready.selection.isNotEmpty()) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        TextButton(onClick = { vm.rotateSelected() }) {
                            Icon(Icons.Default.Refresh, contentDescription = null, Modifier.size(18.dp))
                            Text("Rotar", Modifier.padding(start = 6.dp))
                        }
                        TextButton(onClick = { vm.removeSelected() }) {
                            Icon(Icons.Default.Delete, contentDescription = null, Modifier.size(18.dp))
                            Text("Quitar", Modifier.padding(start = 6.dp))
                        }
                        TextButton(onClick = {
                            scope.launch {
                                dialog = EditorDialog.Extract(vm.freeName("extracto"), ready.selection.size)
                            }
                        }) { Text("Extraer") }
                        TextButton(onClick = { vm.selectAll() }) { Text("Todas") }
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val s = state) {
                EditorState.Idle, EditorState.Loading ->
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                is EditorState.Error -> Column(
                    Modifier.align(Alignment.Center).statusBarsPadding().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(s.message, textAlign = TextAlign.Center)
                    TextButton(onClick = { exit() }) { Text("Volver") }
                }
                is EditorState.Ready -> Column(Modifier.fillMaxSize()) {
                    if (s.selection.isEmpty()) {
                        Text(
                            "Toca para seleccionar. Mantén presionado y arrastra para mover.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                    PageGrid(vm, s)
                }
            }
        }
    }

    when (val d = dialog) {
        null -> Unit
        EditorDialog.Discard -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("¿Descartar los cambios?") },
            confirmButton = { TextButton(onClick = { dialog = null; exit() }) { Text("Descartar") } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Seguir editando") } },
        )
        EditorDialog.Save -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Guardar cambios") },
            text = {
                Column {
                    ListItem(
                        modifier = Modifier.clickable { dialog = null; vm.replaceOriginal() },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        headlineContent = { Text("Reemplazar original") },
                        supportingContent = { Text("El archivo se cambia por esta versión.") },
                    )
                    ListItem(
                        modifier = Modifier.clickable {
                            scope.launch { dialog = EditorDialog.SaveAsNew(vm.freeName("editado")) }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        headlineContent = { Text("Guardar como nuevo") },
                        supportingContent = { Text("El original queda como está.") },
                    )
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancelar") } },
        )
        is EditorDialog.SaveAsNew -> NameDialog(
            title = "Guardar como nuevo",
            initial = d.proposed,
            confirmLabel = "Guardar",
            onConfirm = { dialog = null; vm.saveAsNew(it) },
            onDismiss = { dialog = null },
        )
        is EditorDialog.Extract -> NameDialog(
            title = if (d.count == 1) "Extraer 1 página" else "Extraer ${d.count} páginas",
            initial = d.proposed,
            confirmLabel = "Extraer",
            onConfirm = { dialog = null; vm.extractSelected(it) },
            onDismiss = { dialog = null },
        )
    }

    if (busy != null) {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        ) {
            Card {
                Row(
                    Modifier.padding(24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    CircularProgressIndicator()
                    Text(busy.orEmpty())
                }
            }
        }
    }
}

@Composable
private fun NameDialog(title: String, initial: String, confirmLabel: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    val invalid = value.text.isNotBlank() && FileNames.sanitize(value.text) == null
    val focus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LaunchedEffect(Unit) { focus.requestFocus() }
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                singleLine = true,
                isError = invalid,
                supportingText = if (invalid) ({ Text("El nombre no es válido.") }) else null,
            )
        },
        confirmButton = {
            TextButton(enabled = FileNames.sanitize(value.text) != null, onClick = { onConfirm(value.text) }) {
                Text(confirmLabel)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

private const val EDGE_MAX_SPEED = 20f

@Composable
private fun PageGrid(vm: PageEditorViewModel, s: EditorState.Ready) {
    val gridState = rememberLazyGridState()
    val onToggle by rememberUpdatedState<(Int) -> Unit> { vm.toggle(it) }
    val onBeginDrag by rememberUpdatedState { vm.beginDrag() }
    val onDragMove by rememberUpdatedState<(Int, Int) -> Unit> { from, to -> vm.dragMove(from, to) }
    var draggingKey by remember { mutableStateOf<Int?>(null) }
    var dragDelta by remember { mutableStateOf(Offset.Zero) }
    val edgePx = with(LocalDensity.current) { 48.dp.toPx() }
    val padPx = with(LocalDensity.current) { GRID_PADDING.toPx() }
    val navBottom = if (s.selection.isEmpty()) WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() else 0.dp

    /** Busca el ítem bajo el dedo y, si es otro, mueve la página arrastrada ahí. Devuelve true si movió. Lo usan `onDrag` y el bucle de borde. */
    val dragStep: () -> Boolean = step@{
        val key = draggingKey ?: return@step false
        val current = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return@step false
        // Tras un movimiento el layoutInfo queda viejo hasta la siguiente medición: solo se actúa si coincide con el modelo.
        val modelIndex = (vm.state.value as? EditorState.Ready)?.pages?.indexOfFirst { it.source == key }
        if (modelIndex == null || current.index != modelIndex) return@step false
        val center = Offset(current.offset.x.toFloat(), current.offset.y.toFloat()) +
            Offset(current.size.width / 2f, current.size.height / 2f) + dragDelta
        val target = gridState.itemAtContent(center)
        if (target == null || target.key == key) return@step false
        // El LazyGrid ancla el scroll a la clave del primer ítem visible: se fija la posición para que no salte.
        val first = gridState.firstVisibleItemIndex
        if (current.index == first || target.index == first) {
            gridState.requestScrollToItem(first, gridState.firstVisibleItemScrollOffset)
        }
        onDragMove(current.index, target.index)
        // El ítem pasa al casillero del destino: se corrige el desplazamiento para que siga bajo el dedo.
        dragDelta += Offset(
            (current.offset.x - target.offset.x).toFloat(),
            (current.offset.y - target.offset.y).toFloat(),
        )
        true
    }

    // Desplazamiento automático en el borde: corre cada cuadro mientras dura el arrastre, aunque el dedo esté quieto.
    LaunchedEffect(draggingKey) {
        if (draggingKey == null) return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            val key = draggingKey ?: break
            if (dragStep()) continue // En un cuadro que movió una página no se desplaza.
            val info = gridState.layoutInfo
            val current = info.visibleItemsInfo.firstOrNull { it.key == key } ?: continue
            val centerY = current.offset.y + current.size.height / 2f + dragDelta.y
            val top = info.viewportStartOffset + edgePx
            val bottom = info.viewportEndOffset - edgePx
            val scroll = when {
                centerY < top -> -EDGE_MAX_SPEED * ((top - centerY) / edgePx).coerceIn(0.1f, 1f)
                centerY > bottom -> EDGE_MAX_SPEED * ((centerY - bottom) / edgePx).coerceIn(0.1f, 1f)
                else -> 0f
            }
            if (scroll != 0f) {
                val consumed = gridState.dispatchRawDelta(scroll)
                // layoutInfo se actualiza tras medir: el siguiente cuadro vuelve a buscar el destino con el diseño nuevo.
                dragDelta += Offset(0f, consumed)
            }
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(104.dp),
        state = gridState,
        contentPadding = PaddingValues(start = GRID_PADDING, top = GRID_PADDING, end = GRID_PADDING, bottom = GRID_PADDING + navBottom),
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { gridState.itemAt(it, padPx)?.let { item -> onToggle(item.key as Int) } })
            }
            .pointerInput(Unit) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { p ->
                        gridState.itemAt(p, padPx)?.let {
                            draggingKey = it.key as Int
                            dragDelta = Offset.Zero
                            onBeginDrag()
                        }
                    },
                    onDrag = { change, amount ->
                        if (draggingKey != null) {
                            change.consume()
                            dragDelta += amount
                            dragStep()
                        }
                    },
                    onDragEnd = { draggingKey = null; dragDelta = Offset.Zero },
                    onDragCancel = { draggingKey = null; dragDelta = Offset.Zero },
                )
            },
    ) {
        itemsIndexed(s.pages, key = { _, p -> p.source }) { index, page ->
            val dragging = draggingKey == page.source
            val cellModifier = if (dragging) {
                Modifier.zIndex(1f).graphicsLayer {
                    translationX = dragDelta.x
                    translationY = dragDelta.y
                    scaleX = 1.05f
                    scaleY = 1.05f
                }
            } else {
                Modifier.animateItem()
            }
            val position = index + 1
            PageCell(vm, page, position, page.source in s.selection, cellModifier)
        }
    }
}

@Composable
private fun PageCell(vm: PageEditorViewModel, page: EditedPage, position: Int, selected: Boolean, modifier: Modifier) {
    val shape = RoundedCornerShape(8.dp)
    Column(modifier.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.75f)
                .background(MaterialTheme.colorScheme.surfaceVariant, shape)
                .border(
                    if (selected) 3.dp else 1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    shape,
                )
                .clip(shape),
        ) {
            BoxWithConstraints(Modifier.fillMaxSize().padding(4.dp), contentAlignment = Alignment.Center) {
                val density = LocalDensity.current
                val px = constraints.maxWidth
                val size = vm.pageSize(page.source)
                val fit = ThumbFit.unrotatedSize(
                    size.width.toFloat(), size.height.toFloat(), page.rotation,
                    with(density) { maxWidth.toPx() }, with(density) { maxHeight.toPx() },
                )
                val bitmap by produceState(vm.cachedThumb(page.source, px), page.source, px) {
                    value = value ?: vm.thumbnail(page.source, px)
                }
                val dw = with(density) { fit.width.toDp() }
                val dh = with(density) { fit.height.toDp() }
                val bmp = bitmap
                if (bmp != null) {
                    val image = remember(bmp) { bmp.asImageBitmap() }
                    Image(image, contentDescription = null, Modifier.requiredSize(dw, dh).rotate(page.rotation.toFloat()))
                } else {
                    Box(Modifier.requiredSize(dw, dh).rotate(page.rotation.toFloat()).background(Color.White))
                }
            }
            if (selected) {
                Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = "Seleccionada",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
                )
            }
        }
        Text(position.toString(), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
    }
}
