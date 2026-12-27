package com.univault.app.data.media

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.univault.app.data.local.db.MediaItemDao
import com.univault.app.data.local.db.MediaItemEntity
import com.univault.app.domain.util.FileTypeResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DeviceDirectorySummary(
    val key: String,
    val title: String,
    val pathPrefix: String,
    val itemCount: Int
)

class MediaStoreScanner(
    private val context: Context,
    private val mediaItemDao: MediaItemDao
) {
    /**
     * Performs an incremental MediaStore scan storing metadata and content:// URIs in Room.
     * NEVER copies media files into UniVault internal storage.
     */
    suspend fun scanAll(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            var count = 0
            if (MediaPermissionHelper.hasImagesAccess(context)) {
                count += scanCollection(
                    collectionUri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    mediaType = "IMAGE",
                    includeDuration = false,
                    includeDimensions = true
                )
            }
            if (MediaPermissionHelper.hasVideoAccess(context)) {
                count += scanCollection(
                    collectionUri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    mediaType = "VIDEO",
                    includeDuration = true,
                    includeDimensions = true
                )
            }
            if (MediaPermissionHelper.hasAudioAccess(context)) {
                count += scanCollection(
                    collectionUri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    mediaType = "AUDIO",
                    includeDuration = true,
                    includeDimensions = false
                )
            }
            if (MediaPermissionHelper.hasAnyMediaAccess(context)) {
                count += scanDocuments()
            }
            count
        }
    }

    private suspend fun scanCollection(
        collectionUri: Uri,
        mediaType: String,
        includeDuration: Boolean,
        includeDimensions: Boolean
    ): Int {
        val projection = mutableListOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH
        )
        if (includeDimensions) {
            projection.add(MediaStore.MediaColumns.WIDTH)
            projection.add(MediaStore.MediaColumns.HEIGHT)
        }
        if (includeDuration) {
            projection.add(MediaStore.MediaColumns.DURATION)
        }

        val discovered = mutableListOf<MediaItemEntity>()
        val seenUris = mutableSetOf<String>()

        context.contentResolver.query(
            collectionUri,
            projection.toTypedArray(),
            "${MediaStore.MediaColumns.SIZE} > 0",
            null,
            "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
            val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
            val addedIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
            val modIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
            val bucketIdx = cursor.getColumnIndex(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            val relIdx = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
            val wIdx = if (includeDimensions) cursor.getColumnIndex(MediaStore.MediaColumns.WIDTH) else -1
            val hIdx = if (includeDimensions) cursor.getColumnIndex(MediaStore.MediaColumns.HEIGHT) else -1
            val dIdx = if (includeDuration) cursor.getColumnIndex(MediaStore.MediaColumns.DURATION) else -1

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idIdx)
                val uri = ContentUris.withAppendedId(collectionUri, id).toString()
                val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null) ?: "media_$id"
                val mime = (if (mimeIdx >= 0) cursor.getString(mimeIdx) else null) ?: FileTypeResolver.resolveMimeType(name)
                val ext = FileTypeResolver.extractExtension(name)
                val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx).coerceAtLeast(0L) else 0L
                val dateAdded = if (addedIdx >= 0) cursor.getLong(addedIdx) * 1000L else 0L
                val dateMod = if (modIdx >= 0) cursor.getLong(modIdx) * 1000L else 0L
                val relPath = (if (relIdx >= 0) cursor.getString(relIdx) else null) ?: ""
                val bucket = (if (bucketIdx >= 0) cursor.getString(bucketIdx) else null)
                    ?.takeIf { it.isNotBlank() }
                    ?: relPath.trimEnd('/').substringAfterLast('/').ifBlank { "Device" }
                val width = if (wIdx >= 0) cursor.getInt(wIdx).coerceAtLeast(0) else 0
                val height = if (hIdx >= 0) cursor.getInt(hIdx).coerceAtLeast(0) else 0
                val duration = if (dIdx >= 0) cursor.getLong(dIdx).coerceAtLeast(0L) else 0L

                seenUris.add(uri)
                discovered.add(
                    MediaItemEntity(
                        uriString = uri,
                        mediaStoreId = id,
                        displayName = name,
                        bucketName = bucket,
                        relativePath = relPath,
                        mimeType = mime,
                        extension = ext,
                        mediaType = mediaType,
                        sourceType = "DEVICE",
                        sizeBytes = size,
                        width = width,
                        height = height,
                        durationMs = duration,
                        dateAdded = dateAdded,
                        dateModified = dateMod,
                        isAvailable = true
                    )
                )
            }
        }

        // Batch insert new entries (preserving user favorites / playback position on existing rows)
        val existingUris = mediaItemDao.getUrisForSourceAndType("DEVICE", mediaType).toSet()
        val newItems = discovered.filter { it.uriString !in existingUris }
        val updatedItems = discovered.filter { it.uriString in existingUris }

        if (newItems.isNotEmpty()) {
            newItems.chunked(250).forEach { chunk -> mediaItemDao.insertAllIgnore(chunk) }
        }
        updatedItems.forEach { item ->
            mediaItemDao.updateMetadataPreservingUserState(
                uriString = item.uriString,
                displayName = item.displayName,
                bucketName = item.bucketName,
                relativePath = item.relativePath,
                mimeType = item.mimeType,
                extension = item.extension,
                sizeBytes = item.sizeBytes,
                width = item.width,
                height = item.height,
                durationMs = item.durationMs,
                dateModified = item.dateModified
            )
        }

        // Mark missing files unavailable instead of deleting (preserves user state)
        val missing = existingUris - seenUris
        if (missing.isNotEmpty()) {
            missing.chunked(250).forEach { chunk -> mediaItemDao.markUnavailable(chunk) }
        }
        return discovered.size
    }

    private suspend fun scanDocuments(): Int {
        val collectionUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Files.getContentUri("external")
        }
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_ADDED,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.RELATIVE_PATH,
            MediaStore.Files.FileColumns.MEDIA_TYPE
        )
        val selection = "${MediaStore.Files.FileColumns.SIZE} > 0 AND " +
            "${MediaStore.Files.FileColumns.MEDIA_TYPE} NOT IN (${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE}, " +
            "${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO}, ${MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO})"

        val discovered = mutableListOf<MediaItemEntity>()
        val seenUris = mutableSetOf<String>()

        runCatching {
            context.contentResolver.query(
                collectionUri,
                projection,
                selection,
                null,
                "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                val addedIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_ADDED)
                val modIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
                val relIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.RELATIVE_PATH)

                var guard = 0
                while (cursor.moveToNext() && guard < 2000) {
                    val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null) ?: continue
                    val ext = FileTypeResolver.extractExtension(name)
                    if (ext.isEmpty()) continue
                    val id = cursor.getLong(idIdx)
                    val uri = ContentUris.withAppendedId(collectionUri, id).toString()
                    val mime = (if (mimeIdx >= 0) cursor.getString(mimeIdx) else null)
                        ?: FileTypeResolver.resolveMimeType(name)
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx).coerceAtLeast(0L) else 0L
                    val relPath = (if (relIdx >= 0) cursor.getString(relIdx) else null) ?: ""
                    val bucket = relPath.trimEnd('/').substringAfterLast('/').ifBlank { "Files" }
                    val added = if (addedIdx >= 0) cursor.getLong(addedIdx) * 1000L else 0L
                    val mod = if (modIdx >= 0) cursor.getLong(modIdx) * 1000L else 0L

                    seenUris.add(uri)
                    discovered.add(
                        MediaItemEntity(
                            uriString = uri,
                            mediaStoreId = id,
                            displayName = name,
                            bucketName = bucket,
                            relativePath = relPath,
                            mimeType = mime,
                            extension = ext,
                            mediaType = "DOCUMENT",
                            sourceType = "DEVICE",
                            sizeBytes = size,
                            dateAdded = added,
                            dateModified = mod,
                            isAvailable = true
                        )
                    )
                    guard++
                }
            }
        }

        val existingUris = mediaItemDao.getUrisForSourceAndType("DEVICE", "DOCUMENT").toSet()
        val newItems = discovered.filter { it.uriString !in existingUris }
        if (newItems.isNotEmpty()) {
            newItems.chunked(250).forEach { chunk -> mediaItemDao.insertAllIgnore(chunk) }
        }
        val missing = existingUris - seenUris
        if (missing.isNotEmpty()) {
            missing.chunked(250).forEach { chunk -> mediaItemDao.markUnavailable(chunk) }
        }
        return discovered.size
    }
}
