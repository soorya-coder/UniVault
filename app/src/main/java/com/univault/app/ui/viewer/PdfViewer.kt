package com.univault.app.ui.viewer

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.univault.app.data.ocr.OnDeviceOcrHelper
import com.univault.app.ui.components.ExtractedTextSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun PdfViewer(
    file: File,
    initialPage: Int,
    onPageChanged: (Int) -> Unit
) {
    val pdfLock = remember(file.absolutePath) { Any() }
    val stateHolder = remember(file.absolutePath) {
        object {
            var pfd: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            @Volatile var isClosed = false
        }
    }

    var pageCount by remember(file.absolutePath) { mutableIntStateOf(0) }
    var currentPage by remember(file.absolutePath) { mutableIntStateOf(initialPage.coerceAtLeast(0)) }
    var bitmap by remember(file.absolutePath) { mutableStateOf<Bitmap?>(null) }
    var errorMsg by remember(file.absolutePath) { mutableStateOf<String?>(null) }
    var isLoading by remember(file.absolutePath) { mutableStateOf(true) }
    var scale by remember(file.absolutePath) { mutableFloatStateOf(1f) }
    var offsetX by remember(file.absolutePath) { mutableFloatStateOf(0f) }
    var offsetY by remember(file.absolutePath) { mutableFloatStateOf(0f) }
    var ready by remember(file.absolutePath) { mutableStateOf(false) }
    val ocrScope = rememberCoroutineScope()
    var showOcrSheet by remember { mutableStateOf(false) }
    var ocrLoading by remember { mutableStateOf(false) }
    var ocrText by remember { mutableStateOf<String?>(null) }
    var ocrError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(file.absolutePath) {
        stateHolder.isClosed = false
        var initFailed = false
        synchronized(pdfLock) {
            runCatching {
                val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val r = PdfRenderer(fd)
                stateHolder.pfd = fd
                stateHolder.renderer = r
                pageCount = r.pageCount
                if (currentPage >= pageCount && pageCount > 0) currentPage = pageCount - 1
                ready = true
            }.onFailure {
                initFailed = true
                errorMsg = "Could not open PDF (file may be corrupted or password-protected): ${it.message}"
                isLoading = false
            }
        }
        onDispose {
            // Execute close on background thread under the same lock so an active render always finishes and closes its page first
            Thread {
                synchronized(pdfLock) {
                    stateHolder.isClosed = true
                    runCatching { stateHolder.renderer?.close() }
                    runCatching { stateHolder.pfd?.close() }
                    stateHolder.renderer = null
                    stateHolder.pfd = null
                }
            }.start()
            if (initFailed) ready = false
        }
    }

    LaunchedEffect(ready, currentPage) {
        if (!ready || pageCount <= 0) return@LaunchedEffect
        isLoading = true
        errorMsg = null
        val targetIndex = currentPage.coerceIn(0, pageCount - 1)
        onPageChanged(targetIndex)
        withContext(Dispatchers.IO) {
            var renderedBmp: Bitmap? = null
            var renderError: String? = null
            synchronized(pdfLock) {
                if (stateHolder.isClosed) return@synchronized
                val r = stateHolder.renderer ?: return@synchronized
                var page: PdfRenderer.Page? = null
                try {
                    page = r.openPage(targetIndex)
                    val targetWidth = 1440
                    val targetHeight = (targetWidth.toFloat() * page.height / page.width).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    renderedBmp = bmp
                } catch (t: Throwable) {
                    renderError = t.message ?: "Failed to render PDF page"
                } finally {
                    try {
                        page?.close()
                    } catch (_: Throwable) {
                    }
                }
            }
            if (!stateHolder.isClosed) {
                if (renderedBmp != null) {
                    bitmap = renderedBmp
                } else if (renderError != null) {
                    errorMsg = renderError
                }
                isLoading = false
            }
        }
    }

    if (errorMsg != null) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(errorMsg ?: "Error", color = MaterialTheme.colorScheme.error)
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color(0xFF1E293B))
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val newScale = (scale * zoom).coerceIn(1f, 4f)
                        scale = newScale
                        if (newScale > 1f) {
                            offsetX += pan.x
                            offsetY += pan.y
                        } else {
                            offsetX = 0f
                            offsetY = 0f
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            if (isLoading && bitmap == null) {
                CircularProgressIndicator(color = Color.White)
            } else {
                bitmap?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "PDF Page ${currentPage + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(8.dp)
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offsetX,
                                translationY = offsetY
                            )
                    )
                }
            }
        }

        Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { if (currentPage > 0) { currentPage--; scale = 1f; offsetX = 0f; offsetY = 0f } },
                        enabled = currentPage > 0
                    ) { Icon(Icons.Rounded.ChevronLeft, "Previous page") }
                    Text(
                        "Page ${if (pageCount > 0) currentPage + 1 else 0} / $pageCount",
                        style = MaterialTheme.typography.labelMedium
                    )
                    IconButton(
                        onClick = { if (currentPage < pageCount - 1) { currentPage++; scale = 1f; offsetX = 0f; offsetY = 0f } },
                        enabled = currentPage < pageCount - 1
                    ) { Icon(Icons.Rounded.ChevronRight, "Next page") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { scale = (scale - 0.5f).coerceAtLeast(1f); if (scale == 1f) { offsetX = 0f; offsetY = 0f } }) {
                        Icon(Icons.Rounded.ZoomOut, "Zoom out")
                    }
                    Text("${(scale * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                    IconButton(onClick = { scale = (scale + 0.5f).coerceAtMost(4f) }) {
                        Icon(Icons.Rounded.ZoomIn, "Zoom in")
                    }
                    IconButton(
                        enabled = bitmap != null,
                        onClick = {
                            val bmp = bitmap ?: return@IconButton
                            showOcrSheet = true
                            ocrLoading = true
                            ocrError = null
                            ocrText = null
                            ocrScope.launch {
                                OnDeviceOcrHelper.extractTextFromBitmap(bmp)
                                    .onSuccess { ocrText = it }
                                    .onFailure { ocrError = it.message ?: "OCR failed" }
                                ocrLoading = false
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.TextFields, "Select & Copy Text", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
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
