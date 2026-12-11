package com.pdfcraft.mobile.ui.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.pdfcraft.mobile.util.userError

/** "All / Range" selector shared by the Editar tools that act on chosen pages. */
@Composable
private fun PageRangeOption(allPages: Boolean, rangeText: String, pageCount: Int, onAll: (Boolean) -> Unit, onText: (String) -> Unit) {
    Text(stringResource(R.string.prop_pages), style = MaterialTheme.typography.titleSmall)
    ChoiceChips(listOf(true to stringResource(R.string.select_all), false to stringResource(R.string.opt_range)), allPages, onAll)
    if (!allPages) {
        OutlinedTextField(
            value = rangeText,
            onValueChange = onText,
            label = { Text(stringResource(R.string.opt_pages_example)) },
            supportingText = { Text(pluralStringResource(R.plurals.pdf_has_pages, pageCount, pageCount)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun Hint(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

// ---------- Marca de agua ----------

object WatermarkRunner : ToolRunner {
    override val toolId = "watermark"
    override val input = ToolInput.SINGLE_PDF
    override val runLabelRes = R.string.run_watermark
    override fun createSession(): ToolSession = WatermarkSession()
}

private class WatermarkSession : PdfPageToolSession() {
    private var text by mutableStateOf(AppText.get(R.string.watermark_default))
    private var opacity by mutableStateOf(30)
    private var rotation by mutableStateOf(45)
    private var fontSize by mutableStateOf(0)
    private var color by mutableStateOf(WatermarkColor.GRIS)
    private var allPages by mutableStateOf(true)
    private var rangeText by mutableStateOf("")

    override fun onNewDocument(pageCount: Int) { allPages = true; rangeText = "" }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = text, onValueChange = { text = it }, label = { Text(stringResource(R.string.opt_text)) },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            Text(stringResource(R.string.opt_opacity), style = MaterialTheme.typography.titleSmall)
            ChoiceChips(listOf(15 to "15 %", 30 to "30 %", 50 to "50 %", 70 to "70 %"), opacity) { opacity = it }
            Text(stringResource(R.string.opt_rotation), style = MaterialTheme.typography.titleSmall)
            ChoiceChips(listOf(0 to "0°", 45 to "45°", 90 to "90°"), rotation) { rotation = it }
            Text(stringResource(R.string.opt_font_size), style = MaterialTheme.typography.titleSmall)
            ScrollChips(listOf(0 to "Auto", 36 to "36", 60 to "60", 90 to "90"), fontSize) { fontSize = it }
            Text(stringResource(R.string.opt_color), style = MaterialTheme.typography.titleSmall)
            ScrollChips(WatermarkColor.entries.map { it to stringResource(it.labelRes) }, color) { color = it }
            PageRangeOption(allPages, rangeText, pageCount, { allPages = it }, { rangeText = it })
        }
    }

    override fun validatePages(): String? =
        if (text.isBlank()) AppText.get(R.string.err_watermark_text) else nativePages(allPages, rangeText, pageCount).second

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: userError(AppText.get(R.string.err_read_file))
        val pages = nativePages(allPages, rangeText, pageCount).let { it.second?.let { m -> userError(m) }; it.first }
        val tmp = ctx.newTempFile("pdf")
        try {
            val n = PdfCraftBridge.watermark(
                src.absolutePath, inputPassword, text, opacity / 100f, rotation.toFloat(), fontSize.toFloat(),
                color.rgb, pages, tmp.absolutePath
            )
            resultNote = pagesNote(n, R.plurals.note_watermarked)
            return listOf(ctx.saveOutput(tmp, baseName, "marca"))
        } finally {
            tmp.delete()
        }
    }
}

// ---------- Numerar páginas ----------

object PageNumbersRunner : ToolRunner {
    override val toolId = "page_numbers"
    override val input = ToolInput.SINGLE_PDF
    override val runLabelRes = R.string.tool_page_numbers_name
    override fun createSession(): ToolSession = PageNumbersSession()
}

private class PageNumbersSession : PdfPageToolSession() {
    private var position by mutableStateOf(NumberPosition.ABAJO_CENTRO)
    private var format by mutableStateOf(NumberFormat.PAGINA_DE)
    private var start by mutableStateOf("1")
    private var fontSize by mutableStateOf(10)
    private var allPages by mutableStateOf(true)
    private var rangeText by mutableStateOf("")

    override fun onNewDocument(pageCount: Int) { allPages = true; rangeText = ""; start = "1" }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.opt_format_label), style = MaterialTheme.typography.titleSmall)
            ScrollChips(NumberFormat.entries.map { it to stringResource(it.labelRes) }, format) { format = it }
            Text(stringResource(R.string.opt_position), style = MaterialTheme.typography.titleSmall)
            ScrollChips(NumberPosition.entries.map { it to stringResource(it.labelRes) }, position) { position = it }
            OutlinedTextField(
                value = start, onValueChange = { start = it.filter(Char::isDigit).take(6) },
                label = { Text(stringResource(R.string.opt_start_at)) }, singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            Text(stringResource(R.string.opt_font_size), style = MaterialTheme.typography.titleSmall)
            ChoiceChips(listOf(8 to "8", 10 to "10", 12 to "12", 14 to "14"), fontSize) { fontSize = it }
            PageRangeOption(allPages, rangeText, pageCount, { allPages = it }, { rangeText = it })
            if (!allPages) Hint(stringResource(R.string.hint_range_first))
        }
    }

    override fun validatePages(): String? =
        if (start.toIntOrNull() == null) AppText.get(R.string.err_start_number) else nativePages(allPages, rangeText, pageCount).second

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: userError(AppText.get(R.string.err_read_file))
        val pages = nativePages(allPages, rangeText, pageCount).let { it.second?.let { m -> userError(m) }; it.first }
        val tmp = ctx.newTempFile("pdf")
        try {
            val n = PdfCraftBridge.pageNumbers(
                src.absolutePath, inputPassword, format.template(AppText), position.native, start.toIntOrNull() ?: 1,
                fontSize.toFloat(), pages, tmp.absolutePath
            )
            resultNote = pagesNote(n, R.plurals.note_numbered)
            return listOf(ctx.saveOutput(tmp, baseName, "numerado"))
        } finally {
            tmp.delete()
        }
    }
}

// ---------- Recortar ----------

object CropRunner : ToolRunner {
    override val toolId = "crop"
    override val input = ToolInput.SINGLE_PDF
    override val runLabelRes = R.string.tool_crop_name
    override fun createSession(): ToolSession = CropSession()
}

private class CropSession : PdfPageToolSession() {
    private var uniform by mutableStateOf(true)
    private var all by mutableStateOf("10")
    private var left by mutableStateOf("")
    private var bottom by mutableStateOf("")
    private var right by mutableStateOf("")
    private var top by mutableStateOf("")
    private var allPages by mutableStateOf(true)
    private var rangeText by mutableStateOf("")

    override fun onNewDocument(pageCount: Int) { allPages = true; rangeText = "" }

    @Composable
    private fun MmField(value: String, label: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) =
        OutlinedTextField(
            value = value, onValueChange = { onChange(it.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(6)) },
            label = { Text(label) }, singleLine = true, modifier = modifier
        )

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.opt_crop_margins), style = MaterialTheme.typography.titleSmall)
            ChoiceChips(listOf(true to stringResource(R.string.opt_all_equal), false to stringResource(R.string.opt_per_side)), uniform) { uniform = it }
            if (uniform) {
                MmField(all, stringResource(R.string.opt_margin_mm), Modifier.fillMaxWidth()) { all = it }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    MmField(left, stringResource(R.string.side_left), Modifier.weight(1f)) { left = it }
                    MmField(right, stringResource(R.string.side_right), Modifier.weight(1f)) { right = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    MmField(top, stringResource(R.string.side_top), Modifier.weight(1f)) { top = it }
                    MmField(bottom, stringResource(R.string.side_bottom), Modifier.weight(1f)) { bottom = it }
                }
            }
            Hint(stringResource(R.string.hint_crop))
            PageRangeOption(allPages, rangeText, pageCount, { allPages = it }, { rangeText = it })
        }
    }

    private fun margins() = parseCropMargins(uniform, all, left, bottom, right, top)

    override fun validatePages(): String? =
        (margins() as? MarginsParse.Error)?.message ?: nativePages(allPages, rangeText, pageCount).second

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: userError(AppText.get(R.string.err_read_file))
        val m = when (val r = margins()) { is MarginsParse.Ok -> r.leftBottomRightTop; is MarginsParse.Error -> userError(r.message) }
        val pages = nativePages(allPages, rangeText, pageCount).let { it.second?.let { msg -> userError(msg) }; it.first }
        val tmp = ctx.newTempFile("pdf")
        try {
            val n = PdfCraftBridge.crop(src.absolutePath, inputPassword, m[0], m[1], m[2], m[3], pages, tmp.absolutePath)
            resultNote = pagesNote(n, R.plurals.note_cropped)
            return listOf(ctx.saveOutput(tmp, baseName, "recortado"))
        } finally {
            tmp.delete()
        }
    }
}

// ---------- Cambiar tamaño ----------

object ResizeRunner : ToolRunner {
    override val toolId = "resize"
    override val input = ToolInput.SINGLE_PDF
    override val runLabelRes = R.string.tool_resize_name
    override fun createSession(): ToolSession = ResizeSession()
}

private class ResizeSession : PdfPageToolSession() {
    private var target by mutableStateOf(ResizeTarget.A4)
    private var orientation by mutableStateOf(OrientationOption.AUTO)

    override fun onNewDocument(pageCount: Int) { target = ResizeTarget.A4; orientation = OrientationOption.AUTO }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.opt_page_size), style = MaterialTheme.typography.titleSmall)
            ScrollChips(ResizeTarget.entries.map { it to stringResource(it.labelRes) }, target) { target = it }
            Text(stringResource(R.string.opt_orientation), style = MaterialTheme.typography.titleSmall)
            ChoiceChips(OrientationOption.entries.map { it to stringResource(it.labelRes) }, orientation) { orientation = it }
            Hint(stringResource(R.string.hint_resize))
        }
    }

    override fun validatePages(): String? = null

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: userError(AppText.get(R.string.err_read_file))
        val tmp = ctx.newTempFile("pdf")
        try {
            val n = PdfCraftBridge.resize(
                src.absolutePath, inputPassword, target.widthPt, target.heightPt, resizeOrientationCode(orientation), tmp.absolutePath
            )
            resultNote = pagesNote(n, R.plurals.note_resized, AppText.get(target.labelRes))
            return listOf(ctx.saveOutput(tmp, baseName, target.suffix))
        } finally {
            tmp.delete()
        }
    }
}

// ---------- Aplanar ----------

object FlattenRunner : ToolRunner {
    override val toolId = "flatten"
    override val input = ToolInput.SINGLE_PDF
    override val runLabelRes = R.string.tool_flatten_name
    override fun createSession(): ToolSession = FlattenSession()
}

private class FlattenSession : PdfPageToolSession() {
    private var comments by mutableStateOf(true)
    private var fields by mutableStateOf(true)

    override fun onNewDocument(pageCount: Int) { comments = true; fields = true }

    @Composable
    private fun Toggle(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Hint(subtitle)
            }
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Toggle(stringResource(R.string.flat_annots), stringResource(R.string.flat_annots_hint), comments) { comments = it }
            Toggle(stringResource(R.string.flat_fields), stringResource(R.string.flat_fields_hint), fields) { fields = it }
        }
    }

    override fun validatePages(): String? =
        if (!comments && !fields) AppText.get(R.string.err_flatten_option) else null

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: userError(AppText.get(R.string.err_read_file))
        val tmp = ctx.newTempFile("pdf")
        try {
            val n = PdfCraftBridge.flatten(src.absolutePath, inputPassword, comments, fields, tmp.absolutePath)
            resultNote = flattenNote(n)
            return listOf(ctx.saveOutput(tmp, baseName, "aplanado"))
        } finally {
            tmp.delete()
        }
    }
}
