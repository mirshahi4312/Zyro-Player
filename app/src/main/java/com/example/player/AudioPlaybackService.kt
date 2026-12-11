package com.example.player

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.example.MainActivity
import com.example.R
import com.example.ZyroApplication
import com.example.data.local.db.SavedQueueEntity
import com.example.domain.model.MediaType
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object SleepTimerLogic {
    fun customDurationMs(hours: Int, minutes: Int): Long {
        val h = hours.coerceIn(0, 24).toLong()
        val m = minutes.coerceIn(0, 59).toLong()
        return (h * 60L + m) * 60_000L
    }

    /**
     * Resolves remaining milliseconds from a persisted wall-clock deadline while guarding against
     * backward device clock jumps or stale expired entries.
     */
    fun resolveRestoredRemainingMs(
        wallDeadlineMs: Long,
        configuredDurationMs: Long,
        nowWallMs: Long,
    ): Long {
        if (wallDeadlineMs <= 0L || configuredDurationMs <= 0L) return 0L
        val rawRemaining = wallDeadlineMs - nowWallMs
        if (rawRemaining <= 0L) return 0L
        return rawRemaining.coerceAtMost(configuredDurationMs)
    }
}

@OptIn(UnstableApi::class)
class AudioPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var positionSaveJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var sleepElapsedDeadlineMs: Long = 0L
    private var sleepConfiguredDurationMs: Long = 0L
    private var sleepCompleted: Boolean = false
    private var consecutiveErrors = 0
    private var lastTransitionReason = Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED

    override fun onCreate() {
        super.onCreate()
        val app = application as ZyroApplication

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .build()
            .apply {
                setSmallIcon(R.drawable.ic_zyro_notification)
            }
        setMediaNotificationProvider(notificationProvider)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        exoPlayer = player

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                app.equalizerController.attachToAudioSession(audioSessionId)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    consecutiveErrors = 0
                    app.equalizerController.attachToAudioSession(player.audioSessionId)
                }
                checkSleepTimerExpiryNow()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    consecutiveErrors = 0
                    startPositionSaver(app, player)
                    checkSleepTimerExpiryNow()
                } else {
                    stopPositionSaver(app, player)
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                lastTransitionReason = reason
                // Capture all ExoPlayer state on the Main application thread before switching to Dispatchers.IO.
                val currentPos = player.currentPosition.coerceAtLeast(0L)
                val currentDur = player.duration.takeIf { it > 0L }
                    ?: mediaItem?.mediaMetadata?.extras?.getLong("durationMs")?.coerceAtLeast(0L)
                    ?: 0L
                val activeIndex = player.currentMediaItemIndex.coerceAtLeast(0)

                mediaItem?.let { item ->
                    val uri = item.mediaId.ifBlank { item.localConfiguration?.uri?.toString().orEmpty() }
                    val title = item.mediaMetadata.title?.toString() ?: "Audio"
                    val subtitle = item.mediaMetadata.artist?.toString() ?: "Unknown Artist"
                    val artUri = item.mediaMetadata.artworkUri?.toString()
                    if (uri.isNotBlank()) {
                        serviceScope.launch(Dispatchers.IO) {
                            app.settingsRepository.saveQueueState(activeIndex, currentPos)
                            app.historyRepository.recordPlayback(
                                mediaUri = uri,
                                mediaType = MediaType.AUDIO,
                                title = title,
                                subtitle = subtitle,
                                positionMs = currentPos,
                                durationMs = currentDur,
                                albumArtUri = artUri,
                            )
                        }
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                consecutiveErrors++
                val isAutoAdvance = lastTransitionReason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
                // Only auto-skip when advancing automatically in a multi-track queue and not looping on broken files.
                // If the user explicitly tapped a broken/unsupported item, leave the error on the player so UI surfaces it.
                if (isAutoAdvance && consecutiveErrors < 3 && player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.prepare()
                    player.play()
                }
            }
        })

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            putExtra(EXTRA_OPEN_AUDIO_PLAYER, true)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            1001,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivityPendingIntent)
            .setCallback(ZyroSessionCallback(app))
            .build()

        serviceScope.launch {
            restoreSavedQueueIfEmpty(app, player)
            restoreSavedSleepTimer(app)
        }
    }

    private suspend fun restoreSavedQueueIfEmpty(app: ZyroApplication, player: ExoPlayer) {
        if (player.mediaItemCount > 0 || player.playWhenReady) return

        val settings = app.settingsRepository.settingsFlow.first()
        if (player.mediaItemCount > 0 || player.playWhenReady) return

        player.shuffleModeEnabled = settings.defaultShuffle
        player.repeatMode = settings.defaultRepeatMode.coerceIn(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ALL)

        if (!settings.audioResumeBehavior) return
        val savedItems = withContext(Dispatchers.IO) {
            app.database.savedQueueDao().getSavedQueue()
                .filter { app.mediaStoreRepository.isUriAccessible(it.mediaUri) }
        }
        // Re-verify after IO suspension so we never overwrite a queue the user just started playing.
        if (savedItems.isEmpty() || player.mediaItemCount > 0 || player.playWhenReady) return

        val mediaItems = withContext(Dispatchers.Default) {
            savedItems.map { it.toMediaItem() }
        }
        if (player.mediaItemCount > 0 || player.playWhenReady) return

        val startIndex = settings.activeQueueIndex.coerceIn(0, mediaItems.lastIndex)
        val startPos = settings.activeQueuePositionMs.coerceAtLeast(0L)
        player.setMediaItems(mediaItems, startIndex, startPos)
        player.prepare()
    }

    private fun startPositionSaver(app: ZyroApplication, player: Player) {
        positionSaveJob?.cancel()
        positionSaveJob = serviceScope.launch {
            while (isActive) {
                saveActivePosition(app, player)
                delay(3000L)
            }
        }
    }

    private fun stopPositionSaver(app: ZyroApplication, player: Player) {
        positionSaveJob?.cancel()
        saveActivePosition(app, player)
    }

    private fun saveActivePosition(app: ZyroApplication, player: Player) {
        // Read all ExoPlayer properties on Main thread before dispatching IO.
        val index = player.currentMediaItemIndex.coerceAtLeast(0)
        val pos = player.currentPosition.coerceAtLeast(0L)
        val dur = player.duration.coerceAtLeast(0L)
        val uri = player.currentMediaItem?.mediaId
        serviceScope.launch(Dispatchers.IO) {
            app.settingsRepository.saveQueueState(index, pos)
            if (!uri.isNullOrBlank()) {
                app.historyRepository.updatePosition(uri, pos, dur)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0 || player.playbackState == Player.STATE_ENDED) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        positionSaveJob?.cancel()
        sleepTimerJob?.cancel()
        val app = application as ZyroApplication
        exoPlayer?.let { saveActivePosition(app, it) }
        app.equalizerController.release()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        exoPlayer = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private suspend fun restoreSavedSleepTimer(app: ZyroApplication) {
        val settings = app.settingsRepository.settingsFlow.first()
        val wallDeadline = settings.sleepTimerWallDeadlineMs
        val configuredDur = settings.sleepTimerDurationMs
        if (wallDeadline <= 0L || configuredDur <= 0L) return

        val remaining = SleepTimerLogic.resolveRestoredRemainingMs(
            wallDeadlineMs = wallDeadline,
            configuredDurationMs = configuredDur,
            nowWallMs = System.currentTimeMillis(),
        )
        if (remaining > 0L) {
            startSleepTimerInternal(
                app = app,
                countdownMs = remaining,
                configuredDurationMs = configuredDur,
                persistNewDeadline = false,
            )
        } else {
            withContext(Dispatchers.IO) {
                app.settingsRepository.clearSleepTimer()
            }
            exoPlayer?.let { p ->
                p.playWhenReady = false
                p.pause()
            }
            sleepElapsedDeadlineMs = 0L
            sleepConfiguredDurationMs = 0L
            sleepCompleted = false
            publishSleepTimerExtras()
        }
    }

    private fun startSleepTimerInternal(
        app: ZyroApplication,
        countdownMs: Long,
        configuredDurationMs: Long = countdownMs,
        persistNewDeadline: Boolean = true,
    ) {
        sleepTimerJob?.cancel()
        if (countdownMs <= 0L) {
            cancelSleepTimerInternal(app)
            return
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        sleepElapsedDeadlineMs = nowElapsed + countdownMs
        sleepConfiguredDurationMs = configuredDurationMs.coerceAtLeast(countdownMs)
        sleepCompleted = false

        if (persistNewDeadline) {
            val wallDeadline = System.currentTimeMillis() + countdownMs
            serviceScope.launch(Dispatchers.IO) {
                app.settingsRepository.saveSleepTimer(wallDeadline, sleepConfiguredDurationMs)
            }
        }

        publishSleepTimerExtras()
        sleepTimerJob = serviceScope.launch {
            while (isActive) {
                val rem = (sleepElapsedDeadlineMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                if (rem <= 0L) {
                    triggerSleepTimerExpiry(app)
                    break
                }
                publishSleepTimerExtras()
                delay(rem.coerceAtMost(1000L))
            }
        }
    }

    private fun checkSleepTimerExpiryNow() {
        val deadline = sleepElapsedDeadlineMs
        if (deadline > 0L && SystemClock.elapsedRealtime() >= deadline) {
            triggerSleepTimerExpiry(application as ZyroApplication)
        }
    }

    private fun triggerSleepTimerExpiry(app: ZyroApplication) {
        sleepTimerJob?.cancel()
        sleepElapsedDeadlineMs = 0L
        sleepCompleted = true
        exoPlayer?.let { p ->
            p.playWhenReady = false
            p.pause()
        }
        serviceScope.launch(Dispatchers.IO) {
            app.settingsRepository.clearSleepTimer()
        }
        publishSleepTimerExtras()
    }

    private fun cancelSleepTimerInternal(app: ZyroApplication) {
        sleepTimerJob?.cancel()
        sleepElapsedDeadlineMs = 0L
        sleepCompleted = false
        serviceScope.launch(Dispatchers.IO) {
            app.settingsRepository.clearSleepTimer()
        }
        publishSleepTimerExtras()
    }

    private fun buildSleepTimerExtras(): Bundle {
        val nowElapsed = SystemClock.elapsedRealtime()
        val active = sleepElapsedDeadlineMs > nowElapsed
        val remaining = if (active) (sleepElapsedDeadlineMs - nowElapsed).coerceAtLeast(0L) else 0L
        return Bundle().apply {
            putBoolean(EXTRA_SLEEP_ACTIVE, active)
            putLong(EXTRA_SLEEP_REMAINING_MS, remaining)
            putLong(EXTRA_SLEEP_DURATION_MS, sleepConfiguredDurationMs)
            putLong(EXTRA_SLEEP_ELAPSED_DEADLINE_MS, if (active) sleepElapsedDeadlineMs else 0L)
            putBoolean(EXTRA_SLEEP_COMPLETED, sleepCompleted)
        }
    }

    private fun publishSleepTimerExtras() {
        mediaSession?.setSessionExtras(buildSleepTimerExtras())
    }

    private inner class ZyroSessionCallback(
        private val app: ZyroApplication,
    ) : MediaSession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(SessionCommand(CMD_START_SLEEP_TIMER, Bundle.EMPTY))
                .add(SessionCommand(CMD_CANCEL_SLEEP_TIMER, Bundle.EMPTY))
                .add(SessionCommand(CMD_RESET_SLEEP_TIMER, Bundle.EMPTY))
                .add(SessionCommand(CMD_DISMISS_SLEEP_COMPLETED, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(sessionCommands)
                .build()
        }

        override fun onPostConnect(session: MediaSession, controller: MediaSession.ControllerInfo) {
            session.setSessionExtras(controller, buildSleepTimerExtras())
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                CMD_START_SLEEP_TIMER -> {
                    val durationMs = args.getLong(EXTRA_SLEEP_DURATION_MS, 0L)
                    startSleepTimerInternal(app, durationMs)
                }
                CMD_CANCEL_SLEEP_TIMER -> {
                    cancelSleepTimerInternal(app)
                }
                CMD_RESET_SLEEP_TIMER -> {
                    if (sleepConfiguredDurationMs > 0L) {
                        startSleepTimerInternal(app, sleepConfiguredDurationMs)
                    }
                }
                CMD_DISMISS_SLEEP_COMPLETED -> {
                    sleepCompleted = false
                    publishSleepTimerExtras()
                }
            }
            return SettableFuture.create<SessionResult>().apply {
                set(SessionResult(SessionResult.RESULT_SUCCESS))
            }
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            serviceScope.launch(Dispatchers.IO) {
                try {
                    val saved = app.database.savedQueueDao().getSavedQueue()
                        .filter { app.mediaStoreRepository.isUriAccessible(it.mediaUri) }
                    val settings = app.settingsRepository.settingsFlow.first()
                    if (saved.isEmpty()) {
                        future.setException(IllegalStateException("No accessible saved queue"))
                    } else {
                        val items = saved.map { it.toMediaItem() }
                        val idx = settings.activeQueueIndex.coerceIn(0, items.lastIndex)
                        val pos = settings.activeQueuePositionMs.coerceAtLeast(0L)
                        future.set(MediaSession.MediaItemsWithStartPosition(items, idx, pos))
                    }
                } catch (t: Throwable) {
                    future.setException(t)
                }
            }
            return future
        }
    }

    companion object {
        const val EXTRA_OPEN_AUDIO_PLAYER = "extra_open_audio_player"
        const val CMD_START_SLEEP_TIMER = "com.zyroplayer.CMD_START_SLEEP_TIMER"
        const val CMD_CANCEL_SLEEP_TIMER = "com.zyroplayer.CMD_CANCEL_SLEEP_TIMER"
        const val CMD_RESET_SLEEP_TIMER = "com.zyroplayer.CMD_RESET_SLEEP_TIMER"
        const val CMD_DISMISS_SLEEP_COMPLETED = "com.zyroplayer.CMD_DISMISS_SLEEP_COMPLETED"

        const val EXTRA_SLEEP_ACTIVE = "extra_sleep_active"
        const val EXTRA_SLEEP_REMAINING_MS = "extra_sleep_remaining_ms"
        const val EXTRA_SLEEP_DURATION_MS = "extra_sleep_duration_ms"
        const val EXTRA_SLEEP_ELAPSED_DEADLINE_MS = "extra_sleep_elapsed_deadline_ms"
        const val EXTRA_SLEEP_COMPLETED = "extra_sleep_completed"

        fun SavedQueueEntity.toMediaItem(): MediaItem {
            val metadata = MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .apply {
                    if (!albumArtUri.isNullOrBlank()) {
                        setArtworkUri(Uri.parse(albumArtUri))
                    }
                }
                .setExtras(Bundle().apply { putLong("durationMs", durationMs) })
                .build()

            return MediaItem.Builder()
                .setMediaId(mediaUri)
                .setUri(Uri.parse(mediaUri))
                .setMediaMetadata(metadata)
                .build()
        }
    }
}
