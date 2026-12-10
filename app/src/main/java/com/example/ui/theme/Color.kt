package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// ZyroPlayer Core Dark Palette
val ZyroBackgroundDark = Color(0xFF090B12)
val ZyroSurfaceDark = Color(0xFF151A27)
val ZyroSurfaceSecondaryDark = Color(0xFF20283A)
val ZyroPrimaryPurple = Color(0xFF9275FF)
val ZyroSecondaryCyan = Color(0xFF45C8FF)
val ZyroTextPrimaryDark = Color(0xFFFFFFFF)
val ZyroTextSecondaryDark = Color(0xFFA8B0C3)
val ZyroDividerDark = Color(0xFF30394D)

// ZyroPlayer Light Palette (clean slate contrast)
val ZyroBackgroundLight = Color(0xFFF6F7FB)
val ZyroSurfaceLight = Color(0xFFFFFFFF)
val ZyroSurfaceSecondaryLight = Color(0xFFEBEFF7)
val ZyroTextPrimaryLight = Color(0xFF0E121D)
val ZyroTextSecondaryLight = Color(0xFF535D74)
val ZyroDividerLight = Color(0xFFD6DCE8)

// Semantic Status Colors
val ZyroError = Color(0xFFFF5A6E)
val ZyroSuccess = Color(0xFF34D399)
val ZyroWarning = Color(0xFFFBBF24)

enum class AccentPreset(
    val id: String,
    val label: String,
    val primaryColor: Color,
    val secondaryColor: Color,
) {
    VIOLET(
        id = "violet",
        label = "Zyro Violet",
        primaryColor = Color(0xFF9275FF),
        secondaryColor = Color(0xFF45C8FF),
    ),
    CYAN(
        id = "cyan",
        label = "Electric Cyan",
        primaryColor = Color(0xFF45C8FF),
        secondaryColor = Color(0xFF9275FF),
    ),
    CRIMSON(
        id = "crimson",
        label = "Cinema Rose",
        primaryColor = Color(0xFFFF5C7A),
        secondaryColor = Color(0xFF45C8FF),
    ),
    EMERALD(
        id = "emerald",
        label = "Studio Mint",
        primaryColor = Color(0xFF2DD4BF),
        secondaryColor = Color(0xFF9275FF),
    );

    companion object {
        fun fromId(id: String): AccentPreset = entries.firstOrNull { it.id == id } ?: VIOLET
    }
}
