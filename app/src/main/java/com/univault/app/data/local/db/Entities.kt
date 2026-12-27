package com.univault.app.data.local.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "folders",
    indices = [
        Index(value = ["parentId"]),
        Index(value = ["isTrashed"])
    ]
)
data class VaultFolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val parentId: Long? = null,
    val colorHex: String = "#3B82F6",
    val iconKey: String = "folder",
    val isHidden: Boolean = false,
    val isTrashed: Boolean = false,
    val trashedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val lastAccessedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "files",
    indices = [
        Index(value = ["folderId"]),
        Index(value = ["category"]),
        Index(value = ["isFavorite"]),
        Index(value = ["isTrashed"]),
        Index(value = ["lastOpenedAt"])
    ]
)
data class VaultFileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val folderId: Long? = null,
    val storagePath: String,
    val mimeType: String,
    val extension: String,
    val category: String,
    val sizeBytes: Long,
    val isFavorite: Boolean = false,
    val isHidden: Boolean = false,
    val isTrashed: Boolean = false,
    val trashedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val modifiedAt: Long = System.currentTimeMillis(),
    val lastOpenedAt: Long? = null,
    val importedAt: Long? = null,
    val sourceApp: String? = null
)

@Entity(
    tableName = "viewer_state",
    foreignKeys = [
        ForeignKey(
            entity = VaultFileEntity::class,
            parentColumns = ["id"],
            childColumns = ["fileId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class ViewerStateEntity(
    @PrimaryKey val fileId: Long,
    val scrollOffset: Int = 0,
    val pageIndex: Int = 0,
    val sheetIndex: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
)

// --- Room v2 entities: Device-wide MediaStore & SAF indexing (NO file copying!) ---

@Entity(
    tableName = "media_items",
    indices = [
        Index(value = ["mediaType"]),
        Index(value = ["bucketName"]),
        Index(value = ["sourceType"]),
        Index(value = ["isFavorite"]),
        Index(value = ["dateModified"]),
        Index(value = ["lastPlayedAt"]),
        Index(value = ["isAvailable"])
    ]
)
data class MediaItemEntity(
    @PrimaryKey val uriString: String,
    val mediaStoreId: Long? = null,
    val displayName: String,
    val bucketName: String,
    val relativePath: String,
    val mimeType: String,
    val extension: String,
    val mediaType: String, // IMAGE, VIDEO, AUDIO, DOCUMENT
    val sourceType: String, // DEVICE, SAF, VAULT
    val sizeBytes: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    val dateAdded: Long = 0L,
    val dateModified: Long = 0L,
    val isFavorite: Boolean = false,
    val lastPlayedAt: Long? = null,
    val playbackPositionMs: Long = 0L,
    val isAvailable: Boolean = true
)

@Entity(tableName = "saf_roots")
data class SafRootEntity(
    @PrimaryKey val treeUri: String,
    val displayName: String,
    val grantedAt: Long = System.currentTimeMillis(),
    val lastScannedAt: Long = 0L,
    val isAccessible: Boolean = true
)

@Entity(
    tableName = "playback_history",
    indices = [Index(value = ["lastPlayedAt"])]
)
data class PlaybackHistoryEntity(
    @PrimaryKey val uriString: String,
    val title: String,
    val mimeType: String,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val lastPlayedAt: Long = System.currentTimeMillis(),
    val playCount: Int = 1
)
