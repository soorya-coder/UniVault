package com.univault.app.data.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.univault.app.R

object NotificationHelper {
    const val CHANNEL_IMPORTS = "univault_imports"
    const val CHANNEL_ARCHIVES = "univault_archives"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val importChannel = NotificationChannel(
            CHANNEL_IMPORTS,
            context.getString(R.string.notif_channel_imports),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.notif_channel_imports_desc)
        }
        val archiveChannel = NotificationChannel(
            CHANNEL_ARCHIVES,
            context.getString(R.string.notif_channel_archives),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notif_channel_archives_desc)
        }
        nm.createNotificationChannel(importChannel)
        nm.createNotificationChannel(archiveChannel)
    }

    private fun canNotify(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun showImportSuccess(context: Context, count: Int, folderName: String) {
        if (!canNotify(context)) return
        val text = if (count == 1) "1 file saved to $folderName" else "$count files saved to $folderName"
        val notif = NotificationCompat.Builder(context, CHANNEL_IMPORTS)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Import complete")
            .setContentText(text)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify((System.currentTimeMillis() % 100000).toInt(), notif) }
    }

    fun showArchiveProgress(context: Context, notifId: Int, title: String, detail: String) {
        if (!canNotify(context)) return
        val notif = NotificationCompat.Builder(context, CHANNEL_ARCHIVES)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(detail)
            .setOngoing(true)
            .setProgress(0, 0, true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(notifId, notif) }
    }

    fun showArchiveComplete(context: Context, notifId: Int, title: String, detail: String) {
        if (!canNotify(context)) return
        val notif = NotificationCompat.Builder(context, CHANNEL_ARCHIVES)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(detail)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(notifId, notif) }
    }
}
