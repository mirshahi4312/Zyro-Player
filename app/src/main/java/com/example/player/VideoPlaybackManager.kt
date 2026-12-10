package com.example.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import com.example.data.local.db.ExternalSubtitleDao
import com.example.data.local.db.ExternalSubtitleEntity
import com.example.data.local.db.VideoBookmarkEntity
import com.example.data.preferences.SettingsRepository
import com.example.data.repository.MediaStoreRepository
import com.example.data.repository.PlaybackHistoryRepository
import com.example.domain.model.MediaType
import com.example.domain.model.ResumeBehavior
import com.example.domain.model.TrackOption
import com.example.domain.model.VideoScreenSizeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class VideoQueueEntry(
    val uri: String,
    val title: String,
    val folderName: String = "",
    val durationMs: Long = 0L,
)

data class VideoPlayerUiState(
    val currentEntry: VideoQueueEntry? = null,
    val queue: List<VideoQueueEntry> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val hasRenderedFirstFrame: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val permanentSpeed: Float = 1.0f,
    val isTemp2xActive: Boolean = false,
    val screenSizeMode: VideoScreenSizeMode = VideoScreenSizeMode.FIT,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val audioTracks: List<TrackOption> = emptyList(),
    val isAudioAuto: Boolean = true,
    val subtitleTracks: List<TrackOption> = emptyList(),
    val areSubtitlesEnabled: Boolean = true,
    val externalSubtitleName: String? = null,
    val subtitleDelayMs: Long = 0L,
    val subtitleDelaySupported: Boolean = false,
    val subtitleFontSizeSp: Float = 18f,
    val subtitleBottomPaddingFraction: Float = 0.08f,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val audioOnlyBackground: Boolean = false,
    val sleepTimerRemainingMs: Long? = null,
    val pendingResumePositionMs: Long? = null,
    val errorMessage: String? = null,
)

@OptIn(UnstableApi::class)
class VideoPlaybackManager(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val historyRepository: PlaybackHistoryRepository,
    private val externalSubtitleDao: ExternalSubtitleDao,
    private val mediaStoreRepository: MediaStoreRepository,
    private val audioPlaybackStateManager: PlaybackStateManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var player: ExoPlayer? = null
    private var positionTickerJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var currentQueue: List<VideoQueueEntry> = emptyList()
    private var currentExternalSub: ExternalSubtitleEntity? = null

    private val _uiState = MutableStateFlow(VideoPlayerUiState())
    val uiState: StateFlow<VideoPlayerUiState> = _uiState.asStateFlow()

    fun getOrCreatePlayer(): ExoPlayer {
        player?.let { return it }

        val renderersFactory = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val exo = ExoPlayer.Builder(context, renderersFactory)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        exo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _uiState.update { it.copy(isPlaying = isPlaying) }
                if (isPlaying) {
                    startPositionTicker()
                } else {
                    persistCurrentPosition()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                _uiState.update {
                    it.copy(
                        isBuffering = playbackState == Player.STATE_BUFFERING,
                        durationMs = exo.duration.takeIf { d -> d > 0L } ?: it.durationMs,
                    )
                }
                if (playbackState == Player.STATE_ENDED) {
                    persistCurrentPosition(completed = true)
                }
            }

            override fun onRenderedFirstFrame() {
                _uiState.update { it.copy(hasRenderedFirstFrame = true) }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                _uiState.update {
                    it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height)
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                parseTracks(tracks, exo)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val idx = exo.currentMediaItemIndex.takeIf { it in currentQueue.indices } ?: -1
                val entry = currentQueue.getOrNull(idx)
                _uiState.update {
                    it.copy(
                        currentIndex = idx,
                        currentEntry = entry,
                        hasRenderedFirstFrame = false,
                        errorMessage = null,
                    )
                }
                if (entry != null) {
                    scope.launch(Dispatchers.IO) {
                        historyRepository.recordPlayback(
                            mediaUri = entry.uri,
                            mediaType = MediaType.VIDEO,
                            title = entry.title,
                            subtitle = entry.folderName.ifBlank { "Video" },
                            positionMs = 0L,
                            durationMs = entry.durationMs,
                        )
                    }
                }
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                _uiState.update { it.copy(repeatMode = repeatMode) }
            }

            override fun onPlayerError(error: PlaybackException) {
                val message = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                        "File not found. It may have been moved or deleted."
                    PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
                        "Permission denied for this media file."
                    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                    PlaybackException.ERROR_CODE_DECODING_FAILED ->
                        "Video or audio decoder failed on this device."
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                        "Network connection failed or timed out."
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ->
                        "Unsupported or corrupted media container."
                    else -> "Playback error (${error.errorCodeName})."
                }
                _uiState.update {
                    it.copy(
                        errorMessage = message,
                        isPlaying = false,
                        isBuffering = false,
                    )
                }
            }
        })

        player = exo
        return exo
    }

    fun startPlayback(
        entries: List<VideoQueueEntry>,
        startIndex: Int,
        explicitStartPosMs: Long = -1L,
    ) {
        if (entries.isEmpty()) return
        // Pause background music so video audio and music never overlap
        audioPlaybackStateManager.pauseIfPlaying()

        val safeIndex = startIndex.coerceIn(0, entries.lastIndex)
        currentQueue = entries
        val targetEntry = entries[safeIndex]

        scope.launch {
            val settings = settingsRepository.settingsFlow.first()
            val savedHistory = withContext(Dispatchers.IO) {
                historyRepository.getHistory(targetEntry.uri)
            }
            val savedExtSub = withContext(Dispatchers.IO) {
                externalSubtitleDao.getSubtitleForVideo(targetEntry.uri)
            }
            currentExternalSub = savedExtSub

            val defaultSize = VideoScreenSizeMode.fromId(settings.defaultScreenSize)
            val resumeBehavior = ResumeBehavior.fromId(settings.videoResumeBehavior)
            val savedPos = savedHistory?.lastPositionMs ?: 0L
            val knownDur = savedHistory?.durationMs?.takeIf { it > 0L } ?: targetEntry.durationMs
            val hasResumableProgress = savedPos > 5000L && (knownDur <= 0L || savedPos < knownDur - 5000L)

            val initialPosition = when {
                explicitStartPosMs >= 0L -> explicitStartPosMs
                resumeBehavior == ResumeBehavior.ALWAYS_RESUME && hasResumableProgress -> savedPos
                else -> 0L
            }

            val promptPosition = if (explicitStartPosMs < 0L &&
                resumeBehavior == ResumeBehavior.ASK &&
                hasResumableProgress
            ) {
                savedPos
            } else {
                null
            }

            val exo = getOrCreatePlayer()
            val mediaItems = entries.mapIndexed { idx, item ->
                buildMediaItem(item, if (idx == safeIndex) savedExtSub else null)
            }

            _uiState.update {
                it.copy(
                    currentEntry = targetEntry,
                    queue = entries,
                    currentIndex = safeIndex,
                    permanentSpeed = settings.defaultVideoSpeed,
                    isTemp2xActive = false,
                    screenSizeMode = defaultSize,
                    subtitleFontSizeSp = settings.subtitleFontSizeSp,
                    subtitleBottomPaddingFraction = settings.subtitleBottomPaddingFraction,
                    externalSubtitleName = savedExtSub?.displayName,
                    subtitleDelayMs = savedExtSub?.delayMs ?: 0L,
                    subtitleDelaySupported = isDelaySupportedForSubtitle(savedExtSub?.mimeType),
                    pendingResumePositionMs = promptPosition,
                    errorMessage = null,
                    hasRenderedFirstFrame = false,
                )
            }

            exo.setPlaybackSpeed(settings.defaultVideoSpeed)
            exo.setMediaItems(mediaItems, safeIndex, initialPosition)
            exo.prepare()
            exo.playWhenReady = (promptPosition == null)
            if (promptPosition == null) {
                exo.play()
            }

            withContext(Dispatchers.IO) {
                historyRepository.recordPlayback(
                    mediaUri = targetEntry.uri,
                    mediaType = MediaType.VIDEO,
                    title = targetEntry.title,
                    subtitle = targetEntry.folderName.ifBlank { "Video" },
                    positionMs = initialPosition,
                    durationMs = knownDur,
                )
            }
            startPositionTicker()
        }
    }

    fun confirmResumeFromSaved() {
        val pos = _uiState.value.pendingResumePositionMs ?: return
        _uiState.update { it.copy(pendingResumePositionMs = null) }
        player?.let {
            it.seekTo(pos)
            it.play()
        }
    }

    fun restartFromBeginning() {
        _uiState.update { it.copy(pendingResumePositionMs = null) }
        player?.let {
            it.seekTo(0L)
            it.play()
        }
    }

    fun togglePlayPause() {
        val exo = player ?: return
        if (exo.isPlaying) {
            exo.pause()
        } else {
            if (exo.playbackState == Player.STATE_ENDED) {
                exo.seekTo(0L)
            }
            if (exo.playbackState == Player.STATE_IDLE) {
                exo.prepare()
            }
            exo.play()
        }
    }

    fun pause() {
        player?.pause()
    }

    fun play() {
        player?.play()
    }

    fun seekTo(positionMs: Long) {
        val exo = player ?: return
        val dur = exo.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        val clamped = positionMs.coerceIn(0L, dur)
        exo.seekTo(clamped)
        _uiState.update { it.copy(positionMs = clamped) }
    }

    fun seekBy(deltaMs: Long) {
        val exo = player ?: return
        seekTo(exo.currentPosition + deltaMs)
    }

    fun playNextVideo() {
        val exo = player ?: return
        if (exo.hasNextMediaItem()) {
            persistCurrentPosition()
            exo.seekToNextMediaItem()
            exo.prepare()
            exo.play()
        }
    }

    fun playPreviousVideo() {
        val exo = player ?: return
        if (exo.currentPosition > 4000L) {
            exo.seekTo(0L)
        } else if (exo.hasPreviousMediaItem()) {
            persistCurrentPosition()
            exo.seekToPreviousMediaItem()
            exo.prepare()
            exo.play()
        } else {
            exo.seekTo(0L)
        }
    }

    fun setPermanentSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 2.0f)
        _uiState.update { it.copy(permanentSpeed = clamped, isTemp2xActive = false) }
        player?.setPlaybackSpeed(clamped)
        scope.launch(Dispatchers.IO) {
            settingsRepository.updateDefaultVideoSpeed(clamped)
        }
    }

    fun beginTemporary2xSpeed() {
        val exo = player ?: return
        if (!_uiState.value.isTemp2xActive) {
            _uiState.update { it.copy(isTemp2xActive = true) }
            exo.setPlaybackSpeed(2.0f)
        }
    }

    fun endTemporary2xSpeed() {
        val exo = player ?: return
        if (_uiState.value.isTemp2xActive) {
            val restore = _uiState.value.permanentSpeed
            _uiState.update { it.copy(isTemp2xActive = false) }
            exo.setPlaybackSpeed(restore)
        }
    }

    fun setScreenSizeMode(mode: VideoScreenSizeMode) {
        _uiState.update { it.copy(screenSizeMode = mode) }
    }

    fun cycleScreenSizeMode(): VideoScreenSizeMode {
        val next = when (_uiState.value.screenSizeMode) {
            VideoScreenSizeMode.FIT -> VideoScreenSizeMode.FILL
            VideoScreenSizeMode.FILL -> VideoScreenSizeMode.ZOOM
            VideoScreenSizeMode.ZOOM -> VideoScreenSizeMode.FIT
        }
        setScreenSizeMode(next)
        return next
    }

    fun cycleRepeatMode() {
        val exo = player ?: return
        val next = when (exo.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
            else -> Player.REPEAT_MODE_OFF
        }
        exo.repeatMode = next
        _uiState.update { it.copy(repeatMode = next) }
    }

    fun selectAudioTrack(option: TrackOption?) {
        val exo = player ?: return
        val builder = exo.trackSelectionParameters.buildUpon()
        if (option == null) {
            builder.clearOverridesOfType(C.TRACK_TYPE_AUDIO)
        } else {
            val group = exo.currentTracks.groups.getOrNull(option.groupIndex)?.mediaTrackGroup ?: return
            builder.setOverrideForType(TrackSelectionOverride(group, option.trackIndex))
        }
        exo.trackSelectionParameters = builder.build()
    }

    fun selectSubtitleTrack(option: TrackOption?, disableSubtitles: Boolean = false) {
        val exo = player ?: return
        val builder = exo.trackSelectionParameters.buildUpon()
        if (disableSubtitles) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
            _uiState.update { it.copy(areSubtitlesEnabled = false) }
        } else {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            if (option == null) {
                builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
            } else {
                val group = exo.currentTracks.groups.getOrNull(option.groupIndex)?.mediaTrackGroup ?: return
                builder.setOverrideForType(TrackSelectionOverride(group, option.trackIndex))
            }
            _uiState.update { it.copy(areSubtitlesEnabled = true) }
        }
        exo.trackSelectionParameters = builder.build()
    }

    fun loadExternalSubtitle(subtitleUri: Uri) {
        val entry = _uiState.value.currentEntry ?: return
        val exo = player ?: return
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                subtitleUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }

        scope.launch {
            val displayName = resolveDisplayName(subtitleUri) ?: "External Subtitle"
            val mimeType = detectSubtitleMime(displayName, context.contentResolver.getType(subtitleUri))
            val entity = ExternalSubtitleEntity(
                videoUri = entry.uri,
                subtitleUri = subtitleUri.toString(),
                displayName = displayName,
                mimeType = mimeType,
                delayMs = 0L,
            )
            currentExternalSub = entity
            withContext(Dispatchers.IO) {
                externalSubtitleDao.upsertSubtitle(entity)
            }
            reloadCurrentItemWithSubtitle(exo, entry, entity)
        }
    }

    fun adjustSubtitleDelay(deltaMs: Long) {
        val sub = currentExternalSub ?: return
        val entry = _uiState.value.currentEntry ?: return
        val exo = player ?: return
        if (!isDelaySupportedForSubtitle(sub.mimeType)) return

        val newDelay = (sub.delayMs + deltaMs).coerceIn(-30_000L, 30_000L)
        val updated = sub.copy(delayMs = newDelay)
        currentExternalSub = updated
        scope.launch {
            withContext(Dispatchers.IO) {
                externalSubtitleDao.upsertSubtitle(updated)
            }
            reloadCurrentItemWithSubtitle(exo, entry, updated)
        }
    }

    fun updateSubtitleAppearance(fontSizeSp: Float, bottomPaddingFraction: Float) {
        _uiState.update {
            it.copy(
                subtitleFontSizeSp = fontSizeSp,
                subtitleBottomPaddingFraction = bottomPaddingFraction,
            )
        }
        scope.launch(Dispatchers.IO) {
            settingsRepository.updateSubtitleFontSize(fontSizeSp)
            settingsRepository.updateSubtitleBottomPadding(bottomPaddingFraction)
        }
    }

    fun setAudioOnlyBackground(enabled: Boolean) {
        _uiState.update { it.copy(audioOnlyBackground = enabled) }
    }

    fun observeBookmarksForCurrent(): Flow<List<VideoBookmarkEntity>> {
        val uri = _uiState.value.currentEntry?.uri ?: return flowOf(emptyList())
        return historyRepository.observeBookmarks(uri)
    }

    fun addBookmarkAtCurrentPosition(customLabel: String? = null) {
        val entry = _uiState.value.currentEntry ?: return
        val pos = player?.currentPosition?.coerceAtLeast(0L) ?: _uiState.value.positionMs
        val label = customLabel?.takeIf { it.isNotBlank() }
            ?: "Bookmark @ ${com.example.util.Formatters.formatDuration(pos)}"
        scope.launch(Dispatchers.IO) {
            historyRepository.addBookmark(entry.uri, pos, label)
        }
    }

    fun deleteBookmark(id: Long) {
        scope.launch(Dispatchers.IO) {
            historyRepository.deleteBookmark(id)
        }
    }

    fun startSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            _uiState.update { it.copy(sleepTimerRemainingMs = null) }
            return
        }
        val endTime = System.currentTimeMillis() + minutes * 60_000L
        sleepTimerJob = scope.launch {
            while (isActive) {
                val rem = (endTime - System.currentTimeMillis()).coerceAtLeast(0L)
                _uiState.update { it.copy(sleepTimerRemainingMs = rem) }
                if (rem == 0L) {
                    player?.pause()
                    _uiState.update { it.copy(sleepTimerRemainingMs = null) }
                    break
                }
                delay(1000L)
            }
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        _uiState.update { it.copy(sleepTimerRemainingMs = null) }
    }

    fun retry() {
        val exo = player ?: return
        val idx = exo.currentMediaItemIndex.coerceAtLeast(0)
        val pos = exo.currentPosition.coerceAtLeast(0L)
        _uiState.update { it.copy(errorMessage = null) }
        exo.seekTo(idx, pos)
        exo.prepare()
        exo.play()
    }

    fun onHostLeavingPlayerScreen() {
        persistCurrentPosition()
        if (!_uiState.value.audioOnlyBackground) {
            releasePlayer()
        }
    }

    fun releasePlayer() {
        positionTickerJob?.cancel()
        sleepTimerJob?.cancel()
        persistCurrentPosition()
        player?.release()
        player = null
        _uiState.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                hasRenderedFirstFrame = false,
                audioOnlyBackground = false,
                sleepTimerRemainingMs = null,
            )
        }
    }

    private suspend fun reloadCurrentItemWithSubtitle(
        exo: ExoPlayer,
        entry: VideoQueueEntry,
        sub: ExternalSubtitleEntity,
    ) {
        val currentPos = exo.currentPosition.coerceAtLeast(0L)
        val wasPlaying = exo.isPlaying
        val idx = exo.currentMediaItemIndex.coerceIn(0, (exo.mediaItemCount - 1).coerceAtLeast(0))

        val effectiveSubUri = if (sub.delayMs != 0L && isDelaySupportedForSubtitle(sub.mimeType)) {
            createShiftedSubtitleCacheFile(sub) ?: Uri.parse(sub.subtitleUri)
        } else {
            Uri.parse(sub.subtitleUri)
        }

        val subConfig = MediaItem.SubtitleConfiguration.Builder(effectiveSubUri)
            .setMimeType(sub.mimeType)
            .setLanguage("und")
            .setLabel(sub.displayName)
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()

        val updatedItem = MediaItem.Builder()
            .setMediaId(entry.uri)
            .setUri(Uri.parse(entry.uri))
            .setMediaMetadata(MediaMetadata.Builder().setTitle(entry.title).build())
            .setSubtitleConfigurations(listOf(subConfig))
            .build()

        exo.replaceMediaItem(idx, updatedItem)
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()
        exo.seekTo(idx, currentPos)
        exo.prepare()
        if (wasPlaying) exo.play()

        _uiState.update {
            it.copy(
                externalSubtitleName = sub.displayName,
                subtitleDelayMs = sub.delayMs,
                subtitleDelaySupported = isDelaySupportedForSubtitle(sub.mimeType),
                areSubtitlesEnabled = true,
            )
        }
    }

    private suspend fun createShiftedSubtitleCacheFile(sub: ExternalSubtitleEntity): Uri? =
        withContext(Dispatchers.IO) {
            val raw = mediaStoreRepository.readTextFromUri(sub.subtitleUri) ?: return@withContext null
            val shifted = shiftSrtOrVttTimestamps(raw, sub.delayMs)
            val ext = if (sub.mimeType == MimeTypes.TEXT_VTT) "vtt" else "srt"
            val outFile = File(context.cacheDir, "zyro_shifted_sub.$ext")
            outFile.writeText(shifted)
            Uri.fromFile(outFile)
        }

    private fun shiftSrtOrVttTimestamps(content: String, delayMs: Long): String {
        val pattern = Regex("(\\d{2}):(\\d{2}):(\\d{2})([,.])(\\d{3})")
        return pattern.replace(content) { match ->
            val h = match.groupValues[1].toLong()
            val m = match.groupValues[2].toLong()
            val s = match.groupValues[3].toLong()
            val sep = match.groupValues[4]
            val ms = match.groupValues[5].toLong()
            val totalMs = ((h * 3600 + m * 60 + s) * 1000 + ms + delayMs).coerceAtLeast(0L)
            val nh = totalMs / 3_600_000
            val nm = (totalMs % 3_600_000) / 60_000
            val ns = (totalMs % 60_000) / 1000
            val nms = totalMs % 1000
            String.format(Locale.US, "%02d:%02d:%02d%s%03d", nh, nm, ns, sep, nms)
        }
    }

    private fun buildMediaItem(entry: VideoQueueEntry, sub: ExternalSubtitleEntity?): MediaItem {
        val builder = MediaItem.Builder()
            .setMediaId(entry.uri)
            .setUri(Uri.parse(entry.uri))
            .setMediaMetadata(MediaMetadata.Builder().setTitle(entry.title).build())

        if (sub != null) {
            val subConfig = MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.subtitleUri))
                .setMimeType(sub.mimeType)
                .setLanguage("und")
                .setLabel(sub.displayName)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
            builder.setSubtitleConfigurations(listOf(subConfig))
        }
        return builder.build()
    }

    private fun parseTracks(tracks: Tracks, exo: ExoPlayer) {
        val audioList = mutableListOf<TrackOption>()
        val subList = mutableListOf<TrackOption>()

        tracks.groups.forEachIndexed { groupIdx, group ->
            if (group.type == C.TRACK_TYPE_AUDIO) {
                for (trackIdx in 0 until group.length) {
                    val format = group.getTrackFormat(trackIdx)
                    val lang = format.language?.takeIf { it != "und" }
                    val langDisplay = lang?.let { Locale.forLanguageTag(it).displayLanguage }?.takeIf { it.isNotBlank() }
                    val label = format.label?.takeIf { it.isNotBlank() }
                        ?: langDisplay
                        ?: "Audio Track ${audioList.size + 1}"
                    val channels = if (format.channelCount > 0) "${format.channelCount}ch" else null
                    val fullLabel = listOfNotNull(label, channels).joinToString(" · ")
                    audioList.add(
                        TrackOption(
                            id = "a_${groupIdx}_$trackIdx",
                            groupIndex = groupIdx,
                            trackIndex = trackIdx,
                            label = fullLabel,
                            language = langDisplay,
                            codec = format.sampleMimeType?.substringAfter('/')?.uppercase(),
                            isSupported = group.isTrackSupported(trackIdx),
                            isSelected = group.isTrackSelected(trackIdx),
                        ),
                    )
                }
            } else if (group.type == C.TRACK_TYPE_TEXT) {
                for (trackIdx in 0 until group.length) {
                    val format = group.getTrackFormat(trackIdx)
                    val lang = format.language?.takeIf { it != "und" }
                    val langDisplay = lang?.let { Locale.forLanguageTag(it).displayLanguage }?.takeIf { it.isNotBlank() }
                    val label = format.label?.takeIf { it.isNotBlank() }
                        ?: langDisplay
                        ?: "Subtitle ${subList.size + 1}"
                    subList.add(
                        TrackOption(
                            id = "s_${groupIdx}_$trackIdx",
                            groupIndex = groupIdx,
                            trackIndex = trackIdx,
                            label = label,
                            language = langDisplay,
                            codec = format.sampleMimeType?.substringAfter('/')?.uppercase(),
                            isSupported = group.isTrackSupported(trackIdx),
                            isSelected = group.isTrackSelected(trackIdx),
                        ),
                    )
                }
            }
        }

        val hasAudioOverride = exo.trackSelectionParameters.overrides.keys.any { it.type == C.TRACK_TYPE_AUDIO }
        val subsDisabled = exo.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)

        _uiState.update {
            it.copy(
                audioTracks = audioList,
                isAudioAuto = !hasAudioOverride,
                subtitleTracks = subList,
                areSubtitlesEnabled = !subsDisabled,
            )
        }
    }

    private fun startPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = scope.launch {
            var tickCounter = 0
            while (isActive) {
                val exo = player ?: break
                val pos = exo.currentPosition.coerceAtLeast(0L)
                val dur = exo.duration.takeIf { it > 0L } ?: _uiState.value.durationMs
                _uiState.update { it.copy(positionMs = pos, durationMs = dur) }
                tickCounter++
                if (tickCounter % 10 == 0 && exo.isPlaying) {
                    persistCurrentPosition()
                }
                delay(300L)
            }
        }
    }

    private fun persistCurrentPosition(completed: Boolean = false) {
        val exo = player ?: return
        val entry = _uiState.value.currentEntry ?: return
        val dur = exo.duration.takeIf { it > 0L } ?: entry.durationMs
        val pos = if (completed) 0L else exo.currentPosition.coerceAtLeast(0L)
        scope.launch(Dispatchers.IO) {
            historyRepository.updatePosition(entry.uri, pos, dur)
        }
    }

    private fun isDelaySupportedForSubtitle(mimeType: String?): Boolean {
        return mimeType == MimeTypes.APPLICATION_SUBRIP || mimeType == MimeTypes.TEXT_VTT
    }

    private fun detectSubtitleMime(name: String, contentType: String?): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "srt" -> MimeTypes.APPLICATION_SUBRIP
            "vtt" -> MimeTypes.TEXT_VTT
            "ttml", "dfxp" -> MimeTypes.APPLICATION_TTML
            "ssa", "ass" -> MimeTypes.TEXT_SSA
            else -> when {
                contentType?.contains("vtt") == true -> MimeTypes.TEXT_VTT
                contentType?.contains("ttml") == true -> MimeTypes.APPLICATION_TTML
                contentType?.contains("ssa") == true || contentType?.contains("ass") == true -> MimeTypes.TEXT_SSA
                else -> MimeTypes.APPLICATION_SUBRIP
            }
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull() ?: uri.lastPathSegment
    }
}
