package com.univault.app.data.player

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PlayableMedia(
    val uriString: String,
    val title: String,
    val mimeType: String = "video/*",
    val durationMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val artist: String = "Unknown Artist",
    val album: String = "Unknown Album",
    val albumArtUri: String? = null
)

enum class ActivePlaybackKind {
    NONE, VIDEO, MUSIC
}

/**
 * Process-scoped queue and overlay state connecting Library/Explorer screens
 * to the Video Player, In-App Popup Video Player, Spotify-style Music Player, and Mini-Player.
 */
object MediaSessionHolder {
    private val _activeKind = MutableStateFlow(ActivePlaybackKind.NONE)
    val activeKind: StateFlow<ActivePlaybackKind> = _activeKind.asStateFlow()

    // --- Video queue & Popup state ---
    private val _videoQueue = MutableStateFlow<List<PlayableMedia>>(emptyList())
    val videoQueue: StateFlow<List<PlayableMedia>> = _videoQueue.asStateFlow()

    private val _currentVideoIndex = MutableStateFlow(0)
    val currentVideoIndex: StateFlow<Int> = _currentVideoIndex.asStateFlow()

    val isInPipMode = MutableStateFlow(false)

    private val _isPopupVideoVisible = MutableStateFlow(false)
    val isPopupVideoVisible: StateFlow<Boolean> = _isPopupVideoVisible.asStateFlow()

    // --- Music queue (Spotify-style player & mini-player) ---
    private val _musicQueue = MutableStateFlow<List<PlayableMedia>>(emptyList())
    val musicQueue: StateFlow<List<PlayableMedia>> = _musicQueue.asStateFlow()

    private val _currentMusicIndex = MutableStateFlow(0)
    val currentMusicIndex: StateFlow<Int> = _currentMusicIndex.asStateFlow()

    private val _isMiniPlayerVisible = MutableStateFlow(false)
    val isMiniPlayerVisible: StateFlow<Boolean> = _isMiniPlayerVisible.asStateFlow()

    // --- Photo viewer queue ---
    private val _photoQueue = MutableStateFlow<List<String>>(emptyList())
    val photoQueue: StateFlow<List<String>> = _photoQueue.asStateFlow()

    private val _currentPhotoIndex = MutableStateFlow(0)
    val currentPhotoIndex: StateFlow<Int> = _currentPhotoIndex.asStateFlow()

    // Video helpers
    fun setVideoQueue(items: List<PlayableMedia>, startIndex: Int) {
        _isMiniPlayerVisible.value = false
        _isPopupVideoVisible.value = false
        _videoQueue.value = items
        _currentVideoIndex.value = startIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        _activeKind.value = ActivePlaybackKind.VIDEO
    }

    fun setSingleVideo(uri: Uri, title: String, mimeType: String = "video/*") {
        setVideoQueue(listOf(PlayableMedia(uri.toString(), title, mimeType)), 0)
    }

    fun setCurrentVideoIndex(index: Int) {
        val size = _videoQueue.value.size
        if (size > 0) _currentVideoIndex.value = index.coerceIn(0, size - 1)
    }

    fun showPopupVideo() {
        if (_videoQueue.value.isNotEmpty()) {
            _isPopupVideoVisible.value = true
            _activeKind.value = ActivePlaybackKind.VIDEO
        }
    }

    fun hidePopupVideo() {
        _isPopupVideoVisible.value = false
    }

    fun closePopupVideo() {
        _isPopupVideoVisible.value = false
        if (_activeKind.value == ActivePlaybackKind.VIDEO) {
            _activeKind.value = ActivePlaybackKind.NONE
        }
    }

    // Music helpers
    fun setMusicQueue(items: List<PlayableMedia>, startIndex: Int, showMini: Boolean = true) {
        _isPopupVideoVisible.value = false
        _musicQueue.value = items
        _currentMusicIndex.value = startIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        _isMiniPlayerVisible.value = showMini && items.isNotEmpty()
        _activeKind.value = ActivePlaybackKind.MUSIC
    }

    fun playSingleTrack(track: PlayableMedia) {
        setMusicQueue(listOf(track), 0, showMini = true)
    }

    fun setCurrentMusicIndex(index: Int) {
        val size = _musicQueue.value.size
        if (size > 0) _currentMusicIndex.value = index.coerceIn(0, size - 1)
    }

    fun addTrackToQueue(track: PlayableMedia, playNext: Boolean = false) {
        val list = _musicQueue.value.toMutableList()
        if (list.isEmpty()) {
            setMusicQueue(listOf(track), 0, showMini = true)
            return
        }
        val insertIdx = if (playNext) (_currentMusicIndex.value + 1).coerceAtMost(list.size) else list.size
        list.add(insertIdx, track)
        _musicQueue.value = list
    }

    fun removeMusicQueueItem(index: Int) {
        val list = _musicQueue.value.toMutableList()
        if (index !in list.indices) return
        list.removeAt(index)
        if (list.isEmpty()) {
            closeMiniPlayer()
            return
        }
        val cur = _currentMusicIndex.value
        _musicQueue.value = list
        _currentMusicIndex.value = when {
            index < cur -> (cur - 1).coerceAtLeast(0)
            cur >= list.size -> list.lastIndex
            else -> cur
        }
    }

    fun clearMusicQueue() {
        _musicQueue.value = emptyList()
        _currentMusicIndex.value = 0
        _isMiniPlayerVisible.value = false
        if (_activeKind.value == ActivePlaybackKind.MUSIC) {
            _activeKind.value = ActivePlaybackKind.NONE
        }
    }

    fun closeMiniPlayer() {
        _isMiniPlayerVisible.value = false
        _musicQueue.value = emptyList()
        _currentMusicIndex.value = 0
        if (_activeKind.value == ActivePlaybackKind.MUSIC) {
            _activeKind.value = ActivePlaybackKind.NONE
        }
    }

    // Photo helpers
    fun setPhotoQueue(uriStrings: List<String>, startIndex: Int) {
        _photoQueue.value = uriStrings
        _currentPhotoIndex.value = startIndex.coerceIn(0, (uriStrings.size - 1).coerceAtLeast(0))
    }

    fun setSinglePhoto(uri: Uri) {
        setPhotoQueue(listOf(uri.toString()), 0)
    }
}
