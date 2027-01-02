package com.univault.app.ui.viewer

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SaveAlt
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
import com.univault.app.data.media.MediaRepository
import com.univault.app.data.repository.VaultRepository
import com.univault.app.domain.model.FileItem
import com.univault.app.domain.model.ViewerType
import com.univault.app.domain.util.FileTypeResolver
import kotlinx.coroutines.launch
import java.io.File

/**
 * Direct URI-backed universal viewer for Device & SAF files.
 * Does NOT copy files permanently into Vault storage.
 * Provides an explicit "Import Copy to Vault" option in the overflow menu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UriDocumentViewerScreen(
    uriString: String,
    mediaRepository: MediaRepository,
    vaultRepository: VaultRepository,
    settingsRepository: SettingsRepository,
    archiveService: ArchiveService,
    onBack: () -> Unit,
    onOpenVaultFile: (Long) -> Unit,
    onOpenExtractedFile: (Long) -> Unit = onOpenVaultFile,
    onOpenPreviewUri: ((uriString: String, mimeType: String, displayName: String) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = UserSettings())

    val uri = remember(uriString) { Uri.parse(uriString) }
    val meta = remember(uriString) { vaultRepository.storage.queryUriMetadata(uri) }
    val ext = remember(meta.displayName) { FileTypeResolver.extractExtension(meta.displayName) }
    val viewerType = remember(ext, meta.mimeType) { FileTypeResolver.resolveViewerType(ext, meta.mimeType) }

    var stagedFile by remember(uriString) { mutableStateOf<File?>(null) }
    var stageError by remember(uriString) { mutableStateOf<String?>(null) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showMenu by remember { mutableStateOf(false) }

    LaunchedEffect(uriString) {
        if (viewerType != ViewerType.UNSUPPORTED && viewerType != ViewerType.MEDIA_INFO) {
            val temp = mediaRepository.stageTempFileFromUri(uri, meta.displayName)
            if (temp != null && temp.exists()) stagedFile = temp
            else stageError = "Cannot read this file URI. Permission may have been revoked."
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(meta.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "DEVICE · ${ext.uppercase().ifEmpty { "FILE" }} · ${FileTypeResolver.formatSize(meta.sizeBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                },
                actions = {
                    IconButton(onClick = { showSearch = !showSearch; if (!showSearch) searchQuery = "" }) {
                        Icon(if (showSearch) Icons.Rounded.Close else Icons.Rounded.Search, "Search")
                    }
                    Box {
                        IconButton(onClick = { showMenu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Import Copy to Vault") },
                                leadingIcon = { Icon(Icons.Rounded.SaveAlt, null) },
                                onClick = {
                                    showMenu = false
                                    scope.launch {
                                        vaultRepository.importUriToFolder(uri, meta.displayName, null, "Device")
                                            .onSuccess { imported ->
                                                snackbarHostState.showSnackbar("Imported copy to Vault")
                                                onOpenVaultFile(imported.id)
                                            }
                                            .onFailure { snackbarHostState.showSnackbar(it.message ?: "Import failed") }
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Share") },
                                leadingIcon = { Icon(Icons.Rounded.Share, null) },
                                onClick = {
                                    showMenu = false
                                    runCatching {
                                        context.startActivity(mediaRepository.buildShareUriIntent(uri, meta.mimeType, meta.displayName))
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Open With External App") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                                onClick = {
                                    showMenu = false
                                    runCatching {
                                        context.startActivity(mediaRepository.buildOpenWithUriIntent(uri, meta.mimeType))
                                    }
                                }
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            AnimatedVisibility(visible = showSearch) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search within file...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            if (stageError != null) {
                ViewerErrorState(stageError!!)
            } else if (viewerType == ViewerType.UNSUPPORTED || viewerType == ViewerType.MEDIA_INFO) {
                val fakeMeta = FileItem(
                    id = -1L,
                    name = meta.displayName,
                    folderId = null,
                    storagePath = "",
                    mimeType = meta.mimeType,
                    extension = ext,
                    category = FileTypeResolver.resolveCategory(ext, meta.mimeType),
                    sizeBytes = meta.sizeBytes,
                    isFavorite = false,
                    isHidden = false,
                    createdAt = 0L,
                    modifiedAt = 0L,
                    lastOpenedAt = null,
                    importedAt = null,
                    sourceApp = "Device"
                )
                UnsupportedOrMediaViewer(file = fakeMeta) {
                    runCatching {
                        context.startActivity(mediaRepository.buildOpenWithUriIntent(uri, meta.mimeType))
                    }
                }
            } else {
                val file = stagedFile
                if (file == null) {
                    ViewerLoadingState()
                } else {
                    when (viewerType) {
                        ViewerType.PDF -> PdfViewer(file = file, initialPage = 0, onPageChanged = {})
                        ViewerType.DOCX -> DocxViewer(file = file, searchQuery = searchQuery)
                        ViewerType.XLSX -> XlsxViewer(file = file, initialSheet = 0, onSheetChanged = {})
                        ViewerType.PPTX -> PptxViewer(file = file)
                        ViewerType.CSV -> CsvViewer(file = file, searchQuery = searchQuery)
                        ViewerType.RTF -> RtfViewer(file = file)
                        ViewerType.NOTEBOOK -> NotebookViewer(file = file, searchQuery = searchQuery)
                        ViewerType.JSON -> JsonPrettyViewer(file, searchQuery, settings.showLineNumbers, settings.codeFontSizeSp)
                        ViewerType.LOG -> LogFileViewer(file, searchQuery)
                        ViewerType.ARCHIVE -> ArchiveViewerContent(
                            archiveFile = file,
                            archiveName = meta.displayName,
                            archiveService = archiveService,
                            repository = vaultRepository,
                            targetFolderId = null,
                            vaultArchiveFileId = null,
                            searchQuery = searchQuery,
                            onOpenExtractedFile = onOpenExtractedFile,
                            onMessage = { m -> scope.launch { snackbarHostState.showSnackbar(m) } },
                            onOpenPreviewUri = onOpenPreviewUri
                        )
                        ViewerType.IMAGE -> ImageViewer(file)
                        else -> CodeTextViewer(
                            file = file,
                            extension = ext,
                            searchQuery = searchQuery,
                            showLineNumbers = settings.showLineNumbers,
                            wordWrap = settings.wordWrapInCode,
                            fontSizeSp = settings.codeFontSizeSp,
                            initialScrollOffset = 0,
                            onScrollChanged = {},
                            onSaveContent = {
                                scope.launch { snackbarHostState.showSnackbar("Read-only preview. Use 'Import Copy to Vault' to edit & save.") }
                            },
                            onMessage = { m -> scope.launch { snackbarHostState.showSnackbar(m) } }
                        )
                    }
                }
            }
        }
    }
}
