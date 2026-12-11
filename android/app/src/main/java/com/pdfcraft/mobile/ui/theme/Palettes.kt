package com.pdfcraft.mobile.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.pdfcraft.mobile.settings.AppPalette

// "Arena" palette (design/pdfcraft-libre/07-nativo-paletas.html and 08-arena-oscuro.html):
// warm paper neutrals with a graphite primary; the dark variant uses warm graphite, not pure black.

internal val ArenaLight = lightColorScheme(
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

internal val ArenaDark = darkColorScheme(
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
 * Design tokens of one palette in one mode (see design/pdfcraft-libre/07-nativo-paletas.html and 09-paletas-nuevas.html).
 * [terC] is the tertiary container; [out] the subtle outline (outlineVariant).
 */
private class Tokens(
    val bg: Long, val s1: Long, val s2: Long,
    val pri: Long, val onPri: Long, val priC: Long, val onPriC: Long,
    val terC: Long, val text: Long, val muted: Long, val out: Long
)

private fun c(v: Long) = Color(v or 0xFF000000)

/** Maps tokens to the full Material 3 scheme; [other] is the same palette's opposite mode (for inversePrimary). */
private fun build(t: Tokens, other: Tokens, dark: Boolean): ColorScheme {
    val bg = c(t.bg); val s1 = c(t.s1); val s2 = c(t.s2); val text = c(t.text); val muted = c(t.muted); val out = c(t.out)
    val terC = c(t.terC)
    val secondary = if (dark) lerp(muted, text, 0.35f) else muted
    val tertiary = if (dark) lerp(terC, text, 0.65f) else lerp(terC, text, 0.6f)
    val onFilled = if (dark) bg else Color.White
    val outline = lerp(out, muted, 0.5f)
    return if (dark) darkColorScheme(
        primary = c(t.pri), onPrimary = c(t.onPri), primaryContainer = c(t.priC), onPrimaryContainer = c(t.onPriC),
        secondary = secondary, onSecondary = onFilled, secondaryContainer = s2, onSecondaryContainer = text,
        tertiary = tertiary, onTertiary = onFilled, tertiaryContainer = terC, onTertiaryContainer = text,
        background = bg, onBackground = text, surface = bg, onSurface = text,
        surfaceVariant = s2, onSurfaceVariant = muted, surfaceTint = c(t.pri),
        inverseSurface = text, inverseOnSurface = bg, inversePrimary = c(other.pri),
        outline = outline, outlineVariant = out,
        surfaceBright = lerp(s2, text, 0.08f), surfaceDim = bg,
        surfaceContainerLowest = lerp(bg, Color.Black, 0.25f), surfaceContainerLow = lerp(bg, s1, 0.5f),
        surfaceContainer = s1, surfaceContainerHigh = s2, surfaceContainerHighest = lerp(s2, text, 0.07f)
    ) else lightColorScheme(
        primary = c(t.pri), onPrimary = c(t.onPri), primaryContainer = c(t.priC), onPrimaryContainer = c(t.onPriC),
        secondary = secondary, onSecondary = onFilled, secondaryContainer = s2, onSecondaryContainer = text,
        tertiary = tertiary, onTertiary = onFilled, tertiaryContainer = terC, onTertiaryContainer = text,
        background = bg, onBackground = text, surface = bg, onSurface = text,
        surfaceVariant = s1, onSurfaceVariant = muted, surfaceTint = c(t.pri),
        inverseSurface = text, inverseOnSurface = bg, inversePrimary = c(other.pri),
        outline = outline, outlineVariant = out,
        surfaceBright = bg, surfaceDim = lerp(s2, text, 0.06f),
        surfaceContainerLowest = Color.White, surfaceContainerLow = lerp(bg, s1, 0.5f),
        surfaceContainer = s1, surfaceContainerHigh = lerp(s1, s2, 0.5f), surfaceContainerHighest = s2
    )
}

// Salvia / Azul niebla: light and dark bg, s1, primary and text come from 07-nativo-paletas.html; the rest of the
// dark variant is derived like Arena's dark (08-arena-oscuro.html): s2 one step lighter than s1, on-primary a deep
// shade of the hue, primary container a mid shade with the light container as its text, muted/outline desaturated greys.
private val SalviaLight = Tokens(0xF6F7F4, 0xE9ECE5, 0xDCE3D8, 0x4F6352, 0xFFFFFF, 0xD2E3CF, 0x0F1F12, 0xECE3CF, 0x1A1C19, 0x5A6157, 0xC3C8BF)
private val SalviaDark = Tokens(0x121411, 0x1C1F1B, 0x272B26, 0xB5CDB2, 0x1F3321, 0x3A4D3D, 0xD2E3CF, 0x403A2A, 0xE2E3DD, 0xAAB0A6, 0x43493F)
private val AzulLight = Tokens(0xF6F8FA, 0xE8EDF2, 0xD9E2EA, 0x3D5A75, 0xFFFFFF, 0xD2E2EF, 0x0B1D2D, 0xEBE3DA, 0x191C1F, 0x56606A, 0xC2C9D0)
private val AzulDark = Tokens(0x111418, 0x1B2026, 0x262D35, 0xA9C7E2, 0x0F2A40, 0x2F4A63, 0xD2E2EF, 0x3D352C, 0xE1E3E7, 0xA8B2BD, 0x424A54)
// Arcilla, Mora, Grafito turquesa: 09-paletas-nuevas.html (s2 = surface 2, outline = out).
private val ArcillaLight = Tokens(0xFAF5F2, 0xF1E8E3, 0xE6D6CD, 0x8C4A35, 0xFFFFFF, 0xF4D9CD, 0x3A1409, 0xDFE6D0, 0x211A17, 0x6A5A53, 0xD3C3BA)
private val ArcillaDark = Tokens(0x181210, 0x241B18, 0x322621, 0xF0B9A3, 0x4A1D0E, 0x6B3420, 0xFFDBCD, 0x38402B, 0xF0E4DE, 0xBCAAA1, 0x52443D)
private val MoraLight = Tokens(0xFAF6F9, 0xF0E8EE, 0xE4D6E0, 0x7A3B64, 0xFFFFFF, 0xF3D9EA, 0x35102A, 0xDBE8DF, 0x1F1A1E, 0x645A62, 0xD0C3CC)
private val MoraDark = Tokens(0x161115, 0x221B21, 0x30262E, 0xEAB4D4, 0x4A1B3B, 0x66304F, 0xFFD8EE, 0x2F3F37, 0xEEE4EC, 0xBDAEBB, 0x514450)
private val GrafitoLight = Tokens(0xF4F6F7, 0xE6EAEC, 0xD6DDE0, 0x0F6B73, 0xFFFFFF, 0xC5E9EC, 0x00292D, 0xE8E2D4, 0x181C1E, 0x4E5A5F, 0xC3CBCF)
private val GrafitoDark = Tokens(0x101315, 0x1A1F22, 0x252C30, 0x7FD1D9, 0x00363B, 0x1F4D53, 0xC5F0F4, 0x3B3A31, 0xE3E8EA, 0xA9B4B8, 0x404A4F)

object Palettes {
    /** Light or dark scheme of a static palette; null for [AppPalette.DINAMICO] (built from the system wallpaper). */
    fun scheme(palette: AppPalette, dark: Boolean): ColorScheme? = when (palette) {
        AppPalette.ARENA -> if (dark) ArenaDark else ArenaLight
        AppPalette.SALVIA -> if (dark) build(SalviaDark, SalviaLight, true) else build(SalviaLight, SalviaDark, false)
        AppPalette.AZUL_NIEBLA -> if (dark) build(AzulDark, AzulLight, true) else build(AzulLight, AzulDark, false)
        AppPalette.ARCILLA -> if (dark) build(ArcillaDark, ArcillaLight, true) else build(ArcillaLight, ArcillaDark, false)
        AppPalette.MORA -> if (dark) build(MoraDark, MoraLight, true) else build(MoraLight, MoraDark, false)
        AppPalette.GRAFITO_TURQUESA -> if (dark) build(GrafitoDark, GrafitoLight, true) else build(GrafitoLight, GrafitoDark, false)
        AppPalette.DINAMICO -> null
    }
}
