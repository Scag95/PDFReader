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
import androidx.compose.ui.unit.dp
import com.pdfcraft.mobile.nativebridge.PdfCraftBridge
import com.pdfcraft.mobile.nativebridge.PdfPageSize
import com.pdfcraft.mobile.util.OutputEntry

/** "Todas / Rango" selector shared by the Editar tools that act on chosen pages. */
@Composable
private fun PageRangeOption(allPages: Boolean, rangeText: String, pageCount: Int, onAll: (Boolean) -> Unit, onText: (String) -> Unit) {
    Text("Páginas", style = MaterialTheme.typography.titleSmall)
    ChoiceChips(listOf(true to "Todas", false to "Rango"), allPages, onAll)
    if (!allPages) {
        OutlinedTextField(
            value = rangeText,
            onValueChange = onText,
            label = { Text("Páginas (ej. 1-3, 5, 8-10)") },
            supportingText = { Text("El PDF tiene $pageCount páginas") },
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
    override val runLabel = "Añadir marca de agua"
    override fun createSession(): ToolSession = WatermarkSession()
}

private class WatermarkSession : PdfPageToolSession() {
    private var text by mutableStateOf("CONFIDENCIAL")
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
                value = text, onValueChange = { text = it }, label = { Text("Texto") },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            Text("Opacidad", style = MaterialTheme.typography.titleSmall)
            ChoiceChips(listOf(15 to "15 %", 30 to "30 %", 50 to "50 %", 70 to "70 %"), opacity) { opacity = it }
            Text("Rotación", style = MaterialTheme.typography.titleSmall)
            ChoiceChips(listOf(0 to "0°", 45 to "45°", 90 to "90°"), rotation) { rotation = it }
            Text("Tamaño de letra", style = MaterialTheme.typography.titleSmall)
            ScrollChips(listOf(0 to "Auto", 36 to "36", 60 to "60", 90 to "90"), fontSize) { fontSize = it }
            Text("Color", style = MaterialTheme.typography.titleSmall)
            ScrollChips(WatermarkColor.entries.map { it to it.label }, color) { color = it }
            PageRangeOption(allPages, rangeText, pageCount, { allPages = it }, { rangeText = it })
        }
    }

    override fun validatePages(): String? =
        if (text.isBlank()) "Escribe el texto de la marca de agua" else nativePages(allPages, rangeText, pageCount).second

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: error("No se pudo leer el archivo")
        val pages = nativePages(allPages, rangeText, pageCount).let { it.second?.let { m -> error(m) }; it.first }
        val tmp = ctx.newTempFile("pdf")
        try {
            val n = PdfCraftBridge.watermark(
                src.absolutePath, inputPassword, text, opacity / 100f, rotation.toFloat(), fontSize.toFloat(),
                color.rgb, pages, tmp.absolutePath
            )
            resultNote = pagesNote(n, "con marca de agua")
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
    override val runLabel = "Numerar páginas"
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
            Text("Formato", style = MaterialTheme.typography.titleSmall)
            ScrollChips(NumberFormat.entries.map { it to it.label }, format) { format = it }
            Text("Posición", style = MaterialTheme.typography.titleSmall)
            ScrollChips(NumberPosition.entries.map { it to it.label }, position) { position = it }
            OutlinedTextField(
                value = start, onValueChange = { start = it.filter(Char::isDigit).take(6) },
                label = { Text("Empezar a numerar en") }, singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            Text("Tamaño de letra", style = MaterialTheme.typography.titleSmall)
            ChoiceChips(listOf(8 to "8", 10 to "10", 12 to "12", 14 to "14"), fontSize) { fontSize = it }
            PageRangeOption(allPages, rangeText, pageCount, { allPages = it }, { rangeText = it })
            if (!allPages) Hint("La primera página del rango lleva el número inicial.")
        }
    }

    override fun validatePages(): String? =
        if (start.toIntOrNull() == null) "Indica el número inicial (por ejemplo 1)" else nativePages(allPages, rangeText, pageCount).second

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: error("No se pudo leer el archivo")
        val pages = nativePages(allPages, rangeText, pageCount).let { it.second?.let { m -> error(m) }; it.first }
        val tmp = ctx.newTempFile("pdf")
        try {
            val n = PdfCraftBridge.pageNumbers(
                src.absolutePath, inputPassword, format.template, position.native, start.toIntOrNull() ?: 1,
                fontSize.toFloat(), pages, tmp.absolutePath
            )
            resultNote = pagesNote(n, "numeradas")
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
    override val runLabel = "Recortar"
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
            Text("Márgenes a recortar (mm)", style = MaterialTheme.typography.titleSmall)
            ChoiceChips(listOf(true to "Todos iguales", false to "Por lado"), uniform) { uniform = it }
            if (uniform) {
                MmField(all, "Margen (mm)", Modifier.fillMaxWidth()) { all = it }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    MmField(left, "Izquierdo", Modifier.weight(1f)) { left = it }
                    MmField(right, "Derecho", Modifier.weight(1f)) { right = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    MmField(top, "Superior", Modifier.weight(1f)) { top = it }
                    MmField(bottom, "Inferior", Modifier.weight(1f)) { bottom = it }
                }
            }
            Hint("Los lados se miden tal como se ve la página. El contenido recortado queda oculto, no se borra.")
            PageRangeOption(allPages, rangeText, pageCount, { allPages = it }, { rangeText = it })
        }
    }

    private fun margins() = parseCropMargins(uniform, all, left, bottom, right, top)

    override fun validatePages(): String? =
        (margins() as? MarginsParse.Error)?.message ?: nativePages(allPages, rangeText, pageCount).second

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: error("No se pudo leer el archivo")
        val m = when (val r = margins()) { is MarginsParse.Ok -> r.leftBottomRightTop; is MarginsParse.Error -> error(r.message) }
        val pages = nativePages(allPages, rangeText, pageCount).let { it.second?.let { msg -> error(msg) }; it.first }
        val tmp = ctx.newTempFile("pdf")
        try {
            val n = PdfCraftBridge.crop(src.absolutePath, inputPassword, m[0], m[1], m[2], m[3], pages, tmp.absolutePath)
            resultNote = pagesNote(n, "recortadas")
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
    override val runLabel = "Cambiar tamaño"
    override fun createSession(): ToolSession = ResizeSession()
}

private class ResizeSession : PdfPageToolSession() {
    private var target by mutableStateOf(ResizeTarget.A4)
    private var orientation by mutableStateOf(OrientationOption.AUTO)

    override fun onNewDocument(pageCount: Int) { target = ResizeTarget.A4; orientation = OrientationOption.AUTO }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Tamaño de página", style = MaterialTheme.typography.titleSmall)
            ScrollChips(ResizeTarget.entries.map { it to it.label }, target) { target = it }
            Text("Orientación", style = MaterialTheme.typography.titleSmall)
            ChoiceChips(OrientationOption.entries.map { it to it.label }, orientation) { orientation = it }
            Hint("El contenido se escala sin deformarlo y se centra en la página nueva. \"Auto\" respeta la orientación de cada página.")
        }
    }

    override fun validatePages(): String? = null

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: error("No se pudo leer el archivo")
        val tmp = ctx.newTempFile("pdf")
        try {
            val n = PdfCraftBridge.resize(
                src.absolutePath, inputPassword, target.widthPt, target.heightPt, resizeOrientationCode(orientation), tmp.absolutePath
            )
            resultNote = pagesNote(n, "en ${target.label}")
            return listOf(ctx.saveOutput(tmp, baseName, target.label.lowercase()))
        } finally {
            tmp.delete()
        }
    }
}

// ---------- Aplanar ----------

object FlattenRunner : ToolRunner {
    override val toolId = "flatten"
    override val input = ToolInput.SINGLE_PDF
    override val runLabel = "Aplanar"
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
            Toggle("Anotaciones", "Comentarios, notas y marcas se vuelven parte de la página.", comments) { comments = it }
            Toggle("Campos de formulario", "Los campos rellenados dejan de ser editables.", fields) { fields = it }
        }
    }

    override fun validatePages(): String? =
        if (!comments && !fields) "Activa al menos una opción: anotaciones o campos de formulario" else null

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: error("No se pudo leer el archivo")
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
