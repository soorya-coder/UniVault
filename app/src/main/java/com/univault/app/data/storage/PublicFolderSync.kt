package com.univault.app.data.storage

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.univault.app.data.local.db.FileDao
import com.univault.app.data.local.db.FolderDao
import com.univault.app.data.local.db.VaultFolderEntity
import com.univault.app.domain.util.FileTypeResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class PublicSyncResult(
    val locationLabel: String,
    val filesSynced: Int,
    val foldersSynced: Int,
    val isRootLocation: Boolean
)

/**
 * Mirrors UniVault's exact in-app folders and non-trashed files into a user-visible directory:
 *  - Root mode (/storage/emulated/0/UniVault/...) when All Files Access is granted, so it shows
 *    right alongside DCIM, Documents, Download, Movies, Music, Pictures in Android's Files picker.
 *  - Zero-permission fallback (Download/UniVault/...) via MediaStore.Downloads on Android 10–15.
 *
 * Strictly offline and local-only. Never touches files outside UniVault's own folder.
 */
class PublicFolderSync(
    private val context: Context,
    private val folderDao: FolderDao,
    private val fileDao: FileDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var debounceJob: Job? = null

    fun hasRootStorageAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun currentLocationLabel(): String {
        return if (hasRootStorageAccess()) {
            "Internal Storage/UniVault"
        } else {
            "Download/UniVault"
        }
    }

    fun buildAllFilesAccessIntent(): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return runCatching {
            Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
        }.getOrElse {
            Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
        }
    }

    fun scheduleSync(delayMs: Long = 600L) {
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(delayMs)
            runCatching { syncNow() }
        }
    }

    suspend fun syncNow(): PublicSyncResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            val allFolders = folderDao.observeAllFolders().first()
            val allFiles = fileDao.observeAllFiles().first()
            val folderMap = allFolders.associateBy { it.id }

            fun resolveFolderRelPath(folderId: Long?): String {
                if (folderId == null) return ""
                val segments = mutableListOf<String>()
                val visited = HashSet<Long>()
                var currentId: Long? = folderId
                while (currentId != null && visited.add(currentId)) {
                    val entity: VaultFolderEntity = folderMap[currentId] ?: break
                    val seg = FileTypeResolver.sanitizeFileName(entity.name)
                    if (seg.isNotBlank()) segments.add(0, seg)
                    currentId = entity.parentId
                }
                return segments.joinToString("/")
            }

            val folderPaths = allFolders.mapNotNull { f ->
                resolveFolderRelPath(f.id).takeIf { it.isNotBlank() }
            }.toSet()

            if (hasRootStorageAccess()) {
                val rootDir = File(Environment.getExternalStorageDirectory(), "UniVault")
                if (!rootDir.exists()) rootDir.mkdirs()

                val expectedDirs = mutableSetOf(rootDir.canonicalPath)
                for (rel in folderPaths) {
                    val d = File(rootDir, rel)
                    if (!d.exists()) d.mkdirs()
                    runCatching { expectedDirs.add(d.canonicalPath) }
                }

                val expectedFiles = mutableSetOf<String>()
                val toScan = mutableListOf<String>()
                var copiedCount = 0

                for (entity in allFiles) {
                    val src = File(entity.storagePath)
                    if (!src.exists()) continue
                    val relFolder = resolveFolderRelPath(entity.folderId)
                    val targetDir = if (relFolder.isEmpty()) rootDir else File(rootDir, relFolder)
                    if (!targetDir.exists()) targetDir.mkdirs()
                    val safeName = FileTypeResolver.sanitizeFileName(entity.name)
                    val dest = File(targetDir, safeName)
                    val destCanonical = runCatching { dest.canonicalPath }.getOrNull() ?: continue
                    expectedFiles.add(destCanonical)
                    runCatching { expectedDirs.add(targetDir.canonicalPath) }

                    val needsCopy = !dest.exists() ||
                        dest.length() != src.length() ||
                        dest.lastModified() < entity.modifiedAt
                    if (needsCopy) {
                        runCatching {
                            FileInputStream(src).use { ins ->
                                FileOutputStream(dest).use { outs ->
                                    ins.copyTo(outs, 64 * 1024)
                                }
                            }
                            dest.setLastModified(entity.modifiedAt)
                            toScan.add(dest.absolutePath)
                            copiedCount++
                        }
                    }
                }

                // Clean up stale files/empty folders strictly inside /storage/emulated/0/UniVault/
                val rootCanonical = runCatching { rootDir.canonicalPath }.getOrNull()
                if (rootCanonical != null && rootDir.exists()) {
                    rootDir.walkBottomUp().forEach { f ->
                        val canon = runCatching { f.canonicalPath }.getOrNull() ?: return@forEach
                        if (canon == rootCanonical) return@forEach
                        if (!canon.startsWith(rootCanonical + File.separator)) return@forEach
                        if (f.isFile && canon !in expectedFiles) {
                            runCatching {
                                if (f.delete()) toScan.add(f.absolutePath)
                            }
                        } else if (f.isDirectory && canon !in expectedDirs && (f.list()?.isEmpty() == true)) {
                            runCatching { f.delete() }
                        }
                    }
                }

                if (toScan.isNotEmpty()) {
                    runCatching {
                        MediaScannerConnection.scanFile(context, toScan.toTypedArray(), null, null)
                    }
                }

                PublicSyncResult(
                    locationLabel = "Internal Storage/UniVault",
                    filesSynced = copiedCount.coerceAtLeast(allFiles.size),
                    foldersSynced = folderPaths.size,
                    isRootLocation = true
                )
            } else {
                // Zero-permission fallback: Download/UniVault/<folders>/<files> via MediaStore.Downloads
                val baseRel = "${Environment.DIRECTORY_DOWNLOADS}/UniVault"
                val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val resolver = context.contentResolver

                // Best-effort folder creation so empty folders show when supported
                val baseFile = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "UniVault")
                runCatching { baseFile.mkdirs() }
                for (rel in folderPaths) {
                    runCatching { File(baseFile, rel).mkdirs() }
                }

                data class ExistingEntry(val id: Long, val relPath: String, val name: String, val size: Long)
                val existingMap = mutableMapOf<Pair<String, String>, ExistingEntry>()
                val projection = arrayOf(
                    MediaStore.Downloads._ID,
                    MediaStore.Downloads.RELATIVE_PATH,
                    MediaStore.Downloads.DISPLAY_NAME,
                    MediaStore.Downloads.SIZE
                )
                runCatching {
                    resolver.query(
                        collection,
                        projection,
                        "${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
                        arrayOf("$baseRel%"),
                        null
                    )?.use { cursor ->
                        val idCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                        val relCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.RELATIVE_PATH)
                        val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                        val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.SIZE)
                        while (cursor.moveToNext()) {
                            val id = cursor.getLong(idCol)
                            val rel = (cursor.getString(relCol) ?: "").trimEnd('/') + "/"
                            val name = cursor.getString(nameCol) ?: continue
                            val size = cursor.getLong(sizeCol)
                            if (rel == "$baseRel/" || rel.startsWith("$baseRel/")) {
                                existingMap[rel to name] = ExistingEntry(id, rel, name, size)
                            }
                        }
                    }
                }

                val activeKeys = mutableSetOf<Pair<String, String>>()
                var synced = 0
                for (entity in allFiles) {
                    val src = File(entity.storagePath)
                    if (!src.exists()) continue
                    val relFolder = resolveFolderRelPath(entity.folderId)
                    val targetRel = if (relFolder.isEmpty()) "$baseRel/" else "$baseRel/$relFolder/"
                    val safeName = FileTypeResolver.sanitizeFileName(entity.name)
                    val key = targetRel to safeName
                    activeKeys.add(key)

                    val existing = existingMap[key]
                    if (existing != null && existing.size == src.length()) {
                        synced++
                        continue
                    }

                    val mime = entity.mimeType.ifBlank { FileTypeResolver.resolveMimeType(safeName) }
                    if (existing != null) {
                        val rowUri = ContentUris.withAppendedId(collection, existing.id)
                        val updated = runCatching {
                            resolver.openOutputStream(rowUri, "wt")?.use { outs ->
                                FileInputStream(src).use { ins -> ins.copyTo(outs, 64 * 1024) }
                            }
                            true
                        }.getOrDefault(false)
                        if (updated) synced++
                    } else {
                        val values = ContentValues().apply {
                            put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                            put(MediaStore.Downloads.MIME_TYPE, mime)
                            put(MediaStore.Downloads.RELATIVE_PATH, targetRel)
                            put(MediaStore.Downloads.IS_PENDING, 1)
                        }
                        runCatching {
                            val inserted = resolver.insert(collection, values) ?: return@runCatching
                            resolver.openOutputStream(inserted)?.use { outs ->
                                FileInputStream(src).use { ins -> ins.copyTo(outs, 64 * 1024) }
                            }
                            values.clear()
                            values.put(MediaStore.Downloads.IS_PENDING, 0)
                            resolver.update(inserted, values, null, null)
                            synced++
                        }
                    }
                }

                // Remove stale mirrored rows inside Download/UniVault/ only
                existingMap.forEach { (key, entry) ->
                    if (key !in activeKeys) {
                        runCatching {
                            resolver.delete(ContentUris.withAppendedId(collection, entry.id), null, null)
                        }
                    }
                }

                PublicSyncResult(
                    locationLabel = "Download/UniVault",
                    filesSynced = synced,
                    foldersSynced = folderPaths.size,
                    isRootLocation = false
                )
            }
        }
    }
}
