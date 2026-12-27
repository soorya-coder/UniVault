package com.univault.app.ui.viewer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.util.LruCache
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.FormatStrikethrough
import androidx.compose.material.icons.rounded.FormatUnderlined
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.univault.app.data.ocr.OnDeviceOcrHelper
import com.univault.app.ui.components.ExtractedTextSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

private enum class PdfTool(val label: String) {
    NONE("View"),
    HIGHLIGHT("Highlight"),
    UNDERLINE("Underline"),
    STRIKE("Strike"),
    DRAW("Draw"),
    NOTE("Note")
}

private data class PdfStroke(
    val tool: PdfTool,
    val points: List<Pair<Float, Float>>, // normalized 0..1 coordinates
    val colorArgb: Int,
    val strokeWidthNorm: Float
)

private data class PdfNote(
    val xNorm: Float,
    val yNorm: Float,
    val text: String
)

private class PdfEngineState {
    var pfd: ParcelFileDescriptor? = null
    var renderer: PdfRenderer? = null
    @Volatile var isClosed = false
    val aspectRatios = HashMap<Int, Float>()
}

@Composable
fun PdfViewer(
    file: File,
    initialPage: Int,
    onPageChanged: (Int) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pdfLock = remember(file.absolutePath) { Any() }
    val engine = remember(file.absolutePath) { PdfEngineState() }
    val bitmapCache = remember(file.absolutePath) {
        object : LruCache<Int, Bitmap>(6 * 1024 * 1024) {
            override fun sizeOf(key: Int, value: Bitmap): Int = value.byteCount
        }
    }

    var pageCount by remember(file.absolutePath) { mutableIntStateOf(0) }
    var currentPage by remember(file.absolutePath) { mutableIntStateOf(initialPage.coerceAtLeast(0)) }
    var ready by remember(file.absolutePath) { mutableStateOf(false) }
    var errorMsg by remember(file.absolutePath) { mutableStateOf<String?>(null) }

    var horizontalMode by remember { mutableStateOf(false) }
    var rotationDeg by remember { mutableIntStateOf(0) }
    var scale by remember(file.absolutePath) { mutableFloatStateOf(1f) }
    var offsetX by remember(file.absolutePath) { mutableFloatStateOf(0f) }
    var offsetY by remember(file.absolutePath) { mutableFloatStateOf(0f) }

    // Bookmarks persisted locally per file path
    val bookmarkPrefs = remember { context.getSharedPreferences("pdf_bookmarks", Context.MODE_PRIVATE) }
    val bookmarkKey = remember(file.absolutePath) { "bm_${file.absolutePath.hashCode()}" }
    var bookmarks by remember(file.absolutePath) {
        val saved = bookmarkPrefs.getStringSet(bookmarkKey, emptySet()) ?: emptySet()
        mutableStateOf(saved.mapNotNull { it.toIntOrNull() }.toSet())
    }
    var showJumpDialog by remember { mutableStateOf(false) }
    var jumpInput by remember { mutableStateOf("1") }

    // Annotation state (non-destructive overlay until Save Annotated Copy)
    var activeTool by remember { mutableStateOf(PdfTool.NONE) }
    var showAnnotateBar by remember { mutableStateOf(false) }
    val pageStrokes = remember(file.absolutePath) { mutableStateMapOf<Int, MutableList<PdfStroke>>() }
    val pageNotes = remember(file.absolutePath) { mutableStateMapOf<Int, MutableList<PdfNote>>() }
    var strokeRevision by remember { mutableIntStateOf(0) }
    var pendingNotePos by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var noteInput by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    // On-device OCR text selection sheet
    var showOcrSheet by remember { mutableStateOf(false) }
    var ocrLoading by remember { mutableStateOf(false) }
    var ocrText by remember { mutableStateOf<String?>(null) }
    var ocrError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(file.absolutePath) {
        engine.isClosed = false
        synchronized(pdfLock) {
            runCatching {
                val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val r = PdfRenderer(fd)
                engine.pfd = fd
                engine.renderer = r
                pageCount = r.pageCount
                if (currentPage >= pageCount && pageCount > 0) currentPage = pageCount - 1
                ready = true
            }.onFailure {
                errorMsg = "Could not open PDF (file may be corrupted or password-protected): ${it.message}"
            }
        }
        onDispose {
            Thread {
                synchronized(pdfLock) {
                    engine.isClosed = true
                    runCatching { engine.renderer?.close() }
                    runCatching { engine.pfd?.close() }
                    engine.renderer = null
                    engine.pfd = null
                }
            }.start()
            bitmapCache.evictAll()
        }
    }

    fun renderPageSync(pageIndex: Int, targetWidth: Int = 1280): Bitmap? {
        bitmapCache.get(pageIndex)?.let { return it }
        synchronized(pdfLock) {
            if (engine.isClosed) return null
            val r = engine.renderer ?: return null
            if (pageIndex !in 0 until r.pageCount) return null
            var page: PdfRenderer.Page? = null
            return try {
                page = r.openPage(pageIndex)
                val ratio = page.width.toFloat() / page.height.toFloat().coerceAtLeast(1f)
                engine.aspectRatios[pageIndex] = ratio
                val h = (targetWidth / ratio).toInt().coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(targetWidth, h, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(android.graphics.Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmapCache.put(pageIndex, bmp)
                bmp
            } catch (_: Throwable) {
                null
            } finally {
                try { page?.close() } catch (_: Throwable) {}
            }
        }
    }

    fun toggleBookmark(pageIdx: Int) {
        val next = if (pageIdx in bookmarks) bookmarks - pageIdx else bookmarks + pageIdx
        bookmarks = next
        bookmarkPrefs.edit().putStringSet(bookmarkKey, next.map { it.toString() }.toSet()).apply()
        statusMessage = if (pageIdx in next) "Bookmarked page ${pageIdx + 1}" else "Removed bookmark"
    }

    fun saveAnnotatedCopy() {
        statusMessage = "Saving annotated copy..."
        scope.launch(Dispatchers.IO) {
            val outDir = File(file.parentFile ?: context.cacheDir, "")
            val outFile = File(outDir, "${file.nameWithoutExtension}_annotated_${System.currentTimeMillis() % 100000}.pdf")
            val result = runCatching {
                val doc = PdfDocument()
                synchronized(pdfLock) {
                    val r = engine.renderer ?: error("PDF renderer not ready")
                    for (i in 0 until r.pageCount) {
                        var page: PdfRenderer.Page? = null
                        val bmp: Bitmap
                        val origW: Int
                        val origH: Int
                        try {
                            page = r.openPage(i)
                            origW = page.width
                            origH = page.height
                            val renderW = origW.coerceAtMost(1440)
                            val renderH = (renderW.toFloat() * origH / origW).toInt().coerceAtLeast(1)
                            bmp = Bitmap.createBitmap(renderW, renderH, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        } finally {
                            try { page?.close() } catch (_: Throwable) {}
                        }
                        val pdfPage = doc.startPage(PdfDocument.PageInfo.Builder(origW, origH, i + 1).create())
                        val canvas = pdfPage.canvas
                        canvas.drawBitmap(
                            bmp,
                            null,
                            android.graphics.RectF(0f, 0f, origW.toFloat(), origH.toFloat()),
                            null
                        )
                        // Draw saved strokes
                        pageStrokes[i]?.forEach { stroke ->
                            if (stroke.points.size >= 2) {
                                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                    color = stroke.colorArgb
                                    style = Paint.Style.STROKE
                                    strokeWidth = stroke.strokeWidthNorm * origW
                                    strokeCap = Paint.Cap.ROUND
                                    strokeJoin = Paint.Join.ROUND
                                }
                                val path = Path()
                                path.moveTo(stroke.points[0].first * origW, stroke.points[0].second * origH)
                                for (k in 1 until stroke.points.size) {
                                    path.lineTo(stroke.points[k].first * origW, stroke.points[k].second * origH)
                                }
                                canvas.drawPath(path, paint)
                            }
                        }
                        // Draw saved notes as small yellow callout badges
                        pageNotes[i]?.forEach { note ->
                            val nx = note.xNorm * origW
                            val ny = note.yNorm * origH
                            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.parseColor("#FEF08A") }
                            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = android.graphics.Color.BLACK
                                textSize = (origW * 0.02f).coerceIn(8f, 16f)
                            }
                            val pad = 4f
                            val label = note.text.take(40)
                            val tw = textPaint.measureText(label)
                            canvas.drawRoundRect(nx, ny, nx + tw + pad * 2, ny + textPaint.textSize + pad * 2, 4f, 4f, bgPaint)
                            canvas.drawText(label, nx + pad, ny + textPaint.textSize + pad / 2f, textPaint)
                        }
                        doc.finishPage(pdfPage)
                        bmp.recycle()
                    }
                }
                FileOutputStream(outFile).use { doc.writeTo(it) }
                doc.close()
                outFile
            }
            withContext(Dispatchers.Main) {
                statusMessage = result.fold(
                    onSuccess = { "Saved annotated copy: ${it.name}" },
                    onFailure = { "Could not save copy: ${it.message}" }
                )
            }
        }
    }

    if (errorMsg != null) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(errorMsg ?: "Error", color = MaterialTheme.colorScheme.error)
        }
        return
    }

    if (!ready || pageCount <= 0) {
        Box(
            modifier = Modifier.fillMaxSize().background(Color(0xFFE5E7EB)),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
        return
    }

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = currentPage.coerceIn(0, pageCount - 1))
    val pagerState = rememberPagerState(initialPage = currentPage.coerceIn(0, pageCount - 1), pageCount = { pageCount })

    LaunchedEffect(listState, horizontalMode) {
        if (!horizontalMode) {
            snapshotFlow { listState.firstVisibleItemIndex }.collect { idx ->
                currentPage = idx
                onPageChanged(idx)
            }
        }
    }

    LaunchedEffect(pagerState, horizontalMode) {
        if (horizontalMode) {
            snapshotFlow { pagerState.currentPage }.collect { idx ->
                currentPage = idx
                onPageChanged(idx)
            }
        }
    }

    fun jumpToPage(pageIdx: Int) {
        val clamped = pageIdx.coerceIn(0, pageCount - 1)
        currentPage = clamped
        onPageChanged(clamped)
        scope.launch {
            if (horizontalMode) pagerState.scrollToPage(clamped)
            else listState.scrollToItem(clamped)
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFFE5E7EB))) {
        // Status banner for bookmarks/annotations
        statusMessage?.let { msg ->
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth().clickable { statusMessage = null }
            ) {
                Text(
                    msg,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }

        // Annotation tools bar when active
        if (showAnnotateBar) {
            Surface(tonalElevation = 1.dp, color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PdfTool.entries.forEach { tool ->
                        FilterChip(
                            selected = activeTool == tool,
                            onClick = { activeTool = tool },
                            label = { Text(tool.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                    IconButton(onClick = {
                        pageStrokes[currentPage]?.let {
                            if (it.isNotEmpty()) {
                                it.removeAt(it.lastIndex)
                                strokeRevision++
                            }
                        }
                    }) { Icon(Icons.Rounded.Undo, "Undo", modifier = Modifier.size(18.dp)) }
                    IconButton(onClick = {
                        pageStrokes[currentPage]?.clear()
                        pageNotes[currentPage]?.clear()
                        strokeRevision++
                    }) { Icon(Icons.Rounded.DeleteSweep, "Clear page", modifier = Modifier.size(18.dp)) }
                    IconButton(onClick = { saveAnnotatedCopy() }) {
                        Icon(Icons.Rounded.Save, "Save annotated copy", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = { activeTool = PdfTool.NONE; showAnnotateBar = false }) {
                        Icon(Icons.Rounded.Close, "Close annotate")
                    }
                }
            }
        }

        // Main PDF canvas — neutral light grey surrounding background, crisp white pages regardless of app theme
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color(0xFFE5E7EB))
                .pointerInput(activeTool) {
                    if (activeTool == PdfTool.NONE) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val next = (scale * zoom).coerceIn(1f, 4f)
                            scale = next
                            if (next > 1f) {
                                offsetX += pan.x
                                offsetY += pan.y
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                            }
                        }
                    }
                }
                .pointerInput(activeTool) {
                    if (activeTool == PdfTool.NONE) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.2f) {
                                    scale = 1f; offsetX = 0f; offsetY = 0f
                                } else {
                                    scale = 2.4f
                                }
                            }
                        )
                    }
                }
        ) {
            if (horizontalMode) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    userScrollEnabled = activeTool == PdfTool.NONE && scale <= 1.05f
                ) { pageIdx ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp, vertical = 14.dp)
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offsetX,
                                translationY = offsetY,
                                rotationZ = rotationDeg.toFloat()
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        PdfPageCard(
                            pageIndex = pageIdx,
                            renderPage = { renderPageSync(it) },
                            aspectRatio = engine.aspectRatios[pageIdx] ?: 0.707f,
                            activeTool = activeTool,
                            strokes = pageStrokes[pageIdx] ?: emptyList(),
                            notes = pageNotes[pageIdx] ?: emptyList(),
                            strokeRevision = strokeRevision,
                            onAddStroke = { s ->
                                pageStrokes.getOrPut(pageIdx) { mutableStateListOf() }.add(s)
                                strokeRevision++
                            },
                            onRequestNote = { x, y ->
                                currentPage = pageIdx
                                pendingNotePos = x to y
                                noteInput = ""
                            }
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offsetX,
                            translationY = offsetY
                        ),
                    userScrollEnabled = activeTool == PdfTool.NONE,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(pageCount, key = { it }) { pageIdx ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer(rotationZ = rotationDeg.toFloat()),
                            contentAlignment = Alignment.Center
                        ) {
                            PdfPageCard(
                                pageIndex = pageIdx,
                                renderPage = { renderPageSync(it) },
                                aspectRatio = engine.aspectRatios[pageIdx] ?: 0.707f,
                                activeTool = activeTool,
                                strokes = pageStrokes[pageIdx] ?: emptyList(),
                                notes = pageNotes[pageIdx] ?: emptyList(),
                                strokeRevision = strokeRevision,
                                onAddStroke = { s ->
                                    pageStrokes.getOrPut(pageIdx) { mutableStateListOf() }.add(s)
                                    strokeRevision++
                                },
                                onRequestNote = { x, y ->
                                    currentPage = pageIdx
                                    pendingNotePos = x to y
                                    noteInput = ""
                                }
                            )
                        }
                    }
                }
            }
        }

        // Bottom PDF Viewer Toolbar
        Surface(
            tonalElevation = 0.dp,
            shadowElevation = 3.dp,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { jumpToPage(currentPage - 1) },
                    enabled = currentPage > 0
                ) { Icon(Icons.Rounded.ChevronLeft, "Previous page") }
                Text(
                    "${currentPage + 1} / $pageCount",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clickable {
                            jumpInput = "${currentPage + 1}"
                            showJumpDialog = true
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
                IconButton(
                    onClick = { jumpToPage(currentPage + 1) },
                    enabled = currentPage < pageCount - 1
                ) { Icon(Icons.Rounded.ChevronRight, "Next page") }

                IconButton(onClick = { horizontalMode = !horizontalMode }) {
                    Icon(
                        if (horizontalMode) Icons.Rounded.SwapVert else Icons.Rounded.SwapHoriz,
                        contentDescription = "Toggle scroll direction"
                    )
                }
                IconButton(onClick = { rotationDeg = (rotationDeg + 90) % 360 }) {
                    Icon(Icons.Rounded.RotateRight, "Rotate")
                }
                IconButton(onClick = { scale = 1f; offsetX = 0f; offsetY = 0f }) {
                    Icon(Icons.Rounded.FitScreen, "Fit page / reset zoom")
                }
                IconButton(onClick = { scale = (scale - 0.5f).coerceAtLeast(1f); if (scale == 1f) { offsetX = 0f; offsetY = 0f } }) {
                    Icon(Icons.Rounded.ZoomOut, "Zoom out")
                }
                Text("${(scale * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                IconButton(onClick = { scale = (scale + 0.5f).coerceAtMost(4f) }) {
                    Icon(Icons.Rounded.ZoomIn, "Zoom in")
                }
                IconButton(onClick = { toggleBookmark(currentPage) }) {
                    Icon(
                        if (currentPage in bookmarks) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = "Bookmark page",
                        tint = if (currentPage in bookmarks) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(onClick = { showAnnotateBar = !showAnnotateBar }) {
                    Icon(
                        Icons.Rounded.Draw,
                        contentDescription = "Annotate",
                        tint = if (showAnnotateBar) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(onClick = { printPdfFile(context, file) }) {
                    Icon(Icons.Rounded.Print, "Print")
                }
                IconButton(onClick = {
                    scope.launch {
                        showOcrSheet = true
                        ocrLoading = true
                        ocrError = null
                        ocrText = null
                        val bmp = withContext(Dispatchers.IO) { renderPageSync(currentPage, 1440) }
                        if (bmp == null) {
                            ocrError = "Unable to render page for text extraction."
                            ocrLoading = false
                        } else {
                            OnDeviceOcrHelper.extractTextFromBitmap(bmp)
                                .onSuccess { ocrText = it }
                                .onFailure { ocrError = it.message ?: "OCR failed" }
                            ocrLoading = false
                        }
                    }
                }) {
                    Icon(Icons.Rounded.TextFields, "Select & Copy Text", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }

    if (showJumpDialog) {
        AlertDialog(
            onDismissRequest = { showJumpDialog = false },
            title = { Text("Jump to Page (1–$pageCount)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = jumpInput,
                        onValueChange = { jumpInput = it.filter(Char::isDigit) },
                        singleLine = true,
                        label = { Text("Page number") }
                    )
                    if (bookmarks.isNotEmpty()) {
                        Text("Bookmarks:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            bookmarks.sorted().forEach { bm ->
                                FilterChip(
                                    selected = bm == currentPage,
                                    onClick = {
                                        showJumpDialog = false
                                        jumpToPage(bm)
                                    },
                                    label = { Text("Pg ${bm + 1}") }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val p = (jumpInput.toIntOrNull() ?: 1) - 1
                    jumpToPage(p)
                    showJumpDialog = false
                }) { Text("Go") }
            },
            dismissButton = {
                TextButton(onClick = { showJumpDialog = false }) { Text("Cancel") }
            }
        )
    }

    pendingNotePos?.let { (nx, ny) ->
        AlertDialog(
            onDismissRequest = { pendingNotePos = null },
            title = { Text("Add Note on Page ${currentPage + 1}") },
            text = {
                OutlinedTextField(
                    value = noteInput,
                    onValueChange = { noteInput = it },
                    label = { Text("Note text") },
                    maxLines = 3
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (noteInput.isNotBlank()) {
                        pageNotes.getOrPut(currentPage) { mutableStateListOf() }
                            .add(PdfNote(nx, ny, noteInput.trim()))
                        strokeRevision++
                    }
                    pendingNotePos = null
                }) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { pendingNotePos = null }) { Text("Cancel") }
            }
        )
    }

    if (showOcrSheet) {
        ExtractedTextSheet(
            title = "Text on Page ${currentPage + 1}",
            isLoading = ocrLoading,
            extractedText = ocrText,
            errorText = ocrError,
            onCopied = { showOcrSheet = false },
            onDismiss = { showOcrSheet = false }
        )
    }
}

@Composable
private fun PdfPageCard(
    pageIndex: Int,
    renderPage: (Int) -> Bitmap?,
    aspectRatio: Float,
    activeTool: PdfTool,
    strokes: List<PdfStroke>,
    notes: List<PdfNote>,
    strokeRevision: Int,
    onAddStroke: (PdfStroke) -> Unit,
    onRequestNote: (Float, Float) -> Unit
) {
    var bmp by remember(pageIndex) { mutableStateOf<Bitmap?>(null) }
    var activePoints by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }

    LaunchedEffect(pageIndex) {
        bmp = withContext(Dispatchers.IO) { renderPage(pageIndex) }
    }

    Surface(
        shape = RoundedCornerShape(4.dp),
        color = Color.White,
        shadowElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio.coerceIn(0.45f, 1.8f))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val rendered = bmp
            if (rendered != null) {
                Image(
                    bitmap = rendered.asImageBitmap(),
                    contentDescription = "PDF Page ${pageIndex + 1}",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
                }
            }

            // Annotation overlay canvas
            ComposeCanvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(activeTool, pageIndex) {
                        when (activeTool) {
                            PdfTool.NONE -> Unit
                            PdfTool.NOTE -> {
                                detectTapGestures { offset ->
                                    onRequestNote(
                                        (offset.x / size.width.toFloat()).coerceIn(0f, 1f),
                                        (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                                    )
                                }
                            }
                            else -> {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        activePoints = listOf(start.x / size.width to start.y / size.height)
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        activePoints = activePoints + (
                                            (change.position.x / size.width).coerceIn(0f, 1f) to
                                                (change.position.y / size.height).coerceIn(0f, 1f)
                                            )
                                    },
                                    onDragEnd = {
                                        if (activePoints.size >= 2) {
                                            val (argb, widthNorm) = when (activeTool) {
                                                PdfTool.HIGHLIGHT -> android.graphics.Color.argb(95, 250, 204, 21) to 0.032f
                                                PdfTool.UNDERLINE -> android.graphics.Color.argb(230, 37, 99, 235) to 0.005f
                                                PdfTool.STRIKE -> android.graphics.Color.argb(230, 239, 68, 68) to 0.005f
                                                else -> android.graphics.Color.argb(230, 220, 38, 38) to 0.007f
                                            }
                                            onAddStroke(PdfStroke(activeTool, activePoints, argb, widthNorm))
                                        }
                                        activePoints = emptyList()
                                    },
                                    onDragCancel = { activePoints = emptyList() }
                                )
                            }
                        }
                    }
            ) {
                @Suppress("UNUSED_EXPRESSION") strokeRevision
                val w = size.width
                val h = size.height
                strokes.forEach { s ->
                    if (s.points.size >= 2) {
                        val composePath = androidx.compose.ui.graphics.Path().apply {
                            moveTo(s.points[0].first * w, s.points[0].second * h)
                            for (i in 1 until s.points.size) {
                                lineTo(s.points[i].first * w, s.points[i].second * h)
                            }
                        }
                        drawPath(
                            path = composePath,
                            color = Color(s.colorArgb),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(
                                width = (s.strokeWidthNorm * w).coerceAtLeast(2f),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }
                }
                if (activePoints.size >= 2) {
                    val livePath = androidx.compose.ui.graphics.Path().apply {
                        moveTo(activePoints[0].first * w, activePoints[0].second * h)
                        for (i in 1 until activePoints.size) {
                            lineTo(activePoints[i].first * w, activePoints[i].second * h)
                        }
                    }
                    val liveColor = when (activeTool) {
                        PdfTool.HIGHLIGHT -> Color(0x66FACC15)
                        PdfTool.UNDERLINE -> Color(0xFF2563EB)
                        PdfTool.STRIKE -> Color(0xFFEF4444)
                        else -> Color(0xFFDC2626)
                    }
                    drawPath(
                        path = livePath,
                        color = liveColor,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = if (activeTool == PdfTool.HIGHLIGHT) (0.032f * w) else 6f,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
                notes.forEach { n ->
                    drawCircle(
                        color = Color(0xFFFACC15),
                        radius = 12f,
                        center = Offset(n.xNorm * w, n.yNorm * h)
                    )
                }
            }
        }
    }
}

private fun printPdfFile(context: Context, file: File) {
    val pm = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
    val adapter = object : PrintDocumentAdapter() {
        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback,
            extras: Bundle?
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback.onLayoutCancelled()
                return
            }
            val info = PrintDocumentInfo.Builder(file.name)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .build()
            callback.onLayoutFinished(info, true)
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: ParcelFileDescriptor,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback
        ) {
            runCatching {
                FileInputStream(file).use { ins ->
                    FileOutputStream(destination.fileDescriptor).use { outs ->
                        ins.copyTo(outs, 64 * 1024)
                    }
                }
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            }.onFailure {
                callback.onWriteFailed(it.message)
            }
        }
    }
    pm.print(file.nameWithoutExtension, adapter, PrintAttributes.Builder().build())
}
