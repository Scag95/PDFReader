package com.pdfcraft.mobile.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.pdfcraft.mobile.settings.AppPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PalettesTest {
    private fun lin(c: Float): Double = if (c <= 0.03928f) c / 12.92 else Math.pow(((c + 0.055) / 1.055), 2.4)
    private fun lum(c: Color): Double = 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
    private fun contrast(a: Color, b: Color): Double {
        val (hi, lo) = lum(a).let { x -> lum(b).let { y -> if (x > y) x to y else y to x } }
        return (hi + 0.05) / (lo + 0.05)
    }

    private val staticPalettes = AppPalette.entries.filter { it != AppPalette.DINAMICO }

    private fun check(name: String, fg: Color, bg: Color) =
        assertTrue("$name contrast ${contrast(fg, bg)}", contrast(fg, bg) >= 4.5)

    private fun assertReadable(label: String, s: ColorScheme) {
        check("$label text/background", s.onBackground, s.background)
        check("$label text/surface", s.onSurface, s.surface)
        check("$label text/s1", s.onSurface, s.surfaceContainer)
        check("$label text/s2", s.onSurface, s.surfaceContainerHighest)
        check("$label muted/background", s.onSurfaceVariant, s.background)
        check("$label muted/s1", s.onSurfaceVariant, s.surfaceVariant)
        check("$label onPrimary/primary", s.onPrimary, s.primary)
        check("$label primary/background", s.primary, s.background)
        check("$label onPrimaryContainer/primaryContainer", s.onPrimaryContainer, s.primaryContainer)
        check("$label onSecondary/secondary", s.onSecondary, s.secondary)
        check("$label onSecondaryContainer/secondaryContainer", s.onSecondaryContainer, s.secondaryContainer)
        check("$label onTertiary/tertiary", s.onTertiary, s.tertiary)
        check("$label onTertiaryContainer/tertiaryContainer", s.onTertiaryContainer, s.tertiaryContainer)
        check("$label inverseOnSurface/inverseSurface", s.inverseOnSurface, s.inverseSurface)
    }

    @Test fun everyStaticPaletteHasReadableLightAndDarkSchemes() {
        staticPalettes.forEach { p ->
            assertReadable("${p.stored} light", Palettes.scheme(p, dark = false)!!)
            assertReadable("${p.stored} dark", Palettes.scheme(p, dark = true)!!)
        }
    }

    @Test fun dynamicHasNoStaticScheme() {
        assertNull(Palettes.scheme(AppPalette.DINAMICO, dark = false))
        assertNull(Palettes.scheme(AppPalette.DINAMICO, dark = true))
    }

    @Test fun lightIsLightAndDarkIsDark() {
        staticPalettes.forEach { p ->
            assertTrue(lum(Palettes.scheme(p, false)!!.background) > 0.5)
            assertTrue(lum(Palettes.scheme(p, true)!!.background) < 0.1)
        }
    }

    @Test fun arenaKeepsItsSpecTokens() {
        val l = Palettes.scheme(AppPalette.ARENA, false)!!
        assertEquals(0xFFF8F6F3.toInt(), l.background.toArgb())
        assertEquals(0xFFEEEAE4.toInt(), l.surfaceContainer.toArgb())
        assertEquals(0xFFE2DCD3.toInt(), l.surfaceContainerHighest.toArgb())
        assertEquals(0xFF5B5046.toInt(), l.primary.toArgb())
        assertEquals(0xFFE7DDD0.toInt(), l.primaryContainer.toArgb())
        assertEquals(0xFFDDE5E0.toInt(), l.tertiaryContainer.toArgb())
        assertEquals(0xFF1E1B18.toInt(), l.onBackground.toArgb())
        assertEquals(0xFF645D56.toInt(), l.onSurfaceVariant.toArgb())
        val d = Palettes.scheme(AppPalette.ARENA, true)!!
        assertEquals(0xFF151311.toInt(), d.background.toArgb())
        assertEquals(0xFF211E1B.toInt(), d.surfaceContainer.toArgb())
        assertEquals(0xFF2E2A26.toInt(), d.surfaceVariant.toArgb())
        assertEquals(0xFFD9C9B6.toInt(), d.primary.toArgb())
        assertEquals(0xFF2A2118.toInt(), d.onPrimary.toArgb())
        assertEquals(0xFF4A4036.toInt(), d.primaryContainer.toArgb())
        assertEquals(0xFFF1E5D7.toInt(), d.onPrimaryContainer.toArgb())
        assertEquals(0xFF33413A.toInt(), d.tertiaryContainer.toArgb())
        assertEquals(0xFFEDE7E0.toInt(), d.onBackground.toArgb())
        assertEquals(0xFFB3AAA0.toInt(), d.onSurfaceVariant.toArgb())
        assertEquals(0xFF4B453F.toInt(), d.outlineVariant.toArgb())
    }

    @Test fun designTokensOfNewPalettes() {
        assertEquals(0xFF4F6352.toInt(), Palettes.scheme(AppPalette.SALVIA, false)!!.primary.toArgb())
        assertEquals(0xFF121411.toInt(), Palettes.scheme(AppPalette.SALVIA, true)!!.background.toArgb())
        assertEquals(0xFF3D5A75.toInt(), Palettes.scheme(AppPalette.AZUL_NIEBLA, false)!!.primary.toArgb())
        assertEquals(0xFFA9C7E2.toInt(), Palettes.scheme(AppPalette.AZUL_NIEBLA, true)!!.primary.toArgb())
        assertEquals(0xFF8C4A35.toInt(), Palettes.scheme(AppPalette.ARCILLA, false)!!.primary.toArgb())
        assertEquals(0xFF66304F.toInt(), Palettes.scheme(AppPalette.MORA, true)!!.primaryContainer.toArgb())
        assertEquals(0xFF0F6B73.toInt(), Palettes.scheme(AppPalette.GRAFITO_TURQUESA, false)!!.primary.toArgb())
        assertEquals(0xFF7FD1D9.toInt(), Palettes.scheme(AppPalette.GRAFITO_TURQUESA, true)!!.primary.toArgb())
    }
}
