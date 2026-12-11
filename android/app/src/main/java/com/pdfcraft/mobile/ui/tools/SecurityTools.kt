package com.pdfcraft.mobile.ui.tools

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.pdfcraft.mobile.nativebridge.PdfCraftBridge
import com.pdfcraft.mobile.nativebridge.PdfPageSize
import com.pdfcraft.mobile.util.OutputEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
private fun Hint(text: String, error: Boolean = false) =
    Text(
        text, style = MaterialTheme.typography.bodySmall,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    )

@Composable
private fun PasswordField(value: String, label: String, onChange: (String) -> Unit, error: Boolean = false) =
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true, isError = error,
        visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
    )

// ---------- Proteger ----------

object ProtectRunner : ToolRunner {
    override val toolId = "protect"
    override val input = ToolInput.SINGLE_PDF
    override val runLabel = "Proteger con contraseña"
    override fun createSession(): ToolSession = ProtectSession()
}

private class ProtectSession : PdfPageToolSession() {
    private var user by mutableStateOf("")
    private var confirm by mutableStateOf("")
    private var owner by mutableStateOf("")
    private var perms by mutableStateOf(Permissions())

    override fun onNewDocument(pageCount: Int) { user = ""; confirm = ""; owner = ""; perms = Permissions() }

    @Composable
    private fun Toggle(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Contraseña para abrir el PDF", style = MaterialTheme.typography.titleSmall)
            PasswordField(user, "Contraseña", { user = it })
            PasswordField(confirm, "Repite la contraseña", { confirm = it }, error = confirm.isNotEmpty() && confirm != user)
            if (confirm.isNotEmpty() && confirm != user) Hint("Las contraseñas no coinciden", error = true)
            Hint("Cifrado AES-256. Si la pierdes no hay forma de recuperar el documento.")
            Text("Permisos", style = MaterialTheme.typography.titleSmall)
            Toggle("Permitir imprimir", perms.print) { perms = perms.copy(print = it) }
            Toggle("Permitir copiar texto", perms.copy) { perms = perms.copy(copy = it) }
            Toggle("Permitir modificar", perms.modify) { perms = perms.copy(modify = it) }
            if (perms.restricts) {
                Text("Contraseña de propietario (opcional)", style = MaterialTheme.typography.titleSmall)
                PasswordField(owner, "Contraseña de propietario", { owner = it })
                if (ownerAdvice(user, owner, perms) == OwnerAdvice.SAME_AS_USER) {
                    Hint(
                        "Sin una contraseña de propietario distinta se usará la de apertura, y quien la conozca podrá " +
                            "quitar estas restricciones. Pon otra para que sean efectivas."
                    )
                } else {
                    Hint("Con la contraseña de propietario se pueden cambiar los permisos.")
                }
            } else {
                Hint("Con todos los permisos activados, el PDF solo pide la contraseña para abrirse.")
            }
        }
    }

    override fun validatePages(): String? = validateProtect(user, confirm, owner, perms)

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: error("No se pudo leer el archivo")
        validateProtect(user, confirm, owner, perms)?.let { error(it) }
        val tmp = ctx.newTempFile("pdf")
        try {
            PdfCraftBridge.protect(
                src.absolutePath, inputPassword, user, ownerPasswordToSend(user, owner, perms),
                perms.print, perms.copy, perms.modify, tmp.absolutePath
            )
            resultNote = if (perms.restricts) "PDF protegido. Bloqueado: ${perms.blocked.joinToString(", ")}" else "PDF protegido con contraseña"
            return listOf(ctx.saveOutput(tmp, baseName, "protegido"))
        } finally {
            tmp.delete()
        }
    }
}

// ---------- Desbloquear ----------

object UnlockRunner : ToolRunner {
    override val toolId = "unlock"
    override val input = ToolInput.SINGLE_PDF
    override val runLabel = "Quitar contraseña"
    override fun createSession(): ToolSession = UnlockSession()
}

private class UnlockSession : PdfPageToolSession() {
    private var typed by mutableStateOf<String?>(null)

    override fun onNewDocument(pageCount: Int) { typed = null }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        // Pre-filled with the password the PDF was opened with (empty when it opens without one).
        val value = typed ?: inputPassword.orEmpty()
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PasswordField(value, "Contraseña actual", { typed = it })
            Hint("Déjalo vacío si el PDF se abre sin contraseña (solo tiene restricciones).")
            Hint("Se creará una copia sin contraseña ni restricciones. El original no se modifica.")
        }
    }

    override fun validatePages(): String? = null

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: error("No se pudo leer el archivo")
        val tmp = ctx.newTempFile("pdf")
        try {
            PdfCraftBridge.unlock(src.absolutePath, typed ?: inputPassword.orEmpty(), tmp.absolutePath)
            resultNote = "Contraseña eliminada"
            return listOf(ctx.saveOutput(tmp, baseName, "desbloqueado"))
        } finally {
            tmp.delete()
        }
    }
}

// ---------- Censurar ("Borrado real") ----------

object RedactRunner : ToolRunner {
    override val toolId = "redact"
    override val input = ToolInput.SINGLE_PDF
    override val runLabel = "Censurar de forma permanente"
    override fun createSession(): ToolSession = RedactSession()
}

private data class RedactMark(val page: Int, val rect: FracRect)

private class RedactSession : PdfPageToolSession() {
    private val marks = mutableStateListOf<RedactMark>()
    private var page by mutableIntStateOf(0)
    private var live by mutableStateOf<FracRect?>(null)

    override fun onNewDocument(pageCount: Int) { page = 0; marks.clear(); live = null }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "Borrado real: el texto, las imágenes y los trazos bajo cada marca se eliminan del archivo de forma " +
                    "permanente; no se pueden recuperar. Tu original no cambia: se crea una copia censurada.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error
            )
            Text("1. Elige la página", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { page = (page - 1).coerceAtLeast(0) }, enabled = page > 0) { Text("Anterior") }
                Text("Página ${page + 1} de $pageCount", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { page = (page + 1).coerceAtMost(pageCount - 1) }, enabled = page < pageCount - 1) { Text("Siguiente") }
            }
            Text("2. Arrastra para marcar lo que quieres borrar", style = MaterialTheme.typography.titleSmall)
            PagePreview(handle, sizes.getOrNull(page) ?: PdfPageSize(595f, 842f))
            MarkList(sizes)
        }
    }

    @Composable
    private fun PagePreview(handle: Long, pageSize: PdfPageSize) {
        var preview by remember(handle, page) { mutableStateOf<Bitmap?>(null) }
        val scale = (900f / pageSize.widthPt).coerceIn(0.5f, 3f)
        LaunchedEffect(handle, page) {
            preview = withContext(Dispatchers.IO) { PdfCraftBridge.renderPage(handle, page, scale) }
        }
        val bmp = preview
        if (bmp == null) {
            CircularProgressIndicator()
            return
        }
        var box by remember { mutableStateOf(IntSize.Zero) }
        var start by remember(page) { mutableStateOf<Offset?>(null) }
        fun frac(o: Offset, from: Offset) =
            FracRect(
                pointFraction(from.x, box.width.toFloat()), pointFraction(from.y, box.height.toFloat()),
                pointFraction(o.x, box.width.toFloat()), pointFraction(o.y, box.height.toFloat())
            )
        val gestures = Modifier.pointerInput(page) {
            detectDragGestures(
                onDragStart = { start = it; live = frac(it, it) },
                onDrag = { change, _ -> change.consume(); start?.let { s -> live = frac(change.position, s) } },
                onDragEnd = { commit() },
                onDragCancel = { live = null; start = null }
            )
        }
        val ratio = bmp.width.toFloat() / bmp.height
        Box(
            Modifier.fillMaxWidth().aspectRatio(ratio).border(1.dp, MaterialTheme.colorScheme.outline)
                .onSizeChanged { box = it }.then(gestures)
        ) {
            Image(
                bmp.asImageBitmap(), contentDescription = "Vista previa de la página", contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxWidth().aspectRatio(ratio)
            )
            Canvas(Modifier.fillMaxWidth().aspectRatio(ratio)) {
                fun rect(r: FracRect) = Offset(minOf(r.x0, r.x1) * size.width, minOf(r.y0, r.y1) * size.height) to
                    Size(kotlin.math.abs(r.x1 - r.x0) * size.width, kotlin.math.abs(r.y1 - r.y0) * size.height)
                // The redaction box itself is black by definition, in light and dark theme alike.
                for (m in marks) if (m.page == page) rect(m.rect).let { (o, s) -> drawRect(Color.Black, o, s) }
                live?.let { rect(it).let { (o, s) -> drawRect(Color.Black.copy(alpha = 0.45f), o, s); drawRect(Color.Black, o, s, style = Stroke(2f)) } }
            }
        }
    }

    private fun commit() {
        val r = live
        live = null
        if (r == null) return
        // Too small to be a mark (a tap): same test the PDF mapping applies.
        if (previewRectToDisplay(r, 1f, 1f) == null) return
        marks.add(RedactMark(page, r))
    }

    @Composable
    private fun MarkList(sizes: List<PdfPageSize>) {
        Text("Marcas: ${marks.size}", style = MaterialTheme.typography.titleSmall)
        if (marks.isEmpty()) {
            Hint("Aún no has marcado nada.")
            return
        }
        marks.forEachIndexed { i, m -> Text("${i + 1}. Página ${m.page + 1}", style = MaterialTheme.typography.bodyMedium) }
        OutlinedButton(onClick = { marks.removeAt(marks.lastIndex) }) { Text("Deshacer") }
    }

    override fun validatePages(): String? = if (marks.isEmpty()) "Marca al menos una zona para censurar" else null

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: error("No se pudo leer el archivo")
        val sizes = PdfCraftBridge.pageSizes(handle)
        val mapped = marks.toList().map { m ->
            val s = sizes.getOrNull(m.page) ?: error("La página ${m.page + 1} no existe")
            // pageSizes() is the page as displayed (after /Rotate, CropBox, /UserUnit): the native side
            // maps these displayed points (top-left origin) to user space.
            m.page to (previewRectToDisplay(m.rect, s.widthPt, s.heightPt) ?: error("Una marca es demasiado pequeña"))
        }
        val (pages, rects) = encodeRedactMarks(mapped)
        val tmp = ctx.newTempFile("pdf")
        try {
            val raw = PdfCraftBridge.redact(src.absolutePath, inputPassword, pages, rects, tmp.absolutePath)
            val report = parseRedactReport(raw)
            resultNote = report?.let { "Contenido eliminado: " + describeRedactReport(it) } ?: raw
            return listOf(ctx.saveOutput(tmp, baseName, "censurado"))
        } finally {
            tmp.delete()
        }
    }
}

// ---------- Metadatos ----------

object MetadataRunner : ToolRunner {
    override val toolId = "metadata"
    override val input = ToolInput.SINGLE_PDF
    override val runLabel = "Guardar metadatos"
    override fun createSession(): ToolSession = MetadataSession()
}

private class MetadataSession : PdfPageToolSession() {
    private var loaded by mutableStateOf(false)
    private var loadError by mutableStateOf<String?>(null)
    private var attempt by mutableIntStateOf(0)
    private var original by mutableStateOf(PdfMetadata())
    private var title by mutableStateOf("")
    private var author by mutableStateOf("")
    private var subject by mutableStateOf("")
    private var keywords by mutableStateOf("")
    private var removeAll by mutableStateOf(false)

    override fun onNewDocument(pageCount: Int) {
        loaded = false; loadError = null; attempt = 0; original = PdfMetadata()
        title = ""; author = ""; subject = ""; keywords = ""; removeAll = false
    }

    @Composable
    private fun ReadOnly(label: String, value: String) {
        if (value.isEmpty()) return
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.35f))
            Text(value, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(0.65f))
        }
    }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        // The cache copy is made by the base session before the handle exists; key on its path so the
        // load re-runs when it becomes available, and on [attempt] for "Reintentar".
        val path = cachedInput?.absolutePath
        LaunchedEffect(handle, path, attempt) {
            if (loaded) return@LaunchedEffect
            val src = path ?: cachedInput?.absolutePath
            if (src == null) {
                // Not copied yet: wait briefly (bounded), then report instead of spinning forever.
                var waited = 0
                while (cachedInput == null && waited < 50) { delay(100); waited++ }
            }
            val file = src ?: cachedInput?.absolutePath
            if (file == null) {
                loadError = "No se pudo leer el archivo"
                return@LaunchedEffect
            }
            try {
                val raw = withContext(Dispatchers.IO) { PdfCraftBridge.getMetadata(file, inputPassword) }
                val m = parseMetadata(raw)
                original = m; title = m.title; author = m.author; subject = m.subject; keywords = m.keywords
                loaded = true
                loadError = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                loadError = com.pdfcraft.mobile.util.reportError("MetadataTool", e)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!loaded && loadError == null) CircularProgressIndicator()
            loadError?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = { loadError = null; attempt++ }) { Text("Reintentar") }
            }
            if (loaded) {
                val enabled = !removeAll
                OutlinedTextField(title, { title = it }, label = { Text("Título") }, enabled = enabled, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(author, { author = it }, label = { Text("Autor") }, enabled = enabled, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(subject, { subject = it }, label = { Text("Asunto") }, enabled = enabled, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(keywords, { keywords = it }, label = { Text("Palabras clave") }, enabled = enabled, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Solo lectura", style = MaterialTheme.typography.titleSmall)
                ReadOnly("Creador", original.creator)
                ReadOnly("Productor", original.producer)
                ReadOnly("Creado", formatPdfDate(original.creationDate))
                ReadOnly("Modificado", formatPdfDate(original.modDate))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = removeAll, onCheckedChange = { removeAll = it })
                    Text("Borrar todos los metadatos", style = MaterialTheme.typography.bodyMedium)
                }
                if (removeAll) Hint("Se eliminarán título, autor, asunto, palabras clave, creador, productor y fechas.")
            }
        }
    }

    override fun validatePages(): String? = when {
        !loaded -> metadataLoadBlock(loaded, loadError)
        !removeAll && metadataChanges(original, title, author, subject, keywords).isEmpty() -> "No has cambiado ningún dato"
        else -> null
    }

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: error("No se pudo leer el archivo")
        val changes = if (removeAll) emptyList() else metadataChanges(original, title, author, subject, keywords)
        val tmp = ctx.newTempFile("pdf")
        try {
            PdfCraftBridge.setMetadata(
                src.absolutePath, inputPassword, changes.map { it.first }, changes.map { it.second }, removeAll, tmp.absolutePath
            )
            resultNote = if (removeAll) "Metadatos borrados" else "${changes.size} campo(s) actualizados"
            return listOf(ctx.saveOutput(tmp, baseName, "metadatos"))
        } finally {
            tmp.delete()
        }
    }
}
