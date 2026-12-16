package com.pdfcraft.mobile.ui.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditTextHelpersTest {
    @Test fun parsesRectsFlagAndTextWithLineIndexes() {
        val raw = "0.10000 0.20000 0.50000 0.30000 0\tHola mundo\n0.10000 0.60000 0.40000 0.70000 1\tAdios\n"
        val list = parseTextParagraphs(raw)
        assertEquals(2, list.size)
        val a = list[0]
        assertEquals(0, a.index)
        assertEquals(0.1f, a.left, 1e-5f)
        assertEquals(0.2f, a.top, 1e-5f)
        assertEquals(0.5f, a.right, 1e-5f)
        assertEquals(0.3f, a.bottom, 1e-5f)
        assertFalse(a.invisible)
        assertEquals("Hola mundo", a.text)
        assertEquals(1, list[1].index)
        assertTrue(list[1].invisible)
        assertEquals("Adios", list[1].text)
    }

    @Test fun unescapesBackslashTabAndNewline() {
        val raw = "0 0 1 1 0\ta\\tb\\nc\\\\d\\\\n\n"
        assertEquals("a\tb\nc\\d\\n", parseTextParagraphs(raw).single().text)
    }

    @Test fun unknownEscapeAndTrailingBackslashAreKept() {
        assertEquals("x\\qy\\", parseTextParagraphs("0 0 1 1 0\tx\\qy\\").single().text)
    }

    @Test fun malformedLinesAreIgnoredButKeepTheirIndex() {
        val raw = listOf(
            "0.1 0.1 0.2 0.2 0\tuno",
            "basura sin tabulador",
            "0.1 0.1 0.2\tfaltan números",
            "0.1 x 0.2 0.2 0\tno es número",
            "0.1 0.1 0.2 0.2 2\tbandera mala",
            "0.3 0.3 0.4 0.4 1\tcinco"
        ).joinToString("\n")
        val list = parseTextParagraphs(raw)
        assertEquals(listOf(0, 5), list.map { it.index })
        assertEquals(listOf("uno", "cinco"), list.map { it.text })
    }

    @Test fun emptyInputHasNoParagraphs() {
        assertTrue(parseTextParagraphs("").isEmpty())
        assertTrue(parseTextParagraphs("\n").isEmpty())
    }

    private fun p(i: Int, l: Float, t: Float, r: Float, b: Float) = TextParagraph(i, l, t, r, b, false, "p$i")

    @Test fun tapInsideReturnsTheParagraph() {
        val list = listOf(p(0, 0.1f, 0.1f, 0.5f, 0.2f), p(1, 0.1f, 0.5f, 0.9f, 0.6f))
        assertEquals(1, paragraphAt(list, 0.5f, 0.55f)?.index)
        assertEquals(0, paragraphAt(list, 0.3f, 0.15f)?.index)
    }

    @Test fun tapJustOutsideHitsThroughThePaddingButFarAwayIsNull() {
        val list = listOf(p(0, 0.1f, 0.1f, 0.5f, 0.2f))
        assertEquals(0, paragraphAt(list, 0.505f, 0.205f)?.index)
        assertNull(paragraphAt(list, 0.7f, 0.15f))
        assertNull(paragraphAt(list, 0.3f, 0.4f))
        assertNull(paragraphAt(emptyList(), 0.3f, 0.15f))
    }

    @Test fun overlappingParagraphsPickTheSmallest() {
        val big = p(0, 0.0f, 0.0f, 1.0f, 1.0f)
        val small = p(1, 0.4f, 0.4f, 0.6f, 0.5f)
        assertEquals(1, paragraphAt(listOf(big, small), 0.5f, 0.45f)?.index)
        assertEquals(1, paragraphAt(listOf(small, big), 0.5f, 0.45f)?.index)
        assertEquals(0, paragraphAt(listOf(big, small), 0.1f, 0.9f)?.index)
    }

    @Test fun applyNeedsNonBlankChangedText() {
        assertFalse(canApplyEdit("Hola", "Hola"))
        assertFalse(canApplyEdit("Hola", "   "))
        assertFalse(canApplyEdit("Hola", ""))
        assertTrue(canApplyEdit("Hola", "Hola amigos"))
    }

    @Test fun barGoesToTheRoomierSideAndStaysInside() {
        // Paragraph near the left edge: more room on the right.
        assertEquals(BarSpot(310f, 100f), floatingBarSpot(400f, 600f, 20f, 300f, 100f, 50f, 300f, 10f))
        // Near the right edge: more room on the left.
        assertEquals(BarSpot(40f, 100f), floatingBarSpot(400f, 600f, 100f, 380f, 100f, 50f, 300f, 10f))
        // Full width: clamped inside, over the paragraph.
        assertEquals(BarSpot(0f, 100f), floatingBarSpot(400f, 600f, 30f, 395f, 100f, 50f, 300f, 10f))
        assertEquals(BarSpot(350f, 100f), floatingBarSpot(400f, 600f, 2f, 380f, 100f, 50f, 300f, 10f))
        // Low paragraph: the bar is lifted so it ends at the bottom.
        assertEquals(BarSpot(310f, 300f), floatingBarSpot(400f, 600f, 20f, 300f, 500f, 50f, 300f, 10f))
        // Container shorter than the bar: top.
        assertEquals(BarSpot(310f, 0f), floatingBarSpot(400f, 200f, 20f, 300f, 150f, 50f, 300f, 10f))
    }
}
