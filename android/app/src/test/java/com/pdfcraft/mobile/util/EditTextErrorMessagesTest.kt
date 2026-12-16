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

    @Test fun styledEditErrorsKeepTheirDetails() {
        val en = TestStrings.en
        assertEquals("The style format is not valid (line 2)", friendlyMessage("El formato de estilo no es válido (línea 2)", en))
        assertEquals("The range 3-9 is not inside the text", friendlyMessage("El tramo 3-9 no está dentro del texto", en))
        assertEquals("The value “2” of “bold” is not valid", friendlyMessage("El valor «2» de «bold» no es válido", en))
        assertEquals("The style “peso” doesn’t exist", friendlyMessage("El estilo «peso» no existe", en))
        assertEquals("The style “negrita” is not valid", friendlyMessage("El estilo «negrita» no es válido", en))
        assertEquals(
            "The font “Garamond” has no bold or italic: choose Helvetica, Times or Courier",
            friendlyMessage("La fuente «Garamond» no tiene negrita ni cursiva: elige Helvetica, Times o Courier", en)
        )
        assertEquals(
            "The chosen font can’t show the character U+00E9: choose another font",
            friendlyMessage("La fuente elegida no puede mostrar el carácter U+00E9: elige otra fuente", en)
        )
        assertEquals("A fonte “F7” não está nesta página", friendlyMessage("La fuente «F7» no está en esta página", TestStrings.pt))
    }

    @Test fun refusedFontPassesThroughInSpanish() {
        val m = "La fuente no declara una licencia libre (OFL, Apache, Ubuntu, Bitstream Vera o MIT) y no se puede incrustar"
        assertEquals(m, friendlyMessage(m, TestStrings.es))
        assertEquals(
            "The font doesn’t declare an open license (OFL, Apache, Ubuntu, Bitstream Vera or MIT) and can’t be embedded",
            friendlyMessage(m, TestStrings.en)
        )
    }
}
