package com.example

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import com.example.domain.model.AudioItem
import com.example.domain.model.MediaType
import com.example.player.AudioPlaybackService
import com.example.ui.navigation.AppNavigation
import com.example.ui.theme.ZyroPlayerTheme
import com.example.ui.viewmodel.ZyroViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZyroUiRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `app navigation renders all five tabs and displays creator credits in settings`() {
        val app = ApplicationProvider.getApplicationContext<ZyroApplication>()
        val viewModel = ZyroViewModel(app)

        composeRule.setContent {
            ZyroPlayerTheme {
                AppNavigation(
                    viewModel = viewModel,
                    isInPipMode = false,
                    onRequestMediaPermissions = {},
                    onOpenAppSettings = {},
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_video").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_music").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("music_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_browse").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("browse_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_screen").performScrollToNode(hasText("EXE.ZYRON · EXE.SHAHID"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("EXE.ZYRON · EXE.SHAHID").assertIsDisplayed()
        composeRule.onNodeWithText("@xtshahid").assertIsDisplayed()
    }

    @Test
    fun `audio playback service handles track transitions without wrong-thread crashes`() {
        runBlocking {
            val app = ApplicationProvider.getApplicationContext<ZyroApplication>()
            val tempWav = createSilentWavFile(app.cacheDir, "test_track.wav")

            val controller = Robolectric.buildService(AudioPlaybackService::class.java).create()
            val service = controller.get()
            val binder = service.onBind(
                Intent("androidx.media3.session.MediaSessionService").setComponent(
                    ComponentName(app, AudioPlaybackService::class.java),
                ),
            )
            assertNotNull(binder)
            Shadows.shadowOf(app).setComponentNameAndServiceForBindService(
                ComponentName(app, AudioPlaybackService::class.java),
                binder,
            )

            val uri = Uri.fromFile(tempWav).toString()
            val manager = app.playbackStateManager
            manager.connect()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            manager.playAudioQueue(listOf(sampleAudioItem(uri, "Test Song")), 0)
            repeat(8) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(80L)
            }

            val history = app.historyRepository.audioHistory.first()
            assertTrue(history.any { it.mediaUri == uri && it.title == "Test Song" })

            manager.disconnect()
            controller.destroy()
            tempWav.delete()
        }
    }

    @Test
    fun `playback state manager rejects invalid or missing audio uris gracefully without crashing`() {
        runBlocking {
        val app = ApplicationProvider.getApplicationContext<ZyroApplication>()
        val manager = app.playbackStateManager

        val invalidItem = sampleAudioItem("ftp://invalid-host/song.mp3", "Invalid Scheme")
        manager.playAudioQueue(listOf(invalidItem), 0)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        delay(100L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(manager.uiState.value.errorMessage)

        val missingFile = File(app.cacheDir, "does_not_exist_12345.mp3")
        val missingItem = sampleAudioItem(Uri.fromFile(missingFile).toString(), "Missing Song")
        manager.playAudioQueue(listOf(missingItem), 0)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        delay(100L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals("Audio file is missing, moved, or no longer accessible.", manager.uiState.value.errorMessage)
        manager.clearError()
        }
    }

    @Test
    fun `playback state manager queues valid local audio and isolates seek progress updates`() {
        runBlocking {
        val app = ApplicationProvider.getApplicationContext<ZyroApplication>()
        val wav1 = createSilentWavFile(app.cacheDir, "song_one.wav")
        val wav2 = createSilentWavFile(app.cacheDir, "song_two.wav")

        val serviceController = Robolectric.buildService(AudioPlaybackService::class.java).create()
        val service = serviceController.get()
        val binder = service.onBind(
            Intent("androidx.media3.session.MediaSessionService").setComponent(
                ComponentName(app, AudioPlaybackService::class.java),
            ),
        )
        Shadows.shadowOf(app).setComponentNameAndServiceForBindService(
            ComponentName(app, AudioPlaybackService::class.java),
            binder,
        )

        val manager = app.playbackStateManager
        manager.connect()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val tracks = listOf(
            sampleAudioItem(Uri.fromFile(wav1).toString(), "Song One"),
            sampleAudioItem(Uri.fromFile(wav2).toString(), "Song Two"),
        )
        manager.playAudioQueue(tracks, 0)
        repeat(6) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            delay(80L)
        }

        val state = manager.uiState.value
        assertEquals(2, state.queue.size)
        assertEquals("Song One", state.currentItem?.title)
        assertEquals(null, state.errorMessage)

        manager.seekTo(500L)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(manager.progressState.value.positionMs >= 0L)

        manager.toggleShuffle()
        manager.cycleRepeatMode()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(manager.uiState.value.repeatMode != Player.REPEAT_MODE_OFF || manager.uiState.value.shuffleEnabled)

        manager.disconnect()
        serviceController.destroy()
        wav1.delete()
        wav2.delete()
        }
    }

    @Test
    fun `service-backed music sleep timer supports start reset cancel and pauses playback even when ui disconnects`() {
        runBlocking {
            val app = ApplicationProvider.getApplicationContext<ZyroApplication>()
            val wav = createSilentWavFile(app.cacheDir, "sleep_track.wav")

            val serviceController = Robolectric.buildService(AudioPlaybackService::class.java).create()
            val service = serviceController.get()
            val binder = service.onBind(
                Intent("androidx.media3.session.MediaSessionService").setComponent(
                    ComponentName(app, AudioPlaybackService::class.java),
                ),
            )
            Shadows.shadowOf(app).setComponentNameAndServiceForBindService(
                ComponentName(app, AudioPlaybackService::class.java),
                binder,
            )

            val manager = app.playbackStateManager
            manager.connect()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            val track = sampleAudioItem(Uri.fromFile(wav).toString(), "Sleep Song")
            manager.playAudioQueue(listOf(track), 0)
            repeat(5) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(60L)
            }

            // Start 5m preset, verify state, reset, then cancel
            manager.startSleepTimerDuration(5 * 60_000L)
            repeat(4) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(50L)
            }
            assertNotNull(manager.uiState.value.sleepTimerRemainingMs)
            assertEquals(5 * 60_000L, manager.uiState.value.sleepTimerDurationMs)

            manager.resetSleepTimer()
            repeat(3) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(50L)
            }
            assertNotNull(manager.uiState.value.sleepTimerRemainingMs)

            manager.cancelSleepTimer()
            repeat(3) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(50L)
            }
            assertNull(manager.uiState.value.sleepTimerRemainingMs)

            // Start short countdown, simulate UI leaving/screen lock via disconnect(), and verify service expires and pauses
            manager.startSleepTimerDuration(200L)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50L))
            manager.disconnect()
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(350L))
            delay(50L)
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            manager.connect()
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50L))
            delay(50L)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertNull(manager.uiState.value.sleepTimerRemainingMs)
            assertFalse(manager.uiState.value.isPlaying)
            assertTrue(manager.uiState.value.sleepTimerCompleted)

            manager.disconnect()
            serviceController.destroy()
            wav.delete()
        }
    }

    @Test
    fun `safe file deletion cancels cleanly and on confirmation removes file db entries and playback queue item`() {
        runBlocking {
            val app = ApplicationProvider.getApplicationContext<ZyroApplication>()
            val viewModel = ZyroViewModel(app)
            val wav1 = createSilentWavFile(app.cacheDir, "delete_me.wav")
            val wav2 = createSilentWavFile(app.cacheDir, "keep_me.wav")
            val uri1 = Uri.fromFile(wav1).toString()
            val uri2 = Uri.fromFile(wav2).toString()
            val item1 = sampleAudioItem(uri1, "Delete Me")
            val item2 = sampleAudioItem(uri2, "Keep Me")

            val serviceController = Robolectric.buildService(AudioPlaybackService::class.java).create()
            val service = serviceController.get()
            val binder = service.onBind(
                Intent("androidx.media3.session.MediaSessionService").setComponent(
                    ComponentName(app, AudioPlaybackService::class.java),
                ),
            )
            Shadows.shadowOf(app).setComponentNameAndServiceForBindService(
                ComponentName(app, AudioPlaybackService::class.java),
                binder,
            )

            app.playbackStateManager.connect()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            app.playbackStateManager.playAudioQueue(listOf(item1, item2), 0)
            repeat(5) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(60L)
            }

            app.favoritesRepository.addFavorite(uri1, MediaType.AUDIO, "Delete Me", "Artist", 1000L)
            app.historyRepository.recordPlayback(uri1, MediaType.AUDIO, "Delete Me", "Artist", 100L, 1000L)
            val pid = app.playlistManager.createPlaylist("Cleanup Test")
            app.playlistManager.addAudioToPlaylist(pid, item1)
            app.playlistManager.addAudioToPlaylist(pid, item2)

            // 1. Request and cancel -> nothing changes
            viewModel.requestDeleteAudio(item1)
            assertNotNull(viewModel.pendingDeleteRequest.value)
            viewModel.cancelDeletePrompt()
            assertNull(viewModel.pendingDeleteRequest.value)
            assertTrue(wav1.exists())
            assertTrue(app.favoritesRepository.isFavorite(uri1))
            assertEquals(2, app.playbackStateManager.uiState.value.queue.size)

            // 2. Request and confirm -> file, favorites, playlist item, history, and queue entry are deleted
            viewModel.requestDeleteAudio(item1)
            viewModel.confirmDeleteFromDialog()
            repeat(10) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                delay(70L)
            }

            assertFalse(wav1.exists())
            assertTrue(wav2.exists())
            assertFalse(app.favoritesRepository.isFavorite(uri1))
            assertNull(app.historyRepository.getHistory(uri1))
            val pl = app.playlistManager.observePlaylist(pid).first()!!
            assertEquals(listOf(uri2), pl.orderedItems.map { it.mediaUri })
            assertEquals(listOf(uri2), app.playbackStateManager.uiState.value.queue.map { it.contentUri })

            app.playbackStateManager.disconnect()
            serviceController.destroy()
            wav2.delete()
        }
    }

    private fun sampleAudioItem(uri: String, title: String) = AudioItem(
        id = uri.hashCode().toLong(),
        contentUri = uri,
        title = title,
        artist = "Artist",
        album = "Album",
        albumId = -1L,
        durationMs = 1000L,
        sizeBytes = 4096L,
        mimeType = "audio/wav",
        dateAddedSec = 100L,
        dateModifiedSec = 100L,
        folderName = "Music",
        relativePath = "Music/",
        fileName = "$title.wav",
        albumArtUri = null,
    )

    private fun createSilentWavFile(dir: File, name: String): File {
        val file = File(dir, name)
        val sampleRate = 8000
        val numSamples = sampleRate / 2
        val dataSize = numSamples * 2
        val totalSize = 36 + dataSize
        FileOutputStream(file).use { out ->
            out.write("RIFF".toByteArray())
            out.write(intLe(totalSize))
            out.write("WAVE".toByteArray())
            out.write("fmt ".toByteArray())
            out.write(intLe(16))
            out.write(shortLe(1))
            out.write(shortLe(1))
            out.write(intLe(sampleRate))
            out.write(intLe(sampleRate * 2))
            out.write(shortLe(2))
            out.write(shortLe(16))
            out.write("data".toByteArray())
            out.write(intLe(dataSize))
            out.write(ByteArray(dataSize))
        }
        return file
    }

    private fun intLe(v: Int) = byteArrayOf(
        (v and 0xff).toByte(),
        ((v ushr 8) and 0xff).toByte(),
        ((v ushr 16) and 0xff).toByte(),
        ((v ushr 24) and 0xff).toByte(),
    )

    private fun shortLe(v: Int) = byteArrayOf(
        (v and 0xff).toByte(),
        ((v ushr 8) and 0xff).toByte(),
    )
}
