package com.univault.app.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.univault.app.data.media.MediaRepository
import com.univault.app.data.player.MediaSessionHolder
import com.univault.app.data.repository.VaultRepository
import com.univault.app.domain.util.FileTypeResolver
import com.univault.app.ui.components.EmptyStateView
import com.univault.app.ui.components.IosFolderGlyph
import com.univault.app.ui.components.IosGroupedSection
import com.univault.app.ui.components.IosInsetDivider
import com.univault.app.ui.components.SmartFileIcon
import com.univault.app.ui.components.formatTimestamp
import com.univault.app.ui.home.CompactFileRow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    repository: VaultRepository,
    mediaRepository: MediaRepository? = null,
    onBack: () -> Unit,
    onOpenFile: (Long) -> Unit,
    onOpenFolder: (Long) -> Unit,
    onOpenDeviceFile: (uriString: String, mimeType: String, displayName: String) -> Unit = { _, _, _ -> },
    onOpenPhotoCollection: () -> Unit = {}
) {
    var query by remember { mutableStateOf("") }
    val files by repository.searchFiles(query).collectAsStateWithLifecycle(initialValue = emptyList())
    val folders by repository.searchFolders(query).collectAsStateWithLifecycle(initialValue = emptyList())
    val deviceResults = if (mediaRepository != null && query.isNotBlank()) {
        mediaRepository.searchMedia(query).collectAsStateWithLifecycle(initialValue = emptyList()).value
    } else emptyList()

    val matchingDeviceImages = remember(deviceResults) {
        deviceResults.filter { it.mediaType == "IMAGE" }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search files, folders, photos...") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Rounded.Clear, contentDescription = "Clear")
                                }
                            }
                        }
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            )
        }
    ) { padding ->
        if (query.isBlank()) {
            EmptyStateView(
                icon = Icons.Rounded.Search,
                title = "Search UniVault",
                subtitle = "Find documents, code, notebooks, archives, photos, and videos across your Vault and device.",
                modifier = Modifier.fillMaxSize().padding(padding)
            )
        } else if (files.isEmpty() && folders.isEmpty() && deviceResults.isEmpty()) {
            EmptyStateView(
                icon = Icons.Rounded.Search,
                title = "No matches for \"$query\"",
                subtitle = "Try a different keyword or file extension.",
                modifier = Modifier.fillMaxSize().padding(padding)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp)
            ) {
                if (folders.isNotEmpty()) {
                    item {
                        IosGroupedSection(header = "Folders (${folders.size})") {
                            folders.forEachIndexed { idx, folder ->
                                if (idx > 0) IosInsetDivider(leadingInset = 68.dp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenFolder(folder.id) }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IosFolderGlyph(folder.colorHex, folder.iconKey, 38.dp)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(folder.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                        Text("Vault Folder", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }

                if (files.isNotEmpty()) {
                    item {
                        IosGroupedSection(header = "Vault Files (${files.size})") {
                            files.forEachIndexed { idx, file ->
                                if (idx > 0) IosInsetDivider(leadingInset = 68.dp)
                                CompactFileRow(file = file, onClick = { onOpenFile(file.id) })
                            }
                        }
                    }
                }

                if (deviceResults.isNotEmpty()) {
                    item {
                        IosGroupedSection(header = "Device Files & Media (${deviceResults.size})") {
                            deviceResults.forEachIndexed { idx, item ->
                                if (idx > 0) IosInsetDivider(leadingInset = 68.dp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val imgIdx = matchingDeviceImages.indexOfFirst { it.uriString == item.uriString }
                                            if (imgIdx >= 0) {
                                                // Context-aware paging through ALL matching search result images!
                                                MediaSessionHolder.setPhotoQueue(matchingDeviceImages.map { it.uriString }, imgIdx)
                                                onOpenPhotoCollection()
                                            } else {
                                                onOpenDeviceFile(item.uriString, item.mimeType, item.displayName)
                                            }
                                        }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SmartFileIcon(item.displayName, item.mimeType, thumbnailUri = item.uriString, size = 42.dp)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${formatTimestamp(item.dateModified)} · ${FileTypeResolver.formatSize(item.sizeBytes)} · ${item.bucketName}",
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
