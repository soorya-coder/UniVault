package com.univault.app.ui.photos

import android.app.Activity
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.univault.app.data.local.db.MediaItemEntity
import com.univault.app.data.media.MediaRepository
import com.univault.app.data.player.MediaSessionHolder
import com.univault.app.domain.util.FileTypeResolver
import com.univault.app.ui.components.formatTimestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoViewerScreen(
    mediaRepository: MediaRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val queue by MediaSessionHolder.photoQueue.collectAsStateWithLifecycle()
    val startIndex by MediaSessionHolder.currentPhotoIndex.collectAsStateWithLifecycle()

    if (queue.isEmpty()) {
        onBack()
        return
    }

    val pagerState = rememberPagerState(
        initialPage = startIndex.coerceIn(0, queue.lastIndex),
        pageCount = { queue.size }
    )
    val filmstripState = rememberLazyListState()

    var showChrome by remember { mutableStateOf(true) }
    var rotationDegrees by remember(pagerState.currentPage) { mutableFloatStateOf(0f) }
    var currentMeta by remember { mutableStateOf<MediaItemEntity?>(null) }
    var showInfoSheet by remember { mutableStateOf(false) }

    val currentUriStr = queue.getOrNull(pagerState.currentPage) ?: queue.first()
    val currentUri = remember(currentUriStr) { Uri.parse(currentUriStr) }

    LaunchedEffect(currentUriStr) {
        currentMeta = mediaRepository.getByUri(currentUriStr)
        if (queue.size > 1) {
            filmstripState.animateScrollToItem(pagerState.currentPage.coerceAtLeast(0))
        }
    }

    val deleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            scope.launch {
                mediaRepository.markUnavailable(currentUriStr)
                snackbarHostState.showSnackbar("Photo deleted")
                onBack()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val uri = remember(queue[page]) { Uri.parse(queue[page]) }
            var scale by remember(page) { mutableFloatStateOf(1f) }
            var offsetX by remember(page) { mutableFloatStateOf(0f) }
            var offsetY by remember(page) { mutableFloatStateOf(0f) }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(page) {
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
                    .pointerInput(page, scale) {
                        if (scale > 1f) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val next = (scale * zoom).coerceIn(1f, 5f)
                                scale = next
                                if (next > 1f) {
                                    offsetX += pan.x
                                    offsetY += pan.y
                                } else {
                                    offsetX = 0f; offsetY = 0f
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(uri)
                        .crossfade(true)
                        .build(),
                    contentDescription = currentMeta?.displayName ?: "Photo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offsetX,
                            translationY = offsetY,
                            rotationZ = if (page == pagerState.currentPage) rotationDegrees else 0f
                        )
                )
            }
        }

        // Top Bar overlay
        AnimatedVisibility(
            visible = showChrome,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)))
                    .padding(horizontal = 6.dp, vertical = 12.dp)
                    .padding(top = 24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentMeta?.displayName ?: currentUri.lastPathSegment?.substringAfterLast('/') ?: "Image",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${pagerState.currentPage + 1} / ${queue.size}" +
                            (currentMeta?.let { " · ${FileTypeResolver.formatSize(it.sizeBytes)}" } ?: ""),
                        color = Color.White.copy(alpha = 0.75f),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                IconButton(onClick = { rotationDegrees = (rotationDegrees + 90f) % 360f }) {
                    Icon(Icons.AutoMirrored.Rounded.RotateRight, "Rotate", tint = Color.White)
                }
                IconButton(onClick = { showInfoSheet = true }) {
                    Icon(Icons.Rounded.Info, "Info", tint = Color.White)
                }
            }
        }

        // Bottom Filmstrip + Action Bar
        AnimatedVisibility(
            visible = showChrome,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
                    .padding(bottom = 18.dp, top = 16.dp)
            ) {
                if (queue.size > 1) {
                    LazyRow(
                        state = filmstripState,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(bottom = 10.dp)
                    ) {
                        itemsIndexed(queue) { idx, uriStr ->
                            val isCurrent = idx == pagerState.currentPage
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(Uri.parse(uriStr))
                                    .size(120)
                                    .build(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(if (isCurrent) 52.dp else 44.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .then(
                                        if (isCurrent) Modifier.border(2.dp, Color.White, RoundedCornerShape(8.dp))
                                        else Modifier
                                    )
                                    .clickable {
                                        scope.launch { pagerState.animateScrollToPage(idx) }
                                    }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    ViewerIconAction(Icons.Rounded.Share, "Share") {
                        runCatching {
                            context.startActivity(
                                mediaRepository.buildShareUriIntent(
                                    currentUri,
                                    currentMeta?.mimeType ?: "image/*",
                                    currentMeta?.displayName ?: "Image"
                                )
                            )
                        }
                    }
                    ViewerIconAction(
                        if (currentMeta?.isFavorite == true) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        "Favorite",
                        tint = if (currentMeta?.isFavorite == true) Color(0xFFEF4444) else Color.White
                    ) {
                        scope.launch {
                            val fav = currentMeta?.isFavorite ?: false
                            mediaRepository.toggleFavorite(currentUriStr, fav)
                            currentMeta = currentMeta?.copy(isFavorite = !fav)
                        }
                    }
                    ViewerIconAction(Icons.Rounded.Wallpaper, "Wallpaper") {
                        runCatching {
                            context.startActivity(
                                mediaRepository.buildSetWallpaperIntent(currentUri, currentMeta?.mimeType ?: "image/*")
                            )
                        }.onFailure {
                            scope.launch { snackbarHostState.showSnackbar("No wallpaper handler available") }
                        }
                    }
                    ViewerIconAction(Icons.AutoMirrored.Rounded.OpenInNew, "Open With") {
                        runCatching {
                            context.startActivity(
                                mediaRepository.buildOpenWithUriIntent(currentUri, currentMeta?.mimeType ?: "image/*")
                            )
                        }
                    }
                    ViewerIconAction(Icons.Rounded.Delete, "Delete") {
                        scope.launch {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && currentUriStr.contains("media")) {
                                runCatching {
                                    val sender = MediaStore.createDeleteRequest(
                                        context.contentResolver,
                                        listOf(currentUri)
                                    ).intentSender
                                    deleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
                                }.onFailure {
                                    val ok = mediaRepository.deleteMediaDirectly(currentUri)
                                    if (ok) onBack() else snackbarHostState.showSnackbar("Delete permission denied")
                                }
                            } else {
                                val ok = mediaRepository.deleteMediaDirectly(currentUri)
                                if (ok) onBack() else snackbarHostState.showSnackbar("Delete not permitted for this file")
                            }
                        }
                    }
                }
            }
        }

        SnackbarHost(snackbarHostState, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 90.dp))
    }

    if (showInfoSheet) {
        PhotoExifInfoSheet(
            uri = currentUri,
            meta = currentMeta,
            onDismiss = { showInfoSheet = false }
        )
    }
}

@Composable
private fun ViewerIconAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.height(2.dp))
        Text(label, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelSmall)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhotoExifInfoSheet(
    uri: Uri,
    meta: MediaItemEntity?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var exifDetails by remember(uri) { mutableStateOf<List<Pair<String, String>>>(emptyList()) }

    LaunchedEffect(uri) {
        withContext(Dispatchers.IO) {
            val out = mutableListOf<Pair<String, String>>()
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { ins ->
                    val exif = ExifInterface(ins)
                    exif.getAttribute(ExifInterface.TAG_MAKE)?.let { make ->
                        val model = exif.getAttribute(ExifInterface.TAG_MODEL) ?: ""
                        out.add("Camera" to "$make $model".trim())
                    }
                    exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)?.let { out.add("Captured" to it) }
                    exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { out.add("Aperture" to "f/$it") }
                    exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS)?.let { out.add("ISO" to it) }
                }
            }
            exifDetails = out
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text(meta?.displayName ?: "Image Details", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(12.dp))
            if (meta != null) {
                if (meta.width > 0 && meta.height > 0) InfoLine("Resolution", "${meta.width} × ${meta.height}")
                InfoLine("File Size", FileTypeResolver.formatSize(meta.sizeBytes))
                InfoLine("MIME Type", meta.mimeType)
                InfoLine("Folder / Album", meta.relativePath.ifBlank { meta.bucketName })
                InfoLine("Modified", formatTimestamp(meta.dateModified))
                InfoLine("Source", meta.sourceType)
            }
            exifDetails.forEach { (k, v) -> InfoLine(k, v) }
            InfoLine("URI", uri.toString())
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.width(12.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
