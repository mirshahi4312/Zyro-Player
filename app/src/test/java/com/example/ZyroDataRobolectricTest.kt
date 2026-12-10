package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.db.ZyroDatabase
import com.example.data.preferences.SettingsRepository
import com.example.data.repository.FavoritesRepository
import com.example.data.repository.PlaybackHistoryRepository
import com.example.data.repository.PlaylistRepository
import com.example.domain.model.MediaType
import com.example.util.Formatters
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZyroDataRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: ZyroDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, ZyroDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `formatters validate stream urls and format durations accurately`() {
        assertEquals("0:45", Formatters.formatDuration(45_000L))
        assertEquals("1:05:09", Formatters.formatDuration(3_909_000L))
        assertEquals("2.0 MB", Formatters.formatFileSize(2L * 1024L * 1024L))
        assertTrue(Formatters.isValidMediaStreamUrl("https://cdn.example.com/video/master.m3u8"))
        assertTrue(Formatters.isValidMediaStreamUrl("http://192.168.1.50/movie.mp4"))
        assertFalse(Formatters.isValidMediaStreamUrl("ftp://example.com/file.mp4"))
        assertFalse(Formatters.isValidMediaStreamUrl("not a url"))
    }

    @Test
    fun `room playlist crud reorder and favorites persist correctly`() = runBlocking {
        val playlistRepo = PlaylistRepository(db.playlistDao())
        val favRepo = FavoritesRepository(db.favoriteDao())

        val pid = playlistRepo.createPlaylist("Gaming Clips")
        playlistRepo.addMediaToPlaylist(pid, "content://media/video/1", MediaType.VIDEO, "Clip A", "Movies", 12_000L)
        playlistRepo.addMediaToPlaylist(pid, "content://media/video/2", MediaType.VIDEO, "Clip B", "Movies", 18_000L)

        var current = playlistRepo.observePlaylist(pid).first()!!
        assertEquals("Gaming Clips", current.playlist.name)
        assertEquals(listOf("Clip A", "Clip B"), current.orderedItems.map { it.title })

        playlistRepo.reorderPlaylistItems(pid, 0, 1)
        current = playlistRepo.observePlaylist(pid).first()!!
        assertEquals(listOf("Clip B", "Clip A"), current.orderedItems.map { it.title })

        playlistRepo.renamePlaylist(pid, "Best Clips")
        current = playlistRepo.observePlaylist(pid).first()!!
        assertEquals("Best Clips", current.playlist.name)

        val addedFav = favRepo.toggleFavorite("content://media/audio/9", MediaType.AUDIO, "Track 9", "Artist X", 180_000L)
        assertTrue(addedFav)
        assertTrue(favRepo.isFavorite("content://media/audio/9"))

        playlistRepo.deletePlaylist(pid)
        assertEquals(0, playlistRepo.playlists.first().size)
    }

    @Test
    fun `playback history and bookmarks record and resume position`() = runBlocking {
        val historyRepo = PlaybackHistoryRepository(db.playbackHistoryDao(), db.videoBookmarkDao())

        historyRepo.recordPlayback("content://media/video/77", MediaType.VIDEO, "Match Replay", "Recordings", 42_000L, 120_000L)
        val cw = historyRepo.continueWatching.first()
        assertEquals(1, cw.size)
        assertEquals(42_000L, cw.first().lastPositionMs)

        historyRepo.addBookmark("content://media/video/77", 45_000L, "Clutch moment")
        val bookmarks = historyRepo.observeBookmarks("content://media/video/77").first()
        assertEquals(1, bookmarks.size)
        assertEquals("Clutch moment", bookmarks.first().label)
    }

    @Test
    fun `datastore settings persist theme and playback preferences`() = runBlocking {
        val settingsRepo = SettingsRepository(context)
        settingsRepo.updateThemeMode("light")
        settingsRepo.updateDefaultVideoSpeed(1.5f)
        settingsRepo.updateDefaultScreenSize("zoom")

        val loaded = settingsRepo.settingsFlow.first()
        assertEquals("light", loaded.themeMode)
        assertEquals(1.5f, loaded.defaultVideoSpeed, 0.001f)
        assertEquals("zoom", loaded.defaultScreenSize)
    }
}
