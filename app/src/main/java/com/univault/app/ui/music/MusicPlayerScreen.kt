package com.univault.app.ui.music

import android.content.ComponentName
import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.univault.app.data.media.MediaRepository
import com.univault.app.data.player.MediaPlaybackService
import com.univault.app.data.player.MediaSessionHolder
import com.univault.app.ui.video.formatDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val BrandGreen = Color(0xFF1DB954)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicPlayerScreen(
    mediaRepository: MediaRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val queue by MediaSessionHolder.musicQueue.collectAsStateWithLifecycle()
    val currentIndex by MediaSessionHolder.currentMusicIndex.collectAsStateWithLifecycle()
    val audioEntities by mediaRepository.observeAudio().collectAsStateWithLifecycle(initialValue = emptyList())

    if (queue.isEmpty()) {
        onBack()
        return
    }

    val currentTrack = queue.getOrNull(currentIndex) ?: queue.first()
    val isFavorite = audioEntities.firstOrNull { it.uriString == currentTrack.uriString }?.isFavorite == true

    var controller by remember { mutableStateOf<MediaController?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var currentPos by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(currentTrack.durationMs) }
    var shuffle by remember { mutableStateOf(false) }
    var repeatMode by remember { mutableIntStateOf(Player.REPEAT_MODE_ALL) }
    var speed by remember { mutableFloatStateOf(1.0f) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showTimerMenu by remember { mutableStateOf(false) }
    var sleepTimerMinutes by remember { mutableIntStateOf(0) }

    val artScale by animateFloatAsState(if (isPlaying) 1.0f else 0.91f, label = "artScale")

    // Bind to shared MediaPlaybackService so playback continues seamlessly in background!
    DisposableEffect(context) {
        val token = SessionToken(context, ComponentName(context, MediaPlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) {
                    duration = (controller?.duration ?: 0L).coerceAtLeast(currentTrack.durationMs)
                }
                if (state == Player.STATE_ENDED) {
                    if (repeatMode == Player.REPEAT_MODE_ONE) {
                        controller?.seekTo(0)
                        controller?.play()
                    } else if (currentIndex < queue.lastIndex) {
                        MediaSessionHolder.setCurrentMusicIndex(currentIndex + 1)
                    } else if (repeatMode == Player.REPEAT_MODE_ALL && queue.isNotEmpty()) {
                        MediaSessionHolder.setCurrentMusicIndex(0)
                    }
                }
            }
        }
        future.addListener({
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            c.addListener(listener)
            controller = c
            isPlaying = c.isPlaying
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            controller?.removeListener(listener)
            // Intentionally DO NOT pause on dispose -> keeps playing in background & mini-player!
            controller?.release()
            MediaController.releaseFuture(future)
        }
    }

    LaunchedEffect(controller, currentTrack.uriString) {
        val c = controller ?: return@LaunchedEffect
        val alreadyLoaded = c.currentMediaItem?.localConfiguration?.uri?.toString() == currentTrack.uriString
        if (!alreadyLoaded) {
            val item = MediaItem.Builder()
                .setUri(Uri.parse(currentTrack.uriString))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(currentTrack.title)
                        .setArtist(currentTrack.artist)
                        .setAlbumTitle(currentTrack.album)
                        .apply {
                            currentTrack.albumArtUri?.let { setArtworkUri(Uri.parse(it)) }
                        }
                        .build()
                )
                .build()
            c.setMediaItem(item)
            c.setPlaybackSpeed(speed)
            c.prepare()
            c.playWhenReady = true
        }
    }

    LaunchedEffect(controller) {
        while (true) {
            val c = controller
            if (c != null) {
                currentPos = c.currentPosition.coerceAtLeast(0L)
                duration = c.duration.coerceAtLeast(currentTrack.durationMs)
                isPlaying = c.isPlaying
            }
            delay(400L)
        }
    }

    LaunchedEffect(sleepTimerMinutes) {
        if (sleepTimerMinutes > 0) {
            delay(sleepTimerMinutes * 60_000L)
            controller?.pause()
            sleepTimerMinutes = 0
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0E3A24), Color(0xFF0D1117), Color(0xFF090B0F))
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(18.dp))
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Minimize", tint = Color.White, modifier = Modifier.size(30.dp))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Text("PLAYING FROM QUEUE", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.65f))
                    Text(currentTrack.album, style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { showQueueSheet = true }) {
                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Queue", tint = Color.White)
                }
            }

            Spacer(modifier = Modifier.weight(0.6f))

            // Hero Album Art
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.86f)
                    .aspectRatio(1f)
                    .scale(artScale)
            ) {
                AlbumArtBox(currentTrack.albumArtUri, 320.dp, cornerRadius = 22.dp)
            }

            Spacer(modifier = Modifier.weight(0.6f))

            // Title + Artist + Favorite
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        currentTrack.title,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${currentTrack.artist} · ${currentTrack.album}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = {
                    scope.launch { mediaRepository.toggleFavorite(currentTrack.uriString, isFavorite) }
                }) {
                    Icon(
                        if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        "Favorite",
                        tint = if (isFavorite) BrandGreen else Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Seek Bar
            Slider(
                value = if (duration > 0L) (currentPos.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f,
                onValueChange = { frac ->
                    val target = (frac * duration).toLong()
                    currentPos = target
                    controller?.seekTo(target)
                },
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = BrandGreen,
                    inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(formatDuration(currentPos), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f))
                Text(formatDuration(duration), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f))
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Main Transport Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = { shuffle = !shuffle }) {
                    Icon(Icons.Rounded.Shuffle, "Shuffle", tint = if (shuffle) BrandGreen else Color.White.copy(alpha = 0.7f))
                }
                IconButton(
                    onClick = {
                        if (currentPos > 4000L) controller?.seekTo(0L)
                        else if (currentIndex > 0) MediaSessionHolder.setCurrentMusicIndex(currentIndex - 1)
                        else if (queue.isNotEmpty()) MediaSessionHolder.setCurrentMusicIndex(queue.lastIndex)
                    },
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(38.dp))
                }
                IconButton(
                    onClick = { controller?.let { if (it.isPlaying) it.pause() else it.play() } },
                    modifier = Modifier
                        .size(74.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                ) {
                    Icon(
                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        "Play/Pause",
                        tint = Color.Black,
                        modifier = Modifier.size(44.dp)
                    )
                }
                IconButton(
                    onClick = {
                        if (shuffle && queue.size > 1) {
                            MediaSessionHolder.setCurrentMusicIndex((queue.indices - currentIndex).random())
                        } else if (currentIndex < queue.lastIndex) {
                            MediaSessionHolder.setCurrentMusicIndex(currentIndex + 1)
                        } else if (queue.isNotEmpty()) {
                            MediaSessionHolder.setCurrentMusicIndex(0)
                        }
                    },
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(38.dp))
                }
                IconButton(onClick = {
                    repeatMode = when (repeatMode) {
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_OFF
                        else -> Player.REPEAT_MODE_ALL
                    }
                }) {
                    Icon(
                        if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        "Repeat",
                        tint = if (repeatMode != Player.REPEAT_MODE_OFF) BrandGreen else Color.White.copy(alpha = 0.7f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Secondary Row: Speed, Sleep Timer, Share
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = speed != 1.0f,
                    onClick = {
                        val list = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                        val next = list[(list.indexOf(speed) + 1) % list.size]
                        speed = next
                        controller?.setPlaybackSpeed(next)
                    },
                    label = { Text("${speed}x", color = Color.White) }
                )
                Box {
                    FilterChip(
                        selected = sleepTimerMinutes > 0,
                        onClick = { showTimerMenu = true },
                        label = { Text(if (sleepTimerMinutes > 0) "${sleepTimerMinutes}m" else "Timer", color = Color.White) },
                        leadingIcon = { Icon(Icons.Rounded.Timer, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
                    )
                    DropdownMenu(expanded = showTimerMenu, onDismissRequest = { showTimerMenu = false }) {
                        listOf(0 to "Off", 15 to "15 min", 30 to "30 min", 60 to "60 min").forEach { (m, label) ->
                            DropdownMenuItem(text = { Text(label) }, onClick = { sleepTimerMinutes = m; showTimerMenu = false })
                        }
                    }
                }
                IconButton(onClick = {
                    runCatching {
                        context.startActivity(
                            mediaRepository.buildShareUriIntent(Uri.parse(currentTrack.uriString), currentTrack.mimeType, currentTrack.title)
                        )
                    }
                }) {
                    Icon(Icons.Rounded.Share, "Share", tint = Color.White.copy(alpha = 0.8f))
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showQueueSheet) {
        ModalBottomSheet(onDismissRequest = { showQueueSheet = false }) {
            Column(modifier = Modifier.padding(18.dp).padding(bottom = 24.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Up Next (${queue.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    TextButton(onClick = {
                        MediaSessionHolder.clearMusicQueue()
                        controller?.stop()
                        showQueueSheet = false
                        onBack()
                    }) {
                        Text("Clear")
                    }
                }
                LazyColumn(modifier = Modifier.height(320.dp)) {
                    itemsIndexed(queue) { idx, item ->
                        val isCur = idx == currentIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { MediaSessionHolder.setCurrentMusicIndex(idx) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AlbumArtBox(item.albumArtUri, 42.dp, cornerRadius = 8.dp)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    item.title,
                                    fontWeight = if (isCur) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isCur) BrandGreen else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(item.artist, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                            if (!isCur) {
                                IconButton(onClick = { MediaSessionHolder.removeMusicQueueItem(idx) }) {
                                    Icon(Icons.Rounded.DeleteOutline, "Remove", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
