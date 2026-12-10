package com.example

import android.app.Application
import com.example.data.local.db.ZyroDatabase
import com.example.data.preferences.SettingsRepository
import com.example.data.repository.AudioRepository
import com.example.data.repository.FavoritesRepository
import com.example.data.repository.MediaRepository
import com.example.data.repository.MediaScanner
import com.example.data.repository.MediaStoreRepository
import com.example.data.repository.PlaybackHistoryRepository
import com.example.data.repository.PlaylistManager
import com.example.data.repository.PlaylistRepository
import com.example.data.repository.VideoRepository
import com.example.player.AudioEqualizerController
import com.example.player.PlaybackStateManager
import com.example.player.VideoPlaybackManager
import com.example.ui.theme.ThemeManager

class ZyroApplication : Application() {

    lateinit var database: ZyroDatabase
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var themeManager: ThemeManager
        private set
    lateinit var mediaStoreRepository: MediaStoreRepository
        private set
    lateinit var mediaScanner: MediaScanner
        private set
    lateinit var favoritesRepository: FavoritesRepository
        private set
    lateinit var historyRepository: PlaybackHistoryRepository
        private set
    lateinit var playlistRepository: PlaylistRepository
        private set
    lateinit var playlistManager: PlaylistManager
        private set
    lateinit var videoRepository: VideoRepository
        private set
    lateinit var audioRepository: AudioRepository
        private set
    lateinit var mediaRepository: MediaRepository
        private set
    lateinit var equalizerController: AudioEqualizerController
        private set
    lateinit var playbackStateManager: PlaybackStateManager
        private set
    lateinit var videoPlaybackManager: VideoPlaybackManager
        private set

    override fun onCreate() {
        super.onCreate()
        database = ZyroDatabase.getInstance(this)
        settingsRepository = SettingsRepository(this)
        themeManager = ThemeManager(settingsRepository)
        mediaStoreRepository = MediaStoreRepository(this)
        mediaScanner = MediaScanner(
            context = this,
            mediaStoreRepository = mediaStoreRepository,
            safFolderDao = database.safFolderDao(),
            settingsRepository = settingsRepository,
        )
        favoritesRepository = FavoritesRepository(database.favoriteDao())
        historyRepository = PlaybackHistoryRepository(
            historyDao = database.playbackHistoryDao(),
            bookmarkDao = database.videoBookmarkDao(),
        )
        playlistRepository = PlaylistRepository(database.playlistDao())
        playlistManager = PlaylistManager(playlistRepository, mediaStoreRepository)
        videoRepository = VideoRepository(mediaScanner, favoritesRepository, historyRepository, mediaStoreRepository)
        audioRepository = AudioRepository(mediaScanner, favoritesRepository, historyRepository, mediaStoreRepository)
        mediaRepository = MediaRepository(
            mediaScanner = mediaScanner,
            videoRepository = videoRepository,
            audioRepository = audioRepository,
            playlistManager = playlistManager,
            favoritesRepository = favoritesRepository,
            historyRepository = historyRepository,
            mediaStoreRepository = mediaStoreRepository,
            safFolderDao = database.safFolderDao(),
        )
        equalizerController = AudioEqualizerController()
        playbackStateManager = PlaybackStateManager(
            context = this,
            savedQueueDao = database.savedQueueDao(),
            settingsRepository = settingsRepository,
            historyRepository = historyRepository,
            mediaStoreRepository = mediaStoreRepository,
            equalizerController = equalizerController,
        )
        videoPlaybackManager = VideoPlaybackManager(
            context = this,
            settingsRepository = settingsRepository,
            historyRepository = historyRepository,
            externalSubtitleDao = database.externalSubtitleDao(),
            mediaStoreRepository = mediaStoreRepository,
            audioPlaybackStateManager = playbackStateManager,
        )
    }
}
