package com.univault.app.data.provider

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import com.univault.app.R
import com.univault.app.UniVaultApp
import com.univault.app.domain.util.FileTypeResolver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.FileNotFoundException

/**
 * Exposes UniVault's exact in-app folders and files inside Android's system Files / Documents
 * picker (DocumentsUI) — so Chrome, GitHub, Gmail, WhatsApp, and every app can browse and
 * upload UniVault files directly with zero internet access.
 */
class UniVaultDocumentsProvider : DocumentsProvider() {

    private companion object {
        const val ROOT_ID = "univault_root"
        const val DOC_ROOT = "root"
        const val DIR_PREFIX = "dir:"
        const val FILE_PREFIX = "file:"

        val DEFAULT_ROOT_PROJECTION = arrayOf(
            Root.COLUMN_ROOT_ID,
            Root.COLUMN_MIME_TYPES,
            Root.COLUMN_FLAGS,
            Root.COLUMN_ICON,
            Root.COLUMN_TITLE,
            Root.COLUMN_SUMMARY,
            Root.COLUMN_DOCUMENT_ID,
            Root.COLUMN_AVAILABLE_BYTES
        )

        val DEFAULT_DOCUMENT_PROJECTION = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_FLAGS,
            Document.COLUMN_SIZE
        )
    }

    private fun container() = (context?.applicationContext as? UniVaultApp)?.container

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val result = MatrixCursor(projection ?: DEFAULT_ROOT_PROJECTION)
        val c = container() ?: return result
        result.newRow().apply {
            add(Root.COLUMN_ROOT_ID, ROOT_ID)
            add(Root.COLUMN_MIME_TYPES, "*/*")
            add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_SEARCH or Root.FLAG_SUPPORTS_IS_CHILD)
            add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
            add(Root.COLUMN_TITLE, "UniVault")
            add(Root.COLUMN_SUMMARY, "Private folders & files")
            add(Root.COLUMN_DOCUMENT_ID, DOC_ROOT)
            add(Root.COLUMN_AVAILABLE_BYTES, c.storage.getAvailableBytes())
        }
        return result
    }

    override fun queryDocument(documentId: String?, projection: Array<out String>?): Cursor {
        val result = MatrixCursor(projection ?: DEFAULT_DOCUMENT_PROJECTION)
        if (documentId == null) return result
        val c = container() ?: return result

        when {
            documentId == DOC_ROOT -> {
                result.newRow().apply {
                    add(Document.COLUMN_DOCUMENT_ID, DOC_ROOT)
                    add(Document.COLUMN_MIME_TYPE, Document.MIME_TYPE_DIR)
                    add(Document.COLUMN_DISPLAY_NAME, "UniVault")
                    add(Document.COLUMN_LAST_MODIFIED, System.currentTimeMillis())
                    add(Document.COLUMN_FLAGS, 0)
                    add(Document.COLUMN_SIZE, null)
                }
            }
            documentId.startsWith(DIR_PREFIX) -> {
                val id = documentId.removePrefix(DIR_PREFIX).toLongOrNull() ?: return result
                val folder = runBlocking { c.database.folderDao().getById(id) } ?: return result
                result.newRow().apply {
                    add(Document.COLUMN_DOCUMENT_ID, "$DIR_PREFIX${folder.id}")
                    add(Document.COLUMN_MIME_TYPE, Document.MIME_TYPE_DIR)
                    add(Document.COLUMN_DISPLAY_NAME, folder.name)
                    add(Document.COLUMN_LAST_MODIFIED, folder.createdAt)
                    add(Document.COLUMN_FLAGS, 0)
                    add(Document.COLUMN_SIZE, null)
                }
            }
            documentId.startsWith(FILE_PREFIX) -> {
                val id = documentId.removePrefix(FILE_PREFIX).toLongOrNull() ?: return result
                val file = runBlocking { c.database.fileDao().getById(id) } ?: return result
                val mime = file.mimeType.ifBlank { FileTypeResolver.resolveMimeType(file.name) }
                result.newRow().apply {
                    add(Document.COLUMN_DOCUMENT_ID, "$FILE_PREFIX${file.id}")
                    add(Document.COLUMN_MIME_TYPE, mime)
                    add(Document.COLUMN_DISPLAY_NAME, file.name)
                    add(Document.COLUMN_LAST_MODIFIED, file.modifiedAt)
                    add(Document.COLUMN_FLAGS, 0)
                    add(Document.COLUMN_SIZE, file.sizeBytes)
                }
            }
        }
        return result
    }

    override fun queryChildDocuments(
        parentDocumentId: String?,
        projection: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val result = MatrixCursor(projection ?: DEFAULT_DOCUMENT_PROJECTION)
        val c = container() ?: return result

        val parentId: Long? = when {
            parentDocumentId == null || parentDocumentId == DOC_ROOT -> null
            parentDocumentId.startsWith(DIR_PREFIX) -> parentDocumentId.removePrefix(DIR_PREFIX).toLongOrNull()
            else -> return result
        }

        val folders = runBlocking { c.database.folderDao().observeFoldersInParent(parentId).first() }
        val files = runBlocking { c.database.fileDao().observeFilesInFolder(parentId).first() }

        for (folder in folders) {
            result.newRow().apply {
                add(Document.COLUMN_DOCUMENT_ID, "$DIR_PREFIX${folder.id}")
                add(Document.COLUMN_MIME_TYPE, Document.MIME_TYPE_DIR)
                add(Document.COLUMN_DISPLAY_NAME, folder.name)
                add(Document.COLUMN_LAST_MODIFIED, folder.createdAt)
                add(Document.COLUMN_FLAGS, 0)
                add(Document.COLUMN_SIZE, null)
            }
        }
        for (file in files) {
            val mime = file.mimeType.ifBlank { FileTypeResolver.resolveMimeType(file.name) }
            result.newRow().apply {
                add(Document.COLUMN_DOCUMENT_ID, "$FILE_PREFIX${file.id}")
                add(Document.COLUMN_MIME_TYPE, mime)
                add(Document.COLUMN_DISPLAY_NAME, file.name)
                add(Document.COLUMN_LAST_MODIFIED, file.modifiedAt)
                add(Document.COLUMN_FLAGS, 0)
                add(Document.COLUMN_SIZE, file.sizeBytes)
            }
        }
        return result
    }

    override fun querySearchDocuments(
        rootId: String?,
        query: String?,
        projection: Array<out String>?
    ): Cursor {
        val result = MatrixCursor(projection ?: DEFAULT_DOCUMENT_PROJECTION)
        val c = container() ?: return result
        val q = query?.trim().orEmpty()
        if (q.isEmpty()) return result

        val matches = runBlocking { c.database.fileDao().searchFiles(q).first() }
        for (file in matches) {
            val mime = file.mimeType.ifBlank { FileTypeResolver.resolveMimeType(file.name) }
            result.newRow().apply {
                add(Document.COLUMN_DOCUMENT_ID, "$FILE_PREFIX${file.id}")
                add(Document.COLUMN_MIME_TYPE, mime)
                add(Document.COLUMN_DISPLAY_NAME, file.name)
                add(Document.COLUMN_LAST_MODIFIED, file.modifiedAt)
                add(Document.COLUMN_FLAGS, 0)
                add(Document.COLUMN_SIZE, file.sizeBytes)
            }
        }
        return result
    }

    override fun isChildDocument(parentDocumentId: String?, documentId: String?): Boolean {
        if (parentDocumentId == null || documentId == null) return false
        if (parentDocumentId == documentId) return true
        if (parentDocumentId == DOC_ROOT) return true
        val c = container() ?: return false
        val parentFolderId = parentDocumentId.removePrefix(DIR_PREFIX).toLongOrNull() ?: return false

        var currentParentId: Long? = when {
            documentId.startsWith(FILE_PREFIX) -> {
                val id = documentId.removePrefix(FILE_PREFIX).toLongOrNull() ?: return false
                runBlocking { c.database.fileDao().getById(id)?.folderId }
            }
            documentId.startsWith(DIR_PREFIX) -> {
                val id = documentId.removePrefix(DIR_PREFIX).toLongOrNull() ?: return false
                runBlocking { c.database.folderDao().getById(id)?.parentId }
            }
            else -> return false
        }

        val visited = HashSet<Long>()
        while (currentParentId != null && visited.add(currentParentId)) {
            if (currentParentId == parentFolderId) return true
            currentParentId = runBlocking { c.database.folderDao().getById(currentParentId)?.parentId }
        }
        return false
    }

    override fun openDocument(
        documentId: String?,
        mode: String?,
        signal: CancellationSignal?
    ): ParcelFileDescriptor {
        if (documentId == null || !documentId.startsWith(FILE_PREFIX)) {
            throw FileNotFoundException("Not a valid UniVault file: $documentId")
        }
        val c = container() ?: throw FileNotFoundException("UniVault not initialized")
        val id = documentId.removePrefix(FILE_PREFIX).toLongOrNull()
            ?: throw FileNotFoundException("Invalid file id: $documentId")
        val entity = runBlocking { c.database.fileDao().getById(id) }
            ?: throw FileNotFoundException("File not found in database: $id")
        val diskFile = File(entity.storagePath)
        if (!diskFile.exists() || !c.storage.isInsideVault(diskFile)) {
            throw FileNotFoundException("File missing on disk: ${entity.name}")
        }
        return ParcelFileDescriptor.open(diskFile, ParcelFileDescriptor.MODE_READ_ONLY)
    }
}
