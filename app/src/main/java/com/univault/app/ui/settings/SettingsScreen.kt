package com.univault.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.univault.app.data.local.prefs.SettingsRepository
import com.univault.app.data.local.prefs.UserSettings
import com.univault.app.data.repository.VaultRepository
import com.univault.app.domain.model.StorageStats
import com.univault.app.domain.model.ThemeMode
import com.univault.app.domain.util.FileTypeResolver
import com.univault.app.ui.components.FolderPickerSheet
import com.univault.app.ui.components.StorageUsageCard
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    repository: VaultRepository,
    settingsRepository: SettingsRepository
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = UserSettings())
    val stats by repository.observeStorageStats().collectAsStateWithLifecycle(
        initialValue = StorageStats(0, 0, 0, 0, 0, emptyMap(), 0)
    )
    val allFolders by repository.observeAllFolders().collectAsStateWithLifecycle(initialValue = emptyList())

    var showThemeDialog by remember { mutableStateOf(false) }
    var showFolderPicker by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }

    val defaultFolderName = allFolders.firstOrNull { it.id == settings.defaultImportFolderId }?.name ?: "Vault Root"

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = { TopAppBar(title = { Text("Settings") }) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                StorageUsageCard(stats = stats)
            }

            item {
                SettingsGroup("Appearance & Display") {
                    SettingRow(
                        icon = Icons.Rounded.Palette,
                        title = "Theme",
                        subtitle = settings.themeMode.label,
                        onClick = { showThemeDialog = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SettingSwitchRow(
                        icon = Icons.Rounded.Visibility,
                        title = "Show hidden files",
                        subtitle = "Display dotfiles starting with '.'",
                        checked = settings.showHiddenFiles,
                        onCheckedChange = { scope.launch { settingsRepository.setShowHiddenFiles(it) } }
                    )
                }
            }

            item {
                SettingsGroup("Import & Viewer Defaults") {
                    SettingRow(
                        icon = Icons.Rounded.Folder,
                        title = "Default import destination",
                        subtitle = defaultFolderName,
                        onClick = { showFolderPicker = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SettingSwitchRow(
                        icon = Icons.Rounded.Code,
                        title = "Line numbers in code viewer",
                        subtitle = "Show gutter line numbers for source files",
                        checked = settings.showLineNumbers,
                        onCheckedChange = { scope.launch { settingsRepository.setShowLineNumbers(it) } }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SettingSwitchRow(
                        icon = Icons.Rounded.Code,
                        title = "Word wrap in code viewer",
                        subtitle = "Wrap long lines instead of horizontal scrolling",
                        checked = settings.wordWrapInCode,
                        onCheckedChange = { scope.launch { settingsRepository.setWordWrap(it) } }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Code font size", style = MaterialTheme.typography.bodyLarge)
                            Text("${settings.codeFontSizeSp} sp", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        Slider(
                            value = settings.codeFontSizeSp.toFloat(),
                            onValueChange = { scope.launch { settingsRepository.setCodeFontSize(it.toInt()) } },
                            valueRange = 10f..22f,
                            steps = 11
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SettingSwitchRow(
                        icon = Icons.Rounded.Info,
                        title = "Remember reading position",
                        subtitle = "Restore last PDF page, scroll offset, or spreadsheet sheet",
                        checked = settings.autoRememberReadingPosition,
                        onCheckedChange = { scope.launch { settingsRepository.setRememberReadingPosition(it) } }
                    )
                }
            }

            item {
                SettingsGroup("File Extension Associations") {
                    settings.defaultViewerAssociations.entries.forEachIndexed { idx, (ext, handler) ->
                        if (idx > 0) HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(".${ext.uppercase()}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            Text(handler, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            item {
                SettingsGroup("Maintenance & Privacy") {
                    SettingRow(
                        icon = Icons.Rounded.CleaningServices,
                        title = "Clear preview & export cache",
                        subtitle = "Current cache: ${FileTypeResolver.formatSize(stats.cacheBytes)}",
                        onClick = {
                            scope.launch {
                                val cleared = repository.clearCache()
                                snackbarHostState.showSnackbar("Cleared ${FileTypeResolver.formatSize(cleared)}")
                            }
                        }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SettingRow(
                        icon = Icons.Rounded.Security,
                        title = "Privacy & Security",
                        subtitle = "100% local processing · No cloud uploads · Zip Slip protected",
                        onClick = { showAboutDialog = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SettingRow(
                        icon = Icons.Rounded.Info,
                        title = "About UniVault",
                        subtitle = "Version 1.0.0 · Universal File Manager & Viewer",
                        onClick = { showAboutDialog = true }
                    )
                }
            }
        }
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text("Choose Theme") },
            text = {
                Column {
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    scope.launch { settingsRepository.setThemeMode(mode) }
                                    showThemeDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = settings.themeMode == mode, onClick = {
                                scope.launch { settingsRepository.setThemeMode(mode) }
                                showThemeDialog = false
                            })
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) { Text("Close") }
            }
        )
    }

    if (showFolderPicker) {
        FolderPickerSheet(
            title = "Default Import Destination",
            folders = allFolders,
            onDismiss = { showFolderPicker = false },
            onSelect = { folderId ->
                showFolderPicker = false
                scope.launch { settingsRepository.setDefaultImportFolder(folderId) }
            }
        )
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text("UniVault Privacy & About") },
            text = {
                Text(
                    "UniVault processes all documents, code files, notebooks, spreadsheets, and archives 100% locally on your device.\n\n" +
                        "• Zero cloud uploads or external tracking.\n" +
                        "• Uses Android Storage Access Framework (SAF) and private app storage.\n" +
                        "• Protects against archive path traversal (Zip Slip) and oversized extraction bombs.\n" +
                        "• Never executes imported code automatically."
                )
            },
            confirmButton = {
                TextButton(onClick = { showAboutDialog = false }) { Text("OK") }
            }
        )
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)
        )
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
        ) {
            Column { content() }
        }
    }
}

@Composable
private fun SettingRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingSwitchRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
