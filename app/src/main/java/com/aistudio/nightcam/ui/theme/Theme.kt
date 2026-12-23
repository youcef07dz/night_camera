package com.aistudio.nightcam.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val NoctisColorScheme = darkColorScheme(
    primary = NightAmber,
    onPrimary = OnNightAmber,
    primaryContainer = NightAmberSoft,
    onPrimaryContainer = NightAmber,
    secondary = NvgGreen,
    onSecondary = NoctisBlack,
    secondaryContainer = NvgGreenSoft,
    onSecondaryContainer = NvgGreen,
    tertiary = ActiveCyan,
    onTertiary = NoctisBlack,
    background = NoctisBlack,
    onBackground = IceWhite,
    surface = ObsidianDeck,
    onSurface = IceWhite,
    surfaceVariant = ObsidianElevated,
    onSurfaceVariant = SteelText,
    surfaceContainerLowest = NoctisBlack,
    surfaceContainerLow = ObsidianDeck,
    surfaceContainer = ObsidianElevated,
    surfaceContainerHigh = ObsidianHighest,
    surfaceContainerHighest = HairlineSlate,
    outline = HairlineSlate,
    outlineVariant = HairlineSlate.copy(alpha = 0.65f),
    error = SignalRed,
    onError = IceWhite,
    errorContainer = SignalRedSoft,
    onErrorContainer = SignalRed
)

private val NoctisShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun NoctisCamTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NoctisColorScheme,
        typography = NoctisTypography,
        shapes = NoctisShapes,
        content = content
    )
}
