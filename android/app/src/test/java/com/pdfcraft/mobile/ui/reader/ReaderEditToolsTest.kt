package com.pdfcraft.mobile.ui.reader

import com.pdfcraft.mobile.ui.tools.Step
import com.pdfcraft.mobile.ui.tools.ToolCatalog
import com.pdfcraft.mobile.ui.tools.ToolCategory
import com.pdfcraft.mobile.ui.tools.ToolInput
import com.pdfcraft.mobile.ui.tools.stepAfterPreload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderEditToolsTest {
    private fun inputOf(id: String): ToolInput = when (id) {
        "image_to_pdf" -> ToolInput.IMAGES
        "merge" -> ToolInput.MULTIPLE_PDFS
        else -> ToolInput.SINGLE_PDF
    }

    private val groups = readerEditGroups(ToolCatalog.all) { inputOf(it.id) }

    @Test fun categoriesFollowCatalogOrder() {
        assertEquals(
            listOf(ToolCategory.ORGANIZE, ToolCategory.CONVERT, ToolCategory.EDIT, ToolCategory.SECURITY),
            groups.map { it.category }
        )
    }

    @Test fun organizePagesIsFirstInOrganize() {
        val first = groups.first().items.first()
        assertTrue(first is ReaderEditItem.OrganizePages)
    }

    @Test fun imageToPdfIsExcludedAndOthersKept() {
        val ids = groups.flatMap { it.items }.filterIsInstance<ReaderEditItem.Tool>().map { it.tool.id }
        assertFalse("image_to_pdf" in ids)
        assertTrue("merge" in ids)
        assertEquals(ToolCatalog.all.size - 1, ids.size)
    }

    @Test fun unimplementedOrNotRegisteredToolsAreExcluded() {
        val g = readerEditGroups(ToolCatalog.all) { if (it.id == "split") null else ToolInput.SINGLE_PDF }
        val ids = g.flatMap { it.items }.filterIsInstance<ReaderEditItem.Tool>().map { it.tool.id }
        assertFalse("split" in ids)
        assertTrue("rotate" in ids)
    }

    @Test fun preloadedPdfInputSkipsPicker() {
        assertEquals(Step.OPTIONS, stepAfterPreload(ToolInput.SINGLE_PDF))
        assertEquals(Step.OPTIONS, stepAfterPreload(ToolInput.MULTIPLE_PDFS))
        assertEquals(Step.PICK, stepAfterPreload(ToolInput.IMAGES))
    }
}
