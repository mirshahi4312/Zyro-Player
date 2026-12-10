package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

enum class ThemeMode(val id: String, val label: String) {
    DARK("dark", "Dark"),
    LIGHT("light", "Light"),
    SYSTEM("system", "Follow System");

    companion object {
        fun fromId(id: String): ThemeMode = entries.firstOrNull { it.id == id } ?: DARK
    }
}

val ZyroShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun ZyroPlayerTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    accentPreset: AccentPreset = AccentPreset.VIOLET,
    isFullscreenPlayer: Boolean = false,
    content: @Composable () -> Unit,
) {
    val useDarkTheme = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    } || isFullscreenPlayer

    val colorScheme = if (useDarkTheme) {
        darkColorScheme(
            primary = accentPreset.primaryColor,
            onPrimary = Color(0xFF090B12),
            primaryContainer = accentPreset.primaryColor.copy(alpha = 0.18f),
            onPrimaryContainer = ZyroTextPrimaryDark,
            secondary = accentPreset.secondaryColor,
            onSecondary = Color(0xFF090B12),
            secondaryContainer = accentPreset.secondaryColor.copy(alpha = 0.16f),
            onSecondaryContainer = ZyroTextPrimaryDark,
            tertiary = accentPreset.secondaryColor,
            background = ZyroBackgroundDark,
            onBackground = ZyroTextPrimaryDark,
            surface = ZyroSurfaceDark,
            onSurface = ZyroTextPrimaryDark,
            surfaceVariant = ZyroSurfaceSecondaryDark,
            onSurfaceVariant = ZyroTextSecondaryDark,
            surfaceContainerLowest = ZyroBackgroundDark,
            surfaceContainerLow = Color(0xFF10141F),
            surfaceContainer = ZyroSurfaceDark,
            surfaceContainerHigh = ZyroSurfaceSecondaryDark,
            surfaceContainerHighest = Color(0xFF283146),
            outline = ZyroDividerDark,
            outlineVariant = ZyroDividerDark.copy(alpha = 0.65f),
            error = ZyroError,
            onError = Color.White,
        )
    } else {
        lightColorScheme(
            primary = accentPreset.primaryColor,
            onPrimary = Color.White,
            primaryContainer = accentPreset.primaryColor.copy(alpha = 0.14f),
            onPrimaryContainer = ZyroTextPrimaryLight,
            secondary = Color(0xFF0088C2),
            onSecondary = Color.White,
            secondaryContainer = accentPreset.secondaryColor.copy(alpha = 0.15f),
            onSecondaryContainer = ZyroTextPrimaryLight,
            background = ZyroBackgroundLight,
            onBackground = ZyroTextPrimaryLight,
            surface = ZyroSurfaceLight,
            onSurface = ZyroTextPrimaryLight,
            surfaceVariant = ZyroSurfaceSecondaryLight,
            onSurfaceVariant = ZyroTextSecondaryLight,
            surfaceContainerLowest = ZyroSurfaceLight,
            surfaceContainerLow = ZyroBackgroundLight,
            surfaceContainer = ZyroSurfaceLight,
            surfaceContainerHigh = ZyroSurfaceSecondaryLight,
            surfaceContainerHighest = Color(0xFFE0E6F2),
            outline = ZyroDividerLight,
            outlineVariant = ZyroDividerLight.copy(alpha = 0.7f),
            error = ZyroError,
            onError = Color.White,
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        LaunchedEffect(useDarkTheme, view) {
            val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !useDarkTheme
            controller.isAppearanceLightNavigationBars = !useDarkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = ZyroTypography,
        shapes = ZyroShapes,
        content = content,
    )
}
