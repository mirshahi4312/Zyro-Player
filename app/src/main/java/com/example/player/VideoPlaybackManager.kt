package com.example.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.view.SurfaceHolder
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
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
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
    val fileName: String = "",
    val sizeBytes: Long = -1L,
    val dateModifiedSec: Long = -1L,
    val mediaStoreId: Long = -1L,
    val mimeType: String = "",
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
    val isSeekable: Boolean = true,
    val seekUnsupportedReason: String? = null,
    val activeEngine: PlaybackEngineKind = PlaybackEngineKind.MEDIA3_EXOPLAYER,
    val diagnosticReport: VideoDiagnosticReport? = null,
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
    val sleepTimerDurationMs: Long = 0L,
    val sleepTimerCompleted: Boolean = false,
    val pendingResumePositionMs: Long? = null,
    val transientNotice: String? = null,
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
    private var fallbackController: FallbackMediaPlayerController? = null
    private var fallbackSurfaceHolder: SurfaceHolder? = null

    private var positionTickerJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var startJob: Job? = null
    private var sleepElapsedDeadlineMs: Long = 0L
    private var lastSleepDurationMs: Long = 0L
    private var pendingSeekTargetMs: Long? = null
    private var pendingSeekSetAtElapsedMs: Long = 0L
    private var currentQueue: List<VideoQueueEntry> = emptyList()
    private var currentExternalSub: ExternalSubtitleEntity? = null

    private var playbackGeneration: Long = 0L
    private var currentInspection: MediaInspectionBundle? = null
    private var latestObservation: ExtractorObservation? = null
    private var currentResumeDecision: ResumeDecision? = null
    private var awaitingResumeChoice: Boolean = false
    private var wasExplicitRestartRequested: Boolean = false
    private var fallbackAttemptedForCurrentItem: Boolean = false
    private var fallbackFailureReason: String? = null
    private var lateSeekAppliedForGeneration: Long = -1L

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
                if (_uiState.value.activeEngine != PlaybackEngineKind.MEDIA3_EXOPLAYER) return
                val bufferingWithPlayIntent = exo.playWhenReady && exo.playbackState == Player.STATE_BUFFERING
                _uiState.update { it.copy(isPlaying = isPlaying || bufferingWithPlayIntent) }
                if (isPlaying) {
                    startPositionTicker()
                } else if (!exo.playWhenReady) {
                    persistCurrentPosition()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (_uiState.value.activeEngine != PlaybackEngineKind.MEDIA3_EXOPLAYER) return
                val exoDur = exo.duration.takeIf { d -> d != C.TIME_UNSET && d > 0L } ?: 0L
                val exoPos = exo.currentPosition.coerceAtLeast(0L)
                val pending = pendingSeekTargetMs
                val isBuffering = playbackState == Player.STATE_BUFFERING
                val elapsedSinceSeek = SystemClock.elapsedRealtime() - pendingSeekSetAtElapsedMs
                val settledOnReady = playbackState == Player.STATE_READY && (
                    pending == null ||
                        kotlin.math.abs(exoPos - pending) < 2_000L ||
                        elapsedSinceSeek > 350L
                    )
                if (settledOnReady) {
                    pendingSeekTargetMs = null
                }
                if (playbackState == Player.STATE_ENDED && exo.repeatMode == Player.REPEAT_MODE_OFF) {
                    exo.playWhenReady = false
                }
                val isEffectivelyPlaying = exo.isPlaying || (exo.playWhenReady && isBuffering)
                val resolvedDur = VideoSeekHelper.resolveDurationMs(exoDur, _uiState.value.durationMs)
                val exoSeekable = if (playbackState == Player.STATE_READY) {
                    val sourceRandomAccess = currentInspection?.source?.isRandomAccessSeekable ?: true
                    exo.isCurrentMediaItemSeekable && (sourceRandomAccess || currentInspection?.source?.isLocalOrContent != true)
                } else {
                    _uiState.value.isSeekable
                }

                // Handle late duration validation if duration wasn't known at startPlayback()
                if (playbackState == Player.STATE_READY && exoDur > 0L && lateSeekAppliedForGeneration != playbackGeneration) {
                    lateSeekAppliedForGeneration = playbackGeneration
                    val pendingPrompt = _uiState.value.pendingResumePositionMs
                    if (pendingPrompt != null) {
                        val validated = ResumeIdentityHelper.validateLateDuration(pendingPrompt, exoDur)
                        if (validated == 0L) {
                            awaitingResumeChoice = false
                            _uiState.update { it.copy(pendingResumePositionMs = null) }
                            exo.play()
                        } else if (validated != null && validated != pendingPrompt) {
                            _uiState.update { it.copy(pendingResumePositionMs = validated) }
                        }
                    }
                    persistDurationIfNeeded(exoDur)
                }

                _uiState.update {
                    it.copy(
                        isPlaying = isEffectivelyPlaying,
                        isBuffering = isBuffering,
                        durationMs = resolvedDur,
                        positionMs = if (settledOnReady) exoPos else (pending ?: it.positionMs),
                        isSeekable = exoSeekable,
                    )
                }
                refreshDiagnosticReport(
                    durationMs = resolvedDur,
                    exoSeekable = if (playbackState == Player.STATE_READY) exo.isCurrentMediaItemSeekable else null,
                )

                if (playbackState == Player.STATE_READY && !exo.isCurrentMediaItemSeekable) {
                    maybeProbeFallbackEngine(
                        startPosMs = exoPos,
                        playWhenReady = exo.playWhenReady,
                        reasonPrefix = "Media3 ExoPlayer reported unseekable stream",
                    )
                }

                if (playbackState == Player.STATE_ENDED) {
                    pendingSeekTargetMs = null
                    persistCurrentPosition(completed = true)
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                if (_uiState.value.activeEngine != PlaybackEngineKind.MEDIA3_EXOPLAYER) return
                when (reason) {
                    Player.DISCONTINUITY_REASON_SEEK -> {
                        val pos = pendingSeekTargetMs ?: newPosition.positionMs.coerceAtLeast(0L)
                        _uiState.update { it.copy(positionMs = pos) }
                    }
                    Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT -> {
                        val pos = newPosition.positionMs.coerceAtLeast(0L)
                        if (exo.playbackState == Player.STATE_READY) {
                            pendingSeekTargetMs = null
                            _uiState.update { it.copy(positionMs = pos) }
                            persistCurrentPosition()
                        }
                    }
                }
            }

            override fun onRenderedFirstFrame() {
                if (_uiState.value.activeEngine != PlaybackEngineKind.MEDIA3_EXOPLAYER) return
                _uiState.update { it.copy(hasRenderedFirstFrame = true) }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (_uiState.value.activeEngine != PlaybackEngineKind.MEDIA3_EXOPLAYER) return
                _uiState.update {
                    it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height)
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                if (_uiState.value.activeEngine != PlaybackEngineKind.MEDIA3_EXOPLAYER) return
                parseTracks(tracks, exo)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (_uiState.value.activeEngine != PlaybackEngineKind.MEDIA3_EXOPLAYER) return
                pendingSeekTargetMs = null
                val idx = exo.currentMediaItemIndex.takeIf { it in currentQueue.indices } ?: -1
                val entry = currentQueue.getOrNull(idx)
                val exoDur = exo.duration.takeIf { d -> d != C.TIME_UNSET && d > 0L } ?: 0L
                val resolvedDur = VideoSeekHelper.resolveDurationMs(exoDur, entry?.durationMs ?: 0L)
                val pos = exo.currentPosition.coerceAtLeast(0L)
                val isPlaylistAdvance = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK

                _uiState.update {
                    it.copy(
                        currentIndex = idx,
                        currentEntry = entry,
                        positionMs = pos,
                        durationMs = resolvedDur,
                        hasRenderedFirstFrame = false,
                        errorMessage = null,
                        transientNotice = null,
                    )
                }
                if (entry != null && isPlaylistAdvance) {
                    // Switching to another video in the queue should inspect its container cleanly
                    val capturedIdx = idx
                    val gen = ++playbackGeneration
                    scope.launch {
                        val inspected = MediaContainerInspector.inspect(
                            context = context,
                            uriString = entry.uri,
                            hintFileName = entry.fileName.ifBlank { entry.title },
                            hintMimeType = entry.mimeType,
                            hintSizeBytes = entry.sizeBytes,
                            hintModifiedSec = entry.dateModifiedSec,
                            hintMediaStoreId = entry.mediaStoreId,
                        )
                        if (gen != playbackGeneration || _uiState.value.currentIndex != capturedIdx) return@launch
                        currentInspection = inspected
                        historyRepository.recordPlayback(
                            mediaUri = entry.uri,
                            mediaType = MediaType.VIDEO,
                            title = entry.title,
                            subtitle = entry.folderName.ifBlank { "Video" },
                            positionMs = pos,
                            durationMs = resolvedDur,
                            fileName = inspected.source.fileName,
                            fileSizeBytes = inspected.source.fileSizeBytes,
                            dateModifiedSec = inspected.source.dateModifiedSec,
                            mediaStoreId = inspected.source.mediaStoreId,
                            preserveExistingPositionIfZero = true,
                        )
                        refreshDiagnosticReport(resolvedDur, null)
                    }
                } else if (entry != null) {
                    // Initial playlist set: preserve any existing non-zero saved position
                    scope.launch(Dispatchers.IO) {
                        historyRepository.recordPlayback(
                            mediaUri = entry.uri,
                            mediaType = MediaType.VIDEO,
                            title = entry.title,
                            subtitle = entry.folderName.ifBlank { "Video" },
                            positionMs = pos,
                            durationMs = resolvedDur,
                            fileName = currentInspection?.source?.fileName ?: entry.fileName,
                            fileSizeBytes = currentInspection?.source?.fileSizeBytes ?: entry.sizeBytes,
                            dateModifiedSec = currentInspection?.source?.dateModifiedSec ?: entry.dateModifiedSec,
                            mediaStoreId = currentInspection?.source?.mediaStoreId ?: entry.mediaStoreId,
                            preserveExistingPositionIfZero = true,
                            explicitlyRestarted = wasExplicitRestartRequested,
                        )
                    }
                }
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                _uiState.update { it.copy(repeatMode = repeatMode) }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (_uiState.value.activeEngine != PlaybackEngineKind.MEDIA3_EXOPLAYER) return
                val isContainerParseFailure = error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
                if (isContainerParseFailure && !fallbackAttemptedForCurrentItem &&
                    currentInspection?.source?.sourceExists == true
                ) {
                    maybeProbeFallbackEngine(
                        startPosMs = _uiState.value.positionMs,
                        playWhenReady = exo.playWhenReady,
                        reasonPrefix = "ExoPlayer container parse failed (${error.errorCodeName})",
                        onFallbackAlsoFailed = { fallbackMsg ->
                            publishExoPlayerError(error, extraDetail = fallbackMsg)
                        },
                    )
                    return
                }
                publishExoPlayerError(error, extraDetail = null)
            }
        })

        player = exo
        return exo
    }

    fun attachFallbackSurfaceHolder(holder: SurfaceHolder?) {
        fallbackSurfaceHolder = holder
        fallbackController?.attachSurfaceHolder(holder)
    }

    fun startPlayback(
        entries: List<VideoQueueEntry>,
        startIndex: Int,
        explicitStartPosMs: Long = -1L,
    ) {
        if (entries.isEmpty()) return
        audioPlaybackStateManager.pauseIfPlaying()

        val safeIndex = startIndex.coerceIn(0, entries.lastIndex)
        currentQueue = entries
        val targetEntry = entries[safeIndex]
        val gen = ++playbackGeneration
        startJob?.cancel()
        releaseFallbackController()

        latestObservation = null
        currentInspection = null
        currentResumeDecision = null
        awaitingResumeChoice = false
        wasExplicitRestartRequested = false
        fallbackAttemptedForCurrentItem = false
        fallbackFailureReason = null
        lateSeekAppliedForGeneration = -1L

        startJob = scope.launch {
            val settings = settingsRepository.settingsFlow.first()
            val inspected = MediaContainerInspector.inspect(
                context = context,
                uriString = targetEntry.uri,
                hintFileName = targetEntry.fileName.ifBlank { targetEntry.title },
                hintMimeType = targetEntry.mimeType,
                hintSizeBytes = targetEntry.sizeBytes,
                hintModifiedSec = targetEntry.dateModifiedSec,
                hintMediaStoreId = targetEntry.mediaStoreId,
            )
            if (gen != playbackGeneration) return@launch
            currentInspection = inspected

            val savedHistory = withContext(Dispatchers.IO) {
                historyRepository.getBestMatchingHistory(
                    mediaUri = targetEntry.uri,
                    mediaType = MediaType.VIDEO,
                    fileName = inspected.source.fileName,
                    fileSizeBytes = inspected.source.fileSizeBytes,
                    dateModifiedSec = inspected.source.dateModifiedSec,
                )
            }
            val savedExtSub = withContext(Dispatchers.IO) {
                externalSubtitleDao.getSubtitleForVideo(targetEntry.uri)
            }
            if (gen != playbackGeneration) return@launch
            currentExternalSub = savedExtSub

            val defaultSize = VideoScreenSizeMode.fromId(settings.defaultScreenSize)
            val resumeBehavior = ResumeBehavior.fromId(settings.videoResumeBehavior)
            val knownDur = VideoSeekHelper.resolveDurationMs(
                targetEntry.durationMs,
                savedHistory?.durationMs ?: 0L,
            )

            val identitySig = MediaIdentitySignature(
                uri = targetEntry.uri,
                fileName = inspected.source.fileName,
                fileSizeBytes = inspected.source.fileSizeBytes,
                dateModifiedSec = inspected.source.dateModifiedSec,
                mediaStoreId = inspected.source.mediaStoreId,
                durationMs = knownDur,
            )
            val decision = ResumeIdentityHelper.evaluateResumeEligibility(
                history = savedHistory,
                current = identitySig,
                behavior = resumeBehavior,
                explicitStartPosMs = explicitStartPosMs,
                sourceExists = inspected.source.sourceExists,
            )
            currentResumeDecision = decision

            var initialPosition = 0L
            var promptPosition: Long? = null
            when (decision) {
                is ResumeDecision.AutoResume -> {
                    initialPosition = decision.positionMs
                    awaitingResumeChoice = false
                    wasExplicitRestartRequested = false
                }
                is ResumeDecision.AskUser -> {
                    initialPosition = 0L
                    promptPosition = decision.positionMs
                    awaitingResumeChoice = true
                    wasExplicitRestartRequested = false
                }
                is ResumeDecision.StartFresh -> {
                    initialPosition = 0L
                    awaitingResumeChoice = false
                    wasExplicitRestartRequested = decision.wasExplicitRestart
                }
            }

            val exo = getOrCreatePlayer()
            val mediaSources = entries.mapIndexed { idx, item ->
                val itemInspection = if (idx == safeIndex) inspected else null
                buildMediaSource(
                    entry = item,
                    sub = if (idx == safeIndex) savedExtSub else null,
                    inspection = itemInspection,
                    generation = gen,
                )
            }

            pendingSeekTargetMs = null
            _uiState.update {
                it.copy(
                    currentEntry = targetEntry,
                    queue = entries,
                    currentIndex = safeIndex,
                    positionMs = initialPosition,
                    durationMs = knownDur.coerceAtLeast(0L),
                    isSeekable = inspected.source.isRandomAccessSeekable || !inspected.source.isLocalOrContent,
                    seekUnsupportedReason = inspected.source.accessFailureReason
                        ?: inspected.probe.containerFailureHint,
                    activeEngine = PlaybackEngineKind.MEDIA3_EXOPLAYER,
                    permanentSpeed = settings.defaultVideoSpeed,
                    isTemp2xActive = false,
                    screenSizeMode = defaultSize,
                    subtitleFontSizeSp = settings.subtitleFontSizeSp,
                    subtitleBottomPaddingFraction = settings.subtitleBottomPaddingFraction,
                    externalSubtitleName = savedExtSub?.displayName,
                    subtitleDelayMs = savedExtSub?.delayMs ?: 0L,
                    subtitleDelaySupported = isDelaySupportedForSubtitle(savedExtSub?.mimeType),
                    pendingResumePositionMs = promptPosition,
                    transientNotice = null,
                    errorMessage = null,
                    hasRenderedFirstFrame = false,
                )
            }
            refreshDiagnosticReport(knownDur, null)

            exo.setPlaybackSpeed(settings.defaultVideoSpeed)
            exo.setMediaSources(mediaSources, safeIndex, initialPosition)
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
                    fileName = inspected.source.fileName,
                    fileSizeBytes = inspected.source.fileSizeBytes,
                    dateModifiedSec = inspected.source.dateModifiedSec,
                    mediaStoreId = inspected.source.mediaStoreId,
                    // Never clobber saved position while awaiting user prompt or starting fresh before playing
                    preserveExistingPositionIfZero = promptPosition != null || (decision is ResumeDecision.StartFresh && !decision.wasExplicitRestart && resumeBehavior == ResumeBehavior.ASK),
                    explicitlyRestarted = wasExplicitRestartRequested,
                )
            }
            startPositionTicker()
        }
    }

    fun confirmResumeFromSaved() {
        val pos = _uiState.value.pendingResumePositionMs ?: return
        awaitingResumeChoice = false
        wasExplicitRestartRequested = false
        val resolvedDur = _uiState.value.durationMs
        val safePos = if (resolvedDur > 0L) VideoSeekHelper.clampSeekTarget(pos, resolvedDur) else pos
        currentResumeDecision = ResumeDecision.AutoResume(
            positionMs = safePos,
            statusLabel = "Resumed from ${com.example.util.Formatters.formatDuration(safePos)}",
        )
        _uiState.update { it.copy(pendingResumePositionMs = null) }
        seekTo(safePos)
        play()
        refreshDiagnosticReport(resolvedDur, player?.isCurrentMediaItemSeekable)
    }

    fun restartFromBeginning() {
        awaitingResumeChoice = false
        wasExplicitRestartRequested = true
        val entry = _uiState.value.currentEntry
        val dur = _uiState.value.durationMs
        currentResumeDecision = ResumeDecision.StartFresh(
            wasExplicitRestart = true,
            statusLabel = "Restarted from beginning by user",
        )
        _uiState.update { it.copy(pendingResumePositionMs = null, positionMs = 0L) }
        seekToInternal(0L, allowWhenPrompting = true)
        play()
        if (entry != null) {
            scope.launch(Dispatchers.IO) {
                historyRepository.markExplicitlyRestarted(
                    mediaUri = entry.uri,
                    title = entry.title,
                    subtitle = entry.folderName.ifBlank { "Video" },
                    durationMs = dur,
                    fileName = currentInspection?.source?.fileName ?: entry.fileName,
                    fileSizeBytes = currentInspection?.source?.fileSizeBytes ?: entry.sizeBytes,
                    dateModifiedSec = currentInspection?.source?.dateModifiedSec ?: entry.dateModifiedSec,
                    mediaStoreId = currentInspection?.source?.mediaStoreId ?: entry.mediaStoreId,
                )
            }
        }
        refreshDiagnosticReport(dur, player?.isCurrentMediaItemSeekable)
    }

    fun togglePlayPause() {
        if (_uiState.value.activeEngine == PlaybackEngineKind.ANDROID_MEDIA_PLAYER_FALLBACK) {
            val mp = fallbackController ?: return
            if (mp.isPlaying()) {
                mp.pause()
                _uiState.update { it.copy(isPlaying = false) }
                persistCurrentPosition()
            } else {
                mp.play()
                _uiState.update { it.copy(isPlaying = true) }
                startPositionTicker()
            }
            return
        }

        val exo = player ?: return
        val activeOrBufferingToPlay = exo.isPlaying || (exo.playWhenReady && exo.playbackState == Player.STATE_BUFFERING)
        if (activeOrBufferingToPlay) {
            exo.pause()
        } else {
            if (exo.playbackState == Player.STATE_ENDED) {
                seekTo(0L)
            }
            if (exo.playbackState == Player.STATE_IDLE) {
                exo.prepare()
            }
            exo.play()
        }
    }

    fun pause() {
        if (_uiState.value.activeEngine == PlaybackEngineKind.ANDROID_MEDIA_PLAYER_FALLBACK) {
            fallbackController?.pause()
            _uiState.update { it.copy(isPlaying = false) }
            persistCurrentPosition()
            return
        }
        player?.pause()
    }

    fun play() {
        if (_uiState.value.activeEngine == PlaybackEngineKind.ANDROID_MEDIA_PLAYER_FALLBACK) {
            fallbackController?.play()
            _uiState.update { it.copy(isPlaying = true) }
            startPositionTicker()
            return
        }
        player?.play()
    }

    fun seekTo(positionMs: Long) {
        seekToInternal(positionMs, allowWhenPrompting = false)
    }

    private fun seekToInternal(positionMs: Long, allowWhenPrompting: Boolean) {
        if (!allowWhenPrompting && awaitingResumeChoice) {
            awaitingResumeChoice = false
            _uiState.update { it.copy(pendingResumePositionMs = null) }
        }
        if (_uiState.value.activeEngine == PlaybackEngineKind.ANDROID_MEDIA_PLAYER_FALLBACK) {
            val mp = fallbackController ?: return
            if (!mp.isSeekable) {
                val reason = _uiState.value.diagnosticReport?.seekFailureReason
                    ?: "Seeking is not supported by this media container."
                _uiState.update { it.copy(transientNotice = reason) }
                return
            }
            val dur = VideoSeekHelper.resolveDurationMs(mp.durationMs(), _uiState.value.durationMs)
            val clamped = VideoSeekHelper.clampSeekTarget(positionMs, dur)
            pendingSeekTargetMs = clamped
            pendingSeekSetAtElapsedMs = SystemClock.elapsedRealtime()
            _uiState.update { it.copy(positionMs = clamped, transientNotice = null) }
            mp.seekTo(clamped)
            persistExplicitPosition(clamped, dur)
            return
        }

        val exo = player ?: return
        if (exo.playbackState == Player.STATE_READY && !_uiState.value.isSeekable) {
            val reason = _uiState.value.diagnosticReport?.seekFailureReason
                ?: "Seeking is not supported by this media container."
            _uiState.update {
                it.copy(transientNotice = reason)
            }
            return
        }
        val exoDur = exo.duration.takeIf { d -> d != C.TIME_UNSET && d > 0L } ?: 0L
        val dur = VideoSeekHelper.resolveDurationMs(exoDur, _uiState.value.durationMs)
        val clamped = VideoSeekHelper.clampSeekTarget(positionMs, dur)

        if (clamped > 3_000L) {
            wasExplicitRestartRequested = false
        }
        pendingSeekTargetMs = clamped
        pendingSeekSetAtElapsedMs = SystemClock.elapsedRealtime()
        _uiState.update { it.copy(positionMs = clamped, transientNotice = null) }
        exo.seekTo(clamped)
        persistExplicitPosition(clamped, dur)
        if (positionTickerJob?.isActive != true) {
            startPositionTicker()
        }
    }

    fun seekBy(deltaMs: Long) {
        val currentBase = when (_uiState.value.activeEngine) {
            PlaybackEngineKind.ANDROID_MEDIA_PLAYER_FALLBACK ->
                pendingSeekTargetMs ?: fallbackController?.currentPositionMs() ?: _uiState.value.positionMs
            PlaybackEngineKind.MEDIA3_EXOPLAYER ->
                pendingSeekTargetMs ?: player?.currentPosition?.coerceAtLeast(0L) ?: _uiState.value.positionMs
        }
        seekTo(currentBase + deltaMs)
    }

    fun clearTransientNotice() {
        _uiState.update { it.copy(transientNotice = null) }
    }

    fun playNextVideo() {
        val nextIdx = _uiState.value.currentIndex + 1
        if (nextIdx in currentQueue.indices) {
            persistCurrentPosition()
            startPlayback(currentQueue, nextIdx)
        }
    }

    fun playPreviousVideo() {
        val pos = currentActivePositionMs()
        val prevIdx = _uiState.value.currentIndex - 1
        if (pos > 4000L) {
            seekTo(0L)
        } else if (prevIdx in currentQueue.indices) {
            persistCurrentPosition()
            startPlayback(currentQueue, prevIdx)
        } else {
            seekTo(0L)
        }
    }

    fun setPermanentSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 2.0f)
        _uiState.update { it.copy(permanentSpeed = clamped, isTemp2xActive = false) }
        if (_uiState.value.activeEngine == PlaybackEngineKind.ANDROID_MEDIA_PLAYER_FALLBACK) {
            fallbackController?.setSpeed(clamped)
        } else {
            player?.setPlaybackSpeed(clamped)
        }
        scope.launch(Dispatchers.IO) {
            settingsRepository.updateDefaultVideoSpeed(clamped)
        }
    }

    fun beginTemporary2xSpeed() {
        if (!_uiState.value.isTemp2xActive) {
            _uiState.update { it.copy(isTemp2xActive = true) }
            if (_uiState.value.activeEngine == PlaybackEngineKind.ANDROID_MEDIA_PLAYER_FALLBACK) {
                fallbackController?.setSpeed(2.0f)
            } else {
                player?.setPlaybackSpeed(2.0f)
            }
        }
    }

    fun endTemporary2xSpeed() {
        if (_uiState.value.isTemp2xActive) {
            val restore = _uiState.value.permanentSpeed
            _uiState.update { it.copy(isTemp2xActive = false) }
            if (_uiState.value.activeEngine == PlaybackEngineKind.ANDROID_MEDIA_PLAYER_FALLBACK) {
                fallbackController?.setSpeed(restore)
            } else {
                player?.setPlaybackSpeed(restore)
            }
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
        val pos = currentActivePositionMs()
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
        startSleepTimerDuration(minutes * 60_000L)
    }

    fun startSleepTimerDuration(durationMs: Long) {
        sleepTimerJob?.cancel()
        if (durationMs <= 0L) {
            sleepElapsedDeadlineMs = 0L
            lastSleepDurationMs = 0L
            _uiState.update {
                it.copy(
                    sleepTimerRemainingMs = null,
                    sleepTimerDurationMs = 0L,
                    sleepTimerCompleted = false,
                )
            }
            return
        }
        lastSleepDurationMs = durationMs
        sleepElapsedDeadlineMs = SystemClock.elapsedRealtime() + durationMs
        _uiState.update {
            it.copy(
                sleepTimerRemainingMs = durationMs,
                sleepTimerDurationMs = durationMs,
                sleepTimerCompleted = false,
            )
        }
        sleepTimerJob = scope.launch {
            while (isActive) {
                val rem = (sleepElapsedDeadlineMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                if (rem == 0L) {
                    sleepElapsedDeadlineMs = 0L
                    pause()
                    _uiState.update {
                        it.copy(
                            sleepTimerRemainingMs = null,
                            sleepTimerCompleted = true,
                        )
                    }
                    break
                }
                _uiState.update { it.copy(sleepTimerRemainingMs = rem) }
                delay(1000L)
            }
        }
    }

    fun resetSleepTimer() {
        val dur = lastSleepDurationMs.takeIf { it > 0L } ?: _uiState.value.sleepTimerDurationMs
        if (dur > 0L) {
            startSleepTimerDuration(dur)
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepElapsedDeadlineMs = 0L
        _uiState.update {
            it.copy(
                sleepTimerRemainingMs = null,
                sleepTimerCompleted = false,
            )
        }
    }

    fun dismissSleepTimerCompleted() {
        _uiState.update { it.copy(sleepTimerCompleted = false) }
    }

    fun onMediaDeleted(deletedUris: Set<String>) {
        if (deletedUris.isEmpty()) return
        val updatedQueue = currentQueue.filterNot { deletedUris.contains(it.uri) }
        val activeUri = _uiState.value.currentEntry?.uri
        val deletedActive = activeUri != null && deletedUris.contains(activeUri)
        currentQueue = updatedQueue

        if (deletedActive) {
            val exo = player
            if (updatedQueue.isEmpty()) {
                positionTickerJob?.cancel()
                sleepTimerJob?.cancel()
                releaseFallbackController()
                exo?.stop()
                exo?.clearMediaItems()
                _uiState.update {
                    it.copy(
                        currentEntry = null,
                        queue = emptyList(),
                        currentIndex = -1,
                        isPlaying = false,
                        isBuffering = false,
                        positionMs = 0L,
                        durationMs = 0L,
                        hasRenderedFirstFrame = false,
                        diagnosticReport = null,
                    )
                }
            } else {
                startPlayback(updatedQueue, _uiState.value.currentIndex.coerceIn(0, updatedQueue.lastIndex))
            }
        } else {
            val exo = player
            if (exo != null) {
                for (i in exo.mediaItemCount - 1 downTo 0) {
                    val uri = exo.getMediaItemAt(i).mediaId
                    if (deletedUris.contains(uri)) {
                        exo.removeMediaItem(i)
                    }
                }
                val newIndex = exo.currentMediaItemIndex.takeIf { it in updatedQueue.indices } ?: -1
                _uiState.update {
                    it.copy(
                        queue = updatedQueue,
                        currentIndex = newIndex,
                        currentEntry = updatedQueue.getOrNull(newIndex),
                    )
                }
            } else {
                _uiState.update { it.copy(queue = updatedQueue) }
            }
        }
    }

    fun retry() {
        val entry = _uiState.value.currentEntry
        if (entry != null && currentQueue.isNotEmpty()) {
            val pos = currentActivePositionMs()
            startPlayback(currentQueue, _uiState.value.currentIndex.coerceAtLeast(0), explicitStartPosMs = pos)
            return
        }
        val exo = player ?: return
        val idx = exo.currentMediaItemIndex.coerceAtLeast(0)
        val pos = exo.currentPosition.coerceAtLeast(0L)
        _uiState.update { it.copy(errorMessage = null) }
        exo.seekTo(idx, pos)
        exo.prepare()
        exo.play()
    }

    fun onAppBackgrounded() {
        persistCurrentPosition()
    }

    fun onHostLeavingPlayerScreen() {
        persistCurrentPosition()
        if (!_uiState.value.audioOnlyBackground) {
            releasePlayer()
        }
    }

    fun releasePlayer() {
        startJob?.cancel()
        positionTickerJob?.cancel()
        sleepTimerJob?.cancel()
        persistCurrentPosition()
        releaseFallbackController()
        player?.release()
        player = null
        _uiState.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                hasRenderedFirstFrame = false,
                audioOnlyBackground = false,
                activeEngine = PlaybackEngineKind.MEDIA3_EXOPLAYER,
                sleepTimerRemainingMs = null,
            )
        }
    }

    private fun maybeProbeFallbackEngine(
        startPosMs: Long,
        playWhenReady: Boolean,
        reasonPrefix: String,
        onFallbackAlsoFailed: ((String) -> Unit)? = null,
    ) {
        val entry = _uiState.value.currentEntry ?: return
        val inspection = currentInspection ?: return
        if (fallbackAttemptedForCurrentItem) {
            onFallbackAlsoFailed?.invoke(fallbackFailureReason ?: reasonPrefix)
            return
        }
        if (inspection.source.isLocalOrContent && !inspection.source.isRandomAccessSeekable) {
            fallbackAttemptedForCurrentItem = true
            fallbackFailureReason = inspection.source.accessFailureReason ?: "Stream does not support random-access seeking."
            refreshDiagnosticReport(_uiState.value.durationMs, player?.isCurrentMediaItemSeekable)
            onFallbackAlsoFailed?.invoke(fallbackFailureReason!!)
            return
        }
        val container = inspection.probe.container
        if (container == DetectedContainer.HLS || container == DetectedContainer.DASH) {
            fallbackAttemptedForCurrentItem = true
            fallbackFailureReason = "Adaptive manifest playback stays on Media3 ExoPlayer."
            onFallbackAlsoFailed?.invoke(fallbackFailureReason!!)
            return
        }

        fallbackAttemptedForCurrentItem = true
        val probeGen = playbackGeneration
        val speed = if (_uiState.value.isTemp2xActive) 2.0f else _uiState.value.permanentSpeed

        val controller = FallbackMediaPlayerController(
            context = context,
            onPrepared = { durMs, mpSeekable, vw, vh ->
                if (probeGen != playbackGeneration) {
                    releaseFallbackController()
                    return@FallbackMediaPlayerController
                }
                if (mpSeekable && durMs > 0L) {
                    // Fallback succeeds where ExoPlayer could not seek or parse!
                    player?.apply {
                        this.playWhenReady = false
                        pause()
                        stop()
                    }
                    fallbackFailureReason = null
                    _uiState.update {
                        it.copy(
                            activeEngine = PlaybackEngineKind.ANDROID_MEDIA_PLAYER_FALLBACK,
                            durationMs = durMs,
                            isSeekable = true,
                            seekUnsupportedReason = null,
                            videoWidth = if (vw > 0) vw else it.videoWidth,
                            videoHeight = if (vh > 0) vh else it.videoHeight,
                            isPlaying = playWhenReady,
                            isBuffering = false,
                            errorMessage = null,
                            hasRenderedFirstFrame = true,
                        )
                    }
                    fallbackController?.attachSurfaceHolder(fallbackSurfaceHolder)
                    refreshDiagnosticReport(
                        durationMs = durMs,
                        exoSeekable = false,
                        fallbackSeekable = true,
                    )
                    startPositionTicker()
                } else if (onFallbackAlsoFailed != null && durMs >= 0L) {
                    // ExoPlayer failed completely, but MediaPlayer can at least play unseekable media
                    player?.stop()
                    fallbackFailureReason = "Platform MediaPlayer opened stream without seek support."
                    _uiState.update {
                        it.copy(
                            activeEngine = PlaybackEngineKind.ANDROID_MEDIA_PLAYER_FALLBACK,
                            durationMs = durMs.coerceAtLeast(it.durationMs),
                            isSeekable = false,
                            seekUnsupportedReason = fallbackFailureReason,
                            videoWidth = if (vw > 0) vw else it.videoWidth,
                            videoHeight = if (vh > 0) vh else it.videoHeight,
                            isPlaying = playWhenReady,
                            isBuffering = false,
                            errorMessage = null,
                            hasRenderedFirstFrame = true,
                        )
                    }
                    fallbackController?.attachSurfaceHolder(fallbackSurfaceHolder)
                    refreshDiagnosticReport(
                        durationMs = durMs.coerceAtLeast(_uiState.value.durationMs),
                        exoSeekable = false,
                        fallbackSeekable = false,
                    )
                    startPositionTicker()
                } else {
                    fallbackFailureReason = "$reasonPrefix; Android MediaPlayer fallback also did not expose seeking."
                    releaseFallbackController()
                    refreshDiagnosticReport(
                        durationMs = _uiState.value.durationMs,
                        exoSeekable = player?.isCurrentMediaItemSeekable,
                        fallbackSeekable = false,
                    )
                    onFallbackAlsoFailed?.invoke(fallbackFailureReason!!)
                }
            },
            onSeekComplete = { posMs ->
                if (probeGen != playbackGeneration) return@FallbackMediaPlayerController
                pendingSeekTargetMs = null
                _uiState.update { it.copy(positionMs = posMs) }
                persistCurrentPosition()
            },
            onCompletion = {
                if (probeGen != playbackGeneration) return@FallbackMediaPlayerController
                _uiState.update { it.copy(isPlaying = false) }
                persistCurrentPosition(completed = true)
            },
            onError = { errReason ->
                if (probeGen != playbackGeneration) return@FallbackMediaPlayerController
                fallbackFailureReason = "$reasonPrefix; $errReason"
                releaseFallbackController()
                refreshDiagnosticReport(
                    durationMs = _uiState.value.durationMs,
                    exoSeekable = player?.isCurrentMediaItemSeekable,
                    fallbackSeekable = false,
                )
                onFallbackAlsoFailed?.invoke(fallbackFailureReason!!)
            },
        )
        fallbackController = controller
        controller.prepare(
            uriString = entry.uri,
            startPosMs = startPosMs,
            playWhenReady = playWhenReady,
            speed = speed,
        )
    }

    private fun publishExoPlayerError(error: PlaybackException, extraDetail: String?) {
        val base = when (error.errorCode) {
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
        val full = if (!extraDetail.isNullOrBlank()) "$base\n$extraDetail" else base
        _uiState.update {
            it.copy(
                errorMessage = full,
                isPlaying = false,
                isBuffering = false,
            )
        }
        refreshDiagnosticReport(
            durationMs = _uiState.value.durationMs,
            exoSeekable = false,
            playerError = base,
        )
    }

    private fun refreshDiagnosticReport(
        durationMs: Long,
        exoSeekable: Boolean?,
        fallbackSeekable: Boolean? = fallbackController?.isSeekable,
        playerError: String? = null,
    ) {
        val decision = currentResumeDecision
        val report = MediaContainerInspector.buildDiagnosticReport(
            inspection = currentInspection,
            observation = latestObservation,
            engineKind = _uiState.value.activeEngine,
            durationMs = durationMs,
            exoSeekable = exoSeekable,
            fallbackSeekable = fallbackSeekable,
            fallbackReasonIfFailed = fallbackFailureReason,
            resumeStatus = decision?.statusLabel ?: "Not initialized",
            resumeFailureReason = decision?.failureReason,
            playerError = playerError,
        )
        _uiState.update {
            it.copy(
                diagnosticReport = report,
                isSeekable = if (exoSeekable != null || _uiState.value.activeEngine == PlaybackEngineKind.ANDROID_MEDIA_PLAYER_FALLBACK) {
                    report.isSeekable
                } else {
                    it.isSeekable
                },
                seekUnsupportedReason = report.seekFailureReason,
            )
        }
    }

    private fun releaseFallbackController() {
        fallbackController?.release()
        fallbackController = null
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

    private fun buildMediaSource(
        entry: VideoQueueEntry,
        sub: ExternalSubtitleEntity?,
        inspection: MediaInspectionBundle?,
        generation: Long,
    ): MediaSource {
        val builder = MediaItem.Builder()
            .setMediaId(entry.uri)
            .setUri(Uri.parse(entry.uri))
            .setMediaMetadata(MediaMetadata.Builder().setTitle(entry.title).build())

        // Provide explicit MIME hint for adaptive manifests so DefaultMediaSourceFactory routes HLS/DASH reliably
        val detected = inspection?.probe?.container
        if (detected == DetectedContainer.HLS) {
            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        } else if (detected == DetectedContainer.DASH) {
            builder.setMimeType(MimeTypes.APPLICATION_MPD)
        }

        if (sub != null) {
            val subConfig = MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.subtitleUri))
                .setMimeType(sub.mimeType)
                .setLanguage("und")
                .setLabel(sub.displayName)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
            builder.setSubtitleConfigurations(listOf(subConfig))
        }

        val mediaItem = builder.build()
        val extractorsFactory = MediaContainerInspector.createExtractorsFactoryFor(inspection) { observation ->
            scope.launch {
                if (generation != playbackGeneration) return@launch
                latestObservation = observation
                refreshDiagnosticReport(
                    durationMs = _uiState.value.durationMs,
                    exoSeekable = if (player?.playbackState == Player.STATE_READY) player?.isCurrentMediaItemSeekable else null,
                )
            }
        }
        return DefaultMediaSourceFactory(context, extractorsFactory).createMediaSource(mediaItem)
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
                if (_uiState.value.activeEngine == PlaybackEngineKind.ANDROID_MEDIA_PLAYER_FALLBACK) {
                    val mp = fallbackController ?: break
                    val rawPos = mp.currentPositionMs()
                    val dur = VideoSeekHelper.resolveDurationMs(mp.durationMs(), _uiState.value.durationMs)
                    val displayPos = pendingSeekTargetMs ?: rawPos
                    val playing = mp.isPlaying()
                    _uiState.update {
                        it.copy(positionMs = displayPos, durationMs = dur, isPlaying = playing)
                    }
                    tickCounter++
                    if (tickCounter % 7 == 0 && playing) {
                        persistCurrentPosition()
                    }
                } else {
                    val exo = player ?: break
                    val rawPos = exo.currentPosition.coerceAtLeast(0L)
                    val exoDur = exo.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                    val dur = VideoSeekHelper.resolveDurationMs(exoDur, _uiState.value.durationMs)
                    val pending = pendingSeekTargetMs
                    val displayPos = if (pending != null) {
                        val elapsedSinceSeek = SystemClock.elapsedRealtime() - pendingSeekSetAtElapsedMs
                        val settledReady = exo.playbackState == Player.STATE_READY &&
                            (kotlin.math.abs(rawPos - pending) < 2_000L || elapsedSinceSeek > 350L)
                        if (settledReady) {
                            pendingSeekTargetMs = null
                            rawPos
                        } else {
                            pending
                        }
                    } else {
                        rawPos
                    }
                    _uiState.update { it.copy(positionMs = displayPos, durationMs = dur) }
                    tickCounter++
                    if (tickCounter % 7 == 0 && exo.isPlaying) {
                        persistCurrentPosition()
                    }
                }
                delay(300L)
            }
        }
    }

    private fun currentActivePositionMs(): Long {
        return when (_uiState.value.activeEngine) {
            PlaybackEngineKind.ANDROID_MEDIA_PLAYER_FALLBACK ->
                fallbackController?.currentPositionMs() ?: _uiState.value.positionMs
            PlaybackEngineKind.MEDIA3_EXOPLAYER ->
                player?.currentPosition?.coerceAtLeast(0L) ?: _uiState.value.positionMs
        }
    }

    private fun persistDurationIfNeeded(durationMs: Long) {
        val entry = _uiState.value.currentEntry ?: return
        if (durationMs <= 0L) return
        scope.launch(Dispatchers.IO) {
            historyRepository.updatePosition(
                mediaUri = entry.uri,
                positionMs = 0L,
                durationMs = durationMs,
                allowResetToZero = false,
                fileName = currentInspection?.source?.fileName ?: entry.fileName,
                fileSizeBytes = currentInspection?.source?.fileSizeBytes ?: entry.sizeBytes,
                dateModifiedSec = currentInspection?.source?.dateModifiedSec ?: entry.dateModifiedSec,
                mediaStoreId = currentInspection?.source?.mediaStoreId ?: entry.mediaStoreId,
            )
        }
    }

    private fun persistExplicitPosition(positionMs: Long, durationMs: Long) {
        val entry = _uiState.value.currentEntry ?: return
        if (awaitingResumeChoice) return
        scope.launch(Dispatchers.IO) {
            historyRepository.updatePosition(
                mediaUri = entry.uri,
                positionMs = positionMs.coerceAtLeast(0L),
                durationMs = durationMs,
                allowResetToZero = wasExplicitRestartRequested,
                fileName = currentInspection?.source?.fileName ?: entry.fileName,
                fileSizeBytes = currentInspection?.source?.fileSizeBytes ?: entry.sizeBytes,
                dateModifiedSec = currentInspection?.source?.dateModifiedSec ?: entry.dateModifiedSec,
                mediaStoreId = currentInspection?.source?.mediaStoreId ?: entry.mediaStoreId,
            )
        }
    }

    fun persistCurrentPosition(completed: Boolean = false) {
        if (awaitingResumeChoice && !completed) return
        val entry = _uiState.value.currentEntry ?: return
        val dur = when (_uiState.value.activeEngine) {
            PlaybackEngineKind.ANDROID_MEDIA_PLAYER_FALLBACK ->
                VideoSeekHelper.resolveDurationMs(fallbackController?.durationMs() ?: 0L, _uiState.value.durationMs)
            PlaybackEngineKind.MEDIA3_EXOPLAYER -> {
                val exo = player ?: return
                val exoDur = exo.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                VideoSeekHelper.resolveDurationMs(exoDur, _uiState.value.durationMs)
            }
        }
        val pos = if (completed) 0L else (pendingSeekTargetMs ?: currentActivePositionMs()).coerceAtLeast(0L)
        scope.launch(Dispatchers.IO) {
            historyRepository.updatePosition(
                mediaUri = entry.uri,
                positionMs = pos,
                durationMs = dur,
                allowResetToZero = completed || wasExplicitRestartRequested,
                fileName = currentInspection?.source?.fileName ?: entry.fileName,
                fileSizeBytes = currentInspection?.source?.fileSizeBytes ?: entry.sizeBytes,
                dateModifiedSec = currentInspection?.source?.dateModifiedSec ?: entry.dateModifiedSec,
                mediaStoreId = currentInspection?.source?.mediaStoreId ?: entry.mediaStoreId,
            )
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
