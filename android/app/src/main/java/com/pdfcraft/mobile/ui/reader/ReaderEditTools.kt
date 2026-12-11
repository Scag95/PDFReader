package com.pdfcraft.mobile.ui.reader

import com.pdfcraft.mobile.ui.tools.ToolCategory
import com.pdfcraft.mobile.ui.tools.ToolDef
import com.pdfcraft.mobile.ui.tools.ToolInput

/** One row of the reader's «Editar» sheet. */
sealed interface ReaderEditItem {
    /** The reader's own page grid (reorder / rotate / extract), not a catalog tool. */
    data object OrganizePages : ReaderEditItem
    data class Tool(val tool: ToolDef) : ReaderEditItem
}

data class ReaderEditGroup(val category: ToolCategory, val items: List<ReaderEditItem>)

/**
 * Tools offered for the open document, grouped in catalog category order. A tool is listed when it
 * is launchable ([inputOf] returns its input kind, null = not built/registered) and takes a PDF
 * (single or multiple; Imagen a PDF is excluded). «Organizar páginas» leads the Organizar group.
 */
fun readerEditGroups(tools: List<ToolDef>, inputOf: (ToolDef) -> ToolInput?): List<ReaderEditGroup> =
    ToolCategory.values().mapNotNull { cat ->
        val items = tools.filter { it.category == cat }
            .filter { inputOf(it).let { i -> i == ToolInput.SINGLE_PDF || i == ToolInput.MULTIPLE_PDFS } }
            .map<ToolDef, ReaderEditItem> { ReaderEditItem.Tool(it) }
        val all = if (cat == ToolCategory.ORGANIZE) listOf<ReaderEditItem>(ReaderEditItem.OrganizePages) + items else items
        if (all.isEmpty()) null else ReaderEditGroup(cat, all)
    }
