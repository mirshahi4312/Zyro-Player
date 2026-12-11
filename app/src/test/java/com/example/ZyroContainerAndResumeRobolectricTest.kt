package com.example

import android.content.ContentProvider
import android.content.ContentValues
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.media.MediaPlayer
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.db.PlaybackHistoryEntity
import com.example.data.local.db.ZyroDatabase
import com.example.domain.model.MediaType
import com.example.domain.model.ResumeBehavior
import com.example.player.DetectedContainer
import com.example.player.ExtractorObservation
import com.example.player.MediaContainerInspector
import com.example.player.MediaIdentitySignature
import com.example.player.PlaybackEngineKind
import com.example.player.ResumeDecision
import com.example.player.ResumeIdentityHelper
import com.example.player.VideoPlaybackManager
import com.example.player.VideoQueueEntry
import com.example.ui.screens.VideoPlayerScreen
import com.example.ui.theme.ZyroPlayerTheme
import com.example.ui.viewmodel.ZyroViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZyroContainerAndResumeRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: ZyroApplication
    private lateinit var viewModel: ZyroViewModel
    private lateinit var videoManager: VideoPlaybackManager
    private lateinit var workDir: File

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        viewModel = ZyroViewModel(app)
        videoManager = app.videoPlaybackManager
        workDir = File(app.cacheDir, "container_diag_test").apply {
            deleteRecursively()
            mkdirs()
        }
        ShadowMediaPlayer.resetStaticState()
        runBlocking {
            app.settingsRepository.updateVideoResumeBehavior(ResumeBehavior.ALWAYS_RESUME.id)
        }
    }

    @After
    fun tearDown() {
        runBlocking {
            videoManager.releasePlayer()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
        ShadowMediaPlayer.resetStaticState()
        workDir.deleteRecursively()
    }

    @Test
    fun `container inspector and Media3 extractors classify real MP4, fMP4, MKV, WebM, AVI, FLV, MPEG-TS, and 3GP accurately`() = runBlocking {
        // Generate small, valid real multimedia files using ffmpeg (avoids bloated fixtures in git)
        val mp4File = runFfmpeg("sample_faststart.mp4", "-t", "12", "-movflags", "+faststart", "-c:v", "libx264", "-preset", "ultrafast", "-c:a", "aac")
        val fmp4WithSidx = runFfmpeg("sample_fmp4_sidx.mp4", "-t", "12", "-movflags", "frag_keyframe+empty_moov+dash", "-c:v", "libx264", "-preset", "ultrafast", "-c:a", "aac")
        val fmp4NoSidx = runFfmpeg("sample_fmp4_nosidx.mp4", "-t", "12", "-movflags", "frag_keyframe+empty_moov", "-c:v", "libx264", "-preset", "ultrafast", "-c:a", "aac")
        val mkvSeekable = runFfmpeg("sample_seekable.mkv", "-t", "12", "-c:v", "libx264", "-preset", "ultrafast", "-c:a", "aac")
        val mkvNoCues = runFfmpeg("sample_live_nocues.mkv", "-t", "4", "-live", "1", "-c:v", "libx264", "-preset", "ultrafast", "-c:a", "aac")
        val webmFile = runFfmpeg("sample.webm", "-t", "12", "-c:v", "libvpx", "-c:a", "libvorbis")
        val aviSeekable = runFfmpeg("sample_idx1.avi", "-t", "12", "-c:v", "mpeg4", "-c:a", "libmp3lame")
        val aviNoIdx1 = stripAviIdx1(aviSeekable, File(workDir, "sample_no_idx1.avi"))
        val flvNoKeyframes = runFfmpeg("sample_nokf.flv", "-t", "12", "-c:v", "flv", "-c:a", "libmp3lame", "-ar", "44100")
        val tsFile = runFfmpeg("sample.ts", "-t", "12", "-c:v", "libx264", "-preset", "ultrafast", "-c:a", "aac", "-f", "mpegts")
        val threeGpFile = runFfmpeg("sample.3gp", "-t", "12", "-s", "176x144", "-c:v", "h263", "-c:a", "aac", "-f", "3gp")

        // Mislabeled extension: MKV container saved with .mp4 extension
        val mislabeledMkv = File(workDir, "actually_mkv_wrong_ext.mp4")
        mkvSeekable.copyTo(mislabeledMkv, overwrite = true)

        // 1. Standard MP4
        val mp4Res = inspectAndExtract(mp4File)
        assertEquals(DetectedContainer.MP4, mp4Res.bundle.probe.container)
        assertTrue(mp4Res.bundle.source.isRandomAccessSeekable)
        assertEquals("Mp4Extractor", mp4Res.observation.extractorName)
        assertEquals(true, mp4Res.observation.seekMapSeekable)

        // 2. Fragmented MP4 WITH sidx -> seekable ChunkIndex
        val fmp4SidxRes = inspectAndExtract(fmp4WithSidx)
        assertEquals(DetectedContainer.FRAGMENTED_MP4, fmp4SidxRes.bundle.probe.container)
        assertEquals(true, fmp4SidxRes.bundle.probe.hasSeekIndexMetadata)
        assertEquals("FragmentedMp4Extractor", fmp4SidxRes.observation.extractorName)
        assertEquals(true, fmp4SidxRes.observation.seekMapSeekable)

        // 3. Fragmented MP4 WITHOUT sidx -> Unseekable SeekMap
        val fmp4NoSidxRes = inspectAndExtract(fmp4NoSidx)
        assertEquals(DetectedContainer.FRAGMENTED_MP4, fmp4NoSidxRes.bundle.probe.container)
        assertEquals(false, fmp4NoSidxRes.bundle.probe.hasSeekIndexMetadata)
        assertEquals("FragmentedMp4Extractor", fmp4NoSidxRes.observation.extractorName)
        assertEquals(false, fmp4NoSidxRes.observation.seekMapSeekable)

        // 4. Seekable MKV
        val mkvRes = inspectAndExtract(mkvSeekable)
        assertEquals(DetectedContainer.MATROSKA, mkvRes.bundle.probe.container)
        assertEquals(true, mkvRes.bundle.probe.hasSeekIndexMetadata)
        assertEquals("MatroskaExtractor", mkvRes.observation.extractorName)
        assertEquals(true, mkvRes.observation.seekMapSeekable)

        // 5. MKV without Cues (-live 1) -> Unseekable SeekMap
        val mkvNoCuesRes = inspectAndExtract(mkvNoCues)
        assertEquals(DetectedContainer.MATROSKA, mkvNoCuesRes.bundle.probe.container)
        assertEquals(false, mkvNoCuesRes.bundle.probe.hasSeekIndexMetadata)
        assertEquals("MatroskaExtractor", mkvNoCuesRes.observation.extractorName)
        assertEquals(false, mkvNoCuesRes.observation.seekMapSeekable)

        // 6. WebM
        val webmRes = inspectAndExtract(webmFile)
        assertEquals(DetectedContainer.WEBM, webmRes.bundle.probe.container)
        assertEquals("MatroskaExtractor", webmRes.observation.extractorName)
        assertEquals(true, webmRes.observation.seekMapSeekable)

        // 7. Seekable AVI (idx1 present)
        val aviRes = inspectAndExtract(aviSeekable)
        assertEquals(DetectedContainer.AVI, aviRes.bundle.probe.container)
        assertEquals(true, aviRes.bundle.probe.hasSeekIndexMetadata)
        assertEquals("AviExtractor", aviRes.observation.extractorName)
        assertEquals(true, aviRes.observation.seekMapSeekable)

        // 8. Unindexed AVI (idx1 stripped) -> SeekMap.Unseekable while durationUs remains valid!
        val aviNoIdxRes = inspectAndExtract(aviNoIdx1)
        assertEquals(DetectedContainer.AVI, aviNoIdxRes.bundle.probe.container)
        assertEquals(false, aviNoIdxRes.bundle.probe.hasSeekIndexMetadata)
        assertEquals("AviExtractor", aviNoIdxRes.observation.extractorName)
        assertEquals(false, aviNoIdxRes.observation.seekMapSeekable)

        // 9. Unindexed FLV (no onMetaData keyframes) -> FlvExtractor SeekMap.Unseekable
        val flvRes = inspectAndExtract(flvNoKeyframes)
        assertEquals(DetectedContainer.FLV, flvRes.bundle.probe.container)
        assertEquals(false, flvRes.bundle.probe.hasSeekIndexMetadata)
        assertEquals("FlvExtractor", flvRes.observation.extractorName)
        assertEquals(false, flvRes.observation.seekMapSeekable)

        // 10. MPEG-TS -> TsExtractor seekable with extended PCR window
        val tsRes = inspectAndExtract(tsFile)
        assertEquals(DetectedContainer.MPEG_TS, tsRes.bundle.probe.container)
        assertEquals("TsExtractor", tsRes.observation.extractorName)
        assertEquals(true, tsRes.observation.seekMapSeekable)

        // 11. 3GP -> Mp4Extractor seekable
        val threeGpRes = inspectAndExtract(threeGpFile)
        assertEquals(DetectedContainer.THREE_GP, threeGpRes.bundle.probe.container)
        assertEquals("Mp4Extractor", threeGpRes.observation.extractorName)
        assertEquals(true, threeGpRes.observation.seekMapSeekable)

        // 12. Magic-byte sniffing beats wrong .mp4 file extension
        val mislabeledRes = inspectAndExtract(mislabeledMkv)
        assertEquals(DetectedContainer.MATROSKA, mislabeledRes.bundle.probe.container)
        assertEquals("MatroskaExtractor", mislabeledRes.observation.extractorName)
        assertEquals(true, mislabeledRes.observation.seekMapSeekable)
    }

    @Test
    fun `unseekable container falls back to Android MediaPlayer when seekable, and gracefully disables seek UI when neither can seek`() {
        val aviSeekable = runFfmpeg("ui_src.avi", "-t", "20", "-c:v", "mpeg4", "-c:a", "libmp3lame")
        val aviUnindexed = stripAviIdx1(aviSeekable, File(workDir, "ui_unindexed.avi"))
        val aviUri = Uri.fromFile(aviUnindexed).toString()

        composeRule.setContent {
            ZyroPlayerTheme {
                VideoPlayerScreen(
                    viewModel = viewModel,
                    isInPipMode = false,
                    onExitPlayer = {},
                )
            }
        }

        // Case A: Fallback MediaPlayer ALSO reports MEDIA_INFO_NOT_SEEKABLE -> stays on ExoPlayer safely, disables seek slider cleanly
        ShadowMediaPlayer.setCreateListener { _, shadow ->
            shadow.handler.postDelayed({
                shadow.invokeInfoListener(MediaPlayer.MEDIA_INFO_NOT_SEEKABLE, 0)
            }, 5L)
        }
        ShadowMediaPlayer.addMediaInfo(
            DataSource.toDataSource(app, Uri.parse(aviUri)),
            ShadowMediaPlayer.MediaInfo(20_000, 40),
        )

        val exo = videoManager.getOrCreatePlayer()
        runBlocking {
            videoManager.startPlayback(
                listOf(VideoQueueEntry(uri = aviUri, title = "Unindexed AVI", durationMs = 20_000L)),
                0,
                explicitStartPosMs = 0L,
            )
            waitUntil { exo.playbackState == Player.STATE_READY }
            waitUntil { !videoManager.uiState.value.isSeekable && videoManager.uiState.value.diagnosticReport != null }
        }
        composeRule.waitForIdle()

        val unseekableState = videoManager.uiState.value
        assertEquals(PlaybackEngineKind.MEDIA3_EXOPLAYER, unseekableState.activeEngine)
        assertFalse(unseekableState.isSeekable)
        assertNotNull(unseekableState.seekUnsupportedReason)
        assertEquals("AviExtractor", unseekableState.diagnosticReport?.extractorImplementation)
        assertTrue(unseekableState.diagnosticReport?.seekMapAvailability?.contains("Unseekable") == true)

        // UI gates seek slider & shows real reason banner, and double-tap / swipe does not show fake "+10 seconds"
        composeRule.onNodeWithTag("video_seek_unavailable_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("video_seek_slider").assertIsNotEnabled()
        composeRule.onNodeWithTag("video_gesture_overlay").performTouchInput {
            doubleClick(Offset(width * 0.8f, height * 0.5f))
        }
        composeRule.waitForIdle()
        assertFalse(videoManager.uiState.value.isSeekable)

        // Case B: Release and play again when platform MediaPlayer CAN seek the unindexed container -> upgrades to FallbackMediaPlayer!
        runBlocking { videoManager.releasePlayer() }
        ShadowMediaPlayer.resetStaticState()
        ShadowMediaPlayer.addMediaInfo(
            DataSource.toDataSource(app, Uri.parse(aviUri)),
            ShadowMediaPlayer.MediaInfo(20_000, 5),
        )

        runBlocking {
            videoManager.startPlayback(
                listOf(VideoQueueEntry(uri = aviUri, title = "Unindexed AVI Fallback", durationMs = 20_000L)),
                0,
                explicitStartPosMs = 0L,
            )
            waitUntil(maxAttempts = 250) {
                videoManager.uiState.value.activeEngine == PlaybackEngineKind.ANDROID_MEDIA_PLAYER_FALLBACK
            }
        }
        composeRule.waitForIdle()

        val fallbackState = videoManager.uiState.value
        assertEquals(PlaybackEngineKind.ANDROID_MEDIA_PLAYER_FALLBACK, fallbackState.activeEngine)
        assertTrue(fallbackState.isSeekable)
        assertNull(fallbackState.seekUnsupportedReason)
        assertEquals(20_000L, fallbackState.durationMs)
        composeRule.onNodeWithTag("video_fallback_surface").assertIsDisplayed()
        composeRule.onNodeWithTag("video_seek_slider").assertIsEnabled()

        // Seeking on fallback engine works smoothly
        runBlocking {
            videoManager.seekTo(11_500L)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50L))
        }
        composeRule.waitForIdle()
        assertEquals(11_500L, videoManager.uiState.value.positionMs)
    }

    @Test
    fun `content provider non-seekable InputStream is diagnosed accurately as unseekable random-access failure`() = runBlocking {
        val sampleMp4 = runFfmpeg("stream_only.mp4", "-t", "5", "-c:v", "libx264", "-preset", "ultrafast", "-c:a", "aac")
        StreamOnlyContentProvider.backingFile = sampleMp4
        Robolectric.buildContentProvider(StreamOnlyContentProvider::class.java)
            .create("com.example.test.streamonly")

        val streamUri = "content://com.example.test.streamonly/video/42"
        Shadows.shadowOf(app.contentResolver).registerInputStreamSupplier(Uri.parse(streamUri)) {
            sampleMp4.inputStream()
        }
        val bundle = MediaContainerInspector.inspect(app, streamUri, hintFileName = "stream.mp4")

        assertFalse(bundle.source.isRandomAccessSeekable)
        assertTrue(bundle.source.sourceExists)
        assertTrue(
            "Expected sequential stream access reason, got: ${bundle.source.accessFailureReason}",
            bundle.source.accessFailureReason?.contains("sequential InputStream") == true ||
                bundle.source.accessFailureReason?.contains("non-seekable") == true,
        )
        assertEquals(DetectedContainer.MP4, bundle.probe.container)
    }

    @Test
    fun `room schema migration 1 to 2 preserves legacy playback history and adds identity columns cleanly`() {
        val dbName = "zyro_v1_migration_check.db"
        app.deleteDatabase(dbName)

        val config = SupportSQLiteOpenHelper.Configuration.builder(app)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS playlists (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS playlist_items (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, playlistId INTEGER NOT NULL, mediaUri TEXT NOT NULL, mediaType TEXT NOT NULL, title TEXT NOT NULL, subtitle TEXT NOT NULL, durationMs INTEGER NOT NULL, albumArtUri TEXT, positionIndex INTEGER NOT NULL, addedAt INTEGER NOT NULL, FOREIGN KEY(playlistId) REFERENCES playlists(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS index_playlist_items_playlistId ON playlist_items (playlistId)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS favorites (mediaUri TEXT NOT NULL PRIMARY KEY, mediaType TEXT NOT NULL, title TEXT NOT NULL, subtitle TEXT NOT NULL, durationMs INTEGER NOT NULL, albumArtUri TEXT, addedAt INTEGER NOT NULL)")
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS playback_history (
                            mediaUri TEXT NOT NULL PRIMARY KEY,
                            mediaType TEXT NOT NULL,
                            title TEXT NOT NULL,
                            subtitle TEXT NOT NULL,
                            lastPositionMs INTEGER NOT NULL,
                            durationMs INTEGER NOT NULL,
                            albumArtUri TEXT,
                            lastPlayedAt INTEGER NOT NULL,
                            playCount INTEGER NOT NULL
                        )
                        """.trimIndent(),
                    )
                    db.execSQL("CREATE TABLE IF NOT EXISTS video_bookmarks (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, videoUri TEXT NOT NULL, positionMs INTEGER NOT NULL, label TEXT NOT NULL, createdAt INTEGER NOT NULL)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS index_video_bookmarks_videoUri ON video_bookmarks (videoUri)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS external_subtitles (videoUri TEXT NOT NULL PRIMARY KEY, subtitleUri TEXT NOT NULL, displayName TEXT NOT NULL, mimeType TEXT NOT NULL, delayMs INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS saf_folders (treeUri TEXT NOT NULL PRIMARY KEY, displayName TEXT NOT NULL, addedAt INTEGER NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS saved_audio_queue (positionIndex INTEGER NOT NULL PRIMARY KEY, mediaUri TEXT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL, album TEXT NOT NULL, durationMs INTEGER NOT NULL, albumArtUri TEXT)")
                    db.execSQL(
                        """
                        INSERT INTO playback_history (mediaUri, mediaType, title, subtitle, lastPositionMs, durationMs, albumArtUri, lastPlayedAt, playCount)
                        VALUES ('file:///legacy/clip.mp4', 'VIDEO', 'Legacy Clip', 'Movies', 42000, 120000, NULL, 1700000000, 3)
                        """.trimIndent(),
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        helper.writableDatabase.close()
        helper.close()

        val migrated = Room.databaseBuilder(app, ZyroDatabase::class.java, dbName)
            .addMigrations(ZyroDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()

        runBlocking {
            val row: PlaybackHistoryEntity? = migrated.playbackHistoryDao().getHistoryForUri("file:///legacy/clip.mp4")
            assertNotNull(row)
            assertEquals(42_000L, row!!.lastPositionMs)
            assertEquals("", row.fileName)
            assertEquals(-1L, row.fileSizeBytes)
            assertFalse(row.explicitlyRestarted)
        }
        migrated.close()
        app.deleteDatabase(dbName)
    }

    @Test
    fun `resume persists position across backgrounding, preserves during ASK prompt, respects Start Over, matches renamed URI, and rejects replaced files`() = runBlocking {
        val videoA = runFfmpeg("resume_clip.mp4", "-t", "25", "-movflags", "+faststart", "-c:v", "libx264", "-preset", "ultrafast", "-c:a", "aac")
        val uriA = Uri.fromFile(videoA).toString()
        val entryA = VideoQueueEntry(
            uri = uriA,
            title = "Resume Clip",
            folderName = "Movies",
            durationMs = 25_000L,
            fileName = videoA.name,
            sizeBytes = videoA.length(),
            dateModifiedSec = videoA.lastModified() / 1000L,
        )

        val exo = videoManager.getOrCreatePlayer()

        // 1. Play, pause, seek to 9_500ms, background app -> position persists even if ticker hasn't fired
        videoManager.startPlayback(listOf(entryA), 0, explicitStartPosMs = 0L)
        waitUntil { exo.playbackState == Player.STATE_READY }
        videoManager.pause()
        waitUntil { !exo.isPlaying }
        videoManager.seekTo(9_500L)
        waitUntil { exo.currentPosition >= 9_000L }
        videoManager.onAppBackgrounded()
        delay(80L)
        videoManager.releasePlayer()

        val savedAfterBg = app.historyRepository.getBestMatchingHistory(
            mediaUri = uriA,
            mediaType = MediaType.VIDEO,
            fileName = videoA.name,
            fileSizeBytes = videoA.length(),
            dateModifiedSec = videoA.lastModified() / 1000L,
        )
        assertNotNull(savedAfterBg)
        assertTrue("Expected saved position >= 9000ms, was ${savedAfterBg?.lastPositionMs}", (savedAfterBg?.lastPositionMs ?: 0L) >= 9_000L)

        // 2. Reopen in ASK mode -> must show prompt and NOT overwrite DB position with 0L while waiting!
        app.settingsRepository.updateVideoResumeBehavior(ResumeBehavior.ASK.id)
        val exoAsk = videoManager.getOrCreatePlayer()
        videoManager.startPlayback(listOf(entryA), 0, explicitStartPosMs = -1L)
        waitUntil { exoAsk.playbackState == Player.STATE_READY && videoManager.uiState.value.pendingResumePositionMs != null }
        delay(80L)

        val pendingPos = videoManager.uiState.value.pendingResumePositionMs
        assertNotNull(pendingPos)
        assertTrue(pendingPos!! >= 9_000L)
        val stillPreservedInDb = app.historyDaoForTestCheck(uriA)
        assertTrue("ASK prompt must NOT overwrite saved DB position with 0L", (stillPreservedInDb?.lastPositionMs ?: 0L) >= 9_000L)

        // Confirm Resume -> seeks to saved position and plays
        videoManager.confirmResumeFromSaved()
        waitUntil { exoAsk.currentPosition >= 9_000L && videoManager.uiState.value.pendingResumePositionMs == null }
        assertTrue(exoAsk.currentPosition >= 9_000L)

        // 3. Reopen in ALWAYS_RESUME mode -> starts directly at saved position
        videoManager.releasePlayer()
        app.settingsRepository.updateVideoResumeBehavior(ResumeBehavior.ALWAYS_RESUME.id)
        val exoAuto = videoManager.getOrCreatePlayer()
        videoManager.startPlayback(listOf(entryA), 0, explicitStartPosMs = -1L)
        waitUntil { exoAuto.playbackState == Player.STATE_READY }
        assertTrue("ALWAYS_RESUME should restore >= 9000ms, was ${exoAuto.currentPosition}", exoAuto.currentPosition >= 9_000L)
        assertTrue(videoManager.uiState.value.diagnosticReport?.resumeStatus?.startsWith("Resumed") == true)

        // 4. Deliberate "Start Over" -> resets position to 0, removes from Continue Watching, and reopening stays at 0L
        videoManager.releasePlayer()
        app.settingsRepository.updateVideoResumeBehavior(ResumeBehavior.ASK.id)
        val exoRestart = videoManager.getOrCreatePlayer()
        videoManager.startPlayback(listOf(entryA), 0, explicitStartPosMs = -1L)
        waitUntil { exoRestart.playbackState == Player.STATE_READY && videoManager.uiState.value.pendingResumePositionMs != null }
        videoManager.restartFromBeginning()
        delay(80L)
        assertEquals(0L, exoRestart.currentPosition)
        assertEquals(0L, videoManager.uiState.value.positionMs)

        val cwAfterRestart: List<PlaybackHistoryEntity> = app.historyRepository.continueWatching.first()
        assertFalse("Explicitly restarted item should not remain in Continue Watching", cwAfterRestart.any { item -> item.mediaUri == uriA })

        videoManager.releasePlayer()
        app.settingsRepository.updateVideoResumeBehavior(ResumeBehavior.ALWAYS_RESUME.id)
        val exoAfterRestart = videoManager.getOrCreatePlayer()
        videoManager.startPlayback(listOf(entryA), 0, explicitStartPosMs = -1L)
        waitUntil { exoAfterRestart.playbackState == Player.STATE_READY }
        assertTrue(
            "After deliberate restart, reopening must start near 0ms instead of 9500ms (was ${exoAfterRestart.currentPosition})",
            exoAfterRestart.currentPosition < 1_000L,
        )

        // 5. File identity match across different URI (file:// -> alternate path/content alias with identical name + size)
        videoManager.pause()
        videoManager.seekTo(12_000L)
        videoManager.persistCurrentPosition()
        delay(80L)
        videoManager.releasePlayer()

        val copiedSameIdentity = File(workDir, "alias_dir/${videoA.name}").apply {
            parentFile?.mkdirs()
            videoA.copyTo(this, overwrite = true)
            setLastModified(videoA.lastModified())
        }
        val uriAlias = Uri.fromFile(copiedSameIdentity).toString()
        val matchedViaIdentity = app.historyRepository.getBestMatchingHistory(
            mediaUri = uriAlias,
            mediaType = MediaType.VIDEO,
            fileName = copiedSameIdentity.name,
            fileSizeBytes = copiedSameIdentity.length(),
            dateModifiedSec = copiedSameIdentity.lastModified() / 1000L,
        )
        assertNotNull(matchedViaIdentity)
        assertTrue((matchedViaIdentity?.lastPositionMs ?: 0L) >= 11_500L)

        // 6. Replace file at same URI (different size/duration) -> rejects stale saved position!
        val replacementVideo = runFfmpeg("replacement_temp.mp4", "-t", "6", "-movflags", "+faststart", "-c:v", "libx264", "-preset", "ultrafast", "-c:a", "aac")
        replacementVideo.copyTo(videoA, overwrite = true)
        videoA.setLastModified(System.currentTimeMillis() + 5_000L)

        val freshSig = MediaIdentitySignature(
            uri = uriA,
            fileName = videoA.name,
            fileSizeBytes = videoA.length(),
            dateModifiedSec = videoA.lastModified() / 1000L,
            mediaStoreId = -1L,
            durationMs = 6_000L,
        )
        val historyOfOldFile = app.historyDaoForTestCheck(uriA)
        val replacedDecision = ResumeIdentityHelper.evaluateResumeEligibility(
            history = historyOfOldFile,
            current = freshSig,
            behavior = ResumeBehavior.ALWAYS_RESUME,
            explicitStartPosMs = -1L,
            sourceExists = true,
        )
        assertTrue(replacedDecision is ResumeDecision.StartFresh)
        assertTrue(replacedDecision.failureReason?.contains("discarded") == true)
    }

    private suspend fun ZyroApplication.historyDaoForTestCheck(uri: String): PlaybackHistoryEntity? {
        return database.playbackHistoryDao().getHistoryForUri(uri)
    }

    private data class InspectExtractOutcome(
        val bundle: com.example.player.MediaInspectionBundle,
        val observation: ExtractorObservation,
    )

    private suspend fun inspectAndExtract(file: File): InspectExtractOutcome {
        val uriString = Uri.fromFile(file).toString()
        val bundle = MediaContainerInspector.inspect(app, uriString)
        var latestObs = ExtractorObservation()
        val factory = MediaContainerInspector.createExtractorsFactoryFor(bundle) { obs ->
            latestObs = obs
        }
        val uri = Uri.parse(uriString)
        val dataSource = DefaultDataSource.Factory(app).createDataSource()
        val length = dataSource.open(DataSpec(uri))
        try {
            val input = DefaultExtractorInput(dataSource, 0L, length)
            val candidates = factory.createExtractors(uri, emptyMap())
            var winner: Extractor? = null
            for (candidate in candidates) {
                try {
                    if (candidate.sniff(input)) {
                        winner = candidate
                        break
                    }
                } finally {
                    input.resetPeekPosition()
                }
            }
            assertNotNull("Expected a Media3 extractor to sniff ${file.name}", winner)
            var capturedSeekMap: SeekMap? = null
            winner!!.init(object : ExtractorOutput {
                override fun track(id: Int, type: Int): TrackOutput = NoOpTrackOutput
                override fun endTracks() {}
                override fun seekMap(seekMap: SeekMap) {
                    capturedSeekMap = seekMap
                }
            })
            val holder = PositionHolder()
            var steps = 0
            while (capturedSeekMap == null && steps < 4000) {
                val res = winner.read(input, holder)
                if (res == Extractor.RESULT_SEEK) {
                    dataSource.close()
                    val newLen = dataSource.open(DataSpec(uri, holder.position, C.LENGTH_UNSET.toLong()))
                    val reInput = DefaultExtractorInput(dataSource, holder.position, newLen)
                    var seekSteps = 0
                    while (capturedSeekMap == null && seekSteps < 2000) {
                        val r2 = winner.read(reInput, holder)
                        if (r2 == Extractor.RESULT_END_OF_INPUT) break
                        seekSteps++
                    }
                    break
                }
                if (res == Extractor.RESULT_END_OF_INPUT) break
                steps++
            }
            winner.release()
            assertNotNull("Expected extractor for ${file.name} to output a SeekMap", capturedSeekMap)
            return InspectExtractOutcome(bundle, latestObs)
        } finally {
            runCatching { dataSource.close() }
        }
    }

    private fun runFfmpeg(outputName: String, vararg extraArgs: String): File {
        val outFile = File(workDir, outputName)
        val cmd = mutableListOf(
            "/usr/bin/ffmpeg",
            "-y",
            "-hide_banner",
            "-loglevel", "error",
            "-f", "lavfi",
            "-i", "testsrc=size=160x120:rate=10",
            "-f", "lavfi",
            "-i", "sine=frequency=440:sample_rate=16000",
        )
        cmd.addAll(extraArgs)
        cmd.add(outFile.absolutePath)

        val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
        val output = proc.inputStream.bufferedReader().readText()
        val exit = proc.waitFor()
        assertEquals("ffmpeg failed for $outputName: $output", 0, exit)
        assertTrue("Expected non-empty $outputName", outFile.length() > 0L)
        return outFile
    }

    private fun stripAviIdx1(sourceAvi: File, targetAvi: File): File {
        val bytes = sourceAvi.readBytes()
        var pos = 12
        var cutOffset = -1
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4, Charsets.US_ASCII)
            val chunkSize = ByteBuffer.wrap(bytes, pos + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFF_FFFFL
            if (id == "idx1") {
                cutOffset = pos
                break
            }
            val padded = (chunkSize + (chunkSize and 1L)).toInt()
            pos += 8 + padded
        }
        assertTrue("Source AVI must contain idx1 chunk", cutOffset > 12)
        val trimmed = bytes.copyOf(cutOffset)
        // Update RIFF payload size header at bytes 4..7
        val newRiffSize = trimmed.size - 8
        ByteBuffer.wrap(trimmed, 4, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(newRiffSize)
        // Clear AVIF_HASINDEX (0x10) inside avih dwFlags (offset 12 bytes after 'avih' FourCC + chunkSize)
        val avihIdx = findAsciiOffset(trimmed, "avih")
        if (avihIdx >= 0 && avihIdx + 24 <= trimmed.size) {
            val flagsOffset = avihIdx + 8 + 12 // avih(4) + size(4) + dwMicroSecPerFrame(4) + dwMaxBytesPerSec(4) + dwPaddingGranularity(4)
            val oldFlags = ByteBuffer.wrap(trimmed, flagsOffset, 4).order(ByteOrder.LITTLE_ENDIAN).int
            ByteBuffer.wrap(trimmed, flagsOffset, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(oldFlags and 0x10.inv())
        }
        FileOutputStream(targetAvi).use { it.write(trimmed) }
        return targetAvi
    }

    private fun findAsciiOffset(data: ByteArray, needle: String): Int {
        val target = needle.toByteArray(Charsets.US_ASCII)
        outer@ for (i in 0..(data.size - target.size)) {
            for (j in target.indices) {
                if (data[i + j] != target[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private suspend fun waitUntil(maxAttempts: Int = 200, condition: () -> Boolean) {
        var attempts = 0
        while (!condition() && attempts < maxAttempts) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(15L))
            delay(5L)
            attempts++
        }
    }

    private object NoOpTrackOutput : TrackOutput {
        override fun format(format: androidx.media3.common.Format) {}
        override fun sampleData(input: androidx.media3.common.DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
            val skip = ByteArray(minOf(length, 4096))
            return input.read(skip, 0, skip.size)
        }
        override fun sampleData(data: androidx.media3.common.util.ParsableByteArray, length: Int, sampleDataPart: Int) {
            data.skipBytes(length)
        }
        override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {}
    }

    class StreamOnlyContentProvider : ContentProvider() {
        companion object {
            var backingFile: File? = null
        }

        override fun onCreate(): Boolean = true

        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
            val f = backingFile
            val cols = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
            return MatrixCursor(cols).apply {
                if (f != null) addRow(arrayOf(f.name, -1L))
            }
        }

        override fun getType(uri: Uri): String = "video/mp4"

        override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor? {
            throw FileNotFoundException("Virtual stream-only provider requires openInputStream")
        }

        override fun openTypedAssetFile(
            uri: Uri,
            mimeTypeFilter: String,
            opts: android.os.Bundle?,
        ): AssetFileDescriptor? {
            throw FileNotFoundException("Virtual stream-only provider requires openInputStream")
        }

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            throw FileNotFoundException("Sequential stream-only provider requires openInputStream")
        }

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }
}
