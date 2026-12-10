package com.example.ui.theme

import com.example.data.preferences.SettingsRepository
import com.example.data.preferences.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ThemeManager(private val settingsRepository: SettingsRepository) {
    val themeState: Flow<ThemeUiState> = settingsRepository.settingsFlow.map { settings: UserSettings ->
        ThemeUiState(
            themeMode = ThemeMode.fromId(settings.themeMode),
            accentPreset = AccentPreset.fromId(settings.accentColorId),
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        settingsRepository.updateThemeMode(mode.id)
    }

    suspend fun setAccentPreset(preset: AccentPreset) {
        settingsRepository.updateAccentColor(preset.id)
    }
}

data class ThemeUiState(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accentPreset: AccentPreset = AccentPreset.VIOLET,
)
