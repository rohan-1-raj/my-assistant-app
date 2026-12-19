package com.myassistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val MyAssistantDarkColorScheme = darkColorScheme(
    primary = CyanAccent,
    onPrimary = Color(0xFF03151A),
    primaryContainer = Color(0xFF0A2E38),
    onPrimaryContainer = CyanAccent,
    secondary = PurpleSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF281645),
    onSecondaryContainer = Color(0xFFD9B8FF),
    tertiary = GreenSuccess,
    onTertiary = Color(0xFF031A0E),
    background = BackgroundDark,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = SurfaceStroke,
    error = RedError,
    onError = Color.White
)

@Composable
fun MyAssistantTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = MyAssistantDarkColorScheme,
        typography = MyAssistantTypography,
        content = content
    )
}
