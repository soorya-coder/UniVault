package com.univault.app

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.univault.app.data.local.prefs.UserSettings
import com.univault.app.domain.model.FileItem
import com.univault.app.domain.model.FolderItem
import com.univault.app.domain.util.FileTypeResolver
import com.univault.app.ui.components.BreadcrumbBar
import com.univault.app.ui.components.EmptyStateView
import com.univault.app.ui.components.IosFolderGlyph
import com.univault.app.ui.components.IosInsetDivider
import com.univault.app.ui.components.SmartFileIcon
import com.univault.app.ui.components.formatTimestamp
import com.univault.app.ui.theme.UniVaultTheme
import java.io.File

/**
 * Handles Intent.ACTION_GET_CONTENT and Intent.ACTION_PICK so UniVault appears inside
 * Chrome, GitHub, Gmail, WhatsApp, and any Android app's file chooser bottom sheet.
 * Returns FileProvider content:// URIs with temporary read permission.
 */
class PickerActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val allowMultiple = intent?.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false) == true
        val requestedMime = intent?.type?.takeIf { it.isNotBlank() } ?: "*/*"
        val extraMimes = intent?.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)
            ?.filter { it.isNotBlank() }
            ?.takeIf { it.isNotEmpty() }

        val container = (application as UniVaultApp).container

        setContent {
            val settings by container.settingsRepository.settings.collectAsStateWithLifecycle(
                initialValue = UserSettings()
            )
            UniVaultTheme(themeMode = settings.themeMode) {
                UniVaultPickerScreen(
                    container = container,
                    allowMultiple = allowMultiple,
                    requestedMime = requestedMime,
                    extraMimes = extraMimes,
                    onCancel = {
                        setResult(Activity.RESULT_CANCELED)
                        finish()
                    },
                    onReturnFiles = { chosen ->
                        returnSelectedFiles(chosen)
                    }
                )
            }
        }
    }

    private fun returnSelectedFiles(files: List<FileItem>) {
        if (files.isEmpty()) {
            setResult(Activity.RESULT_CANCELED)
            finish()
            return
        }
        val storage = (application as UniVaultApp).container.storage
        val uris = mutableListOf<Pair<Uri, String>>()
        for (item in files) {
            val f = File(item.storagePath)
            if (f.exists()) {
                runCatching {
                    val uri = storage.getShareableUri(f)
                    uris.add(uri to item.mimeType.ifBlank { FileTypeResolver.resolveMimeType(item.name) })
                }
            }
        }
        if (uris.isEmpty()) {
            setResult(Activity.RESULT_CANCELED)
            finish()
            return
        }

        val result = Intent().apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (uris.size == 1) {
                val (uri, mime) = uris.first()
                setDataAndType(uri, mime)
                clipData = ClipData.newRawUri(files.first().name, uri)
            } else {
                val first = uris.first()
                val clip = ClipData.newRawUri(files.first().name, first.first)
                for (i in 1 until uris.size) {
                    clip.addItem(ClipData.Item(uris[i].first))
                }
                clipData = clip
                type = "*/*"
            }
        }
        setResult(Activity.RESULT_OK, result)
        finish()
    }
}

private fun matchesMimeFilter(file: FileItem, requestedMime: String, extraMimes: List<String>?): Boolean {
    val filters = extraMimes ?: listOf(requestedMime)
    if (filters.any { it == "*/*" || it.isBlank() }) return true
    val fileMime = file.mimeType.ifBlank { FileTypeResolver.resolveMimeType(file.name) }.lowercase()
    return filters.any { pattern ->
        val p = pattern.lowercase().trim()
        when {
            p == "*/*" -> true
            p.endsWith("/*") -> fileMime.startsWith(p.removeSuffix("*"))
            else -> fileMime == p
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UniVaultPickerScreen(
    container: com.univault.app.di.AppContainer,
    allowMultiple: Boolean,
    requestedMime: String,
    extraMimes: List<String>?,
    onCancel: () -> Unit,
    onReturnFiles: (List<FileItem>) -> Unit
) {
    val repository = container.repository
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Folders (exact app hierarchy), 1 = All Files
    var currentFolderId by remember { mutableStateOf<Long?>(null) }
    var breadcrumbs by remember { mutableStateOf<List<FolderItem>>(emptyList()) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedFiles by remember { mutableStateOf<Map<Long, FileItem>>(emptyMap()) }

    val allFiles by repository.observeAllFiles().collectAsStateWithLifecycle(initialValue = emptyList())
    val folders by repository.observeFoldersInParent(currentFolderId).collectAsStateWithLifecycle(initialValue = emptyList())
    val folderFiles by repository.observeFilesInFolder(currentFolderId).collectAsStateWithLifecycle(initialValue = emptyList())

    LaunchedEffect(currentFolderId) {
        breadcrumbs = repository.getBreadcrumbs(currentFolderId)
    }

    val filteredAllFiles = remember(allFiles, searchQuery, requestedMime, extraMimes) {
        allFiles
            .filter { matchesMimeFilter(it, requestedMime, extraMimes) }
            .filter {
                searchQuery.isBlank() || it.name.contains(searchQuery, ignoreCase = true)
            }
            .sortedByDescending { it.modifiedAt }
    }

    val filteredFolderFiles = remember(folderFiles, searchQuery, requestedMime, extraMimes) {
        folderFiles
            .filter { matchesMimeFilter(it, requestedMime, extraMimes) }
            .filter {
                searchQuery.isBlank() || it.name.contains(searchQuery, ignoreCase = true)
            }
    }

    val filteredFolders = remember(folders, searchQuery) {
        if (searchQuery.isBlank()) folders
        else folders.filter { it.name.contains(searchQuery, ignoreCase = true) }
    }

    fun handleFileTap(file: FileItem) {
        if (!allowMultiple) {
            onReturnFiles(listOf(file))
        } else {
            selectedFiles = if (file.id in selectedFiles) {
                selectedFiles - file.id
            } else {
                selectedFiles + (file.id to file)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            if (allowMultiple) "Select files" else "Select file",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "UniVault · ${if (requestedMime == "*/*" && extraMimes == null) "All files" else (extraMimes?.joinToString(", ") ?: requestedMime)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (activeTab == 0 && currentFolderId != null) {
                            currentFolderId = breadcrumbs.dropLast(1).lastOrNull()?.id
                        } else {
                            onCancel()
                        }
                    }) {
                        Icon(
                            if (activeTab == 0 && currentFolderId != null) Icons.AutoMirrored.Rounded.ArrowBack
                            else Icons.Rounded.Close,
                            contentDescription = "Close"
                        )
                    }
                },
                actions = {
                    IconButton(onClick = {
                        showSearch = !showSearch
                        if (!showSearch) searchQuery = ""
                    }) {
                        Icon(if (showSearch) Icons.Rounded.Close else Icons.Rounded.Search, "Search")
                    }
                }
            )
        },
        bottomBar = {
            if (allowMultiple && selectedFiles.isNotEmpty()) {
                Surface(
                    tonalElevation = 0.dp,
                    shadowElevation = 6.dp,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "${selectedFiles.size} selected",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Button(
                            onClick = { onReturnFiles(selectedFiles.values.toList()) },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Select (${selectedFiles.size})")
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            AnimatedVisibility(visible = showSearch) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search files in UniVault...") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            TabRow(selectedTabIndex = activeTab) {
                Tab(
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    text = { Text("Folders") }
                )
                Tab(
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    text = { Text("All Files (${filteredAllFiles.size})") }
                )
            }

            if (activeTab == 1) {
                if (filteredAllFiles.isEmpty()) {
                    EmptyStateView(
                        icon = Icons.Rounded.FolderOpen,
                        title = "No matching files",
                        subtitle = "Import files into UniVault or clear your search filter.",
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 84.dp)
                    ) {
                        items(filteredAllFiles, key = { "all_${it.id}" }) { file ->
                            PickerFileRow(
                                file = file,
                                selected = file.id in selectedFiles,
                                onClick = { handleFileTap(file) }
                            )
                        }
                    }
                }
            } else {
                BreadcrumbBar(
                    breadcrumbs = breadcrumbs,
                    onNavigate = { currentFolderId = it }
                )
                if (filteredFolders.isEmpty() && filteredFolderFiles.isEmpty()) {
                    EmptyStateView(
                        icon = Icons.Rounded.FolderOpen,
                        title = "Empty folder",
                        subtitle = "No matching files inside this folder.",
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 84.dp)
                    ) {
                        items(filteredFolders, key = { "dir_${it.id}" }) { folder ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { currentFolderId = folder.id }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IosFolderGlyph(folder.colorHex, folder.iconKey, 40.dp)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        folder.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${folder.itemCount} items",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IosInsetDivider(leadingInset = 68.dp)
                        }
                        items(filteredFolderFiles, key = { "ff_${it.id}" }) { file ->
                            PickerFileRow(
                                file = file,
                                selected = file.id in selectedFiles,
                                onClick = { handleFileTap(file) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerFileRow(
    file: FileItem,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.surface
            )
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selected) {
            Box(
                modifier = Modifier.size(42.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            }
        } else {
            SmartFileIcon(
                fileName = file.name,
                mimeType = file.mimeType,
                thumbnailUri = file.storagePath,
                size = 42.dp
            )
        }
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
                "${formatTimestamp(file.modifiedAt)} · ${FileTypeResolver.formatSize(file.sizeBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
    IosInsetDivider(leadingInset = 70.dp)
}
