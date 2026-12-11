package com.example.ui.screens

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.util.Rational
import android.util.TypedValue
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.domain.model.OrientationPreference
import com.example.domain.model.VideoScreenSizeMode
import com.example.player.VideoGestureMath
import com.example.player.VideoGestureMode
import com.example.player.VideoSeekHelper
import com.example.ui.components.SleepTimerDialog
import com.example.ui.viewmodel.ZyroViewModel
import com.example.util.Formatters
import kotlinx.coroutines.delay

private enum class GestureHudType { VOLUME, BRIGHTNESS }

private data class GestureHudOverlayState(
    val type: GestureHudType,
    val percentage: Int,
    val fraction: Float,
    val isDragging: Boolean,
)

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VideoPlayerScreen(
    viewModel: ZyroViewModel,
    isInPipMode: Boolean,
    onExitPlayer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val view = LocalView.current
    val videoManager = viewModel.videoPlaybackManager
    val uiState by viewModel.videoUiState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val bookmarks by videoManager.observeBookmarksForCurrent().collectAsStateWithLifecycle(initialValue = emptyList())

    val exoPlayer = remember { videoManager.getOrCreatePlayer() }
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    val initialWindowBrightness = remember(activity) {
        activity?.window?.attributes?.screenBrightness
            ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    }

    var controlsVisible by remember { mutableStateOf(true) }
    var gestureHudText by remember { mutableStateOf<String?>(null) }
    var levelHudState by remember { mutableStateOf<GestureHudOverlayState?>(null) }
    var dragSeekPreviewMs by remember { mutableStateOf<Long?>(null) }
    var isScrubbing by remember { mutableStateOf(false) }
    var hasScrubbed by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableFloatStateOf(0f) }

    var showSpeedSheet by remember { mutableStateOf(false) }
    var showAudioSheet by remember { mutableStateOf(false) }
    var showSubtitleSheet by remember { mutableStateOf(false) }
    var showBookmarksSheet by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }

    val latestUiState by rememberUpdatedState(uiState)
    val latestGesturesEnabled by rememberUpdatedState(settings.gesturesEnabled)
    val latestDoubleTapSeekSec by rememberUpdatedState(settings.doubleTapSeekSeconds)
    val latestLongPress2xEnabled by rememberUpdatedState(settings.longPress2xEnabled)

    val subtitlePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let { videoManager.loadExternalSubtitle(it) }
    }

    // Apply orientation preference & immersive bars on entry, and restore orientation, bars, and window brightness on exit
    DisposableEffect(activity, settings.videoOrientation) {
        val pref = OrientationPreference.fromId(settings.videoOrientation)
        activity?.requestedOrientation = when (pref) {
            OrientationPreference.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            OrientationPreference.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            OrientationPreference.AUTO -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }

        val window = activity?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }

        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            if (window != null) {
                val lp = window.attributes
                lp.screenBrightness = initialWindowBrightness
                window.attributes = lp
                val controller = WindowCompat.getInsetsController(window, view)
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // Auto-hide controls while playing
    LaunchedEffect(controlsVisible, uiState.isPlaying, isScrubbing) {
        if (controlsVisible && uiState.isPlaying && !isScrubbing) {
            delay(3600L)
            controlsVisible = false
        }
    }

    // Surface unseekable-container / transient notices
    LaunchedEffect(uiState.transientNotice) {
        uiState.transientNotice?.let { notice ->
            gestureHudText = notice
            delay(1800L)
            videoManager.clearTransientNotice()
        }
    }

    // Auto-clear transient text HUD
    LaunchedEffect(gestureHudText) {
        if (gestureHudText != null) {
            delay(1200L)
            gestureHudText = null
        }
    }

    // Auto-hide volume/brightness HUD shortly after drag finishes
    LaunchedEffect(levelHudState?.isDragging, levelHudState?.percentage, levelHudState?.type) {
        val current = levelHudState
        if (current != null && !current.isDragging) {
            delay(900L)
            levelHudState = null
        }
    }

    BackHandler {
        videoManager.onHostLeavingPlayerScreen()
        onExitPlayer()
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("video_player_screen"),
    ) {
        val totalWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val totalHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val edgeGuardPx = with(LocalDensity.current) { 24.dp.toPx() }

        // Real ExoPlayer Surface + SubtitleView
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    player = exoPlayer
                    keepScreenOn = true
                }
            },
            update = { playerView ->
                if (playerView.player !== exoPlayer) {
                    playerView.player = exoPlayer
                }
                playerView.keepScreenOn = uiState.isPlaying
                playerView.resizeMode = when (uiState.screenSizeMode) {
                    VideoScreenSizeMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    VideoScreenSizeMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    VideoScreenSizeMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                }
                playerView.subtitleView?.apply {
                    setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, uiState.subtitleFontSizeSp)
                    setBottomPaddingFraction(uiState.subtitleBottomPaddingFraction)
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Gesture capture layer (Tap, Double Tap Left/Right, Long Press 2x, Horizontal Drag Seek, Left Brightness, Right Volume)
        if (!isInPipMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                tryAwaitRelease()
                                videoManager.endTemporary2xSpeed()
                            },
                            onTap = {
                                controlsVisible = !controlsVisible
                            },
                            onDoubleTap = { offset ->
                                if (!latestGesturesEnabled) return@detectTapGestures
                                val seekMs = latestDoubleTapSeekSec * 1000L
                                if (offset.x < totalWidthPx / 2f) {
                                    videoManager.seekBy(-seekMs)
                                    gestureHudText = "-${latestDoubleTapSeekSec}s"
                                } else {
                                    videoManager.seekBy(seekMs)
                                    gestureHudText = "+${latestDoubleTapSeekSec}s"
                                }
                            },
                            onLongPress = {
                                if (latestGesturesEnabled && latestLongPress2xEnabled) {
                                    videoManager.beginTemporary2xSpeed()
                                }
                            },
                        )
                    }
                    .pointerInput(totalWidthPx, totalHeightPx, edgeGuardPx) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (!latestGesturesEnabled) return@awaitEachGesture
                            // Ignore gestures initiated in system edge swipe strips
                            if (down.position.y < edgeGuardPx || down.position.y > totalHeightPx - edgeGuardPx) {
                                return@awaitEachGesture
                            }

                            val startX = down.position.x
                            val startY = down.position.y
                            var totalDx = 0f
                            var totalDy = 0f
                            var mode = VideoGestureMode.NONE
                            val touchSlop = viewConfiguration.touchSlop
                            val gestureSpanPx = (totalHeightPx * 0.65f).coerceAtLeast(120f)

                            // Horizontal seek state
                            var startSeekPosMs = 0L
                            var effectiveDurationMs = 0L

                            // Right volume state
                            val minVol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                audioManager.getStreamMinVolume(AudioManager.STREAM_MUSIC)
                            } else 0
                            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(minVol + 1)
                            var volAccum = 0f
                            var lastAppliedVol = -1

                            // Left brightness state
                            var brightnessFrac = 0.5f

                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.changes.size > 1) {
                                    // Cancel active single-finger gesture safely if multi-touch begins
                                    break
                                }
                                val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull() ?: break
                                if (!change.pressed) {
                                    break
                                }
                                if (change.isConsumed) {
                                    break
                                }

                                val delta = change.positionChange()
                                totalDx += delta.x
                                totalDy += delta.y

                                if (mode == VideoGestureMode.NONE) {
                                    val candidate = VideoGestureMath.classifyDragMode(
                                        startX = startX,
                                        totalWidthPx = totalWidthPx,
                                        dx = totalDx,
                                        dy = totalDy,
                                        touchSlopPx = touchSlop,
                                    )
                                    if (candidate != VideoGestureMode.NONE) {
                                        mode = candidate
                                        videoManager.endTemporary2xSpeed()
                                        when (mode) {
                                            VideoGestureMode.HORIZONTAL_SEEK -> {
                                                val exoDur = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                                                effectiveDurationMs = VideoSeekHelper.resolveDurationMs(exoDur, latestUiState.durationMs)
                                                startSeekPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                                                if (effectiveDurationMs > 0L) {
                                                    val deltaMs = ((totalDx / totalWidthPx) * 90_000f).toLong()
                                                    dragSeekPreviewMs = VideoSeekHelper.clampSeekTarget(startSeekPosMs + deltaMs, effectiveDurationMs)
                                                }
                                            }
                                            VideoGestureMode.RIGHT_VOLUME -> {
                                                val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                                lastAppliedVol = curVol
                                                volAccum = curVol.toFloat()
                                                val pct = VideoGestureMath.volumePercentage(curVol, minVol, maxVol)
                                                levelHudState = GestureHudOverlayState(
                                                    type = GestureHudType.VOLUME,
                                                    percentage = pct,
                                                    fraction = pct / 100f,
                                                    isDragging = true,
                                                )
                                            }
                                            VideoGestureMode.LEFT_BRIGHTNESS -> {
                                                val curWin = activity?.window?.attributes?.screenBrightness
                                                    ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                                                val sysBrightness = runCatching {
                                                    Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
                                                }.getOrNull()
                                                brightnessFrac = VideoGestureMath.initialBrightnessFraction(curWin, sysBrightness)
                                                val res = VideoGestureMath.applyBrightnessDragDelta(brightnessFrac, delta.y, gestureSpanPx)
                                                brightnessFrac = res.fraction
                                                activity?.window?.let { win ->
                                                    val lp = win.attributes
                                                    lp.screenBrightness = res.windowBrightness
                                                    win.attributes = lp
                                                }
                                                levelHudState = GestureHudOverlayState(
                                                    type = GestureHudType.BRIGHTNESS,
                                                    percentage = res.percentage,
                                                    fraction = res.fraction,
                                                    isDragging = true,
                                                )
                                            }
                                            VideoGestureMode.NONE -> Unit
                                        }
                                        change.consume()
                                    }
                                } else {
                                    change.consume()
                                    when (mode) {
                                        VideoGestureMode.HORIZONTAL_SEEK -> {
                                            if (effectiveDurationMs > 0L) {
                                                val deltaMs = ((totalDx / totalWidthPx) * 90_000f).toLong()
                                                dragSeekPreviewMs = VideoSeekHelper.clampSeekTarget(startSeekPosMs + deltaMs, effectiveDurationMs)
                                            }
                                        }
                                        VideoGestureMode.RIGHT_VOLUME -> {
                                            val res = VideoGestureMath.applyVolumeDragDelta(
                                                currentAccumulator = volAccum,
                                                deltaY = delta.y,
                                                gestureSpanPx = gestureSpanPx,
                                                minVolume = minVol,
                                                maxVolume = maxVol,
                                            )
                                            volAccum = res.accumulator
                                            if (res.streamStep != lastAppliedVol) {
                                                lastAppliedVol = res.streamStep
                                                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, res.streamStep, 0)
                                            }
                                            levelHudState = GestureHudOverlayState(
                                                type = GestureHudType.VOLUME,
                                                percentage = res.percentage,
                                                fraction = res.percentage / 100f,
                                                isDragging = true,
                                            )
                                        }
                                        VideoGestureMode.LEFT_BRIGHTNESS -> {
                                            val res = VideoGestureMath.applyBrightnessDragDelta(
                                                currentFraction = brightnessFrac,
                                                deltaY = delta.y,
                                                gestureSpanPx = gestureSpanPx,
                                            )
                                            brightnessFrac = res.fraction
                                            activity?.window?.let { win ->
                                                val lp = win.attributes
                                                lp.screenBrightness = res.windowBrightness
                                                win.attributes = lp
                                            }
                                            levelHudState = GestureHudOverlayState(
                                                type = GestureHudType.BRIGHTNESS,
                                                percentage = res.percentage,
                                                fraction = res.fraction,
                                                isDragging = true,
                                            )
                                        }
                                        VideoGestureMode.NONE -> Unit
                                    }
                                }
                            }

                            // Finish gesture cleanly
                            when (mode) {
                                VideoGestureMode.HORIZONTAL_SEEK -> {
                                    dragSeekPreviewMs?.let { target ->
                                        videoManager.seekTo(target)
                                    }
                                    dragSeekPreviewMs = null
                                }
                                VideoGestureMode.RIGHT_VOLUME,
                                VideoGestureMode.LEFT_BRIGHTNESS -> {
                                    levelHudState = levelHudState?.copy(isDragging = false)
                                }
                                VideoGestureMode.NONE -> Unit
                            }
                        }
                    },
            )
        }

        // Buffering spinner
        if (uiState.isBuffering && uiState.errorMessage == null) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        // VLC-style Volume / Brightness Gesture HUD Overlay
        val activeLevelHud = levelHudState
        if (activeLevelHud != null && !isInPipMode) {
            val isVol = activeLevelHud.type == GestureHudType.VOLUME
            val icon = if (isVol) {
                when {
                    activeLevelHud.percentage <= 0 -> Icons.AutoMirrored.Rounded.VolumeOff
                    activeLevelHud.percentage < 45 -> Icons.AutoMirrored.Rounded.VolumeDown
                    else -> Icons.AutoMirrored.Rounded.VolumeUp
                }
            } else {
                when {
                    activeLevelHud.percentage < 30 -> Icons.Rounded.BrightnessLow
                    activeLevelHud.percentage < 70 -> Icons.Rounded.BrightnessMedium
                    else -> Icons.Rounded.BrightnessHigh
                }
            }
            val accent = if (isVol) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
            Surface(
                color = Color(0xD9090B12),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(176.dp)
                    .testTag("video_gesture_hud"),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = if (isVol) "Volume" else "Brightness",
                        tint = accent,
                        modifier = Modifier.size(32.dp),
                    )
                    Text(
                        text = if (isVol) "Volume ${activeLevelHud.percentage}%" else "Brightness ${activeLevelHud.percentage}%",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                    LinearProgressIndicator(
                        progress = { activeLevelHud.fraction.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = accent,
                        trackColor = Color.White.copy(alpha = 0.2f),
                    )
                }
            }
        }

        // Subtle Feedback Pill for 2x Long Press / Double Tap Seek / Horizontal Swipe Seek
        val feedbackBanner = when {
            uiState.isTemp2xActive -> "2× Speed (Hold)"
            dragSeekPreviewMs != null ->
                "Seek → ${Formatters.formatDuration(dragSeekPreviewMs!!)}"
            gestureHudText != null -> gestureHudText
            else -> null
        }
        if (feedbackBanner != null && !isInPipMode) {
            Surface(
                color = Color(0xCC090B12),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 56.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (uiState.isTemp2xActive) {
                        Icon(Icons.Rounded.FastForward, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    } else if (gestureHudText?.startsWith("-") == true) {
                        Icon(Icons.Rounded.FastRewind, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                    }
                    Text(feedbackBanner, style = MaterialTheme.typography.labelLarge, color = Color.White)
                }
            }
        }

        // Playback Error Overlay
        uiState.errorMessage?.let { err ->
            Surface(
                color = Color(0xE6090B12),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(36.dp))
                    Text("Cannot Play Video", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text(err, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFA8B0C3))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = { videoManager.onHostLeavingPlayerScreen(); onExitPlayer() }) {
                            Text("Back")
                        }
                        Button(onClick = { videoManager.retry() }) {
                            Text("Retry")
                        }
                    }
                }
            }
        }

        // Player Controls Overlay
        AnimatedVisibility(
            visible = controlsVisible && !isInPipMode && uiState.errorMessage == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0xBB090B12),
                            0.25f to Color.Transparent,
                            0.72f to Color.Transparent,
                            1f to Color(0xCC090B12),
                        ),
                    )
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = {
                            videoManager.onHostLeavingPlayerScreen()
                            onExitPlayer()
                        },
                        modifier = Modifier.testTag("video_player_back"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = uiState.currentEntry?.title ?: "Video",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (uiState.videoWidth > 0 && uiState.videoHeight > 0) {
                            Text(
                                text = "${uiState.videoWidth}×${uiState.videoHeight} · ${uiState.permanentSpeed}×",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFA8B0C3),
                            )
                        }
                    }

                    // Screen Orientation toggle
                    IconButton(
                        onClick = {
                            activity?.let { act ->
                                val isLandscape = act.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE ||
                                    resourcesIsLandscape(act)
                                act.requestedOrientation = if (isLandscape) {
                                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                } else {
                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                }
                            }
                        },
                        modifier = Modifier.testTag("video_rotate_button"),
                    ) {
                        Icon(Icons.Rounded.ScreenRotation, contentDescription = "Rotate screen", tint = Color.White)
                    }

                    // Picture-in-Picture (API 26+ when supported)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                        activity?.packageManager?.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) == true
                    ) {
                        IconButton(
                            onClick = {
                                val w = uiState.videoWidth.coerceAtLeast(16)
                                val h = uiState.videoHeight.coerceAtLeast(9)
                                val params = PictureInPictureParams.Builder()
                                    .setAspectRatio(Rational(w, h))
                                    .build()
                                runCatching { activity.enterPictureInPictureMode(params) }
                            },
                            modifier = Modifier.testTag("video_pip_button"),
                        ) {
                            Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = "Picture-in-Picture", tint = Color.White)
                        }
                    }

                    // More Options Menu
                    Box {
                        IconButton(onClick = { showMoreMenu = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "More options", tint = Color.White)
                        }
                        DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        when (uiState.repeatMode) {
                                            Player.REPEAT_MODE_ONE -> "Repeat: One"
                                            Player.REPEAT_MODE_ALL -> "Repeat: All"
                                            else -> "Repeat: Off"
                                        },
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        if (uiState.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                        null,
                                    )
                                },
                                onClick = { showMoreMenu = false; videoManager.cycleRepeatMode() },
                            )
                            DropdownMenuItem(
                                text = { Text("Bookmarks (${bookmarks.size})") },
                                leadingIcon = { Icon(Icons.Rounded.Bookmarks, null) },
                                onClick = { showMoreMenu = false; showBookmarksSheet = true },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (uiState.sleepTimerRemainingMs != null) {
                                            "Sleep Timer (${Formatters.formatDuration(uiState.sleepTimerRemainingMs!!)})"
                                        } else {
                                            "Sleep Timer"
                                        },
                                    )
                                },
                                leadingIcon = { Icon(Icons.Rounded.Bedtime, null) },
                                onClick = { showMoreMenu = false; showSleepTimerDialog = true },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(if (uiState.audioOnlyBackground) "Audio Background: On" else "Audio Background: Off")
                                },
                                leadingIcon = { Icon(Icons.Rounded.Headphones, null) },
                                onClick = {
                                    showMoreMenu = false
                                    val next = !uiState.audioOnlyBackground
                                    videoManager.setAudioOnlyBackground(next)
                                    viewModel.showStatus(
                                        if (next) "Audio continues when leaving video screen" else "Audio background disabled",
                                    )
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Video Information") },
                                leadingIcon = { Icon(Icons.Rounded.Info, null) },
                                onClick = {
                                    showMoreMenu = false
                                    uiState.currentEntry?.let { entry ->
                                        viewModel.loadTechnicalInfoForUri(entry.uri, entry.title, 0L, "video/*")
                                    }
                                },
                            )
                        }
                    }
                }

                // Center Transport Controls
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                ) {
                    IconButton(
                        onClick = { videoManager.playPreviousVideo() },
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(Color(0x66090B12))
                            .testTag("video_prev_button"),
                    ) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous video", tint = Color.White, modifier = Modifier.size(30.dp))
                    }

                    IconButton(
                        onClick = { videoManager.togglePlayPause() },
                        modifier = Modifier
                            .size(66.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .testTag("video_play_pause_button"),
                    ) {
                        Icon(
                            imageVector = if (uiState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (uiState.isPlaying) "Pause" else "Play",
                            tint = Color(0xFF090B12),
                            modifier = Modifier.size(36.dp),
                        )
                    }

                    IconButton(
                        onClick = { videoManager.playNextVideo() },
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(Color(0x66090B12))
                            .testTag("video_next_button"),
                    ) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "Next video", tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                }

                // Bottom Seek & Quick Settings Bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    val exoDur = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                    val actualDurationMs = VideoSeekHelper.resolveDurationMs(exoDur, uiState.durationMs)
                    val sliderRangeMax = actualDurationMs.coerceAtLeast(1L)
                    val displayPosMs = if (isScrubbing && hasScrubbed) {
                        scrubPositionMs.toLong()
                    } else {
                        uiState.positionMs
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = Formatters.formatDuration(displayPosMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                        )
                        Slider(
                            value = displayPosMs.toFloat().coerceIn(0f, sliderRangeMax.toFloat()),
                            enabled = actualDurationMs > 0L,
                            onValueChange = {
                                isScrubbing = true
                                hasScrubbed = true
                                scrubPositionMs = it
                            },
                            onValueChangeFinished = {
                                if (hasScrubbed && actualDurationMs > 0L) {
                                    videoManager.seekTo(scrubPositionMs.toLong())
                                }
                                isScrubbing = false
                                hasScrubbed = false
                            },
                            valueRange = 0f..sliderRangeMax.toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("video_seek_slider"),
                        )
                        Text(
                            text = Formatters.formatDuration(actualDurationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFA8B0C3),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlayerPillButton(
                            icon = Icons.Rounded.Speed,
                            label = "${uiState.permanentSpeed}×",
                            onClick = { showSpeedSheet = true },
                            testTag = "video_speed_button",
                        )
                        PlayerPillButton(
                            icon = Icons.Rounded.AspectRatio,
                            label = uiState.screenSizeMode.label,
                            onClick = {
                                val mode = videoManager.cycleScreenSizeMode()
                                gestureHudText = "Screen: ${mode.label}"
                            },
                            testTag = "video_aspect_button",
                        )
                        PlayerPillButton(
                            icon = Icons.Rounded.Audiotrack,
                            label = "Audio",
                            onClick = { showAudioSheet = true },
                            testTag = "video_audio_tracks_button",
                        )
                        PlayerPillButton(
                            icon = Icons.Rounded.Subtitles,
                            label = "Subs",
                            onClick = { showSubtitleSheet = true },
                            testTag = "video_subtitles_button",
                        )
                    }
                }
            }
        }
    }

    // Resume or Restart Prompt
    uiState.pendingResumePositionMs?.let { savedPos ->
        AlertDialog(
            onDismissRequest = { videoManager.confirmResumeFromSaved() },
            title = { Text("Resume Playback?") },
            text = {
                Text("Continue watching from ${Formatters.formatDuration(savedPos)} or start from the beginning?")
            },
            confirmButton = {
                Button(onClick = { videoManager.confirmResumeFromSaved() }) {
                    Text("Resume")
                }
            },
            dismissButton = {
                TextButton(onClick = { videoManager.restartFromBeginning() }) {
                    Text("Start Over")
                }
            },
        )
    }

    // Playback Speed Bottom Sheet
    if (showSpeedSheet) {
        val speeds = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
        ModalBottomSheet(onDismissRequest = { showSpeedSheet = false }) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Playback Speed", style = MaterialTheme.typography.titleLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    speeds.forEach { spd ->
                        FilterChip(
                            selected = uiState.permanentSpeed == spd,
                            onClick = {
                                videoManager.setPermanentSpeed(spd)
                                showSpeedSheet = false
                            },
                            label = { Text("${spd}×") },
                        )
                    }
                }
                Text(
                    text = "Tip: Hold anywhere on the video for temporary 2× speed; releasing restores ${uiState.permanentSpeed}×.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Audio Tracks Sheet
    if (showAudioSheet) {
        ModalBottomSheet(onDismissRequest = { showAudioSheet = false }) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Audio Tracks", style = MaterialTheme.typography.titleLarge)
                if (uiState.audioTracks.isEmpty()) {
                    Text(
                        "No selectable audio tracks exposed for this media.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { videoManager.selectAudioTrack(null); showAudioSheet = false }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = uiState.isAudioAuto, onClick = { videoManager.selectAudioTrack(null); showAudioSheet = false })
                        Spacer(Modifier.width(8.dp))
                        Text("Automatic Selection")
                    }
                    uiState.audioTracks.forEach { track ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = track.isSupported) {
                                    videoManager.selectAudioTrack(track)
                                    showAudioSheet = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = track.isSelected && !uiState.isAudioAuto,
                                enabled = track.isSupported,
                                onClick = { videoManager.selectAudioTrack(track); showAudioSheet = false },
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    track.label,
                                    color = if (track.isSupported) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                track.codec?.let {
                                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // Subtitles Sheet
    if (showSubtitleSheet) {
        ModalBottomSheet(onDismissRequest = { showSubtitleSheet = false }) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Subtitles", style = MaterialTheme.typography.titleLarge)
                    Button(
                        onClick = {
                            subtitlePickerLauncher.launch(arrayOf("*/*"))
                        },
                    ) {
                        Text("Load File (.srt/.vtt/.ass)")
                    }
                }

                uiState.externalSubtitleName?.let { name ->
                    Text(
                        "Loaded external: $name",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { videoManager.selectSubtitleTrack(null, disableSubtitles = true) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = !uiState.areSubtitlesEnabled,
                        onClick = { videoManager.selectSubtitleTrack(null, disableSubtitles = true) },
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Off")
                }

                uiState.subtitleTracks.forEach { track ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = track.isSupported) {
                                videoManager.selectSubtitleTrack(track, disableSubtitles = false)
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = uiState.areSubtitlesEnabled && track.isSelected,
                            enabled = track.isSupported,
                            onClick = { videoManager.selectSubtitleTrack(track, disableSubtitles = false) },
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(track.label)
                            track.codec?.let {
                                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Text("Size (${uiState.subtitleFontSizeSp.toInt()} sp)", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = uiState.subtitleFontSizeSp,
                    onValueChange = {
                        videoManager.updateSubtitleAppearance(it, uiState.subtitleBottomPaddingFraction)
                    },
                    valueRange = 12f..32f,
                )

                Text("Vertical Position (${(uiState.subtitleBottomPaddingFraction * 100).toInt()}%)", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = uiState.subtitleBottomPaddingFraction,
                    onValueChange = {
                        videoManager.updateSubtitleAppearance(uiState.subtitleFontSizeSp, it)
                    },
                    valueRange = 0.03f..0.28f,
                )

                if (uiState.subtitleDelaySupported) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Delay: ${uiState.subtitleDelayMs} ms", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { videoManager.adjustSubtitleDelay(-250L) }) { Text("-250ms") }
                            OutlinedButton(onClick = { videoManager.adjustSubtitleDelay(250L) }) { Text("+250ms") }
                        }
                    }
                } else {
                    Text(
                        "Delay adjustment is supported when an external .srt or .vtt subtitle is loaded.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }

    // Video Bookmarks Sheet
    if (showBookmarksSheet) {
        ModalBottomSheet(onDismissRequest = { showBookmarksSheet = false }) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Video Bookmarks", style = MaterialTheme.typography.titleLarge)
                    Button(onClick = { videoManager.addBookmarkAtCurrentPosition() }) {
                        Icon(Icons.Rounded.BookmarkAdd, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Here")
                    }
                }
                if (bookmarks.isEmpty()) {
                    Text(
                        "No bookmarks for this video yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(modifier = Modifier.height(220.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(bookmarks, key = { it.id }) { bm ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        videoManager.seekTo(bm.positionMs)
                                        showBookmarksSheet = false
                                    },
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(bm.label, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            Formatters.formatDuration(bm.positionMs),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.secondary,
                                        )
                                    }
                                    IconButton(onClick = { videoManager.deleteBookmark(bm.id) }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete bookmark")
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Sleep Timer Dialog
    if (showSleepTimerDialog) {
        SleepTimerDialog(
            title = "Video Sleep Timer",
            remainingMs = uiState.sleepTimerRemainingMs,
            configuredDurationMs = uiState.sleepTimerDurationMs,
            isCompleted = uiState.sleepTimerCompleted,
            onStartDurationMs = { durationMs -> videoManager.startSleepTimerDuration(durationMs) },
            onReset = { videoManager.resetSleepTimer() },
            onCancel = { videoManager.cancelSleepTimer() },
            onDismissCompleted = { videoManager.dismissSleepTimerCompleted() },
            onDismiss = { showSleepTimerDialog = false },
        )
    }
}

@Composable
private fun PlayerPillButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(18.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White)
    }
}

private fun resourcesIsLandscape(activity: Activity): Boolean {
    return activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
}
