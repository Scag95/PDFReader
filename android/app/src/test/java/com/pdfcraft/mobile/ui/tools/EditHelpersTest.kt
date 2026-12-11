package com.pdfcraft.mobile.ui.tools

import com.pdfcraft.mobile.R
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import com.pdfcraft.mobile.util.TestStrings
import org.junit.Test

class EditHelpersTest {
    @Before fun spanish() = TestStrings.installEs()

    @Test fun mmToPoints() {
        assertEquals(72f, mmToPt(25.4f), 0.001f)
        assertEquals(28.346f, mmToPt(10f), 0.001f)
    }

    @Test fun parseMmAcceptsCommaAndRejectsJunk() {
        assertEquals(7.5f, parseMm("7,5")!!, 0f)
        assertEquals(12f, parseMm(" 12 ")!!, 0f)
        assertNull(parseMm("abc"))
        assertNull(parseMm("-3"))
        assertNull(parseMm(""))
    }

    @Test fun uniformMarginsApplyToAllSides() {
        val r = parseCropMargins(true, "10", "1", "2", "3", "4") as MarginsParse.Ok
        assertEquals(List(4) { mmToPt(10f) }, r.leftBottomRightTop)
    }

    @Test fun perSideMarginsKeepLeftBottomRightTopOrder() {
        val r = parseCropMargins(false, "", "1", "2", "", "4") as MarginsParse.Ok
        assertEquals(listOf(mmToPt(1f), mmToPt(2f), 0f, mmToPt(4f)), r.leftBottomRightTop)
    }

    @Test fun marginErrorsAreSpanish() {
        assertEquals("Indica al menos un margen mayor que 0 mm", (parseCropMargins(false, "", "", "", "", "") as MarginsParse.Error).message)
        val e = (parseCropMargins(false, "", "x", "", "", "") as MarginsParse.Error).message
        assertTrue(e, e.contains("izquierdo") && e.contains("\"x\""))
    }

    @Test fun nativePagesNullMeansAllAndRangesAreZeroBased() {
        assertNull(nativePages(true, "", 5).first)
        assertArrayEquals(intArrayOf(0, 1, 2, 4), nativePages(false, "1-3, 5, 2", 5).first)
        assertEquals("La página 9 no existe: el PDF tiene 5 páginas", nativePages(false, "9", 5).second)
    }

    @Test fun pageNumberTemplatesUseEngineTokens() {
        assertEquals("<<1>>", NumberFormat.SIMPLE.template())
        assertEquals("Página <<1>> de <<n>>", NumberFormat.PAGINA_DE.template(TestStrings.es))
        assertEquals("Page <<1>> of <<n>>", NumberFormat.PAGINA_DE.template(TestStrings.en))
        assertEquals(0, NumberPosition.ABAJO_CENTRO.native)
        assertEquals(5, NumberPosition.ARRIBA_IZQUIERDA.native)
    }

    @Test fun resizeTargetsAndOrientationCodes() {
        assertEquals(595.276, ResizeTarget.A4.widthPt, 0.001)
        assertEquals(841.89, ResizeTarget.A4.heightPt, 0.001)
        assertEquals(612.0, ResizeTarget.LETTER.widthPt, 0.0)
        assertTrue(ResizeTarget.entries.all { it.widthPt < it.heightPt })
        assertEquals(listOf(0, 1, 2), OrientationOption.entries.map(::resizeOrientationCode))
    }

    @Test fun flattenNotes() {
        assertTrue(flattenNote(0).startsWith("No había"))
        assertEquals("1 elemento aplanado", flattenNote(1))
        assertEquals("3 elementos aplanados", flattenNote(3))
        assertEquals("1 página numerada", pagesNote(1, R.plurals.note_numbered))
        assertEquals("2 páginas recortadas", pagesNote(2, R.plurals.note_cropped))
        assertEquals("3 páginas en Carta", pagesNote(3, R.plurals.note_resized, "Carta"))
    }
}
