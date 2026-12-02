package com.example.ui.viewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.media.MediaPlayer
import android.os.ParcelFileDescriptor
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.FileItem
import com.example.model.formatFileSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun ImageViewerPane(
    item: FileItem,
    siblingImages: List<FileItem>,
    onSwitchImage: (FileItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val images = remember(item.path, siblingImages) {
        if (siblingImages.any { it.path == item.path }) siblingImages else listOf(item)
    }
    val initialIndex = remember(images, item.path) {
        images.indexOfFirst { it.path == item.path }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = initialIndex, pageCount = { images.size })
    val scope = rememberCoroutineScope()

    var scale by remember(item.path) { mutableFloatStateOf(1f) }
    var offset by remember(item.path) { mutableStateOf(Offset.Zero) }
    var rotationDegrees by remember(item.path) { mutableFloatStateOf(0f) }
    var darkCanvas by remember { mutableStateOf(true) }
    var dimensionsText by remember(item.path) { mutableStateOf<String?>(null) }

    // Sync pager when siblingImages finishes loading asynchronously or user taps another image
    LaunchedEffect(images, item.path) {
        val target = images.indexOfFirst { it.path == item.path }
        if (target >= 0 && target != pagerState.currentPage && !pagerState.isScrollInProgress) {
            pagerState.scrollToPage(target)
        }
    }

    // Notify ViewModel whenever the user swipes to a different photo
    LaunchedEffect(pagerState, images) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { page ->
                val active = images.getOrNull(page)
                if (active != null && active.path != item.path) {
                    scale = 1f
                    offset = Offset.Zero
                    rotationDegrees = 0f
                    onSwitchImage(active)
                }
            }
    }

    val displayedItem = images.getOrNull(pagerState.currentPage) ?: item

    LaunchedEffect(displayedItem.path) {
        dimensionsText = withContext(Dispatchers.IO) {
            runCatching {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(displayedItem.path, opts)
                if (opts.outWidth > 0 && opts.outHeight > 0) "${opts.outWidth} × ${opts.outHeight} px" else null
            }.getOrNull()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(if (darkCanvas) Color(0xFF0C1018) else MaterialTheme.colorScheme.background),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = scale <= 1.05f,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("viewer_image_pager"),
            ) { pageIndex ->
                val pageItem = images[pageIndex]
                val isCurrentPage = pageIndex == pagerState.currentPage

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(pageItem.path) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.2f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        scale = 2.5f
                                    }
                                },
                            )
                        }
                        .pointerInput(pageItem.path) {
                            // Only intercept multi-finger pinch OR panning when zoomed in,
                            // leaving single-finger horizontal swipes free for HorizontalPager!
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                    val pressedCount = event.changes.count { it.pressed }
                                    if (pressedCount >= 2 || scale > 1.05f) {
                                        val zoom = event.calculateZoom()
                                        val pan = event.calculatePan()
                                        val nextScale = (scale * zoom).coerceIn(1f, 5f)
                                        scale = nextScale
                                        offset = if (nextScale > 1.02f) {
                                            Offset(
                                                x = (offset.x + pan.x).coerceIn(-900f, 900f),
                                                y = (offset.y + pan.y).coerceIn(-900f, 900f),
                                            )
                                        } else {
                                            Offset.Zero
                                        }
                                        if (pressedCount >= 2 || nextScale > 1.05f) {
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = pageItem.file,
                        contentDescription = pageItem.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = if (isCurrentPage) scale else 1f,
                                scaleY = if (isCurrentPage) scale else 1f,
                                translationX = if (isCurrentPage) offset.x else 0f,
                                translationY = if (isCurrentPage) offset.y else 0f,
                                rotationZ = if (isCurrentPage) rotationDegrees else 0f,
                            )
                            .testTag("viewer_image_canvas"),
                    )
                }
            }

            // Sibling previous/next arrows when folder has multiple images
            if (images.size > 1) {
                if (pagerState.currentPage > 0) {
                    FilledTonalIconButton(
                        onClick = {
                            scale = 1f
                            offset = Offset.Zero
                            rotationDegrees = 0f
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                        },
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 12.dp)
                            .testTag("viewer_prev_image"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = "Previous image")
                    }
                }
                if (pagerState.currentPage < images.lastIndex) {
                    FilledTonalIconButton(
                        onClick = {
                            scale = 1f
                            offset = Offset.Zero
                            rotationDegrees = 0f
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                        },
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 12.dp)
                            .testTag("viewer_next_image"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = "Next image")
                    }
                }
            }
        }

        // Bottom control & metadata strip
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val info = buildString {
                        dimensionsText?.let { append(it).append(" · ") }
                        append(formatFileSize(displayedItem.sizeBytes))
                        if (images.size > 1) {
                            append(" · ${pagerState.currentPage + 1}/${images.size}")
                        }
                    }
                    Text(
                        text = info,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = if (images.size > 1) {
                            "${(scale * 100).toInt()}% zoom · Swipe to browse · Pinch or double-tap"
                        } else {
                            "${(scale * 100).toInt()}% zoom · Double-tap or pinch"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = { rotationDegrees = (rotationDegrees + 90f) % 360f }) {
                        Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = "Rotate 90 degrees")
                    }
                    IconButton(onClick = { darkCanvas = !darkCanvas }) {
                        Icon(Icons.Rounded.Contrast, contentDescription = "Toggle canvas backdrop")
                    }
                    IconButton(
                        onClick = {
                            scale = 1f
                            offset = Offset.Zero
                            rotationDegrees = 0f
                        },
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Reset zoom and rotation")
                    }
                }
            }
        }
    }
}

private class ManagedPdfSession(
    val fileDescriptor: ParcelFileDescriptor,
    val renderer: PdfRenderer,
    val mutex: Mutex = Mutex(),
) {
    val pageCount: Int = renderer.pageCount

    @Volatile
    var isClosed: Boolean = false

    fun closeQuietly() {
        isClosed = true
        runCatching { renderer.close() }
        runCatching { fileDescriptor.close() }
    }
}

@Composable
fun PdfViewerPane(
    item: FileItem,
    modifier: Modifier = Modifier,
) {
    var session by remember(item.path) { mutableStateOf<ManagedPdfSession?>(null) }
    var pageCount by remember(item.path) { mutableIntStateOf(0) }
    var isOpening by remember(item.path) { mutableStateOf(true) }
    var errorMessage by remember(item.path) { mutableStateOf<String?>(null) }
    var zoomScale by remember(item.path) { mutableFloatStateOf(1f) }
    var panOffset by remember(item.path) { mutableStateOf(Offset.Zero) }

    val pageBitmaps = remember(item.path) { mutableStateMapOf<Int, Bitmap>() }
    val pageRatios = remember(item.path) { mutableStateMapOf<Int, Float>() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val currentPage by remember(pageCount) {
        derivedStateOf {
            if (pageCount <= 0) 0 else listState.firstVisibleItemIndex.coerceIn(0, pageCount - 1)
        }
    }

    LaunchedEffect(item.path) {
        isOpening = true
        errorMessage = null
        val opened = withContext(Dispatchers.IO) {
            runCatching {
                val fd = ParcelFileDescriptor.open(item.file, ParcelFileDescriptor.MODE_READ_ONLY)
                val renderer = PdfRenderer(fd)
                if (renderer.pageCount <= 0) {
                    renderer.close()
                    fd.close()
                    error("PDF has no pages.")
                }
                ManagedPdfSession(fd, renderer)
            }
        }
        opened.onSuccess { pdfSession ->
            session = pdfSession
            pageCount = pdfSession.pageCount
            isOpening = false
        }.onFailure { err ->
            errorMessage = err.message ?: "Unable to open PDF."
            isOpening = false
        }
    }

    DisposableEffect(item.path) {
        onDispose {
            val activeSession = session
            session = null
            pageBitmaps.clear()
            activeSession?.closeQuietly()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .pointerInput(item.path) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (zoomScale > 1.2f) {
                                zoomScale = 1f
                                panOffset = Offset.Zero
                            } else {
                                zoomScale = 2.2f
                            }
                        },
                    )
                }
                .pointerInput(item.path) {
                    // Only intercept multi-finger pinch OR pan when zoomed in,
                    // keeping single-finger vertical page scrolling 100% fluid at 1x zoom!
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount >= 2 || zoomScale > 1.05f) {
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                val nextScale = (zoomScale * zoom).coerceIn(1f, 3.5f)
                                zoomScale = nextScale
                                panOffset = if (nextScale > 1.02f) {
                                    Offset(
                                        x = (panOffset.x + pan.x).coerceIn(-800f, 800f),
                                        y = (panOffset.y + pan.y).coerceIn(-1000f, 1000f),
                                    )
                                } else {
                                    Offset.Zero
                                }
                                if (pressedCount >= 2 || nextScale > 1.05f) {
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            when {
                errorMessage != null -> {
                    Text(
                        text = errorMessage ?: "Failed to render PDF",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(24.dp),
                    )
                }
                isOpening -> {
                    CircularProgressIndicator(modifier = Modifier.size(36.dp))
                }
                session != null && pageCount > 0 -> {
                    val activeSession = session!!
                    LazyColumn(
                        state = listState,
                        userScrollEnabled = zoomScale <= 1.05f,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = zoomScale,
                                scaleY = zoomScale,
                                translationX = panOffset.x,
                                translationY = panOffset.y,
                            )
                            .testTag("viewer_pdf_scroll_list"),
                    ) {
                        items(count = pageCount, key = { idx -> "${item.path}_page_$idx" }) { pageIdx ->
                            val bmp = pageBitmaps[pageIdx]
                            val ratio = pageRatios[pageIdx] ?: (1f / 1.414f)

                            LaunchedEffect(activeSession, pageIdx) {
                                if (pageBitmaps[pageIdx] != null || activeSession.isClosed) return@LaunchedEffect
                                val rendered = withContext(Dispatchers.IO) {
                                    activeSession.mutex.withLock {
                                        if (activeSession.isClosed) return@withLock null
                                        runCatching {
                                            activeSession.renderer.openPage(pageIdx).use { page ->
                                                val renderScale = 2.0f
                                                val width = (page.width * renderScale).toInt().coerceIn(300, 1800)
                                                val height = (page.height * renderScale).toInt().coerceIn(300, 2600)
                                                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                                                bitmap.eraseColor(android.graphics.Color.WHITE)
                                                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                                val aspect = (page.width.toFloat() / page.height.toFloat().coerceAtLeast(1f))
                                                    .coerceIn(0.45f, 2.2f)
                                                bitmap to aspect
                                            }
                                        }.getOrNull()
                                    }
                                }
                                if (rendered != null) {
                                    pageRatios[pageIdx] = rendered.second
                                    pageBitmaps[pageIdx] = rendered.first
                                    // Keep cache bounded around visible page to avoid OOM on large PDFs
                                    if (pageBitmaps.size > 8) {
                                        val farthest = pageBitmaps.keys.maxByOrNull { abs(it - pageIdx) }
                                        if (farthest != null && farthest != pageIdx) {
                                            pageBitmaps.remove(farthest)
                                        }
                                    }
                                }
                            }

                            Surface(
                                shadowElevation = 6.dp,
                                shape = RoundedCornerShape(8.dp),
                                color = Color.White,
                                modifier = Modifier
                                    .widthIn(max = 760.dp)
                                    .fillMaxWidth()
                                    .aspectRatio(ratio)
                                    .testTag("viewer_pdf_page_$pageIdx"),
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "PDF page ${pageIdx + 1}",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                    }

                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(8.dp),
                                    ) {
                                        Text(
                                            text = "${pageIdx + 1} / $pageCount",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Page switcher and zoom controls
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalIconButton(
                            onClick = {
                                if (currentPage > 0) {
                                    zoomScale = 1f
                                    panOffset = Offset.Zero
                                    scope.launch { listState.animateScrollToItem(currentPage - 1) }
                                }
                            },
                            enabled = currentPage > 0,
                            modifier = Modifier.testTag("pdf_prev_page"),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = "Previous page")
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = if (pageCount > 0) {
                                    stringResource(R.string.viewer_page_indicator, currentPage + 1, pageCount)
                                } else {
                                    "Loading PDF…"
                                },
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Text(
                                text = "${(zoomScale * 100).toInt()}% · Scroll pages or pinch to zoom",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        FilledTonalIconButton(
                            onClick = {
                                if (currentPage < pageCount - 1) {
                                    zoomScale = 1f
                                    panOffset = Offset.Zero
                                    scope.launch { listState.animateScrollToItem(currentPage + 1) }
                                }
                            },
                            enabled = currentPage < pageCount - 1,
                            modifier = Modifier.testTag("pdf_next_page"),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = "Next page")
                        }
                    }

                    Row {
                        IconButton(
                            onClick = {
                                zoomScale = (zoomScale - 0.5f).coerceAtLeast(1f)
                                if (zoomScale <= 1.02f) panOffset = Offset.Zero
                            },
                            enabled = zoomScale > 1f,
                        ) {
                            Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out")
                        }
                        IconButton(
                            onClick = { zoomScale = (zoomScale + 0.5f).coerceAtMost(3.5f) },
                            enabled = zoomScale < 3.5f,
                        ) {
                            Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in")
                        }
                    }
                }

                if (pageCount > 1) {
                    LazyRow(
                        contentPadding = PaddingValues(vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(pageCount) { pageIdx ->
                            val selected = pageIdx == currentPage
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.clickable {
                                    zoomScale = 1f
                                    panOffset = Offset.Zero
                                    scope.launch { listState.animateScrollToItem(pageIdx) }
                                },
                            ) {
                                Text(
                                    text = "P${pageIdx + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AudioPlayerPane(
    item: FileItem,
    modifier: Modifier = Modifier,
) {
    var mediaPlayer by remember(item.path) { mutableStateOf<MediaPlayer?>(null) }
    var isPlaying by remember(item.path) { mutableStateOf(false) }
    var positionMs by remember(item.path) { mutableIntStateOf(0) }
    var durationMs by remember(item.path) { mutableIntStateOf(1) }
    var loadError by remember(item.path) { mutableStateOf<String?>(null) }

    DisposableEffect(item.path) {
        val player = runCatching {
            MediaPlayer().apply {
                setDataSource(item.path)
                prepare()
                durationMs = duration.coerceAtLeast(1)
                setOnCompletionListener {
                    isPlaying = false
                    positionMs = durationMs
                }
            }
        }.onFailure { err ->
            loadError = err.message ?: "Unable to play audio file."
        }.getOrNull()
        mediaPlayer = player

        onDispose {
            runCatching {
                player?.stop()
                player?.release()
            }
            mediaPlayer = null
        }
    }

    LaunchedEffect(isPlaying, mediaPlayer) {
        while (isActive && isPlaying) {
            mediaPlayer?.let { mp ->
                runCatching {
                    if (mp.isPlaying) positionMs = mp.currentPosition
                }
            }
            delay(80L)
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "eq_wave")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "eq_phase",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 2.dp,
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(42.dp),
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${item.extension.uppercase()} · ${formatFileSize(item.sizeBytes)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // Live animated waveform bars
                val barColor = MaterialTheme.colorScheme.primary
                val idleColor = MaterialTheme.colorScheme.outlineVariant
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp),
                ) {
                    val barCount = 28
                    val spacing = size.width / barCount
                    val barWidth = spacing * 0.56f
                    val progressRatio = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    for (i in 0 until barCount) {
                        val normX = i.toFloat() / barCount
                        val baseAmp = 0.25f + 0.55f * abs(sin(i * 0.72f + if (isPlaying) wavePhase else 0.4f))
                        val barHeight = size.height * (if (isPlaying) baseAmp else baseAmp * 0.45f)
                        val left = i * spacing + (spacing - barWidth) / 2f
                        val top = (size.height - barHeight) / 2f
                        drawRoundRect(
                            color = if (normX <= progressRatio) barColor else idleColor,
                            topLeft = Offset(left, top),
                            size = Size(barWidth, barHeight),
                            cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                        )
                    }
                }

                if (loadError != null) {
                    Text(
                        text = loadError!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Slider(
                            value = positionMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                            onValueChange = { nextVal ->
                                positionMs = nextVal.toInt()
                                mediaPlayer?.seekTo(positionMs)
                            },
                            valueRange = 0f..durationMs.toFloat(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(formatDurationMs(positionMs), style = MaterialTheme.typography.labelMedium)
                            Text(formatDurationMs(durationMs), style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        FilledTonalIconButton(
                            onClick = {
                                val next = (positionMs - 5000).coerceAtLeast(0)
                                positionMs = next
                                mediaPlayer?.seekTo(next)
                            },
                        ) {
                            Icon(Icons.Rounded.Replay5, contentDescription = "Rewind 5 seconds")
                        }

                        FilledIconButton(
                            onClick = {
                                mediaPlayer?.let { mp ->
                                    if (mp.isPlaying) {
                                        mp.pause()
                                        isPlaying = false
                                    } else {
                                        if (positionMs >= durationMs - 100) {
                                            mp.seekTo(0)
                                            positionMs = 0
                                        }
                                        mp.start()
                                        isPlaying = true
                                    }
                                }
                            },
                            modifier = Modifier
                                .size(60.dp)
                                .testTag("audio_play_pause_button"),
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pause audio" else "Play audio",
                                modifier = Modifier.size(30.dp),
                            )
                        }

                        FilledTonalIconButton(
                            onClick = {
                                val next = (positionMs + 5000).coerceAtMost(durationMs)
                                positionMs = next
                                mediaPlayer?.seekTo(next)
                            },
                        ) {
                            Icon(Icons.Rounded.Forward5, contentDescription = "Forward 5 seconds")
                        }
                    }
                }
            }
        }
    }
}

private fun formatDurationMs(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val mins = totalSec / 60
    val secs = totalSec % 60
    return String.format(Locale.US, "%d:%02d", mins, secs)
}
