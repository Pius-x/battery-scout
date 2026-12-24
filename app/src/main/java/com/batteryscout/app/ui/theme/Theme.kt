package com.batteryscout.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

/** Material3 深色主题：完全对照原型 CSS 变量。 */
private val BatteryScoutDarkColorScheme = darkColorScheme(
    primary = BatteryScoutColors.Green,
    onPrimary = BatteryScoutColors.PrimaryInk,
    secondary = BatteryScoutColors.Blue,
    onSecondary = BatteryScoutColors.PrimaryInk,
    tertiary = BatteryScoutColors.Cyan,
    onTertiary = BatteryScoutColors.PrimaryInk,
    background = BatteryScoutColors.Background,
    onBackground = BatteryScoutColors.Text,
    surface = BatteryScoutColors.Card,
    onSurface = BatteryScoutColors.Text,
    surfaceVariant = BatteryScoutColors.Card2,
    onSurfaceVariant = BatteryScoutColors.Muted,
    outline = BatteryScoutColors.Line,
    error = BatteryScoutColors.Red,
    onError = BatteryScoutColors.PrimaryInk,
    surfaceContainer = BatteryScoutColors.Sheet,
    secondaryContainer = BatteryScoutColors.SegmentActive,
)

@Composable
fun BatteryScoutTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BatteryScoutDarkColorScheme,
        content = content,
    )
}
