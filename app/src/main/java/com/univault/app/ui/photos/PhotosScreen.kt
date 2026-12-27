package com.univault.app.ui.photos

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.draw.scale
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

private enum class PhotoSort(val label: String) {
    NEWEST("Newest"),
    OLDEST("Oldest"),
    NAME("Name"),
    LARGEST("Size")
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
    var formatFilter by remember { mutableStateOf("All") }
    var sortMode by remember { mutableStateOf(PhotoSort.NEWEST) }
    var showSortMenu by remember { mutableStateOf(false) }
    var gridColumns by remember { mutableIntStateOf(3) }
    var selectedUris by remember { mutableStateOf(setOf<String>()) }
    val inSelection = selectedUris.isNotEmpty()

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

    fun applyFilterAndSort(source: List<MediaItemEntity>): List<MediaItemEntity> {
        val base = source.filter { item ->
            val matchQuery = searchQuery.isBlank() ||
                item.displayName.contains(searchQuery, true) ||
                item.bucketName.contains(searchQuery, true)
            val matchFormat = when (formatFilter) {
                "JPG" -> item.extension.equals("jpg", true) || item.extension.equals("jpeg", true)
                "PNG" -> item.extension.equals("png", true)
                "WEBP" -> item.extension.equals("webp", true)
                "GIF" -> item.extension.equals("gif", true)
                "HEIC" -> item.extension.equals("heic", true) || item.extension.equals("heif", true)
                else -> true
            }
            matchQuery && matchFormat
        }
        return when (sortMode) {
            PhotoSort.NEWEST -> base.sortedByDescending { maxOf(it.dateAdded, it.dateModified) }
            PhotoSort.OLDEST -> base.sortedBy { maxOf(it.dateAdded, it.dateModified) }
            PhotoSort.NAME -> base.sortedBy { it.displayName.lowercase() }
            PhotoSort.LARGEST -> base.sortedByDescending { it.sizeBytes }
        }
    }

    fun shareSelected() {
        val uriList = ArrayList(selectedUris.map { Uri.parse(it) })
        if (uriList.isEmpty()) return
        val intent = Intent(if (uriList.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/*"
            if (uriList.size == 1) putExtra(Intent.EXTRA_STREAM, uriList.first())
            else putParcelableArrayListExtra(Intent.EXTRA_STREAM, uriList)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(Intent.createChooser(intent, "Share ${uriList.size} photo(s)")) }
        selectedUris = emptySet()
    }

    val filteredImages = remember(allImages, searchQuery, formatFilter, sortMode) {
        applyFilterAndSort(allImages)
    }

    val currentTab = PhotoTab.entries[selectedTab]
    val activeDrillDown = selectedBucket ?: selectedFolder

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        topBar = {
            if (inSelection) {
                TopAppBar(
                    title = { Text("${selectedUris.size} selected") },
                    navigationIcon = {
                        IconButton(onClick = { selectedUris = emptySet() }) {
                            Icon(Icons.Rounded.Close, "Cancel selection")
                        }
                    },
                    actions = {
                        IconButton(onClick = { shareSelected() }) {
                            Icon(Icons.Rounded.Share, "Share selected", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                )
            } else {
                TopAppBar(
                    title = {
                        Text(
                            activeDrillDown ?: "Photos",
                            style = if (activeDrillDown == null) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        if (activeDrillDown != null) {
                            IconButton(onClick = { selectedBucket = null; selectedFolder = null }) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = { showSearch = !showSearch; if (!showSearch) searchQuery = "" }) {
                            Icon(Icons.Rounded.Search, "Search", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = {
                            gridColumns = when (gridColumns) {
                                3 -> 4
                                4 -> 5
                                else -> 3
                            }
                        }) {
                            Icon(Icons.Rounded.GridView, "Grid density ($gridColumns cols)", tint = MaterialTheme.colorScheme.primary)
                        }
                        Box {
                            IconButton(onClick = { showSortMenu = true }) {
                                Icon(Icons.AutoMirrored.Rounded.Sort, "Sort", tint = MaterialTheme.colorScheme.primary)
                            }
                            DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                PhotoSort.entries.forEach { s ->
                                    DropdownMenuItem(
                                        text = { Text("${s.label}${if (sortMode == s) " ✓" else ""}") },
                                        onClick = { sortMode = s; showSortMenu = false }
                                    )
                                }
                            }
                        }
                        IconButton(onClick = { MediaIndexWorker.enqueueScan(context, replace = true) }) {
                            Icon(Icons.Rounded.Refresh, "Rescan", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                )
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (accessLevel != MediaAccessLevel.FULL) {
                PermissionBanner(
                    accessLevel = accessLevel,
                    onRequestPermission = { permissionLauncher.launch(MediaPermissionHelper.requiredMediaPermissions()) }
                )
            }

            if (showSearch) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search photos or albums...") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            if (activeDrillDown == null && !inSelection) {
                ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp, containerColor = MaterialTheme.colorScheme.background) {
                    PhotoTab.entries.forEachIndexed { idx, tab ->
                        Tab(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            text = { Text(tab.label, fontWeight = if (selectedTab == idx) FontWeight.SemiBold else FontWeight.Normal) }
                        )
                    }
                }
            }

            if (currentTab != PhotoTab.ALBUMS && currentTab != PhotoTab.FOLDERS || activeDrillDown != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("All", "JPG", "PNG", "WEBP", "GIF", "HEIC").forEach { fmt ->
                        FilterChip(
                            selected = formatFilter == fmt,
                            onClick = { formatFilter = fmt },
                            label = { Text(fmt) }
                        )
                    }
                }
            }

            fun openPhotoGridItem(collection: List<MediaItemEntity>, idx: Int) {
                val uri = collection[idx].uriString
                if (inSelection) {
                    selectedUris = if (uri in selectedUris) selectedUris - uri else selectedUris + uri
                } else {
                    MediaSessionHolder.setPhotoQueue(collection.map { it.uriString }, idx)
                    onOpenPhotoViewer()
                }
            }

            when {
                selectedBucket != null -> {
                    val bucketItems = remember(filteredImages, selectedBucket) {
                        filteredImages.filter { it.bucketName == selectedBucket }
                    }
                    PhotoGrid(
                        items = bucketItems,
                        columns = gridColumns,
                        selectedUris = selectedUris,
                        onClickItem = { idx -> openPhotoGridItem(bucketItems, idx) },
                        onLongClickItem = { uri -> selectedUris = if (uri in selectedUris) selectedUris - uri else selectedUris + uri }
                    )
                }
                selectedFolder != null -> {
                    val folderItems = remember(filteredImages, selectedFolder) {
                        filteredImages.filter { it.relativePath.trimEnd('/') == selectedFolder }
                    }
                    PhotoGrid(
                        items = folderItems,
                        columns = gridColumns,
                        selectedUris = selectedUris,
                        onClickItem = { idx -> openPhotoGridItem(folderItems, idx) },
                        onLongClickItem = { uri -> selectedUris = if (uri in selectedUris) selectedUris - uri else selectedUris + uri }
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
                            subtitle = "Try clearing filters or rescanning device storage.",
                            actionLabel = "Rescan",
                            onAction = { scope.launch { MediaIndexWorker.enqueueScan(context, true) } },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        PhotoGrid(
                            items = filteredImages,
                            columns = gridColumns,
                            selectedUris = selectedUris,
                            onClickItem = { idx -> openPhotoGridItem(filteredImages, idx) },
                            onLongClickItem = { uri -> selectedUris = if (uri in selectedUris) selectedUris - uri else selectedUris + uri }
                        )
                    }
                }
                currentTab == PhotoTab.RECENT -> {
                    val recent = remember(filteredImages) { filteredImages.take(200) }
                    PhotoGrid(
                        items = recent,
                        columns = gridColumns,
                        selectedUris = selectedUris,
                        onClickItem = { idx -> openPhotoGridItem(recent, idx) },
                        onLongClickItem = { uri -> selectedUris = if (uri in selectedUris) selectedUris - uri else selectedUris + uri }
                    )
                }
                currentTab == PhotoTab.FAVORITES -> {
                    val favFiltered = remember(favImages, searchQuery, formatFilter, sortMode) { applyFilterAndSort(favImages) }
                    if (favFiltered.isEmpty()) {
                        EmptyStateView(
                            icon = Icons.Rounded.Favorite,
                            title = "No favorite photos",
                            subtitle = "Tap the heart inside the full-screen photo viewer to pin favorites here.",
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        PhotoGrid(
                            items = favFiltered,
                            columns = gridColumns,
                            selectedUris = selectedUris,
                            onClickItem = { idx -> openPhotoGridItem(favFiltered, idx) },
                            onLongClickItem = { uri -> selectedUris = if (uri in selectedUris) selectedUris - uri else selectedUris + uri }
                        )
                    }
                }
                currentTab == PhotoTab.ALBUMS -> {
                    val albums = remember(allImages) {
                        allImages.groupBy { it.bucketName }.entries.sortedByDescending { it.value.size }
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(albums, key = { it.key }) { (albumName, photos) ->
                            val cover = photos.first()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedBucket = albumName }
                            ) {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(Uri.parse(cover.uriString))
                                        .crossfade(true)
                                        .size(420)
                                        .build(),
                                    contentDescription = albumName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(albumName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${photos.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                currentTab == PhotoTab.FOLDERS -> {
                    val folders = remember(allImages) {
                        allImages.groupBy { it.relativePath.trimEnd('/').ifBlank { "Root" } }.entries.sortedBy { it.key.lowercase() }
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(folders, key = { it.key }) { (path, photos) ->
                            val cover = photos.first()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedFolder = path }
                            ) {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(Uri.parse(cover.uriString))
                                        .crossfade(true)
                                        .size(420)
                                        .build(),
                                    contentDescription = path,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(path.substringAfterLast('/'), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${photos.size} · $path", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoGrid(
    items: List<MediaItemEntity>,
    columns: Int,
    selectedUris: Set<String>,
    onClickItem: (Int) -> Unit,
    onLongClickItem: (String) -> Unit
) {
    val context = LocalContext.current
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        itemsIndexed(items, key = { _, item -> item.uriString }) { idx, item ->
            val selected = item.uriString in selectedUris
            val imgScale by animateFloatAsState(if (selected) 0.88f else 1f, label = "selScale")
            val badgeBg by animateColorAsState(
                if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                label = "badgeBg"
            )
            Box(
                modifier = Modifier
                    .aspectRatio(1f)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .combinedClickable(
                        onClick = { onClickItem(idx) },
                        onLongClick = { onLongClickItem(item.uriString) }
                    )
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(Uri.parse(item.uriString))
                        .size(if (columns >= 5) 200 else 300)
                        .crossfade(true)
                        .build(),
                    contentDescription = item.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .scale(imgScale)
                )
                if (item.isFavorite && !selected) {
                    Icon(
                        Icons.Rounded.Favorite,
                        contentDescription = "Favorite",
                        tint = Color.White,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(5.dp)
                            .size(14.dp)
                    )
                }
                if (item.extension.equals("gif", true) && !selected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.Black.copy(alpha = 0.6f))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text("GIF", style = MaterialTheme.typography.labelSmall, color = Color.White)
                    }
                }
                if (selectedUris.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(badgeBg)
                            .border(1.5.dp, Color.White, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
                        }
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
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f))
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
