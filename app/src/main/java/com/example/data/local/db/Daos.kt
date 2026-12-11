package com.example.data.local.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class PlaylistWithItems(
    @Embedded val playlist: PlaylistEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "playlistId",
    )
    val items: List<PlaylistItemEntity>,
) {
    val orderedItems: List<PlaylistItemEntity>
        get() = items.sortedBy { it.positionIndex }
}

@Dao
interface PlaylistDao {
    @Transaction
    @Query("SELECT * FROM playlists ORDER BY updatedAt DESC")
    fun observePlaylistsWithItems(): Flow<List<PlaylistWithItems>>

    @Transaction
    @Query("SELECT * FROM playlists WHERE id = :playlistId")
    fun observePlaylistWithItems(playlistId: Long): Flow<PlaylistWithItems?>

    @Query("SELECT * FROM playlists ORDER BY updatedAt DESC")
    suspend fun getAllPlaylists(): List<PlaylistEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :newName, updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun renamePlaylist(playlistId: Long, newName: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE playlists SET updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun touchPlaylist(playlistId: Long, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Query("SELECT COALESCE(MAX(positionIndex), -1) FROM playlist_items WHERE playlistId = :playlistId")
    suspend fun getMaxPosition(playlistId: Long): Int

    @Query("SELECT EXISTS(SELECT 1 FROM playlist_items WHERE playlistId = :playlistId AND mediaUri = :mediaUri)")
    suspend fun containsMedia(playlistId: Long, mediaUri: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistItem(item: PlaylistItemEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistItems(items: List<PlaylistItemEntity>)

    @Query("DELETE FROM playlist_items WHERE id = :itemId")
    suspend fun deletePlaylistItem(itemId: Long)

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId ORDER BY positionIndex ASC")
    suspend fun getItemsForPlaylist(playlistId: Long): List<PlaylistItemEntity>

    @Query("SELECT DISTINCT playlistId FROM playlist_items WHERE mediaUri = :mediaUri")
    suspend fun getPlaylistIdsForMediaUri(mediaUri: String): List<Long>

    @Query("DELETE FROM playlist_items WHERE mediaUri = :mediaUri")
    suspend fun deleteItemsByMediaUri(mediaUri: String)

    @Update
    suspend fun updatePlaylistItems(items: List<PlaylistItemEntity>)
}

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    fun observeAllFavorites(): Flow<List<FavoriteEntity>>

    @Query("SELECT * FROM favorites WHERE mediaType = :mediaType ORDER BY addedAt DESC")
    fun observeFavoritesByType(mediaType: String): Flow<List<FavoriteEntity>>

    @Query("SELECT mediaUri FROM favorites")
    fun observeFavoriteUris(): Flow<List<String>>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE mediaUri = :mediaUri)")
    suspend fun isFavorite(mediaUri: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavorite(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE mediaUri = :mediaUri")
    suspend fun deleteFavorite(mediaUri: String)
}

@Dao
interface PlaybackHistoryDao {
    @Query("SELECT * FROM playback_history ORDER BY lastPlayedAt DESC")
    fun observeAllHistory(): Flow<List<PlaybackHistoryEntity>>

    @Query("SELECT * FROM playback_history WHERE mediaType = :mediaType ORDER BY lastPlayedAt DESC")
    fun observeHistoryByType(mediaType: String): Flow<List<PlaybackHistoryEntity>>

    @Query("SELECT * FROM playback_history WHERE mediaType = 'VIDEO' AND explicitlyRestarted = 0 AND lastPositionMs > 3000 AND (durationMs <= 0 OR lastPositionMs < durationMs - 5000) ORDER BY lastPlayedAt DESC")
    fun observeContinueWatching(): Flow<List<PlaybackHistoryEntity>>

    @Query("SELECT * FROM playback_history WHERE mediaUri = :mediaUri")
    suspend fun getHistoryForUri(mediaUri: String): PlaybackHistoryEntity?

    @Query("SELECT * FROM playback_history WHERE mediaType = :mediaType AND fileName = :fileName AND fileSizeBytes = :fileSizeBytes AND fileSizeBytes > 0 ORDER BY lastPlayedAt DESC")
    suspend fun getHistoryByFileNameAndSize(
        mediaType: String,
        fileName: String,
        fileSizeBytes: Long,
    ): List<PlaybackHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(entry: PlaybackHistoryEntity)

    @Query("DELETE FROM playback_history WHERE mediaUri = :mediaUri")
    suspend fun removeHistoryItem(mediaUri: String)

    @Query("DELETE FROM playback_history")
    suspend fun clearAllHistory()
}

@Dao
interface VideoBookmarkDao {
    @Query("SELECT * FROM video_bookmarks WHERE videoUri = :videoUri ORDER BY positionMs ASC")
    fun observeBookmarks(videoUri: String): Flow<List<VideoBookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: VideoBookmarkEntity): Long

    @Query("DELETE FROM video_bookmarks WHERE id = :id")
    suspend fun deleteBookmark(id: Long)

    @Query("DELETE FROM video_bookmarks WHERE videoUri = :videoUri")
    suspend fun deleteBookmarksForVideo(videoUri: String)
}

@Dao
interface ExternalSubtitleDao {
    @Query("SELECT * FROM external_subtitles WHERE videoUri = :videoUri")
    suspend fun getSubtitleForVideo(videoUri: String): ExternalSubtitleEntity?

    @Query("SELECT * FROM external_subtitles WHERE videoUri = :videoUri")
    fun observeSubtitleForVideo(videoUri: String): Flow<ExternalSubtitleEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSubtitle(sub: ExternalSubtitleEntity)

    @Query("DELETE FROM external_subtitles WHERE videoUri = :videoUri")
    suspend fun clearSubtitle(videoUri: String)
}

@Dao
interface SafFolderDao {
    @Query("SELECT * FROM saf_folders ORDER BY addedAt DESC")
    fun observeSafFolders(): Flow<List<SafFolderEntity>>

    @Query("SELECT * FROM saf_folders ORDER BY addedAt DESC")
    suspend fun getSafFolders(): List<SafFolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSafFolder(folder: SafFolderEntity)

    @Query("DELETE FROM saf_folders WHERE treeUri = :treeUri")
    suspend fun deleteSafFolder(treeUri: String)
}

@Dao
interface SavedQueueDao {
    @Query("SELECT * FROM saved_audio_queue ORDER BY positionIndex ASC")
    suspend fun getSavedQueue(): List<SavedQueueEntity>

    @Query("DELETE FROM saved_audio_queue")
    suspend fun clearSavedQueue()

    @Query("DELETE FROM saved_audio_queue WHERE mediaUri = :mediaUri")
    suspend fun deleteByMediaUri(mediaUri: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQueue(items: List<SavedQueueEntity>)

    @Transaction
    suspend fun replaceQueue(items: List<SavedQueueEntity>) {
        clearSavedQueue()
        if (items.isNotEmpty()) {
            insertQueue(items)
        }
    }
}
