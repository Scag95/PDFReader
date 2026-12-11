package com.pdfcraft.mobile.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LanguageLogicTest {
    @Test fun storedValuesParse() {
        assertEquals(AppLanguage.SPANISH, AppLanguage.fromStored("es"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromStored("en"))
        assertEquals(AppLanguage.PORTUGUESE_BR, AppLanguage.fromStored("pt-BR"))
        assertEquals(AppLanguage.FRENCH, AppLanguage.fromStored("fr"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromStored("system"))
    }

    @Test fun unknownOrMissingStoredValueIsSystem() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromStored(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromStored(""))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromStored("de"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromStored("ES"))
    }

    @Test fun storedValueRoundTrips() {
        AppLanguage.entries.forEach { assertEquals(it, AppLanguage.fromStored(it.stored)) }
    }

    @Test fun explicitLanguageIgnoresTheSystem() {
        assertEquals("fr", resolveLanguageTag(AppLanguage.FRENCH, "es"))
        assertEquals("pt-BR", resolveLanguageTag(AppLanguage.PORTUGUESE_BR, "en"))
        assertEquals("en", resolveLanguageTag(AppLanguage.ENGLISH, "fr"))
        assertEquals("es", resolveLanguageTag(AppLanguage.SPANISH, null))
    }

    @Test fun systemUsesTheSystemLanguageWhenSupported() {
        assertEquals("es", resolveLanguageTag(AppLanguage.SYSTEM, "es"))
        assertEquals("en", resolveLanguageTag(AppLanguage.SYSTEM, "en"))
        assertEquals("fr", resolveLanguageTag(AppLanguage.SYSTEM, "fr"))
        assertEquals("pt-BR", resolveLanguageTag(AppLanguage.SYSTEM, "pt"))
    }

    @Test fun systemFallsBackToEnglishWhenUnsupported() {
        assertEquals("en", resolveLanguageTag(AppLanguage.SYSTEM, "de"))
        assertEquals("en", resolveLanguageTag(AppLanguage.SYSTEM, "ja"))
        assertEquals("en", resolveLanguageTag(AppLanguage.SYSTEM, ""))
        assertEquals("en", resolveLanguageTag(AppLanguage.SYSTEM, null))
    }

    @Test fun languageOfALocaleTagMapsToTheChoice() {
        assertEquals(AppLanguage.PORTUGUESE_BR, AppLanguage.fromLocaleTag("pt-BR"))
        assertEquals(AppLanguage.PORTUGUESE_BR, AppLanguage.fromLocaleTag("pt-PT"))
        assertEquals(AppLanguage.FRENCH, AppLanguage.fromLocaleTag("fr-CA"))
        assertEquals(AppLanguage.SPANISH, AppLanguage.fromLocaleTag("es"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromLocaleTag("de-DE"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromLocaleTag(""))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromLocaleTag(null))
    }

    @Test fun systemHasNoForcedTag() {
        assertNull(AppLanguage.SYSTEM.tag)
    }
}
