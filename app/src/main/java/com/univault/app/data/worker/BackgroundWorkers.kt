package com.univault.app.data.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.univault.app.UniVaultApp
import java.io.File
import java.util.UUID

class ExtractArchiveWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val archiveFileId = inputData.getLong(KEY_ARCHIVE_FILE_ID, -1L)
        val targetFolderId = inputData.getLong(KEY_TARGET_FOLDER_ID, -1L).takeIf { it > 0L }
        val password = inputData.getString(KEY_PASSWORD)

        if (archiveFileId <= 0L) return Result.failure()
        val container = (applicationContext as UniVaultApp).container
        val archiveItem = container.repository.getFileById(archiveFileId) ?: return Result.failure()
        val archiveFile = File(archiveItem.storagePath)
        if (!archiveFile.exists()) return Result.failure()

        val notifId = 2000 + (archiveFileId % 1000).toInt()
        val tempExtractDir = File(container.storage.previewCacheDir, "extract_${UUID.randomUUID()}")
        NotificationHelper.showArchiveProgress(applicationContext, notifId, "Extracting ${archiveItem.name}", "Starting...")

        val result = container.archiveService.extractAll(
            archiveFile = archiveFile,
            targetDir = tempExtractDir,
            password = password
        ) { current, entryName ->
            NotificationHelper.showArchiveProgress(
                applicationContext,
                notifId,
                "Extracting ${archiveItem.name}",
                "Extracted $current: $entryName"
            )
            setProgressAsync(workDataOf("current" to current, "name" to entryName))
        }

        return result.fold(
            onSuccess = { extractedFiles ->
                val folderName = archiveItem.name.substringBeforeLast('.', archiveItem.name)
                val destFolderId = container.repository.createFolder(
                    name = folderName,
                    parentId = targetFolderId,
                    colorHex = "#F59E0B",
                    iconKey = "archive"
                ).getOrNull() ?: targetFolderId

                extractedFiles.forEach { file ->
                    container.repository.importLocalFile(
                        source = file,
                        desiredName = file.name,
                        folderId = destFolderId,
                        sourceApp = "Extracted from ${archiveItem.name}"
                    )
                }
                tempExtractDir.deleteRecursively()
                NotificationHelper.showArchiveComplete(
                    applicationContext,
                    notifId,
                    "Extraction complete",
                    "${extractedFiles.size} file(s) extracted to $folderName"
                )
                Result.success(workDataOf("count" to extractedFiles.size))
            },
            onFailure = { e ->
                tempExtractDir.deleteRecursively()
                NotificationHelper.showArchiveComplete(
                    applicationContext,
                    notifId,
                    "Extraction failed",
                    e.message ?: "Unable to extract archive"
                )
                Result.failure(workDataOf("error" to (e.message ?: "Extraction failed")))
            }
        )
    }

    companion object {
        const val KEY_ARCHIVE_FILE_ID = "archive_file_id"
        const val KEY_TARGET_FOLDER_ID = "target_folder_id"
        const val KEY_PASSWORD = "password"
    }
}

class CreateZipWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val fileIds = inputData.getLongArray(KEY_FILE_IDS) ?: return Result.failure()
        val zipNameRaw = inputData.getString(KEY_ZIP_NAME) ?: "archive.zip"
        val zipName = if (zipNameRaw.endsWith(".zip", ignoreCase = true)) zipNameRaw else "$zipNameRaw.zip"
        val targetFolderId = inputData.getLong(KEY_TARGET_FOLDER_ID, -1L).takeIf { it > 0L }

        val container = (applicationContext as UniVaultApp).container
        val pairs = mutableListOf<Pair<String, File>>()
        for (id in fileIds) {
            val item = container.repository.getFileById(id) ?: continue
            val f = File(item.storagePath)
            if (f.exists()) pairs.add(item.name to f)
        }
        if (pairs.isEmpty()) return Result.failure()

        val notifId = 3000 + (System.currentTimeMillis() % 1000).toInt()
        NotificationHelper.showArchiveProgress(applicationContext, notifId, "Creating $zipName", "Compressing ${pairs.size} file(s)...")

        val tempZip = File(container.storage.exportCacheDir, "tmp_${UUID.randomUUID()}.zip")
        val res = container.archiveService.createZip(pairs, tempZip) { current, total, name ->
            NotificationHelper.showArchiveProgress(applicationContext, notifId, "Creating $zipName", "$current/$total: $name")
        }

        return res.fold(
            onSuccess = { outFile ->
                container.repository.importLocalFile(
                    source = outFile,
                    desiredName = zipName,
                    folderId = targetFolderId,
                    sourceApp = "UniVault Archive"
                )
                outFile.delete()
                NotificationHelper.showArchiveComplete(
                    applicationContext,
                    notifId,
                    "ZIP created",
                    "$zipName (${pairs.size} files)"
                )
                Result.success()
            },
            onFailure = { e ->
                tempZip.delete()
                NotificationHelper.showArchiveComplete(
                    applicationContext,
                    notifId,
                    "ZIP creation failed",
                    e.message ?: "Error"
                )
                Result.failure(workDataOf("error" to (e.message ?: "Error")))
            }
        )
    }

    companion object {
        const val KEY_FILE_IDS = "file_ids"
        const val KEY_ZIP_NAME = "zip_name"
        const val KEY_TARGET_FOLDER_ID = "target_folder_id"
    }
}
