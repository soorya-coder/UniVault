package com.univault.app.ui.trash

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.univault.app.data.repository.VaultRepository
import com.univault.app.domain.util.FileTypeResolver
import com.univault.app.ui.components.EmptyStateView
import com.univault.app.ui.components.IosFolderGlyph
import com.univault.app.ui.components.IosGroupedSection
import com.univault.app.ui.components.IosInsetDivider
import com.univault.app.ui.components.SmartFileIcon
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(
    repository: VaultRepository,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val trashedFiles by repository.observeTrashedFiles().collectAsStateWithLifecycle(initialValue = emptyList())
    val trashedFolders by repository.observeTrashedFolders().collectAsStateWithLifecycle(initialValue = emptyList())
    var showEmptyConfirm by remember { mutableStateOf(false) }

    fun daysLeft(trashedAt: Long?): Int {
        if (trashedAt == null) return 30
        val elapsedDays = ((System.currentTimeMillis() - trashedAt) / (24L * 60L * 60L * 1000L)).toInt()
        return (30 - elapsedDays).coerceIn(0, 30)
    }

    val isEmpty = trashedFiles.isEmpty() && trashedFolders.isEmpty()

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Recently Deleted") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = MaterialTheme.colorScheme.primary)
                    }
                },
                actions = {
                    if (!isEmpty) {
                        TextButton(onClick = { showEmptyConfirm = true }) {
                            Text("Empty", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            )
        }
    ) { padding ->
        if (isEmpty) {
            EmptyStateView(
                icon = Icons.Rounded.RestoreFromTrash,
                title = "Trash is empty",
                subtitle = "Deleted items stay here for 30 days before they are permanently removed.",
                modifier = Modifier.fillMaxSize().padding(padding)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    Text(
                        "Items in Recently Deleted are automatically removed after 30 days.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }

                if (trashedFolders.isNotEmpty()) {
                    item {
                        IosGroupedSection(header = "Folders (${trashedFolders.size})") {
                            trashedFolders.forEachIndexed { idx, folder ->
                                if (idx > 0) IosInsetDivider(leadingInset = 64.dp)
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IosFolderGlyph(folder.colorHex, folder.iconKey, 38.dp)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(folder.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${daysLeft(folder.trashedAt)} days left", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = {
                                        scope.launch {
                                            repository.restoreFromTrash(emptyList(), listOf(folder.id))
                                            snackbarHostState.showSnackbar("Restored ${folder.name}")
                                        }
                                    }) {
                                        Icon(Icons.Rounded.RestoreFromTrash, "Restore", tint = MaterialTheme.colorScheme.primary)
                                    }
                                    IconButton(onClick = {
                                        scope.launch {
                                            repository.permanentlyDelete(emptyList(), listOf(folder.id))
                                            snackbarHostState.showSnackbar("Permanently deleted")
                                        }
                                    }) {
                                        Icon(Icons.Rounded.DeleteForever, "Delete forever", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }

                if (trashedFiles.isNotEmpty()) {
                    item {
                        IosGroupedSection(header = "Files (${trashedFiles.size})") {
                            trashedFiles.forEachIndexed { idx, file ->
                                if (idx > 0) IosInsetDivider(leadingInset = 66.dp)
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SmartFileIcon(file.name, file.mimeType, thumbnailUri = file.storagePath, size = 40.dp)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(file.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${FileTypeResolver.formatSize(file.sizeBytes)} · ${daysLeft(file.trashedAt)} days left",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = {
                                        scope.launch {
                                            repository.restoreFromTrash(listOf(file.id), emptyList())
                                            snackbarHostState.showSnackbar("Restored ${file.name}")
                                        }
                                    }) {
                                        Icon(Icons.Rounded.RestoreFromTrash, "Restore", tint = MaterialTheme.colorScheme.primary)
                                    }
                                    IconButton(onClick = {
                                        scope.launch {
                                            repository.permanentlyDelete(listOf(file.id), emptyList())
                                            snackbarHostState.showSnackbar("Permanently deleted")
                                        }
                                    }) {
                                        Icon(Icons.Rounded.DeleteForever, "Delete forever", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEmptyConfirm) {
        AlertDialog(
            onDismissRequest = { showEmptyConfirm = false },
            title = { Text("Empty Trash?") },
            text = { Text("This will permanently delete all ${trashedFiles.size + trashedFolders.size} item(s). This action cannot be undone.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        showEmptyConfirm = false
                        scope.launch {
                            repository.emptyTrash(trashedFiles.map { it.id }, trashedFolders.map { it.id })
                            snackbarHostState.showSnackbar("Trash emptied")
                        }
                    }
                ) { Text("Delete Forever") }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyConfirm = false }) { Text("Cancel") }
            }
        )
    }
}
