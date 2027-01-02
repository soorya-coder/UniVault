package com.univault.app

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.univault.app.data.local.prefs.UserSettings
import com.univault.app.data.media.MediaIndexWorker
import com.univault.app.data.media.MediaPermissionHelper
import com.univault.app.data.player.MediaSessionHolder
import com.univault.app.data.player.PlayableMedia
import com.univault.app.domain.model.FileCategory
import com.univault.app.domain.model.IncomingSharedFile
import com.univault.app.domain.util.FileTypeResolver
import com.univault.app.ui.categories.CategoriesScreen
import com.univault.app.ui.categories.CategoryDetailScreen
import com.univault.app.ui.favorites.FavoritesScreen
import com.univault.app.ui.files.DeviceExplorerPane
import com.univault.app.ui.files.FilesScreen
import com.univault.app.ui.home.HomeScreen
import com.univault.app.ui.importshare.ImportScreen
import com.univault.app.ui.more.MoreScreen
import com.univault.app.ui.music.MiniMusicPlayerBar
import com.univault.app.ui.music.MusicPlayerScreen
import com.univault.app.ui.music.MusicScreen
import com.univault.app.ui.navigation.BottomNavDestination
import com.univault.app.ui.navigation.NavRoutes
import com.univault.app.ui.photos.PhotoViewerScreen
import com.univault.app.ui.photos.PhotosScreen
import com.univault.app.ui.privatevault.PrivateVaultPhotoViewerScreen
import com.univault.app.ui.privatevault.PrivateVaultScreen
import com.univault.app.ui.privatevault.PrivateVaultVideoPlayerScreen
import com.univault.app.ui.search.SearchScreen
import com.univault.app.ui.settings.SettingsScreen
import com.univault.app.ui.theme.UniVaultTheme
import com.univault.app.ui.trash.TrashScreen
import com.univault.app.ui.video.FloatingPopupVideoOverlay
import com.univault.app.ui.video.VideoPlayerScreen
import com.univault.app.ui.video.VideosScreen
import com.univault.app.ui.viewer.ArchiveImageViewerScreen
import com.univault.app.ui.viewer.UnifiedViewerScreen
import com.univault.app.ui.viewer.UriDocumentViewerScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class MainActivity : ComponentActivity() {

    private var pendingImportFiles by mutableStateOf<List<IncomingSharedFile>>(emptyList())
    private var pendingImportOpenImmediately by mutableStateOf(false)
    private var pendingImportTargetFolderId by mutableStateOf<Long?>(null)
    private var pendingImportSourceLabel by mutableStateOf("Shared")
    private var pendingIntentSeq by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        val container = (application as UniVaultApp).container
        if (MediaPermissionHelper.hasAnyMediaAccess(this)) {
            MediaIndexWorker.enqueueScan(this)
        }
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { container.repository.purgeExpiredTrash(retentionDays = 30L) }
            container.publicFolderSync.scheduleSync(delayMs = 1000L)
        }

        setContent {
            val settings by container.settingsRepository.settings.collectAsStateWithLifecycle(
                initialValue = UserSettings()
            )
            UniVaultTheme(themeMode = settings.themeMode) {
                UniVaultRoot(
                    container = container,
                    settings = settings,
                    pendingImportFiles = pendingImportFiles,
                    pendingIntentSeq = pendingIntentSeq,
                    pendingOpenImmediately = pendingImportOpenImmediately,
                    pendingTargetFolderId = pendingImportTargetFolderId,
                    pendingSourceLabel = pendingImportSourceLabel,
                    onStageSafImports = { uris, targetFolder ->
                        lifecycleScope.launch(Dispatchers.IO) {
                            val items = uris.mapNotNull { uri ->
                                runCatching {
                                    contentResolver.takePersistableUriPermission(
                                        uri,
                                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                                    )
                                }
                                buildIncomingItem(uri, null, eagerStageCopy = false)
                            }
                            if (items.isNotEmpty()) {
                                withContext(Dispatchers.Main) {
                                    pendingImportTargetFolderId = targetFolder
                                    pendingImportOpenImmediately = false
                                    pendingImportSourceLabel = "Device (SAF)"
                                    pendingImportFiles = items
                                    pendingIntentSeq++
                                }
                            }
                        }
                    },
                    onClearPendingImport = {
                        pendingImportFiles = emptyList()
                        pendingImportTargetFolderId = null
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        (application as? UniVaultApp)?.container?.publicFolderSync?.scheduleSync(delayMs = 300L)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            val repo = (application as? UniVaultApp)?.container?.privateVaultRepository
            if (repo != null && !repo.suppressAutoLockForPicker) {
                repo.lockVault()
            }
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        MediaSessionHolder.isInPipMode.value = isInPictureInPictureMode
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action ?: return
        val uris = LinkedHashSet<Uri>()
        var openImmediately = false
        var sourceLabel = "Shared"

        when (action) {
            Intent.ACTION_SEND -> {
                val single = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                    ?: intent.data
                single?.let { uris.add(it) }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let { uris.addAll(it) }
                intent.clipData?.let { clip ->
                    for (i in 0 until clip.itemCount) {
                        clip.getItemAt(i).uri?.let { uris.add(it) }
                    }
                }
            }
            Intent.ACTION_VIEW -> {
                intent.data?.let { uris.add(it) }
                intent.clipData?.let { clip ->
                    for (i in 0 until clip.itemCount) {
                        clip.getItemAt(i).uri?.let { uris.add(it) }
                    }
                }
                openImmediately = true
                sourceLabel = "Open With"
            }
        }

        if (uris.isNotEmpty()) {
            val mapped = uris.mapNotNull { uri -> buildIncomingItem(uri, intent.type) }
            if (mapped.isNotEmpty()) {
                // Consume action so configuration changes don't re-trigger
                intent.action = null
                pendingImportSourceLabel = sourceLabel
                pendingImportOpenImmediately = openImmediately
                pendingImportTargetFolderId = null
                pendingImportFiles = mapped
                pendingIntentSeq++
            }
        }
    }

    private fun buildIncomingItem(
        uri: Uri,
        intentMime: String?,
        eagerStageCopy: Boolean = true
    ): IncomingSharedFile? {
        return runCatching {
            val storage = (application as UniVaultApp).container.storage
            val meta = runCatching { storage.queryUriMetadata(uri) }.getOrNull()
            val name = meta?.displayName?.takeIf { it.isNotBlank() }
                ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                ?: "shared_${System.currentTimeMillis()}"
            val mime = meta?.mimeType?.takeIf { it.isNotBlank() && it != "*/*" }
                ?: intentMime?.takeIf { it.isNotBlank() && it != "*/*" }
                ?: FileTypeResolver.resolveMimeType(name)
            val ext = FileTypeResolver.extractExtension(name)
            val category = FileTypeResolver.resolveCategory(ext, mime)

            // Pre-stage a temp copy for external share/open intents while temporary read URI permission is guaranteed active
            var effectiveUri = uri
            if (eagerStageCopy) {
                runCatching {
                    storage.previewCacheDir.mkdirs()
                    val safeName = FileTypeResolver.sanitizeFileName(name)
                    val staged = java.io.File(storage.previewCacheDir, "shared_${Integer.toHexString(uri.toString().hashCode())}_$safeName")
                    if (!staged.exists() || staged.length() == 0L) {
                        contentResolver.openInputStream(uri)?.use { ins ->
                            staged.outputStream().use { outs -> ins.copyTo(outs, 64 * 1024) }
                        }
                    }
                    if (staged.exists() && staged.length() > 0L) {
                        effectiveUri = storage.getShareableUri(staged)
                    }
                }
            }

            IncomingSharedFile(
                id = UUID.randomUUID().toString(),
                sourceUri = effectiveUri,
                originalName = name,
                editableName = name,
                mimeType = mime,
                sizeBytes = (meta?.sizeBytes ?: 0L).coerceAtLeast(0L),
                extension = ext,
                category = category
            )
        }.getOrNull()
    }
}

@Composable
private fun UniVaultRoot(
    container: com.univault.app.di.AppContainer,
    settings: UserSettings,
    pendingImportFiles: List<IncomingSharedFile>,
    pendingIntentSeq: Int,
    pendingOpenImmediately: Boolean,
    pendingTargetFolderId: Long?,
    pendingSourceLabel: String,
    onStageSafImports: (List<Uri>, Long?) -> Unit,
    onClearPendingImport: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    var importTargetFolderForPicker by rememberMutableLong(null)

    val safPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onStageSafImports(uris, importTargetFolderForPicker)
        }
    }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* optional */ }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val isPrivateVaultRoute = currentRoute in setOf(
        NavRoutes.PRIVATE_VAULT,
        NavRoutes.PRIVATE_VAULT_PHOTO,
        NavRoutes.PRIVATE_VAULT_VIDEO
    )
    val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
    LaunchedEffect(isPrivateVaultRoute, activity) {
        if (isPrivateVaultRoute) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
    androidx.compose.runtime.DisposableEffect(activity) {
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    val showBottomBar = currentRoute in setOf(
        NavRoutes.HOME,
        NavRoutes.FILES,
        NavRoutes.FILES_WITH_FOLDER,
        NavRoutes.MUSIC,
        NavRoutes.PHOTOS,
        NavRoutes.VIDEOS
    )
    val showMiniPlayer = !isPrivateVaultRoute &&
        currentRoute != NavRoutes.MUSIC_PLAYER &&
        currentRoute != NavRoutes.VIDEO_PLAYER &&
        currentRoute != NavRoutes.ARCHIVE_IMAGE_VIEWER

    fun openDeviceUriSmart(
        uriString: String,
        mimeType: String,
        displayName: String,
        popUpFromImport: Boolean = false,
        singleTop: Boolean = true
    ) {
        val ext = FileTypeResolver.extractExtension(displayName)
        val navOptions: androidx.navigation.NavOptionsBuilder.() -> Unit = {
            if (popUpFromImport) {
                popUpTo(NavRoutes.IMPORT) { inclusive = true }
            }
            launchSingleTop = singleTop
        }
        when {
            mimeType.startsWith("video/") || ext in FileTypeResolver.videoExtensions -> {
                MediaSessionHolder.setSingleVideo(Uri.parse(uriString), displayName, mimeType)
                navController.navigate(NavRoutes.VIDEO_PLAYER, navOptions)
            }
            mimeType.startsWith("audio/") || ext in FileTypeResolver.audioExtensions -> {
                MediaSessionHolder.playSingleTrack(
                    PlayableMedia(
                        uriString = uriString,
                        title = displayName.substringBeforeLast('.'),
                        mimeType = mimeType.ifBlank { "audio/*" }
                    )
                )
                navController.navigate(NavRoutes.MUSIC_PLAYER, navOptions)
            }
            mimeType.startsWith("image/") || ext in FileTypeResolver.imageExtensions -> {
                MediaSessionHolder.setSinglePhoto(Uri.parse(uriString))
                navController.navigate(NavRoutes.PHOTO_VIEWER, navOptions)
            }
            else -> {
                navController.navigate(NavRoutes.uriViewer(uriString), navOptions)
            }
        }
    }

    LaunchedEffect(pendingIntentSeq, navController) {
        if (pendingIntentSeq > 0 && pendingImportFiles.isNotEmpty()) {
            // Wait until NavHost has attached its graph on cold starts
            var ready = false
            repeat(20) {
                if (runCatching { navController.graph.id }.isSuccess) {
                    ready = true
                    return@repeat
                }
                kotlinx.coroutines.delay(30L)
            }
            if (!ready) return@LaunchedEffect
            if (pendingOpenImmediately && pendingImportFiles.size == 1) {
                val item = pendingImportFiles.first()
                onClearPendingImport()
                openDeviceUriSmart(item.sourceUri.toString(), item.mimeType, item.originalName)
            } else {
                navController.navigate(NavRoutes.IMPORT) {
                    launchSingleTop = true
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .navigationBarsPadding()
                ) {
                    if (showMiniPlayer) {
                        MiniMusicPlayerBar(
                            onExpand = { navController.navigate(NavRoutes.MUSIC_PLAYER) }
                        )
                    }
                    if (showBottomBar) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceAround
                        ) {
                            BottomNavDestination.entries.forEach { dest ->
                                val selected = currentRoute == dest.route ||
                                    (dest == BottomNavDestination.FILES && currentRoute == NavRoutes.FILES_WITH_FOLDER)
                                val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            if (dest == BottomNavDestination.HOME) {
                                                val popped = navController.popBackStack(NavRoutes.HOME, inclusive = false)
                                                if (!popped) {
                                                    navController.navigate(NavRoutes.HOME) {
                                                        popUpTo(NavRoutes.HOME) { inclusive = true }
                                                        launchSingleTop = true
                                                    }
                                                }
                                            } else if (!selected) {
                                                navController.navigate(dest.route) {
                                                    popUpTo(NavRoutes.HOME) { saveState = false }
                                                    launchSingleTop = true
                                                    restoreState = false
                                                }
                                            }
                                        }
                                        .padding(vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .background(
                                                color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                                else Color.Transparent,
                                                shape = RoundedCornerShape(14.dp)
                                            )
                                            .padding(horizontal = 14.dp, vertical = 3.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label,
                                            tint = tint,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Text(
                                        text = dest.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tint,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = NavRoutes.HOME,
                modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding())
            ) {
                composable(NavRoutes.HOME) {
                    HomeScreen(
                        repository = container.repository,
                        mediaRepository = container.mediaRepository,
                        safRepository = container.safRepository,
                        onOpenSearch = { navController.navigate(NavRoutes.SEARCH) },
                        onOpenFile = { fileId -> navController.navigate(NavRoutes.viewer(fileId)) },
                        onOpenFolder = { folderId -> navController.navigate(NavRoutes.filesInFolder(folderId)) },
                        onOpenCategory = { cat -> navController.navigate(NavRoutes.categoryDetail(cat.name)) },
                        onOpenPhotos = { navController.navigate(NavRoutes.PHOTOS) },
                        onOpenVideos = { navController.navigate(NavRoutes.VIDEOS) },
                        onOpenMusic = { navController.navigate(NavRoutes.MUSIC) },
                        onOpenPhotoViewer = { navController.navigate(NavRoutes.PHOTO_VIEWER) },
                        onOpenVideoPlayer = { navController.navigate(NavRoutes.VIDEO_PLAYER) },
                        onImportPicker = {
                            importTargetFolderForPicker = settings.defaultImportFolderId
                            safPickerLauncher.launch(arrayOf("*/*"))
                        },
                        onOpenMore = { navController.navigate(NavRoutes.MORE) },
                        onOpenDeviceStorage = { subPath -> navController.navigate(NavRoutes.deviceStorage(subPath)) }
                    )
                }

                composable(
                    route = NavRoutes.FILES_WITH_FOLDER,
                    arguments = listOf(navArgument("folderId") {
                        type = NavType.LongType
                        defaultValue = -1L
                    })
                ) { entry ->
                    val rawId = entry.arguments?.getLong("folderId") ?: -1L
                    val initialFolder = rawId.takeIf { it > 0L }
                    FilesScreen(
                        repository = container.repository,
                        settingsRepository = container.settingsRepository,
                        mediaRepository = container.mediaRepository,
                        safRepository = container.safRepository,
                        initialFolderId = initialFolder,
                        onOpenFile = { fileId -> navController.navigate(NavRoutes.viewer(fileId)) },
                        onOpenDeviceFile = { uri, mime, name -> openDeviceUriSmart(uri, mime, name) },
                        onOpenSearch = { navController.navigate(NavRoutes.SEARCH) },
                        onImportPicker = { folderId ->
                            importTargetFolderForPicker = folderId
                            safPickerLauncher.launch(arrayOf("*/*"))
                        },
                        onImportUris = { uris, folderId ->
                            onStageSafImports(uris, folderId)
                        },
                        onOpenPhotoCollection = { navController.navigate(NavRoutes.PHOTO_VIEWER) }
                    )
                }

                composable(NavRoutes.MUSIC) {
                    MusicScreen(
                        mediaRepository = container.mediaRepository,
                        onOpenMusicPlayer = { navController.navigate(NavRoutes.MUSIC_PLAYER) }
                    )
                }

                composable(NavRoutes.MUSIC_PLAYER) {
                    MusicPlayerScreen(
                        mediaRepository = container.mediaRepository,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(NavRoutes.PHOTOS) {
                    PhotosScreen(
                        mediaRepository = container.mediaRepository,
                        onOpenPhotoViewer = { navController.navigate(NavRoutes.PHOTO_VIEWER) }
                    )
                }

                composable(NavRoutes.VIDEOS) {
                    VideosScreen(
                        mediaRepository = container.mediaRepository,
                        onOpenPlayer = { navController.navigate(NavRoutes.VIDEO_PLAYER) }
                    )
                }

                composable(NavRoutes.MORE) {
                    MoreScreen(
                        mediaRepository = container.mediaRepository,
                        safRepository = container.safRepository,
                        onOpenPrivateVault = { navController.navigate(NavRoutes.PRIVATE_VAULT) },
                        onOpenCategories = { navController.navigate(NavRoutes.CATEGORIES) },
                        onOpenFavorites = { navController.navigate(NavRoutes.FAVORITES) },
                        onOpenTrash = { navController.navigate(NavRoutes.TRASH) },
                        onOpenSearch = { navController.navigate(NavRoutes.SEARCH) },
                        onOpenSettings = { navController.navigate(NavRoutes.SETTINGS) }
                    )
                }

            composable(NavRoutes.TRASH) {
                TrashScreen(
                    repository = container.repository,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(NavRoutes.CATEGORIES) {
                CategoriesScreen(
                    repository = container.repository,
                    onSelectCategory = { cat -> navController.navigate(NavRoutes.categoryDetail(cat.name)) }
                )
            }

            composable(
                route = NavRoutes.CATEGORY_DETAIL,
                arguments = listOf(navArgument("category") { type = NavType.StringType })
            ) { entry ->
                val catName = entry.arguments?.getString("category") ?: FileCategory.OTHER.name
                val cat = runCatching { FileCategory.valueOf(catName) }.getOrDefault(FileCategory.OTHER)
                CategoryDetailScreen(
                    repository = container.repository,
                    category = cat,
                    onBack = { navController.popBackStack() },
                    onOpenFile = { fileId -> navController.navigate(NavRoutes.viewer(fileId)) }
                )
            }

            composable(NavRoutes.FAVORITES) {
                FavoritesScreen(
                    repository = container.repository,
                    onOpenFile = { fileId -> navController.navigate(NavRoutes.viewer(fileId)) }
                )
            }

            composable(NavRoutes.SETTINGS) {
                SettingsScreen(
                    repository = container.repository,
                    settingsRepository = container.settingsRepository
                )
            }

            composable(NavRoutes.SEARCH) {
                SearchScreen(
                    repository = container.repository,
                    mediaRepository = container.mediaRepository,
                    onBack = { navController.popBackStack() },
                    onOpenFile = { fileId -> navController.navigate(NavRoutes.viewer(fileId)) },
                    onOpenFolder = { folderId -> navController.navigate(NavRoutes.filesInFolder(folderId)) },
                    onOpenDeviceFile = { uri, mime, name -> openDeviceUriSmart(uri, mime, name) },
                    onOpenPhotoCollection = { navController.navigate(NavRoutes.PHOTO_VIEWER) }
                )
            }

            composable(NavRoutes.IMPORT) {
                ImportScreen(
                    repository = container.repository,
                    incomingFiles = pendingImportFiles,
                    defaultFolderId = pendingTargetFolderId ?: settings.defaultImportFolderId,
                    openImmediatelyAfterSingle = pendingOpenImmediately,
                    sourceLabel = pendingSourceLabel,
                    onCancel = {
                        onClearPendingImport()
                        navController.popBackStack()
                    },
                    onOpenWithoutImport = { sharedItem ->
                        onClearPendingImport()
                        openDeviceUriSmart(
                            uriString = sharedItem.sourceUri.toString(),
                            mimeType = sharedItem.mimeType,
                            displayName = sharedItem.editableName,
                            popUpFromImport = true
                        )
                    },
                    onImportComplete = { savedIds, targetFolderId ->
                        onClearPendingImport()
                        if (pendingOpenImmediately && savedIds.size == 1) {
                            navController.navigate(NavRoutes.viewer(savedIds.first())) {
                                popUpTo(NavRoutes.IMPORT) { inclusive = true }
                            }
                        } else {
                            navController.navigate(NavRoutes.filesInFolder(targetFolderId)) {
                                popUpTo(NavRoutes.IMPORT) { inclusive = true }
                            }
                        }
                    }
                )
            }

            composable(
                route = NavRoutes.VIEWER,
                arguments = listOf(navArgument("fileId") { type = NavType.LongType })
            ) { entry ->
                val fileId = entry.arguments?.getLong("fileId") ?: -1L
                UnifiedViewerScreen(
                    fileId = fileId,
                    repository = container.repository,
                    settingsRepository = container.settingsRepository,
                    archiveService = container.archiveService,
                    onBack = { navController.popBackStack() },
                    onOpenFile = { id -> navController.navigate(NavRoutes.viewer(id)) },
                    onOpenVideoPlayer = { navController.navigate(NavRoutes.VIDEO_PLAYER) },
                    onOpenPreviewUri = { uri, mime, name ->
                        openDeviceUriSmart(uri, mime, name, singleTop = false)
                    },
                    onOpenArchiveImageViewer = {
                        navController.navigate(NavRoutes.ARCHIVE_IMAGE_VIEWER)
                    }
                )
            }

            composable(NavRoutes.PHOTO_VIEWER) {
                PhotoViewerScreen(
                    mediaRepository = container.mediaRepository,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(NavRoutes.VIDEO_PLAYER) {
                VideoPlayerScreen(
                    mediaRepository = container.mediaRepository,
                    settingsRepository = container.settingsRepository,
                    onBack = { navController.popBackStack() }
                )
            }

                composable(
                    route = NavRoutes.URI_VIEWER,
                    arguments = listOf(navArgument("uri") { type = NavType.StringType })
                ) { entry ->
                    val decodedUri = entry.arguments?.getString("uri") ?: ""
                    UriDocumentViewerScreen(
                        uriString = decodedUri,
                        mediaRepository = container.mediaRepository,
                        vaultRepository = container.repository,
                        settingsRepository = container.settingsRepository,
                        archiveService = container.archiveService,
                        onBack = { navController.popBackStack() },
                        onOpenVaultFile = { id ->
                            navController.navigate(NavRoutes.viewer(id)) {
                                popUpTo(NavRoutes.URI_VIEWER) { inclusive = true }
                            }
                        },
                        onOpenExtractedFile = { id ->
                            navController.navigate(NavRoutes.viewer(id))
                        },
                        onOpenPreviewUri = { uri, mime, name ->
                            openDeviceUriSmart(uri, mime, name, singleTop = false)
                        },
                        onOpenArchiveImageViewer = {
                            navController.navigate(NavRoutes.ARCHIVE_IMAGE_VIEWER)
                        }
                    )
                }

                composable(NavRoutes.ARCHIVE_IMAGE_VIEWER) {
                    ArchiveImageViewerScreen(
                        archiveService = container.archiveService,
                        repository = container.repository,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(
                    route = NavRoutes.DEVICE_STORAGE,
                    arguments = listOf(navArgument("path") {
                        type = NavType.StringType
                        defaultValue = ""
                        nullable = true
                    })
                ) { entry ->
                    val subPath = entry.arguments?.getString("path").orEmpty()
                    val storageSnack = androidx.compose.runtime.remember { androidx.compose.material3.SnackbarHostState() }
                    val storageScope = androidx.compose.runtime.rememberCoroutineScope()
                    Scaffold(
                        snackbarHost = { androidx.compose.material3.SnackbarHost(storageSnack) },
                        containerColor = MaterialTheme.colorScheme.background,
                        contentWindowInsets = WindowInsets(0, 0, 0, 0)
                    ) { p ->
                        Box(modifier = Modifier.fillMaxSize().padding(p)) {
                            DeviceExplorerPane(
                                mediaRepository = container.mediaRepository,
                                safRepository = container.safRepository,
                                onOpenDeviceFile = { uri, mime, name -> openDeviceUriSmart(uri, mime, name) },
                                onOpenPhotoCollection = { navController.navigate(NavRoutes.PHOTO_VIEWER) },
                                onImportUris = { uris -> onStageSafImports(uris, settings.defaultImportFolderId) },
                                onMessage = { msg -> storageScope.launch { storageSnack.showSnackbar(msg) } },
                                initialFsPath = subPath,
                                onExitStandalone = { navController.popBackStack() }
                            )
                        }
                    }
                }

                composable(NavRoutes.PRIVATE_VAULT) {
                    PrivateVaultScreen(
                        repository = container.privateVaultRepository,
                        onBack = { navController.popBackStack() },
                        onOpenPhoto = { itemId -> navController.navigate(NavRoutes.privateVaultPhoto(itemId)) },
                        onOpenVideo = { itemId -> navController.navigate(NavRoutes.privateVaultVideo(itemId)) }
                    )
                }

                composable(
                    route = NavRoutes.PRIVATE_VAULT_PHOTO,
                    arguments = listOf(navArgument("itemId") { type = NavType.StringType })
                ) { entry ->
                    val itemId = entry.arguments?.getString("itemId") ?: ""
                    PrivateVaultPhotoViewerScreen(
                        repository = container.privateVaultRepository,
                        initialItemId = itemId,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(
                    route = NavRoutes.PRIVATE_VAULT_VIDEO,
                    arguments = listOf(navArgument("itemId") { type = NavType.StringType })
                ) { entry ->
                    val itemId = entry.arguments?.getString("itemId") ?: ""
                    PrivateVaultVideoPlayerScreen(
                        repository = container.privateVaultRepository,
                        itemId = itemId,
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }

        // In-app draggable, resizable floating Popup Video Player (hidden inside Private Vault)
        if (!isPrivateVaultRoute) {
            FloatingPopupVideoOverlay(
                onExpandToFullScreen = { navController.navigate(NavRoutes.VIDEO_PLAYER) }
            )
        }
    }
}

@Composable
private fun rememberMutableLong(initial: Long?) =
    androidx.compose.runtime.remember { mutableStateOf(initial) }
