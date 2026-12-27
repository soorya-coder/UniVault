package com.univault.app.di

import android.content.Context
import com.univault.app.data.archive.ArchiveService
import com.univault.app.data.local.db.UniVaultDatabase
import com.univault.app.data.local.prefs.SettingsRepository
import com.univault.app.data.repository.VaultRepository
import com.univault.app.data.storage.LocalFileStorage

class AppContainer(context: Context) {
    val database: UniVaultDatabase = UniVaultDatabase.getInstance(context)
    val storage: LocalFileStorage = LocalFileStorage(context)
    val settingsRepository: SettingsRepository = SettingsRepository(context)
    val archiveService: ArchiveService = ArchiveService()
    val repository: VaultRepository = VaultRepository(
        folderDao = database.folderDao(),
        fileDao = database.fileDao(),
        viewerStateDao = database.viewerStateDao(),
        storage = storage
    )
}
