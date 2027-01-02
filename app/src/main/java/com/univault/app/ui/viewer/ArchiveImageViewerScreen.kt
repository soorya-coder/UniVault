package com.univault.app.ui.viewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.univault.app.data.archive.ArchivePreviewHolder
import com.univault.app.data.archive.ArchiveService
import com.univault.app.data.repository.VaultRepository
import com.univault.app.domain.util.FileTypeResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Full-screen swipeable image viewer for sibling images inside a ZIP/RAR/7Z/TAR archive.
 * Extracts only into temporary preview cache — never imports into the Vault.
 */
@Composable
fun ArchiveImageViewerScreen(
    archiveService: ArchiveService,
    repository: VaultRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val queue = remember { ArchivePreviewHolder.imageQueue }

    if (queue == null || queue.entries.isEmpty()) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    val pagerState = rememberPagerState(
        initialPage = queue.initialIndex.coerceIn(0, queue.entries.lastIndex),
        pageCount = { queue.entries.size }
    )
    var showChrome by remember { mutableStateOf(true) }
    var isCurrentPageZoomed by remember { mutableStateOf(false) }

    LaunchedEffect(pagerState.currentPage) {
        isCurrentPageZoomed = false
    }

    val currentEntry = queue.entries.getOrNull(pagerState.currentPage)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !isCurrentPageZoomed,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val entry = queue.entries[page]
            var bitmap by remember(entry.path) { mutableStateOf<Bitmap?>(null) }
            var extractedFile by remember(entry.path) { mutableStateOf<File?>(null) }
            var loadError by remember(entry.path) { mutableStateOf<String?>(null) }
            var scale by remember(entry.path) { mutableFloatStateOf(1f) }
            var offsetX by remember(entry.path) { mutableFloatStateOf(0f) }
            var offsetY by remember(entry.path) { mutableFloatStateOf(0f) }

            LaunchedEffect(scale, pagerState.currentPage, page) {
                if (pagerState.currentPage == page) {
                    isCurrentPageZoomed = scale > 1.05f
                }
            }

            LaunchedEffect(entry.path) {
                loadError = null
                val cacheKey = "${Integer.toHexString(queue.archiveFile.absolutePath.hashCode())}_${Integer.toHexString(entry.path.hashCode())}"
                val previewDir = File(repository.storage.previewCacheDir, "apv_$cacheKey")
                val res = archiveService.extractEntry(queue.archiveFile, entry.path, previewDir, queue.password)
                res.onSuccess { file ->
                    extractedFile = file
                    val decoded = withContext(Dispatchers.IO) {
                        decodeDownsampled(file, maxDim = 2048)
                    }
                    if (decoded != null) {
                        bitmap = decoded
                    } else {
                        loadError = "Unable to decode ${entry.name}"
                    }
                }.onFailure { err ->
                    loadError = err.message ?: "Unable to extract ${entry.name}"
                }
            }

            DisposableEffect(entry.path) {
                onDispose {
                    val toRecycle = bitmap
                    bitmap = null
                    toRecycle?.recycle()
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(entry.path) {
                        detectTapGestures(
                            onTap = { showChrome = !showChrome },
                            onDoubleTap = {
                                if (scale > 1.2f) {
                                    scale = 1f; offsetX = 0f; offsetY = 0f
                                } else {
                                    scale = 2.5f
                                }
                            }
                        )
                    }
                    .pointerInput(entry.path) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.count { it.pressed }
                                if (pressed >= 2 || scale > 1.05f) {
                                    val zoomChange = event.calculateZoom()
                                    val panChange = event.calculatePan()
                                    if (zoomChange != 1f || (scale > 1.05f && panChange != Offset.Zero)) {
                                        val next = (scale * zoomChange).coerceIn(1f, 4f)
                                        scale = next
                                        if (next > 1.05f) {
                                            offsetX += panChange.x
                                            offsetY += panChange.y
                                        } else {
                                            offsetX = 0f
                                            offsetY = 0f
                                        }
                                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                                    }
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                val bmp = bitmap
                when {
                    bmp != null -> Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = entry.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offsetX,
                                translationY = offsetY
                            )
                    )
                    loadError != null -> Text(
                        text = loadError!!,
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(24.dp)
                    )
                    else -> CircularProgressIndicator(color = Color.White)
                }
            }
        }

        AnimatedVisibility(
            visible = showChrome,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.55f))
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentEntry?.name.orEmpty(),
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${pagerState.currentPage + 1} / ${queue.entries.size} · ${queue.archiveName}",
                        color = Color.White.copy(alpha = 0.78f),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = {
                    val entry = currentEntry ?: return@IconButton
                    scope.launch {
                        val cacheKey = "${Integer.toHexString(queue.archiveFile.absolutePath.hashCode())}_${Integer.toHexString(entry.path.hashCode())}"
                        val previewDir = File(repository.storage.previewCacheDir, "apv_$cacheKey")
                        archiveService.extractEntry(queue.archiveFile, entry.path, previewDir, queue.password)
                            .onSuccess { file ->
                                val mime = FileTypeResolver.resolveMimeType(entry.name)
                                runCatching {
                                    context.startActivity(repository.storage.buildShareIntent(file, mime, entry.name))
                                }
                            }
                    }
                }) {
                    Icon(Icons.Rounded.Share, "Share", tint = Color.White)
                }
            }
        }
    }
}

private fun decodeDownsampled(file: File, maxDim: Int): Bitmap? {
    if (!file.exists()) return null
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
            sample *= 2
        }
        BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample }
        )
    }.getOrNull()
}
