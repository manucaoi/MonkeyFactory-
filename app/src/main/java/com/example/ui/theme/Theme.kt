package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val GillaColorScheme = darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = EmeraldOnPrimary,
    primaryContainer = EmeraldContainer,
    onPrimaryContainer = OnDarkText,
    secondary = AmberSecondary,
    onSecondary = AmberOnSecondary,
    secondaryContainer = AmberContainer,
    onSecondaryContainer = OnDarkText,
    tertiary = CrystalTertiary,
    onTertiary = CrystalOnTertiary,
    background = JungleVoid,
    onBackground = OnDarkText,
    surface = JungleSurface,
    onSurface = OnDarkText,
    surfaceVariant = JungleSurfaceElevated,
    onSurfaceVariant = MutedText,
    surfaceContainerHigh = JungleSurfaceHighest,
    outline = JungleOutline,
    error = DangerCoral,
    onError = JungleVoid
)

private val GillaShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun GillaPrimoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = GillaColorScheme,
        typography = Typography,
        shapes = GillaShapes,
        content = content
    )
}
