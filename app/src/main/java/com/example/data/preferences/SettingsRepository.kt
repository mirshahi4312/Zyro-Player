package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.zyroDataStore: DataStore<Preferences> by preferencesDataStore(name = "zyroplayer_settings")

data class UserSettings(
    val themeMode: String = "dark",
    val accentColorId: String = "violet",
    val videoViewMode: String = "grid",
    val defaultVideoSpeed: Float = 1.0f,
    val videoResumeBehavior: String = "ask",
    val defaultScreenSize: String = "fit",
    val gesturesEnabled: Boolean = true,
    val doubleTapSeekSeconds: Int = 10,
    val longPress2xEnabled: Boolean = true,
    val videoOrientation: String = "auto",
    val subtitleFontSizeSp: Float = 18f,
    val subtitleBottomPaddingFraction: Float = 0.08f,
    val audioResumeBehavior: Boolean = true,
    val defaultShuffle: Boolean = false,
    val defaultRepeatMode: Int = 0, // 0=OFF, 1=ONE, 2=ALL
    val defaultSleepTimerMinutes: Int = 30,
    val showHiddenMedia: Boolean = false,
    val defaultSortField: String = "date",
    val defaultSortOrder: String = "desc",
    val hiddenFolders: Set<String> = emptySet(),
    val activeQueueIndex: Int = 0,
    val activeQueuePositionMs: Long = 0L,
    val sleepTimerWallDeadlineMs: Long = 0L,
    val sleepTimerDurationMs: Long = 0L,
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_COLOR = stringPreferencesKey("accent_color")
        val VIDEO_VIEW_MODE = stringPreferencesKey("video_view_mode")
        val DEFAULT_VIDEO_SPEED = floatPreferencesKey("default_video_speed")
        val VIDEO_RESUME_BEHAVIOR = stringPreferencesKey("video_resume_behavior")
        val DEFAULT_SCREEN_SIZE = stringPreferencesKey("default_screen_size")
        val GESTURES_ENABLED = booleanPreferencesKey("gestures_enabled")
        val DOUBLE_TAP_SEEK_SECONDS = intPreferencesKey("double_tap_seek_seconds")
        val LONG_PRESS_2X_ENABLED = booleanPreferencesKey("long_press_2x_enabled")
        val VIDEO_ORIENTATION = stringPreferencesKey("video_orientation")
        val SUBTITLE_FONT_SIZE = floatPreferencesKey("subtitle_font_size")
        val SUBTITLE_BOTTOM_PADDING = floatPreferencesKey("subtitle_bottom_padding")
        val AUDIO_RESUME_BEHAVIOR = booleanPreferencesKey("audio_resume_behavior")
        val DEFAULT_SHUFFLE = booleanPreferencesKey("default_shuffle")
        val DEFAULT_REPEAT_MODE = intPreferencesKey("default_repeat_mode")
        val DEFAULT_SLEEP_TIMER_MINUTES = intPreferencesKey("default_sleep_timer_minutes")
        val SHOW_HIDDEN_MEDIA = booleanPreferencesKey("show_hidden_media")
        val DEFAULT_SORT_FIELD = stringPreferencesKey("default_sort_field")
        val DEFAULT_SORT_ORDER = stringPreferencesKey("default_sort_order")
        val HIDDEN_FOLDERS = stringSetPreferencesKey("hidden_folders")
        val ACTIVE_QUEUE_INDEX = intPreferencesKey("active_queue_index")
        val ACTIVE_QUEUE_POSITION_MS = longPreferencesKey("active_queue_position_ms")
        val SLEEP_TIMER_WALL_DEADLINE_MS = longPreferencesKey("sleep_timer_wall_deadline_ms")
        val SLEEP_TIMER_DURATION_MS = longPreferencesKey("sleep_timer_duration_ms")
    }

    val settingsFlow: Flow<UserSettings> = context.zyroDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            UserSettings(
                themeMode = prefs[Keys.THEME_MODE] ?: "dark",
                accentColorId = prefs[Keys.ACCENT_COLOR] ?: "violet",
                videoViewMode = prefs[Keys.VIDEO_VIEW_MODE] ?: "grid",
                defaultVideoSpeed = prefs[Keys.DEFAULT_VIDEO_SPEED] ?: 1.0f,
                videoResumeBehavior = prefs[Keys.VIDEO_RESUME_BEHAVIOR] ?: "ask",
                defaultScreenSize = prefs[Keys.DEFAULT_SCREEN_SIZE] ?: "fit",
                gesturesEnabled = prefs[Keys.GESTURES_ENABLED] ?: true,
                doubleTapSeekSeconds = prefs[Keys.DOUBLE_TAP_SEEK_SECONDS] ?: 10,
                longPress2xEnabled = prefs[Keys.LONG_PRESS_2X_ENABLED] ?: true,
                videoOrientation = prefs[Keys.VIDEO_ORIENTATION] ?: "auto",
                subtitleFontSizeSp = prefs[Keys.SUBTITLE_FONT_SIZE] ?: 18f,
                subtitleBottomPaddingFraction = prefs[Keys.SUBTITLE_BOTTOM_PADDING] ?: 0.08f,
                audioResumeBehavior = prefs[Keys.AUDIO_RESUME_BEHAVIOR] ?: true,
                defaultShuffle = prefs[Keys.DEFAULT_SHUFFLE] ?: false,
                defaultRepeatMode = prefs[Keys.DEFAULT_REPEAT_MODE] ?: 0,
                defaultSleepTimerMinutes = prefs[Keys.DEFAULT_SLEEP_TIMER_MINUTES] ?: 30,
                showHiddenMedia = prefs[Keys.SHOW_HIDDEN_MEDIA] ?: false,
                defaultSortField = prefs[Keys.DEFAULT_SORT_FIELD] ?: "date",
                defaultSortOrder = prefs[Keys.DEFAULT_SORT_ORDER] ?: "desc",
                hiddenFolders = prefs[Keys.HIDDEN_FOLDERS] ?: emptySet(),
                activeQueueIndex = prefs[Keys.ACTIVE_QUEUE_INDEX] ?: 0,
                activeQueuePositionMs = prefs[Keys.ACTIVE_QUEUE_POSITION_MS] ?: 0L,
                sleepTimerWallDeadlineMs = prefs[Keys.SLEEP_TIMER_WALL_DEADLINE_MS] ?: 0L,
                sleepTimerDurationMs = prefs[Keys.SLEEP_TIMER_DURATION_MS] ?: 0L,
            )
        }

    suspend fun updateThemeMode(mode: String) = edit { it[Keys.THEME_MODE] = mode }
    suspend fun updateAccentColor(id: String) = edit { it[Keys.ACCENT_COLOR] = id }
    suspend fun updateVideoViewMode(mode: String) = edit { it[Keys.VIDEO_VIEW_MODE] = mode }
    suspend fun updateDefaultVideoSpeed(speed: Float) = edit { it[Keys.DEFAULT_VIDEO_SPEED] = speed }
    suspend fun updateVideoResumeBehavior(behavior: String) = edit { it[Keys.VIDEO_RESUME_BEHAVIOR] = behavior }
    suspend fun updateDefaultScreenSize(mode: String) = edit { it[Keys.DEFAULT_SCREEN_SIZE] = mode }
    suspend fun updateGesturesEnabled(enabled: Boolean) = edit { it[Keys.GESTURES_ENABLED] = enabled }
    suspend fun updateDoubleTapSeekSeconds(seconds: Int) = edit { it[Keys.DOUBLE_TAP_SEEK_SECONDS] = seconds }
    suspend fun updateLongPress2xEnabled(enabled: Boolean) = edit { it[Keys.LONG_PRESS_2X_ENABLED] = enabled }
    suspend fun updateVideoOrientation(orientation: String) = edit { it[Keys.VIDEO_ORIENTATION] = orientation }
    suspend fun updateSubtitleFontSize(sizeSp: Float) = edit { it[Keys.SUBTITLE_FONT_SIZE] = sizeSp }
    suspend fun updateSubtitleBottomPadding(fraction: Float) = edit { it[Keys.SUBTITLE_BOTTOM_PADDING] = fraction }
    suspend fun updateAudioResumeBehavior(enabled: Boolean) = edit { it[Keys.AUDIO_RESUME_BEHAVIOR] = enabled }
    suspend fun updateDefaultShuffle(enabled: Boolean) = edit { it[Keys.DEFAULT_SHUFFLE] = enabled }
    suspend fun updateDefaultRepeatMode(mode: Int) = edit { it[Keys.DEFAULT_REPEAT_MODE] = mode }
    suspend fun updateDefaultSleepTimerMinutes(minutes: Int) = edit { it[Keys.DEFAULT_SLEEP_TIMER_MINUTES] = minutes }
    suspend fun updateShowHiddenMedia(show: Boolean) = edit { it[Keys.SHOW_HIDDEN_MEDIA] = show }
    suspend fun updateDefaultSortField(field: String) = edit { it[Keys.DEFAULT_SORT_FIELD] = field }
    suspend fun updateDefaultSortOrder(order: String) = edit { it[Keys.DEFAULT_SORT_ORDER] = order }

    suspend fun toggleHiddenFolder(folderName: String) = edit { prefs ->
        val current = prefs[Keys.HIDDEN_FOLDERS]?.toMutableSet() ?: mutableSetOf()
        if (!current.add(folderName)) {
            current.remove(folderName)
        }
        prefs[Keys.HIDDEN_FOLDERS] = current
    }

    suspend fun clearHiddenFolders() = edit { it[Keys.HIDDEN_FOLDERS] = emptySet() }

    suspend fun saveQueueState(index: Int, positionMs: Long) = edit {
        it[Keys.ACTIVE_QUEUE_INDEX] = index.coerceAtLeast(0)
        it[Keys.ACTIVE_QUEUE_POSITION_MS] = positionMs.coerceAtLeast(0L)
    }

    suspend fun saveSleepTimer(wallDeadlineMs: Long, durationMs: Long) = edit {
        it[Keys.SLEEP_TIMER_WALL_DEADLINE_MS] = wallDeadlineMs.coerceAtLeast(0L)
        it[Keys.SLEEP_TIMER_DURATION_MS] = durationMs.coerceAtLeast(0L)
    }

    suspend fun clearSleepTimer() = edit {
        it[Keys.SLEEP_TIMER_WALL_DEADLINE_MS] = 0L
        it[Keys.SLEEP_TIMER_DURATION_MS] = 0L
    }

    private suspend inline fun edit(crossinline block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.zyroDataStore.edit { prefs -> block(prefs) }
    }
}
