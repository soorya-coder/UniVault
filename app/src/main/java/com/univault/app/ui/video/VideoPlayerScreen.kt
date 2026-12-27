package com.univault.app.ui.video

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Color as AndroidColor
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.util.Rational
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPicture
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.univault.app.data.local.prefs.SettingsRepository
import com.univault.app.data.local.prefs.UserSettings
import com.univault.app.data.media.MediaRepository
import com.univault.app.data.player.MediaPlaybackService
import com.univault.app.data.player.MediaSessionHolder
import com.univault.app.domain.util.FileTypeResolver
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

enum class VideoAspectMode(val label: String, val resizeMode: Int) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    FILL("Fill", AspectRatioFrameLayout.RESIZE_MODE_FILL),
    CROP("Crop", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    FIXED_WIDTH("Width", AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH),
    FIXED_HEIGHT("Height", AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT)
}

private enum class PlayerSheet {
    NONE, SPEED, ASPECT, AUDIO, SUBTITLES, QUEUE, INFO, SETTINGS
}

private data class TrackChoice(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val isSelected: Boolean,
    val group: Tracks.Group
)

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoPlayerScreen(
    mediaRepository: MediaRepository,
    settingsRepository: SettingsRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = UserSettings())
    val queue by MediaSessionHolder.videoQueue.collectAsStateWithLifecycle()
    val currentIndex by MediaSessionHolder.currentVideoIndex.collectAsStateWithLifecycle()
    val isInPip by MediaSessionHolder.isInPipMode.collectAsStateWithLifecycle()

    if (queue.isEmpty()) {
        onBack()
        return
    }

    val currentMedia = queue.getOrNull(currentIndex) ?: queue.first()
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }

    var mediaController by remember { mutableStateOf<MediaController?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(currentMedia.durationMs) }
    var bufferedPosMs by remember { mutableLongStateOf(0L) }
    var videoSize by remember { mutableStateOf(VideoSize.UNKNOWN) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var currentTracks by remember { mutableStateOf(Tracks.EMPTY) }

    var showControls by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var isLandscape by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableFloatStateOf(settings.playerDefaultSpeed) }
    var aspectMode by remember {
        mutableStateOf(VideoAspectMode.entries.firstOrNull { it.name == settings.playerDefaultAspectRatio } ?: VideoAspectMode.FIT)
    }
    var repeatMode by remember { mutableIntStateOf(Player.REPEAT_MODE_OFF) }
    var shuffleEnabled by remember { mutableStateOf(false) }
    var gesturesEnabled by remember { mutableStateOf(settings.playerGesturesEnabled) }
    var backgroundPlay by remember { mutableStateOf(settings.playerBackgroundPlayEnabled) }
    var subtitleSizeSp by remember { mutableFloatStateOf(settings.playerSubtitleSizeSp) }
    var subtitleColorHex by remember { mutableStateOf(settings.playerSubtitleColorHex) }
    var subtitleBgOpacity by remember { mutableFloatStateOf(settings.playerSubtitleBgOpacity) }
    var subtitleDelaySec by remember { mutableFloatStateOf(0f) }

    var activeSheet by remember { mutableStateOf(PlayerSheet.NONE) }
    var lastInteraction by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Gesture feedback HUD state
    var hudText by remember { mutableStateOf<String?>(null) }
    var hudIconType by remember { mutableStateOf("") } // brightness, volume, seek, rewind, forward
    var hudProgress by remember { mutableFloatStateOf(0f) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var brightness by remember {
        val current = activity?.window?.attributes?.screenBrightness ?: -1f
        mutableFloatStateOf(if (current < 0f) 0.5f else current)
    }

    // External subtitle picker
    val subtitlePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { subUri ->
        val controller = mediaController ?: return@rememberLauncherForActivityResult
        if (subUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    subUri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val subMime = when (subUri.toString().substringAfterLast('.').lowercase(Locale.ROOT)) {
                "vtt" -> MimeTypes.TEXT_VTT
                "ass", "ssa" -> MimeTypes.TEXT_SSA
                else -> MimeTypes.APPLICATION_SUBRIP
            }
            val subConfig = MediaItem.SubtitleConfiguration.Builder(subUri)
                .setMimeType(subMime)
                .setLanguage("en")
                .setLabel("External Subtitle")
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
            val pos = controller.currentPosition
            val updated = MediaItem.Builder()
                .setUri(Uri.parse(currentMedia.uriString))
                .setMediaMetadata(MediaMetadata.Builder().setTitle(currentMedia.title).build())
                .setSubtitleConfigurations(listOf(subConfig))
                .build()
            controller.setMediaItem(updated, pos)
            controller.prepare()
            controller.playWhenReady = true
            hudText = "Loaded external subtitle"
            hudIconType = "seek"
        }
    }

    // Keep screen on & hide system bars in immersive mode
    DisposableEffect(Unit) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val insets = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        insets?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets?.hide(WindowInsetsCompat.Type.systemBars())

        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insets?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Bind to MediaPlaybackService via MediaController
    DisposableEffect(context) {
        val token = SessionToken(context, ComponentName(context, MediaPlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) {
                    playbackError = null
                    durationMs = (mediaController?.duration ?: 0L).coerceAtLeast(0L)
                }
                if (state == Player.STATE_ENDED && settings.playerAutoplayNext) {
                    if (currentIndex < queue.lastIndex) {
                        MediaSessionHolder.setCurrentVideoIndex(currentIndex + 1)
                    }
                }
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                videoSize = size
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
            }

            override fun onPlayerError(error: PlaybackException) {
                playbackError = "Playback error (${error.errorCodeName}): ${error.message ?: "Unsupported format or inaccessible file."}"
                isBuffering = false
            }
        }

        future.addListener({
            val controller = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller.addListener(listener)
            mediaController = controller
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            val ctrl = mediaController
            if (ctrl != null) {
                val pos = ctrl.currentPosition
                val dur = ctrl.duration.coerceAtLeast(0L)
                scope.launch {
                    mediaRepository.savePlaybackProgress(
                        currentMedia.uriString,
                        currentMedia.title,
                        currentMedia.mimeType,
                        pos,
                        dur
                    )
                }
                ctrl.removeListener(listener)
                if (!backgroundPlay && !MediaSessionHolder.isPopupVideoVisible.value) {
                    ctrl.pause()
                }
                ctrl.release()
            }
            MediaController.releaseFuture(future)
        }
    }

    // Load current queue item & resume from saved position (skip reload if returning from Popup View!)
    LaunchedEffect(mediaController, currentMedia.uriString) {
        val ctrl = mediaController ?: return@LaunchedEffect
        val alreadyLoaded = ctrl.currentMediaItem?.localConfiguration?.uri?.toString() == currentMedia.uriString
        if (alreadyLoaded) {
            isBuffering = false
            isPlaying = ctrl.isPlaying
            durationMs = ctrl.duration.coerceAtLeast(currentMedia.durationMs)
            currentPosMs = ctrl.currentPosition.coerceAtLeast(0L)
            return@LaunchedEffect
        }
        playbackError = null
        isBuffering = true
        val savedPos = if (settings.autoRememberReadingPosition) {
            mediaRepository.getSavedPosition(currentMedia.uriString)
        } else 0L
        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(currentMedia.uriString))
            .setMediaMetadata(MediaMetadata.Builder().setTitle(currentMedia.title).build())
            .build()
        ctrl.setMediaItem(mediaItem, if (savedPos > 4000L) savedPos else 0L)
        ctrl.setPlaybackSpeed(playbackSpeed)
        ctrl.repeatMode = repeatMode
        ctrl.shuffleModeEnabled = shuffleEnabled
        ctrl.prepare()
        ctrl.playWhenReady = true
        if (savedPos > 4000L) {
            hudText = "Resumed at ${formatDuration(savedPos)}"
            hudIconType = "seek"
        }
    }

    // Periodic progress poll + auto-save to Room
    LaunchedEffect(mediaController) {
        var tick = 0
        while (true) {
            val ctrl = mediaController
            if (ctrl != null) {
                currentPosMs = ctrl.currentPosition.coerceAtLeast(0L)
                durationMs = ctrl.duration.coerceAtLeast(currentMedia.durationMs)
                bufferedPosMs = ctrl.bufferedPosition.coerceAtLeast(0L)
                if (++tick % 10 == 0 && currentPosMs > 3000L) {
                    mediaRepository.savePlaybackProgress(
                        currentMedia.uriString,
                        currentMedia.title,
                        currentMedia.mimeType,
                        currentPosMs,
                        durationMs
                    )
                }
            }
            delay(500L)
        }
    }

    // Auto-hide controls after 3.5s
    LaunchedEffect(showControls, isPlaying, lastInteraction, activeSheet) {
        if (showControls && isPlaying && activeSheet == PlayerSheet.NONE) {
            delay(3500L)
            showControls = false
        }
    }

    // Auto-clear gesture HUD
    LaunchedEffect(hudText) {
        if (hudText != null) {
            delay(1100L)
            hudText = null
        }
    }

    fun enterPip() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null) {
            val ratio = if (videoSize.width > 0 && videoSize.height > 0) {
                Rational(videoSize.width.coerceIn(1, 2000), videoSize.height.coerceIn(1, 2000))
            } else {
                Rational(16, 9)
            }
            runCatching {
                activity.enterPictureInPictureMode(
                    PictureInPictureParams.Builder().setAspectRatio(ratio).build()
                )
            }
        }
    }

    fun seekBy(deltaMs: Long) {
        val ctrl = mediaController ?: return
        val target = (ctrl.currentPosition + deltaMs).coerceIn(0L, durationMs.coerceAtLeast(0L))
        ctrl.seekTo(target)
        currentPosMs = target
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        hudIconType = if (deltaMs < 0) "rewind" else "forward"
        hudText = "${if (deltaMs < 0) "-" else "+"}${abs(deltaMs) / 1000}s"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { boxSize = it }
    ) {
        // Video Surface (Media3 PlayerView with custom Compose controls)
        mediaController?.let { controller ->
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        layoutParams = FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT
                        )
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    }
                },
                update = { pv ->
                    pv.player = controller
                    pv.resizeMode = aspectMode.resizeMode
                    pv.subtitleView?.apply {
                        val fg = runCatching { AndroidColor.parseColor(subtitleColorHex) }.getOrDefault(AndroidColor.WHITE)
                        val bgAlpha = (subtitleBgOpacity * 255).toInt().coerceIn(0, 255)
                        val bg = AndroidColor.argb(bgAlpha, 0, 0, 0)
                        setStyle(CaptionStyleCompat(fg, bg, AndroidColor.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_OUTLINE, AndroidColor.BLACK, null))
                        setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, subtitleSizeSp)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Gesture capture layer (disabled when locked or in PiP)
        if (!isInPip) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(isLocked, gesturesEnabled, boxSize) {
                        detectTapGestures(
                            onTap = {
                                showControls = !showControls
                                lastInteraction = System.currentTimeMillis()
                            },
                            onDoubleTap = { offset ->
                                if (isLocked || !gesturesEnabled) return@detectTapGestures
                                val w = boxSize.width.toFloat().coerceAtLeast(1f)
                                when {
                                    offset.x < w * 0.35f -> seekBy(-10_000L)
                                    offset.x > w * 0.65f -> seekBy(10_000L)
                                    else -> {
                                        mediaController?.let {
                                            if (it.isPlaying) it.pause() else it.play()
                                        }
                                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                                    }
                                }
                            }
                        )
                    }
                    .pointerInput(isLocked, gesturesEnabled, boxSize) {
                        if (isLocked || !gesturesEnabled) return@pointerInput
                        var dragMode = ""
                        var startX = 0f
                        var startY = 0f
                        var startBright = 0.5f
                        var startVol = 0
                        var startPos = 0L
                        detectDragGestures(
                            onDragStart = { offset ->
                                startX = offset.x
                                startY = offset.y
                                dragMode = ""
                                startBright = brightness
                                startVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                startPos = mediaController?.currentPosition ?: 0L
                            },
                            onDrag = { change, _ ->
                                val dx = change.position.x - startX
                                val dy = change.position.y - startY
                                if (dragMode.isEmpty() && (abs(dx) > 18f || abs(dy) > 18f)) {
                                    dragMode = if (abs(dx) > abs(dy)) "seek"
                                    else if (startX < boxSize.width / 2f) "brightness"
                                    else "volume"
                                }
                                when (dragMode) {
                                    "brightness" -> {
                                        val delta = -dy / boxSize.height.toFloat().coerceAtLeast(1f) * 1.4f
                                        val next = (startBright + delta).coerceIn(0.02f, 1f)
                                        brightness = next
                                        activity?.window?.let { win ->
                                            val lp = win.attributes
                                            lp.screenBrightness = next
                                            win.attributes = lp
                                        }
                                        hudIconType = "brightness"
                                        hudProgress = next
                                        hudText = "${(next * 100).toInt()}%"
                                    }
                                    "volume" -> {
                                        val delta = -dy / boxSize.height.toFloat().coerceAtLeast(1f) * 1.4f
                                        val frac = (startVol.toFloat() / maxVolume + delta).coerceIn(0f, 1f)
                                        val targetVol = (frac * maxVolume).toInt()
                                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                                        hudIconType = "volume"
                                        hudProgress = frac
                                        hudText = "${(frac * 100).toInt()}%"
                                    }
                                    "seek" -> {
                                        val deltaMs = ((dx / boxSize.width.toFloat().coerceAtLeast(1f)) * 90_000f).toLong()
                                        val target = (startPos + deltaMs).coerceIn(0L, durationMs.coerceAtLeast(0L))
                                        mediaController?.seekTo(target)
                                        currentPosMs = target
                                        hudIconType = "seek"
                                        hudText = "${formatDuration(target)} (${if (deltaMs >= 0) "+" else "-"}${abs(deltaMs) / 1000}s)"
                                    }
                                }
                            }
                        )
                    }
            )
        }

        // Buffering indicator
        if (isBuffering && playbackError == null && !isInPip) {
            CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
        }

        // Error state
        playbackError?.let { err ->
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(32.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.85f))
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Cannot play video", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))
                Text(err, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium)
                Spacer(modifier = Modifier.height(14.dp))
                Button(onClick = {
                    runCatching {
                        context.startActivity(
                            mediaRepository.buildOpenWithUriIntent(Uri.parse(currentMedia.uriString), currentMedia.mimeType)
                        )
                    }
                }) {
                    Text("Open with External Player")
                }
            }
        }

        // Animated gesture feedback pill
        AnimatedVisibility(
            visible = hudText != null && !isInPip,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color.Black.copy(alpha = 0.72f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val icon = when (hudIconType) {
                        "brightness" -> Icons.Rounded.Brightness6
                        "volume" -> Icons.AutoMirrored.Rounded.VolumeUp
                        "rewind" -> Icons.Rounded.Replay10
                        "forward" -> Icons.Rounded.Forward10
                        else -> Icons.Rounded.PlayArrow
                    }
                    Icon(icon, null, tint = Color.White, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(hudText ?: "", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Lock pill when locked
        if (isLocked && showControls && !isInPip) {
            IconButton(
                onClick = { isLocked = false; showControls = true },
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(20.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.65f))
            ) {
                Icon(Icons.Rounded.Lock, "Unlock controls", tint = Color.White)
            }
        }

        // Full custom Compose overlay controls
        AnimatedVisibility(
            visible = showControls && !isLocked && !isInPip,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // TOP BAR
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.82f), Color.Transparent)))
                        .padding(horizontal = 8.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentMedia.title,
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (queue.size > 1) {
                            Text(
                                text = "Queue ${currentIndex + 1} / ${queue.size}",
                                color = Color.White.copy(alpha = 0.7f),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    IconButton(onClick = { activeSheet = PlayerSheet.INFO }) {
                        Icon(Icons.Rounded.Info, "Video Info", tint = Color.White)
                    }
                    IconButton(onClick = {
                        MediaSessionHolder.showPopupVideo()
                        onBack()
                    }) {
                        Icon(androidx.compose.material.icons.Icons.Rounded.PictureInPicture, "Popup View", tint = Color.White)
                    }
                    IconButton(onClick = { enterPip() }) {
                        Icon(Icons.Rounded.PictureInPictureAlt, "System PiP", tint = Color.White)
                    }
                    IconButton(onClick = {
                        isLandscape = !isLandscape
                        activity?.requestedOrientation = if (isLandscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    }) {
                        Icon(Icons.Rounded.ScreenRotation, "Rotate screen", tint = Color.White)
                    }
                    IconButton(onClick = { activeSheet = PlayerSheet.SETTINGS }) {
                        Icon(Icons.Rounded.Settings, "Player settings", tint = Color.White)
                    }
                }

                // CENTER CONTROLS
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(28.dp)
                ) {
                    IconButton(
                        onClick = { seekBy(-10_000L); lastInteraction = System.currentTimeMillis() },
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.45f))
                    ) {
                        Icon(Icons.Rounded.Replay10, "Rewind 10s", tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                    IconButton(
                        onClick = {
                            mediaController?.let { if (it.isPlaying) it.pause() else it.play() }
                            lastInteraction = System.currentTimeMillis()
                        },
                        modifier = Modifier
                            .size(74.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.9f))
                    ) {
                        Icon(
                            if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                    IconButton(
                        onClick = { seekBy(10_000L); lastInteraction = System.currentTimeMillis() },
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.45f))
                    ) {
                        Icon(Icons.Rounded.Forward10, "Forward 10s", tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                }

                // BOTTOM BAR
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    // Time + Seek bar
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(formatDuration(currentPosMs), color = Color.White, style = MaterialTheme.typography.labelSmall)
                        Slider(
                            value = if (durationMs > 0L) (currentPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
                            onValueChange = { frac ->
                                val target = (frac * durationMs).toLong()
                                currentPosMs = target
                                mediaController?.seekTo(target)
                                lastInteraction = System.currentTimeMillis()
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                            ),
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                        )
                        Text(formatDuration(durationMs), color = Color.White, style = MaterialTheme.typography.labelSmall)
                    }

                    // Bottom Action Strip
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { isLocked = true }) {
                            Icon(Icons.Rounded.LockOpen, "Lock controls", tint = Color.White)
                        }
                        IconButton(
                            onClick = { if (currentIndex > 0) MediaSessionHolder.setCurrentVideoIndex(currentIndex - 1) },
                            enabled = currentIndex > 0
                        ) {
                            Icon(Icons.Rounded.SkipPrevious, "Previous", tint = if (currentIndex > 0) Color.White else Color.Gray)
                        }
                        IconButton(
                            onClick = { if (currentIndex < queue.lastIndex) MediaSessionHolder.setCurrentVideoIndex(currentIndex + 1) },
                            enabled = currentIndex < queue.lastIndex
                        ) {
                            Icon(Icons.Rounded.SkipNext, "Next", tint = if (currentIndex < queue.lastIndex) Color.White else Color.Gray)
                        }
                        FilterChip(
                            selected = false,
                            onClick = { activeSheet = PlayerSheet.SPEED },
                            label = { Text("${playbackSpeed}x", color = Color.White) },
                            leadingIcon = { Icon(Icons.Rounded.Speed, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
                        )
                        FilterChip(
                            selected = false,
                            onClick = { activeSheet = PlayerSheet.ASPECT },
                            label = { Text(aspectMode.label, color = Color.White) },
                            leadingIcon = { Icon(Icons.Rounded.AspectRatio, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
                        )
                        IconButton(onClick = { activeSheet = PlayerSheet.AUDIO }) {
                            Icon(Icons.Rounded.Audiotrack, "Audio tracks", tint = Color.White)
                        }
                        IconButton(onClick = { activeSheet = PlayerSheet.SUBTITLES }) {
                            Icon(Icons.Rounded.Subtitles, "Subtitles", tint = Color.White)
                        }
                        IconButton(onClick = { activeSheet = PlayerSheet.QUEUE }) {
                            Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Queue", tint = Color.White)
                        }
                    }
                }
            }
        }
    }

    // --- Advanced Player Bottom Sheets ---
    val playerSheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    when (activeSheet) {
        PlayerSheet.SPEED -> ModalBottomSheet(
            sheetState = playerSheetState,
            onDismissRequest = { activeSheet = PlayerSheet.NONE }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                Text("Playback Speed", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(10.dp))
                val speeds = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f)
                speeds.forEach { sp ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                playbackSpeed = sp
                                mediaController?.setPlaybackSpeed(sp)
                                scope.launch { settingsRepository.setPlayerDefaultSpeed(sp) }
                                activeSheet = PlayerSheet.NONE
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = playbackSpeed == sp, onClick = {
                            playbackSpeed = sp
                            mediaController?.setPlaybackSpeed(sp)
                            scope.launch { settingsRepository.setPlayerDefaultSpeed(sp) }
                            activeSheet = PlayerSheet.NONE
                        })
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("${sp}x${if (sp == 1.0f) " (Normal)" else ""}", style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }

        PlayerSheet.ASPECT -> ModalBottomSheet(
            sheetState = playerSheetState,
            onDismissRequest = { activeSheet = PlayerSheet.NONE }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                Text("Aspect Ratio / Scaling", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(10.dp))
                VideoAspectMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                aspectMode = mode
                                scope.launch { settingsRepository.setPlayerDefaultAspectRatio(mode.name) }
                                activeSheet = PlayerSheet.NONE
                            }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = aspectMode == mode, onClick = {
                            aspectMode = mode
                            scope.launch { settingsRepository.setPlayerDefaultAspectRatio(mode.name) }
                            activeSheet = PlayerSheet.NONE
                        })
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }

        PlayerSheet.AUDIO -> ModalBottomSheet(
            sheetState = playerSheetState,
            onDismissRequest = { activeSheet = PlayerSheet.NONE }
        ) {
            val audioTracks = remember(currentTracks) { extractTrackChoices(currentTracks, C.TRACK_TYPE_AUDIO) }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                Text("Audio Tracks", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(10.dp))
                if (audioTracks.isEmpty()) {
                    Text("Default audio track active (no alternate tracks embedded).", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    audioTracks.forEach { t ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    mediaController?.let { ctrl ->
                                        ctrl.trackSelectionParameters = ctrl.trackSelectionParameters
                                            .buildUpon()
                                            .setOverrideForType(TrackSelectionOverride(t.group.mediaTrackGroup, listOf(t.trackIndex)))
                                            .build()
                                    }
                                    activeSheet = PlayerSheet.NONE
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = t.isSelected, onClick = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(t.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        }

        PlayerSheet.SUBTITLES -> ModalBottomSheet(
            sheetState = playerSheetState,
            onDismissRequest = { activeSheet = PlayerSheet.NONE }
        ) {
            val subTracks = remember(currentTracks) { extractTrackChoices(currentTracks, C.TRACK_TYPE_TEXT) }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Subtitles", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    TextButton(onClick = {
                        activeSheet = PlayerSheet.NONE
                        subtitlePicker.launch(arrayOf("*/*"))
                    }) {
                        Text("Load .srt/.vtt/.ass")
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            mediaController?.let { ctrl ->
                                ctrl.trackSelectionParameters = ctrl.trackSelectionParameters
                                    .buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                    .build()
                            }
                            activeSheet = PlayerSheet.NONE
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = subTracks.none { it.isSelected }, onClick = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Off", style = MaterialTheme.typography.bodyLarge)
                }
                subTracks.forEach { t ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                mediaController?.let { ctrl ->
                                    ctrl.trackSelectionParameters = ctrl.trackSelectionParameters
                                        .buildUpon()
                                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                        .setOverrideForType(TrackSelectionOverride(t.group.mediaTrackGroup, listOf(t.trackIndex)))
                                        .build()
                                }
                                activeSheet = PlayerSheet.NONE
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = t.isSelected, onClick = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(t.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text("Subtitle Size: ${subtitleSizeSp.toInt()} sp", style = MaterialTheme.typography.labelMedium)
                Slider(value = subtitleSizeSp, onValueChange = { subtitleSizeSp = it }, valueRange = 12f..32f)
                Text("Background Opacity: ${(subtitleBgOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(value = subtitleBgOpacity, onValueChange = { subtitleBgOpacity = it }, valueRange = 0f..1f)
                Text("Subtitle Delay: ${String.format(Locale.US, "%.1fs", subtitleDelaySec)}", style = MaterialTheme.typography.labelMedium)
                Slider(value = subtitleDelaySec, onValueChange = { subtitleDelaySec = it }, valueRange = -5f..5f)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("#FFFFFF" to "White", "#FACC15" to "Yellow", "#67E8F9" to "Cyan").forEach { (hex, name) ->
                        FilterChip(
                            selected = subtitleColorHex == hex,
                            onClick = {
                                subtitleColorHex = hex
                                scope.launch { settingsRepository.setPlayerSubtitleStyle(subtitleSizeSp, hex, subtitleBgOpacity) }
                            },
                            label = { Text(name) }
                        )
                    }
                }
            }
        }

        PlayerSheet.QUEUE -> ModalBottomSheet(
            sheetState = playerSheetState,
            onDismissRequest = { activeSheet = PlayerSheet.NONE }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Playback Queue (${queue.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Row {
                        IconButton(onClick = {
                            shuffleEnabled = !shuffleEnabled
                            mediaController?.shuffleModeEnabled = shuffleEnabled
                        }) {
                            Icon(
                                Icons.Rounded.Shuffle,
                                "Shuffle",
                                tint = if (shuffleEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = {
                            repeatMode = when (repeatMode) {
                                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                                else -> Player.REPEAT_MODE_OFF
                            }
                            mediaController?.repeatMode = repeatMode
                        }) {
                            Icon(
                                if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                "Repeat",
                                tint = if (repeatMode != Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                LazyColumn(modifier = Modifier.height(240.dp)) {
                    itemsIndexed(queue) { idx, item ->
                        val isCur = idx == currentIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    MediaSessionHolder.setCurrentVideoIndex(idx)
                                    activeSheet = PlayerSheet.NONE
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (isCur) Icons.Rounded.PlayArrow else Icons.AutoMirrored.Rounded.QueueMusic,
                                null,
                                tint = if (isCur) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    item.title,
                                    fontWeight = if (isCur) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isCur) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (item.durationMs > 0L) {
                                    Text(formatDuration(item.durationMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }

        PlayerSheet.INFO -> ModalBottomSheet(
            sheetState = playerSheetState,
            onDismissRequest = { activeSheet = PlayerSheet.NONE }
        ) {
            val videoFmt = currentTracks.groups
                .firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }
                ?.getTrackFormat(0)
            val audioFmt = currentTracks.groups
                .firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
                ?.getTrackFormat(0)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                Text("Video Information", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(10.dp))
                PlayerInfoRow("Title", currentMedia.title)
                PlayerInfoRow("Duration", formatDuration(durationMs))
                if (currentMedia.sizeBytes > 0) PlayerInfoRow("Size", FileTypeResolver.formatSize(currentMedia.sizeBytes))
                if (videoSize.width > 0) PlayerInfoRow("Resolution", "${videoSize.width} × ${videoSize.height}")
                videoFmt?.sampleMimeType?.let { PlayerInfoRow("Video Codec", it) }
                if ((videoFmt?.frameRate ?: -1f) > 0f) PlayerInfoRow("Frame Rate", "${videoFmt?.frameRate} fps")
                if ((videoFmt?.bitrate ?: -1) > 0) PlayerInfoRow("Video Bitrate", "${(videoFmt?.bitrate ?: 0) / 1000} kbps")
                audioFmt?.sampleMimeType?.let { PlayerInfoRow("Audio Codec", it) }
                audioFmt?.channelCount?.takeIf { it > 0 }?.let { PlayerInfoRow("Channels", "$it ch") }
                PlayerInfoRow("Source URI", currentMedia.uriString)
            }
        }

        PlayerSheet.SETTINGS -> ModalBottomSheet(
            sheetState = playerSheetState,
            onDismissRequest = { activeSheet = PlayerSheet.NONE }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                Text("Playback Settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.TouchApp, null)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text("Gesture Controls", style = MaterialTheme.typography.bodyLarge)
                            Text("Brightness, volume, seek, double-tap", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Switch(checked = gesturesEnabled, onCheckedChange = {
                        gesturesEnabled = it
                        scope.launch { settingsRepository.setPlayerGesturesEnabled(it) }
                    })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Headphones, null)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text("Background Audio Play", style = MaterialTheme.typography.bodyLarge)
                            Text("Keep playing audio when leaving screen", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Switch(checked = backgroundPlay, onCheckedChange = {
                        backgroundPlay = it
                        scope.launch { settingsRepository.setPlayerBackgroundPlayEnabled(it) }
                    })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Autoplay next video in queue", style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = settings.playerAutoplayNext, onCheckedChange = {
                        scope.launch { settingsRepository.setPlayerAutoplayNext(it) }
                    })
                }
            }
        }

        PlayerSheet.NONE -> Unit
    }
}

private fun extractTrackChoices(tracks: Tracks, trackType: Int): List<TrackChoice> {
    val result = mutableListOf<TrackChoice>()
    tracks.groups.forEachIndexed { gIdx, group ->
        if (group.type == trackType) {
            for (tIdx in 0 until group.length) {
                val fmt = group.getTrackFormat(tIdx)
                val label = listOfNotNull(
                    fmt.label,
                    fmt.language?.uppercase(Locale.ROOT),
                    fmt.sampleMimeType?.substringAfter('/')
                ).distinct().joinToString(" · ").ifBlank { "Track ${result.size + 1}" }
                result.add(TrackChoice(gIdx, tIdx, label, group.isTrackSelected(tIdx), group))
            }
        }
    }
    return result
}

@Composable
private fun PlayerInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.width(12.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

fun formatDuration(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}
