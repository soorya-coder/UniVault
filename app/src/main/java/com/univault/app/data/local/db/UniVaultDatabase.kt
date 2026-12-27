package com.univault.app.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        VaultFolderEntity::class,
        VaultFileEntity::class,
        ViewerStateEntity::class,
        MediaItemEntity::class,
        SafRootEntity::class,
        PlaybackHistoryEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class UniVaultDatabase : RoomDatabase() {
    abstract fun folderDao(): FolderDao
    abstract fun fileDao(): FileDao
    abstract fun viewerStateDao(): ViewerStateDao
    abstract fun mediaItemDao(): MediaItemDao
    abstract fun safRootDao(): SafRootDao
    abstract fun playbackHistoryDao(): PlaybackHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: UniVaultDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `media_items` (
                        `uriString` TEXT NOT NULL,
                        `mediaStoreId` INTEGER,
                        `displayName` TEXT NOT NULL,
                        `bucketName` TEXT NOT NULL,
                        `relativePath` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `extension` TEXT NOT NULL,
                        `mediaType` TEXT NOT NULL,
                        `sourceType` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `width` INTEGER NOT NULL,
                        `height` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `dateAdded` INTEGER NOT NULL,
                        `dateModified` INTEGER NOT NULL,
                        `isFavorite` INTEGER NOT NULL,
                        `lastPlayedAt` INTEGER,
                        `playbackPositionMs` INTEGER NOT NULL,
                        `isAvailable` INTEGER NOT NULL,
                        PRIMARY KEY(`uriString`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_media_items_mediaType` ON `media_items` (`mediaType`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_media_items_bucketName` ON `media_items` (`bucketName`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_media_items_sourceType` ON `media_items` (`sourceType`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_media_items_isFavorite` ON `media_items` (`isFavorite`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_media_items_dateModified` ON `media_items` (`dateModified`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_media_items_lastPlayedAt` ON `media_items` (`lastPlayedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_media_items_isAvailable` ON `media_items` (`isAvailable`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saf_roots` (
                        `treeUri` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `grantedAt` INTEGER NOT NULL,
                        `lastScannedAt` INTEGER NOT NULL,
                        `isAccessible` INTEGER NOT NULL,
                        PRIMARY KEY(`treeUri`)
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `playback_history` (
                        `uriString` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `positionMs` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `lastPlayedAt` INTEGER NOT NULL,
                        `playCount` INTEGER NOT NULL,
                        PRIMARY KEY(`uriString`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playback_history_lastPlayedAt` ON `playback_history` (`lastPlayedAt`)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `folders` ADD COLUMN `trashedAt` INTEGER")
                db.execSQL("ALTER TABLE `files` ADD COLUMN `trashedAt` INTEGER")
            }
        }

        fun getInstance(context: Context): UniVaultDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    UniVaultDatabase::class.java,
                    "univault.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
