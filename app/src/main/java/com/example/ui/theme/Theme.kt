package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = EmeraldDeep,
    onPrimary = PureCard,
    primaryContainer = EmeraldSoft,
    onPrimaryContainer = EmeraldDeep,
    secondary = GoldBurnished,
    onSecondary = PureCard,
    secondaryContainer = GoldSoft,
    onSecondaryContainer = ObsidianInk,
    tertiary = EmeraldMedium,
    onTertiary = PureCard,
    background = IvoryCanvas,
    onBackground = ObsidianInk,
    surface = IvoryCanvas,
    onSurface = ObsidianInk,
    surfaceVariant = IvorySurface,
    onSurfaceVariant = SlateMuted,
    surfaceContainerLowest = PureCard,
    surfaceContainerLow = IvorySurface,
    surfaceContainer = IvorySurfaceHigh,
    outline = WarmOutline,
    outlineVariant = IvorySurfaceHigh,
    error = DangerRed,
    onError = PureCard,
    errorContainer = DangerContainer,
    onErrorContainer = DangerRed
)

private val DarkColorScheme = darkColorScheme(
    primary = EmeraldMint,
    onPrimary = DarkCanvas,
    primaryContainer = EmeraldNightContainer,
    onPrimaryContainer = EmeraldSoft,
    secondary = GoldWarm,
    onSecondary = DarkCanvas,
    secondaryContainer = GoldNightContainer,
    onSecondaryContainer = GoldSoft,
    tertiary = EmeraldMint,
    onTertiary = DarkCanvas,
    background = DarkCanvas,
    onBackground = DarkInk,
    surface = DarkCanvas,
    onSurface = DarkInk,
    surfaceVariant = DarkSurface,
    onSurfaceVariant = DarkMuted,
    surfaceContainerLowest = DarkSurface,
    surfaceContainerLow = DarkSurface,
    surfaceContainer = DarkSurfaceHigh,
    outline = DarkOutline,
    outlineVariant = DarkSurfaceHigh,
    error = DangerContainer,
    onError = DangerRed
)

val MalikZidiiShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MalikZidiiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = MalikZidiiTypography,
        shapes = MalikZidiiShapes,
        content = content
    )
}
