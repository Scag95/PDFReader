package com.pdfcraft.mobile.ui.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.nativebridge.PdfPageSize
import com.pdfcraft.mobile.util.AppText
import com.pdfcraft.mobile.util.OutputEntry
import com.pdfcraft.mobile.util.userError

// ---------- Rotar ----------

object RotateRunner : ToolRunner {
    override val toolId = "rotate"
    override val input = ToolInput.SINGLE_PDF
    override val runLabelRes = R.string.run_rotate
    override fun createSession(): ToolSession = RotateSession()
}

private class RotateSession : PdfPageToolSession() {
    private var angle by mutableStateOf(90)
    private var allPages by mutableStateOf(true)
    private var selected by mutableStateOf(setOf<Int>())

    override fun onNewDocument(pageCount: Int) { selected = emptySet(); allPages = true }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.opt_angle), style = MaterialTheme.typography.titleSmall)
            ChoiceChips(listOf(90 to "90°", 180 to "180°", 270 to "270°"), angle) { angle = it }
            Text(stringResource(R.string.opt_apply_to), style = MaterialTheme.typography.titleSmall)
            ChoiceChips(listOf(true to stringResource(R.string.select_all), false to stringResource(R.string.opt_selected)), allPages) { allPages = it }
            if (!allPages) {
                SelectAllRow(pageCount, selected.size, { selected = (0 until pageCount).toSet() }, { selected = emptySet() })
                PageGrid(handle, sizes, identityItems(pageCount) { if (it in selected) angle else 0 }, selected,
                    { selected = if (it in selected) selected - it else selected + it })
            }
        }
    }

    override fun validatePages(): String? =
        if (!allPages && selected.isEmpty()) AppText.get(R.string.err_select_to_rotate) else null

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val pages = (0 until pageCount).toList()
        val rot = IntArray(pageCount) { if (allPages || it in selected) angle else 0 }
        return listOf(saveParts(ctx, handle, baseName, "rotado", pages, rot))
    }
}

// ---------- Eliminar ----------

object DeletePagesRunner : ToolRunner {
    override val toolId = "delete_pages"
    override val input = ToolInput.SINGLE_PDF
    override val runLabelRes = R.string.run_delete_pages
    override fun createSession(): ToolSession = DeletePagesSession()
}

private class DeletePagesSession : PdfPageToolSession() {
    private var selected by mutableStateOf(setOf<Int>())

    override fun onNewDocument(pageCount: Int) { selected = emptySet() }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.opt_tap_delete), style = MaterialTheme.typography.titleSmall)
            SelectAllRow(pageCount, selected.size, { selected = (0 until pageCount).toSet() }, { selected = emptySet() })
            PageGrid(handle, sizes, identityItems(pageCount), selected,
                { selected = if (it in selected) selected - it else selected + it })
        }
    }

    override fun validatePages(): String? = when {
        selected.isEmpty() -> AppText.get(R.string.err_select_to_delete)
        selected.size >= pageCount -> AppText.get(R.string.err_delete_all)
        else -> null
    }

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> =
        listOf(saveParts(ctx, handle, baseName, "sin_paginas", (0 until pageCount).filter { it !in selected }))
}

// ---------- Reordenar ----------

object ReorderPagesRunner : ToolRunner {
    override val toolId = "reorder_pages"
    override val input = ToolInput.SINGLE_PDF
    override val runLabelRes = R.string.run_reorder
    override fun createSession(): ToolSession = ReorderSession()
}

private class ReorderSession : PdfPageToolSession() {
    private var order by mutableStateOf(listOf<Int>())
    private var current by mutableStateOf<Int?>(null)

    override fun onNewDocument(pageCount: Int) { order = (0 until pageCount).toList(); current = null }

    private fun move(delta: Int) {
        val page = current ?: return
        val i = order.indexOf(page)
        val j = i + delta
        if (i < 0 || j !in order.indices) return
        order = order.toMutableList().also { it.removeAt(i); it.add(j, page) }
    }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        val pos = current?.let { order.indexOf(it) } ?: -1
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.opt_tap_move), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { move(-1) }, enabled = pos > 0) { Text(stringResource(R.string.org_before)) }
                OutlinedButton(onClick = { move(1) }, enabled = pos in 0 until order.size - 1) { Text(stringResource(R.string.org_after)) }
                OutlinedButton(onClick = { order = (0 until pageCount).toList(); current = null }) { Text(stringResource(R.string.opt_reset)) }
            }
            PageGrid(handle, sizes, order.map { com.pdfcraft.mobile.model.PageOrganizeItem(it, it, 0) }, setOfNotNull(current),
                { current = if (current == it) null else it })
        }
    }

    override fun validatePages(): String? =
        if (order == (0 until pageCount).toList()) AppText.get(R.string.err_reorder_none) else null

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> =
        listOf(saveParts(ctx, handle, baseName, "reordenado", order))
}

// ---------- Extraer ----------

object ExtractPagesRunner : ToolRunner {
    override val toolId = "extract_pages"
    override val input = ToolInput.SINGLE_PDF
    override val runLabelRes = R.string.org_extract
    override fun createSession(): ToolSession = ExtractSession()
}

private class ExtractSession : PdfPageToolSession() {
    private var byRange by mutableStateOf(false)
    private var selected by mutableStateOf(setOf<Int>())
    private var rangeText by mutableStateOf("")

    override fun onNewDocument(pageCount: Int) { selected = emptySet(); rangeText = ""; byRange = false }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ChoiceChips(listOf(false to stringResource(R.string.menu_thumbnails), true to stringResource(R.string.opt_range)), byRange) { byRange = it }
            if (byRange) {
                OutlinedTextField(
                    value = rangeText,
                    onValueChange = { rangeText = it },
                    label = { Text(stringResource(R.string.opt_pages_example)) },
                    supportingText = { Text(pluralStringResource(R.plurals.pdf_has_pages, pageCount, pageCount)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidthCompat()
                )
            } else {
                SelectAllRow(pageCount, selected.size, { selected = (0 until pageCount).toSet() }, { selected = emptySet() })
                PageGrid(handle, sizes, identityItems(pageCount), selected,
                    { selected = if (it in selected) selected - it else selected + it })
            }
        }
    }

    private fun pagesToExtract(): Pair<List<Int>?, String?> =
        if (byRange) when (val r = parsePageRanges(rangeText, pageCount)) {
            is RangeParse.Ok -> flattenPages(r.parts) to null
            is RangeParse.Error -> null to r.message
        } else if (selected.isEmpty()) null to AppText.get(R.string.err_select_to_extract)
        else selected.sorted() to null

    override fun validatePages(): String? = pagesToExtract().second

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val pages = pagesToExtract().first ?: userError(AppText.get(R.string.err_select_to_extract))
        return listOf(saveParts(ctx, handle, baseName, "extraido", pages))
    }
}

// ---------- Dividir ----------

object SplitRunner : ToolRunner {
    override val toolId = "split"
    override val input = ToolInput.SINGLE_PDF
    override val runLabelRes = R.string.run_split
    override fun createSession(): ToolSession = SplitSession()
}

private class SplitSession : PdfPageToolSession() {
    private var byRanges by mutableStateOf(true)
    private var rangeText by mutableStateOf("")
    private var everyText by mutableStateOf("")

    override fun onNewDocument(pageCount: Int) { rangeText = ""; everyText = ""; byRanges = true }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(pluralStringResource(R.plurals.pdf_has_pages, pageCount, pageCount), style = MaterialTheme.typography.bodyMedium)
            ChoiceChips(listOf(true to stringResource(R.string.opt_by_ranges), false to stringResource(R.string.opt_every_n)), byRanges) { byRanges = it }
            if (byRanges) {
                OutlinedTextField(
                    value = rangeText,
                    onValueChange = { rangeText = it },
                    label = { Text(stringResource(R.string.opt_ranges_example)) },
                    supportingText = { Text(stringResource(R.string.opt_each_range_file)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidthCompat()
                )
            } else {
                OutlinedTextField(
                    value = everyText,
                    onValueChange = { everyText = it.filter(Char::isDigit).take(6) },
                    label = { Text(stringResource(R.string.opt_pages_per_part)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidthCompat()
                )
            }
        }
    }

    private fun plan(): RangeParse =
        if (byRanges) parsePageRanges(rangeText, pageCount) else splitEveryN(pageCount, everyText.toIntOrNull())

    override fun validatePages(): String? = (plan() as? RangeParse.Error)?.message

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val parts = (plan() as? RangeParse.Ok)?.parts ?: userError((plan() as RangeParse.Error).message)
        val outs = ArrayList<OutputEntry>()
        parts.forEachIndexed { i, pages ->
            ctx.reportProgress(i.toFloat() / parts.size)
            outs.add(saveParts(ctx, handle, baseName, "parte${i + 1}", pages))
        }
        return outs
    }
}

private fun Modifier.fillMaxWidthCompat(): Modifier = this.then(Modifier.fillMaxWidth())
