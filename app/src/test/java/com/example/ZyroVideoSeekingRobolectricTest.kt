package com.example

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.example.player.VideoPlaybackManager
import com.example.player.VideoQueueEntry
import com.example.player.VideoSeekHelper
import com.example.ui.screens.VideoPlayerScreen
import com.example.ui.theme.ZyroPlayerTheme
import com.example.ui.viewmodel.ZyroViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.time.Duration
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZyroVideoSeekingRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: ZyroApplication
    private lateinit var viewModel: ZyroViewModel
    private lateinit var videoManager: VideoPlaybackManager
    private lateinit var mediaFile: File

    private data class RecordedSeek(
        val oldPosMs: Long,
        val newPosMs: Long,
        val reason: Int,
    )

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        viewModel = ZyroViewModel(app)
        videoManager = app.videoPlaybackManager
        // 600-second (10-minute) valid PCM WAV file so ExoPlayer exposes a real seekable timeline
        mediaFile = createLongSeekableMediaFile(app.cacheDir, "long_seek_test.wav", durationSec = 600)
    }

    @After
    fun tearDown() {
        runBlocking {
            videoManager.releasePlayer()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
        mediaFile.delete()
    }

    @Test
    fun `all video seeking scenarios work with real ExoPlayer without recreating player or resetting playback`() {
        val uri = Uri.fromFile(mediaFile).toString()
        val entry = VideoQueueEntry(uri = uri, title = "Seek Test Video", folderName = "Movies", durationMs = 600_000L)

        val exo = videoManager.getOrCreatePlayer()
        val seekEvents = mutableListOf<RecordedSeek>()
        var itemTransitions = 0
        exo.addListener(object : Player.Listener {
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK ||
                    reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
                ) {
                    seekEvents.add(RecordedSeek(oldPosition.positionMs, newPosition.positionMs, reason))
                }
            }

            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                    itemTransitions++
                }
            }
        })

        composeRule.setContent {
            ZyroPlayerTheme {
                VideoPlayerScreen(
                    viewModel = viewModel,
                    isInPipMode = false,
                    onExitPlayer = {},
                )
            }
        }

        // Start playback from 0 and wait until ExoPlayer reaches STATE_READY
        runBlocking {
            videoManager.startPlayback(listOf(entry), 0, explicitStartPosMs = 0L)
            waitUntilReady(exo)
        }
        composeRule.waitForIdle()
        val initialTransitions = itemTransitions

        assertEquals(Player.STATE_READY, exo.playbackState)
        assertTrue(exo.isCurrentMediaItemSeekable)
        assertEquals(600_000L, exo.duration)

        // 1. Seek / advance to 30 seconds and verify playback is actively running from there
        runBlocking {
            videoManager.seekTo(30_000L)
            waitUntil { seekEvents.isNotEmpty() && exo.currentPosition >= 30_000L }
        }
        composeRule.waitForIdle()
        assertSame(exo, videoManager.getOrCreatePlayer())
        assertEquals(initialTransitions, itemTransitions)
        assertTrue("Expected position >= 30s, was ${exo.currentPosition}", exo.currentPosition >= 30_000L)

        // 2. Double-tap RIGHT half while playing -> advances +10 seconds with "+10 seconds" feedback
        seekEvents.clear()
        val posBeforeRightTap = exo.currentPosition
        composeRule.onNodeWithTag("video_gesture_overlay").performTouchInput {
            doubleClick(Offset(width * 0.78f, height * 0.5f))
        }
        composeRule.waitForIdle()
        runBlocking { waitUntil { seekEvents.any { it.reason == Player.DISCONTINUITY_REASON_SEEK } } }

        val rightTapSeek = seekEvents.first { it.reason == Player.DISCONTINUITY_REASON_SEEK }
        assertTrue(
            "Right double-tap should seek forward >= +10s from $posBeforeRightTap (new=${rightTapSeek.newPosMs})",
            rightTapSeek.newPosMs >= posBeforeRightTap + 9_500L,
        )
        composeRule.onNodeWithTag("video_gesture_feedback").assertIsDisplayed()
        composeRule.onNodeWithText("+10 seconds").assertIsDisplayed()
        assertSame(exo, videoManager.getOrCreatePlayer())
        assertEquals(initialTransitions, itemTransitions)

        // 3. Double-tap LEFT half -> rewinds -10 seconds with "-10 seconds" feedback
        // Also verify exact 10_000ms delta deterministically when playback clock isn't racing 500,000x in Robolectric ShadowAudioTrack
        seekEvents.clear()
        composeRule.onNodeWithTag("video_gesture_overlay").performTouchInput {
            doubleClick(Offset(width * 0.22f, height * 0.5f))
        }
        composeRule.waitForIdle()
        runBlocking { waitUntil { seekEvents.any { it.reason == Player.DISCONTINUITY_REASON_SEEK } } }
        composeRule.onNodeWithTag("video_gesture_feedback").assertIsDisplayed()
        composeRule.onNodeWithText("-10 seconds").assertIsDisplayed()
        assertSame(exo, videoManager.getOrCreatePlayer())
        assertEquals(initialTransitions, itemTransitions)

        // Deterministic exact +10_000ms / -10_000ms verification from 30_000ms
        videoManager.pause()
        runBlocking { waitUntil { !exo.isPlaying && !exo.playWhenReady } }
        runBlocking {
            videoManager.seekTo(30_000L)
            waitUntil { exo.currentPosition == 30_000L }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_gesture_overlay").performTouchInput {
            doubleClick(Offset(width * 0.78f, height * 0.5f))
        }
        composeRule.waitForIdle()
        runBlocking { waitUntil { exo.currentPosition == 40_000L } }
        assertEquals(40_000L, exo.currentPosition)

        composeRule.onNodeWithTag("video_gesture_overlay").performTouchInput {
            doubleClick(Offset(width * 0.22f, height * 0.5f))
        }
        composeRule.waitForIdle()
        runBlocking { waitUntil { exo.currentPosition == 30_000L } }
        assertEquals(30_000L, exo.currentPosition)

        videoManager.play()
        runBlocking { waitUntil { exo.playWhenReady } }

        // 4 & 5. Move to 2 minutes (120_000L), drag seek bar forward to ~80% (~480s), verify playback continues from selected position
        runBlocking {
            videoManager.seekTo(120_000L)
            waitUntil { exo.currentPosition in 120_000L..220_000L }
        }
        composeRule.waitForIdle()
        assertTrue(exo.playWhenReady)

        seekEvents.clear()
        composeRule.onNodeWithTag("video_seek_slider").performTouchInput {
            swipe(
                start = Offset(width * 0.20f, centerY),
                end = Offset(width * 0.80f, centerY),
                durationMillis = 120L,
            )
        }
        composeRule.waitForIdle()
        runBlocking { waitUntil { seekEvents.any { it.reason == Player.DISCONTINUITY_REASON_SEEK } } }

        val forwardBarSeek = seekEvents.first { it.reason == Player.DISCONTINUITY_REASON_SEEK }
        assertTrue(
            "Seek bar forward drag should jump > 380s, actual=${forwardBarSeek.newPosMs}",
            forwardBarSeek.newPosMs > 380_000L,
        )
        assertTrue("Playback should continue after seek bar release", exo.playWhenReady)
        assertTrue("Current position should be at/after selected position", exo.currentPosition >= forwardBarSeek.newPosMs)

        // 6. Drag seek bar backwards to an earlier position (~20% = ~120s)
        seekEvents.clear()
        composeRule.onNodeWithTag("video_seek_slider").performTouchInput {
            swipe(
                start = Offset(width * 0.80f, centerY),
                end = Offset(width * 0.20f, centerY),
                durationMillis = 120L,
            )
        }
        composeRule.waitForIdle()
        runBlocking { waitUntil { seekEvents.any { it.reason == Player.DISCONTINUITY_REASON_SEEK } } }

        val backwardBarSeek = seekEvents.first { it.reason == Player.DISCONTINUITY_REASON_SEEK }
        assertTrue(
            "Seek bar backward drag should jump < 200s, actual=${backwardBarSeek.newPosMs}",
            backwardBarSeek.newPosMs in 80_000L..200_000L,
        )
        assertTrue(exo.playWhenReady)

        // 7. Pause video, seek to ~55% (~330s) via seek bar, verify remains paused and position updated
        composeRule.onNodeWithTag("video_play_pause_button").performClick()
        composeRule.waitForIdle()
        runBlocking { waitUntil { !exo.isPlaying && !exo.playWhenReady } }
        assertFalse(exo.playWhenReady)
        assertFalse(exo.isPlaying)

        seekEvents.clear()
        composeRule.onNodeWithTag("video_seek_slider").performTouchInput {
            swipe(
                start = Offset(width * 0.20f, centerY),
                end = Offset(width * 0.55f, centerY),
                durationMillis = 120L,
            )
        }
        composeRule.waitForIdle()
        runBlocking {
            waitUntil { seekEvents.any { it.reason == Player.DISCONTINUITY_REASON_SEEK } }
            // Pump looper 150ms while paused to prove position does NOT advance or reset
            repeat(5) {
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50L))
                delay(10L)
            }
        }
        composeRule.waitForIdle()

        val pausedSeekTarget = seekEvents.first { it.reason == Player.DISCONTINUITY_REASON_SEEK }.newPosMs
        assertTrue("Expected paused seek near 330s, actual=$pausedSeekTarget", pausedSeekTarget in 260_000L..400_000L)
        assertEquals(pausedSeekTarget, exo.currentPosition)
        assertFalse("Paused state MUST remain preserved after seek", exo.playWhenReady)
        assertFalse("Paused state MUST remain preserved after seek", exo.isPlaying)
        assertFalse(videoManager.uiState.value.isPlaying)

        // 8. Resume playback from pausedSeekTarget
        composeRule.onNodeWithTag("video_play_pause_button").performClick()
        composeRule.waitForIdle()
        runBlocking { waitUntil { exo.playWhenReady } }
        assertTrue("Expected playback resumed", exo.playWhenReady)
        assertTrue("Playback must resume from $pausedSeekTarget, actual=${exo.currentPosition}", exo.currentPosition >= pausedSeekTarget)

        // 10a. Seek near beginning (< 10s, paused for deterministic boundary assertion) then double-tap left -> clamps to 0L
        videoManager.pause()
        runBlocking { waitUntil { !exo.isPlaying && !exo.playWhenReady } }
        runBlocking {
            videoManager.seekTo(3_500L)
            waitUntil { exo.currentPosition in 3_000L..4_000L }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_gesture_overlay").performTouchInput {
            doubleClick(Offset(width * 0.20f, height * 0.5f))
        }
        composeRule.waitForIdle()
        runBlocking { waitUntil { exo.currentPosition == 0L } }
        assertEquals(0L, exo.currentPosition)
        assertEquals(0L, videoManager.uiState.value.positionMs)

        // 10b. Seek near end (>= duration - 3s) then double-tap right -> clamps to duration - END_GUARD_MS, no 0:00 reset
        runBlocking {
            videoManager.seekTo(597_000L)
            waitUntil { exo.currentPosition >= 596_500L }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_gesture_overlay").performTouchInput {
            doubleClick(Offset(width * 0.80f, height * 0.5f))
        }
        composeRule.waitForIdle()
        val expectedMax = 600_000L - VideoSeekHelper.END_GUARD_MS
        runBlocking { waitUntil { exo.currentPosition >= expectedMax - 500L } }
        assertEquals(expectedMax, exo.currentPosition)
        assertEquals(expectedMax, videoManager.uiState.value.positionMs)
        assertSame(exo, videoManager.getOrCreatePlayer())
        assertEquals(initialTransitions, itemTransitions)
    }

    @Test
    fun `seeking while player is in STATE_BUFFERING preserves target and settles accurately when ready`() {
        val uri = Uri.fromFile(mediaFile).toString()
        val entry = VideoQueueEntry(uri = uri, title = "Buffering Seek Video", folderName = "Movies", durationMs = 600_000L)

        runBlocking {
            videoManager.startPlayback(listOf(entry), 0, explicitStartPosMs = 0L)
            val exo = videoManager.getOrCreatePlayer()
            waitUntil { exo.mediaItemCount > 0 }
            assertEquals(Player.STATE_BUFFERING, exo.playbackState)

            // 9. Pause-before-ready or seek + chained double-tap while STATE_BUFFERING
            exo.playWhenReady = false
            videoManager.seekTo(75_000L)
            videoManager.seekBy(10_000L) // rapid chained seek -> 85_000L
            assertEquals(85_000L, videoManager.uiState.value.positionMs)

            waitUntilReady(exo)
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertEquals(Player.STATE_READY, exo.playbackState)
            assertEquals(85_000L, exo.currentPosition)
            assertEquals(85_000L, videoManager.uiState.value.positionMs)
            assertFalse(exo.playWhenReady)
        }
    }

    @Test
    fun `volume and brightness vertical gestures remain intact alongside fixed seeking gestures`() {
        val uri = Uri.fromFile(mediaFile).toString()
        val entry = VideoQueueEntry(uri = uri, title = "Gestures Preserved", folderName = "Movies", durationMs = 600_000L)
        val audioManager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 2, 0)

        composeRule.setContent {
            ZyroPlayerTheme {
                VideoPlayerScreen(
                    viewModel = viewModel,
                    isInPipMode = false,
                    onExitPlayer = {},
                )
            }
        }

        runBlocking {
            videoManager.startPlayback(listOf(entry), 0, explicitStartPosMs = 0L)
            waitUntilReady(videoManager.getOrCreatePlayer())
        }
        composeRule.waitForIdle()

        // Swipe up on RIGHT half -> Volume HUD
        composeRule.onNodeWithTag("video_gesture_overlay").performTouchInput {
            swipe(
                start = Offset(width * 0.8f, height * 0.75f),
                end = Offset(width * 0.8f, height * 0.25f),
                durationMillis = 150L,
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_gesture_hud").assertIsDisplayed()
        composeRule.onNodeWithText("Volume", substring = true).assertIsDisplayed()

        // Swipe down on LEFT half -> Brightness HUD
        composeRule.onNodeWithTag("video_gesture_overlay").performTouchInput {
            swipe(
                start = Offset(width * 0.2f, height * 0.30f),
                end = Offset(width * 0.2f, height * 0.75f),
                durationMillis = 150L,
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_gesture_hud").assertIsDisplayed()
        composeRule.onNodeWithText("Brightness", substring = true).assertIsDisplayed()

        // Single tap still toggles controls after doubleTapTimeoutMillis
        composeRule.onNodeWithTag("video_gesture_overlay").performTouchInput {
            click(Offset(width * 0.5f, height * 0.4f))
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.waitForIdle()
        assertNotNull(videoManager.getOrCreatePlayer())
    }

    private suspend fun waitUntilReady(exo: ExoPlayer) {
        waitUntil(maxAttempts = 200) { exo.playbackState == Player.STATE_READY }
    }

    private suspend fun waitUntil(maxAttempts: Int = 150, condition: () -> Boolean) {
        var attempts = 0
        while (!condition() && attempts < maxAttempts) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(15L))
            delay(5L)
            attempts++
        }
    }

    private fun createLongSeekableMediaFile(dir: File, name: String, durationSec: Int): File {
        val file = File(dir, name)
        val sampleRate = 8000
        val channels = 1
        val bitsPerSample = 16
        val dataSize = sampleRate * durationSec * channels * (bitsPerSample / 8)
        val totalSize = 36 + dataSize
        FileOutputStream(file).use { out ->
            out.write("RIFF".toByteArray())
            out.write(intLe(totalSize))
            out.write("WAVE".toByteArray())
            out.write("fmt ".toByteArray())
            out.write(intLe(16))
            out.write(shortLe(1))
            out.write(shortLe(channels))
            out.write(intLe(sampleRate))
            out.write(intLe(sampleRate * channels * (bitsPerSample / 8)))
            out.write(shortLe(channels * (bitsPerSample / 8)))
            out.write(shortLe(bitsPerSample))
            out.write("data".toByteArray())
            out.write(intLe(dataSize))
            val chunk = ByteArray(32768)
            var remaining = dataSize
            while (remaining > 0) {
                val toWrite = minOf(remaining, chunk.size)
                out.write(chunk, 0, toWrite)
                remaining -= toWrite
            }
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
