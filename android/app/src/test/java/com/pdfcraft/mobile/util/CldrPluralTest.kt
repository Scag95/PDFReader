package com.pdfcraft.mobile.util

import com.pdfcraft.mobile.reader.pagesLabel
import org.junit.Assert.assertEquals
import org.junit.Test

/** The JVM fake picks plural forms like Android (CLDR): fr and pt-BR use "one" for 0 and 1. */
class CldrPluralTest {
    @Test fun frenchAndPortugueseUseOneForZeroAndOne() {
        assertEquals("0 page", pagesLabel(0, TestStrings.fr))
        assertEquals("1 page", pagesLabel(1, TestStrings.fr))
        assertEquals("2 pages", pagesLabel(2, TestStrings.fr))
        assertEquals("0 página", pagesLabel(0, TestStrings.pt))
        assertEquals("1 página", pagesLabel(1, TestStrings.pt))
        assertEquals("2 páginas", pagesLabel(2, TestStrings.pt))
    }

    @Test fun englishAndSpanishUseOneOnlyForOne() {
        assertEquals("0 pages", pagesLabel(0, TestStrings.en))
        assertEquals("1 page", pagesLabel(1, TestStrings.en))
        assertEquals("0 páginas", pagesLabel(0, TestStrings.es))
        assertEquals("1 página", pagesLabel(1, TestStrings.es))
        assertEquals("2 páginas", pagesLabel(2, TestStrings.es))
    }
}
