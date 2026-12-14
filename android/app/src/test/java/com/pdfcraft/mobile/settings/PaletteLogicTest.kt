package com.pdfcraft.mobile.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaletteLogicTest {
    @Test fun defaultIsDynamicColor() {
        assertEquals(AppPalette.DINAMICO, AppPalette.DEFAULT)
    }

    @Test fun defaultDrawsArenaBelowAndroid12AndDynamicFrom12() {
        assertEquals(AppPalette.ARENA, AppPalette.DEFAULT.effective(26))
        assertEquals(AppPalette.ARENA, AppPalette.DEFAULT.effective(30))
        assertEquals(AppPalette.DINAMICO, AppPalette.DEFAULT.effective(31))
    }

    @Test fun explicitArenaChoiceIsKept() {
        assertEquals(AppPalette.ARENA, AppPalette.fromStored("arena"))
    }

    @Test fun sevenPalettesInOrder() {
        assertEquals(
            listOf(
                AppPalette.ARENA, AppPalette.SALVIA, AppPalette.AZUL_NIEBLA, AppPalette.ARCILLA,
                AppPalette.MORA, AppPalette.GRAFITO_TURQUESA, AppPalette.DINAMICO
            ),
            AppPalette.entries
        )
    }

    @Test fun persistedValueRoundTrips() {
        AppPalette.entries.forEach { assertEquals(it, AppPalette.fromStored(it.stored)) }
        assertEquals(AppPalette.entries.size, AppPalette.entries.map { it.stored }.toSet().size)
    }

    @Test fun unknownOrMissingStoredValueIsDynamicColor() {
        assertEquals(AppPalette.DINAMICO, AppPalette.fromStored(null))
        assertEquals(AppPalette.DINAMICO, AppPalette.fromStored(""))
        assertEquals(AppPalette.DINAMICO, AppPalette.fromStored("neon"))
        assertEquals(AppPalette.DINAMICO, AppPalette.fromStored("SALVIA"))
    }

    @Test fun dynamicNeedsAndroid12() {
        assertFalse(AppPalette.isDynamicSupported(26))
        assertFalse(AppPalette.isDynamicSupported(30))
        assertTrue(AppPalette.isDynamicSupported(31))
        assertTrue(AppPalette.isDynamicSupported(35))
    }

    @Test fun dynamicFallsBackToArenaBelowAndroid12() {
        assertEquals(AppPalette.ARENA, AppPalette.DINAMICO.effective(30))
        assertEquals(AppPalette.DINAMICO, AppPalette.DINAMICO.effective(31))
    }

    @Test fun otherPalettesAreNeverReplaced() {
        AppPalette.entries.filter { it != AppPalette.DINAMICO }.forEach {
            assertEquals(it, it.effective(26))
            assertEquals(it, it.effective(35))
        }
    }
}
