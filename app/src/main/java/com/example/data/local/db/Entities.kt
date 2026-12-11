package com.example.data.local.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "playlist_items",
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("playlistId")],
)
data class PlaylistItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val playlistId: Long,
    val mediaUri: String,
    val mediaType: String, // "AUDIO" or "VIDEO"
    val title: String,
    val subtitle: String,
    val durationMs: Long,
    val albumArtUri: String? = null,
    val positionIndex: Int,
    val addedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val mediaUri: String,
    val mediaType: String, // "AUDIO" or "VIDEO"
    val title: String,
    val subtitle: String,
    val durationMs: Long,
    val albumArtUri: String? = null,
    val addedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "playback_history")
data class PlaybackHistoryEntity(
    @PrimaryKey val mediaUri: String,
    val mediaType: String, // "AUDIO" or "VIDEO"
    val title: String,
    val subtitle: String,
    val lastPositionMs: Long,
    val durationMs: Long,
    val albumArtUri: String? = null,
    val lastPlayedAt: Long = System.currentTimeMillis(),
    val playCount: Int = 1,
    val fileName: String = "",
    val fileSizeBytes: Long = -1L,
    val dateModifiedSec: Long = -1L,
    val mediaStoreId: Long = -1L,
    val explicitlyRestarted: Boolean = false,
)

@Entity(
    tableName = "video_bookmarks",
    indices = [Index("videoUri")],
)
data class VideoBookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val videoUri: String,
    val positionMs: Long,
    val label: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "external_subtitles")
data class ExternalSubtitleEntity(
    @PrimaryKey val videoUri: String,
    val subtitleUri: String,
    val displayName: String,
    val mimeType: String,
    val delayMs: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "saf_folders")
data class SafFolderEntity(
    @PrimaryKey val treeUri: String,
    val displayName: String,
    val addedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "saved_audio_queue")
data class SavedQueueEntity(
    @PrimaryKey val positionIndex: Int,
    val mediaUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val albumArtUri: String?,
)
