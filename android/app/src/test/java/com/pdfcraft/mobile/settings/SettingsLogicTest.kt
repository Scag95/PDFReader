package com.pdfcraft.mobile.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import com.pdfcraft.mobile.util.TestStrings
import org.junit.Test

class SettingsLogicTest {
    @Before fun spanish() = TestStrings.installEs()

    @Test fun systemFollowsSystemFlag() {
        assertTrue(ThemeMode.SYSTEM.isDark(systemDark = true))
        assertFalse(ThemeMode.SYSTEM.isDark(systemDark = false))
    }

    @Test fun lightAndDarkIgnoreSystemFlag() {
        assertFalse(ThemeMode.LIGHT.isDark(true))
        assertFalse(ThemeMode.LIGHT.isDark(false))
        assertTrue(ThemeMode.DARK.isDark(true))
        assertTrue(ThemeMode.DARK.isDark(false))
    }

    @Test fun labelsAreSpanish() {
        assertEquals(listOf("Sistema", "Claro", "Oscuro"), ThemeMode.entries.map { TestStrings.es.get(it.labelRes) })
    }

    @Test fun persistedValueRoundTrips() {
        ThemeMode.entries.forEach { assertEquals(it, ThemeMode.fromStored(it.stored)) }
    }

    @Test fun unknownOrMissingStoredValueIsSystem() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStored(null))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStored(""))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStored("purple"))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStored("DARK2"))
    }

    @Test fun cacheSizeFormatting() {
        assertEquals("0 KB", formatCacheSize(0))
        assertEquals("0 KB", formatCacheSize(-5))
        assertEquals("1 KB", formatCacheSize(1))
        assertEquals("1 KB", formatCacheSize(1024))
        assertEquals("512 KB", formatCacheSize(512 * 1024L))
        assertEquals("1,0 MB", formatCacheSize(1024 * 1024L))
        assertEquals("62,4 MB", formatCacheSize((62.4 * 1024 * 1024).toLong()))
        assertEquals("1,5 GB", formatCacheSize((1.5 * 1024 * 1024 * 1024).toLong()))
    }
}
