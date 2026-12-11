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
import androidx.compose.ui.unit.dp
import com.pdfcraft.mobile.nativebridge.PdfCraftBridge
import com.pdfcraft.mobile.nativebridge.PdfPageSize
import com.pdfcraft.mobile.util.OutputEntry
import com.pdfcraft.mobile.util.PdfFileHelper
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
    override val runLabel = "Comprimir"
    override fun createSession(): ToolSession = CompressSession()
}

private class CompressSession : PdfPageToolSession() {
    private var level by mutableStateOf(CompressLevel.MEDIA)

    override fun onNewDocument(pageCount: Int) { level = CompressLevel.MEDIA }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Nivel de compresión", style = MaterialTheme.typography.titleSmall)
            ChoiceChips(CompressLevel.entries.map { it to it.label }, level) { level = it }
            Text(level.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    override fun validatePages(): String? = null

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: error("No se pudo leer el archivo")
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
    override val runLabel = "Convertir a imagen"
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
            Text("Formato", style = MaterialTheme.typography.titleSmall)
            ChoiceChips(listOf(false to "JPG", true to "PNG"), png) { png = it }
            if (!png) {
                Text("Calidad JPG", style = MaterialTheme.typography.titleSmall)
                ChoiceChips(listOf(60 to "60", 80 to "80", 95 to "95"), quality) { quality = it }
            }
            Text("Resolución", style = MaterialTheme.typography.titleSmall)
            ChoiceChips(listOf(72 to "72 DPI", 150 to "150 DPI", 300 to "300 DPI"), dpi) { dpi = it }
            Text("Páginas", style = MaterialTheme.typography.titleSmall)
            ChoiceChips(listOf(true to "Todas", false to "Rango"), allPages) { allPages = it }
            if (!allPages) {
                OutlinedTextField(
                    value = rangeText,
                    onValueChange = { rangeText = it },
                    label = { Text("Páginas (ej. 1-3, 5, 8-10)") },
                    supportingText = { Text("El PDF tiene $pageCount páginas") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    override fun validatePages(): String? = pagesForExport(allPages, rangeText, pageCount).error

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val sel = pagesForExport(allPages, rangeText, pageCount)
        sel.error?.let { error(it) }
        val sizes = PdfCraftBridge.pageSizes(handle)
        val ext = if (png) "png" else "jpg"
        // Pages are encoded to temp files; nothing reaches Download/PdfCraft unless every page succeeded.
        val staged = ArrayList<StagedOutput>()
        try {
            renderAll(ctx, handle, sizes, sel.pages, ext, baseName, staged)
            val outs = ctx.publishAll(staged) { ctx.reportProgress(it.toFloat() / staged.size) }
            resultNote = "${outs.size} ${if (outs.size == 1) "imagen" else "imágenes"} (${if (png) "PNG" else "JPG"}, $dpi DPI)"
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
                error("No hay memoria suficiente para renderizar la página ${p + 1} a $dpi DPI; prueba con menos resolución")
            } ?: error("No se pudo renderizar la página ${p + 1}")
            val tmp = ctx.newTempFile(ext)
            var keep = false
            try {
                val ok = FileOutputStream(tmp).use { out ->
                    if (png) bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                    else bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
                }
                if (!ok) error("No se pudo codificar la página ${p + 1}")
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
    override val runLabel = "Extraer imágenes"
    override fun createSession(): ToolSession = ExtractImagesSession()
}

private class ExtractImagesSession : PdfPageToolSession() {
    private var minSide by mutableStateOf(0)

    override fun onNewDocument(pageCount: Int) { minSide = 0 }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Tamaño mínimo", style = MaterialTheme.typography.titleSmall)
            ScrollChips(listOf(0 to "Todas", 64 to "≥ 64 px", 128 to "≥ 128 px", 256 to "≥ 256 px"), minSide) { minSide = it }
            Text(
                if (minSide == 0) "Se extraen todas las imágenes incrustadas."
                else "Se ignoran las imágenes cuyo lado menor mida menos de $minSide px (iconos, viñetas…).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    override fun validatePages(): String? = null

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: error("No se pudo leer el archivo")
        val dir = File(ctx.context.cacheDir, "extract_${System.nanoTime()}").apply { mkdirs() }
        try {
            val manifest = parseExtractManifest(PdfCraftBridge.extractImages(src.absolutePath, inputPassword, minSide, dir.absolutePath))
            val skipped = summarizeSkipped(manifest.skipped.map { it.reason })
            if (manifest.images.isEmpty()) {
                error(
                    if (skipped.isEmpty()) "Este PDF no contiene imágenes que extraer" +
                        (if (minSide > 0) " con ese tamaño mínimo" else "")
                    else "No se ha podido extraer ninguna imagen: " + skipped.joinToString("; ")
                )
            }
            // Publish only when every image can be saved (rolled back otherwise); temps go in `finally`.
            val staged = manifest.images.mapIndexed { i, f -> StagedOutput(File(f.path), baseName, extractedImageSuffix(i + 1), f.extension) }
            val outs = ctx.publishAll(staged) { ctx.reportProgress(it.toFloat() / staged.size) }
            val n = outs.size
            resultNote = (listOf("$n ${if (n == 1) "imagen extraída" else "imágenes extraídas"}") + skipped).joinToString("\n")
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
    override val runLabel = "Convertir a grises"
    override fun createSession(): ToolSession = GrayscaleSession()
}

private class GrayscaleSession : PdfPageToolSession() {
    private var annotations by mutableStateOf(false)

    override fun onNewDocument(pageCount: Int) { annotations = false }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Incluir anotaciones", style = MaterialTheme.typography.titleSmall)
                Text(
                    "También convierte comentarios y campos de formulario.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = annotations, onCheckedChange = { annotations = it })
        }
    }

    override fun validatePages(): String? = null

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: error("No se pudo leer el archivo")
        val tmp = ctx.newTempFile("pdf")
        try {
            val left = PdfCraftBridge.grayscale(src.absolutePath, inputPassword, annotations, tmp.absolutePath)
            resultNote = grayscaleNote(left) ?: "Documento convertido a escala de grises"
            return listOf(ctx.saveOutput(tmp, baseName, "grises"))
        } finally {
            tmp.delete()
        }
    }
}
