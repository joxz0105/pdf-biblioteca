package app.pdfbiblioteca.viewer

import android.app.Application
import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
fun ViewerScreen(uri: Uri, onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as Application
    val vm: ViewerViewModel = viewModel { ViewerViewModel(app) }
    LaunchedEffect(uri) { vm.open(uri) }
    val back = {
        vm.close()
        onBack()
    }
    BackHandler(onBack = back)

    val state by vm.state.collectAsStateWithLifecycle()
    when (val s = state) {
        ViewerState.Idle, ViewerState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is ViewerState.Error -> ErrorView(s.error, back)
        is ViewerState.Ready -> PdfPages(vm, s.session)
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
private fun PdfPages(vm: ViewerViewModel, session: PdfSession) {
    val listState = rememberSaveable(session, saver = LazyListState.Saver) { LazyListState() }
    var scale by remember(session) { mutableFloatStateOf(1f) }
    var offsetX by remember(session) { mutableFloatStateOf(0f) }
    var committedScale by remember(session) { mutableFloatStateOf(1f) }
    var pendingDy by remember(session) { mutableFloatStateOf(0f) }
    val bucket by remember(session) { derivedStateOf { RenderMath.zoomBucket(committedScale) } }
    val bars = WindowInsets.systemBars.asPaddingValues()

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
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
                    detectTapGestures(onDoubleTap = { pos ->
                        val target = if (scale > 1f) 1f else 2.5f
                        committedScale = RenderMath.clampScale(target)
                        applyZoom(target / scale, pos, Offset.Zero)
                        committedScale = scale
                    })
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
                PageItem(vm, session, index, renderWidth, viewportWidthPx)
            }
        }

        val currentPage by remember(session) { derivedStateOf { listState.firstVisibleItemIndex + 1 } }
        Text(
            text = "$currentPage / ${session.pageCount}",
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
}

@Composable
private fun PageItem(vm: ViewerViewModel, session: PdfSession, index: Int, renderWidth: Int, viewportWidthPx: Int) {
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
            .background(Color.White)
    ) {
        if (bmp != null) {
            val image = remember(bmp) { bmp.asImageBitmap() }
            Image(
                bitmap = image,
                contentDescription = "Página ${index + 1}",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
