package com.privateplayer.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val PrivateDarkColors = darkColorScheme(
    primary = Color(0xFF38BDF8),
    onPrimary = Color(0xFF06202E),
    primaryContainer = Color(0xFF0C4A6E),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = Color(0xFF818CF8),
    onSecondary = Color(0xFF15193B),
    background = Color(0xFF090B10),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF121621),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1C2333),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF334155),
    error = Color(0xFFF87171),
    onError = Color(0xFF3B0A0A)
)

@Composable
fun PrivateVideoPlayerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PrivateDarkColors,
        content = content
    )
}
