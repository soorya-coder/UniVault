package com.univault.app.ui.music

import android.content.ComponentName
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.univault.app.data.player.MediaPlaybackService
import com.univault.app.data.player.MediaSessionHolder
import kotlinx.coroutines.delay

/**
 * Persistent Spotify-style mini-player bar shown above bottom navigation
 * whenever music is active in the background queue.
 */
@Composable
fun MiniMusicPlayerBar(
    onExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val queue by MediaSessionHolder.musicQueue.collectAsStateWithLifecycle()
    val index by MediaSessionHolder.currentMusicIndex.collectAsStateWithLifecycle()
    val isVisible by MediaSessionHolder.isMiniPlayerVisible.collectAsStateWithLifecycle()

    val track = queue.getOrNull(index)
    if (!isVisible || track == null) return

    var controller by remember { mutableStateOf<MediaController?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(track.durationMs) }

    DisposableEffect(context) {
        val token = SessionToken(context, ComponentName(context, MediaPlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            controller = runCatching { future.get() }.getOrNull()
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            controller?.release()
            MediaController.releaseFuture(future)
        }
    }

    LaunchedEffect(controller, track.uriString) {
        while (true) {
            controller?.let { c ->
                isPlaying = c.isPlaying
                pos = c.currentPosition.coerceAtLeast(0L)
                dur = c.duration.coerceAtLeast(track.durationMs)
            }
            delay(500L)
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .clickable { onExpand() },
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF16241D),
        tonalElevation = 8.dp,
        shadowElevation = 6.dp
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AlbumArtBox(track.albumArtUri, 42.dp, cornerRadius = 8.dp)
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        track.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        track.artist,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { controller?.let { if (it.isPlaying) it.pause() else it.play() } }) {
                    Icon(
                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        "Play/Pause",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
                IconButton(onClick = {
                    if (index < queue.lastIndex) MediaSessionHolder.setCurrentMusicIndex(index + 1)
                    else if (queue.isNotEmpty()) MediaSessionHolder.setCurrentMusicIndex(0)
                }) {
                    Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White)
                }
                IconButton(onClick = {
                    controller?.pause()
                    MediaSessionHolder.closeMiniPlayer()
                }) {
                    Icon(Icons.Rounded.Close, "Close", tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(18.dp))
                }
            }
            LinearProgressIndicator(
                progress = { if (dur > 0L) (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f) else 0f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = Color(0xFF1DB954),
                trackColor = Color.White.copy(alpha = 0.15f)
            )
        }
    }
}
