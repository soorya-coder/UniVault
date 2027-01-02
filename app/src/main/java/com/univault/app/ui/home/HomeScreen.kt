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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.univault.app.data.media.SafRepository
import com.univault.app.data.player.MediaSessionHolder
import com.univault.app.data.player.PlayableMedia
import com.univault.app.data.repository.VaultRepository
import com.univault.app.domain.model.FileCategory
import com.univault.app.domain.model.FileItem
import com.univault.app.domain.model.StorageStats
import com.univault.app.domain.util.FileTypeResolver
import com.univault.app.ui.components.IosChevronRow
import com.univault.app.ui.components.IosGroupedSection
import com.univault.app.ui.components.IosInsetDivider
import com.univault.app.ui.components.IosSearchTrigger
import com.univault.app.ui.components.SmartFileIcon
import com.univault.app.ui.components.categoryColor
import com.univault.app.ui.components.categoryIcon
import com.univault.app.ui.components.formatTimestamp
import com.univault.app.ui.theme.UniVaultColors
import com.univault.app.ui.video.formatDuration

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    repository: VaultRepository,
    mediaRepository: MediaRepository,
    safRepository: SafRepository? = null,
    onOpenSearch: () -> Unit,
    onOpenFile: (Long) -> Unit,
    onOpenFolder: (Long?) -> Unit,
    onOpenCategory: (FileCategory) -> Unit,
    onOpenPhotos: () -> Unit,
    onOpenVideos: () -> Unit,
    onOpenMusic: () -> Unit = {},
    onOpenPhotoViewer: () -> Unit,
    onOpenVideoPlayer: () -> Unit,
    onImportPicker: () -> Unit,
    onOpenMore: () -> Unit = {},
    onOpenDeviceStorage: (String?) -> Unit = {}
) {
    val context = LocalContext.current
    val stats by repository.observeStorageStats().collectAsStateWithLifecycle(
        initialValue = StorageStats(0, 0, 0, 0, 0, emptyMap(), 0)
    )
    val recentFiles by repository.observeRecentFiles(8).collectAsStateWithLifecycle(initialValue = emptyList())
    val favorites by repository.observeFavorites().collectAsStateWithLifecycle(initialValue = emptyList())
    val allFiles by repository.observeAllFiles().collectAsStateWithLifecycle(initialValue = emptyList())
    val safRoots = if (safRepository != null) {
        safRepository.observeRoots().collectAsStateWithLifecycle(initialValue = emptyList()).value
    } else emptyList()

    val continueWatching by mediaRepository.observeContinueWatching(8).collectAsStateWithLifecycle(initialValue = emptyList())
    val recentPhotos by mediaRepository.observeImages().collectAsStateWithLifecycle(initialValue = emptyList())
    val videoCount by mediaRepository.observeVideoCount().collectAsStateWithLifecycle(initialValue = 0)
    val imageCount by mediaRepository.observeImageCount().collectAsStateWithLifecycle(initialValue = 0)
    val docItems by mediaRepository.observeDocuments().collectAsStateWithLifecycle(initialValue = emptyList())

    val categoryCounts = allFiles.groupingBy { it.category }.eachCount()
    val downloadsCount = docItems.count { it.relativePath.startsWith("Download/", true) }
    val docsCount = docItems.count { it.relativePath.startsWith("Documents/", true) }

    val isDark = androidx.compose.foundation.isSystemInDarkTheme()
    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        modifier = Modifier
            .fillMaxSize()
            .background(UniVaultColors.ambientBackgroundBrush(isDark))
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(padding),
            contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // iOS Files Large Title Header + Search Pill
            item {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 8.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Browse",
                            style = MaterialTheme.typography.displaySmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Row {
                            IconButton(onClick = onImportPicker) {
                                Icon(Icons.Rounded.Add, contentDescription = "Import file", tint = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = onOpenMore) {
                                Icon(Icons.Rounded.Settings, contentDescription = "Settings & More", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    IosSearchTrigger(
                        placeholder = "Search",
                        onClick = onOpenSearch
                    )
                }
            }

            // 1. Recent Files
            if (recentFiles.isNotEmpty()) {
                item {
                    IosGroupedSection(
                        header = "Recents",
                        headerAction = "See All",
                        onHeaderAction = { onOpenFolder(null) }
                    ) {
                        val shown = recentFiles.take(4)
                        shown.forEachIndexed { idx, file ->
                            if (idx > 0) IosInsetDivider(leadingInset = 68.dp)
                            CompactFileRow(file = file, onClick = { onOpenFile(file.id) })
                        }
                    }
                }
            }

            // 2. Recent Photos strip (iOS Photos style)
            if (recentPhotos.isNotEmpty()) {
                item {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Recent Photos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "See All",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable { onOpenPhotos() }
                            )
                        }
                        val preview = recentPhotos.take(16)
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            itemsIndexed(preview, key = { _, p -> p.uriString }) { idx, photo ->
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(Uri.parse(photo.uriString))
                                        .size(220)
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = photo.displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(84.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .clickable {
                                            MediaSessionHolder.setPhotoQueue(preview.map { it.uriString }, idx)
                                            onOpenPhotoViewer()
                                        }
                                )
                            }
                        }
                    }
                }
            }

            // 3. Continue Watching
            if (continueWatching.isNotEmpty()) {
                item {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Continue Watching", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "Videos",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable { onOpenVideos() }
                            )
                        }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            itemsIndexed(continueWatching, key = { _, v -> v.uriString }) { idx, video ->
                                val frac = if (video.durationMs > 0L) {
                                    (video.playbackPositionMs.toFloat() / video.durationMs.toFloat()).coerceIn(0f, 1f)
                                } else 0f
                                Surface(
                                    modifier = Modifier
                                        .width(176.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            MediaSessionHolder.setVideoQueue(
                                                continueWatching.map {
                                                    PlayableMedia(it.uriString, it.displayName, it.mimeType, it.durationMs, it.sizeBytes, it.width, it.height)
                                                },
                                                idx
                                            )
                                            onOpenVideoPlayer()
                                        },
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer
                                ) {
                                    Column {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(16f / 9f)
                                                .background(Color.Black)
                                        ) {
                                            AsyncImage(
                                                model = ImageRequest.Builder(context).data(Uri.parse(video.uriString)).size(340).build(),
                                                contentDescription = video.displayName,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(32.dp)
                                                    .align(Alignment.Center)
                                                    .clip(RoundedCornerShape(16.dp))
                                                    .background(Color.Black.copy(alpha = 0.55f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(20.dp))
                                            }
                                            if (video.durationMs > 0L) {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomEnd)
                                                        .padding(6.dp)
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(Color.Black.copy(alpha = 0.72f))
                                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                                ) {
                                                    Text(formatDuration(video.durationMs), color = Color.White, style = MaterialTheme.typography.labelSmall)
                                                }
                                            }
                                            LinearProgressIndicator(
                                                progress = { frac },
                                                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.5.dp),
                                                color = MaterialTheme.colorScheme.primary,
                                                trackColor = Color.White.copy(alpha = 0.25f)
                                            )
                                        }
                                        Text(
                                            video.displayName,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Favorites (inset grouped)
            if (favorites.isNotEmpty()) {
                item {
                    IosGroupedSection(header = "Favorites") {
                        favorites.take(4).forEachIndexed { idx, file ->
                            if (idx > 0) IosInsetDivider(leadingInset = 68.dp)
                            CompactFileRow(file = file, onClick = { onOpenFile(file.id) }, showFavoriteBadge = true)
                        }
                    }
                }
            }

            // 5. Locations (iOS Files core section!)
            item {
                IosGroupedSection(header = "Locations") {
                    IosChevronRow(
                        icon = Icons.Rounded.PhoneAndroid,
                        iconTint = MaterialTheme.colorScheme.primary,
                        title = "On My Device",
                        subtitle = "${FileTypeResolver.formatSize(stats.totalAvailableBytes)} available",
                        onClick = { onOpenDeviceStorage(null) }
                    )
                    IosInsetDivider(leadingInset = 62.dp)
                    IosChevronRow(
                        icon = Icons.Rounded.Folder,
                        iconTint = UniVaultColors.Indigo,
                        title = "UniVault Storage",
                        trailingCount = "${stats.totalFiles}",
                        onClick = { onOpenFolder(null) }
                    )
                    IosInsetDivider(leadingInset = 62.dp)
                    IosChevronRow(
                        icon = Icons.Rounded.Download,
                        iconTint = UniVaultColors.BlueLight,
                        title = "Downloads",
                        trailingCount = if (downloadsCount > 0) "$downloadsCount" else null,
                        onClick = { onOpenDeviceStorage("Download") }
                    )
                    IosInsetDivider(leadingInset = 62.dp)
                    IosChevronRow(
                        icon = Icons.Rounded.Description,
                        iconTint = UniVaultColors.Orange,
                        title = "Documents",
                        trailingCount = if (docsCount > 0) "$docsCount" else null,
                        onClick = { onOpenDeviceStorage("Documents") }
                    )
                    IosInsetDivider(leadingInset = 62.dp)
                    IosChevronRow(
                        icon = Icons.Rounded.PhotoLibrary,
                        iconTint = UniVaultColors.Teal,
                        title = "Pictures",
                        trailingCount = if (imageCount > 0) "$imageCount" else null,
                        onClick = onOpenPhotos
                    )
                    IosInsetDivider(leadingInset = 62.dp)
                    IosChevronRow(
                        icon = Icons.Rounded.Movie,
                        iconTint = UniVaultColors.Purple,
                        title = "Movies & Videos",
                        trailingCount = if (videoCount > 0) "$videoCount" else null,
                        onClick = onOpenVideos
                    )
                    IosInsetDivider(leadingInset = 62.dp)
                    IosChevronRow(
                        icon = Icons.Rounded.MusicNote,
                        iconTint = UniVaultColors.Pink,
                        title = "Music",
                        onClick = onOpenMusic
                    )
                    safRoots.forEach { root ->
                        IosInsetDivider(leadingInset = 62.dp)
                        IosChevronRow(
                            icon = Icons.Rounded.SdStorage,
                            iconTint = UniVaultColors.GreenLight,
                            title = root.displayName,
                            subtitle = "User-granted folder (SAF)",
                            onClick = { onOpenFolder(null) }
                        )
                    }
                }
            }

            // 6. Browse by Category (iOS Files-style grouped list)
            item {
                IosGroupedSection(header = "Browse by Category") {
                    FileCategory.entries.forEachIndexed { idx, cat ->
                        if (idx > 0) IosInsetDivider(leadingInset = 62.dp)
                        val count = categoryCounts[cat] ?: 0
                        IosChevronRow(
                            icon = categoryIcon(cat),
                            iconTint = categoryColor(cat),
                            title = cat.displayName,
                            trailingCount = if (count > 0) "$count" else null,
                            onClick = { onOpenCategory(cat) }
                        )
                    }
                }
            }

            // 7. Compact Storage Summary Footer
            item {
                val deviceUsed = (stats.deviceTotalBytes - stats.totalAvailableBytes).coerceAtLeast(0L)
                val fraction = if (stats.deviceTotalBytes > 0L) {
                    (deviceUsed.toFloat() / stats.deviceTotalBytes.toFloat()).coerceIn(0f, 1f)
                } else 0f
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Device Storage", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${FileTypeResolver.formatSize(stats.totalAvailableBytes)} free",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(6.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "Vault uses ${FileTypeResolver.formatSize(stats.totalUsedBytes)} across ${stats.totalFiles} imported file(s).",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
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
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SmartFileIcon(
            fileName = file.name,
            mimeType = file.mimeType,
            thumbnailUri = file.storagePath,
            size = 42.dp
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                file.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "${formatTimestamp(file.modifiedAt)} · ${FileTypeResolver.formatSize(file.sizeBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        if (showFavoriteBadge || file.isFavorite) {
            Icon(
                Icons.Rounded.Favorite,
                contentDescription = "Favorite",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
