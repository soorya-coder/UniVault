package com.univault.app.ui.files

import android.net.Uri
import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.univault.app.UniVaultApp
import com.univault.app.data.local.db.MediaItemEntity
import com.univault.app.data.media.MediaAccessLevel
import com.univault.app.data.media.MediaIndexWorker
import com.univault.app.data.media.MediaPermissionHelper
import com.univault.app.data.media.MediaRepository
import com.univault.app.data.media.SafEntry
import com.univault.app.data.media.SafRepository
import com.univault.app.data.player.MediaSessionHolder
import com.univault.app.domain.util.FileTypeResolver
import com.univault.app.ui.components.IosChevronRow
import com.univault.app.ui.components.IosFolderGlyph
import com.univault.app.ui.components.IosGroupedSection
import com.univault.app.ui.components.IosInsetDivider
import com.univault.app.ui.components.SmartFileIcon
import com.univault.app.ui.components.formatTimestamp
import com.univault.app.ui.photos.PermissionBanner
import com.univault.app.ui.theme.UniVaultColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun DeviceExplorerPane(
    mediaRepository: MediaRepository,
    safRepository: SafRepository,
    onOpenDeviceFile: (uriString: String, mimeType: String, displayName: String) -> Unit,
    onOpenPhotoCollection: () -> Unit = {},
    onImportUris: (List<Uri>) -> Unit = {},
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val storage = remember(context) {
        (context.applicationContext as UniVaultApp).container.storage
    }

    val safRoots by safRepository.observeRoots().collectAsStateWithLifecycle(initialValue = emptyList())
    val deviceDocs by mediaRepository.observeDocuments().collectAsStateWithLifecycle(initialValue = emptyList())
    val deviceImages by mediaRepository.observeImages().collectAsStateWithLifecycle(initialValue = emptyList())
    val deviceVideos by mediaRepository.observeVideos().collectAsStateWithLifecycle(initialValue = emptyList())
    val deviceAudio by mediaRepository.observeAudio().collectAsStateWithLifecycle(initialValue = emptyList())

    var hasAllFilesAccess by remember { mutableStateOf(MediaPermissionHelper.hasAllFilesAccess(context)) }
    var accessLevel by remember { mutableStateOf(MediaPermissionHelper.getVisualMediaAccess(context)) }
    val allIndexed = remember(deviceDocs, deviceImages, deviceVideos, deviceAudio) {
        deviceDocs + deviceImages + deviceVideos + deviceAudio
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasAllFilesAccess = MediaPermissionHelper.hasAllFilesAccess(context)
                accessLevel = MediaPermissionHelper.getVisualMediaAccess(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var activeCategoryPrefix by remember { mutableStateOf<String?>(null) }
    var activeFilter by remember { mutableStateOf("All") }
    val safStack = remember { mutableStateListOf<Pair<Uri, String>>() }
    var safEntries by remember { mutableStateOf<List<SafEntry>>(emptyList()) }
    var safError by remember { mutableStateOf<String?>(null) }

    // Direct Internal Storage filesystem browser (when All files access is granted)
    val fsStack = remember { mutableStateListOf<File>() }
    var fsEntries by remember { mutableStateOf<List<File>>(emptyList()) }
    var fsError by remember { mutableStateOf<String?>(null) }
    var fsRefreshSeq by remember { mutableStateOf(0) }
    var showHiddenFiles by remember { mutableStateOf(false) }

    // Multi-file selection for importing directly into Vault
    var selectedUris by remember { mutableStateOf(setOf<String>()) }
    val inSelection = selectedUris.isNotEmpty()

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasAllFilesAccess = MediaPermissionHelper.hasAllFilesAccess(context)
        accessLevel = MediaPermissionHelper.getVisualMediaAccess(context)
        if (accessLevel != MediaAccessLevel.DENIED) {
            MediaIndexWorker.enqueueScan(context, replace = true)
        }
    }

    val treePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            scope.launch {
                safRepository.addTreeRoot(treeUri)
                    .onSuccess { root -> onMessage("Granted access to ${root.displayName}") }
                    .onFailure { onMessage("Could not grant folder: ${it.message}") }
            }
        }
    }

    val currentSaf = safStack.lastOrNull()
    LaunchedEffect(currentSaf) {
        selectedUris = emptySet()
        if (currentSaf != null) {
            safError = null
            safRepository.listChildren(currentSaf.first)
                .onSuccess { safEntries = it }
                .onFailure { safError = it.message ?: "Folder inaccessible" }
        }
    }

    val currentFsDir = fsStack.lastOrNull()
    BackHandler(enabled = currentFsDir != null || currentSaf != null || activeCategoryPrefix != null) {
        selectedUris = emptySet()
        when {
            currentFsDir != null -> fsStack.removeAt(fsStack.lastIndex)
            currentSaf != null -> safStack.removeAt(safStack.lastIndex)
            activeCategoryPrefix != null -> {
                activeCategoryPrefix = null
                activeFilter = "All"
            }
        }
    }
    LaunchedEffect(currentFsDir, showHiddenFiles, fsRefreshSeq) {
        selectedUris = emptySet()
        if (currentFsDir != null) {
            fsError = null
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = currentFsDir.listFiles()
                        ?: return@runCatching null
                    raw.filter { showHiddenFiles || !it.name.startsWith('.') }
                        .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
                }
            }
            loaded.fold(
                onSuccess = { list ->
                    if (list == null) {
                        fsEntries = emptyList()
                        fsError = "Android restricts direct access to this folder (${currentFsDir.name})."
                    } else {
                        fsEntries = list
                    }
                },
                onFailure = {
                    fsEntries = emptyList()
                    fsError = it.message ?: "Folder inaccessible"
                }
            )
        }
    }

    LaunchedEffect(activeCategoryPrefix, activeFilter) {
        selectedUris = emptySet()
    }

    fun toggleUri(uriString: String) {
        selectedUris = if (uriString in selectedUris) selectedUris - uriString else selectedUris + uriString
    }

    fun openAllFilesSettings() {
        val intent = MediaPermissionHelper.buildAllFilesAccessIntent(context)
        if (intent != null) {
            runCatching { context.startActivity(intent) }
                .onFailure { onMessage("Open Settings → Apps → UniVault → All files access") }
        } else {
            permLauncher.launch(MediaPermissionHelper.requiredMediaPermissions())
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (!hasAllFilesAccess && currentSaf == null && currentFsDir == null && activeCategoryPrefix == null) {
            AllFilesAccessBanner(onGrantClick = { openAllFilesSettings() })
        } else if (accessLevel != MediaAccessLevel.FULL && currentSaf == null && currentFsDir == null && activeCategoryPrefix == null) {
            PermissionBanner(
                accessLevel = accessLevel,
                onRequestPermission = { permLauncher.launch(MediaPermissionHelper.requiredMediaPermissions()) }
            )
        }

        if (currentFsDir != null) {
            val filteredFs = remember(fsEntries, activeFilter) {
                if (activeFilter == "All") fsEntries
                else fsEntries.filter { f ->
                    if (f.isDirectory) return@filter true
                    val ext = FileTypeResolver.extractExtension(f.name)
                    when (activeFilter) {
                        "PDF" -> ext == "pdf"
                        "Images" -> ext in FileTypeResolver.imageExtensions
                        "Videos" -> ext in FileTypeResolver.videoExtensions
                        "Docs" -> ext in setOf("doc", "docx", "txt", "md", "rtf", "xls", "xlsx", "ppt", "pptx", "csv")
                        "Code" -> ext in FileTypeResolver.codeExtensions
                        "Archives" -> ext in FileTypeResolver.archiveExtensions
                        else -> true
                    }
                }
            }
            val selectableFiles = remember(filteredFs, storage) {
                filteredFs.filterNot { it.isDirectory }
                    .mapNotNull { f -> runCatching { f to storage.getShareableUri(f).toString() }.getOrNull() }
            }
            val fsImages = remember(filteredFs, storage) {
                filteredFs.filter { !it.isDirectory && FileTypeResolver.extractExtension(it.name) in FileTypeResolver.imageExtensions }
                    .mapNotNull { f -> runCatching { f to storage.getShareableUri(f).toString() }.getOrNull() }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    selectedUris = emptySet()
                    fsStack.removeAt(fsStack.lastIndex)
                }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Up", tint = MaterialTheme.colorScheme.primary)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (fsStack.size == 1) "Internal Storage" else currentFsDir.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        currentFsDir.absolutePath,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { showHiddenFiles = !showHiddenFiles }) {
                    Icon(
                        if (showHiddenFiles) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                        contentDescription = if (showHiddenFiles) "Hide hidden files" else "Show hidden files",
                        tint = if (showHiddenFiles) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (selectableFiles.isNotEmpty()) {
                    IconButton(onClick = {
                        selectedUris = if (selectedUris.size == selectableFiles.size) emptySet()
                        else selectableFiles.map { it.second }.toSet()
                    }) {
                        Icon(
                            Icons.Rounded.SelectAll,
                            contentDescription = "Select all",
                            tint = if (inSelection) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                SourceBadgeChip("ALL")
            }

            AnimatedVisibility(visible = inSelection) {
                MultiImportSelectionBar(
                    count = selectedUris.size,
                    allSelected = selectableFiles.isNotEmpty() && selectedUris.size == selectableFiles.size,
                    onSelectAll = {
                        selectedUris = if (selectedUris.size == selectableFiles.size) emptySet()
                        else selectableFiles.map { it.second }.toSet()
                    },
                    onClear = { selectedUris = emptySet() },
                    onImport = {
                        val list = selectedUris.map { Uri.parse(it) }
                        selectedUris = emptySet()
                        onImportUris(list)
                    }
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("All", "PDF", "Docs", "Images", "Videos", "Code", "Archives").forEach { f ->
                    FilterChip(
                        selected = activeFilter == f,
                        onClick = { activeFilter = f },
                        label = { Text(f) }
                    )
                }
            }

            if (fsError != null) {
                Text(fsError!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
            } else if (filteredFs.isEmpty()) {
                Text(
                    "Empty folder",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp)
                ) {
                    item {
                        IosGroupedSection {
                            filteredFs.forEachIndexed { idx, file ->
                                if (idx > 0) IosInsetDivider(leadingInset = 68.dp)
                                val uri = remember(file.absolutePath) {
                                    if (file.isDirectory) null
                                    else runCatching { storage.getShareableUri(file) }.getOrNull()
                                }
                                val uriStr = uri?.toString()
                                val mime = remember(file.name) {
                                    if (file.isDirectory) "" else FileTypeResolver.resolveMimeType(file.name)
                                }
                                LocalFsEntryRow(
                                    file = file,
                                    mimeType = mime,
                                    thumbnailUri = uri,
                                    inSelection = inSelection,
                                    selected = uriStr != null && uriStr in selectedUris,
                                    onClick = {
                                        if (file.isDirectory) {
                                            if (!inSelection) fsStack.add(file)
                                        } else if (uriStr != null) {
                                            if (inSelection) {
                                                toggleUri(uriStr)
                                            } else {
                                                val imgIdx = fsImages.indexOfFirst { it.first.absolutePath == file.absolutePath }
                                                if (imgIdx >= 0) {
                                                    MediaSessionHolder.setPhotoQueue(fsImages.map { it.second }, imgIdx)
                                                    onOpenPhotoCollection()
                                                } else {
                                                    onOpenDeviceFile(uriStr, mime, file.name)
                                                }
                                            }
                                        } else {
                                            onMessage("Could not open ${file.name}")
                                        }
                                    },
                                    onLongClick = {
                                        if (!file.isDirectory && uriStr != null) toggleUri(uriStr)
                                    },
                                    onImportToVault = { uri?.let { onImportUris(listOf(it)) } },
                                    onShare = {
                                        uri?.let {
                                            runCatching { context.startActivity(mediaRepository.buildShareUriIntent(it, mime, file.name)) }
                                        }
                                    },
                                    onOpenExternal = {
                                        uri?.let {
                                            runCatching { context.startActivity(mediaRepository.buildOpenWithUriIntent(it, mime)) }
                                        }
                                    },
                                    onDelete = {
                                        scope.launch {
                                            val deleted = withContext(Dispatchers.IO) { runCatching { file.delete() }.getOrDefault(false) }
                                            if (deleted) {
                                                onMessage("Deleted ${file.name}")
                                                fsRefreshSeq++
                                            } else {
                                                onMessage("Could not delete ${file.name}")
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        } else if (currentSaf != null) {
            val selectableSafUris = remember(safEntries) {
                safEntries.filterNot { it.isDirectory }.map { it.uri.toString() }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    selectedUris = emptySet()
                    safStack.removeAt(safStack.lastIndex)
                }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Up", tint = MaterialTheme.colorScheme.primary)
                }
                Text(
                    currentSaf.second,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (selectableSafUris.isNotEmpty()) {
                    IconButton(onClick = {
                        selectedUris = if (selectedUris.size == selectableSafUris.size) emptySet()
                        else selectableSafUris.toSet()
                    }) {
                        Icon(
                            Icons.Rounded.SelectAll,
                            contentDescription = "Select all",
                            tint = if (inSelection) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                SourceBadgeChip("SAF")
            }

            AnimatedVisibility(visible = inSelection) {
                MultiImportSelectionBar(
                    count = selectedUris.size,
                    allSelected = selectableSafUris.isNotEmpty() && selectedUris.size == selectableSafUris.size,
                    onSelectAll = {
                        selectedUris = if (selectedUris.size == selectableSafUris.size) emptySet()
                        else selectableSafUris.toSet()
                    },
                    onClear = { selectedUris = emptySet() },
                    onImport = {
                        val list = selectedUris.map { Uri.parse(it) }
                        selectedUris = emptySet()
                        onImportUris(list)
                    }
                )
            }

            if (safError != null) {
                Text(safError!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
            } else {
                val safImages = remember(safEntries) {
                    safEntries.filter {
                        !it.isDirectory && (it.mimeType.startsWith("image/") ||
                            FileTypeResolver.extractExtension(it.name) in FileTypeResolver.imageExtensions)
                    }
                }
                LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
                    item {
                        IosGroupedSection {
                            safEntries.forEachIndexed { idx, entry ->
                                if (idx > 0) IosInsetDivider(leadingInset = 68.dp)
                                val uriStr = entry.uri.toString()
                                SafEntryRow(
                                    entry = entry,
                                    inSelection = inSelection,
                                    selected = uriStr in selectedUris,
                                    onClick = {
                                        if (entry.isDirectory) {
                                            if (!inSelection) safStack.add(entry.uri to entry.name)
                                        } else if (inSelection) {
                                            toggleUri(uriStr)
                                        } else {
                                            val imgIdx = safImages.indexOfFirst { it.uri == entry.uri }
                                            if (imgIdx >= 0) {
                                                MediaSessionHolder.setPhotoQueue(safImages.map { it.uri.toString() }, imgIdx)
                                                onOpenPhotoCollection()
                                            } else {
                                                onOpenDeviceFile(uriStr, entry.mimeType, entry.name)
                                            }
                                        }
                                    },
                                    onLongClick = {
                                        if (!entry.isDirectory) toggleUri(uriStr)
                                    },
                                    onImportToVault = { onImportUris(listOf(entry.uri)) },
                                    onShare = {
                                        runCatching {
                                            context.startActivity(mediaRepository.buildShareUriIntent(entry.uri, entry.mimeType, entry.name))
                                        }
                                    },
                                    onOpenExternal = {
                                        runCatching {
                                            context.startActivity(mediaRepository.buildOpenWithUriIntent(entry.uri, entry.mimeType))
                                        }
                                    },
                                    onDelete = {
                                        scope.launch {
                                            safRepository.deleteDocument(entry.uri).onSuccess {
                                                if (it) {
                                                    onMessage("Deleted ${entry.name}")
                                                    safRepository.listChildren(currentSaf.first).onSuccess { l -> safEntries = l }
                                                }
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        } else if (activeCategoryPrefix != null) {
            val prefix = activeCategoryPrefix!!
            val matching = remember(allIndexed, prefix, activeFilter) {
                allIndexed.filter {
                    it.relativePath.startsWith(prefix, ignoreCase = true) ||
                        it.bucketName.equals(prefix.trimEnd('/'), ignoreCase = true)
                }.filter { item ->
                    when (activeFilter) {
                        "PDF" -> item.extension.equals("pdf", true)
                        "Images" -> item.mediaType == "IMAGE"
                        "Videos" -> item.mediaType == "VIDEO"
                        "Docs" -> item.extension in setOf("doc", "docx", "txt", "md", "rtf", "xls", "xlsx", "ppt", "pptx", "csv")
                        "Code" -> item.extension in FileTypeResolver.codeExtensions
                        "Archives" -> item.extension in FileTypeResolver.archiveExtensions
                        else -> true
                    }
                }.sortedByDescending { it.dateModified }
            }
            val folderImages = remember(matching) {
                matching.filter { it.mediaType == "IMAGE" }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    selectedUris = emptySet()
                    activeCategoryPrefix = null
                    activeFilter = "All"
                }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = MaterialTheme.colorScheme.primary)
                }
                Text(
                    prefix.trimEnd('/'),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (matching.isNotEmpty()) {
                    IconButton(onClick = {
                        selectedUris = if (selectedUris.size == matching.size) emptySet()
                        else matching.map { it.uriString }.toSet()
                    }) {
                        Icon(
                            Icons.Rounded.SelectAll,
                            contentDescription = "Select all",
                            tint = if (inSelection) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                SourceBadgeChip("DEVICE")
            }

            AnimatedVisibility(visible = inSelection) {
                MultiImportSelectionBar(
                    count = selectedUris.size,
                    allSelected = matching.isNotEmpty() && selectedUris.size == matching.size,
                    onSelectAll = {
                        selectedUris = if (selectedUris.size == matching.size) emptySet()
                        else matching.map { it.uriString }.toSet()
                    },
                    onClear = { selectedUris = emptySet() },
                    onImport = {
                        val list = selectedUris.map { Uri.parse(it) }
                        selectedUris = emptySet()
                        onImportUris(list)
                    }
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("All", "PDF", "Docs", "Images", "Videos", "Code", "Archives").forEach { f ->
                    FilterChip(
                        selected = activeFilter == f,
                        onClick = { activeFilter = f },
                        label = { Text(f) }
                    )
                }
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp)
            ) {
                if (matching.isNotEmpty()) {
                    item {
                        IosGroupedSection {
                            matching.forEachIndexed { idx, item ->
                                if (idx > 0) IosInsetDivider(leadingInset = 68.dp)
                                IndexedDeviceRow(
                                    item = item,
                                    inSelection = inSelection,
                                    selected = item.uriString in selectedUris,
                                    onClick = {
                                        if (inSelection) {
                                            toggleUri(item.uriString)
                                        } else {
                                            val imgIdx = folderImages.indexOfFirst { it.uriString == item.uriString }
                                            if (imgIdx >= 0) {
                                                MediaSessionHolder.setPhotoQueue(folderImages.map { it.uriString }, imgIdx)
                                                onOpenPhotoCollection()
                                            } else {
                                                onOpenDeviceFile(item.uriString, item.mimeType, item.displayName)
                                            }
                                        }
                                    },
                                    onLongClick = { toggleUri(item.uriString) },
                                    onImportToVault = { onImportUris(listOf(Uri.parse(item.uriString))) },
                                    onToggleFavorite = {
                                        scope.launch { mediaRepository.toggleFavorite(item.uriString, item.isFavorite) }
                                    },
                                    onShare = {
                                        runCatching {
                                            context.startActivity(mediaRepository.buildShareUriIntent(Uri.parse(item.uriString), item.mimeType, item.displayName))
                                        }
                                    },
                                    onOpenExternal = {
                                        runCatching {
                                            context.startActivity(mediaRepository.buildOpenWithUriIntent(Uri.parse(item.uriString), item.mimeType))
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        } else {
            val quickDirs = listOf(
                Triple("Download/", "Downloads", Icons.Rounded.Download to UniVaultColors.BlueLight),
                Triple("Documents/", "Documents", Icons.Rounded.Description to UniVaultColors.Orange),
                Triple("Pictures/", "Pictures", Icons.Rounded.Image to UniVaultColors.Teal),
                Triple("DCIM/", "DCIM / Camera", Icons.Rounded.PhotoCamera to UniVaultColors.Indigo),
                Triple("Movies/", "Movies", Icons.Rounded.Movie to UniVaultColors.Purple),
                Triple("Music/", "Music", Icons.Rounded.MusicNote to UniVaultColors.Pink),
                Triple("Pictures/Screenshots/", "Screenshots", Icons.Rounded.Screenshot to UniVaultColors.GreenLight),
                Triple("Recordings/", "Recordings", Icons.Rounded.Mic to UniVaultColors.RedLight)
            )
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 12.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Locations", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { MediaIndexWorker.enqueueScan(context, true) }) {
                                Icon(Icons.Rounded.Refresh, "Rescan", tint = MaterialTheme.colorScheme.primary)
                            }
                            OutlinedButton(
                                onClick = { treePickerLauncher.launch(null) },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.CreateNewFolder, null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add Folder")
                            }
                        }
                    }
                }

                item {
                    val publicSync = remember(context) {
                        (context.applicationContext as com.univault.app.UniVaultApp).container.publicFolderSync
                    }
                    var isRoot by remember { mutableStateOf(publicSync.hasRootStorageAccess()) }
                    val lcOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
                    androidx.compose.runtime.DisposableEffect(lcOwner) {
                        val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
                            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                                isRoot = publicSync.hasRootStorageAccess()
                            }
                        }
                        lcOwner.lifecycle.addObserver(obs)
                        onDispose { lcOwner.lifecycle.removeObserver(obs) }
                    }
                    IosGroupedSection(header = "UniVault Public Folder") {
                        IosChevronRow(
                            icon = Icons.Rounded.SdStorage,
                            iconTint = if (isRoot) UniVaultColors.GreenLight else UniVaultColors.BlueLight,
                            title = if (isRoot) "Internal Storage/UniVault" else "Download/UniVault",
                            subtitle = if (isRoot) "Visible right in Files root · Tap to sync now"
                            else "Visible in Files → Download · Tap to move to root",
                            onClick = {
                                if (isRoot) {
                                    scope.launch {
                                        val res = publicSync.syncNow()
                                        onMessage("Synced ${res.filesSynced} file(s), ${res.foldersSynced} folder(s)")
                                    }
                                } else {
                                    val intent = publicSync.buildAllFilesAccessIntent()
                                    if (intent != null) {
                                        runCatching { context.startActivity(intent) }
                                            .onFailure { onMessage("Enable All files access in Settings") }
                                    } else {
                                        permLauncher.launch(MediaPermissionHelper.requiredMediaPermissions())
                                    }
                                }
                            }
                        )
                    }
                }

                if (safRoots.isNotEmpty()) {
                    item {
                        IosGroupedSection(header = "Granted Folders & SD Card") {
                            safRoots.forEachIndexed { idx, root ->
                                if (idx > 0) IosInsetDivider(leadingInset = 62.dp)
                                IosChevronRow(
                                    icon = Icons.Rounded.SdStorage,
                                    iconTint = UniVaultColors.GreenLight,
                                    title = root.displayName,
                                    subtitle = if (root.isAccessible) "Persistent SAF access" else "Access revoked — re-grant",
                                    onClick = { safStack.add(Uri.parse(root.treeUri) to root.displayName) }
                                )
                            }
                        }
                    }
                }

                item {
                    IosGroupedSection(header = "On My Device") {
                        IosChevronRow(
                            icon = Icons.Rounded.PhoneAndroid,
                            iconTint = if (hasAllFilesAccess) UniVaultColors.GreenLight else UniVaultColors.BlueLight,
                            title = "Internal Storage",
                            subtitle = if (hasAllFilesAccess) "${Environment.getExternalStorageDirectory().absolutePath} · All folders & files"
                            else "Tap to grant All files access",
                            onClick = {
                                if (hasAllFilesAccess) {
                                    fsStack.clear()
                                    fsStack.add(Environment.getExternalStorageDirectory())
                                    activeFilter = "All"
                                } else {
                                    openAllFilesSettings()
                                }
                            }
                        )
                        quickDirs.forEachIndexed { idx, (prefix, label, iconPair) ->
                            IosInsetDivider(leadingInset = 62.dp)
                            val count = allIndexed.count {
                                it.relativePath.startsWith(prefix, ignoreCase = true) ||
                                    it.bucketName.equals(label, ignoreCase = true)
                            }
                            IosChevronRow(
                                icon = iconPair.first,
                                iconTint = iconPair.second,
                                title = label,
                                trailingCount = if (count > 0) "$count" else null,
                                onClick = {
                                    if (hasAllFilesAccess) {
                                        val dir = File(Environment.getExternalStorageDirectory(), prefix.trimEnd('/'))
                                        if (dir.exists() && dir.isDirectory) {
                                            fsStack.clear()
                                            fsStack.add(Environment.getExternalStorageDirectory())
                                            fsStack.add(dir)
                                            activeFilter = "All"
                                        } else {
                                            activeCategoryPrefix = prefix
                                            activeFilter = "All"
                                        }
                                    } else {
                                        activeCategoryPrefix = prefix
                                        activeFilter = "All"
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

@Composable
private fun MultiImportSelectionBar(
    count: Int,
    allSelected: Boolean,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onImport: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClear, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Close, "Clear", tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                "$count selected",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onSelectAll) {
                Text(if (allSelected) "None" else "All")
            }
            Spacer(modifier = Modifier.width(4.dp))
            Button(
                onClick = onImport,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Rounded.SaveAlt, null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Import ($count)", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun SourceBadgeChip(label: String) {
    val color = when (label) {
        "SAF" -> MaterialTheme.colorScheme.secondary
        "VAULT", "IMPORTED" -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.14f)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = color,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SafEntryRow(
    entry: SafEntry,
    inSelection: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onImportToVault: () -> Unit,
    onShare: () -> Unit,
    onOpenExternal: () -> Unit,
    onDelete: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else androidx.compose.ui.graphics.Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!entry.isDirectory && inSelection) {
            Box(modifier = Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (selected) "Selected" else "Select",
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
            }
        } else if (entry.isDirectory) {
            IosFolderGlyph("#007AFF", size = 40.dp)
        } else {
            SmartFileIcon(entry.name, entry.mimeType, thumbnailUri = entry.uri, size = 42.dp)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(entry.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (entry.isDirectory) "Folder" else "${formatTimestamp(entry.lastModified)} · ${FileTypeResolver.formatSize(entry.sizeBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (!entry.isDirectory && !inSelection) {
            Box {
                IconButton(onClick = { expanded = true }) { Icon(Icons.Rounded.MoreVert, "Options", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    DropdownMenuItem(text = { Text("Import to Vault") }, leadingIcon = { Icon(Icons.Rounded.SaveAlt, null) }, onClick = { expanded = false; onImportToVault() })
                    DropdownMenuItem(text = { Text("Share") }, leadingIcon = { Icon(Icons.Rounded.Share, null) }, onClick = { expanded = false; onShare() })
                    DropdownMenuItem(text = { Text("Open With") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) }, onClick = { expanded = false; onOpenExternal() })
                    if (entry.canDelete) {
                        DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { expanded = false; onDelete() })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun IndexedDeviceRow(
    item: MediaItemEntity,
    inSelection: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onImportToVault: () -> Unit,
    onToggleFavorite: () -> Unit,
    onShare: () -> Unit,
    onOpenExternal: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else androidx.compose.ui.graphics.Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (inSelection) {
            Box(modifier = Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (selected) "Selected" else "Select",
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
            }
        } else {
            SmartFileIcon(
                fileName = item.displayName,
                mimeType = item.mimeType,
                thumbnailUri = item.uriString,
                size = 42.dp
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(item.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${formatTimestamp(item.dateModified)} · ${FileTypeResolver.formatSize(item.sizeBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!inSelection) {
            Box {
                IconButton(onClick = { expanded = true }) {
                    Icon(Icons.Rounded.MoreVert, "Options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    DropdownMenuItem(text = { Text("Import to Vault") }, leadingIcon = { Icon(Icons.Rounded.SaveAlt, null) }, onClick = { expanded = false; onImportToVault() })
                    DropdownMenuItem(
                        text = { Text(if (item.isFavorite) "Unfavorite" else "Favorite") },
                        leadingIcon = { Icon(if (item.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, null) },
                        onClick = { expanded = false; onToggleFavorite() }
                    )
                    DropdownMenuItem(text = { Text("Share") }, leadingIcon = { Icon(Icons.Rounded.Share, null) }, onClick = { expanded = false; onShare() })
                    DropdownMenuItem(text = { Text("Open With") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) }, onClick = { expanded = false; onOpenExternal() })
                }
            }
        }
    }
}

@Composable
private fun AllFilesAccessBanner(onGrantClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Security, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "Allow All Files Access",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                "Grant Manage all files permission to browse and open any folder or file in Internal Storage without picking folders one by one.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onGrantClick,
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Grant All Files Access")
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LocalFsEntryRow(
    file: File,
    mimeType: String,
    thumbnailUri: Uri?,
    inSelection: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onImportToVault: () -> Unit,
    onShare: () -> Unit,
    onOpenExternal: () -> Unit,
    onDelete: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val isDir = file.isDirectory
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                else androidx.compose.ui.graphics.Color.Transparent
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!isDir && inSelection) {
            Box(modifier = Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (selected) "Selected" else "Select",
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
            }
        } else if (isDir) {
            IosFolderGlyph("#007AFF", size = 40.dp)
        } else {
            SmartFileIcon(file.name, mimeType, thumbnailUri = thumbnailUri, size = 42.dp)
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
                if (isDir) "Folder" else "${formatTimestamp(file.lastModified())} · ${FileTypeResolver.formatSize(file.length())}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!isDir && !inSelection) {
            Box {
                IconButton(onClick = { expanded = true }) {
                    Icon(Icons.Rounded.MoreVert, "Options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    DropdownMenuItem(text = { Text("Import to Vault") }, leadingIcon = { Icon(Icons.Rounded.SaveAlt, null) }, onClick = { expanded = false; onImportToVault() })
                    DropdownMenuItem(text = { Text("Share") }, leadingIcon = { Icon(Icons.Rounded.Share, null) }, onClick = { expanded = false; onShare() })
                    DropdownMenuItem(text = { Text("Open With") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) }, onClick = { expanded = false; onOpenExternal() })
                    DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { expanded = false; onDelete() })
                }
            }
        }
    }
}
