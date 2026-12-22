package com.example.powerschedule.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Light palette tokens from the design HTML
val LightPrimary = Color(0xFF0F5238)
val LightOnPrimary = Color(0xFFFFFFFF)
val LightPrimaryContainer = Color(0xFF2D6A4F)
val LightOnPrimaryContainer = Color(0xFFFFFFFF)
val LightPrimaryTint = Color(0xFFE6F2EC)
val LightOnPrimaryTint = Color(0xFF0E5138)

val LightSecondary = Color(0xFFAC3400)
val LightOnSecondary = Color(0xFFFFFFFF)
val LightSecondaryContainer = Color(0xFFFD6B36)
val LightOnSecondaryContainer = Color(0xFF5D1900)
val LightSecondaryTint = Color(0xFFFFEDE8)
val LightOnSecondaryTint = Color(0xFF832600)

val LightTertiary = Color(0xFF713638)
val LightOnTertiary = Color(0xFFFFFFFF)

val LightError = Color(0xFFBA1A1A)
val LightOnError = Color(0xFFFFFFFF)
val LightErrorContainer = Color(0xFFFFDAD6)
val LightOnErrorContainer = Color(0xFF93000A)

val LightBackground = Color(0xFFF8FAF7)
val LightOnBackground = Color(0xFF191C1B)
val LightSurface = Color(0xFFF8FAF7)
val LightSurfaceContainerLowest = Color(0xFFFFFFFF)
val LightSurfaceContainerLow = Color(0xFFF2F4F1)
val LightSurfaceContainer = Color(0xFFECEEEB)
val LightSurfaceContainerHigh = Color(0xFFE7E9E6)
val LightSurfaceContainerHighest = Color(0xFFE1E3E0)
val LightOnSurface = Color(0xFF191C1B)
val LightOnSurfaceVariant = Color(0xFF404943)
val LightOutline = Color(0xFF707973)
val LightOutlineVariant = Color(0xFFBFC9C1)

// Dark palette tokens from the design HTML
val DarkPrimary = Color(0xFF95D4B3)
val DarkOnPrimary = Color(0xFF003824)
val DarkPrimaryContainer = Color(0xFF2D6A4F)
val DarkOnPrimaryContainer = Color(0xFFA8E7C5)
val DarkPrimaryTint = Color(0xFF0E5138)
val DarkOnPrimaryTint = Color(0xFFBEFFDC)

val DarkSecondary = Color(0xFFFFB59D)
val DarkOnSecondary = Color(0xFF5D1800)
val DarkSecondaryContainer = Color(0xFFB43700)
val DarkOnSecondaryContainer = Color(0xFFFFD8CC)
val DarkSecondaryTint = Color(0xFF5D1800)
val DarkOnSecondaryTint = Color(0xFFFFDBD0)

val DarkTertiary = Color(0xFFFFB3B3)
val DarkOnTertiary = Color(0xFF541F22)

val DarkError = Color(0xFFFFB4AB)
val DarkOnError = Color(0xFF690005)
val DarkErrorContainer = Color(0xFF93000A)
val DarkOnErrorContainer = Color(0xFFFFDAD6)

val DarkBackground = Color(0xFF111413)
val DarkOnBackground = Color(0xFFE1E3E0)
val DarkSurface = Color(0xFF111413)
val DarkSurfaceContainerLowest = Color(0xFF0C0F0E)
val DarkSurfaceContainerLow = Color(0xFF191C1B)
val DarkSurfaceContainer = Color(0xFF1D201F)
val DarkSurfaceContainerHigh = Color(0xFF272B29)
val DarkSurfaceContainerHighest = Color(0xFF323534)
val DarkOnSurface = Color(0xFFE1E3E0)
val DarkOnSurfaceVariant = Color(0xFFBFC9C1)
val DarkOutline = Color(0xFF8A938C)
val DarkOutlineVariant = Color(0xFF404943)

@Immutable
data class AppExtendedColors(
    val primaryTint: Color,
    val onPrimaryTint: Color,
    val secondaryTint: Color,
    val onSecondaryTint: Color,
    val surfaceContainerLowest: Color,
    val surfaceContainerLow: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val surfaceContainerHighest: Color,
)

val LightExtendedColors = AppExtendedColors(
    primaryTint = LightPrimaryTint,
    onPrimaryTint = LightOnPrimaryTint,
    secondaryTint = LightSecondaryTint,
    onSecondaryTint = LightOnSecondaryTint,
    surfaceContainerLowest = LightSurfaceContainerLowest,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    surfaceContainerHighest = LightSurfaceContainerHighest,
)

val DarkExtendedColors = AppExtendedColors(
    primaryTint = DarkPrimaryTint,
    onPrimaryTint = DarkOnPrimaryTint,
    secondaryTint = DarkSecondaryTint,
    onSecondaryTint = DarkOnSecondaryTint,
    surfaceContainerLowest = DarkSurfaceContainerLowest,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    surfaceContainerHighest = DarkSurfaceContainerHighest,
)
