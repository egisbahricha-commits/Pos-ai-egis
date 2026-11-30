package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFEDE7E7),
    onPrimary = Color(0xFF141212),
    primaryContainer = Color(0xFF2D2726),
    onPrimaryContainer = Color(0xFFEDE7E7),
    secondary = Color(0xFF34D399),
    onSecondary = Color(0xFF064E3B),
    secondaryContainer = Color(0xFF064E3B),
    onSecondaryContainer = Color(0xFFD1FAE5),
    tertiary = Amber400,
    background = DarkBgCanvas,
    surface = DarkSurfaceWhite,
    surfaceVariant = DarkSurfaceStrong,
    onBackground = Color(0xFFF6F2F2),
    onSurface = Color(0xFFF6F2F2),
    onSurfaceVariant = Color(0xFFC8BFBF),
    error = Color(0xFFF87171),
    outline = DarkBorderInput
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF181616),
    onPrimary = Color(0xFFF6F3F3),
    primaryContainer = Color(0xFFEDE7E7),
    onPrimaryContainer = Color(0xFF181616),
    secondary = Color(0xFF15803D),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD1FAE5),
    onSecondaryContainer = Emerald900,
    tertiary = Amber500,
    background = LightBgCanvas,
    surface = LightSurfaceWhite,
    surfaceVariant = LightSurfaceStrong,
    onBackground = Color(0xFF141212),
    onSurface = Color(0xFF141212),
    onSurfaceVariant = Color(0xFF6A6262),
    error = Color(0xFFDC2626),
    outline = LightBorderInput
)

@Composable
fun GeraiUnaTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    CompositionLocalProvider(LocalIsDarkTheme provides darkTheme) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
