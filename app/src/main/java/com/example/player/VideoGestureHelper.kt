package com.example.player

import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.roundToInt

enum class VideoGestureMode {
    NONE,
    HORIZONTAL_SEEK,
    LEFT_BRIGHTNESS,
    RIGHT_VOLUME,
}

data class VolumeDragResult(
    val accumulator: Float,
    val streamStep: Int,
    val percentage: Int,
)

data class BrightnessDragResult(
    val fraction: Float,
    val windowBrightness: Float,
    val percentage: Int,
)

object VideoSeekHelper {
    const val END_GUARD_MS = 250L

    /**
     * Clamps user-initiated seek targets safely inside [0, durationMs - END_GUARD_MS]
     * for longer media so dragging near the slider end does not trigger immediate
     * STATE_ENDED -> 0:00 resets unless seeking very close to the start.
     */
    fun clampSeekTarget(targetMs: Long, durationMs: Long): Long {
        if (durationMs <= 0L) return targetMs.coerceAtLeast(0L)
        val maxSafeTarget = when {
            durationMs > 2_000L -> (durationMs - END_GUARD_MS).coerceAtLeast(0L)
            durationMs > 500L -> (durationMs - 100L).coerceAtLeast(0L)
            else -> durationMs
        }
        return targetMs.coerceIn(0L, maxSafeTarget)
    }

    /**
     * Resolves reliable duration from ExoPlayer (filtering C.TIME_UNSET) or fallback metadata.
     */
    fun resolveDurationMs(exoDurationMs: Long, fallbackDurationMs: Long): Long {
        return when {
            exoDurationMs > 0L -> exoDurationMs
            fallbackDurationMs > 0L -> fallbackDurationMs
            else -> 0L
        }
    }
}

object VideoGestureMath {
    const val MIN_WINDOW_BRIGHTNESS = 0.01f
    const val MAX_WINDOW_BRIGHTNESS = 1.0f

    fun classifyDragMode(
        startX: Float,
        totalWidthPx: Float,
        dx: Float,
        dy: Float,
        touchSlopPx: Float,
    ): VideoGestureMode {
        val absDx = abs(dx)
        val absDy = abs(dy)
        if (absDx < touchSlopPx && absDy < touchSlopPx) {
            return VideoGestureMode.NONE
        }
        return when {
            absDx >= touchSlopPx && absDx > absDy * 1.15f -> VideoGestureMode.HORIZONTAL_SEEK
            absDy >= touchSlopPx && absDy > absDx * 1.15f -> {
                if (startX < totalWidthPx / 2f) {
                    VideoGestureMode.LEFT_BRIGHTNESS
                } else {
                    VideoGestureMode.RIGHT_VOLUME
                }
            }
            else -> VideoGestureMode.NONE
        }
    }

    fun applyVolumeDragDelta(
        currentAccumulator: Float,
        deltaY: Float,
        gestureSpanPx: Float,
        minVolume: Int,
        maxVolume: Int,
    ): VolumeDragResult {
        val safeMax = maxVolume.coerceAtLeast(minVolume + 1)
        val span = gestureSpanPx.coerceAtLeast(1f)
        val range = (safeMax - minVolume).toFloat()
        // Dragging upwards produces negative deltaY -> positive volume delta
        val deltaSteps = (-deltaY / span) * range
        val nextAccum = (currentAccumulator + deltaSteps)
            .coerceIn(minVolume.toFloat(), safeMax.toFloat())
        val step = nextAccum.roundToInt().coerceIn(minVolume, safeMax)
        val pct = (((step - minVolume).toFloat() / range) * 100f)
            .roundToInt()
            .coerceIn(0, 100)
        return VolumeDragResult(
            accumulator = nextAccum,
            streamStep = step,
            percentage = pct,
        )
    }

    fun volumePercentage(currentVolume: Int, minVolume: Int, maxVolume: Int): Int {
        val safeMax = maxVolume.coerceAtLeast(minVolume + 1)
        val range = (safeMax - minVolume).toFloat()
        val clamped = currentVolume.coerceIn(minVolume, safeMax)
        return (((clamped - minVolume).toFloat() / range) * 100f)
            .roundToInt()
            .coerceIn(0, 100)
    }

    fun initialBrightnessFraction(
        windowScreenBrightness: Float,
        systemBrightness0To255: Int?,
    ): Float {
        if (windowScreenBrightness >= 0f && windowScreenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
            return windowToFraction(windowScreenBrightness)
        }
        if (systemBrightness0To255 != null && systemBrightness0To255 >= 0) {
            return (systemBrightness0To255.coerceIn(0, 255) / 255f).coerceIn(0f, 1f)
        }
        return 0.5f
    }

    fun applyBrightnessDragDelta(
        currentFraction: Float,
        deltaY: Float,
        gestureSpanPx: Float,
    ): BrightnessDragResult {
        val span = gestureSpanPx.coerceAtLeast(1f)
        val deltaFrac = -deltaY / span
        val nextFrac = (currentFraction + deltaFrac).coerceIn(0f, 1f)
        val winBrightness = fractionToWindowBrightness(nextFrac)
        val pct = (nextFrac * 100f).roundToInt().coerceIn(0, 100)
        return BrightnessDragResult(
            fraction = nextFrac,
            windowBrightness = winBrightness,
            percentage = pct,
        )
    }

    fun fractionToWindowBrightness(fraction: Float): Float {
        val clamped = fraction.coerceIn(0f, 1f)
        return (MIN_WINDOW_BRIGHTNESS + clamped * (MAX_WINDOW_BRIGHTNESS - MIN_WINDOW_BRIGHTNESS))
            .coerceIn(MIN_WINDOW_BRIGHTNESS, MAX_WINDOW_BRIGHTNESS)
    }

    fun windowToFraction(windowBrightness: Float): Float {
        if (windowBrightness <= MIN_WINDOW_BRIGHTNESS) return 0f
        if (windowBrightness >= MAX_WINDOW_BRIGHTNESS) return 1f
        return ((windowBrightness - MIN_WINDOW_BRIGHTNESS) / (MAX_WINDOW_BRIGHTNESS - MIN_WINDOW_BRIGHTNESS))
            .coerceIn(0f, 1f)
    }
}
