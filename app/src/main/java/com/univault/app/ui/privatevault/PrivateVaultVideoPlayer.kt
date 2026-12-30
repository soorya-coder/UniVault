package com.univault.app.ui.privatevault

import android.app.Activity
import android.net.Uri
import android.view.WindowManager
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import com.univault.app.data.privatevault.PrivateVaultDataSource
import com.univault.app.data.privatevault.PrivateVaultRepository

/**
 * Isolated encrypted video player for Private Vault.
 * Uses its own ExoPlayer + custom seekable PrivateVaultDataSource (no PiP, MediaSession,
 * background playback, floating popup player, or plaintext caching).
 */
@OptIn(UnstableApi::class)
@Composable
fun PrivateVaultVideoPlayerScreen(
    repository: PrivateVaultRepository,
    itemId: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    val isUnlocked by repository.isUnlocked.collectAsStateWithLifecycle()
    val item = remember(itemId, isUnlocked) { repository.getItem(itemId) }

    LaunchedEffect(isUnlocked, item) {
        if (!isUnlocked || item == null) onBack()
    }
    if (!isUnlocked || item == null) return

    val exoPlayer = remember(item.id) {
        val factory = DataSource.Factory {
            PrivateVaultDataSource(
                openChannel = { repository.openSeekableMediaChannel(item) },
                plaintextSizeBytes = item.sizeBytes
            )
        }
        val mediaSource = ProgressiveMediaSource.Factory(factory)
            .createMediaSource(MediaItem.fromUri(Uri.parse("privatevault://media/${item.id}")))
        ExoPlayer.Builder(context).build().apply {
            setMediaSource(mediaSource)
            playWhenReady = true
            prepare()
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer.stop()
            exoPlayer.release()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = true
                    keepScreenOn = true
                }
            },
            onRelease = { view ->
                view.player = null
            }
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White)
            }
            Text(
                text = item.originalName,
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = {
                repository.lockVault()
                onBack()
            }) {
                Icon(Icons.Rounded.Lock, "Lock", tint = Color.White)
            }
        }
    }
}
