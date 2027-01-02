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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Sort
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.univault.app.UniVaultApp
import com.univault.app.data.archive.ArchivePreviewHolder
import com.univault.app.data.archive.SiblingFileQueue
import com.univault.app.data.archive.SiblingFileRef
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

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun DeviceExplorerPane(
    mediaRepository: MediaRepository,
    safRepository: SafRepository,
    onOpenDeviceFile: (uriString: String, mimeType: String, displayName: String) -> Unit,
    onOpenPhotoCollection: () -> Unit = {},
    onImportUris: (List<Uri>) -> Unit = {},
    onMessage: (String) -> Unit,
    initialFsPath: String? = null,
    onInSubfolderChanged: (Boolean) -> Unit = {},
    onExitStandalone: (() -> Unit)? = null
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

    var activeCategoryPrefix by rememberSaveable { mutableStateOf<String?>(null) }
    var activeFilter by rememberSaveable { mutableStateOf("All") }
    var safStackEncoded by rememberSaveable { mutableStateOf(ArrayList<String>()) }
    val safStack = remember(safStackEncoded) {
        safStackEncoded.mapNotNull { raw ->
            val sep = raw.indexOf('\n')
            if (sep > 0) Uri.parse(raw.substring(0, sep)) to raw.substring(sep + 1) else null
        }
    }
    var safEntries by remember { mutableStateOf<List<SafEntry>>(emptyList()) }
    var safError by remember { mutableStateOf<String?>(null) }

    // Direct Internal Storage filesystem browser persisted across viewer navigation
    val startFsStack = remember(initialFsPath) {
        if (initialFsPath != null) {
            val root = Environment.getExternalStorageDirectory()
            val target = if (initialFsPath.isBlank()) root else File(root, initialFsPath.trim('/'))
            val list = ArrayList<String>()
            list.add(root.absolutePath)
            if (target.absolutePath != root.absolutePath && target.exists() && target.isDirectory) {
                list.add(target.absolutePath)
            }
            list
        } else {
            ArrayList()
        }
    }
    var fsPathStack by rememberSaveable(initialFsPath) { mutableStateOf(startFsStack) }
    val fsStack = remember(fsPathStack) { fsPathStack.map { File(it) } }
    var fsEntries by remember { mutableStateOf<List<FsEntrySnapshot>>(emptyList()) }
    var fsLoading by remember { mutableStateOf(false) }
    var fsError by remember { mutableStateOf<String?>(null) }
    var fsRefreshSeq by remember { mutableStateOf(0) }
    var showHiddenFiles by rememberSaveable { mutableStateOf(false) }
    var fsSortMode by rememberSaveable { mutableStateOf("name") } // "name" | "date" | "size"
    var showFsSortMenu by remember { mutableStateOf(false) }
    val folderCountCache = remember { mutableStateMapOf<String, Int>() }

    fun pushFsDir(dir: File) {
        fsPathStack = ArrayList(fsPathStack).apply { add(dir.absolutePath) }
    }

    fun popFsDir() {
        if (fsPathStack.isNotEmpty()) {
            fsPathStack = ArrayList(fsPathStack).apply { removeAt(lastIndex) }
        }
    }

    fun setFsDirs(dirs: List<File>) {
        fsPathStack = ArrayList(dirs.map { it.absolutePath })
    }

    fun pushSafDir(uri: Uri, name: String) {
        safStackEncoded = ArrayList(safStackEncoded).apply { add("${uri}\n$name") }
    }

    fun popSafDir() {
        if (safStackEncoded.isNotEmpty()) {
            safStackEncoded = ArrayList(safStackEncoded).apply { removeAt(lastIndex) }
        }
    }

    // Multi-file selection for importing directly into Vault
    var selectedUris by remember { mutableStateOf(setOf<String>()) }
    val inSelection = selectedUris.isNotEmpty()
    var contextFsEntry by remember { mutableStateOf<FsEntrySnapshot?>(null) }
    var renameFsEntry by remember { mutableStateOf<FsEntrySnapshot?>(null) }
    var detailsFsEntry by remember { mutableStateOf<FsEntrySnapshot?>(null) }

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
    val currentFsDir = fsStack.lastOrNull()
    val isInSubfolder = currentFsDir != null || currentSaf != null || activeCategoryPrefix != null

    LaunchedEffect(isInSubfolder) {
        onInSubfolderChanged(isInSubfolder)
    }

    LaunchedEffect(currentSaf) {
        selectedUris = emptySet()
        if (currentSaf != null) {
            safError = null
            safRepository.listChildren(currentSaf.first)
                .onSuccess { safEntries = it }
                .onFailure { safError = it.message ?: "Folder inaccessible" }
        }
    }

    BackHandler(enabled = isInSubfolder) {
        selectedUris = emptySet()
        when {
            currentFsDir != null -> {
                if (fsStack.size == 1 && onExitStandalone != null) {
                    onExitStandalone()
                } else {
                    popFsDir()
                }
            }
            currentSaf != null -> popSafDir()
            activeCategoryPrefix != null -> {
                activeCategoryPrefix = null
                activeFilter = "All"
            }
        }
    }
    LaunchedEffect(currentFsDir, showHiddenFiles, fsRefreshSeq, fsSortMode) {
        selectedUris = emptySet()
        if (currentFsDir != null) {
            fsError = null
            fsLoading = true
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = currentFsDir.listFiles()
                        ?: return@runCatching null
                    val snapshots = raw.asSequence()
                        .filter { showHiddenFiles || !it.name.startsWith('.') }
                        .map { f ->
                            val isDir = f.isDirectory
                            val name = f.name
                            val ext = if (isDir) "" else FileTypeResolver.extractExtension(name)
                            FsEntrySnapshot(
                                file = f,
                                name = name,
                                path = f.absolutePath,
                                isDirectory = isDir,
                                sizeBytes = if (isDir) 0L else f.length(),
                                lastModified = f.lastModified(),
                                ext = ext,
                                mimeType = if (isDir) "" else FileTypeResolver.resolveMimeType(name)
                            )
                        }
                        .toList()
                    when (fsSortMode) {
                        "date" -> snapshots.sortedWith(
                            compareByDescending<FsEntrySnapshot> { it.isDirectory }
                                .thenByDescending { it.lastModified }
                        )
                        "size" -> snapshots.sortedWith(
                            compareByDescending<FsEntrySnapshot> { it.isDirectory }
                                .thenByDescending { it.sizeBytes }
                        )
                        else -> snapshots.sortedWith(
                            compareByDescending<FsEntrySnapshot> { it.isDirectory }
                                .thenBy { it.name.lowercase() }
                        )
                    }
                }
            }
            fsLoading = false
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
                else fsEntries.filter { e ->
                    if (e.isDirectory) return@filter true
                    when (activeFilter) {
                        "PDF" -> e.ext == "pdf"
                        "Images" -> e.ext in FileTypeResolver.imageExtensions
                        "Videos" -> e.ext in FileTypeResolver.videoExtensions
                        "Docs" -> e.ext in setOf("doc", "docx", "txt", "md", "rtf", "xls", "xlsx", "ppt", "pptx", "csv")
                        "Code" -> e.ext in FileTypeResolver.codeExtensions
                        "Archives" -> e.ext in FileTypeResolver.archiveExtensions
                        else -> true
                    }
                }
            }
            val dirCount = remember(filteredFs) { filteredFs.count { it.isDirectory } }
            val fileCount = remember(filteredFs) { filteredFs.size - dirCount }
            val filePaths = remember(filteredFs) { filteredFs.filterNot { it.isDirectory }.map { it.path } }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    selectedUris = emptySet()
                    if (fsStack.size == 1 && onExitStandalone != null) {
                        onExitStandalone()
                    } else {
                        popFsDir()
                    }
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
                        if (fsLoading) currentFsDir.absolutePath
                        else "${currentFsDir.absolutePath} · $dirCount folder${if (dirCount == 1) "" else "s"} · $fileCount file${if (fileCount == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box {
                    IconButton(onClick = { showFsSortMenu = true }) {
                        Icon(Icons.AutoMirrored.Rounded.Sort, "Sort", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    DropdownMenu(expanded = showFsSortMenu, onDismissRequest = { showFsSortMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(if (fsSortMode == "name") "Name ✓" else "Name") },
                            onClick = { fsSortMode = "name"; showFsSortMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text(if (fsSortMode == "date") "Date modified ✓" else "Date modified") },
                            onClick = { fsSortMode = "date"; showFsSortMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text(if (fsSortMode == "size") "Size ✓" else "Size") },
                            onClick = { fsSortMode = "size"; showFsSortMenu = false }
                        )
                    }
                }
                IconButton(onClick = { showHiddenFiles = !showHiddenFiles }) {
                    Icon(
                        if (showHiddenFiles) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                        contentDescription = if (showHiddenFiles) "Hide hidden files" else "Show hidden files",
                        tint = if (showHiddenFiles) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (filePaths.isNotEmpty()) {
                    IconButton(onClick = {
                        selectedUris = if (selectedUris.size == filePaths.size) emptySet()
                        else filePaths.toSet()
                    }) {
                        Icon(
                            Icons.Rounded.SelectAll,
                            contentDescription = "Select all",
                            tint = if (inSelection) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            AnimatedVisibility(visible = inSelection) {
                MultiImportSelectionBar(
                    count = selectedUris.size,
                    allSelected = filePaths.isNotEmpty() && selectedUris.size == filePaths.size,
                    onSelectAll = {
                        selectedUris = if (selectedUris.size == filePaths.size) emptySet()
                        else filePaths.toSet()
                    },
                    onClear = { selectedUris = emptySet() },
                    onImport = {
                        val pickedPaths = selectedUris.toList()
                        selectedUris = emptySet()
                        scope.launch {
                            val uris = withContext(Dispatchers.IO) {
                                pickedPaths.mapNotNull { p ->
                                    runCatching { storage.getShareableUri(File(p)) }.getOrNull()
                                }
                            }
                            if (uris.isNotEmpty()) onImportUris(uris)
                        }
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

            if (fsLoading && filteredFs.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (fsError != null) {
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
                    contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp)
                ) {
                    itemsIndexed(filteredFs, key = { _, e -> e.path }) { idx, entry ->
                        val cachedCount = if (entry.isDirectory) folderCountCache[entry.path] else null
                        if (entry.isDirectory && cachedCount == null) {
                            LaunchedEffect(entry.path, showHiddenFiles) {
                                val count = withContext(Dispatchers.IO) {
                                    runCatching {
                                        entry.file.listFiles()?.count { showHiddenFiles || !it.name.startsWith('.') } ?: -1
                                    }.getOrDefault(-1)
                                }
                                folderCountCache[entry.path] = count
                            }
                        }

                        // Resolve thumbnail URI lazily ONLY for visible image/video rows off the main thread
                        val needsThumb = !entry.isDirectory &&
                            (entry.ext in FileTypeResolver.imageExtensions || entry.ext in FileTypeResolver.videoExtensions)
                        val thumbUri by produceState<Uri?>(initialValue = null, entry.path, needsThumb) {
                            if (needsThumb) {
                                value = withContext(Dispatchers.IO) {
                                    runCatching { storage.getShareableUri(entry.file) }.getOrNull()
                                }
                            }
                        }

                        LocalFsEntryRow(
                            entry = entry,
                            childCount = cachedCount,
                            thumbnailUri = thumbUri,
                            inSelection = inSelection,
                            selected = entry.path in selectedUris,
                            onClick = {
                                if (entry.isDirectory) {
                                    if (!inSelection) pushFsDir(entry.file)
                                } else if (inSelection) {
                                    toggleUri(entry.path)
                                } else if (entry.ext in FileTypeResolver.imageExtensions) {
                                    scope.launch {
                                        val (queue, targetIdx) = withContext(Dispatchers.IO) {
                                            val imgs = filteredFs.filter { !it.isDirectory && it.ext in FileTypeResolver.imageExtensions }
                                            val uris = imgs.mapNotNull { runCatching { storage.getShareableUri(it.file).toString() }.getOrNull() }
                                            val hit = imgs.indexOfFirst { it.path == entry.path }.coerceAtLeast(0)
                                            uris to hit
                                        }
                                        if (queue.isNotEmpty()) {
                                            MediaSessionHolder.setPhotoQueue(queue, targetIdx.coerceAtMost(queue.lastIndex))
                                            onOpenPhotoCollection()
                                        } else {
                                            onMessage("Could not open ${entry.name}")
                                        }
                                    }
                                } else {
                                    scope.launch {
                                        val uri = withContext(Dispatchers.IO) {
                                            runCatching { storage.getShareableUri(entry.file) }.getOrNull()
                                        }
                                        if (uri != null) {
                                            val siblings = filteredFs.filter {
                                                !it.isDirectory &&
                                                    it.ext !in FileTypeResolver.imageExtensions &&
                                                    it.ext !in FileTypeResolver.videoExtensions &&
                                                    it.ext !in FileTypeResolver.audioExtensions
                                            }
                                            val sibIdx = siblings.indexOfFirst { it.path == entry.path }
                                            if (sibIdx >= 0 && siblings.size > 1) {
                                                ArchivePreviewHolder.siblingQueue = SiblingFileQueue(
                                                    items = siblings.map { sib ->
                                                        SiblingFileRef(
                                                            displayName = sib.name,
                                                            mimeType = sib.mimeType,
                                                            uriProvider = {
                                                                withContext(Dispatchers.IO) {
                                                                    runCatching { storage.getShareableUri(sib.file) }.getOrNull()
                                                                }
                                                            }
                                                        )
                                                    },
                                                    currentIndex = sibIdx
                                                )
                                            } else {
                                                ArchivePreviewHolder.clearSiblingQueue()
                                            }
                                            onOpenDeviceFile(uri.toString(), entry.mimeType, entry.name)
                                        } else {
                                            onMessage("Could not open ${entry.name}")
                                        }
                                    }
                                }
                            },
                            onLongClick = {
                                if (inSelection && !entry.isDirectory) {
                                    toggleUri(entry.path)
                                } else {
                                    contextFsEntry = entry
                                }
                            },
                            onImportToVault = {
                                scope.launch {
                                    val uri = withContext(Dispatchers.IO) {
                                        runCatching { storage.getShareableUri(entry.file) }.getOrNull()
                                    }
                                    if (uri != null) onImportUris(listOf(uri))
                                }
                            },
                            onShare = {
                                scope.launch {
                                    val uri = withContext(Dispatchers.IO) {
                                        runCatching { storage.getShareableUri(entry.file) }.getOrNull()
                                    }
                                    uri?.let {
                                        runCatching { context.startActivity(mediaRepository.buildShareUriIntent(it, entry.mimeType, entry.name)) }
                                    }
                                }
                            },
                            onOpenExternal = {
                                scope.launch {
                                    val uri = withContext(Dispatchers.IO) {
                                        runCatching { storage.getShareableUri(entry.file) }.getOrNull()
                                    }
                                    uri?.let {
                                        runCatching { context.startActivity(mediaRepository.buildOpenWithUriIntent(it, entry.mimeType)) }
                                    }
                                }
                            },
                            onDelete = {
                                scope.launch {
                                    val deleted = withContext(Dispatchers.IO) { runCatching { entry.file.delete() }.getOrDefault(false) }
                                    if (deleted) {
                                        folderCountCache.remove(currentFsDir.absolutePath)
                                        onMessage("Deleted ${entry.name}")
                                        fsRefreshSeq++
                                    } else {
                                        onMessage("Could not delete ${entry.name}")
                                    }
                                }
                            }
                        )
                        if (idx < filteredFs.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 68.dp, end = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            )
                        }
                    }
                }
            }
        } else if (currentSaf != null) {
            val selectableSafUris = remember(safEntries) {
                safEntries.filterNot { it.isDirectory }.map { it.uri.toString() }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    selectedUris = emptySet()
                    popSafDir()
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
                                            if (!inSelection) pushSafDir(entry.uri, entry.name)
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
                                    onClick = { pushSafDir(Uri.parse(root.treeUri), root.displayName) }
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
                                    setFsDirs(listOf(Environment.getExternalStorageDirectory()))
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
                                            setFsDirs(listOf(Environment.getExternalStorageDirectory(), dir))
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

    contextFsEntry?.let { entry ->
        val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { contextFsEntry = null },
            sheetState = sheetState
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                HorizontalDivider(modifier = Modifier.padding(bottom = 4.dp))
                SheetActionItem(
                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                    label = if (entry.isDirectory) "Open Folder" else "Open",
                    onClick = {
                        contextFsEntry = null
                        if (entry.isDirectory) {
                            pushFsDir(entry.file)
                        } else {
                            scope.launch {
                                val uri = withContext(Dispatchers.IO) { runCatching { storage.getShareableUri(entry.file) }.getOrNull() }
                                if (uri != null) {
                                    onOpenDeviceFile(uri.toString(), entry.mimeType, entry.name)
                                } else {
                                    onMessage("Could not open ${entry.name}")
                                }
                            }
                        }
                    }
                )
                if (!entry.isDirectory) {
                    SheetActionItem(
                        icon = Icons.Rounded.SelectAll,
                        label = "Select Multiple",
                        onClick = {
                            contextFsEntry = null
                            toggleUri(entry.path)
                        }
                    )
                    SheetActionItem(
                        icon = Icons.Rounded.SaveAlt,
                        label = "Import to Vault",
                        onClick = {
                            contextFsEntry = null
                            scope.launch {
                                val uri = withContext(Dispatchers.IO) { runCatching { storage.getShareableUri(entry.file) }.getOrNull() }
                                if (uri != null) onImportUris(listOf(uri))
                            }
                        }
                    )
                    SheetActionItem(
                        icon = Icons.Rounded.Share,
                        label = "Share",
                        onClick = {
                            contextFsEntry = null
                            scope.launch {
                                val uri = withContext(Dispatchers.IO) { runCatching { storage.getShareableUri(entry.file) }.getOrNull() }
                                uri?.let { runCatching { context.startActivity(mediaRepository.buildShareUriIntent(it, entry.mimeType, entry.name)) } }
                            }
                        }
                    )
                    SheetActionItem(
                        icon = Icons.AutoMirrored.Rounded.OpenInNew,
                        label = "Open With External App",
                        onClick = {
                            contextFsEntry = null
                            scope.launch {
                                val uri = withContext(Dispatchers.IO) { runCatching { storage.getShareableUri(entry.file) }.getOrNull() }
                                uri?.let { runCatching { context.startActivity(mediaRepository.buildOpenWithUriIntent(it, entry.mimeType)) } }
                            }
                        }
                    )
                }
                SheetActionItem(
                    icon = Icons.Rounded.Description,
                    label = "Rename",
                    onClick = {
                        contextFsEntry = null
                        renameFsEntry = entry
                    }
                )
                SheetActionItem(
                    icon = Icons.Rounded.SdStorage,
                    label = "Copy Path",
                    onClick = {
                        contextFsEntry = null
                        val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("path", entry.path))
                        onMessage("Copied path")
                    }
                )
                SheetActionItem(
                    icon = Icons.Rounded.Security,
                    label = "Details",
                    onClick = {
                        contextFsEntry = null
                        detailsFsEntry = entry
                    }
                )
                SheetActionItem(
                    icon = Icons.Rounded.Delete,
                    label = "Delete",
                    tint = MaterialTheme.colorScheme.error,
                    onClick = {
                        contextFsEntry = null
                        scope.launch {
                            val deleted = withContext(Dispatchers.IO) {
                                runCatching {
                                    if (entry.isDirectory) entry.file.deleteRecursively() else entry.file.delete()
                                }.getOrDefault(false)
                            }
                            if (deleted) {
                                folderCountCache.remove(currentFsDir?.absolutePath.orEmpty())
                                onMessage("Deleted ${entry.name}")
                                fsRefreshSeq++
                            } else {
                                onMessage("Could not delete ${entry.name}")
                            }
                        }
                    }
                )
            }
        }
    }

    renameFsEntry?.let { entry ->
        com.univault.app.ui.components.TextInputDialog(
            title = "Rename",
            label = "New name",
            initialValue = entry.name,
            confirmText = "Rename",
            onDismiss = { renameFsEntry = null },
            onConfirm = { newName ->
                renameFsEntry = null
                val clean = newName.trim()
                if (clean.isNotEmpty() && clean != entry.name) {
                    scope.launch {
                        val renamed = withContext(Dispatchers.IO) {
                            runCatching {
                                val target = File(entry.file.parentFile, clean)
                                if (target.exists()) false else entry.file.renameTo(target)
                            }.getOrDefault(false)
                        }
                        if (renamed) {
                            folderCountCache.remove(currentFsDir?.absolutePath.orEmpty())
                            onMessage("Renamed to $clean")
                            fsRefreshSeq++
                        } else {
                            onMessage("Could not rename (name may already exist)")
                        }
                    }
                }
            }
        )
    }

    detailsFsEntry?.let { entry ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { detailsFsEntry = null },
            title = { Text(entry.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Type: ${if (entry.isDirectory) "Folder" else entry.mimeType}", style = MaterialTheme.typography.bodySmall)
                    if (!entry.isDirectory) {
                        Text("Size: ${FileTypeResolver.formatSize(entry.sizeBytes)}", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("Modified: ${formatTimestamp(entry.lastModified)}", style = MaterialTheme.typography.bodySmall)
                    Text("Path: ${entry.path}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = { detailsFsEntry = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun SheetActionItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = tint)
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

private data class FsEntrySnapshot(
    val file: File,
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val ext: String,
    val mimeType: String
)

private fun formatCompactDate(millis: Long): String {
    if (millis <= 0L) return ""
    return java.text.SimpleDateFormat("M/d/yy", java.util.Locale.getDefault()).format(java.util.Date(millis))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LocalFsEntryRow(
    entry: FsEntrySnapshot,
    childCount: Int?,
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
    val isDir = entry.isDirectory
    val dateLabel = remember(entry.lastModified) { formatCompactDate(entry.lastModified) }
    val subtitleLeft = when {
        !isDir -> FileTypeResolver.formatSize(entry.sizeBytes)
        childCount == null -> "Folder"
        childCount < 0 -> "Protected"
        childCount == 0 -> "Empty"
        childCount == 1 -> "1 item"
        else -> "$childCount items"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                else androidx.compose.ui.graphics.Color.Transparent
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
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
            IosFolderGlyph("#F59E0B", size = 40.dp)
        } else {
            SmartFileIcon(entry.name, entry.mimeType, thumbnailUri = thumbnailUri, size = 42.dp)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                entry.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    subtitleLeft,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (dateLabel.isNotEmpty() && (isDir || inSelection)) {
                    Text(
                        dateLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                        maxLines = 1
                    )
                }
            }
        }
        if (!isDir && !inSelection) {
            if (dateLabel.isNotEmpty()) {
                Text(
                    dateLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    modifier = Modifier.padding(end = 2.dp)
                )
            }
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
