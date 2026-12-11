package com.example.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.example.data.local.db.SavedQueueDao
import com.example.data.local.db.SavedQueueEntity
import com.example.data.preferences.SettingsRepository
import com.example.data.repository.MediaStoreRepository
import com.example.data.repository.PlaybackHistoryRepository
import com.example.domain.model.AudioItem
import com.example.util.PermissionManager
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AudioProgressState(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
)

data class AudioPlaybackUiState(
    val queue: List<AudioItem> = emptyList(),
    val currentIndex: Int = -1,
    val currentItem: AudioItem? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val sleepTimerRemainingMs: Long? = null,
    val sleepTimerDurationMs: Long = 0L,
    val sleepTimerCompleted: Boolean = false,
    val errorMessage: String? = null,
    val lyricsText: String? = null,
    val lyricsSourceLabel: String? = null,
)

class PlaybackStateManager(
    private val context: Context,
    private val savedQueueDao: SavedQueueDao,
    private val settingsRepository: SettingsRepository,
    @Suppress("unused") private val historyRepository: PlaybackHistoryRepository,
    private val mediaStoreRepository: MediaStoreRepository,
    val equalizerController: AudioEqualizerController,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var progressJob: Job? = null
    private var sleepDisplayTickerJob: Job? = null
    private var sleepElapsedDeadlineMs: Long = 0L
    private var playQueueJob: Job? = null
    private var persistQueueJob: Job? = null
    private var pendingAction: ((MediaController) -> Unit)? = null
    private var pendingSleepCommand: Pair<String, Bundle>? = null
    private var cachedQueue: List<AudioItem> = emptyList()

    private val _uiState = MutableStateFlow(AudioPlaybackUiState())
    val uiState: StateFlow<AudioPlaybackUiState> = _uiState.asStateFlow()

    private val _progressState = MutableStateFlow(AudioProgressState())
    val progressState: StateFlow<AudioProgressState> = _progressState.asStateFlow()

    val equalizerState: StateFlow<EqualizerUiState> = equalizerController.state

    fun connect() {
        if (controller != null || controllerFuture != null) return
        val sessionToken = SessionToken(context, ComponentName(context, AudioPlaybackService::class.java))
        val future = MediaController.Builder(context, sessionToken)
            .setListener(object : MediaController.Listener {
                override fun onExtrasChanged(controller: MediaController, extras: Bundle) {
                    applySleepTimerExtras(extras)
                }

                override fun onDisconnected(controller: MediaController) {
                    progressJob?.cancel()
                    sleepDisplayTickerJob?.cancel()
                    this@PlaybackStateManager.controller = null
                    this@PlaybackStateManager.controllerFuture = null
                }
            })
            .buildAsync()
        controllerFuture = future
        future.addListener(
            {
                val mc = try {
                    future.get()
                } catch (_: Throwable) {
                    controllerFuture = null
                    controller = null
                    val pending = pendingAction
                    pendingAction = null
                    pendingSleepCommand = null
                    if (pending != null) {
                        _uiState.update {
                            it.copy(
                                isBuffering = false,
                                errorMessage = "Unable to start audio playback service. Tap Retry.",
                            )
                        }
                    }
                    return@addListener
                }
                controller = mc
                attachControllerListeners(mc)
                syncFromController(mc, rebuildQueue = true)
                applySleepTimerExtras(mc.sessionExtras)
                pendingAction?.let { action ->
                    pendingAction = null
                    action(mc)
                }
                pendingSleepCommand?.let { (cmd, args) ->
                    pendingSleepCommand = null
                    mc.sendCustomCommand(SessionCommand(cmd, Bundle.EMPTY), args)
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    fun disconnect() {
        progressJob?.cancel()
        sleepDisplayTickerJob?.cancel()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
    }

    private fun attachControllerListeners(mc: MediaController) {
        mc.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                val timelineChanged = events.contains(Player.EVENT_TIMELINE_CHANGED)
                syncFromController(mc, rebuildQueue = timelineChanged)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                syncFromController(mc, rebuildQueue = false)
            }

            override fun onPlayerError(error: PlaybackException) {
                val friendly = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                        "Audio file not found. It may have been moved or deleted."
                    PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
                        "Storage permission denied for this audio file."
                    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                    PlaybackException.ERROR_CODE_DECODING_FAILED ->
                        "Unsupported audio codec or corrupted audio stream."
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ->
                        "Unsupported or corrupted audio format."
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                        "Network audio stream unreachable or timed out."
                    else -> "Audio playback error: ${error.errorCodeName}."
                }
                _uiState.update {
                    it.copy(
                        errorMessage = friendly,
                        isPlaying = false,
                        isBuffering = false,
                    )
                }
            }
        })
        startProgressTicker()
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                controller?.let { mc ->
                    if (mc.isPlaying || mc.playbackState == Player.STATE_READY) {
                        val pos = mc.currentPosition.coerceAtLeast(0L)
                        val dur = mc.duration.takeIf { it > 0L }
                            ?: _uiState.value.currentItem?.durationMs
                            ?: 0L
                        val prev = _progressState.value
                        if (prev.positionMs != pos || prev.durationMs != dur) {
                            _progressState.value = AudioProgressState(positionMs = pos, durationMs = dur)
                        }
                    }
                }
                delay(400L)
            }
        }
    }

    private fun syncFromController(mc: MediaController, rebuildQueue: Boolean) {
        val count = mc.mediaItemCount
        if (rebuildQueue || cachedQueue.size != count) {
            cachedQueue = (0 until count).map { idx -> mc.getMediaItemAt(idx).toAudioItem(idx) }
        }
        val currIdx = mc.currentMediaItemIndex.takeIf { it in cachedQueue.indices } ?: -1
        val current = cachedQueue.getOrNull(currIdx)
        val dur = mc.duration.takeIf { it > 0L } ?: (current?.durationMs ?: 0L)
        val pos = mc.currentPosition.coerceAtLeast(0L)

        _progressState.value = AudioProgressState(positionMs = pos, durationMs = dur)

        _uiState.update { prev ->
            val clearLyrics = prev.currentItem?.contentUri != current?.contentUri
            prev.copy(
                queue = cachedQueue,
                currentIndex = currIdx,
                currentItem = current,
                isPlaying = mc.isPlaying,
                isBuffering = mc.playbackState == Player.STATE_BUFFERING,
                durationMs = dur,
                shuffleEnabled = mc.shuffleModeEnabled,
                repeatMode = mc.repeatMode,
                errorMessage = if (mc.playerError == null) null else prev.errorMessage,
                lyricsText = if (clearLyrics) null else prev.lyricsText,
                lyricsSourceLabel = if (clearLyrics) null else prev.lyricsSourceLabel,
            )
        }
    }

    private fun withController(action: (MediaController) -> Unit) {
        val mc = controller
        if (mc != null) {
            action(mc)
        } else {
            pendingAction = action
            connect()
        }
    }

    fun playAudioQueue(items: List<AudioItem>, startIndex: Int = 0, startPositionMs: Long = 0L) {
        if (items.isEmpty()) return
        val safeIndex = startIndex.coerceIn(0, items.lastIndex)
        val target = items[safeIndex]

        playQueueJob?.cancel()
        playQueueJob = scope.launch {
            val uri = runCatching { Uri.parse(target.contentUri) }.getOrNull()
            val scheme = uri?.scheme?.lowercase()
            if (uri == null || target.contentUri.isBlank() || scheme !in setOf("content", "file", "http", "https")) {
                _uiState.update {
                    it.copy(
                        currentItem = target,
                        isPlaying = false,
                        isBuffering = false,
                        errorMessage = "Invalid audio URI: ${target.title}",
                    )
                }
                return@launch
            }

            if (scheme == "content" && target.contentUri.startsWith("content://media/")) {
                val perms = PermissionManager.checkPermissions(context)
                if (!perms.hasAudioAccess) {
                    _uiState.update {
                        it.copy(
                            currentItem = target,
                            isPlaying = false,
                            isBuffering = false,
                            errorMessage = "Audio storage permission is required. Please allow audio access.",
                        )
                    }
                    return@launch
                }
            }

            _uiState.update {
                it.copy(
                    queue = items,
                    currentIndex = safeIndex,
                    currentItem = target,
                    isBuffering = true,
                    durationMs = target.durationMs,
                    errorMessage = null,
                )
            }
            _progressState.value = AudioProgressState(
                positionMs = startPositionMs.coerceAtLeast(0L),
                durationMs = target.durationMs,
            )

            val accessible = mediaStoreRepository.isUriAccessible(target.contentUri)
            if (!accessible) {
                _uiState.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        errorMessage = "Audio file is missing, moved, or no longer accessible.",
                    )
                }
                return@launch
            }

            val mediaItems = withContext(Dispatchers.Default) {
                items.map { it.toMediaItem() }
            }
            cachedQueue = items

            withController { mc ->
                mc.setMediaItems(mediaItems, safeIndex, startPositionMs.coerceAtLeast(0L))
                mc.prepare()
                mc.play()
                persistQueue(items, safeIndex, startPositionMs)
            }
        }
    }

    fun playSingleUri(uriString: String, title: String, artist: String = "External Audio") {
        val item = AudioItem(
            id = uriString.hashCode().toLong(),
            contentUri = uriString,
            title = title,
            artist = artist,
            album = "ZyroPlayer",
            albumId = -1L,
            durationMs = 0L,
            sizeBytes = 0L,
            mimeType = "audio/*",
            dateAddedSec = System.currentTimeMillis() / 1000L,
            dateModifiedSec = System.currentTimeMillis() / 1000L,
            folderName = "External",
            relativePath = "",
            fileName = title,
            albumArtUri = null,
        )
        playAudioQueue(listOf(item), 0, 0L)
    }

    fun togglePlayPause() {
        withController { mc ->
            if (mc.isPlaying) {
                mc.pause()
            } else {
                if (mc.playbackState == Player.STATE_IDLE && mc.mediaItemCount > 0) {
                    mc.prepare()
                }
                mc.play()
            }
        }
    }

    fun pauseIfPlaying() {
        controller?.let { mc ->
            if (mc.isPlaying) mc.pause()
        }
    }

    fun seekTo(positionMs: Long) {
        withController { mc ->
            val clamped = positionMs.coerceAtLeast(0L)
            mc.seekTo(clamped)
            _progressState.update { it.copy(positionMs = clamped) }
        }
    }

    fun skipToNext() {
        withController { mc ->
            if (mc.hasNextMediaItem()) {
                mc.seekToNextMediaItem()
                mc.prepare()
                mc.play()
            }
        }
    }

    fun skipToPrevious() {
        withController { mc ->
            if (mc.currentPosition > 3000L) {
                mc.seekTo(0L)
            } else if (mc.hasPreviousMediaItem()) {
                mc.seekToPreviousMediaItem()
                mc.prepare()
                mc.play()
            } else {
                mc.seekTo(0L)
            }
        }
    }

    fun skipToQueueIndex(index: Int) {
        withController { mc ->
            if (index in 0 until mc.mediaItemCount) {
                mc.seekToDefaultPosition(index)
                mc.prepare()
                mc.play()
            }
        }
    }

    fun addToQueue(item: AudioItem) {
        withController { mc ->
            mc.addMediaItem(item.toMediaItem())
            if (mc.playbackState == Player.STATE_IDLE) {
                mc.prepare()
                mc.play()
            }
            persistCurrentControllerQueue(mc)
        }
    }

    fun playNext(item: AudioItem) {
        withController { mc ->
            if (mc.mediaItemCount == 0) {
                playAudioQueue(listOf(item), 0, 0L)
            } else {
                val insertIndex = (mc.currentMediaItemIndex + 1).coerceIn(0, mc.mediaItemCount)
                mc.addMediaItem(insertIndex, item.toMediaItem())
                persistCurrentControllerQueue(mc)
            }
        }
    }

    fun removeFromQueue(index: Int) {
        withController { mc ->
            if (index in 0 until mc.mediaItemCount) {
                mc.removeMediaItem(index)
                persistCurrentControllerQueue(mc)
            }
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        withController { mc ->
            if (fromIndex in 0 until mc.mediaItemCount && toIndex in 0 until mc.mediaItemCount && fromIndex != toIndex) {
                mc.moveMediaItem(fromIndex, toIndex)
                persistCurrentControllerQueue(mc)
            }
        }
    }

    fun clearQueue() {
        withController { mc ->
            mc.stop()
            mc.clearMediaItems()
            cachedQueue = emptyList()
            _progressState.value = AudioProgressState()
            persistQueueJob?.cancel()
            persistQueueJob = scope.launch(Dispatchers.IO) {
                savedQueueDao.clearSavedQueue()
                settingsRepository.saveQueueState(0, 0L)
            }
        }
    }

    fun toggleShuffle() {
        withController { mc ->
            val newShuffle = !mc.shuffleModeEnabled
            mc.shuffleModeEnabled = newShuffle
            scope.launch(Dispatchers.IO) {
                settingsRepository.updateDefaultShuffle(newShuffle)
            }
        }
    }

    fun cycleRepeatMode() {
        withController { mc ->
            val nextMode = when (mc.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
            mc.repeatMode = nextMode
            scope.launch(Dispatchers.IO) {
                settingsRepository.updateDefaultRepeatMode(nextMode)
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun retryCurrent() {
        val current = _uiState.value.currentItem
        if (controller == null && current != null) {
            playAudioQueue(_uiState.value.queue.ifEmpty { listOf(current) }, _uiState.value.currentIndex.coerceAtLeast(0))
            return
        }
        withController { mc ->
            _uiState.update { it.copy(errorMessage = null, isBuffering = true) }
            mc.prepare()
            mc.play()
        }
    }

    fun startSleepTimer(minutes: Int) {
        startSleepTimerDuration(minutes * 60_000L)
    }

    fun startSleepTimerDuration(durationMs: Long) {
        if (durationMs <= 0L) {
            cancelSleepTimer()
            return
        }
        val args = Bundle().apply {
            putLong(AudioPlaybackService.EXTRA_SLEEP_DURATION_MS, durationMs)
        }
        sendSleepCommand(AudioPlaybackService.CMD_START_SLEEP_TIMER, args)
        sleepElapsedDeadlineMs = SystemClock.elapsedRealtime() + durationMs
        _uiState.update {
            it.copy(
                sleepTimerRemainingMs = durationMs,
                sleepTimerDurationMs = durationMs,
                sleepTimerCompleted = false,
            )
        }
        startSleepDisplayTicker()
    }

    fun resetSleepTimer() {
        val dur = _uiState.value.sleepTimerDurationMs
        if (dur > 0L) {
            sendSleepCommand(AudioPlaybackService.CMD_RESET_SLEEP_TIMER, Bundle.EMPTY)
            sleepElapsedDeadlineMs = SystemClock.elapsedRealtime() + dur
            _uiState.update {
                it.copy(
                    sleepTimerRemainingMs = dur,
                    sleepTimerCompleted = false,
                )
            }
            startSleepDisplayTicker()
        }
    }

    fun cancelSleepTimer() {
        sendSleepCommand(AudioPlaybackService.CMD_CANCEL_SLEEP_TIMER, Bundle.EMPTY)
        sleepDisplayTickerJob?.cancel()
        sleepElapsedDeadlineMs = 0L
        _uiState.update {
            it.copy(
                sleepTimerRemainingMs = null,
                sleepTimerCompleted = false,
            )
        }
    }

    fun dismissSleepTimerCompleted() {
        sendSleepCommand(AudioPlaybackService.CMD_DISMISS_SLEEP_COMPLETED, Bundle.EMPTY)
        _uiState.update { it.copy(sleepTimerCompleted = false) }
    }

    private fun sendSleepCommand(action: String, args: Bundle) {
        val mc = controller
        if (mc != null) {
            mc.sendCustomCommand(SessionCommand(action, Bundle.EMPTY), args)
        } else {
            pendingSleepCommand = action to args
            connect()
        }
    }

    private fun applySleepTimerExtras(extras: Bundle) {
        val active = extras.getBoolean(AudioPlaybackService.EXTRA_SLEEP_ACTIVE, false)
        val remaining = extras.getLong(AudioPlaybackService.EXTRA_SLEEP_REMAINING_MS, 0L)
        val duration = extras.getLong(AudioPlaybackService.EXTRA_SLEEP_DURATION_MS, 0L)
        val deadline = extras.getLong(AudioPlaybackService.EXTRA_SLEEP_ELAPSED_DEADLINE_MS, 0L)
        val completed = extras.getBoolean(AudioPlaybackService.EXTRA_SLEEP_COMPLETED, false)

        if (active && deadline > SystemClock.elapsedRealtime()) {
            sleepElapsedDeadlineMs = deadline
            val exactRem = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            _uiState.update {
                it.copy(
                    sleepTimerRemainingMs = exactRem.takeIf { r -> r > 0L } ?: remaining,
                    sleepTimerDurationMs = if (duration > 0L) duration else it.sleepTimerDurationMs,
                    sleepTimerCompleted = false,
                )
            }
            startSleepDisplayTicker()
        } else {
            sleepDisplayTickerJob?.cancel()
            sleepElapsedDeadlineMs = 0L
            _uiState.update {
                it.copy(
                    sleepTimerRemainingMs = null,
                    sleepTimerDurationMs = if (duration > 0L) duration else it.sleepTimerDurationMs,
                    sleepTimerCompleted = completed,
                )
            }
        }
    }

    private fun startSleepDisplayTicker() {
        sleepDisplayTickerJob?.cancel()
        sleepDisplayTickerJob = scope.launch {
            while (isActive) {
                val deadline = sleepElapsedDeadlineMs
                if (deadline <= 0L) {
                    _uiState.update { it.copy(sleepTimerRemainingMs = null) }
                    break
                }
                val rem = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                if (rem == 0L) {
                    _uiState.update { it.copy(sleepTimerRemainingMs = null) }
                    break
                }
                _uiState.update { it.copy(sleepTimerRemainingMs = rem) }
                delay(500L)
            }
        }
    }

    suspend fun onMediaDeleted(deletedUris: Set<String>) {
        if (deletedUris.isEmpty()) return
        withContext(Dispatchers.IO) {
            deletedUris.forEach { savedQueueDao.deleteByMediaUri(it) }
        }
        val mc = controller
        if (mc != null && mc.mediaItemCount > 0) {
            val currentIdx = mc.currentMediaItemIndex
            val currentUri = mc.currentMediaItem?.mediaId
            val currentDeleted = currentUri != null && deletedUris.contains(currentUri)
            val wasPlaying = mc.isPlaying

            if (currentDeleted) {
                mc.pause()
            }
            for (i in mc.mediaItemCount - 1 downTo 0) {
                val uri = mc.getMediaItemAt(i).mediaId
                if (deletedUris.contains(uri)) {
                    mc.removeMediaItem(i)
                }
            }
            if (mc.mediaItemCount == 0) {
                mc.stop()
                mc.clearMediaItems()
                cachedQueue = emptyList()
                _progressState.value = AudioProgressState()
                _uiState.update {
                    it.copy(
                        queue = emptyList(),
                        currentIndex = -1,
                        currentItem = null,
                        isPlaying = false,
                        isBuffering = false,
                    )
                }
                withContext(Dispatchers.IO) {
                    savedQueueDao.clearSavedQueue()
                    settingsRepository.saveQueueState(0, 0L)
                }
            } else {
                if (currentDeleted) {
                    val safeNext = currentIdx.coerceIn(0, mc.mediaItemCount - 1)
                    mc.seekToDefaultPosition(safeNext)
                    mc.prepare()
                    if (wasPlaying) mc.play()
                }
                syncFromController(mc, rebuildQueue = true)
                persistCurrentControllerQueue(mc)
            }
        } else {
            val filtered = cachedQueue.filterNot { deletedUris.contains(it.contentUri) }
            cachedQueue = filtered
            _uiState.update { prev ->
                val curRemoved = prev.currentItem?.contentUri?.let { deletedUris.contains(it) } == true
                prev.copy(
                    queue = filtered,
                    currentIndex = if (curRemoved) -1 else prev.currentIndex,
                    currentItem = if (curRemoved) null else prev.currentItem,
                    isPlaying = if (curRemoved) false else prev.isPlaying,
                )
            }
        }
    }

    fun setEqualizerEnabled(enabled: Boolean) = equalizerController.setEnabled(enabled)
    fun setEqualizerBandLevel(bandIndex: Int, levelMb: Short) = equalizerController.setBandLevel(bandIndex, levelMb)
    fun applyEqualizerPreset(presetIndex: Int) = equalizerController.applyPreset(presetIndex)

    fun loadExternalLyrics(uri: Uri) {
        scope.launch {
            val raw = mediaStoreRepository.readTextFromUri(uri.toString())
            if (raw.isNullOrBlank()) {
                _uiState.update {
                    it.copy(lyricsText = null, lyricsSourceLabel = "Could not read selected lyrics file.")
                }
            } else {
                val cleaned = formatLrcToReadable(raw)
                _uiState.update {
                    it.copy(lyricsText = cleaned, lyricsSourceLabel = "External lyrics file")
                }
            }
        }
    }

    private fun formatLrcToReadable(raw: String): String {
        val lrcTag = Regex("\\[\\d{1,2}:\\d{2}(?:[.:]\\d{1,3})?]")
        return raw.lines()
            .map { line -> line.replace(lrcTag, "").trim() }
            .filter { line ->
                line.isNotEmpty() && !line.startsWith("[ti:") && !line.startsWith("[ar:") &&
                    !line.startsWith("[al:") && !line.startsWith("[by:")
            }
            .joinToString("\n")
            .ifBlank { raw }
    }

    private fun persistCurrentControllerQueue(mc: MediaController) {
        val items = (0 until mc.mediaItemCount).map { idx -> mc.getMediaItemAt(idx).toAudioItem(idx) }
        cachedQueue = items
        persistQueue(items, mc.currentMediaItemIndex.coerceAtLeast(0), mc.currentPosition.coerceAtLeast(0L))
    }

    private fun persistQueue(items: List<AudioItem>, activeIndex: Int, positionMs: Long) {
        persistQueueJob?.cancel()
        persistQueueJob = scope.launch(Dispatchers.IO) {
            // Cap persisted resumption snapshot to a 500-item window centered around the active track
            // so multi-thousand-song libraries save instantaneously without blocking Room/SQLite.
            val maxSnapshot = 500
            val startIdx = if (items.size > maxSnapshot) {
                (activeIndex - maxSnapshot / 2).coerceIn(0, items.size - maxSnapshot)
            } else 0
            val endIdx = (startIdx + maxSnapshot).coerceAtMost(items.size)
            val snapshot = items.subList(startIdx, endIdx)
            val relativeActive = (activeIndex - startIdx).coerceIn(0, (snapshot.lastIndex).coerceAtLeast(0))

            val entities = snapshot.mapIndexed { idx, item ->
                SavedQueueEntity(
                    positionIndex = idx,
                    mediaUri = item.contentUri,
                    title = item.title,
                    artist = item.artist,
                    album = item.album,
                    durationMs = item.durationMs,
                    albumArtUri = item.albumArtUri,
                )
            }
            savedQueueDao.replaceQueue(entities)
            settingsRepository.saveQueueState(relativeActive, positionMs)
        }
    }

    private fun AudioItem.toMediaItem(): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .apply {
                if (!albumArtUri.isNullOrBlank()) {
                    setArtworkUri(Uri.parse(albumArtUri))
                }
            }
            .setExtras(
                Bundle().apply {
                    putLong("durationMs", durationMs)
                    putString("folderName", folderName)
                },
            )
            .build()

        return MediaItem.Builder()
            .setMediaId(contentUri)
            .setUri(Uri.parse(contentUri))
            .setMediaMetadata(metadata)
            .build()
    }

    private fun MediaItem.toAudioItem(index: Int): AudioItem {
        val uriStr = mediaId.ifBlank { localConfiguration?.uri?.toString().orEmpty() }
        val duration = mediaMetadata.extras?.getLong("durationMs") ?: 0L
        val folder = mediaMetadata.extras?.getString("folderName") ?: "Music"
        return AudioItem(
            id = (uriStr.hashCode() + index).toLong(),
            contentUri = uriStr,
            title = mediaMetadata.title?.toString() ?: "Unknown Track",
            artist = mediaMetadata.artist?.toString() ?: "Unknown Artist",
            album = mediaMetadata.albumTitle?.toString() ?: "Unknown Album",
            albumId = -1L,
            durationMs = duration,
            sizeBytes = 0L,
            mimeType = "audio/*",
            dateAddedSec = 0L,
            dateModifiedSec = 0L,
            folderName = folder,
            relativePath = "",
            fileName = mediaMetadata.title?.toString() ?: "track",
            albumArtUri = mediaMetadata.artworkUri?.toString(),
        )
    }
}
