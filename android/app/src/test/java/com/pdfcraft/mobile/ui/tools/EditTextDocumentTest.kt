package com.pdfcraft.mobile.ui.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Full-screen document editor of «Editar texto» (S11): page sources, zoom, page chip, back, save. */
class EditTextDocumentTest {
    @Test fun pageIsReadFromTheLastVersionThatEditedIt() {
        // versions: v0 edited page 1, v1 page 0, v2 page 1.
        val edited = listOf(1, 0, 1)
        assertEquals(2, pageSource(edited, 1))
        assertEquals(1, pageSource(edited, 0))
        // Never edited: the original input.
        assertEquals(-1, pageSource(edited, 2))
        assertEquals(-1, pageSource(emptyList(), 0))
        // After an undo (last dropped) page 1 goes back to v0.
        assertEquals(0, pageSource(edited.dropLast(1), 1))
    }

    @Test fun zoomStaysBetweenOneAndThree() {
        assertEquals(1.5f, zoomBy(1f, 1.5f), 1e-5f)
        assertEquals(3f, zoomBy(2.5f, 2f), 1e-5f)
        assertEquals(1f, zoomBy(1.2f, 0.5f), 1e-5f)
        assertEquals(MIN_DOC_ZOOM, 1f, 0f)
        assertEquals(MAX_DOC_ZOOM, 3f, 0f)
    }

    @Test fun pageChipShowsThePageAtTheViewportCentre() {
        // (index, offset, size): page 0 mostly above, page 1 covers the centre of a 1000 px viewport.
        val items = listOf(PageSlot(0, -800, 1000), PageSlot(1, 208, 1000))
        assertEquals(1, centerPage(items, 1000))
        assertEquals(0, centerPage(listOf(PageSlot(0, 8, 1000), PageSlot(1, 1016, 1000)), 1000))
        // The centre falls in the spacing between pages: the nearest one.
        assertEquals(1, centerPage(listOf(PageSlot(0, -600, 1090), PageSlot(1, 505, 1000)), 1000))
        assertEquals(0, centerPage(emptyList(), 1000))
    }

    @Test fun backDiscardsTheDraftThenAsksBeforeLosingEdits() {
        assertEquals(EditorBack.DISCARD_DRAFT, editorBack(editing = true, busy = false, edits = 3))
        assertEquals(EditorBack.IGNORE, editorBack(editing = true, busy = true, edits = 0))
        assertEquals(EditorBack.IGNORE, editorBack(editing = false, busy = true, edits = 2))
        assertEquals(EditorBack.CONFIRM_LEAVE, editorBack(editing = false, busy = false, edits = 1))
        assertEquals(EditorBack.LEAVE, editorBack(editing = false, busy = false, edits = 0))
    }

    @Test fun saveNeedsAnAppliedEditOrAChangedDraftAndNoApplyRunning() {
        assertFalse(canSave(busy = false, edits = 0, draftChanged = false))
        assertTrue(canSave(busy = false, edits = 1, draftChanged = false))
        assertTrue(canSave(busy = false, edits = 0, draftChanged = true))
        assertFalse(canSave(busy = true, edits = 2, draftChanged = true))
    }

    @Test fun barIsClampedIntoTheVisibleViewportWhenTheParagraphScrollsAway() {
        // Paragraph scrolled above the viewport (negative top): the bar sticks to the top edge.
        assertEquals(BarSpot(310f, 0f), floatingBarSpot(400f, 600f, 20f, 300f, -250f, 50f, 300f, 10f))
        // Below the viewport: the bar ends at the bottom edge.
        assertEquals(BarSpot(310f, 300f), floatingBarSpot(400f, 600f, 20f, 300f, 900f, 50f, 300f, 10f))
        // Zoomed and panned: paragraph partly off to the left, still beside it inside the viewport.
        assertEquals(BarSpot(310f, 40f), floatingBarSpot(400f, 600f, -500f, 300f, 40f, 50f, 300f, 10f))
    }
}

class DocLayoutTest {
    // Two pages of 100x200 pt and one of 200x100 pt in a 400 px wide column, 10 px gaps.
    private val layout = docLayout(listOf(100f to 200f, 100f to 200f, 200f to 100f), 400f, 10f)

    @Test fun pagesAreStackedWithGapsAndScaledToTheWidth() {
        assertEquals(listOf(800f, 800f, 200f), layout.heights)
        assertEquals(listOf(10f, 820f, 1630f), layout.tops)
        assertEquals(1840f, layout.total, 0f)
    }

    @Test fun tapMapsToThePageAndFractions() {
        assertEquals(PageHit(0, 0.25f, 0.5f), pageHitAt(layout, 100f, 410f))
        assertEquals(PageHit(1, 1f, 0f), pageHitAt(layout, 400f, 820f))
        assertEquals(PageHit(2, 0.5f, 0.5f), pageHitAt(layout, 200f, 1730f))
        // Between pages, outside the column or past the end: nothing.
        assertEquals(null, pageHitAt(layout, 100f, 812f))
        assertEquals(null, pageHitAt(layout, -1f, 100f))
        assertEquals(null, pageHitAt(layout, 401f, 100f))
        assertEquals(null, pageHitAt(layout, 100f, 1835f))
    }

    @Test fun visiblePagesCoverTheViewportPlusMargin() {
        assertEquals(0..0, visiblePages(layout, 0f, 600f, 0f))
        assertEquals(0..1, visiblePages(layout, 500f, 900f, 0f))
        assertEquals(1..2, visiblePages(layout, 900f, 1700f, 0f))
        // Margin pulls in the neighbour just outside.
        assertEquals(0..1, visiblePages(layout, 0f, 600f, 300f))
        assertEquals(IntRange.EMPTY, visiblePages(docLayout(emptyList(), 400f, 10f), 0f, 600f, 0f))
    }

    @Test fun translationIsClampedToTheContentAndFollowsTheFocalPoint() {
        // Zoom 2 over a 400 px wide viewport: content is 800 px, translation in -400..0.
        assertEquals(-400f, clampTranslation(-900f, 400f, 400f, 2f), 0f)
        assertEquals(0f, clampTranslation(50f, 400f, 400f, 2f), 0f)
        // Content shorter than the viewport stays at the top.
        assertEquals(0f, clampTranslation(-30f, 1000f, 400f, 1f), 0f)
        // Zooming x2 around focal 100 from t = -50: the content point 150 stays under 100.
        assertEquals(-200f, zoomTranslation(-50f, 100f, 2f), 1e-4f)
        assertEquals(-50f, zoomTranslation(-50f, 100f, 1f), 1e-4f)
    }
}
