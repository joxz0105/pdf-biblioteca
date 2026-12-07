package app.pdfbiblioteca.viewer

import android.app.Application
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.pdfbiblioteca.files.ShareIntents
import app.pdfbiblioteca.library.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun ViewerScreen(uri: Uri, fresh: Boolean, onOpened: () -> Unit, onBack: () -> Unit, onEditPages: (String) -> Unit) {
    val app = LocalContext.current.applicationContext as Application
    val vm: ViewerViewModel = viewModel { ViewerViewModel(app) }
    LaunchedEffect(uri, fresh) {
        vm.open(uri, fresh)
        if (fresh) onOpened()
    }
    val back = {
        vm.close()
        onBack()
    }
    val search by vm.search.collectAsStateWithLifecycle()
    BackHandler { if (search != null) vm.closeSearch() else back() }

    val state by vm.state.collectAsStateWithLifecycle()
    when (val s = state) {
        ViewerState.Idle, ViewerState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is ViewerState.Error -> ErrorView(s.error, back)
        is ViewerState.Ready -> PdfPages(vm, s, search, back, onEditPages)
    }
}

@Composable
private fun ErrorView(error: OpenError, onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(error.userMessage, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onBack) { Text("Volver") }
    }
}

@Composable
private fun PdfPages(
    vm: ViewerViewModel,
    ready: ViewerState.Ready,
    search: SearchState?,
    onBack: () -> Unit,
    onEditPages: (String) -> Unit,
) {
    val session = ready.session
    val listState = rememberSaveable(session, saver = LazyListState.Saver) {
        LazyListState(firstVisibleItemIndex = ready.initialPage)
    }
    val night by vm.nightMode.collectAsStateWithLifecycle()
    var barsVisible by rememberSaveable(session) { mutableStateOf(true) }
    var showGoTo by remember(session) { mutableStateOf(false) }
    var showInfo by remember(session) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val count = session.pageCount
    val currentPage by remember(session) {
        derivedStateOf {
            // Al final del documento la última página no llega arriba: cuenta como actual. Solo con la lista ya medida.
            val atEnd = listState.layoutInfo.totalItemsCount > 0 && !listState.canScrollForward
            if (atEnd && count > 0) count - 1 else listState.firstVisibleItemIndex
        }
    }
    LaunchedEffect(session) {
        snapshotFlow { currentPage }.distinctUntilChanged().collect { vm.onPageChanged(session, it) }
    }
    val context = LocalContext.current
    val hitPage = search?.let { s -> s.hits.getOrNull(s.selected)?.pageIndex }
    LaunchedEffect(search?.selected, search?.jump, hitPage) {
        hitPage?.let { listState.scrollToItem(it.coerceIn(0, count - 1)) }
    }
    // Plain flag (not state): false when the gesture moved, lasted long or used several fingers, so it is not a tap.
    val tap = remember(session) { booleanArrayOf(true) }
    var scale by remember(session) { mutableFloatStateOf(1f) }
    var offsetX by remember(session) { mutableFloatStateOf(0f) }
    var committedScale by remember(session) { mutableFloatStateOf(1f) }
    var pendingDy by remember(session) { mutableFloatStateOf(0f) }
    val bucket by remember(session) { derivedStateOf { RenderMath.zoomBucket(committedScale) } }
    val bars = WindowInsets.systemBars.asPaddingValues()

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(if (night) Color.Black else MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        val viewportWidthPx = constraints.maxWidth
        val viewportW = viewportWidthPx.toFloat()
        val renderWidth = viewportWidthPx * bucket
        val viewportHeightPx = constraints.maxHeight.toFloat()
        val extraBottom = with(LocalDensity.current) { (viewportHeightPx * (1f - 1f / committedScale)).toDp() }

        fun applyZoom(zoom: Float, centroid: Offset, pan: Offset) {
            val old = scale
            val new = RenderMath.clampScale(old * zoom)
            val actual = new / old
            offsetX = RenderMath.clampOffsetX(centroid.x - (centroid.x - offsetX) * actual + pan.x, new, viewportW)
            val dy = centroid.y / old - centroid.y / new - pan.y / new
            scale = new
            val total = dy + pendingDy
            pendingDy = 0f
            val consumed = listState.dispatchRawDelta(total)
            pendingDy = total - consumed
        }

        // Applies the scroll delta that was clamped by the old bottom padding, once the new padding is laid out.
        LaunchedEffect(committedScale) {
            withFrameNanos { }
            if (pendingDy != 0f) {
                val dy = pendingDy
                pendingDy = 0f
                listState.scrollBy(dy)
            }
        }

        LaunchedEffect(session, viewportWidthPx) {
            snapshotFlow {
                val items = listState.layoutInfo.visibleItemsInfo
                (items.firstOrNull()?.index ?: 0) to (items.lastOrNull()?.index ?: 0)
            }
                .distinctUntilChanged()
                .collectLatest { (first, last) ->
                    for (i in RenderMath.prefetchRange(first, last, session.pageCount)) {
                        if (i < first || i > last) vm.pageBitmap(session, i, viewportWidthPx)
                    }
                }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(session) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        tap[0] = true
                        val slop = viewConfiguration.touchSlop
                        val timeout = viewConfiguration.longPressTimeoutMillis
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.count { it.pressed } > 1) tap[0] = false
                            for (c in event.changes) {
                                if (c.uptimeMillis - down.uptimeMillis > timeout) tap[0] = false
                                if (c.id == down.id && (c.position - down.position).getDistance() > slop) tap[0] = false
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
                .pointerInput(session, viewportWidthPx) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        pendingDy = 0f
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val pressed = event.changes.count { it.pressed }
                            if (pressed >= 2) {
                                applyZoom(event.calculateZoom(), event.calculateCentroid(useCurrent = true), event.calculatePan())
                                event.changes.forEach { it.consume() }
                            } else if (scale > 1f) {
                                val pan = event.calculatePan()
                                offsetX = RenderMath.clampOffsetX(offsetX + pan.x, scale, viewportW)
                            }
                        } while (event.changes.any { it.pressed })
                        if (scale < 1.02f) {
                            scale = 1f
                            offsetX = 0f
                        }
                        if (committedScale == scale) pendingDy = 0f
                        committedScale = scale
                    }
                }
                .pointerInput(session, viewportWidthPx) {
                    detectTapGestures(
                        onTap = { if (tap[0]) barsVisible = !barsVisible },
                        onDoubleTap = { pos ->
                            val target = if (scale > 1f) 1f else 2.5f
                            committedScale = RenderMath.clampScale(target)
                            applyZoom(target / scale, pos, Offset.Zero)
                            committedScale = scale
                        },
                    )
                }
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offsetX
                    transformOrigin = TransformOrigin(0f, 0f)
                },
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(
                top = bars.calculateTopPadding() + 8.dp,
                bottom = bars.calculateBottomPadding() + 8.dp + extraBottom,
            ),
        ) {
            items(count = session.pageCount, key = { it }) { index ->
                PageItem(vm, session, index, renderWidth, viewportWidthPx, night)
            }
        }

        if (!barsVisible) {
            Text(
                text = "${currentPage + 1} / $count",
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(16.dp)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }

        AnimatedVisibility(
            visible = barsVisible || search != null,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
        ) {
            val s = search
            if (s != null) {
                SearchBar(
                    state = s,
                    onClose = vm::closeSearch,
                    onSearch = vm::runSearch,
                    onMove = vm::moveHit,
                )
            } else {
                ViewerTopBar(
                    title = ready.title,
                    night = night,
                    onBack = onBack,
                    onGoTo = { showGoTo = true },
                    onToggleNight = vm::toggleNightMode,
                    actions = {
                        IconButton(onClick = vm::openSearch) {
                            Icon(Icons.Default.Search, contentDescription = "Buscar en el PDF")
                        }
                    },
                    extraItems = { close ->
                        vm.currentPath()?.let { path ->
                            DropdownMenuItem(
                                text = { Text("Editar páginas") },
                                onClick = {
                                    close()
                                    vm.close()
                                    onEditPages(path)
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Copiar texto de esta página") },
                            onClick = {
                                close()
                                val page = currentPage
                                scope.launch {
                                    when (vm.copyPageText(page)) {
                                        CopyResult.Copied -> Unit
                                        CopyResult.Empty -> Toast.makeText(
                                            context,
                                            "Esta página no tiene texto (puede ser una imagen escaneada)",
                                            Toast.LENGTH_LONG,
                                        ).show()
                                        CopyResult.Failed -> Toast.makeText(
                                            context,
                                            "No se pudo leer el texto de este PDF",
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    }
                                }
                            },
                        )
                        val path = vm.currentPath()
                        if (path != null) {
                            DropdownMenuItem(
                                text = { Text("Compartir") },
                                onClick = {
                                    close()
                                    scope.launch {
                                        val shared = runCatching {
                                            val intent = withContext(Dispatchers.IO) { ShareIntents.forPaths(context, listOf(path)) }
                                            context.startActivity(intent)
                                        }
                                        if (shared.isFailure) {
                                            Toast.makeText(context, "No se pudo compartir el archivo.", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Información") },
                                onClick = {
                                    close()
                                    showInfo = true
                                },
                            )
                        }
                    },
                )
            }
        }

        AnimatedVisibility(
            visible = barsVisible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                tonalElevation = 3.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                        .padding(horizontal = 16.dp).heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${currentPage + 1} / $count", style = MaterialTheme.typography.labelLarge)
                    if (count > 1) {
                        var dragging by remember { mutableStateOf<Float?>(null) }
                        Slider(
                            value = dragging ?: currentPage.toFloat(),
                            onValueChange = { v ->
                                dragging = v
                                scope.launch { listState.scrollToItem(v.roundToInt()) }
                            },
                            onValueChangeFinished = { dragging = null },
                            valueRange = 0f..(count - 1).toFloat(),
                            modifier = Modifier.weight(1f).padding(start = 12.dp),
                        )
                    }
                }
            }
        }

        if (showInfo) {
            InfoDialog(vm, ready.title, count, onDismiss = { showInfo = false })
        }

        if (showGoTo) {
            GoToPageDialog(
                count = count,
                onDismiss = { showGoTo = false },
                onGo = { n ->
                    showGoTo = false
                    scope.launch { listState.scrollToItem(n - 1) }
                },
            )
        }
    }
}

/** Barra superior del visor. `actions` y `extraItems` son los puntos de enganche para la búsqueda y el texto. */
@Composable
private fun ViewerTopBar(
    title: String,
    night: Boolean,
    onBack: () -> Unit,
    onGoTo: () -> Unit,
    onToggleNight: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    extraItems: @Composable ColumnScope.(close: () -> Unit) -> Unit = {},
) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
        tonalElevation = 3.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
            }
            Text(
                title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            actions()
            var menuOpen by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Más opciones")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Ir a página…") },
                        onClick = {
                            menuOpen = false
                            onGoTo()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Modo noche") },
                        onClick = {
                            menuOpen = false
                            onToggleNight()
                        },
                        trailingIcon = if (night) {
                            { Icon(Icons.Default.Check, contentDescription = null) }
                        } else {
                            null
                        },
                    )
                    extraItems { menuOpen = false }
                }
            }
        }
    }
}

/** Barra de búsqueda (reemplaza a la barra superior) con su línea de estado. */
@Composable
private fun SearchBar(
    state: SearchState,
    onClose: () -> Unit,
    onSearch: (String) -> Unit,
    onMove: (Int) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(state.query) }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    val hit = state.hits.getOrNull(state.selected)
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
        tonalElevation = 3.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
            Row(Modifier.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "Cerrar búsqueda")
                }
                TextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    placeholder = { Text("Buscar en el documento") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        keyboard?.hide()
                        onSearch(text)
                    }),
                    modifier = Modifier.weight(1f).focusRequester(focusRequester),
                )
                IconButton(onClick = { onMove(-1) }, enabled = state.hits.isNotEmpty()) {
                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Anterior")
                }
                IconButton(onClick = { onMove(1) }, enabled = state.hits.isNotEmpty()) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Siguiente")
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                when {
                    state.failed -> Text("No se pudo leer el texto de este PDF", style = MaterialTheme.typography.bodySmall)
                    hit != null -> {
                        Text(
                            "${state.selected + 1} de ${state.hits.size}${if (state.running) "+" else ""} · pág. ${hit.pageIndex + 1}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            hit.snippet,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    state.running -> {
                        Text("Buscando…", style = MaterialTheme.typography.bodySmall)
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 4.dp))
                    }
                    state.query.isNotBlank() -> Text("Sin resultados", style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun InfoDialog(vm: ViewerViewModel, title: String, pages: Int, onDismiss: () -> Unit) {
    val loaded by produceState<Pair<Boolean, FileDetails?>>(false to null, vm, pages) { value = true to vm.fileDetails(pages) }
    val details = loaded.second
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            val d = details
            if (d == null) {
                if (loaded.first) Text("No se pudo leer la información del archivo.") else CircularProgressIndicator()
            } else {
                val folder = if (d.folder.startsWith(PHONE_ROOT)) "Teléfono" + d.folder.removePrefix(PHONE_ROOT) else d.folder
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Carpeta: $folder")
                        Text("Tamaño: ${Formatters.size(d.sizeBytes)}")
                        Text("Páginas: ${d.pages}")
                        Text("Modificado: ${Formatters.date(d.modified, System.currentTimeMillis())}")
                        Text("Ruta: ${d.path}")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}

private const val PHONE_ROOT = "/storage/emulated/0"

@Composable
private fun GoToPageDialog(count: Int, onDismiss: () -> Unit, onGo: (Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    val number = text.toIntOrNull()?.takeIf { it in 1..count }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ir a página") },
        text = {
            OutlinedTextField(
                modifier = Modifier.focusRequester(focusRequester),
                value = text,
                onValueChange = { text = it.filter(Char::isDigit) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { number?.let(onGo) }),
                supportingText = { Text("Entre 1 y $count") },
            )
        },
        confirmButton = {
            TextButton(onClick = { number?.let(onGo) }, enabled = number != null) { Text("Ir") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

private val InvertFilter = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f,
        )
    )
)

@Composable
private fun PageItem(vm: ViewerViewModel, session: PdfSession, index: Int, renderWidth: Int, viewportWidthPx: Int, night: Boolean) {
    var bitmap by remember(session, index) {
        mutableStateOf(vm.cachedBitmap(session, index, renderWidth) ?: vm.cachedBitmap(session, index, viewportWidthPx))
    }
    LaunchedEffect(session, index, renderWidth) {
        vm.pageBitmap(session, index, renderWidth)?.let { bitmap = it }
    }
    val bmp = bitmap
    val aspect = if (bmp != null) {
        bmp.width.toFloat() / bmp.height
    } else {
        val s = session.knownPageSize(index)
        s.width.toFloat() / s.height
    }
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(aspect)
            .background(if (night) Color.Black else Color.White)
    ) {
        if (bmp != null) {
            val image = remember(bmp) { bmp.asImageBitmap() }
            Image(
                bitmap = image,
                contentDescription = "Página ${index + 1}",
                contentScale = ContentScale.FillBounds,
                colorFilter = if (night) InvertFilter else null,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
