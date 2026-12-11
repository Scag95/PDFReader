package com.pdfcraft.mobile.ui.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import com.pdfcraft.mobile.util.TestStrings
import org.junit.Test

class PageRangesTest {
    @Before fun spanish() = TestStrings.installEs()

    private fun ok(r: RangeParse): List<List<Int>> {
        assertTrue("expected Ok but was $r", r is RangeParse.Ok)
        return (r as RangeParse.Ok).parts
    }

    private fun err(r: RangeParse): String {
        assertTrue("expected Error but was $r", r is RangeParse.Error)
        return (r as RangeParse.Error).message
    }

    @Test fun validRangesAreZeroBasedAndKeepOrder() {
        assertEquals(listOf(listOf(0, 1, 2), listOf(4), listOf(7, 8, 9)), ok(parsePageRanges("1-3, 5, 8-10", 10)))
    }

    @Test fun singlePageAndWhitespace() {
        assertEquals(listOf(listOf(0)), ok(parsePageRanges("  1 ", 3)))
        assertEquals(listOf(listOf(1, 2)), ok(parsePageRanges("2 - 3", 3)))
    }

    @Test fun outOfRangeIsError() {
        assertEquals("La página 11 no existe: el PDF tiene 10 páginas", err(parsePageRanges("1-3, 11", 10)))
        assertEquals("La página 12 no existe: el PDF tiene 10 páginas", err(parsePageRanges("5-12", 10)))
        assertEquals("La página 0 no existe: el PDF tiene 10 páginas", err(parsePageRanges("0", 10)))
    }

    @Test fun reversedRangeIsError() {
        assertEquals("El rango \"5-3\" está al revés: usa 3-5", err(parsePageRanges("5-3", 10)))
    }

    @Test fun emptyInputIsError() {
        assertEquals("Escribe al menos un rango, por ejemplo 1-3, 5", err(parsePageRanges("", 10)))
        assertEquals("Escribe al menos un rango, por ejemplo 1-3, 5", err(parsePageRanges(" , ,", 10)))
    }

    @Test fun garbageIsError() {
        assertEquals("\"a-b\" no es un rango válido", err(parsePageRanges("a-b", 10)))
        assertEquals("\"1-2-3\" no es un rango válido", err(parsePageRanges("1-2-3", 10)))
    }

    @Test fun flattenKeepsDuplicatesAndOrder() {
        assertEquals(listOf(2, 0, 1), flattenPages(ok(parsePageRanges("3, 1-2", 5))))
    }

    @Test fun everyNSplitsWithShortLastPart() {
        assertEquals(listOf(listOf(0, 1), listOf(2, 3), listOf(4)), ok(splitEveryN(5, 2)))
    }

    @Test fun everyNLargerThanPageCountGivesOnePart() {
        assertEquals(listOf(listOf(0, 1, 2)), ok(splitEveryN(3, 10)))
    }

    @Test fun everyNInvalid() {
        assertEquals("Indica cuántas páginas tendrá cada parte (1 o más)", err(splitEveryN(5, 0)))
        assertEquals("Indica cuántas páginas tendrá cada parte (1 o más)", err(splitEveryN(5, null)))
    }
}
