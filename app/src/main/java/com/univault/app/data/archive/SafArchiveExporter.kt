package com.univault.app.data.archive

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.univault.app.domain.util.FileTypeResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException

/**
 * Exports extracted archive files into a user-chosen device folder via SAF (DocumentsContract).
 * Preserves nested folder structure and avoids adding extra dependencies.
 */
object SafArchiveExporter {

    suspend fun saveSingleFileToTree(
        context: Context,
        treeUri: Uri,
        sourceFile: File,
        displayName: String
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
            val safeName = FileTypeResolver.sanitizeFileName(displayName)
            val mime = FileTypeResolver.resolveMimeType(safeName)
            val destUri = DocumentsContract.createDocument(context.contentResolver, rootDocUri, mime, safeName)
                ?: throw IOException("Could not create file in selected folder")
            context.contentResolver.openOutputStream(destUri)?.use { out ->
                FileInputStream(sourceFile).use { ins -> ins.copyTo(out, 64 * 1024) }
            } ?: throw IOException("Could not write to selected folder")
            destUri
        }
    }

    suspend fun saveDirectoryContentsToTree(
        context: Context,
        treeUri: Uri,
        extractedRoot: File,
        subfolderName: String,
        onProgress: ((current: Int, total: Int, name: String) -> Unit)? = null
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)

            val files = extractedRoot.walkTopDown()
                .filter { it.isFile }
                .toList()
            if (files.isEmpty()) return@runCatching 0

            val safeFolder = FileTypeResolver.sanitizeFileName(subfolderName.ifBlank { "Extracted" })
            val targetBaseUri = createSubfolder(context, rootDocUri, safeFolder) ?: rootDocUri
            val dirCache = HashMap<String, Uri>()
            dirCache[""] = targetBaseUri

            fun ensureDir(relativeDir: String): Uri {
                dirCache[relativeDir]?.let { return it }
                val parentPath = relativeDir.substringBeforeLast('/', "")
                val dirName = FileTypeResolver.sanitizeFileName(relativeDir.substringAfterLast('/'))
                val parentUri = ensureDir(parentPath)
                val created = createSubfolder(context, parentUri, dirName) ?: parentUri
                dirCache[relativeDir] = created
                return created
            }

            var saved = 0
            files.forEachIndexed { idx, file ->
                val rel = file.relativeTo(extractedRoot).path.replace('\\', '/')
                val relDir = rel.substringBeforeLast('/', "")
                val safeName = FileTypeResolver.sanitizeFileName(file.name)
                val mime = FileTypeResolver.resolveMimeType(safeName)
                val parentUri = if (relDir.isEmpty()) targetBaseUri else ensureDir(relDir)
                val destUri = DocumentsContract.createDocument(context.contentResolver, parentUri, mime, safeName)
                    ?: throw IOException("Could not create $safeName in selected folder")
                context.contentResolver.openOutputStream(destUri)?.use { out ->
                    FileInputStream(file).use { ins -> ins.copyTo(out, 64 * 1024) }
                } ?: throw IOException("Could not write $safeName")
                saved++
                onProgress?.invoke(saved, files.size, safeName)
            }
            saved
        }
    }

    private fun createSubfolder(context: Context, parentUri: Uri, name: String): Uri? =
        runCatching {
            DocumentsContract.createDocument(
                context.contentResolver,
                parentUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                name
            )
        }.getOrNull()
}
