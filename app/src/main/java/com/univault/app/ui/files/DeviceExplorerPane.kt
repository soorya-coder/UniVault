package com.univault.app.ui.files

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.univault.app.data.local.db.MediaItemEntity
import com.univault.app.data.media.MediaAccessLevel
import com.univault.app.data.media.MediaIndexWorker
import com.univault.app.data.media.MediaPermissionHelper
import com.univault.app.data.media.MediaRepository
import com.univault.app.data.media.SafEntry
import com.univault.app.data.media.SafRepository
import com.univault.app.data.player.MediaSessionHolder
import com.univault.app.domain.util.FileTypeResolver
import com.univault.app.ui.components.IosChevronRow
import com.univault.app.ui.components.IosFolderGlyph
import com.univault.app.ui.components.IosGroupedSection
import com.univault.app.ui.components.IosInsetDivider
import com.univault.app.ui.components.SmartFileIcon
import com.univault.app.ui.components.formatTimestamp
import com.univault.app.ui.photos.PermissionBanner
import com.univault.app.ui.theme.UniVaultColors
import kotlinx.coroutines.launch

@Composable
fun DeviceExplorerPane(
    mediaRepository: MediaRepository,
    safRepository: SafRepository,
    onOpenDeviceFile: (uriString: String, mimeType: String, displayName: String) -> Unit,
    onOpenPhotoCollection: () -> Unit = {},
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val safRoots by safRepository.observeRoots().collectAsStateWithLifecycle(initialValue = emptyList())
    val deviceDocs by mediaRepository.observeDocuments().collectAsStateWithLifecycle(initialValue = emptyList())
    val deviceImages by mediaRepository.observeImages().collectAsStateWithLifecycle(initialValue = emptyList())
    val deviceVideos by mediaRepository.observeVideos().collectAsStateWithLifecycle(initialValue = emptyList())
    val deviceAudio by mediaRepository.observeAudio().collectAsStateWithLifecycle(initialValue = emptyList())

    var accessLevel by remember { mutableStateOf(MediaPermissionHelper.getVisualMediaAccess(context)) }
    val allIndexed = remember(deviceDocs, deviceImages, deviceVideos, deviceAudio) {
        deviceDocs + deviceImages + deviceVideos + deviceAudio
    }

    var activeCategoryPrefix by remember { mutableStateOf<String?>(null) }
    var activeFilter by remember { mutableStateOf("All") }
    val safStack = remember { mutableStateListOf<Pair<Uri, String>>() }
    var safEntries by remember { mutableStateOf<List<SafEntry>>(emptyList()) }
    var safError by remember { mutableStateOf<String?>(null) }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        accessLevel = MediaPermissionHelper.getVisualMediaAccess(context)
        if (accessLevel != MediaAccessLevel.DENIED) {
            MediaIndexWorker.enqueueScan(context, replace = true)
        }
    }

    val treePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            scope.launch {
                safRepository.addTreeRoot(treeUri)
                    .onSuccess { root -> onMessage("Granted access to ${root.displayName}") }
                    .onFailure { onMessage("Could not grant folder: ${it.message}") }
            }
        }
    }

    val currentSaf = safStack.lastOrNull()
    LaunchedEffect(currentSaf) {
        if (currentSaf != null) {
            safError = null
            safRepository.listChildren(currentSaf.first)
                .onSuccess { safEntries = it }
                .onFailure { safError = it.message ?: "Folder inaccessible" }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (accessLevel != MediaAccessLevel.FULL && currentSaf == null && activeCategoryPrefix == null) {
            PermissionBanner(
                accessLevel = accessLevel,
                onRequestPermission = { permLauncher.launch(MediaPermissionHelper.requiredMediaPermissions()) }
            )
        }

        if (currentSaf != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { safStack.removeAt(safStack.lastIndex) }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Up", tint = MaterialTheme.colorScheme.primary)
                }
                Text(currentSaf.second, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                SourceBadgeChip("SAF")
            }
            if (safError != null) {
                Text(safError!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
            } else {
                val safImages = remember(safEntries) {
                    safEntries.filter {
                        !it.isDirectory && (it.mimeType.startsWith("image/") ||
                            FileTypeResolver.extractExtension(it.name) in FileTypeResolver.imageExtensions)
                    }
                }
                LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 0.dp)) {
                    item {
                        IosGroupedSection {
                            safEntries.forEachIndexed { idx, entry ->
                                if (idx > 0) IosInsetDivider(leadingInset = 68.dp)
                                SafEntryRow(
                                    entry = entry,
                                    onClick = {
                                        if (entry.isDirectory) {
                                            safStack.add(entry.uri to entry.name)
                                        } else {
                                            val imgIdx = safImages.indexOfFirst { it.uri == entry.uri }
                                            if (imgIdx >= 0) {
                                                MediaSessionHolder.setPhotoQueue(safImages.map { it.uri.toString() }, imgIdx)
                                                onOpenPhotoCollection()
                                            } else {
                                                onOpenDeviceFile(entry.uri.toString(), entry.mimeType, entry.name)
                                            }
                                        }
                                    },
                                    onShare = {
                                        runCatching {
                                            context.startActivity(mediaRepository.buildShareUriIntent(entry.uri, entry.mimeType, entry.name))
                                        }
                                    },
                                    onOpenExternal = {
                                        runCatching {
                                            context.startActivity(mediaRepository.buildOpenWithUriIntent(entry.uri, entry.mimeType))
                                        }
                                    },
                                    onDelete = {
                                        scope.launch {
                                            safRepository.deleteDocument(entry.uri).onSuccess {
                                                if (it) {
                                                    onMessage("Deleted ${entry.name}")
                                                    safRepository.listChildren(currentSaf.first).onSuccess { l -> safEntries = l }
                                                }
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        } else if (activeCategoryPrefix != null) {
            val prefix = activeCategoryPrefix!!
            val matching = remember(allIndexed, prefix, activeFilter) {
                allIndexed.filter {
                    it.relativePath.startsWith(prefix, ignoreCase = true) ||
                        it.bucketName.equals(prefix.trimEnd('/'), ignoreCase = true)
                }.filter { item ->
                    when (activeFilter) {
                        "PDF" -> item.extension.equals("pdf", true)
                        "Images" -> item.mediaType == "IMAGE"
                        "Videos" -> item.mediaType == "VIDEO"
                        "Docs" -> item.extension in setOf("doc", "docx", "txt", "md", "rtf", "xls", "xlsx", "ppt", "pptx", "csv")
                        "Code" -> item.extension in FileTypeResolver.codeExtensions
                        "Archives" -> item.extension in FileTypeResolver.archiveExtensions
                        else -> true
                    }
                }.sortedByDescending { it.dateModified }
            }
            val folderImages = remember(matching) {
                matching.filter { it.mediaType == "IMAGE" }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { activeCategoryPrefix = null; activeFilter = "All" }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = MaterialTheme.colorScheme.primary)
                }
                Text(prefix.trimEnd('/'), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                SourceBadgeChip("DEVICE")
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("All", "PDF", "Docs", "Images", "Videos", "Code", "Archives").forEach { f ->
                    FilterChip(
                        selected = activeFilter == f,
                        onClick = { activeFilter = f },
                        label = { Text(f) }
                    )
                }
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp)
            ) {
                if (matching.isNotEmpty()) {
                    item {
                        IosGroupedSection {
                            matching.forEachIndexed { idx, item ->
                                if (idx > 0) IosInsetDivider(leadingInset = 68.dp)
                                IndexedDeviceRow(
                                    item = item,
                                    onClick = {
                                        val imgIdx = folderImages.indexOfFirst { it.uriString == item.uriString }
                                        if (imgIdx >= 0) {
                                            // Context-aware paging through ALL images in this folder!
                                            MediaSessionHolder.setPhotoQueue(folderImages.map { it.uriString }, imgIdx)
                                            onOpenPhotoCollection()
                                        } else {
                                            onOpenDeviceFile(item.uriString, item.mimeType, item.displayName)
                                        }
                                    },
                                    onToggleFavorite = {
                                        scope.launch { mediaRepository.toggleFavorite(item.uriString, item.isFavorite) }
                                    },
                                    onShare = {
                                        runCatching {
                                            context.startActivity(mediaRepository.buildShareUriIntent(Uri.parse(item.uriString), item.mimeType, item.displayName))
                                        }
                                    },
                                    onOpenExternal = {
                                        runCatching {
                                            context.startActivity(mediaRepository.buildOpenWithUriIntent(Uri.parse(item.uriString), item.mimeType))
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        } else {
            val quickDirs = listOf(
                Triple("Download/", "Downloads", Icons.Rounded.Download to UniVaultColors.BlueLight),
                Triple("Documents/", "Documents", Icons.Rounded.Description to UniVaultColors.Orange),
                Triple("Pictures/", "Pictures", Icons.Rounded.Image to UniVaultColors.Teal),
                Triple("DCIM/", "DCIM / Camera", Icons.Rounded.PhotoCamera to UniVaultColors.Indigo),
                Triple("Movies/", "Movies", Icons.Rounded.Movie to UniVaultColors.Purple),
                Triple("Music/", "Music", Icons.Rounded.MusicNote to UniVaultColors.Pink),
                Triple("Pictures/Screenshots/", "Screenshots", Icons.Rounded.Screenshot to UniVaultColors.GreenLight),
                Triple("Recordings/", "Recordings", Icons.Rounded.Mic to UniVaultColors.RedLight)
            )
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 12.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Locations", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { MediaIndexWorker.enqueueScan(context, true) }) {
                                Icon(Icons.Rounded.Refresh, "Rescan", tint = MaterialTheme.colorScheme.primary)
                            }
                            OutlinedButton(onClick = { treePickerLauncher.launch(null) }) {
                                Icon(Icons.Rounded.CreateNewFolder, null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add Folder")
                            }
                        }
                    }
                }

                if (safRoots.isNotEmpty()) {
                    item {
                        IosGroupedSection(header = "Granted Folders & SD Card") {
                            safRoots.forEachIndexed { idx, root ->
                                if (idx > 0) IosInsetDivider(leadingInset = 62.dp)
                                IosChevronRow(
                                    icon = Icons.Rounded.SdStorage,
                                    iconTint = UniVaultColors.GreenLight,
                                    title = root.displayName,
                                    subtitle = if (root.isAccessible) "Persistent SAF access" else "Access revoked — re-grant",
                                    onClick = { safStack.add(Uri.parse(root.treeUri) to root.displayName) }
                                )
                            }
                        }
                    }
                }

                item {
                    IosGroupedSection(header = "On My Device") {
                        quickDirs.forEachIndexed { idx, (prefix, label, iconPair) ->
                            if (idx > 0) IosInsetDivider(leadingInset = 62.dp)
                            val count = allIndexed.count {
                                it.relativePath.startsWith(prefix, ignoreCase = true) ||
                                    it.bucketName.equals(label, ignoreCase = true)
                            }
                            IosChevronRow(
                                icon = iconPair.first,
                                iconTint = iconPair.second,
                                title = label,
                                trailingCount = if (count > 0) "$count" else null,
                                onClick = { activeCategoryPrefix = prefix; activeFilter = "All" }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SourceBadgeChip(label: String) {
    val color = when (label) {
        "SAF" -> MaterialTheme.colorScheme.secondary
        "VAULT", "IMPORTED" -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.14f)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = color,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun SafEntryRow(
    entry: SafEntry,
    onClick: () -> Unit,
    onShare: () -> Unit,
    onOpenExternal: () -> Unit,
    onDelete: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (entry.isDirectory) {
            IosFolderGlyph("#007AFF", size = 40.dp)
        } else {
            SmartFileIcon(entry.name, entry.mimeType, thumbnailUri = entry.uri, size = 42.dp)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(entry.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (entry.isDirectory) "Folder" else "${formatTimestamp(entry.lastModified)} · ${FileTypeResolver.formatSize(entry.sizeBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (!entry.isDirectory) {
            Box {
                IconButton(onClick = { expanded = true }) { Icon(Icons.Rounded.MoreVert, "Options", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    DropdownMenuItem(text = { Text("Share") }, leadingIcon = { Icon(Icons.Rounded.Share, null) }, onClick = { expanded = false; onShare() })
                    DropdownMenuItem(text = { Text("Open With") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) }, onClick = { expanded = false; onOpenExternal() })
                    if (entry.canDelete) {
                        DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { expanded = false; onDelete() })
                    }
                }
            }
        }
    }
}

@Composable
private fun IndexedDeviceRow(
    item: MediaItemEntity,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onShare: () -> Unit,
    onOpenExternal: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SmartFileIcon(
            fileName = item.displayName,
            mimeType = item.mimeType,
            thumbnailUri = item.uriString,
            size = 42.dp
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(item.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${formatTimestamp(item.dateModified)} · ${FileTypeResolver.formatSize(item.sizeBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box {
            IconButton(onClick = { expanded = true }) {
                Icon(Icons.Rounded.MoreVert, "Options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(
                    text = { Text(if (item.isFavorite) "Unfavorite" else "Favorite") },
                    leadingIcon = { Icon(if (item.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, null) },
                    onClick = { expanded = false; onToggleFavorite() }
                )
                DropdownMenuItem(text = { Text("Share") }, leadingIcon = { Icon(Icons.Rounded.Share, null) }, onClick = { expanded = false; onShare() })
                DropdownMenuItem(text = { Text("Open With") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) }, onClick = { expanded = false; onOpenExternal() })
            }
        }
    }
}
