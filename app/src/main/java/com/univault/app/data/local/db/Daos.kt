package com.univault.app.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface FolderDao {
    @Query("SELECT * FROM folders WHERE isTrashed = 0 AND (:parentId IS NULL AND parentId IS NULL OR parentId = :parentId) ORDER BY name COLLATE NOCASE ASC")
    fun observeFoldersInParent(parentId: Long?): Flow<List<VaultFolderEntity>>

    @Query("SELECT * FROM folders WHERE isTrashed = 0 ORDER BY name COLLATE NOCASE ASC")
    fun observeAllFolders(): Flow<List<VaultFolderEntity>>

    @Query("SELECT * FROM folders WHERE isTrashed = 0 ORDER BY lastAccessedAt DESC LIMIT :limit")
    fun observeRecentFolders(limit: Int = 6): Flow<List<VaultFolderEntity>>

    @Query("SELECT * FROM folders WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): VaultFolderEntity?

    @Query("SELECT * FROM folders WHERE isTrashed = 0 AND name = :name AND (:parentId IS NULL AND parentId IS NULL OR parentId = :parentId) LIMIT 1")
    suspend fun findByNameInParent(name: String, parentId: Long?): VaultFolderEntity?

    @Query("SELECT * FROM folders WHERE isTrashed = 0 AND parentId = :parentId")
    suspend fun getChildren(parentId: Long): List<VaultFolderEntity>

    @Query("SELECT * FROM folders WHERE isTrashed = 0 AND name LIKE '%' || :query || '%' ORDER BY name COLLATE NOCASE ASC")
    fun searchFolders(query: String): Flow<List<VaultFolderEntity>>

    @Query("SELECT COUNT(*) FROM folders WHERE isTrashed = 0")
    fun observeTotalFolderCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(folder: VaultFolderEntity): Long

    @Update
    suspend fun update(folder: VaultFolderEntity)

    @Query("UPDATE folders SET lastAccessedAt = :timestamp WHERE id = :id")
    suspend fun updateLastAccessed(id: Long, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE folders SET name = :newName, isHidden = :isHidden WHERE id = :id")
    suspend fun rename(id: Long, newName: String, isHidden: Boolean)

    @Query("UPDATE folders SET parentId = :newParentId WHERE id = :id")
    suspend fun move(id: Long, newParentId: Long?)

    @Query("UPDATE folders SET isTrashed = :trashed WHERE id IN (:ids)")
    suspend fun setTrashed(ids: List<Long>, trashed: Boolean)

    @Query("DELETE FROM folders WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)
}

@Dao
interface FileDao {
    @Query("SELECT * FROM files WHERE isTrashed = 0 AND (:folderId IS NULL AND folderId IS NULL OR folderId = :folderId) ORDER BY modifiedAt DESC")
    fun observeFilesInFolder(folderId: Long?): Flow<List<VaultFileEntity>>

    @Query("SELECT * FROM files WHERE isTrashed = 0 ORDER BY modifiedAt DESC")
    fun observeAllFiles(): Flow<List<VaultFileEntity>>

    @Query("SELECT * FROM files WHERE isTrashed = 0 AND isFavorite = 1 ORDER BY modifiedAt DESC")
    fun observeFavorites(): Flow<List<VaultFileEntity>>

    @Query("SELECT * FROM files WHERE isTrashed = 0 AND lastOpenedAt IS NOT NULL ORDER BY lastOpenedAt DESC LIMIT :limit")
    fun observeRecentFiles(limit: Int = 12): Flow<List<VaultFileEntity>>

    @Query("SELECT * FROM files WHERE isTrashed = 0 AND importedAt IS NOT NULL ORDER BY importedAt DESC LIMIT :limit")
    fun observeRecentlyImported(limit: Int = 10): Flow<List<VaultFileEntity>>

    @Query("SELECT * FROM files WHERE isTrashed = 0 AND category = :category ORDER BY modifiedAt DESC")
    fun observeByCategory(category: String): Flow<List<VaultFileEntity>>

    @Query("SELECT * FROM files WHERE isTrashed = 0 AND (name LIKE '%' || :query || '%' OR extension LIKE '%' || :query || '%') ORDER BY modifiedAt DESC")
    fun searchFiles(query: String): Flow<List<VaultFileEntity>>

    @Query("SELECT * FROM files WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): VaultFileEntity?

    @Query("SELECT * FROM files WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<VaultFileEntity>

    @Query("SELECT * FROM files WHERE isTrashed = 0 AND name = :name AND (:folderId IS NULL AND folderId IS NULL OR folderId = :folderId) LIMIT 1")
    suspend fun findByNameInFolder(name: String, folderId: Long?): VaultFileEntity?

    @Query("SELECT * FROM files WHERE isTrashed = 0 AND folderId = :folderId")
    suspend fun getFilesInFolder(folderId: Long): List<VaultFileEntity>

    @Query("SELECT COUNT(*) FROM files WHERE isTrashed = 0 AND folderId = :folderId")
    suspend fun countFilesInFolder(folderId: Long): Int

    @Query("SELECT COALESCE(SUM(sizeBytes), 0) FROM files WHERE isTrashed = 0")
    fun observeTotalUsedBytes(): Flow<Long>

    @Query("SELECT COUNT(*) FROM files WHERE isTrashed = 0")
    fun observeTotalFileCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(file: VaultFileEntity): Long

    @Update
    suspend fun update(file: VaultFileEntity)

    @Query("UPDATE files SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("UPDATE files SET isFavorite = :favorite WHERE id IN (:ids)")
    suspend fun setFavorites(ids: List<Long>, favorite: Boolean)

    @Query("UPDATE files SET lastOpenedAt = :timestamp WHERE id = :id")
    suspend fun updateLastOpened(id: Long, timestamp: Long = System.currentTimeMillis())

    @Query("UPDATE files SET name = :newName, extension = :newExt, mimeType = :newMime, category = :newCategory, isHidden = :isHidden, modifiedAt = :modifiedAt WHERE id = :id")
    suspend fun rename(
        id: Long,
        newName: String,
        newExt: String,
        newMime: String,
        newCategory: String,
        isHidden: Boolean,
        modifiedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE files SET folderId = :folderId, modifiedAt = :modifiedAt WHERE id = :id")
    suspend fun move(id: Long, folderId: Long?, modifiedAt: Long = System.currentTimeMillis())

    @Query("UPDATE files SET folderId = :folderId, modifiedAt = :modifiedAt WHERE id IN (:ids)")
    suspend fun moveMany(ids: List<Long>, folderId: Long?, modifiedAt: Long = System.currentTimeMillis())

    @Query("UPDATE files SET sizeBytes = :sizeBytes, modifiedAt = :modifiedAt WHERE id = :id")
    suspend fun updateFileStats(id: Long, sizeBytes: Long, modifiedAt: Long = System.currentTimeMillis())

    @Query("UPDATE files SET isTrashed = :trashed WHERE id IN (:ids)")
    suspend fun setTrashed(ids: List<Long>, trashed: Boolean)

    @Query("DELETE FROM files WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)
}

@Dao
interface ViewerStateDao {
    @Query("SELECT * FROM viewer_state WHERE fileId = :fileId LIMIT 1")
    suspend fun get(fileId: Long): ViewerStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(state: ViewerStateEntity)
}
