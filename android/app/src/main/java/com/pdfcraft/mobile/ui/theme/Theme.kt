package com.pdfcraft.mobile.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val CrimsonRed = Color(0xFFB70228)
private val CrimsonLight = Color(0xFFFFB3B8)

private val LightColors = lightColorScheme(
    primary = CrimsonRed,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDADB),
    onPrimaryContainer = Color(0xFF40000A),
    secondary = Color(0xFF535F70),
    onSecondary = Color.White,
    background = Color(0xFFF3F3F6),
    onBackground = Color(0xFF15161A),
    surface = Color.White,
    onSurface = Color(0xFF15161A),
    surfaceVariant = Color(0xFFEBEBEF),
    onSurfaceVariant = Color(0xFF525661)
)

private val DarkColors = darkColorScheme(
    primary = CrimsonLight,
    onPrimary = Color(0xFF680014),
    primaryContainer = Color(0xFF91001E),
    onPrimaryContainer = Color(0xFFFFDADB),
    secondary = Color(0xFFBBC7DB),
    onSecondary = Color(0xFF253140),
    background = Color(0xFF121316),
    onBackground = Color(0xFFF2F3F7),
    surface = Color(0xFF1A1C20),
    onSurface = Color(0xFFF2F3F7),
    surfaceVariant = Color(0xFF2A2D35),
    onSurfaceVariant = Color(0xFFB8BDC8)
)

@Composable
fun PdfCraftTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
