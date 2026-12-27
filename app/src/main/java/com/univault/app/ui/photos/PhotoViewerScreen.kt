package com.univault.app.ui.photos

import android.app.Activity
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import com.univault.app.data.local.db.MediaItemEntity
import com.univault.app.data.media.MediaRepository
import com.univault.app.data.ocr.OnDeviceOcrHelper
import com.univault.app.data.player.MediaSessionHolder
import com.univault.app.domain.util.FileTypeResolver
import com.univault.app.ui.components.ExtractedTextSheet
import com.univault.app.ui.components.formatTimestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Full-screen iOS Photos-inspired image viewer:
 * - HorizontalPager with stable keys & adjacent Coil preloading
 * - Pinch-to-zoom at ANY scale (including 1x) + animated double-tap zoom
 * - Clamped panning when zoomed (automatically disables pager scroll while zoomed!)
 * - Vertical swipe-down to dismiss smoothly when at default scale
 * - Pure black immersive mode (hides system bars) + auto-hiding controls
 * - Synchronized thumbnail filmstrip
 * - Confirmation dialog on delete, EXIF details sheet with Copy Filename & Share
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoViewerScreen(
    mediaRepository: MediaRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val view = LocalView.current
    val clipboard = LocalClipboardManager.current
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
    var lastInteraction by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var currentMeta by remember { mutableStateOf<MediaItemEntity?>(null) }
    var showInfoSheet by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showOcrSheet by remember { mutableStateOf(false) }
    var ocrLoading by remember { mutableStateOf(false) }
    var ocrText by remember { mutableStateOf<String?>(null) }
    var ocrError by remember { mutableStateOf<String?>(null) }
    var currentPageZoomed by remember { mutableStateOf(false) }
    var rotationDegrees by remember { mutableFloatStateOf(0f) }

    // Interactive vertical swipe-to-dismiss state (only active when scale == 1f)
    val dismissOffsetY = remember { Animatable(0f) }
    val bgAlpha = (1f - (abs(dismissOffsetY.value) / 650f)).coerceIn(0f, 1f)

    val currentUriStr = queue.getOrNull(pagerState.currentPage) ?: queue.first()
    val currentUri = remember(currentUriStr) { Uri.parse(currentUriStr) }

    // Immersive full-screen system bars handling
    DisposableEffect(Unit) {
        val insets = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        insets?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            insets?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Load metadata, reset page-level rotation, preload adjacent photos, sync filmstrip
    LaunchedEffect(pagerState.currentPage, queue) {
        rotationDegrees = 0f
        currentPageZoomed = false
        currentMeta = mediaRepository.getByUri(currentUriStr)

        if (queue.size > 1) {
            filmstripState.animateScrollToItem(pagerState.currentPage.coerceAtLeast(0))
        }

        // Preload adjacent images for instant zero-lag swiping
        val loader = context.imageLoader
        listOf(-1, 1, 2).forEach { offset ->
            val targetIdx = pagerState.currentPage + offset
            if (targetIdx in queue.indices) {
                loader.enqueue(
                    ImageRequest.Builder(context)
                        .data(Uri.parse(queue[targetIdx]))
                        .build()
                )
            }
        }
    }

    // Idle auto-hide controls after 4 seconds
    LaunchedEffect(showChrome, lastInteraction, showInfoSheet, showMoreMenu, showDeleteConfirm) {
        if (showChrome && !showInfoSheet && !showMoreMenu && !showDeleteConfirm) {
            delay(4000L)
            showChrome = false
        }
    }

    val deleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            scope.launch {
                mediaRepository.markUnavailable(currentUriStr)
                val updated = queue.filterNot { it == currentUriStr }
                if (updated.isEmpty()) {
                    onBack()
                } else {
                    val nextIdx = pagerState.currentPage.coerceAtMost(updated.lastIndex)
                    MediaSessionHolder.setPhotoQueue(updated, nextIdx)
                    snackbarHostState.showSnackbar("Photo deleted")
                }
            }
        }
    }

    val favScale by animateFloatAsState(
        targetValue = if (currentMeta?.isFavorite == true) 1.18f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "favBounce"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = bgAlpha))
    ) {
        HorizontalPager(
            state = pagerState,
            key = { index -> queue[index] },
            beyondViewportPageCount = 1,
            // CRITICAL: Disable pager swipe when image is zoomed so horizontal drag pans the photo!
            userScrollEnabled = !currentPageZoomed,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = dismissOffsetY.value
                    val s = (1f - (abs(dismissOffsetY.value) / 2200f)).coerceIn(0.75f, 1f)
                    scaleX = s
                    scaleY = s
                }
        ) { page ->
            val uri = remember(queue[page]) { Uri.parse(queue[page]) }
            val isCurrent = page == pagerState.currentPage

            var boxSize by remember { mutableStateOf(IntSize.Zero) }
            val scaleAnim = remember(page) { Animatable(1f) }
            var offsetX by remember(page) { mutableFloatStateOf(0f) }
            var offsetY by remember(page) { mutableFloatStateOf(0f) }

            // Reset zoom when leaving page
            LaunchedEffect(isCurrent) {
                if (!isCurrent && scaleAnim.value != 1f) {
                    scaleAnim.snapTo(1f)
                    offsetX = 0f
                    offsetY = 0f
                }
            }

            // Notify parent pager whether current page is zoomed
            LaunchedEffect(scaleAnim.value, isCurrent) {
                if (isCurrent) {
                    currentPageZoomed = scaleAnim.value > 1.03f
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { boxSize = it }
                    .pointerInput(page) {
                        detectTapGestures(
                            onTap = {
                                showChrome = !showChrome
                                lastInteraction = System.currentTimeMillis()
                            },
                            onDoubleTap = {
                                scope.launch {
                                    if (scaleAnim.value > 1.2f) {
                                        scaleAnim.animateTo(1f, spring(stiffness = Spring.StiffnessMediumLow))
                                        offsetX = 0f
                                        offsetY = 0f
                                        currentPageZoomed = false
                                    } else {
                                        scaleAnim.animateTo(2.5f, spring(stiffness = Spring.StiffnessMediumLow))
                                        currentPageZoomed = true
                                    }
                                    lastInteraction = System.currentTimeMillis()
                                }
                            }
                        )
                    }
                    .pointerInput(page) {
                        // Unified multi-touch pinch-to-zoom (works at 1x!), pan when zoomed, and vertical dismiss when 1x!
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            var isDismissing = false
                            var totalDragY = 0f
                            do {
                                val event = awaitPointerEvent()
                                val pointerCount = event.changes.size
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()

                                if (pointerCount >= 2 || scaleAnim.value > 1.03f) {
                                    // Pinch zoom or zoomed panning
                                    val newScale = (scaleAnim.value * zoomChange).coerceIn(1f, 5f)
                                    scope.launch { scaleAnim.snapTo(newScale) }
                                    currentPageZoomed = newScale > 1.03f
                                    if (newScale > 1.03f) {
                                        val maxX = (boxSize.width * (newScale - 1f)) / 2f
                                        val maxY = (boxSize.height * (newScale - 1f)) / 2f
                                        offsetX = (offsetX + panChange.x).coerceIn(-maxX, maxX)
                                        offsetY = (offsetY + panChange.y).coerceIn(-maxY, maxY)
                                    } else {
                                        offsetX = 0f
                                        offsetY = 0f
                                    }
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                } else if (pointerCount == 1) {
                                    // Unzoomed single-finger: only capture clear downward vertical drag for dismiss
                                    if (!isDismissing && panChange.y > 6f && abs(panChange.y) > abs(panChange.x) * 1.4f) {
                                        isDismissing = true
                                    }
                                    if (isDismissing) {
                                        totalDragY += panChange.y
                                        scope.launch { dismissOffsetY.snapTo(totalDragY.coerceAtLeast(0f)) }
                                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                                    }
                                }
                            } while (event.changes.any { it.pressed })

                            if (isDismissing) {
                                if (totalDragY > 180f) {
                                    onBack()
                                } else {
                                    scope.launch { dismissOffsetY.animateTo(0f, spring()) }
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
                        .graphicsLayer {
                            scaleX = scaleAnim.value
                            scaleY = scaleAnim.value
                            translationX = offsetX
                            translationY = offsetY
                            rotationZ = if (isCurrent) rotationDegrees else 0f
                        }
                )
            }
        }

        // Top Bar overlay (iOS Photos style)
        AnimatedVisibility(
            visible = showChrome && dismissOffsetY.value == 0f,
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
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Close", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentMeta?.displayName ?: currentUri.lastPathSegment?.substringAfterLast('/') ?: "Photo",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${pagerState.currentPage + 1} of ${queue.size}",
                        color = Color.White.copy(alpha = 0.78f),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                IconButton(onClick = {
                    lastInteraction = System.currentTimeMillis()
                    showOcrSheet = true
                    ocrLoading = true
                    ocrError = null
                    ocrText = null
                    scope.launch {
                        OnDeviceOcrHelper.extractTextFromUri(context, currentUri)
                            .onSuccess { ocrText = it }
                            .onFailure { ocrError = it.message ?: "Text recognition failed" }
                        ocrLoading = false
                    }
                }) {
                    Icon(Icons.Rounded.TextFields, "Select & Copy Text", tint = Color.White)
                }
                IconButton(onClick = {
                    rotationDegrees = (rotationDegrees + 90f) % 360f
                    lastInteraction = System.currentTimeMillis()
                }) {
                    Icon(Icons.AutoMirrored.Rounded.RotateRight, "Rotate", tint = Color.White)
                }
                Box {
                    IconButton(onClick = { showMoreMenu = true }) {
                        Icon(Icons.Rounded.MoreVert, "More actions", tint = Color.White)
                    }
                    DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Copy Filename") },
                            leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                            onClick = {
                                showMoreMenu = false
                                val name = currentMeta?.displayName ?: currentUri.lastPathSegment ?: "image"
                                clipboard.setText(AnnotatedString(name))
                                scope.launch { snackbarHostState.showSnackbar("Copied: $name") }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Set as Wallpaper") },
                            leadingIcon = { Icon(Icons.Rounded.Wallpaper, null) },
                            onClick = {
                                showMoreMenu = false
                                runCatching {
                                    context.startActivity(mediaRepository.buildSetWallpaperIntent(currentUri, currentMeta?.mimeType ?: "image/*"))
                                }.onFailure {
                                    scope.launch { snackbarHostState.showSnackbar("No wallpaper app available") }
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Open With...") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                            onClick = {
                                showMoreMenu = false
                                runCatching {
                                    context.startActivity(mediaRepository.buildOpenWithUriIntent(currentUri, currentMeta?.mimeType ?: "image/*"))
                                }
                            }
                        )
                    }
                }
            }
        }

        // Bottom Thumbnail Filmstrip + Action Bar (iOS Photos style)
        AnimatedVisibility(
            visible = showChrome && dismissOffsetY.value == 0f,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))))
                    .padding(bottom = 20.dp, top = 16.dp)
            ) {
                if (queue.size > 1) {
                    LazyRow(
                        state = filmstripState,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 12.dp)
                    ) {
                        itemsIndexed(queue, key = { _, u -> u }) { idx, uriStr ->
                            val isCurrent = idx == pagerState.currentPage
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(Uri.parse(uriStr))
                                    .size(110)
                                    .build(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .height(if (isCurrent) 52.dp else 40.dp)
                                    .width(if (isCurrent) 48.dp else 34.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .then(
                                        if (isCurrent) Modifier.border(2.dp, Color.White, RoundedCornerShape(6.dp))
                                        else Modifier
                                    )
                                    .clickable {
                                        lastInteraction = System.currentTimeMillis()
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
                        lastInteraction = System.currentTimeMillis()
                        runCatching {
                            context.startActivity(
                                mediaRepository.buildShareUriIntent(
                                    currentUri,
                                    currentMeta?.mimeType ?: "image/*",
                                    currentMeta?.displayName ?: "Photo"
                                )
                            )
                        }
                    }
                    ViewerIconAction(
                        if (currentMeta?.isFavorite == true) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        "Favorite",
                        tint = if (currentMeta?.isFavorite == true) Color(0xFFFF453A) else Color.White,
                        iconScale = favScale
                    ) {
                        lastInteraction = System.currentTimeMillis()
                        scope.launch {
                            val fav = currentMeta?.isFavorite ?: false
                            mediaRepository.toggleFavorite(currentUriStr, fav)
                            currentMeta = currentMeta?.copy(isFavorite = !fav)
                        }
                    }
                    ViewerIconAction(Icons.Rounded.Info, "Info") {
                        lastInteraction = System.currentTimeMillis()
                        showInfoSheet = true
                    }
                    ViewerIconAction(Icons.Rounded.Delete, "Delete") {
                        lastInteraction = System.currentTimeMillis()
                        showDeleteConfirm = true
                    }
                    ViewerIconAction(Icons.Rounded.MoreVert, "More") {
                        lastInteraction = System.currentTimeMillis()
                        showMoreMenu = true
                    }
                }
            }
        }

        SnackbarHost(snackbarHostState, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 110.dp))
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Photo?") },
            text = { Text("Are you sure you want to delete \"${currentMeta?.displayName ?: "this photo"}\"?") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showDeleteConfirm = false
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
                                    if (ok) {
                                        val updated = queue.filterNot { it == currentUriStr }
                                        if (updated.isEmpty()) onBack()
                                        else MediaSessionHolder.setPhotoQueue(updated, pagerState.currentPage.coerceAtMost(updated.lastIndex))
                                    } else snackbarHostState.showSnackbar("Delete permission denied")
                                }
                            } else {
                                val ok = mediaRepository.deleteMediaDirectly(currentUri)
                                if (ok) {
                                    val updated = queue.filterNot { it == currentUriStr }
                                    if (updated.isEmpty()) onBack()
                                    else MediaSessionHolder.setPhotoQueue(updated, pagerState.currentPage.coerceAtMost(updated.lastIndex))
                                } else snackbarHostState.showSnackbar("Delete not permitted for this file")
                            }
                        }
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showInfoSheet) {
        PhotoExifInfoSheet(
            uri = currentUri,
            meta = currentMeta,
            onCopyName = { name ->
                clipboard.setText(AnnotatedString(name))
                scope.launch { snackbarHostState.showSnackbar("Copied filename") }
            },
            onShare = {
                showInfoSheet = false
                runCatching {
                    context.startActivity(
                        mediaRepository.buildShareUriIntent(currentUri, currentMeta?.mimeType ?: "image/*", currentMeta?.displayName ?: "Photo")
                    )
                }
            },
            onDismiss = { showInfoSheet = false }
        )
    }

    if (showOcrSheet) {
        ExtractedTextSheet(
            title = "Text from Image",
            isLoading = ocrLoading,
            extractedText = ocrText,
            errorText = ocrError,
            onCopied = {
                showOcrSheet = false
                scope.launch { snackbarHostState.showSnackbar("Text copied to clipboard") }
            },
            onDismiss = { showOcrSheet = false }
        )
    }
}

@Composable
private fun ViewerIconAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = Color.White,
    iconScale: Float = 1f,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp).scale(iconScale))
        Spacer(modifier = Modifier.height(2.dp))
        Text(label, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelSmall)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhotoExifInfoSheet(
    uri: Uri,
    meta: MediaItemEntity?,
    onCopyName: (String) -> Unit,
    onShare: () -> Unit,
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
                    exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { out.add("ISO" to it) }
                }
            }
            exifDetails = out
        }
    }

    val displayName = meta?.displayName ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Photo"

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text(displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { onCopyName(displayName) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copy Name")
                }
                Button(onClick = onShare, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Share")
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            if (meta != null) {
                if (meta.width > 0 && meta.height > 0) {
                    InfoLine("Dimensions", "${meta.width} × ${meta.height}")
                    val mp = (meta.width.toLong() * meta.height.toLong()) / 1_000_000.0
                    InfoLine("Resolution", String.format(java.util.Locale.US, "%.1f MP", mp))
                }
                InfoLine("Format", meta.extension.uppercase().ifBlank { meta.mimeType })
                InfoLine("File Size", FileTypeResolver.formatSize(meta.sizeBytes))
                InfoLine("Date Modified", formatTimestamp(meta.dateModified))
                InfoLine("Location", meta.relativePath.ifBlank { meta.bucketName })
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
