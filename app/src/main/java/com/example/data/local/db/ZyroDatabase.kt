package com.example.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PlaylistEntity::class,
        PlaylistItemEntity::class,
        FavoriteEntity::class,
        PlaybackHistoryEntity::class,
        VideoBookmarkEntity::class,
        ExternalSubtitleEntity::class,
        SafFolderEntity::class,
        SavedQueueEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class ZyroDatabase : RoomDatabase() {
    abstract fun playlistDao(): PlaylistDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun playbackHistoryDao(): PlaybackHistoryDao
    abstract fun videoBookmarkDao(): VideoBookmarkDao
    abstract fun externalSubtitleDao(): ExternalSubtitleDao
    abstract fun safFolderDao(): SafFolderDao
    abstract fun savedQueueDao(): SavedQueueDao

    companion object {
        @Volatile
        private var INSTANCE: ZyroDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE playback_history ADD COLUMN fileName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE playback_history ADD COLUMN fileSizeBytes INTEGER NOT NULL DEFAULT -1")
                db.execSQL("ALTER TABLE playback_history ADD COLUMN dateModifiedSec INTEGER NOT NULL DEFAULT -1")
                db.execSQL("ALTER TABLE playback_history ADD COLUMN mediaStoreId INTEGER NOT NULL DEFAULT -1")
                db.execSQL("ALTER TABLE playback_history ADD COLUMN explicitlyRestarted INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun getInstance(context: Context): ZyroDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ZyroDatabase::class.java,
                    "zyroplayer.db",
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
