package com.example.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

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
    version = 1,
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

        fun getInstance(context: Context): ZyroDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ZyroDatabase::class.java,
                    "zyroplayer.db",
                ).fallbackToDestructiveMigration(dropAllTables = true).build().also { INSTANCE = it }
            }
        }
    }
}
