package com.univault.app.ui.viewer

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.univault.app.data.archive.ArchiveService
import com.univault.app.data.repository.VaultRepository
import com.univault.app.data.worker.ExtractArchiveWorker
import com.univault.app.domain.model.ArchiveEntryItem
import com.univault.app.domain.model.FileItem
import com.univault.app.domain.util.FileTypeResolver
import com.univault.app.ui.components.FileIconBadge
import com.univault.app.ui.components.TextInputDialog
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun ArchiveViewer(
    fileItem: FileItem,
    archiveService: ArchiveService,
    repository: VaultRepository,
    searchQuery: String,
    onOpenExtractedFile: (Long) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val archiveFile = remember(fileItem.storagePath) { File(fileItem.storagePath) }

    var entries by remember(fileItem.id) { mutableStateOf<List<ArchiveEntryItem>?>(null) }
    var error by remember(fileItem.id) { mutableStateOf<String?>(null) }
    var password by remember(fileItem.id) { mutableStateOf<String?>(null) }
    var showPasswordDialog by remember { mutableStateOf(false) }

    LaunchedEffect(fileItem.id, password) {
        error = null
        entries = null
        archiveService.listEntries(archiveFile, password)
            .onSuccess { entries = it }
            .onFailure {
                val msg = it.message ?: "Could not open archive"
                error = msg
                if (msg.contains("password", true) || msg.contains("encrypt", true)) {
                    showPasswordDialog = true
                }
            }
    }

    if (showPasswordDialog) {
        TextInputDialog(
            title = "Password-Protected Archive",
            label = "Enter archive password",
            confirmText = "Unlock",
            onDismiss = { showPasswordDialog = false },
            onConfirm = { pw ->
                showPasswordDialog = false
                password = pw
            }
        )
    }

    if (error != null) {
        ViewerErrorState(error!!)
        return
    }
    if (entries == null) {
        ViewerLoadingState()
        return
    }

    val visible = remember(entries, searchQuery) {
        if (searchQuery.isBlank()) entries!!
        else entries!!.filter { it.path.contains(searchQuery, ignoreCase = true) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Archive, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("${entries!!.count { !it.isDirectory }} files in archive", style = MaterialTheme.typography.labelMedium)
                }
                Button(onClick = {
                    val req = OneTimeWorkRequestBuilder<ExtractArchiveWorker>()
                        .setInputData(
                            workDataOf(
                                ExtractArchiveWorker.KEY_ARCHIVE_FILE_ID to fileItem.id,
                                ExtractArchiveWorker.KEY_TARGET_FOLDER_ID to (fileItem.folderId ?: -1L),
                                ExtractArchiveWorker.KEY_PASSWORD to password
                            )
                        ).build()
                    WorkManager.getInstance(context).enqueue(req)
                    onMessage("Extracting archive in background...")
                }) {
                    Text("Extract All")
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 6.dp)
        ) {
            items(visible, key = { it.path }) { entry ->
                val ext = FileTypeResolver.extractExtension(entry.name)
                val cat = FileTypeResolver.resolveCategory(ext)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !entry.isDirectory && !entry.isEncrypted) {
                            scope.launch {
                                val tempDir = File(repository.storage.previewCacheDir, "inner_${fileItem.id}")
                                archiveService.extractEntry(archiveFile, entry.path, tempDir, password)
                                    .onSuccess { extracted ->
                                        repository.importLocalFile(
                                            source = extracted,
                                            desiredName = entry.name,
                                            folderId = fileItem.folderId,
                                            sourceApp = "Extracted from ${fileItem.name}"
                                        ).onSuccess { imported ->
                                            onOpenExtractedFile(imported.id)
                                        }
                                    }
                                    .onFailure { onMessage(it.message ?: "Could not extract entry") }
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (entry.isDirectory) {
                        Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(38.dp).padding(4.dp))
                    } else {
                        FileIconBadge(cat, ext, 38.dp)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(entry.name.ifEmpty { entry.path }, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (entry.isDirectory) entry.path else "${entry.path} · ${FileTypeResolver.formatSize(entry.uncompressedSize)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (entry.isEncrypted) {
                        Icon(Icons.Rounded.Lock, "Encrypted", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                    } else if (!entry.isDirectory) {
                        IconButton(onClick = {
                            scope.launch {
                                val tempDir = File(repository.storage.previewCacheDir, "single_${fileItem.id}")
                                archiveService.extractEntry(archiveFile, entry.path, tempDir, password)
                                    .onSuccess { extracted ->
                                        repository.importLocalFile(extracted, entry.name, fileItem.folderId, "Extracted from ${fileItem.name}")
                                            .onSuccess { onMessage("Extracted ${it.name}") }
                                    }
                                    .onFailure { onMessage(it.message ?: "Extraction failed") }
                            }
                        }) {
                            Icon(Icons.Rounded.Download, contentDescription = "Extract file")
                        }
                    }
                }
            }
        }
    }
}
