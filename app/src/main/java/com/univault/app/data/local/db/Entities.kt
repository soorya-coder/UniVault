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
