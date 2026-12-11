package com.pdfcraft.mobile.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

// "Arena" palette (design/pdfcraft-libre/07-nativo-paletas.html and 08-arena-oscuro.html):
// warm paper neutrals with a graphite primary; the dark variant uses warm graphite, not pure black.

private val ArenaLight = lightColorScheme(
    primary = Color(0xFF5B5046),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE7DDD0),
    onPrimaryContainer = Color(0xFF221A12),
    secondary = Color(0xFF645D56),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE2DCD3),
    onSecondaryContainer = Color(0xFF1E1B18),
    tertiary = Color(0xFF4F6158),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDDE5E0),
    onTertiaryContainer = Color(0xFF0C1F16),
    background = Color(0xFFF8F6F3),
    onBackground = Color(0xFF1E1B18),
    surface = Color(0xFFF8F6F3),
    onSurface = Color(0xFF1E1B18),
    surfaceVariant = Color(0xFFEEEAE4),
    onSurfaceVariant = Color(0xFF645D56),
    surfaceTint = Color(0xFF5B5046),
    inverseSurface = Color(0xFF33302C),
    inverseOnSurface = Color(0xFFF5EFE8),
    inversePrimary = Color(0xFFD9C9B6),
    outline = Color(0xFF8A8178),
    outlineVariant = Color(0xFFCDC6BD),
    surfaceBright = Color(0xFFF8F6F3),
    surfaceDim = Color(0xFFDDD7CF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F0EB),
    surfaceContainer = Color(0xFFEEEAE4),
    surfaceContainerHigh = Color(0xFFE8E3DC),
    surfaceContainerHighest = Color(0xFFE2DCD3)
)

private val ArenaDark = darkColorScheme(
    primary = Color(0xFFD9C9B6),
    onPrimary = Color(0xFF2A2118),
    primaryContainer = Color(0xFF4A4036),
    onPrimaryContainer = Color(0xFFF1E5D7),
    secondary = Color(0xFFCFC5BA),
    onSecondary = Color(0xFF352F29),
    secondaryContainer = Color(0xFF2E2A26),
    onSecondaryContainer = Color(0xFFEDE7E0),
    tertiary = Color(0xFFB9CBC0),
    onTertiary = Color(0xFF23332B),
    tertiaryContainer = Color(0xFF33413A),
    onTertiaryContainer = Color(0xFFD5E7DC),
    background = Color(0xFF151311),
    onBackground = Color(0xFFEDE7E0),
    surface = Color(0xFF151311),
    onSurface = Color(0xFFEDE7E0),
    surfaceVariant = Color(0xFF2E2A26),
    onSurfaceVariant = Color(0xFFB3AAA0),
    surfaceTint = Color(0xFFD9C9B6),
    inverseSurface = Color(0xFFEDE7E0),
    inverseOnSurface = Color(0xFF33302C),
    inversePrimary = Color(0xFF5B5046),
    outline = Color(0xFF8C847B),
    outlineVariant = Color(0xFF4B453F),
    surfaceBright = Color(0xFF3B3632),
    surfaceDim = Color(0xFF151311),
    surfaceContainerLowest = Color(0xFF100E0D),
    surfaceContainerLow = Color(0xFF1A1816),
    surfaceContainer = Color(0xFF211E1B),
    surfaceContainerHigh = Color(0xFF2B2724),
    surfaceContainerHighest = Color(0xFF36322E)
)

/**
 * App theme. Follows the system light/dark setting for now.
 *
 * TODO(theme-selector, odd/tasks/pdfcraft-libre.md T8): a future version lets the user pick
 * System / Light / Dark in Ajustes; persist the choice and pass it as [darkTheme].
 */
@Composable
fun PdfCraftTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val scheme = if (darkTheme) ArenaDark else ArenaLight
    MaterialTheme(colorScheme = scheme) {
        // Screens that paint their own background (tool flow) have no Surface above them, so
        // un-coloured Text would fall back to black and vanish in dark mode.
        CompositionLocalProvider(LocalContentColor provides scheme.onBackground, content = content)
    }
}
