package com.pdfcraft.mobile.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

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

    // API 26-32 (R3-004/R4-001): a forced language sets the process default; Sistema restores the system one.
    @Test fun forcedLanguageBecomesTheDefaultLocale() {
        val system = Locale.forLanguageTag("de-DE")
        assertEquals(Locale.forLanguageTag("fr"), defaultLocaleFor(AppLanguage.FRENCH, system))
        assertEquals(Locale.forLanguageTag("pt-BR"), defaultLocaleFor(AppLanguage.PORTUGUESE_BR, system))
    }

    @Test fun systemRestoresTheOriginalSystemLocale() {
        val system = Locale.forLanguageTag("de-DE")
        Locale.setDefault(Locale.FRENCH) // left over by an earlier forced choice
        try {
            assertEquals(system, defaultLocaleFor(AppLanguage.SYSTEM, system))
        } finally {
            Locale.setDefault(Locale.ENGLISH)
        }
    }

    // LanguageStore.load parsing without Android.
    @Test fun api33UsesTheFirstApplicationLocale() {
        assertEquals(AppLanguage.FRENCH, LanguageStore.languageFrom(33, "fr-FR", "es"))
        assertEquals(AppLanguage.PORTUGUESE_BR, LanguageStore.languageFrom(34, "pt-BR", null))
        assertEquals(AppLanguage.SYSTEM, LanguageStore.languageFrom(33, null, "es"))
        assertEquals(AppLanguage.SYSTEM, LanguageStore.languageFrom(33, "", "fr"))
        assertEquals(AppLanguage.SYSTEM, LanguageStore.languageFrom(35, "de-DE", "fr"))
    }

    @Test fun olderApisUseTheStoredValue() {
        assertEquals(AppLanguage.SPANISH, LanguageStore.languageFrom(26, "fr", "es"))
        assertEquals(AppLanguage.PORTUGUESE_BR, LanguageStore.languageFrom(32, null, "pt-BR"))
        assertEquals(AppLanguage.SYSTEM, LanguageStore.languageFrom(30, null, null))
        assertEquals(AppLanguage.SYSTEM, LanguageStore.languageFrom(30, null, "system"))
        assertEquals(AppLanguage.SYSTEM, LanguageStore.languageFrom(30, null, "xx"))
    }
}
