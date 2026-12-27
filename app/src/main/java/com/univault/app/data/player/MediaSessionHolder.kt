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
    val height: Int = 0
)

/**
 * Process-scoped queue holder connecting Video Library / Files Explorer / Photo Gallery
 * to the VideoPlayerScreen and PhotoViewerScreen without serializing huge lists through nav routes.
 */
object MediaSessionHolder {
    private val _videoQueue = MutableStateFlow<List<PlayableMedia>>(emptyList())
    val videoQueue: StateFlow<List<PlayableMedia>> = _videoQueue.asStateFlow()

    private val _currentVideoIndex = MutableStateFlow(0)
    val currentVideoIndex: StateFlow<Int> = _currentVideoIndex.asStateFlow()

    private val _photoQueue = MutableStateFlow<List<String>>(emptyList())
    val photoQueue: StateFlow<List<String>> = _photoQueue.asStateFlow()

    private val _currentPhotoIndex = MutableStateFlow(0)
    val currentPhotoIndex: StateFlow<Int> = _currentPhotoIndex.asStateFlow()

    val isInPipMode = MutableStateFlow(false)

    fun setVideoQueue(items: List<PlayableMedia>, startIndex: Int) {
        _videoQueue.value = items
        _currentVideoIndex.value = startIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
    }

    fun setSingleVideo(uri: Uri, title: String, mimeType: String = "video/*") {
        setVideoQueue(listOf(PlayableMedia(uri.toString(), title, mimeType)), 0)
    }

    fun setCurrentVideoIndex(index: Int) {
        val size = _videoQueue.value.size
        if (size > 0) _currentVideoIndex.value = index.coerceIn(0, size - 1)
    }

    fun setPhotoQueue(uriStrings: List<String>, startIndex: Int) {
        _photoQueue.value = uriStrings
        _currentPhotoIndex.value = startIndex.coerceIn(0, (uriStrings.size - 1).coerceAtLeast(0))
    }

    fun setSinglePhoto(uri: Uri) {
        setPhotoQueue(listOf(uri.toString()), 0)
    }
}
