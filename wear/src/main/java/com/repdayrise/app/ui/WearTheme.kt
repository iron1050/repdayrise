package com.repdayrise.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme

// Brand colours, matching app/src/main/java/com/repdayrise/app/ui/theme/Color.kt.
val Sunrise = Color(0xFFF2803E)
val SunriseDeep = Color(0xFFD9642A)
val Gold = Color(0xFFFFC14D)
val NightSurface = Color(0xFF111219)
val NightSurfaceHigh = Color(0xFF1A1C27)
val NightSurfaceHighest = Color(0xFF242736)
val DarkText = Color(0xFFF2F1F8)
val DarkTextMuted = Color(0xFFA9ACC7)

private val DayriseWearColors = ColorScheme(
    primary = Sunrise,
    primaryDim = SunriseDeep,
    onPrimary = Color(0xFF2A1205),
    primaryContainer = Color(0xFF5A2A10),
    onPrimaryContainer = Color(0xFFFFD9BF),
    secondary = Gold,
    onSecondary = Color(0xFF2A1F00),
    surfaceContainerLow = NightSurface,
    surfaceContainer = NightSurfaceHigh,
    surfaceContainerHigh = NightSurfaceHighest,
    onSurface = DarkText,
    onSurfaceVariant = DarkTextMuted,
    background = Color.Black,
    onBackground = DarkText,
)

@Composable
fun DayriseWearTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DayriseWearColors, content = content)
}
