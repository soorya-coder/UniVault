package com.univault.app.ui.privatevault

import android.app.Activity
import android.graphics.Bitmap
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Lock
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.univault.app.data.privatevault.PrivateVaultMediaType
import com.univault.app.data.privatevault.PrivateVaultRepository

/**
 * Full-screen swipeable encrypted photo viewer.
 * Decrypts strictly in memory, downsamples to avoid OOM, applies EXIF orientation, and keeps FLAG_SECURE active.
 */
@Composable
fun PrivateVaultPhotoViewerScreen(
    repository: PrivateVaultRepository,
    initialItemId: String,
    onBack: () -> Unit
) {
    val isUnlocked by repository.isUnlocked.collectAsStateWithLifecycle()
    val allItems by repository.items.collectAsStateWithLifecycle()
    val photos = remember(allItems) { allItems.filter { it.mediaType == PrivateVaultMediaType.PHOTO } }

    LaunchedEffect(isUnlocked) {
        if (!isUnlocked) onBack()
    }

    if (!isUnlocked || photos.isEmpty()) return

    val initialIdx = remember(photos, initialItemId) {
        photos.indexOfFirst { it.id == initialItemId }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = initialIdx, pageCount = { photos.size })
    var isCurrentPageZoomed by remember { mutableStateOf(false) }

    LaunchedEffect(pagerState.currentPage) {
        isCurrentPageZoomed = false
    }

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
            val item = photos[page]
            var bitmap by remember(item.id) { mutableStateOf<Bitmap?>(null) }
            var scale by remember(item.id) { mutableFloatStateOf(1f) }
            var offsetX by remember(item.id) { mutableFloatStateOf(0f) }
            var offsetY by remember(item.id) { mutableFloatStateOf(0f) }

            LaunchedEffect(scale, pagerState.currentPage, page) {
                if (pagerState.currentPage == page) {
                    isCurrentPageZoomed = scale > 1.05f
                }
            }

            LaunchedEffect(item.id) {
                bitmap = repository.decodePhotoInMemory(item, maxDimPx = 2048)
            }

            DisposableEffect(item.id) {
                onDispose {
                    val toRecycle = bitmap
                    bitmap = null
                    toRecycle?.recycle()
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(item.id) {
                        detectTapGestures(onDoubleTap = {
                            if (scale > 1.2f) {
                                scale = 1f; offsetX = 0f; offsetY = 0f
                            } else {
                                scale = 2.5f
                            }
                        })
                    }
                    .pointerInput(item.id) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount >= 2 || scale > 1.05f) {
                                    val zoomChange = event.calculateZoom()
                                    val panChange = event.calculatePan()
                                    if (zoomChange != 1f || (scale > 1.05f && panChange != androidx.compose.ui.geometry.Offset.Zero)) {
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
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = item.originalName,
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
                } else {
                    CircularProgressIndicator(color = Color.White)
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White)
            }
            Text(
                text = "${pagerState.currentPage + 1} / ${photos.size} · ${photos.getOrNull(pagerState.currentPage)?.originalName.orEmpty()}",
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = {
                repository.lockVault()
                onBack()
            }) {
                Icon(Icons.Rounded.Lock, "Lock", tint = Color.White)
            }
        }
    }
}
