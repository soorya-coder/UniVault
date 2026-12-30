package com.univault.app.data.repository

import android.net.Uri
import com.univault.app.data.local.db.FileDao
import com.univault.app.data.local.db.FolderDao
import com.univault.app.data.local.db.VaultFileEntity
import com.univault.app.data.local.db.VaultFolderEntity
import com.univault.app.data.local.db.ViewerStateDao
import com.univault.app.data.local.db.ViewerStateEntity
import com.univault.app.data.storage.LocalFileStorage
import com.univault.app.domain.model.FileCategory
import com.univault.app.domain.model.FileItem
import com.univault.app.domain.model.FolderItem
import com.univault.app.domain.model.StorageStats
import com.univault.app.domain.model.UndoAction
import com.univault.app.domain.model.ViewerState
import com.univault.app.domain.util.FileTypeResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File

class VaultRepository(
    private val folderDao: FolderDao,
    private val fileDao: FileDao,
    private val viewerStateDao: ViewerStateDao,
    val storage: LocalFileStorage,
    private val onVaultChanged: (() -> Unit)? = null
) {

    fun observeFoldersInParent(parentId: Long?): Flow<List<FolderItem>> =
        combine(
            folderDao.observeFoldersInParent(parentId),
            fileDao.observeAllFiles(),
            folderDao.observeAllFolders()
        ) { folders, allFiles, allFolders ->
            val fileCountMap = allFiles.groupingBy { it.folderId }.eachCount()
            val subFolderCountMap = allFolders.groupingBy { it.parentId }.eachCount()
            folders.map { it.toDomain((fileCountMap[it.id] ?: 0) + (subFolderCountMap[it.id] ?: 0)) }
        }

    fun observeAllFolders(): Flow<List<FolderItem>> =
        combine(
            folderDao.observeAllFolders(),
            fileDao.observeAllFiles()
        ) { folders, files ->
            val fileCounts = files.groupingBy { it.folderId }.eachCount()
            val subCounts = folders.groupingBy { it.parentId }.eachCount()
            folders.map { it.toDomain((fileCounts[it.id] ?: 0) + (subCounts[it.id] ?: 0)) }
        }

    fun observeRecentFolders(limit: Int = 6): Flow<List<FolderItem>> =
        folderDao.observeRecentFolders(limit).map { list -> list.map { it.toDomain() } }

    fun observeFilesInFolder(folderId: Long?): Flow<List<FileItem>> =
        fileDao.observeFilesInFolder(folderId).map { list -> list.map { it.toDomain() } }

    fun observeAllFiles(): Flow<List<FileItem>> =
        fileDao.observeAllFiles().map { list -> list.map { it.toDomain() } }

    fun observeFavorites(): Flow<List<FileItem>> =
        fileDao.observeFavorites().map { list -> list.map { it.toDomain() } }

    fun observeRecentFiles(limit: Int = 12): Flow<List<FileItem>> =
        fileDao.observeRecentFiles(limit).map { list -> list.map { it.toDomain() } }

    fun observeRecentlyImported(limit: Int = 10): Flow<List<FileItem>> =
        fileDao.observeRecentlyImported(limit).map { list -> list.map { it.toDomain() } }

    fun observeByCategory(category: FileCategory): Flow<List<FileItem>> =
        fileDao.observeByCategory(category.name).map { list -> list.map { it.toDomain() } }

    fun searchFiles(query: String): Flow<List<FileItem>> =
        fileDao.searchFiles(query).map { list -> list.map { it.toDomain() } }

    fun searchFolders(query: String): Flow<List<FolderItem>> =
        folderDao.searchFolders(query).map { list -> list.map { it.toDomain() } }

    fun observeStorageStats(): Flow<StorageStats> =
        combine(
            fileDao.observeAllFiles(),
            folderDao.observeTotalFolderCount()
        ) { files, folderCount ->
            val used = files.sumOf { it.sizeBytes }
            val breakdown = mutableMapOf<FileCategory, Long>()
            for (cat in FileCategory.entries) breakdown[cat] = 0L
            for (f in files) {
                val cat = runCatching { FileCategory.valueOf(f.category) }.getOrDefault(FileCategory.OTHER)
                breakdown[cat] = (breakdown[cat] ?: 0L) + f.sizeBytes
            }
            StorageStats(
                totalUsedBytes = used,
                totalAvailableBytes = storage.getAvailableBytes(),
                deviceTotalBytes = storage.getTotalDeviceBytes(),
                totalFiles = files.size,
                totalFolders = folderCount,
                categoryBreakdown = breakdown,
                cacheBytes = storage.getCacheSizeBytes()
            )
        }

    suspend fun getFolderById(id: Long): FolderItem? = folderDao.getById(id)?.toDomain()

    suspend fun getFileById(id: Long): FileItem? = fileDao.getById(id)?.toDomain()

    suspend fun getBreadcrumbs(folderId: Long?): List<FolderItem> {
        val result = mutableListOf<FolderItem>()
        var current = folderId
        var guard = 0
        while (current != null && guard++ < 50) {
            val f = folderDao.getById(current) ?: break
            result.add(0, f.toDomain())
            current = f.parentId
        }
        return result
    }

    suspend fun createFolder(
        name: String,
        parentId: Long?,
        colorHex: String = "#3B82F6",
        iconKey: String = "folder"
    ): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val sanitized = FileTypeResolver.sanitizeFileName(name)
            val existing = folderDao.findByNameInParent(sanitized, parentId)
            if (existing != null) {
                throw IllegalArgumentException("Folder '$sanitized' already exists here")
            }
            val now = System.currentTimeMillis()
            val newId = folderDao.insert(
                VaultFolderEntity(
                    name = sanitized,
                    parentId = parentId,
                    colorHex = colorHex,
                    iconKey = iconKey,
                    isHidden = name.trim().startsWith("."),
                    createdAt = now,
                    lastAccessedAt = now
                )
            )
            onVaultChanged?.invoke()
            newId
        }
    }

    suspend fun touchFolder(folderId: Long) {
        folderDao.updateLastAccessed(folderId)
    }

    suspend fun touchFileOpened(fileId: Long) {
        fileDao.updateLastOpened(fileId)
    }

    suspend fun hasDuplicateFileName(name: String, folderId: Long?): Boolean {
        return fileDao.findByNameInFolder(name, folderId) != null
    }

    suspend fun importUriToFolder(
        uri: Uri,
        desiredName: String,
        folderId: Long?,
        sourceApp: String? = null,
        overwriteExisting: Boolean = false,
        onProgress: ((Long, Long) -> Unit)? = null
    ): Result<FileItem> = withContext(Dispatchers.IO) {
        runCatching {
            val sanitized = FileTypeResolver.sanitizeFileName(desiredName)
            val existing = fileDao.findByNameInFolder(sanitized, folderId)
            val finalName = if (existing != null && !overwriteExisting) {
                val allInFolder = if (folderId == null) emptyList() else fileDao.getFilesInFolder(folderId)
                storage.makeUniqueName(sanitized, allInFolder.map { it.name }.toSet())
            } else {
                sanitized
            }

            val meta = storage.queryUriMetadata(uri)
            val (destFile, size) = storage.copyUriToVault(uri, finalName, onProgress)
            val ext = FileTypeResolver.extractExtension(finalName)
            val mime = FileTypeResolver.resolveMimeType(finalName, meta.mimeType)
            val category = FileTypeResolver.resolveCategory(ext, mime)
            val now = System.currentTimeMillis()

            val domain = if (existing != null && overwriteExisting) {
                storage.deleteFile(existing.storagePath)
                val updated = existing.copy(
                    storagePath = destFile.absolutePath,
                    mimeType = mime,
                    extension = ext,
                    category = category.name,
                    sizeBytes = size,
                    modifiedAt = now,
                    importedAt = now,
                    sourceApp = sourceApp
                )
                fileDao.update(updated)
                updated.toDomain()
            } else {
                val entity = VaultFileEntity(
                    name = finalName,
                    folderId = folderId,
                    storagePath = destFile.absolutePath,
                    mimeType = mime,
                    extension = ext,
                    category = category.name,
                    sizeBytes = size,
                    isHidden = finalName.startsWith("."),
                    createdAt = now,
                    modifiedAt = now,
                    importedAt = now,
                    sourceApp = sourceApp
                )
                val id = fileDao.insert(entity)
                entity.copy(id = id).toDomain()
            }
            onVaultChanged?.invoke()
            domain
        }
    }

    suspend fun importLocalFile(
        source: File,
        desiredName: String,
        folderId: Long?,
        sourceApp: String? = "Archive"
    ): Result<FileItem> = withContext(Dispatchers.IO) {
        runCatching {
            val sanitized = FileTypeResolver.sanitizeFileName(desiredName)
            val existing = fileDao.findByNameInFolder(sanitized, folderId)
            val finalName = if (existing != null) {
                val names = if (folderId == null) setOf(existing.name) else fileDao.getFilesInFolder(folderId).map { it.name }.toSet()
                storage.makeUniqueName(sanitized, names)
            } else sanitized
            val ext = FileTypeResolver.extractExtension(finalName)
            val (dest, size) = storage.copyLocalFileToVault(source, ext)
            val mime = FileTypeResolver.resolveMimeType(finalName)
            val category = FileTypeResolver.resolveCategory(ext, mime)
            val now = System.currentTimeMillis()
            val entity = VaultFileEntity(
                name = finalName,
                folderId = folderId,
                storagePath = dest.absolutePath,
                mimeType = mime,
                extension = ext,
                category = category.name,
                sizeBytes = size,
                isHidden = finalName.startsWith("."),
                createdAt = now,
                modifiedAt = now,
                importedAt = now,
                sourceApp = sourceApp
            )
            val id = fileDao.insert(entity)
            onVaultChanged?.invoke()
            entity.copy(id = id).toDomain()
        }
    }

    suspend fun createTextFile(
        name: String,
        content: String,
        folderId: Long?
    ): Result<FileItem> = withContext(Dispatchers.IO) {
        runCatching {
            val sanitized = FileTypeResolver.sanitizeFileName(name)
            val ext = FileTypeResolver.extractExtension(sanitized)
            val (dest, size) = storage.writeBytesToVault(content.toByteArray(Charsets.UTF_8), ext)
            val mime = FileTypeResolver.resolveMimeType(sanitized)
            val category = FileTypeResolver.resolveCategory(ext, mime)
            val now = System.currentTimeMillis()
            val entity = VaultFileEntity(
                name = sanitized,
                folderId = folderId,
                storagePath = dest.absolutePath,
                mimeType = mime,
                extension = ext,
                category = category.name,
                sizeBytes = size,
                isHidden = sanitized.startsWith("."),
                createdAt = now,
                modifiedAt = now
            )
            val id = fileDao.insert(entity)
            onVaultChanged?.invoke()
            entity.copy(id = id).toDomain()
        }
    }

    suspend fun saveFileTextContent(fileId: Long, newContent: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val entity = fileDao.getById(fileId) ?: throw IllegalStateException("File not found")
            val f = File(entity.storagePath)
            f.writeText(newContent, Charsets.UTF_8)
            fileDao.updateFileStats(fileId, f.length(), System.currentTimeMillis())
            onVaultChanged?.invoke()
            Unit
        }
    }

    suspend fun renameFile(fileId: Long, newName: String): Result<UndoAction.RenameFile> = withContext(Dispatchers.IO) {
        runCatching {
            val existing = fileDao.getById(fileId) ?: throw IllegalStateException("File not found")
            val sanitized = FileTypeResolver.sanitizeFileName(newName)
            val ext = FileTypeResolver.extractExtension(sanitized)
            val mime = FileTypeResolver.resolveMimeType(sanitized)
            val cat = FileTypeResolver.resolveCategory(ext, mime)
            fileDao.rename(fileId, sanitized, ext, mime, cat.name, newName.trim().startsWith("."))
            onVaultChanged?.invoke()
            UndoAction.RenameFile("Renamed to $sanitized", fileId, existing.name)
        }
    }

    suspend fun renameFolder(folderId: Long, newName: String): Result<UndoAction.RenameFolder> = withContext(Dispatchers.IO) {
        runCatching {
            val existing = folderDao.getById(folderId) ?: throw IllegalStateException("Folder not found")
            val sanitized = FileTypeResolver.sanitizeFileName(newName)
            folderDao.rename(folderId, sanitized, newName.trim().startsWith("."))
            onVaultChanged?.invoke()
            UndoAction.RenameFolder("Renamed folder to $sanitized", folderId, existing.name)
        }
    }

    suspend fun updateFolderAppearance(folderId: Long, colorHex: String, iconKey: String) {
        val existing = folderDao.getById(folderId) ?: return
        folderDao.update(existing.copy(colorHex = colorHex, iconKey = iconKey))
    }

    suspend fun setFavorite(fileId: Long, favorite: Boolean) {
        fileDao.setFavorite(fileId, favorite)
    }

    suspend fun setFavorites(fileIds: List<Long>, favorite: Boolean) {
        if (fileIds.isNotEmpty()) fileDao.setFavorites(fileIds, favorite)
    }

    suspend fun moveItems(
        fileIds: List<Long>,
        folderIds: List<Long>,
        targetFolderId: Long?
    ): UndoAction.MoveFiles = withContext(Dispatchers.IO) {
        val prevFiles = mutableMapOf<Long, Long?>()
        val prevFolders = mutableMapOf<Long, Long?>()
        for (id in fileIds) {
            fileDao.getById(id)?.let { prevFiles[id] = it.folderId }
        }
        for (id in folderIds) {
            if (id != targetFolderId) {
                folderDao.getById(id)?.let { prevFolders[id] = it.parentId }
            }
        }
        if (fileIds.isNotEmpty()) fileDao.moveMany(fileIds, targetFolderId)
        for (id in prevFolders.keys) {
            folderDao.move(id, targetFolderId)
        }
        val count = fileIds.size + prevFolders.size
        onVaultChanged?.invoke()
        UndoAction.MoveFiles("Moved $count item(s)", prevFiles, prevFolders)
    }

    suspend fun copyFiles(fileIds: List<Long>, targetFolderId: Long?): Int = withContext(Dispatchers.IO) {
        var copied = 0
        val existingNames = if (targetFolderId == null) emptySet<String>()
        else fileDao.getFilesInFolder(targetFolderId).map { it.name }.toSet()
        val mutableNames = existingNames.toMutableSet()

        for (id in fileIds) {
            val f = fileDao.getById(id) ?: continue
            val src = File(f.storagePath)
            if (!src.exists()) continue
            val uniqueName = storage.makeUniqueName(f.name, mutableNames)
            mutableNames.add(uniqueName)
            val (dest, size) = storage.copyLocalFileToVault(src, f.extension)
            val now = System.currentTimeMillis()
            fileDao.insert(
                f.copy(
                    id = 0,
                    name = uniqueName,
                    folderId = targetFolderId,
                    storagePath = dest.absolutePath,
                    sizeBytes = size,
                    createdAt = now,
                    modifiedAt = now
                )
            )
            copied++
        }
        if (copied > 0) onVaultChanged?.invoke()
        copied
    }

    /**
     * Soft-deletes items so Undo works immediately without data loss.
     */
    suspend fun deleteItems(fileIds: List<Long>, folderIds: List<Long>): UndoAction.DeleteFiles = withContext(Dispatchers.IO) {
        val allFolderIds = mutableSetOf<Long>()
        val allFileIds = fileIds.toMutableSet()

        suspend fun collectDescendants(folderId: Long) {
            if (!allFolderIds.add(folderId)) return
            fileDao.getFilesInFolder(folderId).forEach { allFileIds.add(it.id) }
            folderDao.getChildren(folderId).forEach { collectDescendants(it.id) }
        }
        folderIds.forEach { collectDescendants(it) }

        val now = System.currentTimeMillis()
        if (allFileIds.isNotEmpty()) fileDao.setTrashed(allFileIds.toList(), true, now)
        if (allFolderIds.isNotEmpty()) folderDao.setTrashed(allFolderIds.toList(), true, now)

        val total = fileIds.size + folderIds.size
        onVaultChanged?.invoke()
        UndoAction.DeleteFiles("Moved $total item(s) to Trash (30 days)", allFileIds.toList(), allFolderIds.toList())
    }

    fun observeTrashedFiles(): Flow<List<VaultFileEntity>> = fileDao.observeTrashedFiles()
    fun observeTrashedFolders(): Flow<List<VaultFolderEntity>> = folderDao.observeTrashedFolders()

    suspend fun restoreFromTrash(fileIds: List<Long>, folderIds: List<Long>) = withContext(Dispatchers.IO) {
        if (fileIds.isNotEmpty()) fileDao.setTrashed(fileIds, false, null)
        if (folderIds.isNotEmpty()) folderDao.setTrashed(folderIds, false, null)
        onVaultChanged?.invoke()
    }

    suspend fun permanentlyDelete(fileIds: List<Long>, folderIds: List<Long>) = withContext(Dispatchers.IO) {
        if (fileIds.isNotEmpty()) {
            fileDao.getByIds(fileIds).forEach { storage.deleteFile(it.storagePath) }
            fileDao.deleteByIds(fileIds)
        }
        if (folderIds.isNotEmpty()) {
            folderDao.deleteByIds(folderIds)
        }
        onVaultChanged?.invoke()
    }

    suspend fun emptyTrash(fileIds: List<Long>, folderIds: List<Long>) = permanentlyDelete(fileIds, folderIds)

    suspend fun purgeExpiredTrash(retentionDays: Long = 30L): Int = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - (retentionDays * 24L * 60L * 60L * 1000L)
        val expiredFiles = fileDao.getExpiredTrashed(cutoff)
        val expiredFolders = folderDao.getExpiredTrashed(cutoff)
        if (expiredFiles.isNotEmpty()) {
            expiredFiles.forEach { storage.deleteFile(it.storagePath) }
            fileDao.deleteByIds(expiredFiles.map { it.id })
        }
        if (expiredFolders.isNotEmpty()) {
            folderDao.deleteByIds(expiredFolders.map { it.id })
        }
        if (expiredFiles.isNotEmpty() || expiredFolders.isNotEmpty()) onVaultChanged?.invoke()
        expiredFiles.size + expiredFolders.size
    }

    suspend fun performUndo(action: UndoAction) = withContext(Dispatchers.IO) {
        when (action) {
            is UndoAction.DeleteFiles -> {
                if (action.fileIds.isNotEmpty()) fileDao.setTrashed(action.fileIds, false, null)
                if (action.folderIds.isNotEmpty()) folderDao.setTrashed(action.folderIds, false, null)
            }
            is UndoAction.MoveFiles -> {
                action.previousFileFolders.forEach { (id, prevFolder) ->
                    fileDao.move(id, prevFolder)
                }
                action.previousFolderParents.forEach { (id, prevParent) ->
                    folderDao.move(id, prevParent)
                }
            }
            is UndoAction.RenameFile -> {
                val ext = FileTypeResolver.extractExtension(action.previousName)
                val mime = FileTypeResolver.resolveMimeType(action.previousName)
                val cat = FileTypeResolver.resolveCategory(ext, mime)
                fileDao.rename(action.fileId, action.previousName, ext, mime, cat.name, action.previousName.startsWith("."))
            }
            is UndoAction.RenameFolder -> {
                folderDao.rename(action.folderId, action.previousName, action.previousName.startsWith("."))
            }
        }
        onVaultChanged?.invoke()
    }

    suspend fun getViewerState(fileId: Long): ViewerState? = viewerStateDao.get(fileId)?.let {
        ViewerState(it.fileId, it.scrollOffset, it.pageIndex, it.sheetIndex, it.updatedAt)
    }

    suspend fun saveViewerState(state: ViewerState) {
        viewerStateDao.upsert(
            ViewerStateEntity(
                fileId = state.fileId,
                scrollOffset = state.scrollOffset,
                pageIndex = state.pageIndex,
                sheetIndex = state.sheetIndex,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun clearCache(): Long = storage.clearCache()

    private fun VaultFolderEntity.toDomain(count: Int = 0) = FolderItem(
        id = id,
        name = name,
        parentId = parentId,
        colorHex = colorHex,
        iconKey = iconKey,
        isHidden = isHidden,
        createdAt = createdAt,
        lastAccessedAt = lastAccessedAt,
        itemCount = count
    )

    private fun VaultFileEntity.toDomain() = FileItem(
        id = id,
        name = name,
        folderId = folderId,
        storagePath = storagePath,
        mimeType = mimeType,
        extension = extension,
        category = runCatching { FileCategory.valueOf(category) }.getOrDefault(FileCategory.OTHER),
        sizeBytes = sizeBytes,
        isFavorite = isFavorite,
        isHidden = isHidden,
        createdAt = createdAt,
        modifiedAt = modifiedAt,
        lastOpenedAt = lastOpenedAt,
        importedAt = importedAt,
        sourceApp = sourceApp
    )
}
