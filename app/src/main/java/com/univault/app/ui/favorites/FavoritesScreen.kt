package com.univault.app.ui.favorites

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.univault.app.data.repository.VaultRepository
import com.univault.app.ui.components.EmptyStateView
import com.univault.app.ui.home.CompactFileRow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesScreen(
    repository: VaultRepository,
    onOpenFile: (Long) -> Unit
) {
    val favorites by repository.observeFavorites().collectAsStateWithLifecycle(initialValue = emptyList())

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Favorites") })
        }
    ) { padding ->
        if (favorites.isEmpty()) {
            EmptyStateView(
                icon = Icons.Rounded.FavoriteBorder,
                title = "No starred files yet",
                subtitle = "Tap the heart icon on any file or inside the viewer to pin it here for instant access.",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                items(favorites, key = { it.id }) { file ->
                    CompactFileRow(file = file, onClick = { onOpenFile(file.id) }, showFavoriteBadge = true)
                }
            }
        }
    }
}
