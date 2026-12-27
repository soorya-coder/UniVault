package com.univault.app.data.media

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.univault.app.data.local.db.MediaItemDao
import com.univault.app.data.local.db.MediaItemEntity
import com.univault.app.data.local.db.SafRootDao
import com.univault.app.data.local.db.SafRootEntity
import com.univault.app.domain.util.FileTypeResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

data class SafEntry(
    val uri: Uri,
    val name: String,
    val isDirectory: Boolean,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val canWrite: Boolean,
    val canDelete: Boolean
)

class SafRepository(
    private val context: Context,
    private val safRootDao: SafRootDao,
    private val mediaItemDao: MediaItemDao
) {
    fun observeRoots(): Flow<List<SafRootEntity>> = safRootDao.observeAll()

    suspend fun addTreeRoot(treeUri: Uri): Result<SafRootEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching {
                context.contentResolver.takePersistableUriPermission(treeUri, takeFlags)
            }.onFailure {
                context.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            val doc = DocumentFile.fromTreeUri(context, treeUri)
                ?: throw IllegalStateException("Cannot access selected folder")
            val name = doc.name?.takeIf { it.isNotBlank() } ?: treeUri.lastPathSegment ?: "Granted Folder"
            val root = SafRootEntity(
                treeUri = treeUri.toString(),
                displayName = name,
                grantedAt = System.currentTimeMillis(),
                lastScannedAt = 0L,
                isAccessible = doc.canRead()
            )
            safRootDao.upsert(root)
            scanRootIntoIndex(root, maxItems = 1500)
            root
        }
    }

    suspend fun removeTreeRoot(treeUriString: String) = withContext(Dispatchers.IO) {
        runCatching {
            val uri = Uri.parse(treeUriString)
            context.contentResolver.releasePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        safRootDao.delete(treeUriString)
    }

    suspend fun listChildren(folderUri: Uri): Result<List<SafEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            val doc = DocumentFile.fromTreeUri(context, folderUri)
                ?: DocumentFile.fromSingleUri(context, folderUri)
                ?: throw IllegalStateException("Folder is no longer accessible")
            if (!doc.canRead()) {
                throw SecurityException("Read permission was revoked for this folder.")
            }
            doc.listFiles().map { child ->
                val name = child.name ?: "Unnamed"
                SafEntry(
                    uri = child.uri,
                    name = name,
                    isDirectory = child.isDirectory,
                    mimeType = child.type ?: FileTypeResolver.resolveMimeType(name),
                    sizeBytes = child.length().coerceAtLeast(0L),
                    lastModified = child.lastModified(),
                    canWrite = child.canWrite(),
                    canDelete = child.canWrite()
                )
            }.sortedWith(compareByDescending<SafEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
        }
    }

    suspend fun renameDocument(uri: Uri, newName: String): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val doc = DocumentFile.fromSingleUri(context, uri) ?: return@runCatching false
            doc.renameTo(newName)
        }
    }

    suspend fun deleteDocument(uri: Uri): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            DocumentsContract.deleteDocument(context.contentResolver, uri)
        }
    }

    suspend fun createSubfolder(parentTreeUri: Uri, name: String): Result<Uri?> = withContext(Dispatchers.IO) {
        runCatching {
            val doc = DocumentFile.fromTreeUri(context, parentTreeUri)
                ?: return@runCatching null
            doc.createDirectory(name)?.uri
        }
    }

    suspend fun scanAllRoots() = withContext(Dispatchers.IO) {
        val roots = safRootDao.getAll()
        roots.forEach { scanRootIntoIndex(it, maxItems = 1000) }
    }

    private suspend fun scanRootIntoIndex(root: SafRootEntity, maxItems: Int) {
        val treeUri = Uri.parse(root.treeUri)
        val docRoot = DocumentFile.fromTreeUri(context, treeUri)
        if (docRoot == null || !docRoot.canRead()) {
            safRootDao.updateScanStatus(root.treeUri, System.currentTimeMillis(), false)
            return
        }

        val items = mutableListOf<MediaItemEntity>()
        val queue = ArrayDeque<Pair<DocumentFile, String>>()
        queue.add(docRoot to root.displayName)
        var scanned = 0

        while (queue.isNotEmpty() && scanned < maxItems) {
            val (dir, relPath) = queue.removeFirst()
            val children = runCatching { dir.listFiles() }.getOrDefault(emptyArray())
            for (child in children) {
                if (scanned >= maxItems) break
                val name = child.name ?: continue
                if (child.isDirectory) {
                    queue.add(child to "$relPath/$name")
                } else {
                    val mime = child.type ?: FileTypeResolver.resolveMimeType(name)
                    val ext = FileTypeResolver.extractExtension(name)
                    val mediaType = when {
                        mime.startsWith("image/") || ext in FileTypeResolver.imageExtensions -> "IMAGE"
                        mime.startsWith("video/") || ext in FileTypeResolver.videoExtensions -> "VIDEO"
                        mime.startsWith("audio/") || ext in FileTypeResolver.audioExtensions -> "AUDIO"
                        else -> "DOCUMENT"
                    }
                    items.add(
                        MediaItemEntity(
                            uriString = child.uri.toString(),
                            mediaStoreId = null,
                            displayName = name,
                            bucketName = relPath.substringAfterLast('/'),
                            relativePath = relPath,
                            mimeType = mime,
                            extension = ext,
                            mediaType = mediaType,
                            sourceType = "SAF",
                            sizeBytes = child.length().coerceAtLeast(0L),
                            dateAdded = child.lastModified(),
                            dateModified = child.lastModified(),
                            isAvailable = true
                        )
                    )
                    scanned++
                }
            }
        }

        if (items.isNotEmpty()) {
            items.chunked(250).forEach { chunk -> mediaItemDao.insertAllIgnore(chunk) }
        }
        safRootDao.updateScanStatus(root.treeUri, System.currentTimeMillis(), true)
    }
}
