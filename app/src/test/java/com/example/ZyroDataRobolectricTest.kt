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
import com.example.player.SleepTimerLogic
import com.example.player.VideoGestureMath
import com.example.player.VideoGestureMode
import com.example.player.VideoSeekHelper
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

    @Test
    fun `video seek helper preserves mid-stream seeks and guards against end-of-stream resets`() {
        val duration = 300_000L // 5 minutes
        assertEquals(120_000L, VideoSeekHelper.clampSeekTarget(120_000L, duration))
        assertEquals(240_000L, VideoSeekHelper.clampSeekTarget(240_000L, duration))
        assertEquals(0L, VideoSeekHelper.clampSeekTarget(-5_000L, duration))
        assertEquals(duration - VideoSeekHelper.END_GUARD_MS, VideoSeekHelper.clampSeekTarget(duration, duration))
        assertEquals(95_000L, VideoSeekHelper.clampSeekTarget(95_000L, 0L))
        assertEquals(180_000L, VideoSeekHelper.resolveDurationMs(0L, 180_000L))
        assertEquals(210_000L, VideoSeekHelper.resolveDurationMs(210_000L, 180_000L))
    }

    @Test
    fun `video gesture math classifies zones accurately and clamps volume and brightness`() {
        val width = 1080f
        val slop = 24f
        assertEquals(
            VideoGestureMode.LEFT_BRIGHTNESS,
            VideoGestureMath.classifyDragMode(200f, width, 5f, -60f, slop),
        )
        assertEquals(
            VideoGestureMode.RIGHT_VOLUME,
            VideoGestureMath.classifyDragMode(850f, width, 4f, -60f, slop),
        )
        assertEquals(
            VideoGestureMode.HORIZONTAL_SEEK,
            VideoGestureMath.classifyDragMode(850f, width, 80f, 10f, slop),
        )
        assertEquals(
            VideoGestureMode.NONE,
            VideoGestureMath.classifyDragMode(200f, width, 5f, 8f, slop),
        )

        val volUp = VideoGestureMath.applyVolumeDragDelta(7f, -400f, 400f, minVolume = 0, maxVolume = 15)
        assertEquals(15, volUp.streamStep)
        assertEquals(100, volUp.percentage)

        val volDown = VideoGestureMath.applyVolumeDragDelta(3f, 400f, 400f, minVolume = 0, maxVolume = 15)
        assertEquals(0, volDown.streamStep)
        assertEquals(0, volDown.percentage)

        val brightUp = VideoGestureMath.applyBrightnessDragDelta(0.4f, -500f, 500f)
        assertEquals(1.0f, brightUp.windowBrightness, 0.001f)
        assertEquals(100, brightUp.percentage)

        val brightDown = VideoGestureMath.applyBrightnessDragDelta(0.2f, 500f, 500f)
        assertEquals(VideoGestureMath.MIN_WINDOW_BRIGHTNESS, brightDown.windowBrightness, 0.001f)
        assertEquals(0, brightDown.percentage)
    }

    @Test
    fun `sleep timer logic computes custom duration, persists deadlines, and guards clock skew`() {
        runBlocking {
            assertEquals(4_500_000L, SleepTimerLogic.customDurationMs(hours = 1, minutes = 15))
            assertEquals(300_000L, SleepTimerLogic.customDurationMs(hours = 0, minutes = 5))

            val nowWall = 1_000_000L
            assertEquals(
                60_000L,
                SleepTimerLogic.resolveRestoredRemainingMs(
                    wallDeadlineMs = nowWall + 60_000L,
                    configuredDurationMs = 300_000L,
                    nowWallMs = nowWall,
                ),
            )
            // Backward wall-clock jump should clamp to configuredDurationMs
            assertEquals(
                300_000L,
                SleepTimerLogic.resolveRestoredRemainingMs(
                    wallDeadlineMs = nowWall + 9_000_000L,
                    configuredDurationMs = 300_000L,
                    nowWallMs = nowWall,
                ),
            )
            // Expired timer
            assertEquals(
                0L,
                SleepTimerLogic.resolveRestoredRemainingMs(
                    wallDeadlineMs = nowWall - 1_000L,
                    configuredDurationMs = 300_000L,
                    nowWallMs = nowWall,
                ),
            )

            val settingsRepo = SettingsRepository(context)
            settingsRepo.saveSleepTimer(wallDeadlineMs = 999_999L, durationMs = 600_000L)
            var loaded = settingsRepo.settingsFlow.first()
            assertEquals(999_999L, loaded.sleepTimerWallDeadlineMs)
            assertEquals(600_000L, loaded.sleepTimerDurationMs)

            settingsRepo.clearSleepTimer()
            loaded = settingsRepo.settingsFlow.first()
            assertEquals(0L, loaded.sleepTimerWallDeadlineMs)
            assertEquals(0L, loaded.sleepTimerDurationMs)
        }
    }

    @Test
    fun `removing deleted media uri from playlists reindexes remaining items cleanly`() {
        runBlocking {
            val playlistRepo = PlaylistRepository(db.playlistDao())
            val pid = playlistRepo.createPlaylist("Mix")
            playlistRepo.addMediaToPlaylist(pid, "file:///a.mp3", MediaType.AUDIO, "A", "Artist", 10_000L)
            playlistRepo.addMediaToPlaylist(pid, "file:///b.mp3", MediaType.AUDIO, "B", "Artist", 10_000L)
            playlistRepo.addMediaToPlaylist(pid, "file:///c.mp3", MediaType.AUDIO, "C", "Artist", 10_000L)

            playlistRepo.removeMediaUriFromAllPlaylists("file:///b.mp3")
            val updated = playlistRepo.observePlaylist(pid).first()!!
            assertEquals(listOf("A", "C"), updated.orderedItems.map { it.title })
            assertEquals(listOf(0, 1), updated.orderedItems.map { it.positionIndex })
        }
    }
}
