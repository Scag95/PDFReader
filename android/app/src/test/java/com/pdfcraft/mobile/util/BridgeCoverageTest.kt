package com.pdfcraft.mobile.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Spanish texts thrown by the Rust bridge (tools_jni.rs) are translated for en/pt/fr and untouched in es. */
class BridgeCoverageTest {
    private val bridgeMessages = listOf(
        "Los metadatos no son válidos",
        "No se pudo leer las zonas a censurar",
        "Escribe el texto del párrafo",
        "El párrafo 3 no existe en la página 2",
        "La página 4 no existe"
    )

    @Test fun bridgeMessagesAreTranslatedOutsideSpanish() {
        for (m in bridgeMessages) for ((lang, strings) in listOf("en" to TestStrings.en, "pt" to TestStrings.pt, "fr" to TestStrings.fr)) {
            val shown = friendlyMessage(m, strings)
            assertNotEquals("$lang: $m", m, shown)
            assertNotEquals("$lang: $m", friendlyMessage("something odd", strings), shown)
        }
    }

    @Test fun bridgeMessagesPassThroughInSpanish() {
        for (m in bridgeMessages) assertEquals(m, friendlyMessage(m, TestStrings.es))
    }

    @Test fun wrongPasswordStillWinsInEveryLanguage() {
        for ((lang, strings) in TestStrings.all) {
            assertEquals(
                lang,
                strings.get(com.pdfcraft.mobile.R.string.err_wrong_password),
                friendlyMessage("No se pudo abrir el PDF: the password is incorrect", strings)
            )
        }
    }
}
