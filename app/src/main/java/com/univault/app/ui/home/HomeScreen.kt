package com.univault.app.ui.home

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    repository: VaultRepository,
    onOpenSearch: () -> Unit,
    onOpenFile: (Long) -> Unit,
    onOpenFolder: (Long?) -> Unit,
    onOpenCategory: (FileCategory) -> Unit,
    onImportPicker: () -> Unit
) {
    val stats by repository.observeStorageStats().collectAsStateWithLifecycle(
        initialValue = StorageStats(0, 0, 0, 0, 0, emptyMap(), 0)
    )
    val recentFiles by repository.observeRecentFiles(8).collectAsStateWithLifecycle(initialValue = emptyList())
    val favorites by repository.observeFavorites().collectAsStateWithLifecycle(initialValue = emptyList())
    val recentlyImported by repository.observeRecentlyImported(8).collectAsStateWithLifecycle(initialValue = emptyList())
    val recentFolders by repository.observeRecentFolders(6).collectAsStateWithLifecycle(initialValue = emptyList())
    val allFiles by repository.observeAllFiles().collectAsStateWithLifecycle(initialValue = emptyList())

    val categoryCounts = allFiles.groupingBy { it.category }.eachCount()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("UniVault", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            "Local & Private Document Workspace",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onImportPicker) {
                        Icon(Icons.Rounded.Add, contentDescription = "Import file")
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
                            "Search files, folders, extensions...",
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
                                Text(
                                    cat.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "$count files",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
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
                    SectionHeader("Recent Files")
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

            if (allFiles.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                    ) {
                        Column(modifier = Modifier.padding(20.dp)) {
                            Text("Your vault is ready", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "Share any file from WhatsApp, Gmail, Chrome, Drive, or Telegram directly to UniVault — or tap + above to import from device storage.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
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
            Text(
                folder.name,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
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
            Text(
                file.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "${FileTypeResolver.formatSize(file.sizeBytes)} · ${formatTimestamp(file.modifiedAt)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        if (showFavoriteBadge || file.isFavorite) {
            Icon(
                Icons.Rounded.Favorite,
                contentDescription = "Favorite",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
