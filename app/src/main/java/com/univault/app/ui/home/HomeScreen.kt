package com.univault.app.ui.home

import android.net.Uri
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.univault.app.data.media.MediaRepository
import com.univault.app.data.player.MediaSessionHolder
import com.univault.app.data.player.PlayableMedia
import com.univault.app.data.repository.VaultRepository
import com.univault.app.domain.model.FileCategory
import com.univault.app.domain.model.FileItem
import com.univault.app.domain.model.FolderItem
import com.univault.app.domain.model.StorageStats
import com.univault.app.domain.util.FileTypeResolver
import com.univault.app.ui.components.FileIconBadge
import com.univault.app.ui.components.FolderIconBadge
import com.univault.app.ui.components.StorageUsageCard
import com.univault.app.ui.components.categoryColor
import com.univault.app.ui.components.categoryIcon
import com.univault.app.ui.components.formatTimestamp
import com.univault.app.ui.video.formatDuration

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    repository: VaultRepository,
    mediaRepository: MediaRepository,
    onOpenSearch: () -> Unit,
    onOpenFile: (Long) -> Unit,
    onOpenFolder: (Long?) -> Unit,
    onOpenCategory: (FileCategory) -> Unit,
    onOpenPhotos: () -> Unit,
    onOpenVideos: () -> Unit,
    onOpenPhotoViewer: () -> Unit,
    onOpenVideoPlayer: () -> Unit,
    onImportPicker: () -> Unit,
    onOpenMore: () -> Unit = {}
) {
    val context = LocalContext.current
    val stats by repository.observeStorageStats().collectAsStateWithLifecycle(
        initialValue = StorageStats(0, 0, 0, 0, 0, emptyMap(), 0)
    )
    val recentFiles by repository.observeRecentFiles(8).collectAsStateWithLifecycle(initialValue = emptyList())
    val favorites by repository.observeFavorites().collectAsStateWithLifecycle(initialValue = emptyList())
    val recentlyImported by repository.observeRecentlyImported(8).collectAsStateWithLifecycle(initialValue = emptyList())
    val recentFolders by repository.observeRecentFolders(6).collectAsStateWithLifecycle(initialValue = emptyList())
    val allFiles by repository.observeAllFiles().collectAsStateWithLifecycle(initialValue = emptyList())

    val continueWatching by mediaRepository.observeContinueWatching(8).collectAsStateWithLifecycle(initialValue = emptyList())
    val recentPhotos by mediaRepository.observeImages().collectAsStateWithLifecycle(initialValue = emptyList())

    val categoryCounts = allFiles.groupingBy { it.category }.eachCount()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("UniVault", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            "Files · Docs · Music · Gallery · Video",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onImportPicker) {
                        Icon(Icons.Rounded.Add, contentDescription = "Import file")
                    }
                    IconButton(onClick = onOpenMore) {
                        Icon(androidx.compose.material.icons.Icons.Rounded.Settings, contentDescription = "More & Settings")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onOpenSearch() },
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            "Search files, folders, media...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                StorageUsageCard(
                    stats = stats,
                    modifier = Modifier.padding(horizontal = 16.dp),
                    onClick = { onOpenFolder(null) }
                )
            }

            if (continueWatching.isNotEmpty()) {
                item {
                    SectionHeader("Continue Watching", actionText = "Videos", onAction = onOpenVideos)
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(continueWatching, key = { _, v -> v.uriString }) { idx, video ->
                            val frac = if (video.durationMs > 0L) (video.playbackPositionMs.toFloat() / video.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                            Card(
                                modifier = Modifier
                                    .width(184.dp)
                                    .clickable {
                                        MediaSessionHolder.setVideoQueue(
                                            continueWatching.map {
                                                PlayableMedia(it.uriString, it.displayName, it.mimeType, it.durationMs, it.sizeBytes, it.width, it.height)
                                            },
                                            idx
                                        )
                                        onOpenVideoPlayer()
                                    },
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                            ) {
                                Column {
                                    Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(context).data(Uri.parse(video.uriString)).size(360).build(),
                                            contentDescription = video.displayName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Icon(Icons.Rounded.PlayCircle, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.align(Alignment.Center).size(34.dp))
                                        if (video.durationMs > 0L) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(6.dp)
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(Color.Black.copy(alpha = 0.75f))
                                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                                            ) {
                                                Text(formatDuration(video.durationMs), color = Color.White, style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                        LinearProgressIndicator(
                                            progress = { frac },
                                            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp)
                                        )
                                    }
                                    Text(
                                        video.displayName,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (recentPhotos.isNotEmpty()) {
                item {
                    SectionHeader("Recent Photos", actionText = "Gallery", onAction = onOpenPhotos)
                    Spacer(modifier = Modifier.height(10.dp))
                    val previewPhotos = recentPhotos.take(12)
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(previewPhotos, key = { _, p -> p.uriString }) { idx, photo ->
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(Uri.parse(photo.uriString))
                                    .size(220)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = photo.displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(92.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        MediaSessionHolder.setPhotoQueue(previewPhotos.map { it.uriString }, idx)
                                        onOpenPhotoViewer()
                                    }
                            )
                        }
                    }
                }
            }

            item {
                SectionHeader("Quick Categories")
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(FileCategory.entries) { cat ->
                        val c = categoryColor(cat)
                        val count = categoryCounts[cat] ?: 0
                        Card(
                            modifier = Modifier
                                .width(112.dp)
                                .clickable { onOpenCategory(cat) },
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = c.copy(alpha = 0.11f))
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Icon(categoryIcon(cat), contentDescription = null, tint = c, modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(cat.displayName, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("$count files", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            if (recentFolders.isNotEmpty()) {
                item {
                    SectionHeader("Frequently Accessed Folders", actionText = "See all", onAction = { onOpenFolder(null) })
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(recentFolders, key = { it.id }) { folder ->
                            FolderChipCard(folder = folder, onClick = { onOpenFolder(folder.id) })
                        }
                    }
                }
            }

            if (recentFiles.isNotEmpty()) {
                item {
                    SectionHeader("Recently Opened")
                    Spacer(modifier = Modifier.height(6.dp))
                }
                items(recentFiles.take(5), key = { "rec_${it.id}" }) { file ->
                    CompactFileRow(file = file, onClick = { onOpenFile(file.id) })
                }
            }

            if (favorites.isNotEmpty()) {
                item {
                    SectionHeader("Starred Files")
                    Spacer(modifier = Modifier.height(6.dp))
                }
                items(favorites.take(4), key = { "fav_${it.id}" }) { file ->
                    CompactFileRow(file = file, onClick = { onOpenFile(file.id) }, showFavoriteBadge = true)
                }
            }

            if (recentlyImported.isNotEmpty()) {
                item {
                    SectionHeader("Recently Imported")
                    Spacer(modifier = Modifier.height(6.dp))
                }
                items(recentlyImported.take(5), key = { "imp_${it.id}" }) { file ->
                    CompactFileRow(file = file, onClick = { onOpenFile(file.id) })
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    actionText: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (actionText != null && onAction != null) {
            Text(
                actionText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { onAction() }
            )
        }
    }
}

@Composable
private fun FolderChipCard(folder: FolderItem, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .width(148.dp)
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FolderIconBadge(folder.colorHex, folder.iconKey, 36.dp)
            Spacer(modifier = Modifier.width(10.dp))
            Text(folder.name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun CompactFileRow(
    file: FileItem,
    onClick: () -> Unit,
    showFavoriteBadge: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FileIconBadge(file.category, file.extension, 42.dp)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(file.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${FileTypeResolver.formatSize(file.sizeBytes)} · ${formatTimestamp(file.modifiedAt)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        if (showFavoriteBadge || file.isFavorite) {
            Icon(Icons.Rounded.Favorite, contentDescription = "Favorite", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
        }
    }
}
