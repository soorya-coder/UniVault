package com.univault.app.di

import android.content.Context
import com.univault.app.data.archive.ArchiveService
import com.univault.app.data.local.db.UniVaultDatabase
import com.univault.app.data.local.prefs.SettingsRepository
import com.univault.app.data.media.MediaRepository
import com.univault.app.data.media.MediaStoreScanner
import com.univault.app.data.media.SafRepository
import com.univault.app.data.repository.VaultRepository
import com.univault.app.data.privatevault.PrivateVaultRepository
import com.univault.app.data.privatevault.PrivateVaultStorage
import com.univault.app.data.storage.LocalFileStorage
import com.univault.app.data.storage.PublicFolderSync
import java.io.File

class AppContainer(context: Context) {
    val database: UniVaultDatabase = UniVaultDatabase.getInstance(context)
    val storage: LocalFileStorage = LocalFileStorage(context)
    val settingsRepository: SettingsRepository = SettingsRepository(context)
    val archiveService: ArchiveService = ArchiveService()
    val privateVaultRepository: PrivateVaultRepository = PrivateVaultRepository(
        storage = PrivateVaultStorage(File(context.noBackupFilesDir, "private_vault"))
    )
    val publicFolderSync: PublicFolderSync = PublicFolderSync(
        context = context,
        folderDao = database.folderDao(),
        fileDao = database.fileDao()
    )
    val repository: VaultRepository = VaultRepository(
        folderDao = database.folderDao(),
        fileDao = database.fileDao(),
        viewerStateDao = database.viewerStateDao(),
        storage = storage,
        onVaultChanged = { publicFolderSync.scheduleSync() }
    )
    val mediaStoreScanner: MediaStoreScanner = MediaStoreScanner(
        context = context,
        mediaItemDao = database.mediaItemDao()
    )
    val safRepository: SafRepository = SafRepository(
        context = context,
        safRootDao = database.safRootDao(),
        mediaItemDao = database.mediaItemDao()
    )
    val mediaRepository: MediaRepository = MediaRepository(
        context = context,
        mediaItemDao = database.mediaItemDao(),
        playbackHistoryDao = database.playbackHistoryDao()
    )
}
