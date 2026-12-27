package com.univault.app.ui.files

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import com.univault.app.data.local.prefs.SettingsRepository
import com.univault.app.data.local.prefs.UserSettings
import com.univault.app.data.media.MediaRepository
import com.univault.app.data.media.SafRepository
import com.univault.app.data.repository.VaultRepository
import com.univault.app.data.worker.CreateZipWorker
import com.univault.app.domain.model.FileItem
import com.univault.app.domain.model.FolderItem
import com.univault.app.domain.model.SortDirection
import com.univault.app.domain.model.SortOption
import com.univault.app.domain.model.UndoAction
import com.univault.app.domain.model.ViewLayout
import com.univault.app.domain.util.FileTypeResolver
import com.univault.app.ui.components.BreadcrumbBar
import com.univault.app.ui.components.CreateFolderDialog
import com.univault.app.ui.components.EmptyStateView
import com.univault.app.ui.components.FileDetailsSheet
import com.univault.app.ui.components.FileIconBadge
import com.univault.app.ui.components.FolderIconBadge
import com.univault.app.ui.components.FolderPickerSheet
import com.univault.app.ui.components.TextInputDialog
import com.univault.app.ui.components.formatTimestamp
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun FilesScreen(
    repository: VaultRepository,
    settingsRepository: SettingsRepository,
    mediaRepository: MediaRepository,
    safRepository: SafRepository,
    initialFolderId: Long?,
    onOpenFile: (Long) -> Unit,
    onOpenDeviceFile: (uriString: String, mimeType: String, displayName: String) -> Unit,
    onOpenSearch: () -> Unit,
    onImportPicker: (Long?) -> Unit,
    onOpenPhotoCollection: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = UserSettings())
    var activeSourceTab by remember(initialFolderId) { mutableStateOf(if (initialFolderId != null) 1 else 0) }
    var currentFolderId by remember(initialFolderId) { mutableStateOf(initialFolderId) }
    var breadcrumbs by remember { mutableStateOf<List<FolderItem>>(emptyList()) }

    val folders by repository.observeFoldersInParent(currentFolderId).collectAsStateWithLifecycle(initialValue = emptyList())
    val files by repository.observeFilesInFolder(currentFolderId).collectAsStateWithLifecycle(initialValue = emptyList())
    val allFolders by repository.observeAllFolders().collectAsStateWithLifecycle(initialValue = emptyList())

    var layout by remember { mutableStateOf(settings.defaultViewLayout) }
    var sortOption by remember { mutableStateOf(settings.defaultSortOption) }
    var sortDirection by remember { mutableStateOf(settings.defaultSortDirection) }
    var selectedFileIds by remember { mutableStateOf(setOf<Long>()) }
    var selectedFolderIds by remember { mutableStateOf(setOf<Long>()) }
    val inSelectionMode = selectedFileIds.isNotEmpty() || selectedFolderIds.isNotEmpty()

    var showSortMenu by remember { mutableStateOf(false) }
    var showAddMenu by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var renameTargetFile by remember { mutableStateOf<FileItem?>(null) }
    var renameTargetFolder by remember { mutableStateOf<FolderItem?>(null) }
    var editFolderAppearance by remember { mutableStateOf<FolderItem?>(null) }
    var detailsTargetFile by remember { mutableStateOf<FileItem?>(null) }
    var showMoveSheet by remember { mutableStateOf(false) }
    var showCopySheet by remember { mutableStateOf(false) }
    var showCreateZipDialog by remember { mutableStateOf(false) }

    LaunchedEffect(currentFolderId) {
        breadcrumbs = repository.getBreadcrumbs(currentFolderId)
        currentFolderId?.let { repository.touchFolder(it) }
        selectedFileIds = emptySet()
        selectedFolderIds = emptySet()
    }

    val visibleFolders = remember(folders, settings.showHiddenFiles, sortOption, sortDirection) {
        val filtered = if (settings.showHiddenFiles) folders else folders.filterNot { it.isHidden }
        val sorted = when (sortOption) {
            SortOption.NAME -> filtered.sortedBy { it.name.lowercase() }
            SortOption.DATE -> filtered.sortedBy { it.createdAt }
            SortOption.SIZE -> filtered.sortedBy { it.itemCount }
            SortOption.TYPE -> filtered.sortedBy { it.name.lowercase() }
        }
        if (sortDirection == SortDirection.DESC) sorted.reversed() else sorted
    }

    val visibleFiles = remember(files, settings.showHiddenFiles, sortOption, sortDirection) {
        val filtered = if (settings.showHiddenFiles) files else files.filterNot { it.isHidden }
        val sorted = when (sortOption) {
            SortOption.NAME -> filtered.sortedBy { it.name.lowercase() }
            SortOption.DATE -> filtered.sortedBy { it.modifiedAt }
            SortOption.SIZE -> filtered.sortedBy { it.sizeBytes }
            SortOption.TYPE -> filtered.sortedBy { it.extension.lowercase() }
        }
        if (sortDirection == SortDirection.DESC) sorted.reversed() else sorted
    }

    fun showUndoSnackbar(action: UndoAction) {
        scope.launch {
            val res = snackbarHostState.showSnackbar(
                message = action.message,
                actionLabel = "UNDO",
                duration = SnackbarDuration.Long
            )
            if (res == SnackbarResult.ActionPerformed) {
                repository.performUndo(action)
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (inSelectionMode) {
                TopAppBar(
                    title = { Text("${selectedFileIds.size + selectedFolderIds.size} selected") },
                    navigationIcon = {
                        IconButton(onClick = {
                            selectedFileIds = emptySet()
                            selectedFolderIds = emptySet()
                        }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear selection")
                        }
                    },
                    actions = {
                        if (selectedFileIds.isNotEmpty()) {
                            IconButton(onClick = { showCopySheet = true }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy")
                            }
                            IconButton(onClick = { showCreateZipDialog = true }) {
                                Icon(Icons.Rounded.FolderZip, contentDescription = "Create ZIP")
                            }
                        }
                        IconButton(onClick = { showMoveSheet = true }) {
                            Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = "Move")
                        }
                        IconButton(onClick = {
                            scope.launch {
                                val undo = repository.deleteItems(selectedFileIds.toList(), selectedFolderIds.toList())
                                selectedFileIds = emptySet()
                                selectedFolderIds = emptySet()
                                showUndoSnackbar(undo)
                            }
                        }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete")
                        }
                    }
                )
            } else {
                TopAppBar(
                    title = {
                        Text(
                            breadcrumbs.lastOrNull()?.name ?: "Files",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        if (currentFolderId != null) {
                            IconButton(onClick = {
                                currentFolderId = breadcrumbs.dropLast(1).lastOrNull()?.id
                            }) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Up")
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = onOpenSearch) {
                            Icon(Icons.Rounded.Search, contentDescription = "Search")
                        }
                        IconButton(onClick = {
                            layout = if (layout == ViewLayout.LIST) ViewLayout.GRID else ViewLayout.LIST
                        }) {
                            Icon(
                                if (layout == ViewLayout.LIST) Icons.Rounded.GridView else Icons.Rounded.ViewList,
                                contentDescription = "Toggle layout"
                            )
                        }
                        Box {
                            IconButton(onClick = { showSortMenu = true }) {
                                Icon(Icons.Rounded.Sort, contentDescription = "Sort")
                            }
                            DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                SortOption.entries.forEach { opt ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "${opt.label}${if (sortOption == opt) (if (sortDirection == SortDirection.ASC) " ↑" else " ↓") else ""}"
                                            )
                                        },
                                        onClick = {
                                            if (sortOption == opt) {
                                                sortDirection = if (sortDirection == SortDirection.ASC) SortDirection.DESC else SortDirection.ASC
                                            } else {
                                                sortOption = opt
                                                sortDirection = SortDirection.ASC
                                            }
                                            showSortMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            if (!inSelectionMode && activeSourceTab == 1) {
                Box {
                    FloatingActionButton(onClick = { showAddMenu = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add")
                    }
                    DropdownMenu(expanded = showAddMenu, onDismissRequest = { showAddMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("New Folder") },
                            leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) },
                            onClick = {
                                showAddMenu = false
                                showCreateFolderDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("New Text / Code File") },
                            leadingIcon = { Icon(Icons.Rounded.NoteAdd, null) },
                            onClick = {
                                showAddMenu = false
                                showNewFileDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Import from Device (SAF)") },
                            leadingIcon = { Icon(Icons.Rounded.UploadFile, null) },
                            onClick = {
                                showAddMenu = false
                                onImportPicker(currentFolderId)
                            }
                        )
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
            if (!inSelectionMode) {
                TabRow(selectedTabIndex = activeSourceTab) {
                    Tab(
                        selected = activeSourceTab == 0,
                        onClick = { activeSourceTab = 0 },
                        text = { Text("Device & SAF") }
                    )
                    Tab(
                        selected = activeSourceTab == 1,
                        onClick = { activeSourceTab = 1 },
                        text = { Text("Vault (Imported)") }
                    )
                }
            }

            if (activeSourceTab == 0 && !inSelectionMode) {
                DeviceExplorerPane(
                    mediaRepository = mediaRepository,
                    safRepository = safRepository,
                    onOpenDeviceFile = onOpenDeviceFile,
                    onOpenPhotoCollection = onOpenPhotoCollection,
                    onMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                )
            } else {
            BreadcrumbBar(
                breadcrumbs = breadcrumbs,
                onNavigate = { targetId -> currentFolderId = targetId }
            )

            if (visibleFolders.isEmpty() && visibleFiles.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Rounded.FolderOpen,
                    title = "Empty folder",
                    subtitle = "Create a folder, add a note/code file, or import files from any app.",
                    actionLabel = "Import file",
                    onAction = { onImportPicker(currentFolderId) },
                    modifier = Modifier.weight(1f)
                )
            } else if (layout == ViewLayout.LIST) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 96.dp)
                ) {
                    items(visibleFolders, key = { "folder_${it.id}" }) { folder ->
                        val selected = folder.id in selectedFolderIds
                        FolderListRow(
                            folder = folder,
                            selected = selected,
                            onClick = {
                                if (inSelectionMode) {
                                    selectedFolderIds = if (selected) selectedFolderIds - folder.id else selectedFolderIds + folder.id
                                } else {
                                    currentFolderId = folder.id
                                }
                            },
                            onLongClick = {
                                selectedFolderIds = if (selected) selectedFolderIds - folder.id else selectedFolderIds + folder.id
                            },
                            onRename = { renameTargetFolder = folder },
                            onCustomize = { editFolderAppearance = folder },
                            onMove = {
                                selectedFolderIds = setOf(folder.id)
                                showMoveSheet = true
                            },
                            onDelete = {
                                scope.launch {
                                    showUndoSnackbar(repository.deleteItems(emptyList(), listOf(folder.id)))
                                }
                            }
                        )
                    }
                    items(visibleFiles, key = { "file_${it.id}" }) { file ->
                        val selected = file.id in selectedFileIds
                        FileListRow(
                            file = file,
                            selected = selected,
                            onClick = {
                                if (inSelectionMode) {
                                    selectedFileIds = if (selected) selectedFileIds - file.id else selectedFileIds + file.id
                                } else if (file.category == com.univault.app.domain.model.FileCategory.IMAGES) {
                                    val siblingImages = visibleFiles.filter { it.category == com.univault.app.domain.model.FileCategory.IMAGES }
                                    val imgIdx = siblingImages.indexOfFirst { it.id == file.id }.coerceAtLeast(0)
                                    val uris = siblingImages.map {
                                        repository.storage.getShareableUri(File(it.storagePath)).toString()
                                    }
                                    com.univault.app.data.player.MediaSessionHolder.setPhotoQueue(uris, imgIdx)
                                    onOpenPhotoCollection()
                                } else {
                                    onOpenFile(file.id)
                                }
                            },
                            onLongClick = {
                                selectedFileIds = if (selected) selectedFileIds - file.id else selectedFileIds + file.id
                            },
                            onToggleFavorite = {
                                scope.launch { repository.setFavorite(file.id, !file.isFavorite) }
                            },
                            onRename = { renameTargetFile = file },
                            onMove = {
                                selectedFileIds = setOf(file.id)
                                showMoveSheet = true
                            },
                            onCopy = {
                                selectedFileIds = setOf(file.id)
                                showCopySheet = true
                            },
                            onShare = {
                                runCatching {
                                    context.startActivity(repository.storage.buildShareIntent(File(file.storagePath), file.mimeType, file.name))
                                }
                            },
                            onDetails = { detailsTargetFile = file },
                            onDelete = {
                                scope.launch { showUndoSnackbar(repository.deleteItems(listOf(file.id), emptyList())) }
                            }
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 140.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(visibleFolders, key = { "gfolder_${it.id}" }) { folder ->
                        val selected = folder.id in selectedFolderIds
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = {
                                        if (inSelectionMode) {
                                            selectedFolderIds = if (selected) selectedFolderIds - folder.id else selectedFolderIds + folder.id
                                        } else {
                                            currentFolderId = folder.id
                                        }
                                    },
                                    onLongClick = {
                                        selectedFolderIds = if (selected) selectedFolderIds - folder.id else selectedFolderIds + folder.id
                                    }
                                ),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                FolderIconBadge(folder.colorHex, folder.iconKey, 48.dp)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(folder.name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${folder.itemCount} items", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    items(visibleFiles, key = { "gfile_${it.id}" }) { file ->
                        val selected = file.id in selectedFileIds
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = {
                                        if (inSelectionMode) {
                                            selectedFileIds = if (selected) selectedFileIds - file.id else selectedFileIds + file.id
                                        } else {
                                            onOpenFile(file.id)
                                        }
                                    },
                                    onLongClick = {
                                        selectedFileIds = if (selected) selectedFileIds - file.id else selectedFileIds + file.id
                                    }
                                ),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                FileIconBadge(file.category, file.extension, 48.dp)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(file.name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(FileTypeResolver.formatSize(file.sizeBytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            }
        }
    }

    if (showCreateFolderDialog) {
        CreateFolderDialog(
            onDismiss = { showCreateFolderDialog = false },
            onConfirm = { name, color, icon ->
                showCreateFolderDialog = false
                scope.launch {
                    val res = repository.createFolder(name, currentFolderId, color, icon)
                    res.onFailure { snackbarHostState.showSnackbar(it.message ?: "Could not create folder") }
                }
            }
        )
    }

    if (showNewFileDialog) {
        TextInputDialog(
            title = "New File",
            label = "Filename (e.g. notes.md, script.py)",
            initialValue = "untitled.txt",
            confirmText = "Create",
            onDismiss = { showNewFileDialog = false },
            onConfirm = { name ->
                showNewFileDialog = false
                scope.launch {
                    repository.createTextFile(name, "", currentFolderId).onSuccess { created ->
                        onOpenFile(created.id)
                    }
                }
            }
        )
    }

    renameTargetFile?.let { file ->
        TextInputDialog(
            title = "Rename File",
            label = "New filename",
            initialValue = file.name,
            onDismiss = { renameTargetFile = null },
            onConfirm = { newName ->
                renameTargetFile = null
                scope.launch {
                    repository.renameFile(file.id, newName).onSuccess { showUndoSnackbar(it) }
                }
            }
        )
    }

    renameTargetFolder?.let { folder ->
        TextInputDialog(
            title = "Rename Folder",
            label = "New folder name",
            initialValue = folder.name,
            onDismiss = { renameTargetFolder = null },
            onConfirm = { newName ->
                renameTargetFolder = null
                scope.launch {
                    repository.renameFolder(folder.id, newName).onSuccess { showUndoSnackbar(it) }
                }
            }
        )
    }

    editFolderAppearance?.let { folder ->
        CreateFolderDialog(
            title = "Customize Folder",
            initialName = folder.name,
            initialColor = folder.colorHex,
            initialIcon = folder.iconKey,
            onDismiss = { editFolderAppearance = null },
            onConfirm = { name, color, icon ->
                editFolderAppearance = null
                scope.launch {
                    if (name != folder.name) repository.renameFolder(folder.id, name)
                    repository.updateFolderAppearance(folder.id, color, icon)
                }
            }
        )
    }

    detailsTargetFile?.let { file ->
        FileDetailsSheet(file = file, onDismiss = { detailsTargetFile = null })
    }

    if (showMoveSheet) {
        FolderPickerSheet(
            title = "Move to Folder",
            folders = allFolders,
            excludeFolderIds = selectedFolderIds,
            onDismiss = { showMoveSheet = false },
            onSelect = { dest ->
                showMoveSheet = false
                scope.launch {
                    val undo = repository.moveItems(selectedFileIds.toList(), selectedFolderIds.toList(), dest)
                    selectedFileIds = emptySet()
                    selectedFolderIds = emptySet()
                    showUndoSnackbar(undo)
                }
            }
        )
    }

    if (showCopySheet) {
        FolderPickerSheet(
            title = "Copy Files to Folder",
            folders = allFolders,
            onDismiss = { showCopySheet = false },
            onSelect = { dest ->
                showCopySheet = false
                scope.launch {
                    val count = repository.copyFiles(selectedFileIds.toList(), dest)
                    selectedFileIds = emptySet()
                    snackbarHostState.showSnackbar("Copied $count file(s)")
                }
            }
        )
    }

    if (showCreateZipDialog) {
        TextInputDialog(
            title = "Create ZIP Archive",
            label = "Archive name",
            initialValue = "archive_${System.currentTimeMillis() % 10000}.zip",
            confirmText = "Compress",
            onDismiss = { showCreateZipDialog = false },
            onConfirm = { zipName ->
                showCreateZipDialog = false
                val req = OneTimeWorkRequestBuilder<CreateZipWorker>()
                    .setInputData(
                        workDataOf(
                            CreateZipWorker.KEY_FILE_IDS to selectedFileIds.toLongArray(),
                            CreateZipWorker.KEY_ZIP_NAME to zipName,
                            CreateZipWorker.KEY_TARGET_FOLDER_ID to (currentFolderId ?: -1L)
                        )
                    ).build()
                WorkManager.getInstance(context).enqueue(req)
                selectedFileIds = emptySet()
                scope.launch { snackbarHostState.showSnackbar("Creating $zipName in background...") }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderListRow(
    folder: FolderItem,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRename: () -> Unit,
    onCustomize: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selected) {
            Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp).padding(6.dp))
        } else {
            com.univault.app.ui.components.IosFolderGlyph(folder.colorHex, folder.iconKey, 40.dp)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(folder.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${folder.itemCount} items · ${formatTimestamp(folder.createdAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(
            imageVector = androidx.compose.material.icons.Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier.size(18.dp)
        )
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "Options")
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) }, onClick = { menuExpanded = false; onRename() })
                DropdownMenuItem(text = { Text("Color & Icon") }, leadingIcon = { Icon(Icons.Rounded.FolderOpen, null) }, onClick = { menuExpanded = false; onCustomize() })
                DropdownMenuItem(text = { Text("Move") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, null) }, onClick = { menuExpanded = false; onMove() })
                DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { menuExpanded = false; onDelete() })
            }
        }
    }
    com.univault.app.ui.components.IosInsetDivider(leadingInset = 68.dp)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileListRow(
    file: FileItem,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onDetails: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selected) {
            Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(42.dp).padding(6.dp))
        } else {
            com.univault.app.ui.components.SmartFileIcon(
                fileName = file.name,
                mimeType = file.mimeType,
                thumbnailUri = file.storagePath,
                size = 42.dp
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(file.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${formatTimestamp(file.modifiedAt)} · ${FileTypeResolver.formatSize(file.sizeBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onToggleFavorite) {
            Icon(
                if (file.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = "Favorite",
                tint = if (file.isFavorite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "More")
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                DropdownMenuItem(text = { Text("Share") }, leadingIcon = { Icon(Icons.Rounded.Share, null) }, onClick = { menuExpanded = false; onShare() })
                DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) }, onClick = { menuExpanded = false; onRename() })
                DropdownMenuItem(text = { Text("Move") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, null) }, onClick = { menuExpanded = false; onMove() })
                DropdownMenuItem(text = { Text("Copy") }, leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) }, onClick = { menuExpanded = false; onCopy() })
                DropdownMenuItem(text = { Text("Details") }, leadingIcon = { Icon(Icons.Rounded.Info, null) }, onClick = { menuExpanded = false; onDetails() })
                DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { menuExpanded = false; onDelete() })
            }
        }
    }
    com.univault.app.ui.components.IosInsetDivider(leadingInset = 70.dp)
}
