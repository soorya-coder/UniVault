package com.univault.app.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.univault.app.data.repository.VaultRepository
import com.univault.app.ui.components.EmptyStateView
import com.univault.app.ui.components.FolderIconBadge
import com.univault.app.ui.home.CompactFileRow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    repository: VaultRepository,
    onBack: () -> Unit,
    onOpenFile: (Long) -> Unit,
    onOpenFolder: (Long) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val files by repository.searchFiles(query).collectAsStateWithLifecycle(initialValue = emptyList())
    val folders by repository.searchFolders(query).collectAsStateWithLifecycle(initialValue = emptyList())

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search files or folders...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Rounded.Clear, contentDescription = "Clear")
                                }
                            }
                        }
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        if (query.isBlank()) {
            EmptyStateView(
                icon = Icons.Rounded.Search,
                title = "Search your vault",
                subtitle = "Find documents, code files, notebooks, archives, and folders instantly by name or extension.",
                modifier = Modifier.fillMaxSize().padding(padding)
            )
        } else if (files.isEmpty() && folders.isEmpty()) {
            EmptyStateView(
                icon = Icons.Rounded.Search,
                title = "No matches for \"$query\"",
                subtitle = "Try a different keyword or file extension.",
                modifier = Modifier.fillMaxSize().padding(padding)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                if (folders.isNotEmpty()) {
                    item {
                        Text(
                            "Folders (${folders.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                    items(folders, key = { "sf_${it.id}" }) { folder ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenFolder(folder.id) }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FolderIconBadge(folder.colorHex, folder.iconKey, 40.dp)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(folder.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text("Folder", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (files.isNotEmpty()) {
                    item {
                        Text(
                            "Files (${files.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }
                    items(files, key = { "sfile_${it.id}" }) { file ->
                        CompactFileRow(file = file, onClick = { onOpenFile(file.id) })
                    }
                }
            }
        }
    }
}
