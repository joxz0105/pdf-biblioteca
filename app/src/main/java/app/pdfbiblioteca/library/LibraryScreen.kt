package app.pdfbiblioteca.library

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.activity.compose.BackHandler
import androidx.activity.result.IntentSenderRequest
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import android.app.Activity
import app.pdfbiblioteca.files.ShareIntents
import app.pdfbiblioteca.files.TrashRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File

@Composable
fun LibraryScreen(onOpenDocument: (Uri) -> Unit, onOpenPicked: (Uri) -> Unit, onEditPages: (String) -> Unit) {
    val vm: LibraryViewModel = viewModel()
    LifecycleResumeEffect(Unit) {
        vm.onResume()
        onPauseOrDispose { }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onOpenPicked(uri)
    }
    val pickFile = { picker.launch(arrayOf("application/pdf")) }
    val hasPermission by vm.hasPermission.collectAsStateWithLifecycle()

    if (!hasPermission) {
        PermissionRequest(onPick = pickFile)
    } else {
        LibraryContent(
            vm = vm,
            onOpen = { doc ->
                vm.opened(doc)
                onOpenDocument(Uri.fromFile(File(doc.path)))
            },
            onPick = pickFile,
            onEditPages = onEditPages,
        )
    }
}

@Composable
private fun PermissionRequest(onPick: () -> Unit) {
    val context = LocalContext.current
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Tu biblioteca de PDFs", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(16.dp))
        Text(
            "Para mostrar todos los PDFs de tu teléfono y luego poder renombrarlos u organizarlos, " +
                "PDF Biblioteca necesita el permiso \"Acceso a todos los archivos\". Tus archivos no salen del teléfono.",
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = {
            val specific = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            )
            runCatching { context.startActivity(specific) }.onFailure {
                runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
            }
        }) { Text("Conceder acceso") }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onPick) { Text("Abrir un PDF suelto") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryContent(vm: LibraryViewModel, onOpen: (Document) -> Unit, onPick: () -> Unit, onEditPages: (String) -> Unit) {
    val tab by vm.tab.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsStateWithLifecycle()
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    val docs by vm.documents.collectAsStateWithLifecycle()
    val now = remember(docs) { System.currentTimeMillis() }
    val selection by vm.selection.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle(false)
    val collections by vm.collections.collectAsStateWithLifecycle()
    val source by vm.source.collectAsStateWithLifecycle()
    val favoritesCount by vm.favoritesCount.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    var showNewCollection by remember { mutableStateOf(false) }
    var showRenameCollection by remember { mutableStateOf(false) }
    var showDeleteCollection by remember { mutableStateOf(false) }
    // El nombre se lee de la lista (se actualiza al renombrar); la fuente solo guarda el id.
    val collectionName = (source as? LibrarySource.Collection)?.let { src ->
        collections.firstOrNull { it.id == src.id }?.name ?: src.name
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var renameTarget by remember { mutableStateOf<Document?>(null) }
    var pickerMode by remember { mutableStateOf<String?>(null) } // "move" | "copy"
    var showCollections by remember { mutableStateOf(false) }
    var mergeDocs by remember { mutableStateOf<List<Document>?>(null) }
    var mergeInitial by remember { mutableStateOf<String?>(null) }
    val foreverDocs by vm.foreverDocs.collectAsStateWithLifecycle()
    val trashSender by vm.trashSender.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(docs) { docs?.let(vm::retainSelection) }
    // El último declarado tiene prioridad: selección, luego menú, luego fuente.
    BackHandler(enabled = source !is LibrarySource.Main) { vm.selectSource(LibrarySource.Main) }
    BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }
    BackHandler(enabled = selection.isNotEmpty()) { vm.clearSelection() }

    val trashLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        vm.onTrashResult(result.resultCode == Activity.RESULT_OK)
    }
    LaunchedEffect(trashSender) {
        trashSender?.let {
            trashLauncher.launch(IntentSenderRequest.Builder(it).build())
            vm.trashSenderLaunched()
        }
    }

    val selectedDocs = remember(docs, selection) { docs.orEmpty().filter { it.id in selection } }
    val allFavorite = remember(selectedDocs) { selectedDocs.isNotEmpty() && selectedDocs.all { it.favorite } }

    fun share() {
        val paths = selectedDocs.map { it.path }
        if (paths.isEmpty()) return
        scope.launch {
            val intent = withContext(Dispatchers.IO) { runCatching { ShareIntents.forPaths(context, paths) }.getOrNull() }
            if (intent != null) runCatching { context.startActivity(intent) }
        }
    }

    val actions = SelectionActions(
        onClose = vm::clearSelection,
        onShare = ::share,
        onToggleFavorite = { vm.setFavoriteSelected(!allFavorite) },
        onDelete = vm::deleteSelected,
        onRename = { selectedDocs.singleOrNull()?.let { renameTarget = it } },
        onEditPages = {
            selectedDocs.singleOrNull()?.let { doc ->
                vm.clearSelection()
                onEditPages(doc.path)
            }
        },
        onMerge = {
            val picked = vm.selectedInOrder()
            if (picked.size >= 2) {
                mergeInitial = null
                mergeDocs = picked
            }
        },
        onMove = { pickerMode = "move" },
        onCopy = { pickerMode = "copy" },
        onDuplicate = vm::duplicate,
        onAddToCollection = { showCollections = true },
        onRemoveFromCollection = if (source is LibrarySource.Collection && query.isBlank()) vm::removeSelectedFromCollection else null,
    )

    mergeDocs?.let { picked ->
        LaunchedEffect(picked) { mergeInitial = vm.mergeName(picked.first()) }
        MergeDialog(
            docs = picked,
            initialName = mergeInitial,
            onMerge = vm::merge,
            onDismiss = { mergeDocs = null },
        )
    }
    renameTarget?.let { doc ->
        RenameDialog(doc = doc, rename = vm::rename, onDismiss = { renameTarget = null })
    }
    foreverDocs?.let { target ->
        DeleteForeverDialog(
            count = target.size,
            onConfirm = vm::confirmDeleteForever,
            onDismiss = vm::dismissDeleteForever,
        )
    }
    pickerMode?.let { mode ->
        val moving = mode == "move"
        FolderPicker(
            title = if (moving) "Mover a" else "Copiar a",
            confirmLabel = if (moving) "Mover aquí" else "Copiar aquí",
            onPick = { dir ->
                pickerMode = null
                if (moving) vm.move(dir) else vm.copy(dir)
            },
            onDismiss = { pickerMode = null },
        )
    }
    if (showCollections) {
        AddToCollectionDialog(
            collections = collections,
            onAdd = vm::addSelectedToCollection,
            onCreate = vm::createCollectionAndAdd,
            onDismiss = { showCollections = false },
        )
    }

    if (showNewCollection) {
        CollectionNameDialog(
            title = "Nueva colección",
            confirmLabel = "Crear",
            initial = "",
            collections = collections,
            excludeId = null,
            onConfirm = vm::createCollection,
            onDismiss = { showNewCollection = false },
        )
    }
    if (showRenameCollection) {
        val current = source as? LibrarySource.Collection
        if (current != null) {
            CollectionNameDialog(
                title = "Renombrar colección",
                confirmLabel = "Renombrar",
                initial = collectionName.orEmpty(),
                collections = collections,
                excludeId = current.id,
                onConfirm = vm::renameCurrentCollection,
                onDismiss = { showRenameCollection = false },
            )
        }
    }
    if (showDeleteCollection) {
        DeleteCollectionDialog(onConfirm = vm::deleteCurrentCollection, onDismiss = { showDeleteCollection = false })
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = selection.isEmpty() || drawerState.isOpen,
        drawerContent = {
            LibraryDrawerSheet(
                source = source,
                collections = collections,
                favoritesCount = favoritesCount,
                onSelect = {
                    vm.selectSource(it)
                    scope.launch { drawerState.close() }
                },
                onNewCollection = {
                    scope.launch { drawerState.close() }
                    showNewCollection = true
                },
            )
        },
    ) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            if (selection.isNotEmpty()) {
                Column {
                    SelectionBar(count = selection.size, allFavorite = allFavorite, actions = actions)
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            } else Column(Modifier.statusBarsPadding()) {
                Row(Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { scope.launch { drawerState.open() } }) {
                        Icon(Icons.Default.Menu, contentDescription = "Menú")
                    }
                    OutlinedTextField(
                        value = query,
                        onValueChange = vm::setQuery,
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("Buscar PDFs") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { vm.setQuery("") }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Borrar búsqueda")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(28.dp),
                    )
                    LibraryMenu(sort = sort, onSort = vm::setSort, onPick = onPick)
                }
                if (query.isBlank() && source !is LibrarySource.Main) {
                    SourceTitleRow(
                        title = if (source is LibrarySource.Favorites) "Favoritos" else collectionName.orEmpty(),
                        isCollection = source is LibrarySource.Collection,
                        onRename = { showRenameCollection = true },
                        onDelete = { showDeleteCollection = true },
                    )
                } else if (query.isBlank()) {
                    PrimaryTabRow(selectedTabIndex = tab.ordinal) {
                        LibraryTab.entries.forEach { t ->
                            Tab(selected = t == tab, onClick = { vm.selectTab(t) }, text = { Text(t.label) })
                        }
                    }
                }
                if (syncing || busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
    ) { padding ->
        val list = docs
        when {
            list == null -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            list.isEmpty() -> EmptyState(
                modifier = Modifier.padding(padding),
                text = when {
                    query.isNotBlank() -> "No hay PDFs que coincidan con \"$query\"."
                    source is LibrarySource.Favorites -> "Aún no tienes favoritos. Mantén presionado un PDF y toca ♥."
                    source is LibrarySource.Collection ->
                        "Esta colección está vacía. Mantén presionado un PDF y elige «Agregar a colección»."
                    tab == LibraryTab.Recent -> "Aún no has abierto ningún PDF."
                    tab == LibraryTab.New -> "No hay PDFs nuevos en los últimos 7 días."
                    syncing -> "Buscando PDFs en el teléfono…"
                    else -> "No se encontraron PDFs en el teléfono."
                },
                action = if (query.isBlank() && source is LibrarySource.Main && tab == LibraryTab.Recent) ("Ver todos" to { vm.selectTab(LibraryTab.All) }) else null,
            )
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
                items(list, key = { it.id }) { doc ->
                    DocumentRow(
                        doc = doc,
                        now = now,
                        vm = vm,
                        selected = doc.id in selection,
                        onClick = { if (selection.isNotEmpty()) vm.toggleSelect(doc) else onOpen(doc) },
                        onLongClick = { vm.toggleSelect(doc) },
                    )
                    HorizontalDivider(Modifier.padding(start = 76.dp))
                }
            }
        }
    }
    }
}

@Composable
private fun LibraryMenu(sort: SortOrder, onSort: (SortOrder) -> Unit, onPick: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    var showDefaultHelp by remember { mutableStateOf(false) }
    if (showDefaultHelp) DefaultAppDialog(onDismiss = { showDefaultHelp = false })
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Default.MoreVert, contentDescription = "Más opciones") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SortOrder.entries.forEach { order ->
                DropdownMenuItem(
                    text = { Text("Ordenar por ${order.label.lowercase()}") },
                    leadingIcon = { if (order == sort) Icon(Icons.Default.Check, contentDescription = null) },
                    onClick = {
                        onSort(order)
                        open = false
                    },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(text = { Text("Abrir un archivo…") }, onClick = {
                open = false
                onPick()
            })
            DropdownMenuItem(text = { Text("Usar como app predeterminada") }, onClick = {
                open = false
                showDefaultHelp = true
            })
        }
    }
}

@Composable
private fun DefaultAppDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Abrir PDFs siempre aquí") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Android no deja que una app se ponga sola como predeterminada. " +
                        "Para que los PDFs se abran siempre con PDF Biblioteca:\n\n" +
                        "1. Abre un PDF desde Archivos, WhatsApp o el navegador.\n" +
                        "2. Elige «PDF Biblioteca».\n" +
                        "3. Toca «Siempre».\n\n" +
                        "Si los PDFs se abren directamente con otra app, ve a Ajustes › Apps › esa app › " +
                        "Abrir de forma predeterminada › Borrar preferencias predeterminadas, y repite los pasos.",
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Entendido") } },
        dismissButton = {
            TextButton(onClick = {
                runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)) }
                onDismiss()
            }) { Text("Abrir Ajustes de apps") }
        },
    )
}

@Composable
private fun EmptyState(modifier: Modifier, text: String, action: Pair<String, () -> Unit>?) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        if (action != null) {
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = action.second) { Text(action.first) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocumentRow(
    doc: Document,
    now: Long,
    vm: LibraryViewModel,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val rowBackground = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
    Row(
        Modifier
            .fillMaxWidth()
            .background(rowBackground)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Check, contentDescription = "Seleccionado", tint = MaterialTheme.colorScheme.onPrimary)
            }
        } else {
            Thumbnail(doc, vm)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                Formatters.displayName(doc.name),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    listOfNotNull(
                        Formatters.size(doc.sizeBytes),
                        Formatters.date(doc.modifiedAt, now),
                        doc.pageCount?.let { count ->
                            if (doc.lastPage in 1 until count) "Pág. ${doc.lastPage + 1} de $count" else "$count págs"
                        },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (doc.favorite) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Default.Favorite,
                        contentDescription = "Favorito",
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun Thumbnail(doc: Document, vm: LibraryViewModel) {
    val widthPx = with(LocalDensity.current) { 48.dp.roundToPx() }
    val bitmap by produceState<Bitmap?>(initialValue = vm.cachedThumbnail(doc, widthPx), doc.id, doc.modifiedAt) {
        if (value == null) value = vm.thumbnail(doc, widthPx)
    }
    val shape = RoundedCornerShape(4.dp)
    Box(
        Modifier
            .size(width = 48.dp, height = 64.dp)
            .clip(shape)
            .background(Color.White)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
        contentAlignment = Alignment.Center,
    ) {
        bitmap?.let { bmp ->
            val image = remember(bmp) { bmp.asImageBitmap() }
            Image(image, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
    }
}
