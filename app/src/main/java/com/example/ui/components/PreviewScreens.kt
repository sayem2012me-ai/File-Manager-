package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WrapText
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.core.FormatUtils
import com.example.core.PdfEngine
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.abs

/**
 * Pro-grade PDF Viewer with:
 * - True focal-point pinch-to-zoom (1x..4.5x) anywhere on the document
 * - Full 2D clamped panning across any corner of any zoomed page
 * - Double-tap anywhere to zoom in/out at the tapped spot
 * - Seamless vertical scrolling when fit-to-width + single-page zoomed navigation
 * - High-DPI LRU bitmap cache so text stays sharp without OOM
 * - Dark reading invert, jump-to-page, prev/next buttons, zoom pills, share, print, delete
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfViewerScreen(
    filePath: String,
    onBack: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val file = remember(filePath) { File(filePath) }
    var pageCount by remember(filePath) { mutableIntStateOf(0) }
    var isLoading by remember(filePath) { mutableStateOf(true) }
    var invertDark by remember { mutableStateOf(false) }
    var showChrome by remember { mutableStateOf(true) }
    var showJumpDialog by remember { mutableStateOf(false) }

    // Shared zoom & 2D pan state
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val currentPage by remember {
        derivedStateOf {
            if (pageCount == 0) 1
            else (listState.firstVisibleItemIndex + 1).coerceIn(1, pageCount)
        }
    }

    // High-DPI page cache (up to ~36 MB) for instant smooth scrolling
    val pageCache = remember(filePath) {
        object : LruCache<String, Bitmap>(36 * 1024) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
        }
    }
    DisposableEffect(filePath) {
        onDispose { pageCache.evictAll() }
    }

    LaunchedEffect(filePath) {
        isLoading = true
        pageCount = PdfEngine.getPageCount(file)
        isLoading = false
    }

    fun clampOffset(candidate: Offset, targetScale: Float): Offset {
        if (targetScale <= 1.01f || viewportSize.width == 0 || viewportSize.height == 0) {
            return Offset.Zero
        }
        val maxX = ((viewportSize.width * (targetScale - 1f)) / 2f).coerceAtLeast(0f)
        val maxY = ((viewportSize.height * (targetScale - 1f)) / 2f + viewportSize.height * 0.35f).coerceAtLeast(0f)
        return Offset(
            x = candidate.x.coerceIn(-maxX, maxX),
            y = candidate.y.coerceIn(-maxY, maxY)
        )
    }

    fun setZoomAroundCenter(targetScale: Float) {
        val clamped = targetScale.coerceIn(1f, 4.5f)
        if (clamped <= 1.02f) {
            scale = 1f
            offset = Offset.Zero
        } else {
            val ratio = clamped / scale
            scale = clamped
            offset = clampOffset(offset * ratio, clamped)
        }
    }

    val renderWidthPx by remember {
        derivedStateOf {
            when {
                scale >= 2.4f -> 2000
                scale >= 1.5f -> 1560
                else -> 1180
            }
        }
    }

    val invertMatrix = remember {
        ColorMatrix(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    Scaffold(
        topBar = {
            AnimatedVisibility(visible = showChrome, enter = fadeIn(), exit = fadeOut()) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    },
                    title = {
                        Column {
                            Text(
                                file.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (pageCount > 0) {
                                Text(
                                    "Page $currentPage of $pageCount · ${FormatUtils.formatBytes(file.length())}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = { invertDark = !invertDark }) {
                            Icon(
                                Icons.Rounded.Contrast,
                                contentDescription = "Invert page colors",
                                tint = if (invertDark) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { printPdfFile(context, file) }) {
                            Icon(Icons.Rounded.Print, contentDescription = "Print PDF")
                        }
                        IconButton(onClick = onShare) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share PDF")
                        }
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Rounded.DeleteForever, contentDescription = "Delete PDF", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .clipToBounds()
                .background(if (invertDark) Color(0xFF0A0D12) else MaterialTheme.colorScheme.surfaceContainer)
                .onSizeChanged { viewportSize = it }
                // Double-tap anywhere to zoom right into that point (or back to 1x), single tap toggles chrome
                .pointerInput(viewportSize) {
                    detectTapGestures(
                        onTap = { showChrome = !showChrome },
                        onDoubleTap = { tapOffset ->
                            if (scale > 1.25f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                val target = 2.6f
                                val center = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
                                val deltaFromCenter = tapOffset - center
                                val newOffset = -deltaFromCenter * (target - 1f)
                                scale = target
                                offset = clampOffset(newOffset, target)
                            }
                        }
                    )
                }
                // Smart multi-touch focal-point zoom + 2D pan:
                // Only consumes events when 2+ fingers pinch OR when already zoomed in (>1.02x),
                // leaving single-finger vertical LazyColumn scrolling completely smooth at 1x!
                .pointerInput(viewportSize) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val pointerCount = event.changes.count { it.pressed }
                            if (pointerCount >= 2) {
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)
                                if (abs(zoomChange - 1f) > 0.005f || panChange != Offset.Zero) {
                                    val oldScale = scale
                                    val newScale = (oldScale * zoomChange).coerceIn(1f, 4.5f)
                                    val center = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
                                    val focus = centroid - center
                                    val ratio = newScale / oldScale
                                    val adjusted = (offset - focus) * ratio + focus + panChange
                                    scale = newScale
                                    offset = clampOffset(adjusted, newScale)
                                    event.changes.forEach {
                                        if (it.positionChanged()) it.consume()
                                    }
                                }
                            } else if (pointerCount == 1 && scale > 1.02f) {
                                val panChange = event.calculatePan()
                                if (panChange != Offset.Zero) {
                                    offset = clampOffset(offset + panChange, scale)
                                    event.changes.forEach {
                                        if (it.positionChanged()) it.consume()
                                    }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
        ) {
            when {
                isLoading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                pageCount == 0 -> {
                    EmptyStateView(
                        title = "Unable to open PDF",
                        subtitle = "This PDF may be corrupted or password-protected.",
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        userScrollEnabled = scale <= 1.02f,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offset.x,
                                translationY = offset.y
                            ),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(count = pageCount, key = { it }) { pageIdx ->
                            PdfPageCard(
                                file = file,
                                pageIndex = pageIdx,
                                targetWidthPx = renderWidthPx,
                                cache = pageCache,
                                colorFilter = if (invertDark) ColorFilter.colorMatrix(invertMatrix) else null
                            )
                        }
                    }

                    // Bottom Pro Control Dock (Page Nav + Zoom Controls)
                    AnimatedVisibility(
                        visible = showChrome,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 14.dp, vertical = 16.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.92f),
                            tonalElevation = 6.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                IconButton(
                                    onClick = {
                                        val prev = (currentPage - 2).coerceAtLeast(0)
                                        scope.launch { listState.animateScrollToItem(prev) }
                                    },
                                    enabled = currentPage > 1
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                        contentDescription = "Previous page",
                                        tint = MaterialTheme.colorScheme.inverseOnSurface.copy(
                                            alpha = if (currentPage > 1) 1f else 0.35f
                                        )
                                    )
                                }

                                Text(
                                    text = "$currentPage / $pageCount",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.inverseOnSurface,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { showJumpDialog = true }
                                        .padding(horizontal = 8.dp, vertical = 10.dp)
                                        .testTag("pdf_page_indicator")
                                )

                                IconButton(
                                    onClick = {
                                        val next = currentPage.coerceAtMost(pageCount - 1)
                                        scope.launch { listState.animateScrollToItem(next) }
                                    },
                                    enabled = currentPage < pageCount
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = "Next page",
                                        tint = MaterialTheme.colorScheme.inverseOnSurface.copy(
                                            alpha = if (currentPage < pageCount) 1f else 0.35f
                                        )
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(22.dp)
                                        .background(MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.25f))
                                )

                                IconButton(
                                    onClick = { setZoomAroundCenter(scale - 0.5f) },
                                    enabled = scale > 1.02f,
                                    modifier = Modifier.testTag("pdf_zoom_out_btn")
                                ) {
                                    Icon(
                                        Icons.Rounded.Remove,
                                        contentDescription = "Zoom out",
                                        tint = MaterialTheme.colorScheme.inverseOnSurface.copy(
                                            alpha = if (scale > 1.02f) 1f else 0.35f
                                        )
                                    )
                                }

                                Text(
                                    text = "${(scale * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.inverseOnSurface,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { setZoomAroundCenter(1f) }
                                        .padding(horizontal = 6.dp, vertical = 10.dp)
                                        .testTag("pdf_zoom_reset_btn")
                                )

                                IconButton(
                                    onClick = { setZoomAroundCenter(scale + 0.6f) },
                                    enabled = scale < 4.45f,
                                    modifier = Modifier.testTag("pdf_zoom_in_btn")
                                ) {
                                    Icon(
                                        Icons.Rounded.Add,
                                        contentDescription = "Zoom in",
                                        tint = MaterialTheme.colorScheme.inverseOnSurface.copy(
                                            alpha = if (scale < 4.45f) 1f else 0.35f
                                        )
                                    )
                                }

                                if (scale > 1.05f) {
                                    IconButton(onClick = { setZoomAroundCenter(1f) }) {
                                        Icon(
                                            Icons.Rounded.FitScreen,
                                            contentDescription = "Reset zoom",
                                            tint = MaterialTheme.colorScheme.inversePrimary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showJumpDialog) {
        var input by remember { mutableStateOf(currentPage.toString()) }
        AlertDialog(
            onDismissRequest = { showJumpDialog = false },
            title = { Text("Jump to page") },
            text = {
                OutlinedTextField(
                    value = input,
                    onValueChange = { s -> input = s.filter { it.isDigit() } },
                    label = { Text("Page (1–$pageCount)") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    val target = (input.toIntOrNull() ?: 1).coerceIn(1, pageCount) - 1
                    showJumpDialog = false
                    scale = 1f
                    offset = Offset.Zero
                    scope.launch { listState.scrollToItem(target) }
                }) { Text("Go") }
            },
            dismissButton = {
                TextButton(onClick = { showJumpDialog = false }) { Text("Cancel") }
            }
        )
    }
}

private fun printPdfFile(context: Context, file: File) {
    runCatching {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: android.os.CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: android.os.Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(file.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: android.os.CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                try {
                    FileInputStream(file).use { input ->
                        FileOutputStream(destination?.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.message)
                }
            }
        }
        // Match Print preview orientation to the actual PDF page dimensions so nothing rotates or clips
        val isLandscape = runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount > 0) {
                        renderer.openPage(0).use { page -> page.width > page.height }
                    } else false
                }
            }
        }.getOrDefault(false)

        val attrs = PrintAttributes.Builder()
            .setMediaSize(
                if (isLandscape) PrintAttributes.MediaSize.NA_LETTER.asLandscape()
                else PrintAttributes.MediaSize.NA_LETTER.asPortrait()
            )
            .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
            .build()

        printManager.print(file.nameWithoutExtension, adapter, attrs)
    }
}

@Composable
private fun PdfPageCard(
    file: File,
    pageIndex: Int,
    targetWidthPx: Int,
    cache: LruCache<String, Bitmap>,
    colorFilter: ColorFilter?
) {
    val cacheKey = "${file.absolutePath}_${pageIndex}_$targetWidthPx"
    var bitmap by remember(file.absolutePath, pageIndex) {
        mutableStateOf(
            cache.get(cacheKey)
                ?: cache.get("${file.absolutePath}_${pageIndex}_1180")
        )
    }

    LaunchedEffect(cacheKey) {
        val cached = cache.get(cacheKey)
        if (cached != null) {
            bitmap = cached
        } else {
            val rendered = PdfEngine.renderPage(file, pageIndex, targetWidthPx = targetWidthPx)
            if (rendered != null) {
                cache.put(cacheKey, rendered)
                bitmap = rendered
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(4.dp, RoundedCornerShape(8.dp))
            .background(Color.White, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Page ${pageIndex + 1}",
                contentScale = ContentScale.FillWidth,
                colorFilter = colorFilter,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.71f),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
            }
        }
    }
}

/**
 * Pro-grade Image Viewer with focal-point pinch-zoom (1x..5x), double-tap zoom at tap point,
 * clamped 2D pan, view rotation, tap-to-hide chrome, share, open-with, and delete.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageViewerScreen(
    filePath: String,
    onBack: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    BackHandler(onBack = onBack)
    val file = remember(filePath) { File(filePath) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var rotation by remember { mutableFloatStateOf(0f) }
    var showChrome by remember { mutableStateOf(true) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    fun clampOffset(candidate: Offset, targetScale: Float): Offset {
        if (targetScale <= 1.01f || viewportSize.width == 0 || viewportSize.height == 0) {
            return Offset.Zero
        }
        val maxX = ((viewportSize.width * (targetScale - 1f)) / 2f).coerceAtLeast(0f)
        val maxY = ((viewportSize.height * (targetScale - 1f)) / 2f).coerceAtLeast(0f)
        return Offset(
            x = candidate.x.coerceIn(-maxX, maxX),
            y = candidate.y.coerceIn(-maxY, maxY)
        )
    }

    Scaffold(
        containerColor = Color.Black,
        topBar = {
            AnimatedVisibility(visible = showChrome, enter = fadeIn(), exit = fadeOut()) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Black.copy(alpha = 0.72f),
                        titleContentColor = Color.White,
                        navigationIconContentColor = Color.White,
                        actionIconContentColor = Color.White
                    ),
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    },
                    title = {
                        Column {
                            Text(file.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${FormatUtils.formatBytes(file.length())} · ${(scale * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.75f)
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { rotation = (rotation + 90f) % 360f }) {
                            Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = "Rotate view")
                        }
                        IconButton(onClick = onShare) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share image")
                        }
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Rounded.DeleteForever, contentDescription = "Delete image", tint = Color(0xFFF87171))
                        }
                    }
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .clipToBounds()
                .onSizeChanged { viewportSize = it }
                .pointerInput(viewportSize) {
                    detectTapGestures(
                        onTap = { showChrome = !showChrome },
                        onDoubleTap = { tapOffset ->
                            if (scale > 1.25f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                val target = 2.8f
                                val center = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
                                val delta = tapOffset - center
                                scale = target
                                offset = clampOffset(-delta * (target - 1f), target)
                            }
                        }
                    )
                }
                .pointerInput(viewportSize) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val count = event.changes.count { it.pressed }
                            if (count >= 2) {
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)
                                val oldScale = scale
                                val newScale = (oldScale * zoomChange).coerceIn(1f, 5f)
                                val center = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
                                val focus = centroid - center
                                val ratio = newScale / oldScale
                                scale = newScale
                                offset = clampOffset((offset - focus) * ratio + focus + panChange, newScale)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else if (count == 1 && scale > 1.02f) {
                                val panChange = event.calculatePan()
                                if (panChange != Offset.Zero) {
                                    offset = clampOffset(offset + panChange, scale)
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(file)
                    .crossfade(true)
                    .build(),
                contentDescription = file.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y,
                        rotationZ = rotation
                    )
            )
        }
    }
}

/**
 * Enhanced Text/Code Viewer & Editor with font-size adjust, copy-all, word-wrap toggle,
 * character/line stats, save button, and unsaved-changes discard confirmation dialog.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextViewerScreen(
    filePath: String,
    onBack: () -> Unit,
    onShare: () -> Unit,
    onSaved: (String) -> Unit
) {
    val context = LocalContext.current
    val file = remember(filePath) { File(filePath) }
    val scope = rememberCoroutineScope()
    var content by remember(filePath) { mutableStateOf("") }
    var isLoaded by remember(filePath) { mutableStateOf(false) }
    var tooLarge by remember(filePath) { mutableStateOf(false) }
    var hasChanges by remember { mutableStateOf(false) }
    var fontSizeSp by remember { mutableFloatStateOf(13f) }
    var wordWrap by remember { mutableStateOf(true) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    val lineCount by remember(content) {
        derivedStateOf { if (content.isEmpty()) 0 else content.count { it == '\n' } + 1 }
    }

    val attemptBack: () -> Unit = {
        if (hasChanges) showDiscardDialog = true else onBack()
    }
    BackHandler(onBack = attemptBack)

    LaunchedEffect(filePath) {
        withContext(Dispatchers.IO) {
            if (file.length() > 1_500_000L) {
                tooLarge = true
            } else {
                content = runCatching { file.readText() }.getOrDefault("")
            }
            isLoaded = true
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = attemptBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(file.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (hasChanges) "Unsaved · $lineCount lines" else "$lineCount lines · ${FormatUtils.formatBytes(file.length())}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (hasChanges) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { wordWrap = !wordWrap }) {
                        Icon(
                            Icons.Rounded.WrapText,
                            contentDescription = "Toggle word wrap",
                            tint = if (wordWrap) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = {
                        fontSizeSp = when {
                            fontSizeSp < 15f -> 15.5f
                            fontSizeSp < 18f -> 18f
                            else -> 12.5f
                        }
                    }) {
                        Icon(Icons.Rounded.FormatSize, contentDescription = "Change font size")
                    }
                    IconButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText(file.name, content))
                        onSaved("Copied text to clipboard")
                    }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy all")
                    }
                    if (hasChanges && !tooLarge) {
                        IconButton(onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) { file.writeText(content) }
                                hasChanges = false
                                onSaved("Saved ${file.name}")
                            }
                        }) {
                            Icon(Icons.Rounded.Save, contentDescription = "Save file", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    IconButton(onClick = onShare) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share file")
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(12.dp)
        ) {
            when {
                !isLoaded -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                tooLarge -> EmptyStateView(
                    title = "File is too large to edit",
                    subtitle = "Files over 1.5 MB should be opened in a dedicated viewer.",
                    modifier = Modifier.align(Alignment.Center)
                )
                wordWrap -> {
                    OutlinedTextField(
                        value = content,
                        onValueChange = {
                            content = it
                            hasChanges = true
                        },
                        textStyle = TextStyle(
                            fontFamily = MonoFontFamily,
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp * 1.5f).sp,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.fillMaxSize()
                    )
                }
                else -> {
                    val hScroll = rememberScrollState()
                    Box(modifier = Modifier.fillMaxSize().horizontalScroll(hScroll)) {
                        OutlinedTextField(
                            value = content,
                            onValueChange = {
                                content = it
                                hasChanges = true
                            },
                            textStyle = TextStyle(
                                fontFamily = MonoFontFamily,
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp * 1.5f).sp,
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier.width(1200.dp).fillMaxSize()
                        )
                    }
                }
            }
        }
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text("Discard unsaved changes?") },
            text = { Text("You have edited ${file.name}. Leave without saving?") },
            confirmButton = {
                OutlinedButton(onClick = {
                    showDiscardDialog = false
                    onBack()
                }) { Text("Discard") }
            },
            dismissButton = {
                Button(onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { file.writeText(content) }
                        hasChanges = false
                        showDiscardDialog = false
                        onSaved("Saved ${file.name}")
                        onBack()
                    }
                }) { Text("Save & Exit") }
            }
        )
    }
}
