package com.univault.app.ui.more

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.univault.app.data.media.MediaIndexWorker
import com.univault.app.data.media.MediaPermissionHelper
import com.univault.app.data.media.MediaRepository
import com.univault.app.data.media.SafRepository
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreScreen(
    mediaRepository: MediaRepository,
    safRepository: SafRepository,
    onOpenCategories: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenPrivateVault: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val imageCount by mediaRepository.observeImageCount().collectAsStateWithLifecycle(initialValue = 0)
    val videoCount by mediaRepository.observeVideoCount().collectAsStateWithLifecycle(initialValue = 0)
    val safRoots by safRepository.observeRoots().collectAsStateWithLifecycle(initialValue = emptyList())
    val accessLevel = MediaPermissionHelper.getVisualMediaAccess(context)
    val publicSync = remember(context) {
        (context.applicationContext as com.univault.app.UniVaultApp).container.publicFolderSync
    }
    var hasRootAccess by remember { androidx.compose.runtime.mutableStateOf(publicSync.hasRootStorageAccess()) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                hasRootAccess = publicSync.hasRootStorageAccess()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val treeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                safRepository.addTreeRoot(uri)
                    .onSuccess { snackbarHostState.showSnackbar("Added folder: ${it.displayName}") }
                    .onFailure { snackbarHostState.showSnackbar("Failed: ${it.message}") }
            }
        }
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        MediaIndexWorker.enqueueScan(context, true)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = { TopAppBar(title = { Text("More") }) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column {
                        MoreItemRow(Icons.Rounded.Lock, "Private Vault", "Password-locked encrypted photos & videos", onOpenPrivateVault)
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        MoreItemRow(Icons.Rounded.Category, "Categories", "Browse Vault files by document type", onOpenCategories)
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        MoreItemRow(Icons.Rounded.Favorite, "Favorites", "Starred documents, code, and media", onOpenFavorites)
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        MoreItemRow(Icons.Rounded.DeleteOutline, "Recently Deleted (Trash)", "Deleted items kept for 30 days", onOpenTrash)
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        MoreItemRow(Icons.Rounded.Search, "Global Search", "Search across Vault & indexed files", onOpenSearch)
                    }
                }
            }
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column {
                        MoreItemRow(
                            Icons.Rounded.CreateNewFolder,
                            if (hasRootAccess) "Sync UniVault/ Folder" else "Show UniVault/ at Storage Root",
                            if (hasRootAccess) "Mirroring exact folders to Internal Storage/UniVault · Tap to sync now"
                            else "Currently in Download/UniVault · Tap to allow /UniVault in Files"
                        ) {
                            if (hasRootAccess) {
                                scope.launch {
                                    val res = publicSync.syncNow()
                                    snackbarHostState.showSnackbar("Synced ${res.filesSynced} file(s), ${res.foldersSynced} folder(s) to ${res.locationLabel}")
                                }
                            } else {
                                val intent = publicSync.buildAllFilesAccessIntent()
                                if (intent != null) {
                                    runCatching { context.startActivity(intent) }
                                        .onFailure { scope.launch { snackbarHostState.showSnackbar("Open Settings → All files access to enable") } }
                                } else {
                                    permLauncher.launch(MediaPermissionHelper.requiredMediaPermissions())
                                }
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        MoreItemRow(
                            Icons.Rounded.Security,
                            if (hasRootAccess) "All Files Access (Granted)" else "Grant All Files Access",
                            if (hasRootAccess) "Full access enabled · $imageCount photos · $videoCount videos"
                            else "Tap to allow managing & viewing all folders and files in Internal Storage"
                        ) {
                            if (hasRootAccess) {
                                permLauncher.launch(MediaPermissionHelper.requiredMediaPermissions())
                            } else {
                                val intent = MediaPermissionHelper.buildAllFilesAccessIntent(context)
                                if (intent != null) {
                                    runCatching { context.startActivity(intent) }
                                        .onFailure { scope.launch { snackbarHostState.showSnackbar("Open Settings → Apps → UniVault → All files access") } }
                                } else {
                                    permLauncher.launch(MediaPermissionHelper.requiredMediaPermissions())
                                }
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        MoreItemRow(
                            Icons.Rounded.CreateNewFolder,
                            "Grant Folder / SD Card (SAF)",
                            "${safRoots.size} persistent folder(s) granted"
                        ) { treeLauncher.launch(null) }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        MoreItemRow(
                            Icons.Rounded.Refresh,
                            "Rescan Device Index",
                            "Incremental MediaStore + SAF refresh"
                        ) {
                            MediaIndexWorker.enqueueScan(context, replace = true)
                            scope.launch { snackbarHostState.showSnackbar("Scanning device media in background...") }
                        }
                    }
                }
            }
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    MoreItemRow(Icons.Rounded.Settings, "Settings", "Theme, player, code viewer, cache & privacy", onOpenSettings)
                }
            }
        }
    }
}

@Composable
private fun MoreItemRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
