package com.univault.app.data.media

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.univault.app.UniVaultApp

class MediaIndexWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as UniVaultApp).container
        return runCatching {
            val count = container.mediaStoreScanner.scanAll().getOrDefault(0)
            container.safRepository.scanAllRoots()
            Result.success(workDataOf("indexed_count" to count))
        }.getOrElse {
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "univault_media_index"

        fun enqueueScan(context: Context, replace: Boolean = false) {
            val req = OneTimeWorkRequestBuilder<MediaIndexWorker>().build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                req
            )
        }
    }
}
