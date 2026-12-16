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
        "La página 4 no existe",
        "El formato de estilo no es válido (línea 2)",
        "El tramo 3-9 no está dentro del texto",
        "Los tramos de estilo se solapan",
        "El estilo «negrita» no es válido",
        "El valor «2» de «bold» no es válido",
        "El tamaño de letra debe estar entre 1 y 1000 pt",
        "El color «zz» no es válido",
        "El estilo «peso» no existe",
        "La fuente «F7» no está en esta página",
        "La fuente «Garamond» no tiene negrita ni cursiva: elige Helvetica, Times o Courier",
        "La fuente elegida no puede mostrar el carácter U+00E9: elige otra fuente",
        "No se pudo leer el archivo de fuente",
        "El archivo no es una fuente TrueType u OpenType válida",
        "La fuente no declara una licencia libre (OFL, Apache, Ubuntu, Bitstream Vera o MIT) y no se puede incrustar",
        "Esta familia de fuentes no se puede incrustar",
        "No se pudo leer el estilo del párrafo"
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
