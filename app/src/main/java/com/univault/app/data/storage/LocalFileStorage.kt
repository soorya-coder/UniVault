package com.univault.app.data.storage

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.univault.app.domain.util.FileTypeResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID

class LocalFileStorage(private val context: Context) {

    val vaultRoot: File by lazy {
        File(context.filesDir, "vault").apply { if (!exists()) mkdirs() }
    }

    val previewCacheDir: File by lazy {
        File(context.cacheDir, "previews").apply { if (!exists()) mkdirs() }
    }

    val exportCacheDir: File by lazy {
        File(context.cacheDir, "exports").apply { if (!exists()) mkdirs() }
    }

    fun getAvailableBytes(): Long {
        return try {
            val stat = StatFs(vaultRoot.absolutePath)
            stat.availableBytes
        } catch (_: Exception) {
            0L
        }
    }

    fun getTotalDeviceBytes(): Long {
        return try {
            val stat = StatFs(vaultRoot.absolutePath)
            stat.totalBytes
        } catch (_: Exception) {
            0L
        }
    }

    fun getCacheSizeBytes(): Long {
        return dirSize(context.cacheDir)
    }

    suspend fun clearCache(): Long = withContext(Dispatchers.IO) {
        val before = dirSize(context.cacheDir)
        previewCacheDir.deleteRecursively()
        exportCacheDir.deleteRecursively()
        previewCacheDir.mkdirs()
        exportCacheDir.mkdirs()
        before
    }

    private fun dirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { f ->
            if (f.isFile) total += f.length()
        }
        return total
    }

    data class UriMetadata(
        val displayName: String,
        val sizeBytes: Long,
        val mimeType: String
    )

    fun queryUriMetadata(uri: Uri): UriMetadata {
        val cr: ContentResolver = context.contentResolver
        var displayName: String? = null
        var size = -1L
        val mime = cr.getType(uri) ?: "application/octet-stream"

        if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
            runCatching {
                cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0 && !c.isNull(nameIdx)) {
                            displayName = c.getString(nameIdx)
                        }
                        val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !c.isNull(sizeIdx)) {
                            size = c.getLong(sizeIdx)
                        }
                    }
                }
            }
        } else if (uri.scheme == ContentResolver.SCHEME_FILE) {
            val f = uri.path?.let { File(it) }
            if (f != null && f.exists()) {
                displayName = f.name
                size = f.length()
            }
        }

        val finalName = FileTypeResolver.sanitizeFileName(
            displayName?.takeIf { it.isNotBlank() }
                ?: uri.lastPathSegment?.substringAfterLast('/')
                ?: "imported_${System.currentTimeMillis()}"
        )
        val finalMime = FileTypeResolver.resolveMimeType(finalName, mime)
        return UriMetadata(
            displayName = finalName,
            sizeBytes = size.coerceAtLeast(0L),
            mimeType = finalMime
        )
    }

    /**
     * Copies a content:// or file:// URI into private vault storage atomically.
     * Checks available disk space and cleans up partial files on error.
     */
    suspend fun copyUriToVault(
        uri: Uri,
        suggestedName: String,
        onProgress: ((bytesCopied: Long, totalBytes: Long) -> Unit)? = null
    ): Pair<File, Long> = withContext(Dispatchers.IO) {
        val meta = queryUriMetadata(uri)
        val avail = getAvailableBytes()
        if (meta.sizeBytes > 0 && meta.sizeBytes > avail - 10 * 1024 * 1024) {
            throw IOException("Not enough storage space. Available: ${FileTypeResolver.formatSize(avail)}")
        }

        val ext = FileTypeResolver.extractExtension(suggestedName)
        val uniqueFileName = if (ext.isNotEmpty()) "${UUID.randomUUID()}.$ext" else UUID.randomUUID().toString()
        val destFile = File(vaultRoot, uniqueFileName)
        val tempFile = File(vaultRoot, "$uniqueFileName.tmp")

        var totalCopied = 0L
        try {
            val input: InputStream = context.contentResolver.openInputStream(uri)
                ?: throw IOException("Unable to open input stream for $uri")
            input.use { ins ->
                FileOutputStream(tempFile).use { outs ->
                    val buffer = ByteArray(64 * 1024)
                    var read: Int
                    while (ins.read(buffer).also { read = it } != -1) {
                        outs.write(buffer, 0, read)
                        totalCopied += read
                        onProgress?.invoke(totalCopied, meta.sizeBytes)
                    }
                    outs.flush()
                }
            }
            if (!tempFile.renameTo(destFile)) {
                tempFile.copyTo(destFile, overwrite = true)
                tempFile.delete()
            }
            Pair(destFile, totalCopied)
        } catch (e: Exception) {
            tempFile.delete()
            destFile.delete()
            throw e
        }
    }

    suspend fun copyLocalFileToVault(source: File, extension: String): Pair<File, Long> = withContext(Dispatchers.IO) {
        val ext = extension.trim().trimStart('.')
        val uniqueFileName = if (ext.isNotEmpty()) "${UUID.randomUUID()}.$ext" else UUID.randomUUID().toString()
        val dest = File(vaultRoot, uniqueFileName)
        source.inputStream().use { ins ->
            dest.outputStream().use { outs ->
                ins.copyTo(outs, bufferSize = 64 * 1024)
            }
        }
        Pair(dest, dest.length())
    }

    suspend fun writeBytesToVault(bytes: ByteArray, extension: String): Pair<File, Long> = withContext(Dispatchers.IO) {
        val ext = extension.trim().trimStart('.')
        val uniqueFileName = if (ext.isNotEmpty()) "${UUID.randomUUID()}.$ext" else UUID.randomUUID().toString()
        val dest = File(vaultRoot, uniqueFileName)
        dest.writeBytes(bytes)
        Pair(dest, dest.length())
    }

    suspend fun exportFileToUri(sourcePath: String, destUri: Uri): Boolean = withContext(Dispatchers.IO) {
        val src = File(sourcePath)
        if (!src.exists()) return@withContext false
        val out = context.contentResolver.openOutputStream(destUri) ?: return@withContext false
        out.use { os ->
            src.inputStream().use { ins ->
                ins.copyTo(os, bufferSize = 64 * 1024)
            }
        }
        true
    }

    fun deleteFile(storagePath: String): Boolean {
        return runCatching {
            val f = File(storagePath)
            if (f.exists() && isInsideVault(f)) f.delete() else false
        }.getOrDefault(false)
    }

    fun isInsideVault(file: File): Boolean {
        val vaultCanonical = vaultRoot.canonicalPath
        val fileCanonical = file.canonicalPath
        return fileCanonical.startsWith(vaultCanonical + File.separator)
    }

    fun getShareableUri(file: File): Uri {
        val authority = "${context.packageName}.fileprovider"
        val shareFile = if (isInsideVault(file) || file.canonicalPath.startsWith(context.cacheDir.canonicalPath)) {
            file
        } else {
            val copy = File(exportCacheDir, file.name)
            file.copyTo(copy, overwrite = true)
            copy
        }
        return FileProvider.getUriForFile(context, authority, shareFile)
    }

    fun buildShareIntent(file: File, mimeType: String, title: String = "Share file"): Intent {
        val uri = getShareableUri(file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, title)
    }

    fun buildOpenWithIntent(file: File, mimeType: String): Intent {
        val uri = getShareableUri(file)
        val view = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(view, "Open with")
    }

    fun makeUniqueName(desiredName: String, existingNames: Set<String>): String {
        val lowerSet = existingNames.map { it.lowercase() }.toSet()
        if (desiredName.lowercase() !in lowerSet) return desiredName
        val dot = desiredName.lastIndexOf('.')
        val base = if (dot > 0) desiredName.substring(0, dot) else desiredName
        val ext = if (dot > 0) desiredName.substring(dot) else ""
        var counter = 1
        while (true) {
            val candidate = "$base ($counter)$ext"
            if (candidate.lowercase() !in lowerSet) return candidate
            counter++
        }
    }
}
