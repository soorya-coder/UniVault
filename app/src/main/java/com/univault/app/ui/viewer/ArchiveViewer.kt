package com.univault.app.ui.viewer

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import com.univault.app.data.archive.SafArchiveExporter
import com.univault.app.data.repository.VaultRepository
import com.univault.app.data.worker.ExtractArchiveWorker
import com.univault.app.domain.model.ArchiveEntryItem
import com.univault.app.domain.model.FileItem
import com.univault.app.domain.util.FileTypeResolver
import com.univault.app.ui.components.FileIconBadge
import com.univault.app.ui.components.TextInputDialog
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

@Composable
fun ArchiveViewer(
    fileItem: FileItem,
    archiveService: ArchiveService,
    repository: VaultRepository,
    searchQuery: String,
    onOpenExtractedFile: (Long) -> Unit,
    onMessage: (String) -> Unit
) {
    ArchiveViewerContent(
        archiveFile = remember(fileItem.storagePath) { File(fileItem.storagePath) },
        archiveName = fileItem.name,
        archiveService = archiveService,
        repository = repository,
        targetFolderId = fileItem.folderId,
        vaultArchiveFileId = fileItem.id,
        searchQuery = searchQuery,
        onOpenExtractedFile = onOpenExtractedFile,
        onMessage = onMessage
    )
}

@Composable
fun ArchiveViewerContent(
    archiveFile: File,
    archiveName: String,
    archiveService: ArchiveService,
    repository: VaultRepository,
    targetFolderId: Long?,
    vaultArchiveFileId: Long?,
    searchQuery: String,
    onOpenExtractedFile: (Long) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var entries by remember(archiveFile.absolutePath) { mutableStateOf<List<ArchiveEntryItem>?>(null) }
    var error by remember(archiveFile.absolutePath) { mutableStateOf<String?>(null) }
    var password by remember(archiveFile.absolutePath) { mutableStateOf<String?>(null) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var showExtractAllMenu by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var isBusy by remember { mutableStateOf(false) }

    // Pending single-entry or full archive export to a user-selected SAF folder
    var pendingEntryForDeviceSave by remember { mutableStateOf<ArchiveEntryItem?>(null) }
    var pendingExtractAllForDeviceSave by remember { mutableStateOf(false) }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        val singleEntry = pendingEntryForDeviceSave
        val extractAll = pendingExtractAllForDeviceSave
        pendingEntryForDeviceSave = null
        pendingExtractAllForDeviceSave = false
        if (treeUri == null) return@rememberLauncherForActivityResult

        scope.launch {
            isBusy = true
            try {
                if (extractAll) {
                    val tempDir = File(repository.storage.previewCacheDir, "ext_saf_${UUID.randomUUID()}")
                    statusText = "Extracting $archiveName..."
                    val extRes = archiveService.extractAll(archiveFile, tempDir, password) { count, name ->
                        statusText = "Extracting ($count): $name"
                    }
                    extRes.fold(
                        onSuccess = {
                            val subfolder = archiveName.substringBeforeLast('.', archiveName)
                            statusText = "Saving files to selected folder..."
                            SafArchiveExporter.saveDirectoryContentsToTree(
                                context = context,
                                treeUri = treeUri,
                                extractedRoot = tempDir,
                                subfolderName = subfolder
                            ) { cur, total, name ->
                                statusText = "Saving $cur/$total: $name"
                            }.onSuccess { saved ->
                                onMessage("Saved $saved file(s) to $subfolder")
                            }.onFailure { err ->
                                onMessage(err.message ?: "Failed to save files to folder")
                            }
                        },
                        onFailure = { err ->
                            onMessage(err.message ?: "Extraction failed")
                        }
                    )
                    runCatching { tempDir.deleteRecursively() }
                } else if (singleEntry != null) {
                    val tempDir = File(repository.storage.previewCacheDir, "one_saf_${UUID.randomUUID()}")
                    statusText = "Extracting ${singleEntry.name}..."
                    archiveService.extractEntry(archiveFile, singleEntry.path, tempDir, password)
                        .onSuccess { extracted ->
                            SafArchiveExporter.saveSingleFileToTree(
                                context = context,
                                treeUri = treeUri,
                                sourceFile = extracted,
                                displayName = singleEntry.name
                            ).onSuccess {
                                onMessage("Saved ${singleEntry.name} to selected folder")
                            }.onFailure { err ->
                                onMessage(err.message ?: "Could not save ${singleEntry.name}")
                            }
                        }
                        .onFailure { err ->
                            onMessage(err.message ?: "Could not extract ${singleEntry.name}")
                        }
                    runCatching { tempDir.deleteRecursively() }
                }
            } finally {
                statusText = null
                isBusy = false
            }
        }
    }

    LaunchedEffect(archiveFile.absolutePath, password) {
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

    fun extractAllToVault() {
        if (vaultArchiveFileId != null) {
            val req = OneTimeWorkRequestBuilder<ExtractArchiveWorker>()
                .setInputData(
                    workDataOf(
                        ExtractArchiveWorker.KEY_ARCHIVE_FILE_ID to vaultArchiveFileId,
                        ExtractArchiveWorker.KEY_TARGET_FOLDER_ID to (targetFolderId ?: -1L),
                        ExtractArchiveWorker.KEY_PASSWORD to password
                    )
                ).build()
            WorkManager.getInstance(context).enqueue(req)
            onMessage("Extracting archive to Vault in background...")
        } else {
            scope.launch {
                isBusy = true
                val tempDir = File(repository.storage.previewCacheDir, "ext_vault_${UUID.randomUUID()}")
                statusText = "Extracting $archiveName..."
                archiveService.extractAll(archiveFile, tempDir, password) { count, name ->
                    statusText = "Extracting ($count): $name"
                }.fold(
                    onSuccess = { extractedFiles ->
                        val folderName = archiveName.substringBeforeLast('.', archiveName)
                        val destFolderId = repository.createFolder(
                            name = folderName,
                            parentId = targetFolderId,
                            colorHex = "#F59E0B",
                            iconKey = "archive"
                        ).getOrNull() ?: targetFolderId
                        extractedFiles.forEachIndexed { idx, f ->
                            statusText = "Saving ${idx + 1}/${extractedFiles.size}: ${f.name}"
                            repository.importLocalFile(
                                source = f,
                                desiredName = f.name,
                                folderId = destFolderId,
                                sourceApp = "Extracted from $archiveName"
                            )
                        }
                        onMessage("Extracted ${extractedFiles.size} file(s) to Vault/$folderName")
                    },
                    onFailure = { onMessage(it.message ?: "Extraction failed") }
                )
                runCatching { tempDir.deleteRecursively() }
                statusText = null
                isBusy = false
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Archive, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "${entries!!.count { !it.isDirectory }} files in archive",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box {
                        Button(
                            enabled = !isBusy,
                            onClick = { showExtractAllMenu = true }
                        ) {
                            Text("Extract All")
                        }
                        DropdownMenu(
                            expanded = showExtractAllMenu,
                            onDismissRequest = { showExtractAllMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Save to Device Folder…") },
                                leadingIcon = { Icon(Icons.Rounded.FolderOpen, null) },
                                onClick = {
                                    showExtractAllMenu = false
                                    pendingEntryForDeviceSave = null
                                    pendingExtractAllForDeviceSave = true
                                    folderPickerLauncher.launch(null)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Save to Vault Folder") },
                                leadingIcon = { Icon(Icons.Rounded.SaveAlt, null) },
                                onClick = {
                                    showExtractAllMenu = false
                                    extractAllToVault()
                                }
                            )
                        }
                    }
                }
                if (isBusy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    statusText?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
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
                var showRowMenu by remember(entry.path) { mutableStateOf(false) }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !entry.isDirectory && !entry.isEncrypted && !isBusy) {
                            scope.launch {
                                isBusy = true
                                statusText = "Opening ${entry.name}..."
                                val tempDir = File(repository.storage.previewCacheDir, "inner_${UUID.randomUUID()}")
                                archiveService.extractEntry(archiveFile, entry.path, tempDir, password)
                                    .onSuccess { extracted ->
                                        repository.importLocalFile(
                                            source = extracted,
                                            desiredName = entry.name,
                                            folderId = targetFolderId,
                                            sourceApp = "Extracted from $archiveName"
                                        ).onSuccess { imported ->
                                            onOpenExtractedFile(imported.id)
                                        }.onFailure { err ->
                                            onMessage(err.message ?: "Could not open entry")
                                        }
                                    }
                                    .onFailure { onMessage(it.message ?: "Could not extract entry") }
                                runCatching { tempDir.deleteRecursively() }
                                statusText = null
                                isBusy = false
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (entry.isDirectory) {
                        Icon(
                            Icons.Rounded.Folder,
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(38.dp).padding(4.dp)
                        )
                    } else {
                        FileIconBadge(cat, ext, 38.dp)
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            entry.name.ifEmpty { entry.path },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            if (entry.isDirectory) entry.path else "${entry.path} · ${FileTypeResolver.formatSize(entry.uncompressedSize)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (entry.isEncrypted) {
                        Icon(
                            Icons.Rounded.Lock,
                            "Encrypted",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    } else if (!entry.isDirectory) {
                        Box {
                            IconButton(
                                enabled = !isBusy,
                                onClick = { showRowMenu = true }
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = "Save extracted file")
                            }
                            DropdownMenu(
                                expanded = showRowMenu,
                                onDismissRequest = { showRowMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Save to Device Folder…") },
                                    leadingIcon = { Icon(Icons.Rounded.FolderOpen, null) },
                                    onClick = {
                                        showRowMenu = false
                                        pendingExtractAllForDeviceSave = false
                                        pendingEntryForDeviceSave = entry
                                        folderPickerLauncher.launch(null)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Save to Vault") },
                                    leadingIcon = { Icon(Icons.Rounded.SaveAlt, null) },
                                    onClick = {
                                        showRowMenu = false
                                        scope.launch {
                                            isBusy = true
                                            statusText = "Extracting ${entry.name}..."
                                            val tempDir = File(repository.storage.previewCacheDir, "single_${UUID.randomUUID()}")
                                            archiveService.extractEntry(archiveFile, entry.path, tempDir, password)
                                                .onSuccess { extracted ->
                                                    repository.importLocalFile(
                                                        extracted,
                                                        entry.name,
                                                        targetFolderId,
                                                        "Extracted from $archiveName"
                                                    ).onSuccess { onMessage("Saved ${it.name} to Vault") }
                                                }
                                                .onFailure { onMessage(it.message ?: "Extraction failed") }
                                            runCatching { tempDir.deleteRecursively() }
                                            statusText = null
                                            isBusy = false
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
