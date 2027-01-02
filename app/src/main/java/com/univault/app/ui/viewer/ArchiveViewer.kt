package com.univault.app.ui.viewer

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.univault.app.data.archive.ArchiveImageQueue
import com.univault.app.data.archive.ArchivePreviewHolder
import com.univault.app.data.archive.ArchiveService
import com.univault.app.data.archive.SafArchiveExporter
import com.univault.app.data.archive.SiblingFileQueue
import com.univault.app.data.archive.SiblingFileRef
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

private data class ArchiveDisplayRow(
    val key: String,
    val name: String,
    val fullPath: String,
    val isDirectory: Boolean,
    val childCount: Int = 0,
    val entry: ArchiveEntryItem? = null
)

private fun normalizeArchivePath(raw: String): String =
    raw.replace('\\', '/').removePrefix("./").trimStart('/')

private fun buildArchiveRowsForDirectory(
    allEntries: List<ArchiveEntryItem>,
    currentDir: String
): List<ArchiveDisplayRow> {
    val prefix = normalizeArchivePath(currentDir).let { if (it.isEmpty() || it.endsWith('/')) it else "$it/" }
    val folders = LinkedHashMap<String, MutableSet<String>>() // folderName -> direct child names
    val files = mutableListOf<ArchiveDisplayRow>()

    for (entry in allEntries) {
        val norm = normalizeArchivePath(entry.path)
        if (norm.isEmpty()) continue
        if (!norm.startsWith(prefix)) continue
        val remainder = norm.removePrefix(prefix)
        if (remainder.isEmpty()) continue

        val slashIdx = remainder.indexOf('/')
        if (slashIdx >= 0) {
            val folderName = remainder.substring(0, slashIdx)
            if (folderName.isNotEmpty()) {
                val children = folders.getOrPut(folderName) { linkedSetOf() }
                val afterFolder = remainder.substring(slashIdx + 1)
                if (afterFolder.isNotEmpty()) {
                    children.add(afterFolder.substringBefore('/'))
                }
            }
        } else if (entry.isDirectory) {
            folders.getOrPut(remainder) { linkedSetOf() }
        } else {
            files.add(
                ArchiveDisplayRow(
                    key = "f:$norm",
                    name = remainder,
                    fullPath = entry.path,
                    isDirectory = false,
                    entry = entry
                )
            )
        }
    }

    val folderRows = folders.entries
        .map { (name, children) ->
            val path = "$prefix$name/"
            ArchiveDisplayRow(
                key = "d:$path",
                name = name,
                fullPath = path,
                isDirectory = true,
                childCount = children.size
            )
        }
        .sortedBy { it.name.lowercase() }

    val fileRows = files.sortedBy { it.name.lowercase() }
    return folderRows + fileRows
}

@Composable
fun ArchiveViewer(
    fileItem: FileItem,
    archiveService: ArchiveService,
    repository: VaultRepository,
    searchQuery: String,
    onOpenExtractedFile: (Long) -> Unit,
    onMessage: (String) -> Unit,
    onOpenPreviewUri: ((uriString: String, mimeType: String, displayName: String) -> Unit)? = null,
    onOpenArchiveImageViewer: (() -> Unit)? = null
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
        onMessage = onMessage,
        onOpenPreviewUri = onOpenPreviewUri,
        onOpenArchiveImageViewer = onOpenArchiveImageViewer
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
    onMessage: (String) -> Unit,
    onOpenPreviewUri: ((uriString: String, mimeType: String, displayName: String) -> Unit)? = null,
    onOpenArchiveImageViewer: (() -> Unit)? = null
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

    // Hierarchical navigation state preserved across child file opens
    var currentDir by rememberSaveable(archiveFile.absolutePath) { mutableStateOf("") }

    fun navigateUp() {
        val trimmed = currentDir.trimEnd('/')
        val parent = trimmed.substringBeforeLast('/', "")
        currentDir = if (parent.isEmpty()) "" else "$parent/"
    }

    BackHandler(enabled = currentDir.isNotEmpty()) {
        navigateUp()
    }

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

    val allEntries = entries!!
    val visibleRows = remember(allEntries, currentDir, searchQuery) {
        if (searchQuery.isNotBlank()) {
            allEntries
                .filter { it.path.contains(searchQuery, ignoreCase = true) }
                .map { entry ->
                    val norm = normalizeArchivePath(entry.path)
                    val path = if (entry.isDirectory && !norm.endsWith('/')) "$norm/" else norm
                    ArchiveDisplayRow(
                        key = if (entry.isDirectory) "sd:$path" else "sf:$norm",
                        name = entry.name.ifEmpty { norm.trimEnd('/').substringAfterLast('/') },
                        fullPath = if (entry.isDirectory) path else entry.path,
                        isDirectory = entry.isDirectory,
                        entry = if (entry.isDirectory) null else entry
                    )
                }
        } else {
            buildArchiveRowsForDirectory(allEntries, currentDir)
        }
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
                            "${allEntries.count { !it.isDirectory }} files in archive",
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

                if (currentDir.isNotEmpty() && searchQuery.isBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { navigateUp() }, modifier = Modifier.size(36.dp)) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Parent folder",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = currentDir.trimEnd('/'),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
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

        if (visibleRows.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (searchQuery.isNotBlank()) "No matching entries" else "Empty folder",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 6.dp)
            ) {
                items(visibleRows, key = { it.key }) { row ->
                    val entry = row.entry
                    val ext = FileTypeResolver.extractExtension(row.name)
                    val cat = FileTypeResolver.resolveCategory(ext)
                    var showRowMenu by remember(row.key) { mutableStateOf(false) }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isBusy) {
                                if (row.isDirectory) {
                                    currentDir = row.fullPath.let { if (it.endsWith('/')) it else "$it/" }
                                } else if (entry != null) {
                                    if (entry.isEncrypted) {
                                        onMessage("Encrypted archive entry is not supported for direct preview")
                                    } else {
                                        val imgCb = onOpenArchiveImageViewer
                                        val isImage = FileTypeResolver.extractExtension(entry.name) in FileTypeResolver.imageExtensions
                                        if (isImage && imgCb != null) {
                                            val siblingImages = visibleRows.mapNotNull { r ->
                                                val e = r.entry ?: return@mapNotNull null
                                                if (!r.isDirectory && !e.isEncrypted && FileTypeResolver.extractExtension(e.name) in FileTypeResolver.imageExtensions) e else null
                                            }
                                            val hitIdx = siblingImages.indexOfFirst { it.path == entry.path }.coerceAtLeast(0)
                                            ArchivePreviewHolder.imageQueue = ArchiveImageQueue(
                                                archiveFile = archiveFile,
                                                archiveName = archiveName,
                                                password = password,
                                                entries = siblingImages.ifEmpty { listOf(entry) },
                                                initialIndex = hitIdx
                                            )
                                            imgCb()
                                            return@clickable
                                        }

                                        scope.launch {
                                            isBusy = true
                                            statusText = "Opening ${entry.name}..."
                                            val previewCb = onOpenPreviewUri
                                            if (previewCb != null) {
                                                val cacheKey = "${Integer.toHexString(archiveFile.absolutePath.hashCode())}_${Integer.toHexString(entry.path.hashCode())}"
                                                val previewDir = File(repository.storage.previewCacheDir, "apv_$cacheKey")
                                                archiveService.extractEntry(archiveFile, entry.path, previewDir, password)
                                                    .onSuccess { extracted ->
                                                        runCatching {
                                                            val siblingEntries = visibleRows.mapNotNull { r ->
                                                                val e = r.entry ?: return@mapNotNull null
                                                                val eExt = FileTypeResolver.extractExtension(e.name)
                                                                if (!r.isDirectory && !e.isEncrypted &&
                                                                    eExt !in FileTypeResolver.imageExtensions &&
                                                                    eExt !in FileTypeResolver.videoExtensions &&
                                                                    eExt !in FileTypeResolver.audioExtensions
                                                                ) e else null
                                                            }
                                                            val sibIdx = siblingEntries.indexOfFirst { it.path == entry.path }
                                                            if (sibIdx >= 0 && siblingEntries.size > 1) {
                                                                ArchivePreviewHolder.siblingQueue = SiblingFileQueue(
                                                                    items = siblingEntries.map { sib ->
                                                                        SiblingFileRef(
                                                                            displayName = sib.name,
                                                                            mimeType = FileTypeResolver.resolveMimeType(sib.name),
                                                                            uriProvider = {
                                                                                val sk = "${Integer.toHexString(archiveFile.absolutePath.hashCode())}_${Integer.toHexString(sib.path.hashCode())}"
                                                                                val sDir = File(repository.storage.previewCacheDir, "apv_$sk")
                                                                                archiveService.extractEntry(archiveFile, sib.path, sDir, password)
                                                                                    .getOrNull()
                                                                                    ?.let { f -> runCatching { repository.storage.getShareableUri(f) }.getOrNull() }
                                                                            }
                                                                        )
                                                                    },
                                                                    currentIndex = sibIdx
                                                                )
                                                            } else {
                                                                ArchivePreviewHolder.clearSiblingQueue()
                                                            }
                                                            val uri = repository.storage.getShareableUri(extracted)
                                                            val mime = FileTypeResolver.resolveMimeType(entry.name)
                                                            previewCb(uri.toString(), mime, entry.name)
                                                        }.onFailure { err ->
                                                            onMessage(err.message ?: "Could not preview ${entry.name}")
                                                        }
                                                    }
                                                    .onFailure { onMessage(it.message ?: "Could not extract entry") }
                                            } else {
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
                                            }
                                            statusText = null
                                            isBusy = false
                                        }
                                    }
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (row.isDirectory) {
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
                                row.name,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                if (row.isDirectory) {
                                    if (searchQuery.isNotBlank()) row.fullPath
                                    else "${row.childCount} item${if (row.childCount == 1) "" else "s"}"
                                } else if (entry != null) {
                                    if (searchQuery.isNotBlank()) "${entry.path} · ${FileTypeResolver.formatSize(entry.uncompressedSize)}"
                                    else FileTypeResolver.formatSize(entry.uncompressedSize)
                                } else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (entry?.isEncrypted == true) {
                            Icon(
                                Icons.Rounded.Lock,
                                "Encrypted",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        } else if (!row.isDirectory && entry != null) {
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
}
