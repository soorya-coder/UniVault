package com.univault.app.ui.photos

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.univault.app.ui.components.EmptyStateView
import kotlinx.coroutines.launch

private enum class PhotoTab(val label: String) {
    ALL("All Photos"),
    ALBUMS("Albums"),
    FOLDERS("Folders"),
    RECENT("Recent"),
    FAVORITES("Favorites")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotosScreen(
    mediaRepository: MediaRepository,
    onOpenPhotoViewer: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val allImages by mediaRepository.observeImages().collectAsStateWithLifecycle(initialValue = emptyList())
    val favImages by mediaRepository.observeFavoriteImages().collectAsStateWithLifecycle(initialValue = emptyList())

    var accessLevel by remember { mutableStateOf(MediaPermissionHelper.getVisualMediaAccess(context)) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedBucket by remember { mutableStateOf<String?>(null) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        accessLevel = MediaPermissionHelper.getVisualMediaAccess(context)
        if (accessLevel != MediaAccessLevel.DENIED) {
            MediaIndexWorker.enqueueScan(context, replace = true)
        }
    }

    LaunchedEffect(Unit) {
        accessLevel = MediaPermissionHelper.getVisualMediaAccess(context)
        if (accessLevel != MediaAccessLevel.DENIED && allImages.isEmpty()) {
            MediaIndexWorker.enqueueScan(context)
        }
    }

    val filteredImages = remember(allImages, searchQuery) {
        if (searchQuery.isBlank()) allImages
        else allImages.filter {
            it.displayName.contains(searchQuery, true) || it.bucketName.contains(searchQuery, true)
        }
    }

    val currentTab = PhotoTab.entries[selectedTab]
    val activeDrillDown = selectedBucket ?: selectedFolder

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(activeDrillDown ?: "Photos", maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    if (activeDrillDown != null) {
                        IconButton(onClick = {
                            selectedBucket = null
                            selectedFolder = null
                        }) {
                            Icon(Icons.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showSearch = !showSearch; if (!showSearch) searchQuery = "" }) {
                        Icon(Icons.Rounded.Search, contentDescription = "Search photos")
                    }
                    IconButton(onClick = {
                        MediaIndexWorker.enqueueScan(context, replace = true)
                    }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Rescan device photos")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (accessLevel != MediaAccessLevel.FULL) {
                PermissionBanner(
                    accessLevel = accessLevel,
                    onRequestPermission = {
                        permissionLauncher.launch(MediaPermissionHelper.requiredMediaPermissions())
                    }
                )
            }

            if (showSearch) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search photos or albums...") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            if (activeDrillDown == null) {
                ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
                    PhotoTab.entries.forEachIndexed { idx, tab ->
                        Tab(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            text = { Text(tab.label) }
                        )
                    }
                }
            }

            when {
                selectedBucket != null -> {
                    val bucketItems = remember(filteredImages, selectedBucket) {
                        filteredImages.filter { it.bucketName == selectedBucket }
                    }
                    PhotoGrid(
                        items = bucketItems,
                        onOpenAtIndex = { idx ->
                            MediaSessionHolder.setPhotoQueue(bucketItems.map { it.uriString }, idx)
                            onOpenPhotoViewer()
                        }
                    )
                }
                selectedFolder != null -> {
                    val folderItems = remember(filteredImages, selectedFolder) {
                        filteredImages.filter { it.relativePath.trimEnd('/') == selectedFolder }
                    }
                    PhotoGrid(
                        items = folderItems,
                        onOpenAtIndex = { idx ->
                            MediaSessionHolder.setPhotoQueue(folderItems.map { it.uriString }, idx)
                            onOpenPhotoViewer()
                        }
                    )
                }
                accessLevel == MediaAccessLevel.DENIED && allImages.isEmpty() -> {
                    EmptyStateView(
                        icon = Icons.Rounded.PhotoLibrary,
                        title = "Access your device photos",
                        subtitle = "UniVault reads photos directly using MediaStore without copying them into app storage.",
                        actionLabel = "Grant Access",
                        onAction = { permissionLauncher.launch(MediaPermissionHelper.requiredMediaPermissions()) },
                        modifier = Modifier.weight(1f)
                    )
                }
                currentTab == PhotoTab.ALL -> {
                    if (filteredImages.isEmpty()) {
                        EmptyStateView(
                            icon = Icons.Rounded.PhotoLibrary,
                            title = "No photos found",
                            subtitle = "Tap refresh to scan device images or grant access to more folders.",
                            actionLabel = "Rescan",
                            onAction = { scope.launch { MediaIndexWorker.enqueueScan(context, true) } },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        PhotoGrid(
                            items = filteredImages,
                            onOpenAtIndex = { idx ->
                                MediaSessionHolder.setPhotoQueue(filteredImages.map { it.uriString }, idx)
                                onOpenPhotoViewer()
                            }
                        )
                    }
                }
                currentTab == PhotoTab.RECENT -> {
                    val recent = remember(filteredImages) {
                        filteredImages.sortedByDescending { maxOf(it.dateAdded, it.dateModified) }.take(150)
                    }
                    PhotoGrid(
                        items = recent,
                        onOpenAtIndex = { idx ->
                            MediaSessionHolder.setPhotoQueue(recent.map { it.uriString }, idx)
                            onOpenPhotoViewer()
                        }
                    )
                }
                currentTab == PhotoTab.FAVORITES -> {
                    if (favImages.isEmpty()) {
                        EmptyStateView(
                            icon = Icons.Rounded.Favorite,
                            title = "No favorite photos",
                            subtitle = "Tap the heart inside the full-screen photo viewer to pin favorites here.",
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        PhotoGrid(
                            items = favImages,
                            onOpenAtIndex = { idx ->
                                MediaSessionHolder.setPhotoQueue(favImages.map { it.uriString }, idx)
                                onOpenPhotoViewer()
                            }
                        )
                    }
                }
                currentTab == PhotoTab.ALBUMS -> {
                    val albums = remember(filteredImages) {
                        filteredImages.groupBy { it.bucketName }
                            .entries
                            .sortedByDescending { it.value.size }
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 156.dp),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(albums, key = { it.key }) { (albumName, photos) ->
                            val cover = photos.first()
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedBucket = albumName },
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            ) {
                                Column {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(Uri.parse(cover.uriString))
                                            .crossfade(true)
                                            .size(360)
                                            .build(),
                                        contentDescription = albumName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1.1f)
                                            .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                                    )
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(albumName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${photos.size} photos", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
                currentTab == PhotoTab.FOLDERS -> {
                    val folders = remember(filteredImages) {
                        filteredImages.groupBy { it.relativePath.trimEnd('/').ifBlank { "Root" } }
                            .entries
                            .sortedBy { it.key.lowercase() }
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 160.dp),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(folders, key = { it.key }) { (path, photos) ->
                            val cover = photos.first()
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedFolder = path },
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            ) {
                                Column {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(Uri.parse(cover.uriString))
                                            .crossfade(true)
                                            .size(360)
                                            .build(),
                                        contentDescription = path,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1.2f)
                                    )
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(
                                            path.substringAfterLast('/'),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "$path · ${photos.size}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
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
}

@Composable
private fun PhotoGrid(
    items: List<MediaItemEntity>,
    onOpenAtIndex: (Int) -> Unit
) {
    val context = LocalContext.current
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 104.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(4.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        itemsIndexed(items, key = { _, item -> item.uriString }) { idx, item ->
            Box(
                modifier = Modifier
                    .aspectRatio(1f)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { onOpenAtIndex(idx) }
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(Uri.parse(item.uriString))
                        .size(280)
                        .crossfade(true)
                        .build(),
                    contentDescription = item.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (item.isFavorite) {
                    Icon(
                        Icons.Rounded.Favorite,
                        contentDescription = "Favorite",
                        tint = Color(0xFFEF4444),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(5.dp)
                            .size(16.dp)
                    )
                }
                if (item.extension.equals("gif", true)) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.Black.copy(alpha = 0.65f))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text("GIF", style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
fun PermissionBanner(
    accessLevel: MediaAccessLevel,
    onRequestPermission: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Warning, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = MediaPermissionHelper.accessExplanation(accessLevel),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            if (accessLevel == MediaAccessLevel.PARTIAL) {
                OutlinedButton(onClick = onRequestPermission) { Text("Allow") }
            } else {
                Button(onClick = onRequestPermission) { Text("Grant") }
            }
        }
    }
}
