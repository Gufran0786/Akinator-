package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val MindGenieColorScheme = darkColorScheme(
    primary = GenieCyan,
    onPrimary = GenieCyanDark,
    primaryContainer = MidnightSurfaceHigh,
    onPrimaryContainer = GenieCyan,
    secondary = GenieGold,
    onSecondary = GenieGoldDark,
    secondaryContainer = ColorTokens.GoldContainer,
    onSecondaryContainer = GenieGold,
    tertiary = GenieViolet,
    onTertiary = MidnightBg,
    background = MidnightBg,
    onBackground = TextPrimary,
    surface = MidnightDeep,
    onSurface = TextPrimary,
    surfaceVariant = MidnightSurface,
    onSurfaceVariant = TextSecondary,
    surfaceContainer = MidnightSurface,
    surfaceContainerHigh = MidnightSurfaceHigh,
    outline = MidnightOutline,
    error = ErrorCoral,
    onError = MidnightBg
)

private object ColorTokens {
    val GoldContainer = androidx.compose.ui.graphics.Color(0xFF33260C)
}

val MindGenieShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

@Composable
fun MindGenieTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = MindGenieColorScheme,
        typography = MindGenieTypography,
        shapes = MindGenieShapes,
        content = content
    )
}
