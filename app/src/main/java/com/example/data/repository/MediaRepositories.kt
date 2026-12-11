package com.example.data.repository

import com.example.data.local.db.FavoriteDao
import com.example.data.local.db.FavoriteEntity
import com.example.data.local.db.PlaybackHistoryDao
import com.example.data.local.db.PlaybackHistoryEntity
import com.example.data.local.db.PlaylistDao
import com.example.data.local.db.PlaylistEntity
import com.example.data.local.db.PlaylistItemEntity
import com.example.data.local.db.PlaylistWithItems
import com.example.data.local.db.SafFolderDao
import com.example.data.local.db.SafFolderEntity
import com.example.data.local.db.VideoBookmarkDao
import com.example.data.local.db.VideoBookmarkEntity
import com.example.domain.model.AudioItem
import com.example.domain.model.MediaType
import com.example.domain.model.VideoItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class FavoritesRepository(private val favoriteDao: FavoriteDao) {
    val allFavorites: Flow<List<FavoriteEntity>> = favoriteDao.observeAllFavorites()
    val favoriteVideos: Flow<List<FavoriteEntity>> = favoriteDao.observeFavoritesByType("VIDEO")
    val favoriteAudio: Flow<List<FavoriteEntity>> = favoriteDao.observeFavoritesByType("AUDIO")
    val favoriteUris: Flow<Set<String>> = favoriteDao.observeFavoriteUris().map { it.toSet() }

    suspend fun isFavorite(mediaUri: String): Boolean = favoriteDao.isFavorite(mediaUri)

    suspend fun toggleFavorite(
        mediaUri: String,
        mediaType: MediaType,
        title: String,
        subtitle: String,
        durationMs: Long,
        albumArtUri: String? = null,
    ): Boolean {
        return if (favoriteDao.isFavorite(mediaUri)) {
            favoriteDao.deleteFavorite(mediaUri)
            false
        } else {
            favoriteDao.insertFavorite(
                FavoriteEntity(
                    mediaUri = mediaUri,
                    mediaType = mediaType.name,
                    title = title,
                    subtitle = subtitle,
                    durationMs = durationMs,
                    albumArtUri = albumArtUri,
                ),
            )
            true
        }
    }

    suspend fun addFavorite(
        mediaUri: String,
        mediaType: MediaType,
        title: String,
        subtitle: String,
        durationMs: Long,
        albumArtUri: String? = null,
    ) {
        favoriteDao.insertFavorite(
            FavoriteEntity(
                mediaUri = mediaUri,
                mediaType = mediaType.name,
                title = title,
                subtitle = subtitle,
                durationMs = durationMs,
                albumArtUri = albumArtUri,
            ),
        )
    }

    suspend fun removeFavorite(mediaUri: String) {
        favoriteDao.deleteFavorite(mediaUri)
    }
}

class PlaybackHistoryRepository(
    private val historyDao: PlaybackHistoryDao,
    private val bookmarkDao: VideoBookmarkDao,
) {
    val allHistory: Flow<List<PlaybackHistoryEntity>> = historyDao.observeAllHistory()
    val videoHistory: Flow<List<PlaybackHistoryEntity>> = historyDao.observeHistoryByType("VIDEO")
    val audioHistory: Flow<List<PlaybackHistoryEntity>> = historyDao.observeHistoryByType("AUDIO")
    val continueWatching: Flow<List<PlaybackHistoryEntity>> = historyDao.observeContinueWatching()

    suspend fun getHistory(mediaUri: String): PlaybackHistoryEntity? = historyDao.getHistoryForUri(mediaUri)

    suspend fun getBestMatchingHistory(
        mediaUri: String,
        mediaType: MediaType,
        fileName: String,
        fileSizeBytes: Long,
        dateModifiedSec: Long,
    ): PlaybackHistoryEntity? {
        historyDao.getHistoryForUri(mediaUri)?.let { return it }
        if (fileName.isNotBlank() && fileSizeBytes > 0L) {
            val candidates = historyDao.getHistoryByFileNameAndSize(mediaType.name, fileName, fileSizeBytes)
            if (candidates.isNotEmpty()) {
                val exactModified = if (dateModifiedSec > 0L) {
                    candidates.firstOrNull { it.dateModifiedSec == dateModifiedSec }
                } else null
                return exactModified ?: candidates.firstOrNull {
                    it.dateModifiedSec <= 0L || dateModifiedSec <= 0L
                }
            }
        }
        return null
    }

    suspend fun recordPlayback(
        mediaUri: String,
        mediaType: MediaType,
        title: String,
        subtitle: String,
        positionMs: Long,
        durationMs: Long,
        albumArtUri: String? = null,
        fileName: String = "",
        fileSizeBytes: Long = -1L,
        dateModifiedSec: Long = -1L,
        mediaStoreId: Long = -1L,
        preserveExistingPositionIfZero: Boolean = false,
        explicitlyRestarted: Boolean = false,
    ) {
        val existing = historyDao.getHistoryForUri(mediaUri)
        val coercedPos = positionMs.coerceAtLeast(0L)
        val finalPos = when {
            preserveExistingPositionIfZero && coercedPos == 0L && (existing?.lastPositionMs ?: 0L) > 0L ->
                existing!!.lastPositionMs
            else -> coercedPos
        }
        val finalRestarted = if (finalPos > 3_000L) false else explicitlyRestarted
        historyDao.upsertHistory(
            PlaybackHistoryEntity(
                mediaUri = mediaUri,
                mediaType = mediaType.name,
                title = title,
                subtitle = subtitle,
                lastPositionMs = finalPos,
                durationMs = if (durationMs > 0L) durationMs else (existing?.durationMs ?: 0L),
                albumArtUri = albumArtUri ?: existing?.albumArtUri,
                lastPlayedAt = System.currentTimeMillis(),
                playCount = (existing?.playCount ?: 0) + 1,
                fileName = fileName.ifBlank { existing?.fileName ?: "" },
                fileSizeBytes = if (fileSizeBytes > 0L) fileSizeBytes else (existing?.fileSizeBytes ?: -1L),
                dateModifiedSec = if (dateModifiedSec > 0L) dateModifiedSec else (existing?.dateModifiedSec ?: -1L),
                mediaStoreId = if (mediaStoreId > 0L) mediaStoreId else (existing?.mediaStoreId ?: -1L),
                explicitlyRestarted = finalRestarted,
            ),
        )
    }

    suspend fun markExplicitlyRestarted(
        mediaUri: String,
        title: String,
        subtitle: String,
        durationMs: Long,
        fileName: String = "",
        fileSizeBytes: Long = -1L,
        dateModifiedSec: Long = -1L,
        mediaStoreId: Long = -1L,
    ) {
        val existing = historyDao.getHistoryForUri(mediaUri)
        historyDao.upsertHistory(
            PlaybackHistoryEntity(
                mediaUri = mediaUri,
                mediaType = MediaType.VIDEO.name,
                title = title,
                subtitle = subtitle,
                lastPositionMs = 0L,
                durationMs = if (durationMs > 0L) durationMs else (existing?.durationMs ?: 0L),
                albumArtUri = existing?.albumArtUri,
                lastPlayedAt = System.currentTimeMillis(),
                playCount = existing?.playCount ?: 1,
                fileName = fileName.ifBlank { existing?.fileName ?: "" },
                fileSizeBytes = if (fileSizeBytes > 0L) fileSizeBytes else (existing?.fileSizeBytes ?: -1L),
                dateModifiedSec = if (dateModifiedSec > 0L) dateModifiedSec else (existing?.dateModifiedSec ?: -1L),
                mediaStoreId = if (mediaStoreId > 0L) mediaStoreId else (existing?.mediaStoreId ?: -1L),
                explicitlyRestarted = true,
            ),
        )
    }

    suspend fun updatePosition(
        mediaUri: String,
        positionMs: Long,
        durationMs: Long,
        allowResetToZero: Boolean = false,
        fileName: String = "",
        fileSizeBytes: Long = -1L,
        dateModifiedSec: Long = -1L,
        mediaStoreId: Long = -1L,
    ) {
        val existing = historyDao.getHistoryForUri(mediaUri) ?: return
        val coercedPos = positionMs.coerceAtLeast(0L)
        if (!allowResetToZero && coercedPos == 0L && existing.lastPositionMs > 0L) {
            // Never overwrite a valid non-zero saved position with 0L unless explicitly resetting/completing
            if (durationMs > 0L && durationMs != existing.durationMs) {
                historyDao.upsertHistory(existing.copy(durationMs = durationMs))
            }
            return
        }
        val clearedRestart = if (coercedPos > 3_000L) false else (existing.explicitlyRestarted && !allowResetToZero)
        historyDao.upsertHistory(
            existing.copy(
                lastPositionMs = coercedPos,
                durationMs = if (durationMs > 0L) durationMs else existing.durationMs,
                lastPlayedAt = System.currentTimeMillis(),
                fileName = fileName.ifBlank { existing.fileName },
                fileSizeBytes = if (fileSizeBytes > 0L) fileSizeBytes else existing.fileSizeBytes,
                dateModifiedSec = if (dateModifiedSec > 0L) dateModifiedSec else existing.dateModifiedSec,
                mediaStoreId = if (mediaStoreId > 0L) mediaStoreId else existing.mediaStoreId,
                explicitlyRestarted = clearedRestart,
            ),
        )
    }

    suspend fun removeFromHistory(mediaUri: String) = historyDao.removeHistoryItem(mediaUri)
    suspend fun clearHistory() = historyDao.clearAllHistory()

    fun observeBookmarks(videoUri: String): Flow<List<VideoBookmarkEntity>> = bookmarkDao.observeBookmarks(videoUri)

    suspend fun addBookmark(videoUri: String, positionMs: Long, label: String): Long {
        return bookmarkDao.insertBookmark(
            VideoBookmarkEntity(
                videoUri = videoUri,
                positionMs = positionMs.coerceAtLeast(0L),
                label = label,
            ),
        )
    }

    suspend fun deleteBookmark(id: Long) = bookmarkDao.deleteBookmark(id)

    suspend fun deleteBookmarksForVideo(videoUri: String) = bookmarkDao.deleteBookmarksForVideo(videoUri)
}

class PlaylistRepository(private val playlistDao: PlaylistDao) {
    val playlists: Flow<List<PlaylistWithItems>> = playlistDao.observePlaylistsWithItems()

    fun observePlaylist(playlistId: Long): Flow<PlaylistWithItems?> = playlistDao.observePlaylistWithItems(playlistId)

    suspend fun createPlaylist(name: String): Long {
        val trimmed = name.trim().ifEmpty { "Untitled Playlist" }
        return playlistDao.insertPlaylist(PlaylistEntity(name = trimmed))
    }

    suspend fun renamePlaylist(playlistId: Long, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isNotEmpty()) {
            playlistDao.renamePlaylist(playlistId, trimmed)
        }
    }

    suspend fun deletePlaylist(playlistId: Long) {
        playlistDao.deletePlaylist(playlistId)
    }

    suspend fun addMediaToPlaylist(
        playlistId: Long,
        mediaUri: String,
        mediaType: MediaType,
        title: String,
        subtitle: String,
        durationMs: Long,
        albumArtUri: String? = null,
    ): Boolean {
        if (playlistDao.containsMedia(playlistId, mediaUri)) return false
        val nextPos = playlistDao.getMaxPosition(playlistId) + 1
        playlistDao.insertPlaylistItem(
            PlaylistItemEntity(
                playlistId = playlistId,
                mediaUri = mediaUri,
                mediaType = mediaType.name,
                title = title,
                subtitle = subtitle,
                durationMs = durationMs,
                albumArtUri = albumArtUri,
                positionIndex = nextPos,
            ),
        )
        playlistDao.touchPlaylist(playlistId)
        return true
    }

    suspend fun removeItemFromPlaylist(playlistId: Long, itemId: Long) {
        playlistDao.deletePlaylistItem(itemId)
        val remaining = playlistDao.getItemsForPlaylist(playlistId)
        val reindexed = remaining.mapIndexed { index, item -> item.copy(positionIndex = index) }
        if (reindexed.isNotEmpty()) {
            playlistDao.updatePlaylistItems(reindexed)
        }
        playlistDao.touchPlaylist(playlistId)
    }

    suspend fun reorderPlaylistItems(playlistId: Long, fromIndex: Int, toIndex: Int) {
        val current = playlistDao.getItemsForPlaylist(playlistId).toMutableList()
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) return
        val moved = current.removeAt(fromIndex)
        current.add(toIndex, moved)
        val updated = current.mapIndexed { index, item -> item.copy(positionIndex = index) }
        playlistDao.updatePlaylistItems(updated)
        playlistDao.touchPlaylist(playlistId)
    }

    suspend fun removeMediaUriFromAllPlaylists(mediaUri: String) {
        val affectedPlaylistIds = playlistDao.getPlaylistIdsForMediaUri(mediaUri)
        if (affectedPlaylistIds.isEmpty()) return
        playlistDao.deleteItemsByMediaUri(mediaUri)
        affectedPlaylistIds.forEach { playlistId ->
            val remaining = playlistDao.getItemsForPlaylist(playlistId)
            if (remaining.isNotEmpty()) {
                val reindexed = remaining.mapIndexed { index, item -> item.copy(positionIndex = index) }
                playlistDao.updatePlaylistItems(reindexed)
            }
            playlistDao.touchPlaylist(playlistId)
        }
    }
}

class PlaylistManager(
    private val playlistRepository: PlaylistRepository,
    private val mediaStoreRepository: MediaStoreRepository,
) {
    val playlists: Flow<List<PlaylistWithItems>> = playlistRepository.playlists

    fun observePlaylist(playlistId: Long): Flow<PlaylistWithItems?> = playlistRepository.observePlaylist(playlistId)

    suspend fun createPlaylist(name: String): Long = playlistRepository.createPlaylist(name)
    suspend fun renamePlaylist(id: Long, newName: String) = playlistRepository.renamePlaylist(id, newName)
    suspend fun deletePlaylist(id: Long) = playlistRepository.deletePlaylist(id)

    suspend fun addAudioToPlaylist(playlistId: Long, audio: AudioItem): Boolean =
        playlistRepository.addMediaToPlaylist(
            playlistId = playlistId,
            mediaUri = audio.contentUri,
            mediaType = MediaType.AUDIO,
            title = audio.title,
            subtitle = audio.artist,
            durationMs = audio.durationMs,
            albumArtUri = audio.albumArtUri,
        )

    suspend fun addVideoToPlaylist(playlistId: Long, video: VideoItem): Boolean =
        playlistRepository.addMediaToPlaylist(
            playlistId = playlistId,
            mediaUri = video.contentUri,
            mediaType = MediaType.VIDEO,
            title = video.title,
            subtitle = video.folderName,
            durationMs = video.durationMs,
        )

    suspend fun removeItem(playlistId: Long, itemId: Long) =
        playlistRepository.removeItemFromPlaylist(playlistId, itemId)

    suspend fun reorderItem(playlistId: Long, fromIndex: Int, toIndex: Int) =
        playlistRepository.reorderPlaylistItems(playlistId, fromIndex, toIndex)

    suspend fun filterAccessibleItems(items: List<PlaylistItemEntity>): List<PlaylistItemEntity> {
        return items.filter { mediaStoreRepository.isUriAccessible(it.mediaUri) }
    }

    suspend fun removeMediaFromAllPlaylists(mediaUri: String) =
        playlistRepository.removeMediaUriFromAllPlaylists(mediaUri)
}

class VideoRepository(
    private val mediaScanner: MediaScanner,
    private val favoritesRepository: FavoritesRepository,
    private val historyRepository: PlaybackHistoryRepository,
    private val mediaStoreRepository: MediaStoreRepository,
) {
    val videos = mediaScanner.videos
    val favoriteVideos = favoritesRepository.favoriteVideos
    val videoHistory = historyRepository.videoHistory
    val continueWatching = historyRepository.continueWatching

    suspend fun getTechnicalInfo(video: VideoItem) = mediaStoreRepository.extractTechnicalInfo(
        uriString = video.contentUri,
        title = video.title,
        fileName = video.fileName,
        folder = video.folderName,
        sizeBytes = video.sizeBytes,
        durationMs = video.durationMs,
        mimeType = video.mimeType,
    )
}

class AudioRepository(
    private val mediaScanner: MediaScanner,
    private val favoritesRepository: FavoritesRepository,
    private val historyRepository: PlaybackHistoryRepository,
    private val mediaStoreRepository: MediaStoreRepository,
) {
    val audioTracks = mediaScanner.audioTracks
    val favoriteAudio = favoritesRepository.favoriteAudio
    val audioHistory = historyRepository.audioHistory

    suspend fun getTechnicalInfo(audio: AudioItem) = mediaStoreRepository.extractTechnicalInfo(
        uriString = audio.contentUri,
        title = audio.title,
        fileName = audio.fileName,
        folder = audio.folderName,
        sizeBytes = audio.sizeBytes,
        durationMs = audio.durationMs,
        mimeType = audio.mimeType,
    )
}

class MediaRepository(
    val mediaScanner: MediaScanner,
    val videoRepository: VideoRepository,
    val audioRepository: AudioRepository,
    val playlistManager: PlaylistManager,
    val favoritesRepository: FavoritesRepository,
    val historyRepository: PlaybackHistoryRepository,
    val mediaStoreRepository: MediaStoreRepository,
    private val safFolderDao: SafFolderDao,
) {
    val safFolders: Flow<List<SafFolderEntity>> = safFolderDao.observeSafFolders()
}
