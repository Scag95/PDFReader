package com.pdfcraft.mobile.ui.tools

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.nativebridge.PdfCraftBridge
import com.pdfcraft.mobile.nativebridge.PdfPageSize
import com.pdfcraft.mobile.util.AppText
import com.pdfcraft.mobile.util.OutputEntry
import com.pdfcraft.mobile.util.PdfFileHelper
import com.pdfcraft.mobile.util.userError
import java.io.File
import java.io.FileOutputStream

/** Horizontally scrollable chips (several options that may not fit a narrow screen). */
@Composable
internal fun <T> ScrollChips(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState())) { ChoiceChips(options, selected, onSelect) }
}

// ---------- Comprimir ----------

object CompressRunner : ToolRunner {
    override val toolId = "compress"
    override val input = ToolInput.SINGLE_PDF
    override val runLabelRes = R.string.run_compress
    override fun createSession(): ToolSession = CompressSession()
}

private class CompressSession : PdfPageToolSession() {
    private var level by mutableStateOf(CompressLevel.MEDIA)

    override fun onNewDocument(pageCount: Int) { level = CompressLevel.MEDIA }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.opt_compression_level), style = MaterialTheme.typography.titleSmall)
            ChoiceChips(CompressLevel.entries.map { it to stringResource(it.labelRes) }, level) { level = it }
            Text(stringResource(level.hintRes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    override fun validatePages(): String? = null

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: userError(AppText.get(R.string.err_read_file))
        val tmp = ctx.newTempFile("pdf")
        try {
            val sizes = PdfCraftBridge.compress(src.absolutePath, inputPassword, level.nativeLevel, tmp.absolutePath)
            resultNote = compressSummary(sizes[0], sizes[1]) { PdfFileHelper.formatFileSize(it).ifEmpty { "0 KB" } }
            return listOf(ctx.saveOutput(tmp, baseName, "comprimido"))
        } finally {
            tmp.delete()
        }
    }
}

// ---------- PDF a imagen ----------

object PdfToImageRunner : ToolRunner {
    override val toolId = "pdf_to_image"
    override val input = ToolInput.SINGLE_PDF
    override val runLabelRes = R.string.run_pdf_to_image
    override fun createSession(): ToolSession = PdfToImageSession()
}

private class PdfToImageSession : PdfPageToolSession() {
    private var png by mutableStateOf(false)
    private var quality by mutableStateOf(80)
    private var dpi by mutableStateOf(150)
    private var allPages by mutableStateOf(true)
    private var rangeText by mutableStateOf("")

    override fun onNewDocument(pageCount: Int) { rangeText = ""; allPages = true }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.opt_format), style = MaterialTheme.typography.titleSmall)
            ChoiceChips(listOf(false to "JPG", true to "PNG"), png) { png = it }
            if (!png) {
                Text(stringResource(R.string.opt_jpg_quality), style = MaterialTheme.typography.titleSmall)
                ChoiceChips(listOf(60 to "60", 80 to "80", 95 to "95"), quality) { quality = it }
            }
            Text(stringResource(R.string.opt_resolution), style = MaterialTheme.typography.titleSmall)
            ChoiceChips(listOf(72 to "72 DPI", 150 to "150 DPI", 300 to "300 DPI"), dpi) { dpi = it }
            Text(stringResource(R.string.prop_pages), style = MaterialTheme.typography.titleSmall)
            ChoiceChips(listOf(true to stringResource(R.string.select_all), false to stringResource(R.string.opt_range)), allPages) { allPages = it }
            if (!allPages) {
                OutlinedTextField(
                    value = rangeText,
                    onValueChange = { rangeText = it },
                    label = { Text(stringResource(R.string.opt_pages_example)) },
                    supportingText = { Text(pluralStringResource(R.plurals.pdf_has_pages, pageCount, pageCount)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    override fun validatePages(): String? = pagesForExport(allPages, rangeText, pageCount).error

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val sel = pagesForExport(allPages, rangeText, pageCount)
        sel.error?.let { userError(it) }
        val sizes = PdfCraftBridge.pageSizes(handle)
        val ext = if (png) "png" else "jpg"
        // Pages are encoded to temp files; nothing reaches Download/PDFReader unless every page succeeded.
        val staged = ArrayList<StagedOutput>()
        try {
            renderAll(ctx, handle, sizes, sel.pages, ext, baseName, staged)
            val outs = ctx.publishAll(staged) { ctx.reportProgress(it.toFloat() / staged.size) }
            resultNote = AppText.plural(R.plurals.images_result, outs.size, outs.size, if (png) "PNG" else "JPG", dpi)
            return outs
        } finally {
            staged.forEach { it.file.delete() }
        }
    }

    private fun renderAll(
        ctx: ToolRunContext, handle: Long, sizes: List<PdfPageSize>, pages: List<Int>,
        ext: String, baseName: String, staged: MutableList<StagedOutput>
    ) {
        pages.forEachIndexed { i, p ->
            ctx.reportProgress(i.toFloat() / pages.size / 2f)
            val size = sizes.getOrNull(p) ?: PdfPageSize(595f, 842f)
            val bmp = try {
                // One page at a time; the bitmap is recycled before the next page is rendered.
                PdfCraftBridge.renderPage(handle, p, renderScale(dpi, size.widthPt, size.heightPt))
            } catch (e: OutOfMemoryError) {
                userError(AppText.get(R.string.err_oom_render, p + 1, dpi))
            } ?: userError(AppText.get(R.string.err_render_page, p + 1))
            val tmp = ctx.newTempFile(ext)
            var keep = false
            try {
                val ok = FileOutputStream(tmp).use { out ->
                    if (png) bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                    else bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
                }
                if (!ok) userError(AppText.get(R.string.err_encode_page, p + 1))
                staged += StagedOutput(tmp, baseName, pageImageSuffix(p), ext)
                keep = true
            } finally {
                bmp.recycle()
                if (!keep) tmp.delete()
            }
        }
    }
}

// ---------- Extraer imágenes ----------

object ExtractImagesRunner : ToolRunner {
    override val toolId = "extract_images"
    override val input = ToolInput.SINGLE_PDF
    override val runLabelRes = R.string.tool_extract_images_name
    override fun createSession(): ToolSession = ExtractImagesSession()
}

private class ExtractImagesSession : PdfPageToolSession() {
    private var minSide by mutableStateOf(0)

    override fun onNewDocument(pageCount: Int) { minSide = 0 }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.opt_min_size), style = MaterialTheme.typography.titleSmall)
            ScrollChips(listOf(0 to stringResource(R.string.select_all), 64 to "≥ 64 px", 128 to "≥ 128 px", 256 to "≥ 256 px"), minSide) { minSide = it }
            Text(
                if (minSide == 0) stringResource(R.string.opt_min_size_all)
                else stringResource(R.string.opt_min_size_hint, minSide),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    override fun validatePages(): String? = null

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: userError(AppText.get(R.string.err_read_file))
        val dir = File(ctx.context.cacheDir, "extract_${System.nanoTime()}").apply { mkdirs() }
        try {
            val manifest = parseExtractManifest(PdfCraftBridge.extractImages(src.absolutePath, inputPassword, minSide, dir.absolutePath))
            val skipped = summarizeSkipped(manifest.skipped.map { it.reason })
            if (manifest.images.isEmpty()) {
                userError(
                    if (skipped.isEmpty()) AppText.get(if (minSide > 0) R.string.err_no_images_min else R.string.err_no_images)
                    else AppText.get(R.string.err_extract_none, skipped.joinToString("; "))
                )
            }
            // Publish only when every image can be saved (rolled back otherwise); temps go in `finally`.
            val staged = manifest.images.mapIndexed { i, f -> StagedOutput(File(f.path), baseName, extractedImageSuffix(i + 1), f.extension) }
            val outs = ctx.publishAll(staged) { ctx.reportProgress(it.toFloat() / staged.size) }
            val n = outs.size
            resultNote = (listOf(AppText.plural(R.plurals.images_extracted, n, n)) + skipped).joinToString("\n")
            return outs
        } finally {
            dir.listFiles()?.forEach { it.delete() }
            dir.delete()
        }
    }
}

// ---------- Escala de grises ----------

object GrayscaleRunner : ToolRunner {
    override val toolId = "grayscale"
    override val input = ToolInput.SINGLE_PDF
    override val runLabelRes = R.string.run_grayscale
    override fun createSession(): ToolSession = GrayscaleSession()
}

private class GrayscaleSession : PdfPageToolSession() {
    private var annotations by mutableStateOf(false)

    override fun onNewDocument(pageCount: Int) { annotations = false }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.opt_include_annots), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(R.string.opt_include_annots_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = annotations, onCheckedChange = { annotations = it })
        }
    }

    override fun validatePages(): String? = null

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: userError(AppText.get(R.string.err_read_file))
        val tmp = ctx.newTempFile("pdf")
        try {
            val left = PdfCraftBridge.grayscale(src.absolutePath, inputPassword, annotations, tmp.absolutePath)
            resultNote = grayscaleNote(left) ?: AppText.get(R.string.gray_done)
            return listOf(ctx.saveOutput(tmp, baseName, "grises"))
        } finally {
            tmp.delete()
        }
    }
}
