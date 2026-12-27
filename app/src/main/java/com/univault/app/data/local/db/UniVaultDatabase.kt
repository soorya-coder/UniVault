package com.univault.app.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        VaultFolderEntity::class,
        VaultFileEntity::class,
        ViewerStateEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class UniVaultDatabase : RoomDatabase() {
    abstract fun folderDao(): FolderDao
    abstract fun fileDao(): FileDao
    abstract fun viewerStateDao(): ViewerStateDao

    companion object {
        @Volatile
        private var INSTANCE: UniVaultDatabase? = null

        fun getInstance(context: Context): UniVaultDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    UniVaultDatabase::class.java,
                    "univault.db"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
