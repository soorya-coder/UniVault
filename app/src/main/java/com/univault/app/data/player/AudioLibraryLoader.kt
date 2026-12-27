package com.univault.app.data.player

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.univault.app.data.local.db.MediaItemEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Loads rich audio track metadata (artist, album, album art URI, duration)
 * directly from MediaStore without requiring extra Room migrations.
 */
object AudioLibraryLoader {

    private val ALBUM_ART_BASE: Uri = Uri.parse("content://media/external/audio/albumart")

    suspend fun loadAudioTracks(context: Context): List<PlayableMedia> = withContext(Dispatchers.IO) {
        val result = mutableListOf<PlayableMedia>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DURATION} > 5000"

        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                "${MediaStore.Audio.Media.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleIdx = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val nameIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val artistIdx = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val albumIdx = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                val albumIdIdx = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
                val durIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val sizeIdx = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                val mimeIdx = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIdx)
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    val title = (if (titleIdx >= 0) cursor.getString(titleIdx) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: (if (nameIdx >= 0) cursor.getString(nameIdx) else null)?.substringBeforeLast('.')
                        ?: "Track $id"
                    val rawArtist = if (artistIdx >= 0) cursor.getString(artistIdx) else null
                    val artist = if (rawArtist.isNullOrBlank() || rawArtist == "<unknown>") "Unknown Artist" else rawArtist
                    val rawAlbum = if (albumIdx >= 0) cursor.getString(albumIdx) else null
                    val album = if (rawAlbum.isNullOrBlank() || rawAlbum == "<unknown>") "Unknown Album" else rawAlbum
                    val albumId = if (albumIdIdx >= 0) cursor.getLong(albumIdIdx) else -1L
                    val artUri = if (albumId > 0L) ContentUris.withAppendedId(ALBUM_ART_BASE, albumId).toString() else null
                    val duration = if (durIdx >= 0) cursor.getLong(durIdx).coerceAtLeast(0L) else 0L
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx).coerceAtLeast(0L) else 0L
                    val mime = (if (mimeIdx >= 0) cursor.getString(mimeIdx) else null) ?: "audio/*"

                    result.add(
                        PlayableMedia(
                            uriString = uri.toString(),
                            title = title,
                            mimeType = mime,
                            durationMs = duration,
                            sizeBytes = size,
                            artist = artist,
                            album = album,
                            albumArtUri = artUri
                        )
                    )
                }
            }
        }
        result
    }

    fun fromMediaItemEntity(entity: MediaItemEntity): PlayableMedia = PlayableMedia(
        uriString = entity.uriString,
        title = entity.displayName.substringBeforeLast('.'),
        mimeType = entity.mimeType.ifBlank { "audio/*" },
        durationMs = entity.durationMs,
        sizeBytes = entity.sizeBytes,
        artist = entity.bucketName.ifBlank { "Unknown Artist" },
        album = entity.relativePath.trimEnd('/').substringAfterLast('/').ifBlank { "Device Audio" }
    )
}
