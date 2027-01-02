package com.univault.app.ui.viewer

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.univault.app.data.archive.ArchiveService
import com.univault.app.data.local.prefs.SettingsRepository
import com.univault.app.data.local.prefs.UserSettings
import com.univault.app.data.repository.VaultRepository
import com.univault.app.domain.model.FileItem
import com.univault.app.domain.model.ViewerState
import com.univault.app.domain.model.ViewerType
import com.univault.app.domain.util.FileTypeResolver
import com.univault.app.ui.components.FileDetailsSheet
import com.univault.app.ui.components.FolderPickerSheet
import com.univault.app.ui.components.TextInputDialog
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnifiedViewerScreen(
    fileId: Long,
    repository: VaultRepository,
    settingsRepository: SettingsRepository,
    archiveService: ArchiveService,
    onBack: () -> Unit,
    onOpenFile: (Long) -> Unit,
    onOpenVideoPlayer: () -> Unit = {},
    onOpenPreviewUri: ((uriString: String, mimeType: String, displayName: String) -> Unit)? = null,
    onOpenArchiveImageViewer: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = UserSettings())
    val allFolders by repository.observeAllFolders().collectAsStateWithLifecycle(initialValue = emptyList())

    var fileItem by remember(fileId) { mutableStateOf<FileItem?>(null) }
    var viewerState by remember(fileId) { mutableStateOf(ViewerState(fileId)) }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showMoveSheet by remember { mutableStateOf(false) }
    var showDetailsSheet by remember { mutableStateOf(false) }

    LaunchedEffect(fileId) {
        val loaded = repository.getFileById(fileId)
        fileItem = loaded
        if (loaded != null) {
            repository.touchFileOpened(fileId)
            if (settings.autoRememberReadingPosition) {
                repository.getViewerState(fileId)?.let { viewerState = it }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(fileItem?.mimeType ?: "*/*")
    ) { destUri ->
        val f = fileItem ?: return@rememberLauncherForActivityResult
        if (destUri != null) {
            scope.launch {
                val ok = repository.storage.exportFileToUri(f.storagePath, destUri)
                snackbarHostState.showSnackbar(if (ok) "Exported successfully" else "Export failed")
            }
        }
    }

    val item = fileItem
    if (item == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Loading...") },
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }
                )
            }
        ) { p ->
            Box(Modifier.fillMaxSize().padding(p)) { ViewerLoadingState() }
        }
        return
    }

    val viewerType = remember(item.extension, item.mimeType) {
        FileTypeResolver.resolveViewerType(item.extension, item.mimeType)
    }
    val supportsSearch = viewerType in setOf(
        ViewerType.CODE_TEXT, ViewerType.JSON, ViewerType.XML, ViewerType.LOG,
        ViewerType.DOCX, ViewerType.CSV, ViewerType.NOTEBOOK, ViewerType.ARCHIVE
    )
    val localFile = remember(item.storagePath) { File(item.storagePath) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${item.extension.uppercase().ifEmpty { item.category.displayName }} · ${FileTypeResolver.formatSize(item.sizeBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                },
                actions = {
                    if (supportsSearch) {
                        IconButton(onClick = { showSearchBar = !showSearchBar; if (!showSearchBar) searchQuery = "" }) {
                            Icon(if (showSearchBar) Icons.Rounded.Close else Icons.Rounded.Search, "Search in file")
                        }
                    }
                    IconButton(onClick = {
                        scope.launch {
                            val newFav = !item.isFavorite
                            repository.setFavorite(item.id, newFav)
                            fileItem = item.copy(isFavorite = newFav)
                        }
                    }) {
                        Icon(
                            if (item.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Favorite",
                            tint = if (item.isFavorite) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Box {
                        IconButton(onClick = { showMoreMenu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                        DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Share") },
                                leadingIcon = { Icon(Icons.Rounded.Share, null) },
                                onClick = {
                                    showMoreMenu = false
                                    runCatching { context.startActivity(repository.storage.buildShareIntent(localFile, item.mimeType, item.name)) }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Export / Save Copy") },
                                leadingIcon = { Icon(Icons.Rounded.Download, null) },
                                onClick = { showMoreMenu = false; exportLauncher.launch(item.name) }
                            )
                            DropdownMenuItem(
                                text = { Text("Open With External App") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                                onClick = {
                                    showMoreMenu = false
                                    runCatching { context.startActivity(repository.storage.buildOpenWithIntent(localFile, item.mimeType)) }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Rename") },
                                leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) },
                                onClick = { showMoreMenu = false; showRenameDialog = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Move") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, null) },
                                onClick = { showMoreMenu = false; showMoveSheet = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Details") },
                                leadingIcon = { Icon(Icons.Rounded.Info, null) },
                                onClick = { showMoreMenu = false; showDetailsSheet = true }
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            AnimatedVisibility(visible = showSearchBar) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search within file...") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            if (!localFile.exists()) {
                ViewerErrorState("File data not found on device storage.")
                return@Column
            }

            when (viewerType) {
                ViewerType.CODE_TEXT, ViewerType.XML -> CodeTextViewer(
                    file = localFile,
                    extension = item.extension,
                    searchQuery = searchQuery,
                    showLineNumbers = settings.showLineNumbers,
                    wordWrap = settings.wordWrapInCode,
                    fontSizeSp = settings.codeFontSizeSp,
                    initialScrollOffset = viewerState.scrollOffset,
                    onScrollChanged = { offset ->
                        if (settings.autoRememberReadingPosition) {
                            scope.launch { repository.saveViewerState(viewerState.copy(scrollOffset = offset)) }
                        }
                    },
                    onSaveContent = { newContent ->
                        scope.launch {
                            repository.saveFileTextContent(item.id, newContent)
                                .onSuccess { snackbarHostState.showSnackbar("File saved") }
                                .onFailure { snackbarHostState.showSnackbar("Save failed: ${it.message}") }
                        }
                    },
                    onMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                )
                ViewerType.PDF -> PdfViewer(
                    file = localFile,
                    initialPage = viewerState.pageIndex,
                    onPageChanged = { page ->
                        if (settings.autoRememberReadingPosition) {
                            scope.launch { repository.saveViewerState(viewerState.copy(pageIndex = page)) }
                        }
                    }
                )
                ViewerType.DOCX -> DocxViewer(file = localFile, searchQuery = searchQuery)
                ViewerType.XLSX -> XlsxViewer(
                    file = localFile,
                    initialSheet = viewerState.sheetIndex,
                    onSheetChanged = { s ->
                        if (settings.autoRememberReadingPosition) {
                            scope.launch { repository.saveViewerState(viewerState.copy(sheetIndex = s)) }
                        }
                    }
                )
                ViewerType.PPTX -> PptxViewer(file = localFile)
                ViewerType.CSV -> CsvViewer(file = localFile, searchQuery = searchQuery)
                ViewerType.RTF -> RtfViewer(file = localFile)
                ViewerType.NOTEBOOK -> NotebookViewer(file = localFile, searchQuery = searchQuery)
                ViewerType.JSON -> JsonPrettyViewer(
                    file = localFile,
                    searchQuery = searchQuery,
                    showLineNumbers = settings.showLineNumbers,
                    fontSizeSp = settings.codeFontSizeSp
                )
                ViewerType.LOG -> LogFileViewer(file = localFile, searchQuery = searchQuery)
                ViewerType.ARCHIVE -> ArchiveViewer(
                    fileItem = item,
                    archiveService = archiveService,
                    repository = repository,
                    searchQuery = searchQuery,
                    onOpenExtractedFile = onOpenFile,
                    onMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                    onOpenPreviewUri = onOpenPreviewUri,
                    onOpenArchiveImageViewer = onOpenArchiveImageViewer
                )
                ViewerType.IMAGE -> ImageViewer(file = localFile)
                ViewerType.MEDIA_INFO, ViewerType.UNSUPPORTED -> UnsupportedOrMediaViewer(
                    file = item,
                    onPlayInternal = if (viewerType == ViewerType.MEDIA_INFO) {
                        {
                            val shareUri = repository.storage.getShareableUri(localFile)
                            com.univault.app.data.player.MediaSessionHolder.setSingleVideo(shareUri, item.name, item.mimeType)
                            onOpenVideoPlayer()
                        }
                    } else null,
                    onOpenExternal = {
                        runCatching {
                            context.startActivity(repository.storage.buildOpenWithIntent(localFile, item.mimeType))
                        }.onFailure {
                            scope.launch { snackbarHostState.showSnackbar("No compatible app found") }
                        }
                    }
                )
            }
        }
    }

    if (showRenameDialog) {
        TextInputDialog(
            title = "Rename File",
            label = "New filename",
            initialValue = item.name,
            onDismiss = { showRenameDialog = false },
            onConfirm = { newName ->
                showRenameDialog = false
                scope.launch {
                    repository.renameFile(item.id, newName).onSuccess {
                        fileItem = repository.getFileById(item.id)
                        snackbarHostState.showSnackbar("Renamed to $newName")
                    }
                }
            }
        )
    }

    if (showMoveSheet) {
        FolderPickerSheet(
            title = "Move to Folder",
            folders = allFolders,
            onDismiss = { showMoveSheet = false },
            onSelect = { dest ->
                showMoveSheet = false
                scope.launch {
                    repository.moveItems(listOf(item.id), emptyList(), dest)
                    fileItem = repository.getFileById(item.id)
                    snackbarHostState.showSnackbar("Moved file")
                }
            }
        )
    }

    if (showDetailsSheet) {
        FileDetailsSheet(file = item, onDismiss = { showDetailsSheet = false })
    }
}
