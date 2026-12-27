package com.univault.app.ui.video

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.univault.app.data.local.db.MediaItemEntity
import com.univault.app.data.media.MediaAccessLevel
import com.univault.app.data.media.MediaIndexWorker
import com.univault.app.data.media.MediaPermissionHelper
import com.univault.app.data.media.MediaRepository
import com.univault.app.data.player.MediaSessionHolder
import com.univault.app.data.player.PlayableMedia
import com.univault.app.domain.util.FileTypeResolver
import com.univault.app.ui.components.EmptyStateView
import com.univault.app.ui.photos.PermissionBanner
import kotlinx.coroutines.launch

private enum class VideoTab(val label: String) {
    ALL("All"),
    CONTINUE("Continue"),
    RECENT("Recent"),
    ADDED("Newest"),
    LONGEST("Longest"),
    FOLDERS("Folders"),
    FAVORITES("Favorites")
}

private enum class VideoSort(val label: String) {
    DATE("Date"),
    DURATION("Duration"),
    SIZE("Size"),
    NAME("Name")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideosScreen(
    mediaRepository: MediaRepository,
    onOpenPlayer: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val allVideos by mediaRepository.observeVideos().collectAsStateWithLifecycle(initialValue = emptyList())
    val continueWatching by mediaRepository.observeContinueWatching().collectAsStateWithLifecycle(initialValue = emptyList())
    val recentlyPlayed by mediaRepository.observeRecentlyPlayedVideos().collectAsStateWithLifecycle(initialValue = emptyList())
    val longestVideos by mediaRepository.observeLongestVideos().collectAsStateWithLifecycle(initialValue = emptyList())
    val favVideos by mediaRepository.observeFavoriteVideos().collectAsStateWithLifecycle(initialValue = emptyList())

    var accessLevel by remember { mutableStateOf(MediaPermissionHelper.getVisualMediaAccess(context)) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(VideoSort.DATE) }
    var showSortMenu by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        accessLevel = MediaPermissionHelper.getVisualMediaAccess(context)
        if (accessLevel != MediaAccessLevel.DENIED) {
            MediaIndexWorker.enqueueScan(context, replace = true)
        }
    }

    LaunchedEffect(Unit) {
        accessLevel = MediaPermissionHelper.getVisualMediaAccess(context)
        if (accessLevel != MediaAccessLevel.DENIED && allVideos.isEmpty()) {
            MediaIndexWorker.enqueueScan(context)
        }
    }

    fun launchQueue(list: List<MediaItemEntity>, index: Int) {
        MediaSessionHolder.setVideoQueue(
            list.map {
                PlayableMedia(
                    uriString = it.uriString,
                    title = it.displayName,
                    mimeType = it.mimeType,
                    durationMs = it.durationMs,
                    sizeBytes = it.sizeBytes,
                    width = it.width,
                    height = it.height
                )
            },
            startIndex = index
        )
        onOpenPlayer()
    }

    fun applyFilterAndSort(source: List<MediaItemEntity>): List<MediaItemEntity> {
        val filtered = if (searchQuery.isBlank()) source
        else source.filter {
            it.displayName.contains(searchQuery, true) || it.bucketName.contains(searchQuery, true)
        }
        return when (sortMode) {
            VideoSort.DATE -> filtered.sortedByDescending { it.dateModified }
            VideoSort.DURATION -> filtered.sortedByDescending { it.durationMs }
            VideoSort.SIZE -> filtered.sortedByDescending { it.sizeBytes }
            VideoSort.NAME -> filtered.sortedBy { it.displayName.lowercase() }
        }
    }

    val tab = VideoTab.entries[selectedTab]

    Scaffold(
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(selectedFolder ?: "Videos", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (selectedFolder != null) {
                        IconButton(onClick = { selectedFolder = null }) {
                            Icon(Icons.Rounded.ArrowBack, "Back")
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showSearch = !showSearch; if (!showSearch) searchQuery = "" }) {
                        Icon(Icons.Rounded.Search, "Search videos")
                    }
                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(Icons.Rounded.Sort, "Sort")
                        }
                        DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                            VideoSort.entries.forEach { s ->
                                DropdownMenuItem(
                                    text = { Text("${s.label}${if (sortMode == s) " ✓" else ""}") },
                                    onClick = { sortMode = s; showSortMenu = false }
                                )
                            }
                        }
                    }
                    IconButton(onClick = { MediaIndexWorker.enqueueScan(context, replace = true) }) {
                        Icon(Icons.Rounded.Refresh, "Rescan videos")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (accessLevel != MediaAccessLevel.FULL) {
                PermissionBanner(
                    accessLevel = accessLevel,
                    onRequestPermission = { permLauncher.launch(MediaPermissionHelper.requiredMediaPermissions()) }
                )
            }
            if (showSearch) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search videos...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
            if (selectedFolder == null) {
                ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
                    VideoTab.entries.forEachIndexed { idx, t ->
                        Tab(selected = selectedTab == idx, onClick = { selectedTab = idx }, text = { Text(t.label) })
                    }
                }
            }

            if (accessLevel == MediaAccessLevel.DENIED && allVideos.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Rounded.VideoLibrary,
                    title = "Access your device videos",
                    subtitle = "Play MP4, MKV, MOV, WEBM, and more directly in UniVault's VLC-style Media3 player.",
                    actionLabel = "Grant Access",
                    onAction = { permLauncher.launch(MediaPermissionHelper.requiredMediaPermissions()) },
                    modifier = Modifier.weight(1f)
                )
            } else if (selectedFolder != null) {
                val folderVideos = remember(allVideos, selectedFolder, sortMode, searchQuery) {
                    applyFilterAndSort(allVideos.filter { it.bucketName == selectedFolder })
                }
                VideoList(folderVideos, onClickItem = { idx -> launchQueue(folderVideos, idx) }) { item ->
                    scope.launch { mediaRepository.toggleFavorite(item.uriString, item.isFavorite) }
                }
            } else if (tab == VideoTab.FOLDERS) {
                val folders = remember(allVideos) {
                    allVideos.groupBy { it.bucketName }.entries.sortedByDescending { it.value.size }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(folders) { _, (name, list) ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { selectedFolder = name },
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text("${list.size} videos · ${FileTypeResolver.formatSize(list.sumOf { it.sizeBytes })}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            } else {
                val list = remember(tab, allVideos, continueWatching, recentlyPlayed, longestVideos, favVideos, sortMode, searchQuery) {
                    when (tab) {
                        VideoTab.ALL -> applyFilterAndSort(allVideos)
                        VideoTab.CONTINUE -> continueWatching
                        VideoTab.RECENT -> recentlyPlayed
                        VideoTab.ADDED -> allVideos.sortedByDescending { it.dateAdded }
                        VideoTab.LONGEST -> longestVideos
                        VideoTab.FAVORITES -> favVideos
                        VideoTab.FOLDERS -> emptyList()
                    }
                }
                if (list.isEmpty()) {
                    EmptyStateView(
                        icon = Icons.Rounded.VideoLibrary,
                        title = "No videos here yet",
                        subtitle = if (tab == VideoTab.CONTINUE) "Videos you pause midway will show up here to resume." else "Pull or tap refresh to index device videos.",
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    VideoList(list, onClickItem = { idx -> launchQueue(list, idx) }) { item ->
                        scope.launch { mediaRepository.toggleFavorite(item.uriString, item.isFavorite) }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoList(
    videos: List<MediaItemEntity>,
    onClickItem: (Int) -> Unit,
    onToggleFavorite: (MediaItemEntity) -> Unit
) {
    val context = LocalContext.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        itemsIndexed(videos, key = { _, it -> it.uriString }) { idx, video ->
            val progress = if (video.durationMs > 0L && video.playbackPositionMs > 4000L) {
                (video.playbackPositionMs.toFloat() / video.durationMs.toFloat()).coerceIn(0f, 1f)
            } else 0f
            Card(
                modifier = Modifier.fillMaxWidth().clickable { onClickItem(idx) },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(126.dp)
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black)
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(Uri.parse(video.uriString))
                                .size(320)
                                .crossfade(true)
                                .build(),
                            contentDescription = video.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Icon(
                            Icons.Rounded.PlayCircle,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.align(Alignment.Center).size(28.dp)
                        )
                        if (video.durationMs > 0L) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(4.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color.Black.copy(alpha = 0.78f))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(formatDuration(video.durationMs), color = Color.White, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        if (progress > 0f) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = Color.White.copy(alpha = 0.3f)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(video.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(modifier = Modifier.height(4.dp))
                        val res = if (video.width > 0 && video.height > 0) "${video.width}×${video.height} · " else ""
                        Text(
                            "$res${FileTypeResolver.formatSize(video.sizeBytes)} · ${video.bucketName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onToggleFavorite(video) }) {
                        Icon(
                            if (video.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Favorite",
                            tint = if (video.isFavorite) Color(0xFFEF4444) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
