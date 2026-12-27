package com.univault.app.data.media

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.univault.app.data.local.db.MediaItemDao
import com.univault.app.data.local.db.MediaItemEntity
import com.univault.app.data.local.db.PlaybackHistoryDao
import com.univault.app.data.local.db.PlaybackHistoryEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class MediaRepository(
    private val context: Context,
    private val mediaItemDao: MediaItemDao,
    private val playbackHistoryDao: PlaybackHistoryDao
) {
    fun observeImages(): Flow<List<MediaItemEntity>> = mediaItemDao.observeByType("IMAGE")
    fun observeFavoriteImages(): Flow<List<MediaItemEntity>> = mediaItemDao.observeFavoritesByType("IMAGE")
    fun observeImagesByBucket(bucket: String): Flow<List<MediaItemEntity>> = mediaItemDao.observeByBucket("IMAGE", bucket)
    fun observeImageCount(): Flow<Int> = mediaItemDao.observeCountByType("IMAGE")

    fun observeVideos(): Flow<List<MediaItemEntity>> = mediaItemDao.observeByType("VIDEO")
    fun observeFavoriteVideos(): Flow<List<MediaItemEntity>> = mediaItemDao.observeFavoritesByType("VIDEO")
    fun observeRecentlyPlayedVideos(limit: Int = 20): Flow<List<MediaItemEntity>> = mediaItemDao.observeRecentlyPlayedVideos(limit)
    fun observeContinueWatching(limit: Int = 15): Flow<List<MediaItemEntity>> = mediaItemDao.observeContinueWatching(limit)
    fun observeLongestVideos(): Flow<List<MediaItemEntity>> = mediaItemDao.observeLongestVideos()
    fun observeVideoCount(): Flow<Int> = mediaItemDao.observeCountByType("VIDEO")

    fun observeAudio(): Flow<List<MediaItemEntity>> = mediaItemDao.observeByType("AUDIO")
    fun observeDocuments(): Flow<List<MediaItemEntity>> = mediaItemDao.observeByType("DOCUMENT")
    fun observeByPathPrefix(prefix: String): Flow<List<MediaItemEntity>> = mediaItemDao.observeByPathPrefix(prefix)
    fun searchMedia(query: String): Flow<List<MediaItemEntity>> = mediaItemDao.searchMedia(query)
    fun observePlaybackHistory(limit: Int = 20): Flow<List<PlaybackHistoryEntity>> = playbackHistoryDao.observeRecent(limit)

    suspend fun getByUri(uriString: String): MediaItemEntity? = mediaItemDao.getByUri(uriString)

    suspend fun toggleFavorite(uriString: String, currentlyFavorite: Boolean) {
        mediaItemDao.setFavorite(uriString, !currentlyFavorite)
    }

    suspend fun savePlaybackProgress(
        uriString: String,
        title: String,
        mimeType: String,
        positionMs: Long,
        durationMs: Long
    ) {
        val now = System.currentTimeMillis()
        mediaItemDao.updatePlaybackProgress(uriString, positionMs, durationMs, now)
        val existing = playbackHistoryDao.get(uriString)
        playbackHistoryDao.upsert(
            PlaybackHistoryEntity(
                uriString = uriString,
                title = title,
                mimeType = mimeType,
                positionMs = positionMs,
                durationMs = durationMs,
                lastPlayedAt = now,
                playCount = (existing?.playCount ?: 0) + (if (positionMs < 5000L) 1 else 0)
            )
        )
    }

    suspend fun getSavedPosition(uriString: String): Long {
        return playbackHistoryDao.get(uriString)?.positionMs
            ?: mediaItemDao.getByUri(uriString)?.playbackPositionMs
            ?: 0L
    }

    suspend fun markUnavailable(uriString: String) {
        mediaItemDao.markUnavailable(listOf(uriString))
    }

    suspend fun deleteMediaDirectly(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val deleted = context.contentResolver.delete(uri, null, null) > 0
            if (deleted) mediaItemDao.deleteByUri(uri.toString())
            deleted
        }.getOrDefault(false)
    }

    fun buildDeleteRequestIntent(uris: List<Uri>): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                MediaStore.createDeleteRequest(context.contentResolver, uris).intentSender
                null // Handled via ActivityResultContracts.StartIntentSenderForResult helper below
            }.getOrNull()
        } else null
    }

    fun buildSetWallpaperIntent(uri: Uri, mimeType: String): Intent {
        val intent = Intent(Intent.ACTION_ATTACH_DATA).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            setDataAndType(uri, mimeType.ifBlank { "image/*" })
            putExtra("mimeType", mimeType.ifBlank { "image/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(intent, "Set wallpaper")
    }

    fun buildShareUriIntent(uri: Uri, mimeType: String, title: String = "Share"): Intent {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, title)
    }

    fun buildOpenWithUriIntent(uri: Uri, mimeType: String): Intent {
        val view = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(view, "Open with")
    }

    suspend fun stageTempFileFromUri(uri: Uri, fileName: String): java.io.File? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = java.io.File(context.cacheDir, "previews/uri_viewer").apply { mkdirs() }
            val safe = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(120)
            val key = Integer.toHexString(uri.toString().hashCode())
            val out = java.io.File(dir, "${key}_$safe")
            if (!out.exists() || out.length() == 0L) {
                context.contentResolver.openInputStream(uri)?.use { ins ->
                    out.outputStream().use { outs -> ins.copyTo(outs, 64 * 1024) }
                } ?: return@withContext null
            }
            out
        }.getOrNull()
    }
}
