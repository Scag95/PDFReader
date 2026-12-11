package com.pdfcraft.mobile.ui.tools

import com.pdfcraft.mobile.nativebridge.PdfRect
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import com.pdfcraft.mobile.util.TestStrings
import org.junit.Test

class SecurityHelpersTest {
    @Before fun spanish() = TestStrings.installEs()

    // ---- preview -> displayed-page points (top-left origin; Rust maps them to user space) ----

    @Test fun rectMapsToDisplayedPointsWithoutFlip() {
        val r = previewRectToDisplay(FracRect(0f, 0f, 0.5f, 0.25f), 200f, 400f)!!
        assertEquals(PdfRect(0f, 0f, 100f, 100f), r)
    }

    @Test fun draggedRectIsNormalisedWhateverTheDirection() {
        val a = previewRectToDisplay(FracRect(0.5f, 0.25f, 0f, 0f), 200f, 400f)!!
        assertEquals(PdfRect(0f, 0f, 100f, 100f), a)
    }

    @Test fun rectIsClampedToThePage() {
        val r = previewRectToDisplay(FracRect(-0.2f, 0.5f, 1.5f, 2f), 100f, 100f)!!
        assertEquals(PdfRect(0f, 50f, 100f, 100f), r)
    }

    @Test fun tinyOrEmptyRectIsRejected() {
        assertNull(previewRectToDisplay(FracRect(0.3f, 0.3f, 0.3f, 0.6f), 100f, 100f))
        assertNull(previewRectToDisplay(FracRect(0.3f, 0.3f, 0.301f, 0.302f), 100f, 100f))
    }

    @Test fun marksEncodeToParallelArrays() {
        val (pages, rects) = encodeRedactMarks(
            listOf(1 to PdfRect(1f, 2f, 3f, 4f), 0 to PdfRect(5f, 6f, 7f, 8f))
        )
        assertArrayEquals(intArrayOf(1, 0), pages)
        assertArrayEquals(floatArrayOf(1f, 2f, 3f, 4f, 5f, 6f, 7f, 8f), rects, 0f)
    }

    @Test fun redactReportIsParsedAndDescribed() {
        val rep = parseRedactReport("glyphs=12;images_removed=1;images_cleared=2;paths_removed=3;paths_clipped=4;marks=2")!!
        assertEquals(12, rep.glyphs); assertEquals(1, rep.imagesRemoved); assertEquals(2, rep.imagesCleared)
        assertEquals(3, rep.pathsRemoved); assertEquals(4, rep.pathsClipped); assertEquals(2, rep.marks)
        assertEquals(
            "2 marcas · Texto: 12 caracteres eliminados · Imágenes: 1 eliminada, 2 borradas en parte · Trazos: 3 eliminados, 4 recortados",
            describeRedactReport(rep)
        )
    }

    @Test fun badRedactReportIsNull() {
        assertNull(parseRedactReport(null))
        assertNull(parseRedactReport("nonsense"))
    }

    // ---- passwords ----

    @Test fun protectNeedsAPassword() {
        assertEquals("Escribe una contraseña", validateProtect("", "", "", Permissions()))
    }

    @Test fun protectNeedsMatchingConfirmation() {
        assertEquals("Las contraseñas no coinciden", validateProtect("abc123", "abc124", "", Permissions()))
    }

    @Test fun protectAcceptsValidInput() {
        assertNull(validateProtect("abc123", "abc123", "", Permissions()))
        assertNull(validateProtect("abc123", "abc123", "otra", Permissions(print = false)))
    }

    @Test fun ownerFallsBackToUserPassword() {
        assertEquals("abc", effectiveOwner("abc", ""))
        assertEquals("abc", effectiveOwner("abc", "   "))
        assertEquals("own", effectiveOwner("abc", "own"))
    }

    @Test fun adviceWarnsOnlyWhenRestrictingWithoutDistinctOwner() {
        assertEquals(OwnerAdvice.NONE, ownerAdvice("abc", "", Permissions()))
        assertEquals(OwnerAdvice.NONE, ownerAdvice("abc", "own", Permissions(print = false)))
        assertEquals(OwnerAdvice.SAME_AS_USER, ownerAdvice("abc", "", Permissions(copy = false)))
        assertEquals(OwnerAdvice.SAME_AS_USER, ownerAdvice("abc", "abc", Permissions(modify = false)))
    }

    // ---- permission toggles ----

    @Test fun defaultsAllowEverything() {
        val p = Permissions()
        assertTrue(p.print && p.copy && p.modify)
        assertEquals(false, p.restricts)
        assertEquals(emptyList<String>(), p.blocked())
    }

    @Test fun togglesReportWhatIsBlocked() {
        val p = Permissions(print = false, copy = true, modify = false)
        assertTrue(p.restricts)
        assertEquals(listOf("imprimir", "modificar"), p.blocked())
    }

    // ---- metadata ----

    @Test fun metadataLinesAreParsed() {
        val m = parseMetadata("Title\tMi informe\nAuthor\tAna\nKeywords\ta, b\nProducer\tpdfcraft\nCreationDate\tD:20240102030405Z\nOther\tx\n")
        assertEquals("Mi informe", m.title); assertEquals("Ana", m.author); assertEquals("", m.subject)
        assertEquals("a, b", m.keywords); assertEquals("pdfcraft", m.producer)
        assertEquals("D:20240102030405Z", m.creationDate); assertEquals("", m.creator)
    }

    @Test fun metadataValueMayContainTabsAndBadLinesAreSkipped() {
        val m = parseMetadata("Title\tA\tB\r\nnotabhere\n\nSubject\t")
        assertEquals("A\tB", m.title); assertEquals("", m.subject)
        assertEquals(PdfMetadata(), parseMetadata(null))
    }

    @Test fun onlyChangedFieldsAreSent() {
        val orig = PdfMetadata(title = "T", author = "A")
        val ch = metadataChanges(orig, "T", "Nuevo", "", "k")
        assertEquals(listOf("Author" to "Nuevo", "Keywords" to "k"), ch)
        assertEquals(listOf("Author" to ""), metadataChanges(orig, "T", "", "", ""))
    }

    @Test fun pdfDatesAreShownReadably() {
        assertEquals("2024-01-02 03:04", formatPdfDate("D:20240102030405+01'00'"))
        assertEquals("2024-01-02", formatPdfDate("D:20240102"))
        assertEquals("raro", formatPdfDate("raro"))
        assertEquals("", formatPdfDate(""))
    }

    // ---- owner password sent to the engine (one rule) ----

    @Test fun noOwnerPasswordIsSentWhenNothingIsRestricted() {
        assertEquals("", ownerPasswordToSend("abc", "hidden", Permissions()))
        assertEquals("", ownerPasswordToSend("abc", "", Permissions()))
    }

    @Test fun restrictingSendsTheOwnerExactlyAsTyped() {
        val p = Permissions(copy = false)
        assertEquals(" own ", ownerPasswordToSend("abc", " own ", p))
        assertEquals("own", ownerPasswordToSend("abc", "own", p))
    }

    @Test fun restrictingWithBlankOwnerUsesTheUserPassword() {
        val p = Permissions(print = false)
        assertEquals("abc", ownerPasswordToSend("abc", "", p))
        assertEquals("abc", ownerPasswordToSend("abc", "   ", p))
    }

    // ---- Metadatos: why running is blocked ----

    @Test fun metadataBlockedByTheRealLoadError() {
        assertEquals("La contraseña no es correcta", metadataLoadBlock(false, "La contraseña no es correcta"))
        assertEquals("Espera a que se lean los metadatos", metadataLoadBlock(false, null))
        assertNull(metadataLoadBlock(true, null))
        assertNull(metadataLoadBlock(true, "viejo"))
    }
}
