package com.pdfcraft.mobile.util

import com.pdfcraft.mobile.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Errors of «Editar texto» thrown by the bridge (text_edit.rs). */
class EditTextErrorMessagesTest {
    @Test fun blankTextPassesThroughInSpanishAndIsTranslatedInEnglish() {
        val m = "Escribe el texto del párrafo"
        assertEquals(m, friendlyMessage(m, TestStrings.es))
        assertEquals("Type the text of the paragraph", friendlyMessage(m, TestStrings.en))
    }

    @Test fun missingParagraphKeepsItsNumbers() {
        val m = "El párrafo 10 no existe en la página 2"
        assertEquals(m, friendlyMessage(m, TestStrings.es))
        assertEquals("Paragraph 10 doesn\u2019t exist on page 2", friendlyMessage(m, TestStrings.en))
        assertEquals("Le paragraphe 10 n\u2019existe pas à la page 2", friendlyMessage(m, TestStrings.fr))
        assertEquals("O parágrafo 10 não existe na página 2", friendlyMessage(m, TestStrings.pt))
    }

    @Test fun engineFailureHidesTheEnglishDetailInEveryLanguage() {
        val m = "No se pudo editar el texto: layout failed for glyph run"
        assertEquals("No se pudo editar el texto de este párrafo", friendlyMessage(m, TestStrings.es))
        assertEquals("Could not edit the text of this paragraph", friendlyMessage(m, TestStrings.en))
        for ((lang, s) in TestStrings.all) {
            val shown = friendlyMessage(m, s)
            assertEquals(lang, s.get(R.string.err_text_edit_failed), shown)
            assertFalse(lang, shown.contains("layout"))
        }
    }

    @Test fun pageWithoutTheCountIsTranslated() {
        val m = "La página 4 no existe"
        assertEquals(m, friendlyMessage(m, TestStrings.es))
        assertEquals("Page 4 doesn\u2019t exist", friendlyMessage(m, TestStrings.en))
        assertEquals("Page 4 doesn\u2019t exist: the PDF has 1 page", friendlyMessage("La página 4 no existe: el PDF tiene 1", TestStrings.en))
    }
}
