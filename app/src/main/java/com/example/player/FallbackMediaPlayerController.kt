package com.example.player

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Build
import android.view.SurfaceHolder

class FallbackMediaPlayerController(
    private val context: Context,
    private val onPrepared: (durationMs: Long, isSeekable: Boolean, videoWidth: Int, videoHeight: Int) -> Unit,
    private val onSeekComplete: (positionMs: Long) -> Unit,
    private val onCompletion: () -> Unit,
    private val onError: (reason: String) -> Unit,
) {
    private var mediaPlayer: MediaPlayer? = null
    private var surfaceHolder: SurfaceHolder? = null

    @Volatile
    var isPrepared: Boolean = false
        private set

    @Volatile
    var isSeekable: Boolean = false
        private set

    private var notSeekableReported: Boolean = false
    private var desiredSpeed: Float = 1.0f
    private var pendingStartPosMs: Long = 0L
    private var startPlayingWhenReady: Boolean = true

    fun attachSurfaceHolder(holder: SurfaceHolder?) {
        surfaceHolder = holder
        val mp = mediaPlayer ?: return
        runCatching {
            if (holder != null && holder.surface?.isValid == true) {
                mp.setDisplay(holder)
            } else {
                mp.setDisplay(null)
            }
        }
    }

    fun prepare(
        uriString: String,
        startPosMs: Long,
        playWhenReady: Boolean,
        speed: Float,
    ) {
        release()
        notSeekableReported = false
        isPrepared = false
        isSeekable = false
        pendingStartPosMs = startPosMs.coerceAtLeast(0L)
        startPlayingWhenReady = playWhenReady
        desiredSpeed = speed.coerceIn(0.25f, 2.0f)

        val mp = MediaPlayer()
        mediaPlayer = mp

        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build(),
            )
            surfaceHolder?.takeIf { it.surface?.isValid == true }?.let { mp.setDisplay(it) }

            mp.setOnInfoListener { _, what, _ ->
                if (what == MediaPlayer.MEDIA_INFO_NOT_SEEKABLE) {
                    notSeekableReported = true
                    isSeekable = false
                }
                false
            }

            mp.setOnSeekCompleteListener { player ->
                val pos = runCatching { player.currentPosition.toLong().coerceAtLeast(0L) }.getOrDefault(0L)
                onSeekComplete(pos)
            }

            mp.setOnCompletionListener {
                onCompletion()
            }

            mp.setOnErrorListener { _, what, extra ->
                isPrepared = false
                isSeekable = false
                onError("Android MediaPlayer fallback error ($what / $extra).")
                true
            }

            mp.setOnPreparedListener { player ->
                isPrepared = true
                val dur = runCatching { player.duration.toLong() }.getOrDefault(-1L).coerceAtLeast(0L)
                val seekable = dur > 0L && !notSeekableReported
                isSeekable = seekable

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && desiredSpeed != 1.0f) {
                    runCatching {
                        player.playbackParams = PlaybackParams().setSpeed(desiredSpeed)
                    }
                }

                if (pendingStartPosMs > 0L && seekable) {
                    seekInternal(player, pendingStartPosMs)
                }
                if (startPlayingWhenReady) {
                    runCatching { player.start() }
                }
                val vw = runCatching { player.videoWidth }.getOrDefault(0)
                val vh = runCatching { player.videoHeight }.getOrDefault(0)
                onPrepared(dur, seekable, vw, vh)
            }

            val parsed = Uri.parse(uriString)
            if (parsed.scheme == "http" || parsed.scheme == "https") {
                mp.setDataSource(uriString)
            } else {
                mp.setDataSource(context, parsed)
            }
            mp.prepareAsync()
        } catch (t: Throwable) {
            release()
            onError(t.message ?: "Android MediaPlayer could not open this file.")
        }
    }

    fun play() {
        val mp = mediaPlayer ?: return
        if (isPrepared && !isPlaying()) {
            runCatching { mp.start() }
        }
        startPlayingWhenReady = true
    }

    fun pause() {
        val mp = mediaPlayer ?: return
        startPlayingWhenReady = false
        if (isPrepared && isPlaying()) {
            runCatching { mp.pause() }
        }
    }

    fun isPlaying(): Boolean {
        val mp = mediaPlayer ?: return false
        return if (isPrepared) runCatching { mp.isPlaying }.getOrDefault(false) else false
    }

    fun currentPositionMs(): Long {
        val mp = mediaPlayer ?: return 0L
        return if (isPrepared) runCatching { mp.currentPosition.toLong().coerceAtLeast(0L) }.getOrDefault(0L) else 0L
    }

    fun durationMs(): Long {
        val mp = mediaPlayer ?: return 0L
        return if (isPrepared) runCatching { mp.duration.toLong().coerceAtLeast(0L) }.getOrDefault(0L) else 0L
    }

    fun seekTo(positionMs: Long): Boolean {
        val mp = mediaPlayer ?: return false
        if (!isPrepared || !isSeekable) return false
        seekInternal(mp, positionMs)
        return true
    }

    fun setSpeed(speed: Float) {
        desiredSpeed = speed.coerceIn(0.25f, 2.0f)
        val mp = mediaPlayer ?: return
        if (isPrepared && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                val wasPlaying = isPlaying()
                mp.playbackParams = PlaybackParams().setSpeed(desiredSpeed)
                if (!wasPlaying && isPlaying()) {
                    mp.pause()
                }
            }
        }
    }

    fun release() {
        val mp = mediaPlayer
        mediaPlayer = null
        isPrepared = false
        isSeekable = false
        if (mp != null) {
            runCatching { mp.setDisplay(null) }
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
    }

    private fun seekInternal(player: MediaPlayer, positionMs: Long) {
        val dur = runCatching { player.duration.toLong() }.getOrDefault(0L)
        val clamped = if (dur > 0L) VideoSeekHelper.clampSeekTarget(positionMs, dur) else positionMs.coerceAtLeast(0L)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            player.seekTo(clamped, MediaPlayer.SEEK_CLOSEST)
        } else {
            player.seekTo(clamped.toInt())
        }
    }
}
