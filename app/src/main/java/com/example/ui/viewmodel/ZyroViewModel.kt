package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ZyroApplication
import com.example.data.local.db.FavoriteEntity
import com.example.data.local.db.PlaybackHistoryEntity
import com.example.data.local.db.PlaylistWithItems
import com.example.data.local.db.SafFolderEntity
import com.example.data.preferences.UserSettings
import com.example.domain.model.AudioItem
import com.example.domain.model.MediaFolderGroup
import com.example.domain.model.MediaSortField
import com.example.domain.model.MediaTechnicalInfo
import com.example.domain.model.MediaType
import com.example.domain.model.SortOrder
import com.example.domain.model.VideoItem
import com.example.player.VideoQueueEntry
import com.example.ui.theme.AccentPreset
import com.example.ui.theme.ThemeMode
import com.example.ui.theme.ThemeUiState
import com.example.util.PermissionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SafFileEntry(
    val uri: String,
    val name: String,
    val isDirectory: Boolean,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModified: Long,
)

class ZyroViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as ZyroApplication
    val settingsRepository = app.settingsRepository
    val themeManager = app.themeManager
    val mediaScanner = app.mediaScanner
    val favoritesRepository = app.favoritesRepository
    val historyRepository = app.historyRepository
    val playlistManager = app.playlistManager
    val mediaStoreRepository = app.mediaStoreRepository
    val playbackStateManager = app.playbackStateManager
    val videoPlaybackManager = app.videoPlaybackManager

    val themeState: StateFlow<ThemeUiState> = themeManager.themeState
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ThemeUiState())

    val settings: StateFlow<UserSettings> = settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val videos: StateFlow<List<VideoItem>> = mediaScanner.videos
    val audioTracks: StateFlow<List<AudioItem>> = mediaScanner.audioTracks
    val isScanning: StateFlow<Boolean> = mediaScanner.isScanning
    val scanError: StateFlow<String?> = mediaScanner.scanError
    val permissionState: StateFlow<PermissionState> = mediaScanner.permissionState

    val favoriteUris: StateFlow<Set<String>> = favoritesRepository.favoriteUris
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val allFavorites: StateFlow<List<FavoriteEntity>> = favoritesRepository.allFavorites
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allHistory: StateFlow<List<PlaybackHistoryEntity>> = historyRepository.allHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val videoHistory: StateFlow<List<PlaybackHistoryEntity>> = historyRepository.videoHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val audioHistory: StateFlow<List<PlaybackHistoryEntity>> = historyRepository.audioHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val continueWatching: StateFlow<List<PlaybackHistoryEntity>> = historyRepository.continueWatching
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playlists: StateFlow<List<PlaylistWithItems>> = playlistManager.playlists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val safFolders: StateFlow<List<SafFolderEntity>> = app.mediaRepository.safFolders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val audioUiState = playbackStateManager.uiState
    val audioProgressState = playbackStateManager.progressState
    val currentAudioUri: StateFlow<String?> = playbackStateManager.uiState
        .map { it.currentItem?.contentUri }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    val audioEqualizerState = playbackStateManager.equalizerState
    val videoUiState = videoPlaybackManager.uiState

    private val _selectedMediaInfo = MutableStateFlow<MediaTechnicalInfo?>(null)
    val selectedMediaInfo: StateFlow<MediaTechnicalInfo?> = _selectedMediaInfo.asStateFlow()

    private val _isLoadingInfo = MutableStateFlow(false)
    val isLoadingInfo: StateFlow<Boolean> = _isLoadingInfo.asStateFlow()

    private val _statusFeedback = MutableStateFlow<String?>(null)
    val statusFeedback: StateFlow<String?> = _statusFeedback.asStateFlow()

    fun clearStatusFeedback() {
        _statusFeedback.value = null
    }

    fun showStatus(message: String) {
        _statusFeedback.value = message
    }

    fun refreshPermissionsAndScan(force: Boolean = false) {
        mediaScanner.refreshPermissionsAndScanIfNeeded(force)
    }

    fun rescanLibrary() {
        mediaScanner.rescanLibrary()
    }

    fun toggleVideoViewMode() {
        viewModelScope.launch {
            val next = if (settings.value.videoViewMode == "grid") "list" else "grid"
            settingsRepository.updateVideoViewMode(next)
        }
    }

    fun updateSort(field: MediaSortField, order: SortOrder) {
        viewModelScope.launch {
            settingsRepository.updateDefaultSortField(field.id)
            settingsRepository.updateDefaultSortOrder(order.id)
        }
    }

    fun toggleFavoriteVideo(video: VideoItem) {
        viewModelScope.launch {
            val added = favoritesRepository.toggleFavorite(
                mediaUri = video.contentUri,
                mediaType = MediaType.VIDEO,
                title = video.title,
                subtitle = video.folderName,
                durationMs = video.durationMs,
            )
            _statusFeedback.value = if (added) "Added to favorites" else "Removed from favorites"
        }
    }

    fun toggleFavoriteAudio(audio: AudioItem) {
        viewModelScope.launch {
            val added = favoritesRepository.toggleFavorite(
                mediaUri = audio.contentUri,
                mediaType = MediaType.AUDIO,
                title = audio.title,
                subtitle = audio.artist,
                durationMs = audio.durationMs,
                albumArtUri = audio.albumArtUri,
            )
            _statusFeedback.value = if (added) "Added to favorites" else "Removed from favorites"
        }
    }

    fun toggleFavoriteGeneric(
        uri: String,
        mediaType: MediaType,
        title: String,
        subtitle: String,
        durationMs: Long,
        albumArtUri: String? = null,
    ) {
        viewModelScope.launch {
            val added = favoritesRepository.toggleFavorite(uri, mediaType, title, subtitle, durationMs, albumArtUri)
            _statusFeedback.value = if (added) "Added to favorites" else "Removed from favorites"
        }
    }

    fun addMultipleVideosToFavorites(videos: List<VideoItem>) {
        viewModelScope.launch {
            videos.forEach {
                favoritesRepository.addFavorite(it.contentUri, MediaType.VIDEO, it.title, it.folderName, it.durationMs)
            }
            _statusFeedback.value = "Added ${videos.size} video(s) to favorites"
        }
    }

    fun removeFromHistory(uri: String) {
        viewModelScope.launch {
            historyRepository.removeFromHistory(uri)
            _statusFeedback.value = "Removed from playback history"
        }
    }

    fun removeMultipleFromHistory(uris: List<String>) {
        viewModelScope.launch {
            uris.forEach { historyRepository.removeFromHistory(it) }
            _statusFeedback.value = "Removed ${uris.size} item(s) from history"
        }
    }

    fun createPlaylist(name: String, onCreated: ((Long) -> Unit)? = null) {
        viewModelScope.launch {
            val id = playlistManager.createPlaylist(name)
            _statusFeedback.value = "Playlist created"
            onCreated?.invoke(id)
        }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        viewModelScope.launch {
            playlistManager.renamePlaylist(playlistId, newName)
            _statusFeedback.value = "Playlist renamed"
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            playlistManager.deletePlaylist(playlistId)
            _statusFeedback.value = "Playlist deleted (media files preserved)"
        }
    }

    fun addVideosToPlaylist(playlistId: Long, items: List<VideoItem>) {
        viewModelScope.launch {
            var count = 0
            items.forEach {
                if (playlistManager.addVideoToPlaylist(playlistId, it)) count++
            }
            _statusFeedback.value = if (count > 0) "Added $count video(s) to playlist" else "Already in playlist"
        }
    }

    fun addAudiosToPlaylist(playlistId: Long, items: List<AudioItem>) {
        viewModelScope.launch {
            var count = 0
            items.forEach {
                if (playlistManager.addAudioToPlaylist(playlistId, it)) count++
            }
            _statusFeedback.value = if (count > 0) "Added $count track(s) to playlist" else "Already in playlist"
        }
    }

    fun removePlaylistItem(playlistId: Long, itemId: Long) {
        viewModelScope.launch {
            playlistManager.removeItem(playlistId, itemId)
        }
    }

    fun reorderPlaylistItem(playlistId: Long, fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            playlistManager.reorderItem(playlistId, fromIndex, toIndex)
        }
    }

    fun loadTechnicalInfoForVideo(video: VideoItem) {
        _isLoadingInfo.value = true
        viewModelScope.launch {
            _selectedMediaInfo.value = app.videoRepository.getTechnicalInfo(video)
            _isLoadingInfo.value = false
        }
    }

    fun loadTechnicalInfoForAudio(audio: AudioItem) {
        _isLoadingInfo.value = true
        viewModelScope.launch {
            _selectedMediaInfo.value = app.audioRepository.getTechnicalInfo(audio)
            _isLoadingInfo.value = false
        }
    }

    fun loadTechnicalInfoForUri(uri: String, title: String, sizeBytes: Long, mimeType: String) {
        _isLoadingInfo.value = true
        viewModelScope.launch {
            _selectedMediaInfo.value = mediaStoreRepository.extractTechnicalInfo(
                uriString = uri,
                title = title,
                fileName = title,
                folder = "External / SAF",
                sizeBytes = sizeBytes,
                durationMs = 0L,
                mimeType = mimeType,
            )
            _isLoadingInfo.value = false
        }
    }

    fun dismissMediaInfo() {
        _selectedMediaInfo.value = null
    }

    fun addSafFolder(treeUri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
        runCatching {
            app.contentResolver.takePersistableUriPermission(treeUri, flags)
        }
        viewModelScope.launch {
            val doc = DocumentFile.fromTreeUri(app, treeUri)
            val name = doc?.name ?: treeUri.lastPathSegment ?: "Folder"
            mediaScanner.addSafFolder(treeUri, name)
            _statusFeedback.value = "Added folder: $name"
        }
    }

    fun removeSafFolder(treeUri: String) {
        viewModelScope.launch {
            runCatching {
                app.contentResolver.releasePersistableUriPermission(
                    Uri.parse(treeUri),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            mediaScanner.removeSafFolder(treeUri)
            _statusFeedback.value = "Removed folder access"
        }
    }

    suspend fun listSafDirectory(uriString: String): List<SafFileEntry> = withContext(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return@withContext emptyList()
        val doc = DocumentFile.fromTreeUri(app, uri)
            ?: DocumentFile.fromSingleUri(app, uri)
            ?: return@withContext emptyList()
        if (!doc.canRead()) return@withContext emptyList()

        doc.listFiles()
            .map { child ->
                SafFileEntry(
                    uri = child.uri.toString(),
                    name = child.name ?: "Unnamed",
                    isDirectory = child.isDirectory,
                    mimeType = child.type ?: "*/*",
                    sizeBytes = child.length(),
                    lastModified = child.lastModified(),
                )
            }
            .sortedWith(compareByDescending<SafFileEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    fun playVideoList(list: List<VideoItem>, startIndex: Int, explicitPosMs: Long = -1L) {
        val entries = list.map {
            VideoQueueEntry(
                uri = it.contentUri,
                title = it.title,
                folderName = it.folderName,
                durationMs = it.durationMs,
            )
        }
        videoPlaybackManager.startPlayback(entries, startIndex, explicitPosMs)
    }

    fun playSingleVideoUri(uri: String, title: String, startPositionMs: Long = -1L) {
        videoPlaybackManager.startPlayback(
            entries = listOf(VideoQueueEntry(uri = uri, title = title)),
            startIndex = 0,
            explicitStartPosMs = startPositionMs,
        )
    }

    fun playPlaylist(playlist: PlaylistWithItems, shuffle: Boolean = false, onOpenVideo: () -> Unit, onOpenAudio: () -> Unit) {
        viewModelScope.launch {
            val ordered = playlist.orderedItems
            val accessible = playlistManager.filterAccessibleItems(ordered)
            if (accessible.isEmpty()) {
                _statusFeedback.value = "No accessible media files remain in this playlist."
                return@launch
            }
            if (accessible.size < ordered.size) {
                _statusFeedback.value = "${ordered.size - accessible.size} missing file(s) skipped"
            }

            val finalItems = if (shuffle) accessible.shuffled() else accessible
            val firstIsVideo = finalItems.first().mediaType == MediaType.VIDEO.name
            if (firstIsVideo) {
                val videoItems = finalItems.filter { it.mediaType == MediaType.VIDEO.name }
                val entries = videoItems.map {
                    VideoQueueEntry(uri = it.mediaUri, title = it.title, folderName = it.subtitle, durationMs = it.durationMs)
                }
                videoPlaybackManager.startPlayback(entries, 0)
                onOpenVideo()
            } else {
                val audioList = finalItems.filter { it.mediaType == MediaType.AUDIO.name }.map {
                    AudioItem(
                        id = it.mediaUri.hashCode().toLong(),
                        contentUri = it.mediaUri,
                        title = it.title,
                        artist = it.subtitle,
                        album = playlist.playlist.name,
                        albumId = -1L,
                        durationMs = it.durationMs,
                        sizeBytes = 0L,
                        mimeType = "audio/*",
                        dateAddedSec = 0L,
                        dateModifiedSec = 0L,
                        folderName = playlist.playlist.name,
                        relativePath = "",
                        fileName = it.title,
                        albumArtUri = it.albumArtUri,
                    )
                }
                playbackStateManager.playAudioQueue(audioList, 0)
                onOpenAudio()
            }
        }
    }

    fun sortVideos(list: List<VideoItem>, field: MediaSortField, order: SortOrder): List<VideoItem> {
        val comparator = when (field) {
            MediaSortField.NAME -> compareBy<VideoItem> { it.title.lowercase() }
            MediaSortField.DATE -> compareBy<VideoItem> { it.dateAddedSec }
            MediaSortField.DURATION -> compareBy<VideoItem> { it.durationMs }
            MediaSortField.SIZE -> compareBy<VideoItem> { it.sizeBytes }
        }
        return if (order == SortOrder.ASCENDING) list.sortedWith(comparator) else list.sortedWith(comparator.reversed())
    }

    fun sortAudios(list: List<AudioItem>, field: MediaSortField, order: SortOrder): List<AudioItem> {
        val comparator = when (field) {
            MediaSortField.NAME -> compareBy<AudioItem> { it.title.lowercase() }
            MediaSortField.DATE -> compareBy<AudioItem> { it.dateAddedSec }
            MediaSortField.DURATION -> compareBy<AudioItem> { it.durationMs }
            MediaSortField.SIZE -> compareBy<AudioItem> { it.sizeBytes }
        }
        return if (order == SortOrder.ASCENDING) list.sortedWith(comparator) else list.sortedWith(comparator.reversed())
    }

    fun groupVideosByFolder(list: List<VideoItem>): List<MediaFolderGroup> {
        return list.groupBy { it.folderName.ifBlank { "Internal Storage" } }
            .map { (folder, items) ->
                MediaFolderGroup(
                    name = folder,
                    path = items.firstOrNull()?.relativePath ?: folder,
                    itemCount = items.size,
                    totalDurationMs = items.sumOf { it.durationMs },
                    sampleUri = items.firstOrNull()?.contentUri,
                )
            }
            .sortedBy { it.name.lowercase() }
    }

    fun groupAudioByFolder(list: List<AudioItem>): List<MediaFolderGroup> {
        return list.groupBy { it.folderName.ifBlank { "Music" } }
            .map { (folder, items) ->
                MediaFolderGroup(
                    name = folder,
                    path = items.firstOrNull()?.relativePath ?: folder,
                    itemCount = items.size,
                    totalDurationMs = items.sumOf { it.durationMs },
                    sampleUri = items.firstOrNull()?.contentUri,
                )
            }
            .sortedBy { it.name.lowercase() }
    }

    // Settings mutations
    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { themeManager.setThemeMode(mode) }
    }

    fun setAccentPreset(preset: AccentPreset) {
        viewModelScope.launch { themeManager.setAccentPreset(preset) }
    }

    fun toggleHiddenFolder(folderName: String) {
        viewModelScope.launch {
            settingsRepository.toggleHiddenFolder(folderName)
            mediaScanner.rescanLibrary()
        }
    }
}
