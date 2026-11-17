package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val DjDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = ObsidianBlack,
    primaryContainer = TealCyanDark,
    onPrimaryContainer = IceCyan,
    secondary = CoolSilver,
    onSecondary = ObsidianBlack,
    secondaryContainer = SlateSurface,
    onSecondaryContainer = PureWhite,
    tertiary = BrightCyan,
    onTertiary = ObsidianBlack,
    tertiaryContainer = GunmetalGrey,
    onTertiaryContainer = IceCyan,
    background = ObsidianBlack,
    onBackground = PureWhite,
    surface = MidnightCharcoal,
    onSurface = PureWhite,
    surfaceVariant = GunmetalGrey,
    onSurfaceVariant = CoolSilver,
    surfaceContainerLowest = ObsidianBlack,
    surfaceContainerLow = MidnightCharcoal,
    surfaceContainer = GunmetalGrey,
    surfaceContainerHigh = SlateSurface,
    surfaceContainerHighest = GraphiteBorder,
    outline = SteelGrey,
    outlineVariant = GraphiteBorder,
    error = AlertCoral,
    onError = PureWhite,
    errorContainer = AlertDarkBg,
    onErrorContainer = MistGrey
)

private val DjLightColorScheme = lightColorScheme(
    primary = DeepCyan,
    onPrimary = PureWhite,
    primaryContainer = FrostCyanLight,
    onPrimaryContainer = PitchBlack,
    secondary = SteelGrey,
    onSecondary = PureWhite,
    secondaryContainer = MistGrey,
    onSecondaryContainer = PitchBlack,
    tertiary = BrightCyan,
    onTertiary = PitchBlack,
    tertiaryContainer = SoftCloudGrey,
    onTertiaryContainer = PitchBlack,
    background = PureWhite,
    onBackground = PitchBlack,
    surface = PureWhite,
    onSurface = PitchBlack,
    surfaceVariant = SoftCloudGrey,
    onSurfaceVariant = SteelGrey,
    surfaceContainerLowest = PureWhite,
    surfaceContainerLow = SoftCloudGrey,
    surfaceContainer = MistGrey,
    surfaceContainerHigh = ColorTokens.LightCardHigh,
    surfaceContainerHighest = ColorTokens.LightCardHighest,
    outline = SteelGrey,
    outlineVariant = MistGrey,
    error = AlertCoral,
    onError = PureWhite
)

private object ColorTokens {
    val LightCardHigh = androidx.compose.ui.graphics.Color(0xFFD5DDE5)
    val LightCardHighest = androidx.compose.ui.graphics.Color(0xFFC8D2DC)
}

val DjDetectiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun DjDetectiveTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DjDarkColorScheme else DjLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = DjDetectiveTypography,
        shapes = DjDetectiveShapes,
        content = content
    )
}
