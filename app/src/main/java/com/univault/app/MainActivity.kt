package com.univault.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.univault.app.data.local.prefs.UserSettings
import com.univault.app.domain.model.FileCategory
import com.univault.app.domain.model.IncomingSharedFile
import com.univault.app.domain.util.FileTypeResolver
import com.univault.app.ui.categories.CategoriesScreen
import com.univault.app.ui.categories.CategoryDetailScreen
import com.univault.app.ui.favorites.FavoritesScreen
import com.univault.app.ui.files.FilesScreen
import com.univault.app.ui.home.HomeScreen
import com.univault.app.ui.importshare.ImportScreen
import com.univault.app.ui.navigation.BottomNavDestination
import com.univault.app.ui.navigation.NavRoutes
import com.univault.app.ui.search.SearchScreen
import com.univault.app.ui.settings.SettingsScreen
import com.univault.app.ui.theme.UniVaultTheme
import com.univault.app.ui.viewer.UnifiedViewerScreen
import java.util.UUID

class MainActivity : ComponentActivity() {

    private var pendingImportFiles by mutableStateOf<List<IncomingSharedFile>>(emptyList())
    private var pendingImportOpenImmediately by mutableStateOf(false)
    private var pendingImportTargetFolderId by mutableStateOf<Long?>(null)
    private var pendingImportSourceLabel by mutableStateOf("Shared")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        val container = (application as UniVaultApp).container

        setContent {
            val settings by container.settingsRepository.settings.collectAsStateWithLifecycle(
                initialValue = UserSettings()
            )
            UniVaultTheme(themeMode = settings.themeMode) {
                UniVaultRoot(
                    container = container,
                    settings = settings,
                    pendingImportFiles = pendingImportFiles,
                    pendingOpenImmediately = pendingImportOpenImmediately,
                    pendingTargetFolderId = pendingImportTargetFolderId,
                    pendingSourceLabel = pendingImportSourceLabel,
                    onStageSafImports = { uris, targetFolder ->
                        val items = uris.mapNotNull { uri -> buildIncomingItem(uri) }
                        if (items.isNotEmpty()) {
                            pendingImportTargetFolderId = targetFolder
                            pendingImportOpenImmediately = false
                            pendingImportSourceLabel = "Device (SAF)"
                            pendingImportFiles = items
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action ?: return
        val uris = mutableListOf<Uri>()
        var openImmediately = false
        var sourceLabel = "Shared"

        when (action) {
            Intent.ACTION_SEND -> {
                val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                if (uri != null) {
                    uris.add(uri)
                } else {
                    val clip = intent.clipData
                    if (clip != null) {
                        for (i in 0 until clip.itemCount) {
                            clip.getItemAt(i).uri?.let { uris.add(it) }
                        }
                    }
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                if (!list.isNullOrEmpty()) {
                    uris.addAll(list)
                } else {
                    val clip = intent.clipData
                    if (clip != null) {
                        for (i in 0 until clip.itemCount) {
                            clip.getItemAt(i).uri?.let { uris.add(it) }
                        }
                    }
                }
            }
            Intent.ACTION_VIEW -> {
                intent.data?.let {
                    uris.add(it)
                    openImmediately = true
                    sourceLabel = "Open With"
                }
            }
        }

        if (uris.isNotEmpty()) {
            val mapped = uris.mapNotNull { uri -> buildIncomingItem(uri) }
            if (mapped.isNotEmpty()) {
                pendingImportSourceLabel = sourceLabel
                pendingImportOpenImmediately = openImmediately
                pendingImportTargetFolderId = null
                pendingImportFiles = mapped
            }
        }
    }

    private fun buildIncomingItem(uri: Uri): IncomingSharedFile? {
        return runCatching {
            val storage = (application as UniVaultApp).container.storage
            val meta = storage.queryUriMetadata(uri)
            val ext = FileTypeResolver.extractExtension(meta.displayName)
            val category = FileTypeResolver.resolveCategory(ext, meta.mimeType)
            IncomingSharedFile(
                id = UUID.randomUUID().toString(),
                sourceUri = uri,
                originalName = meta.displayName,
                editableName = meta.displayName,
                mimeType = meta.mimeType,
                sizeBytes = meta.sizeBytes,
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

    LaunchedEffect(pendingImportFiles) {
        if (pendingImportFiles.isNotEmpty() && currentRoute != NavRoutes.IMPORT) {
            navController.navigate(NavRoutes.IMPORT)
        }
    }

    val showBottomBar = currentRoute in setOf(
        NavRoutes.HOME,
        NavRoutes.FILES,
        NavRoutes.FILES_WITH_FOLDER,
        NavRoutes.CATEGORIES,
        NavRoutes.FAVORITES,
        NavRoutes.SETTINGS
    )

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    BottomNavDestination.entries.forEach { dest ->
                        val selected = currentRoute == dest.route ||
                            (dest == BottomNavDestination.FILES && currentRoute == NavRoutes.FILES_WITH_FOLDER)
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(dest.route) {
                                    popUpTo(NavRoutes.HOME) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                    contentDescription = dest.label
                                )
                            },
                            label = { Text(dest.label) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = NavRoutes.HOME,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(NavRoutes.HOME) {
                HomeScreen(
                    repository = container.repository,
                    onOpenSearch = { navController.navigate(NavRoutes.SEARCH) },
                    onOpenFile = { fileId -> navController.navigate(NavRoutes.viewer(fileId)) },
                    onOpenFolder = { folderId -> navController.navigate(NavRoutes.filesInFolder(folderId)) },
                    onOpenCategory = { cat -> navController.navigate(NavRoutes.categoryDetail(cat.name)) },
                    onImportPicker = {
                        importTargetFolderForPicker = settings.defaultImportFolderId
                        safPickerLauncher.launch(arrayOf("*/*"))
                    }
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
                    initialFolderId = initialFolder,
                    onOpenFile = { fileId -> navController.navigate(NavRoutes.viewer(fileId)) },
                    onOpenSearch = { navController.navigate(NavRoutes.SEARCH) },
                    onImportPicker = { folderId ->
                        importTargetFolderForPicker = folderId
                        safPickerLauncher.launch(arrayOf("*/*"))
                    }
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
                    onBack = { navController.popBackStack() },
                    onOpenFile = { fileId -> navController.navigate(NavRoutes.viewer(fileId)) },
                    onOpenFolder = { folderId -> navController.navigate(NavRoutes.filesInFolder(folderId)) }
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
                    onOpenFile = { id -> navController.navigate(NavRoutes.viewer(id)) }
                )
            }
        }
    }
}

@Composable
private fun rememberMutableLong(initial: Long?) =
    androidx.compose.runtime.remember { mutableStateOf(initial) }
