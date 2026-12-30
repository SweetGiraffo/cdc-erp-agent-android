package com.iitkgp.cdcagent.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Samsung One UI Dark + AMOLED Pitch-Black + Crimson Accent
val PitchBlack = Color(0xFF000000)
val OneUiSurface = Color(0xFF17171A)
val OneUiSurfaceElevated = Color(0xFF202024)
val OneUiNavBar = Color(0xFF0E0E10)
val OneUiDivider = Color(0xFF2A2A2F)
val CardDark = OneUiSurface
val CardBorder = OneUiDivider
val RedAccent = Color(0xFFE03131)
val RedSoftBg = Color(0xFF2E1214)
val RedSoftText = Color(0xFFFF6B6B)
val HealthyGreen = Color(0xFF4ADE80)
val HealthyGreenBg = Color(0xFF0F291A)
val MutedText = Color(0xFF9E9EA7)
val SubtleText = Color(0xFF6E6E77)

private val OneUiDarkColorScheme = darkColorScheme(
    primary = RedAccent,
    onPrimary = Color.White,
    primaryContainer = RedSoftBg,
    onPrimaryContainer = RedSoftText,
    secondary = OneUiSurfaceElevated,
    onSecondary = Color.White,
    background = PitchBlack,
    onBackground = Color.White,
    surface = OneUiSurface,
    onSurface = Color.White,
    surfaceVariant = OneUiSurfaceElevated,
    onSurfaceVariant = MutedText,
    outline = OneUiDivider,
    error = Color(0xFFFF5A5F),
    onError = Color.White
)

@Composable
fun CdcErpTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = OneUiDarkColorScheme,
        content = content
    )
}
