package com.pdfcraft.mobile.ui.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import com.pdfcraft.mobile.util.TestStrings
import org.junit.Test

class AnnotateHelpersTest {
    @Before fun spanish() = TestStrings.installEs()

    @Test fun fractionIsClampedToThePage() {
        assertEquals(0.25f, pointFraction(50f, 200f), 1e-6f)
        assertEquals(0f, pointFraction(-5f, 200f), 0f)
        assertEquals(1f, pointFraction(250f, 200f), 0f)
        assertEquals(0f, pointFraction(10f, 0f), 0f)
    }

    @Test fun encodesInkWithColourWidthAndStrokes() {
        val ink = AnnotItem.Ink(1, AnnotColor.AZUL, 3f, listOf(listOf(0.1f to 0.2f, 0.5f to 0.5f), listOf(0.9f to 0.9f)))
        assertEquals("I|1|1a3fa0|3.0|0.1,0.2 0.5,0.5;0.9,0.9", encodeAnnotations(listOf(ink)))
    }

    @Test fun encodesTextAndNoteEscapingNewlinesBackslashesAndKeepingAccents() {
        val t = AnnotItem.Text(0, AnnotColor.ROJO, 14f, 0.1f, 0.2f, 0.4f, "Hola señor\nlínea \\ dos | fin")
        val n = AnnotItem.Note(2, AnnotColor.NEGRO, 0.5f, 0.75f, "Revisar")
        assertEquals(
            "T|0|d32f2f|14.0|0.1|0.2|0.4|Hola señor\\nlínea \\\\ dos | fin\nN|2|000000|0.5|0.75|Revisar",
            encodeAnnotations(listOf(t, n))
        )
    }

    @Test fun textBoxPlacementKeepsTheBoxInsideThePage() {
        val (l, w) = textBoxPlacement(0.95f)
        assertEquals(TEXT_BOX_WIDTH, w, 0f)
        assertTrue(l + w <= 1f + 1e-6f)
        assertEquals(0.2f, textBoxPlacement(0.2f).first, 1e-6f)
    }

    @Test fun blankTextIsRejected() {
        assertNull(cleanAnnotText("   \n "))
        assertEquals("Hola", cleanAnnotText("  Hola \n"))
    }

    @Test fun describesItemsInSpanish() {
        assertEquals("Dibujo · página 2", describeAnnot(AnnotItem.Ink(1, AnnotColor.NEGRO, 3f, listOf(listOf(0f to 0f)))))
        assertEquals("Texto «Hola» · página 1", describeAnnot(AnnotItem.Text(0, AnnotColor.NEGRO, 14f, 0f, 0f, 0.4f, "Hola")))
        assertEquals("Nota «Mira esto de aqu…» · página 3", describeAnnot(AnnotItem.Note(2, AnnotColor.NEGRO, 0f, 0f, "Mira esto de aquí para ver")))
    }

    @Test fun cancelledStrokeIsDiscarded() {
        val pts = listOf(0.1f to 0.2f, 0.3f to 0.4f)
        assertEquals(null, strokeToCommit(pts, cancelled = true))
        assertEquals(null, strokeToCommit(emptyList(), cancelled = false))
        assertEquals(pts, strokeToCommit(pts, cancelled = false))
    }
}
