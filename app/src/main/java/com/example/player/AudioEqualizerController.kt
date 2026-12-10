package com.example.player

import android.media.audiofx.Equalizer
import androidx.media3.common.C
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class EqualizerBandUi(
    val index: Int,
    val centerFreqHz: Int,
    val currentLevelMb: Short,
)

data class EqualizerUiState(
    val isSupported: Boolean = false,
    val isAttachedToSession: Boolean = false,
    val audioSessionId: Int = C.AUDIO_SESSION_ID_UNSET,
    val isEnabled: Boolean = false,
    val minLevelMb: Short = -1500,
    val maxLevelMb: Short = 1500,
    val bands: List<EqualizerBandUi> = emptyList(),
    val presets: List<String> = emptyList(),
    val selectedPresetIndex: Int = -1,
    val statusMessage: String? = null,
)

/**
 * Manages an Android Equalizer AudioEffect bound strictly to an active ExoPlayer audioSessionId.
 * Runs native AudioEffect creation and updates off the main thread to prevent playback startup jank.
 */
class AudioEqualizerController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private var equalizer: Equalizer? = null
    private var desiredEnabled: Boolean = false
    private var activeSessionId: Int = C.AUDIO_SESSION_ID_UNSET

    private val _state = MutableStateFlow(EqualizerUiState())
    val state: StateFlow<EqualizerUiState> = _state.asStateFlow()

    fun attachToAudioSession(audioSessionId: Int) {
        scope.launch {
            mutex.withLock {
                if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId == 0) {
                    releaseInternal()
                    activeSessionId = C.AUDIO_SESSION_ID_UNSET
                    _state.value = EqualizerUiState(
                        isSupported = false,
                        isAttachedToSession = false,
                        statusMessage = "Start audio playback to attach Equalizer to an audio session.",
                    )
                    return@withLock
                }

                if (activeSessionId == audioSessionId && equalizer != null) {
                    return@withLock
                }

                releaseInternal()
                activeSessionId = audioSessionId

                try {
                    val eq = Equalizer(0, audioSessionId)
                    equalizer = eq
                    eq.enabled = desiredEnabled

                    val range = eq.bandLevelRange
                    val minMb = if (range.size >= 2) range[0] else (-1500).toShort()
                    val maxMb = if (range.size >= 2) range[1] else 1500.toShort()
                    val numBands = eq.numberOfBands.toInt()
                    val bands = (0 until numBands).map { i ->
                        val band = i.toShort()
                        EqualizerBandUi(
                            index = i,
                            centerFreqHz = eq.getCenterFreq(band) / 1000,
                            currentLevelMb = eq.getBandLevel(band),
                        )
                    }
                    val presets = (0 until eq.numberOfPresets.toInt()).map { idx ->
                        eq.getPresetName(idx.toShort())
                    }
                    val currentPreset = runCatching { eq.currentPreset.toInt() }.getOrDefault(-1)

                    _state.value = EqualizerUiState(
                        isSupported = true,
                        isAttachedToSession = true,
                        audioSessionId = audioSessionId,
                        isEnabled = eq.enabled,
                        minLevelMb = minMb,
                        maxLevelMb = maxMb,
                        bands = bands,
                        presets = presets,
                        selectedPresetIndex = currentPreset,
                        statusMessage = if (eq.enabled) "Connected to audio session #$audioSessionId" else "Ready (disabled)",
                    )
                } catch (t: Throwable) {
                    releaseInternal()
                    _state.value = EqualizerUiState(
                        isSupported = false,
                        isAttachedToSession = false,
                        audioSessionId = audioSessionId,
                        statusMessage = "Hardware equalizer unavailable on this device (${t.javaClass.simpleName}).",
                    )
                }
            }
        }
    }

    fun setEnabled(enabled: Boolean) {
        scope.launch {
            mutex.withLock {
                desiredEnabled = enabled
                val eq = equalizer ?: return@withLock
                runCatching {
                    eq.enabled = enabled
                    _state.value = _state.value.copy(
                        isEnabled = eq.enabled,
                        statusMessage = if (eq.enabled) "Connected to audio session #${_state.value.audioSessionId}" else "Equalizer disabled",
                    )
                }
            }
        }
    }

    fun setBandLevel(bandIndex: Int, levelMb: Short) {
        scope.launch {
            mutex.withLock {
                val eq = equalizer ?: return@withLock
                runCatching {
                    val clamped = levelMb.coerceIn(_state.value.minLevelMb, _state.value.maxLevelMb)
                    eq.setBandLevel(bandIndex.toShort(), clamped)
                    val updatedBands = _state.value.bands.map {
                        if (it.index == bandIndex) it.copy(currentLevelMb = eq.getBandLevel(bandIndex.toShort())) else it
                    }
                    _state.value = _state.value.copy(
                        bands = updatedBands,
                        selectedPresetIndex = -1,
                    )
                }
            }
        }
    }

    fun applyPreset(presetIndex: Int) {
        scope.launch {
            mutex.withLock {
                val eq = equalizer ?: return@withLock
                runCatching {
                    eq.usePreset(presetIndex.toShort())
                    val updatedBands = _state.value.bands.map {
                        it.copy(currentLevelMb = eq.getBandLevel(it.index.toShort()))
                    }
                    _state.value = _state.value.copy(
                        bands = updatedBands,
                        selectedPresetIndex = presetIndex,
                    )
                }
            }
        }
    }

    fun release() {
        scope.launch {
            mutex.withLock {
                releaseInternal()
                activeSessionId = C.AUDIO_SESSION_ID_UNSET
            }
        }
    }

    private fun releaseInternal() {
        runCatching { equalizer?.release() }
        equalizer = null
    }
}
