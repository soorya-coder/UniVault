package com.univault.app.ui.files

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import com.univault.app.domain.util.FileTypeResolver
import com.univault.app.ui.components.FileIconBadge
import com.univault.app.ui.components.formatTimestamp
import com.univault.app.ui.photos.PermissionBanner
import kotlinx.coroutines.launch

@Composable
fun DeviceExplorerPane(
    mediaRepository: MediaRepository,
    safRepository: SafRepository,
    onOpenDeviceFile: (uriString: String, mimeType: String, displayName: String) -> Unit,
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
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Up")
                }
                Text(currentSaf.second, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                SourceBadgeChip("SAF")
            }
            if (safError != null) {
                Text(safError!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(safEntries, key = { it.uri.toString() }) { entry ->
                        SafEntryRow(
                            entry = entry,
                            onClick = {
                                if (entry.isDirectory) safStack.add(entry.uri to entry.name)
                                else onOpenDeviceFile(entry.uri.toString(), entry.mimeType, entry.name)
                            },
                            onShare = {
                                runCatching {
                                    context.startActivity(mediaRepository.buildShareUriIntent(entry.uri, entry.mimeType, entry.name))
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
        } else if (activeCategoryPrefix != null) {
            val prefix = activeCategoryPrefix!!
            val matching = remember(allIndexed, prefix) {
                allIndexed.filter {
                    it.relativePath.startsWith(prefix, ignoreCase = true) ||
                        it.bucketName.equals(prefix.trimEnd('/'), ignoreCase = true)
                }.sortedByDescending { it.dateModified }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { activeCategoryPrefix = null }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                }
                Text(prefix.trimEnd('/'), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                SourceBadgeChip("DEVICE")
            }
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(matching, key = { it.uriString }) { item ->
                    IndexedDeviceRow(
                        item = item,
                        onClick = { onOpenDeviceFile(item.uriString, item.mimeType, item.displayName) },
                        onShare = {
                            runCatching {
                                context.startActivity(mediaRepository.buildShareUriIntent(Uri.parse(item.uriString), item.mimeType, item.displayName))
                            }
                        }
                    )
                }
            }
        } else {
            val quickDirs = listOf(
                "Download/" to "Downloads",
                "Documents/" to "Documents",
                "Pictures/" to "Pictures",
                "DCIM/" to "DCIM / Camera",
                "Movies/" to "Movies",
                "Music/" to "Music",
                "Pictures/Screenshots/" to "Screenshots",
                "Recordings/" to "Recordings"
            )
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Device Storage", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Row {
                            IconButton(onClick = { MediaIndexWorker.enqueueScan(context, true) }) {
                                Icon(Icons.Rounded.Refresh, "Rescan")
                            }
                            OutlinedButton(onClick = { treePickerLauncher.launch(null) }) {
                                Icon(Icons.Rounded.CreateNewFolder, null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Grant Folder")
                            }
                        }
                    }
                }

                if (safRoots.isNotEmpty()) {
                    item {
                        Text("Granted Folders & SD Card (SAF)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    items(safRoots, key = { it.treeUri }) { root ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable {
                                safStack.add(Uri.parse(root.treeUri) to root.displayName)
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.SdStorage, null, tint = MaterialTheme.colorScheme.secondary)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(root.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        if (root.isAccessible) "Persistent SAF access" else "Access revoked — re-grant",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (root.isAccessible) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                                    )
                                }
                                SourceBadgeChip("SAF")
                                IconButton(onClick = { scope.launch { safRepository.removeTreeRoot(root.treeUri) } }) {
                                    Icon(Icons.Rounded.Delete, "Remove root", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Shared Device Folders (MediaStore)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }

                items(quickDirs) { (prefix, label) ->
                    val count = allIndexed.count {
                        it.relativePath.startsWith(prefix, ignoreCase = true) ||
                            it.bucketName.equals(label, ignoreCase = true)
                    }
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { activeCategoryPrefix = prefix },
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.PhoneAndroid, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text("$count indexed items", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            SourceBadgeChip("DEVICE")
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
    onDelete: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val ext = FileTypeResolver.extractExtension(entry.name)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (entry.isDirectory) {
            Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(38.dp).padding(4.dp))
        } else {
            FileIconBadge(FileTypeResolver.resolveCategory(ext, entry.mimeType), ext, 38.dp)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(entry.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (entry.isDirectory) "Folder" else "${FileTypeResolver.formatSize(entry.sizeBytes)} · ${formatTimestamp(entry.lastModified)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (!entry.isDirectory) {
            Box {
                IconButton(onClick = { expanded = true }) { Icon(Icons.Rounded.MoreVert, "Options") }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    DropdownMenuItem(text = { Text("Share") }, leadingIcon = { Icon(Icons.Rounded.Share, null) }, onClick = { expanded = false; onShare() })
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
    onShare: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FileIconBadge(FileTypeResolver.resolveCategory(item.extension, item.mimeType), item.extension, 40.dp)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(item.displayName, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${FileTypeResolver.formatSize(item.sizeBytes)} · ${item.relativePath.ifBlank { item.bucketName }}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onShare) {
            Icon(Icons.Rounded.Share, "Share", modifier = Modifier.size(18.dp))
        }
    }
}
