package com.univault.app.ui.music

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.univault.app.data.media.MediaIndexWorker
import com.univault.app.data.media.MediaPermissionHelper
import com.univault.app.data.media.MediaRepository
import com.univault.app.data.player.AudioLibraryLoader
import com.univault.app.data.player.MediaSessionHolder
import com.univault.app.data.player.PlayableMedia
import com.univault.app.ui.components.EmptyStateView
import com.univault.app.ui.video.formatDuration
import kotlinx.coroutines.launch

private enum class MusicTab(val label: String) {
    SONGS("Songs"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    FAVORITES("Liked")
}

private val SpotifyGreen = Color(0xFF1DB954)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicScreen(
    mediaRepository: MediaRepository,
    onOpenMusicPlayer: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val favoriteEntities by mediaRepository.observeAudio().collectAsStateWithLifecycle(initialValue = emptyList())
    val favUris = remember(favoriteEntities) {
        favoriteEntities.filter { it.isFavorite }.map { it.uriString }.toSet()
    }
    val currentQueue by MediaSessionHolder.musicQueue.collectAsStateWithLifecycle()
    val currentIndex by MediaSessionHolder.currentMusicIndex.collectAsStateWithLifecycle()
    val activeUri = currentQueue.getOrNull(currentIndex)?.uriString

    var hasAudioPerm by remember { mutableStateOf(MediaPermissionHelper.hasAudioAccess(context)) }
    var tracks by remember { mutableStateOf<List<PlayableMedia>>(emptyList()) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedAlbum by remember { mutableStateOf<String?>(null) }
    var selectedArtist by remember { mutableStateOf<String?>(null) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    fun reloadTracks() {
        scope.launch {
            tracks = AudioLibraryLoader.loadAudioTracks(context)
        }
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasAudioPerm = MediaPermissionHelper.hasAudioAccess(context)
        if (hasAudioPerm) {
            MediaIndexWorker.enqueueScan(context, replace = true)
            reloadTracks()
        }
    }

    LaunchedEffect(Unit) {
        hasAudioPerm = MediaPermissionHelper.hasAudioAccess(context)
        if (hasAudioPerm) reloadTracks()
    }

    val filtered = remember(tracks, searchQuery) {
        if (searchQuery.isBlank()) tracks
        else tracks.filter {
            it.title.contains(searchQuery, true) ||
                it.artist.contains(searchQuery, true) ||
                it.album.contains(searchQuery, true)
        }
    }

    val activeDrillDown = selectedAlbum ?: selectedArtist
    val tab = MusicTab.entries[selectedTab]

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(activeDrillDown ?: "Music", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (activeDrillDown != null) {
                        IconButton(onClick = { selectedAlbum = null; selectedArtist = null }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showSearch = !showSearch; if (!showSearch) searchQuery = "" }) {
                        Icon(Icons.Rounded.Search, "Search music")
                    }
                    IconButton(onClick = {
                        MediaIndexWorker.enqueueScan(context, replace = true)
                        reloadTracks()
                    }) {
                        Icon(Icons.Rounded.Refresh, "Refresh library")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (showSearch) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search songs, artists, albums...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            if (!hasAudioPerm && tracks.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Rounded.MusicNote,
                    title = "Play your music like Spotify",
                    subtitle = "Grant audio permission to browse songs, albums, and artists with background playback and queue controls.",
                    actionLabel = "Grant Audio Access",
                    onAction = { permLauncher.launch(MediaPermissionHelper.requiredMediaPermissions()) },
                    modifier = Modifier.weight(1f)
                )
                return@Column
            }

            if (activeDrillDown == null) {
                ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
                    MusicTab.entries.forEachIndexed { idx, t ->
                        Tab(selected = selectedTab == idx, onClick = { selectedTab = idx }, text = { Text(t.label) })
                    }
                }
            }

            val displayList = when {
                selectedAlbum != null -> filtered.filter { it.album == selectedAlbum }
                selectedArtist != null -> filtered.filter { it.artist == selectedArtist }
                tab == MusicTab.SONGS -> filtered
                tab == MusicTab.FAVORITES -> filtered.filter { it.uriString in favUris }
                else -> emptyList()
            }

            when {
                activeDrillDown == null && tab == MusicTab.ALBUMS -> {
                    val albums = remember(filtered) {
                        filtered.groupBy { it.album }.entries.sortedBy { it.key.lowercase() }
                    }
                    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 90.dp)) {
                        items(albums, key = { it.key }) { (album, list) ->
                            val first = list.first()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedAlbum = album }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AlbumArtBox(first.albumArtUri, 52.dp, fallbackIcon = Icons.Rounded.Album)
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(album, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${first.artist} · ${list.size} tracks", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                activeDrillDown == null && tab == MusicTab.ARTISTS -> {
                    val artists = remember(filtered) {
                        filtered.groupBy { it.artist }.entries.sortedBy { it.key.lowercase() }
                    }
                    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 90.dp)) {
                        items(artists, key = { it.key }) { (artist, list) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedArtist = artist }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier.size(50.dp).clip(CircleShape).background(SpotifyGreen.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Person, null, tint = SpotifyGreen)
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(artist, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${list.size} songs", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                displayList.isEmpty() -> {
                    EmptyStateView(
                        icon = Icons.Rounded.MusicNote,
                        title = if (tab == MusicTab.FAVORITES) "No liked songs yet" else "No audio files found",
                        subtitle = "Songs on your device will appear here automatically.",
                        actionLabel = if (tab != MusicTab.FAVORITES) "Rescan" else null,
                        onAction = if (tab != MusicTab.FAVORITES) ({ reloadTracks() }) else null,
                        modifier = Modifier.weight(1f)
                    )
                }
                else -> {
                    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = {
                                        MediaSessionHolder.setMusicQueue(displayList, 0, showMini = true)
                                        onOpenMusicPlayer()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
                                    shape = RoundedCornerShape(24.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Play All", fontWeight = FontWeight.Bold)
                                }
                                Card(
                                    modifier = Modifier.clickable {
                                        val shuffled = displayList.shuffled()
                                        MediaSessionHolder.setMusicQueue(shuffled, 0, showMini = true)
                                        onOpenMusicPlayer()
                                    },
                                    shape = RoundedCornerShape(24.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Rounded.Shuffle, null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Shuffle", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }

                        itemsIndexed(displayList, key = { _, t -> t.uriString }) { idx, track ->
                            val isPlayingThis = track.uriString == activeUri
                            val isFav = track.uriString in favUris
                            TrackRow(
                                track = track,
                                isActive = isPlayingThis,
                                isFavorite = isFav,
                                onClick = {
                                    MediaSessionHolder.setMusicQueue(displayList, idx, showMini = true)
                                    onOpenMusicPlayer()
                                },
                                onPlayNext = {
                                    MediaSessionHolder.addTrackToQueue(track, playNext = true)
                                    scope.launch { snackbarHostState.showSnackbar("Playing next: ${track.title}") }
                                },
                                onAddToQueue = {
                                    MediaSessionHolder.addTrackToQueue(track, playNext = false)
                                    scope.launch { snackbarHostState.showSnackbar("Added to queue: ${track.title}") }
                                },
                                onToggleFav = {
                                    scope.launch { mediaRepository.toggleFavorite(track.uriString, isFav) }
                                },
                                onShare = {
                                    runCatching {
                                        context.startActivity(mediaRepository.buildShareUriIntent(Uri.parse(track.uriString), track.mimeType, track.title))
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
private fun TrackRow(
    track: PlayableMedia,
    isActive: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onToggleFav: () -> Unit,
    onShare: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AlbumArtBox(track.albumArtUri, 48.dp)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                track.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                color = if (isActive) SpotifyGreen else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "${track.artist} · ${formatDuration(track.durationMs)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onToggleFav) {
            Icon(
                if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = "Like",
                tint = if (isFavorite) SpotifyGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
        Box {
            IconButton(onClick = { expanded = true }) {
                Icon(Icons.Rounded.MoreVert, "More")
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(text = { Text("Play Next") }, leadingIcon = { Icon(Icons.Rounded.QueuePlayNext, null) }, onClick = { expanded = false; onPlayNext() })
                DropdownMenuItem(text = { Text("Add to Queue") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, null) }, onClick = { expanded = false; onAddToQueue() })
                DropdownMenuItem(text = { Text("Share") }, leadingIcon = { Icon(Icons.Rounded.Share, null) }, onClick = { expanded = false; onShare() })
            }
        }
    }
}

@Composable
fun AlbumArtBox(
    artUri: String?,
    size: Dp,
    cornerRadius: Dp = 10.dp,
    fallbackIcon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Rounded.MusicNote
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.linearGradient(listOf(Color(0xFF1DB954).copy(alpha = 0.7f), Color(0xFF0F172A)))
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(fallbackIcon, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(size * 0.45f))
        if (!artUri.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(Uri.parse(artUri))
                    .crossfade(true)
                    .build(),
                contentDescription = "Album art",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
