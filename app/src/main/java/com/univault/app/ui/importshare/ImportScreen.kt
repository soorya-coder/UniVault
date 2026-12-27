package com.univault.app.ui.importshare

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.univault.app.data.repository.VaultRepository
import com.univault.app.data.worker.NotificationHelper
import com.univault.app.domain.model.FileCategory
import com.univault.app.domain.model.IncomingSharedFile
import com.univault.app.domain.util.FileTypeResolver
import com.univault.app.ui.components.CreateFolderDialog
import com.univault.app.ui.components.FileIconBadge
import com.univault.app.ui.components.FolderPickerSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportScreen(
    repository: VaultRepository,
    incomingFiles: List<IncomingSharedFile>,
    defaultFolderId: Long?,
    openImmediatelyAfterSingle: Boolean,
    sourceLabel: String = "Shared",
    onCancel: () -> Unit,
    onOpenWithoutImport: (IncomingSharedFile) -> Unit = {},
    onImportComplete: (importedFileIds: List<Long>, targetFolderId: Long?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val allFolders by repository.observeAllFolders().collectAsStateWithLifecycle(initialValue = emptyList())

    val editableItems = remember(incomingFiles) {
        mutableStateListOf<IncomingSharedFile>().apply { addAll(incomingFiles) }
    }

    var selectedFolderId by remember(defaultFolderId) { mutableStateOf(defaultFolderId) }
    var showFolderPicker by remember { mutableStateOf(false) }
    var showCreateFolder by remember { mutableStateOf(false) }
    var isImporting by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var statusText by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showDuplicateConfirm by remember { mutableStateOf(false) }

    val selectedFolderName = allFolders.firstOrNull { it.id == selectedFolderId }?.name ?: "Vault Root"

    // Recheck duplicates whenever target folder or filenames change
    LaunchedEffect(selectedFolderId, editableItems.map { it.editableName }) {
        editableItems.forEachIndexed { idx, item ->
            val dup = repository.hasDuplicateFileName(item.editableName, selectedFolderId)
            if (dup != item.hasDuplicate) {
                editableItems[idx] = item.copy(hasDuplicate = dup)
            }
        }
    }

    fun executeImport(overwrite: Boolean) {
        isImporting = true
        errorMessage = null
        scope.launch {
            val savedIds = mutableListOf<Long>()
            val total = editableItems.size.coerceAtLeast(1)
            for ((idx, item) in editableItems.withIndex()) {
                statusText = "Importing ${item.editableName} (${idx + 1}/$total)..."
                val res = repository.importUriToFolder(
                    uri = item.sourceUri,
                    desiredName = item.editableName,
                    folderId = selectedFolderId,
                    sourceApp = sourceLabel,
                    overwriteExisting = overwrite
                ) { copied, size ->
                    val fileFrac = if (size > 0) copied.toFloat() / size.toFloat() else 0.5f
                    progress = (idx + fileFrac) / total.toFloat()
                }
                res.onSuccess { savedIds.add(it.id) }
                    .onFailure { errorMessage = it.message ?: "Failed to import ${item.editableName}" }
            }
            isImporting = false
            progress = 1f
            if (savedIds.isNotEmpty()) {
                NotificationHelper.showImportSuccess(context, savedIds.size, selectedFolderName)
                onImportComplete(savedIds, selectedFolderId)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(if (editableItems.size == 1) "Open or Import" else "Import ${editableItems.size} Files")
                },
                navigationIcon = {
                    IconButton(onClick = onCancel, enabled = !isImporting) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cancel")
                    }
                },
                actions = {
                    if (editableItems.isNotEmpty()) {
                        TextButton(
                            onClick = { onOpenWithoutImport(editableItems.first()) },
                            enabled = !isImporting
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Open")
                        }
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
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("Destination Folder", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(selectedFolderName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                }
                                Row {
                                    IconButton(onClick = { showCreateFolder = true }) {
                                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = "New folder")
                                    }
                                    TextButton(onClick = { showFolderPicker = true }) {
                                        Text("Change")
                                    }
                                }
                            }
                        }
                    }
                }

                itemsIndexed(editableItems, key = { _, it -> it.id }) { idx, item ->
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                FileIconBadge(item.category, item.extension, 42.dp)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "${item.category.displayName} · ${FileTypeResolver.formatSize(item.sizeBytes)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        item.mimeType,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = item.editableName,
                                onValueChange = { newName ->
                                    editableItems[idx] = item.copy(editableName = newName)
                                },
                                label = { Text("Filename") },
                                singleLine = true,
                                enabled = !isImporting,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (item.hasDuplicate) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Warning, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        "A file with this name already exists in $selectedFolderName.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }

                            // Inline preview when single file and supported
                            if (editableItems.size == 1) {
                                Spacer(modifier = Modifier.height(10.dp))
                                ImportPreviewBox(item = item)
                            }
                        }
                    }
                }

                errorMessage?.let { err ->
                    item {
                        Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            if (isImporting) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(statusText, style = MaterialTheme.typography.labelMedium)
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (editableItems.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { onOpenWithoutImport(editableItems.first()) },
                        enabled = !isImporting,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Just Open")
                    }
                } else {
                    OutlinedButton(
                        onClick = onCancel,
                        enabled = !isImporting,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Cancel")
                    }
                }
                Button(
                    onClick = {
                        if (editableItems.any { it.hasDuplicate }) {
                            showDuplicateConfirm = true
                        } else {
                            executeImport(overwrite = false)
                        }
                    },
                    enabled = !isImporting && editableItems.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.SaveAlt, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (editableItems.size == 1) "Import" else "Import All")
                }
            }
        }
    }

    if (showFolderPicker) {
        FolderPickerSheet(
            title = "Select Destination Folder",
            folders = allFolders,
            onDismiss = { showFolderPicker = false },
            onSelect = { folderId ->
                selectedFolderId = folderId
                showFolderPicker = false
            }
        )
    }

    if (showCreateFolder) {
        CreateFolderDialog(
            title = "Create Destination Folder",
            onDismiss = { showCreateFolder = false },
            onConfirm = { name, color, icon ->
                showCreateFolder = false
                scope.launch {
                    repository.createFolder(name, selectedFolderId, color, icon).onSuccess { newId ->
                        selectedFolderId = newId
                    }
                }
            }
        )
    }

    if (showDuplicateConfirm) {
        AlertDialog(
            onDismissRequest = { showDuplicateConfirm = false },
            title = { Text("Duplicate Filename") },
            text = { Text("One or more files already exist in $selectedFolderName. Would you like to keep both (auto-rename) or replace existing files?") },
            confirmButton = {
                Button(onClick = {
                    showDuplicateConfirm = false
                    executeImport(overwrite = false)
                }) {
                    Text("Keep Both")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showDuplicateConfirm = false
                    executeImport(overwrite = true)
                }) {
                    Text("Replace")
                }
            }
        )
    }
}

@Composable
private fun ImportPreviewBox(item: IncomingSharedFile) {
    val context = LocalContext.current
    var textSnippet by remember(item.sourceUri) { mutableStateOf<String?>(null) }
    var imagePreview by remember(item.sourceUri) { mutableStateOf<android.graphics.Bitmap?>(null) }

    LaunchedEffect(item.sourceUri) {
        withContext(Dispatchers.IO) {
            when {
                item.category == FileCategory.IMAGES -> {
                    runCatching {
                        val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                        context.contentResolver.openInputStream(item.sourceUri)?.use { ins ->
                            imagePreview = BitmapFactory.decodeStream(ins, null, opts)
                        }
                    }
                }
                item.category == FileCategory.CODE || item.category == FileCategory.DOCUMENTS ||
                    item.extension in setOf("txt", "md", "json", "xml", "csv", "log", "ipynb", "yaml", "yml") -> {
                    runCatching {
                        context.contentResolver.openInputStream(item.sourceUri)?.use { ins ->
                            val buf = ByteArray(1200)
                            val read = ins.read(buf)
                            if (read > 0) textSnippet = String(buf, 0, read, Charsets.UTF_8)
                        }
                    }
                }
            }
        }
    }

    imagePreview?.let { bmp ->
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = "Preview",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .clip(RoundedCornerShape(12.dp))
        )
    }

    textSnippet?.let { snippet ->
        Card(
            shape = RoundedCornerShape(10.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Text(
                text = snippet,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                maxLines = 10,
                modifier = Modifier.padding(10.dp)
            )
        }
    }
}
