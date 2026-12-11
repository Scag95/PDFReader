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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.nativebridge.PdfCraftBridge
import com.pdfcraft.mobile.nativebridge.PdfPageSize
import com.pdfcraft.mobile.util.AppText
import com.pdfcraft.mobile.util.OutputEntry
import com.pdfcraft.mobile.util.userError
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
    override val runLabelRes = R.string.run_protect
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
            Text(stringResource(R.string.protect_open_pw), style = MaterialTheme.typography.titleSmall)
            PasswordField(user, stringResource(R.string.password), { user = it })
            PasswordField(confirm, stringResource(R.string.password_repeat), { confirm = it }, error = confirm.isNotEmpty() && confirm != user)
            if (confirm.isNotEmpty() && confirm != user) Hint(stringResource(R.string.err_password_mismatch), error = true)
            Hint(stringResource(R.string.protect_aes_hint))
            Text(stringResource(R.string.protect_permissions), style = MaterialTheme.typography.titleSmall)
            Toggle(stringResource(R.string.perm_print), perms.print) { perms = perms.copy(print = it) }
            Toggle(stringResource(R.string.perm_copy), perms.copy) { perms = perms.copy(copy = it) }
            Toggle(stringResource(R.string.perm_modify), perms.modify) { perms = perms.copy(modify = it) }
            if (perms.restricts) {
                Text(stringResource(R.string.protect_owner_title), style = MaterialTheme.typography.titleSmall)
                PasswordField(owner, stringResource(R.string.protect_owner), { owner = it })
                if (ownerAdvice(user, owner, perms) == OwnerAdvice.SAME_AS_USER) {
                    Hint(stringResource(R.string.protect_owner_same))
                } else {
                    Hint(stringResource(R.string.protect_owner_hint))
                }
            } else {
                Hint(stringResource(R.string.protect_all_allowed))
            }
        }
    }

    override fun validatePages(): String? = validateProtect(user, confirm, owner, perms)

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: userError(AppText.get(R.string.err_read_file))
        validateProtect(user, confirm, owner, perms)?.let { userError(it) }
        val tmp = ctx.newTempFile("pdf")
        try {
            PdfCraftBridge.protect(
                src.absolutePath, inputPassword, user, ownerPasswordToSend(user, owner, perms),
                perms.print, perms.copy, perms.modify, tmp.absolutePath
            )
            resultNote = if (perms.restricts) AppText.get(R.string.protect_result_restricted, perms.blocked(AppText).joinToString(", ")) else AppText.get(R.string.protect_result_plain)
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
    override val runLabelRes = R.string.run_unlock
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
            PasswordField(value, stringResource(R.string.unlock_current), { typed = it })
            Hint(stringResource(R.string.unlock_hint_empty))
            Hint(stringResource(R.string.unlock_hint_copy))
        }
    }

    override fun validatePages(): String? = null

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: userError(AppText.get(R.string.err_read_file))
        val tmp = ctx.newTempFile("pdf")
        try {
            PdfCraftBridge.unlock(src.absolutePath, typed ?: inputPassword.orEmpty(), tmp.absolutePath)
            resultNote = AppText.get(R.string.unlock_done)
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
    override val runLabelRes = R.string.run_redact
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
                stringResource(R.string.redact_warning),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error
            )
            Text(stringResource(R.string.annot_step1), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { page = (page - 1).coerceAtLeast(0) }, enabled = page > 0) { Text(stringResource(R.string.action_previous)) }
                Text(stringResource(R.string.page_x_of_y, page + 1, pageCount), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { page = (page + 1).coerceAtMost(pageCount - 1) }, enabled = page < pageCount - 1) { Text(stringResource(R.string.action_next)) }
            }
            Text(stringResource(R.string.redact_step2), style = MaterialTheme.typography.titleSmall)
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
                bmp.asImageBitmap(), contentDescription = stringResource(R.string.preview_cd), contentScale = ContentScale.FillBounds,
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
        Text(stringResource(R.string.redact_marks, marks.size), style = MaterialTheme.typography.titleSmall)
        if (marks.isEmpty()) {
            Hint(stringResource(R.string.redact_none_yet))
            return
        }
        marks.forEachIndexed { i, m -> Text("${i + 1}. " + stringResource(R.string.reader_page_n, m.page + 1), style = MaterialTheme.typography.bodyMedium) }
        OutlinedButton(onClick = { marks.removeAt(marks.lastIndex) }) { Text(stringResource(R.string.action_undo)) }
    }

    override fun validatePages(): String? = if (marks.isEmpty()) AppText.get(R.string.err_redact_mark_one) else null

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: userError(AppText.get(R.string.err_read_file))
        val sizes = PdfCraftBridge.pageSizes(handle)
        val mapped = marks.toList().map { m ->
            val s = sizes.getOrNull(m.page) ?: userError(AppText.get(R.string.err_page_n_missing, m.page + 1))
            // pageSizes() is the page as displayed (after /Rotate, CropBox, /UserUnit): the native side
            // maps these displayed points (top-left origin) to user space.
            m.page to (previewRectToDisplay(m.rect, s.widthPt, s.heightPt) ?: userError(AppText.get(R.string.err_mark_too_small)))
        }
        val (pages, rects) = encodeRedactMarks(mapped)
        val tmp = ctx.newTempFile("pdf")
        try {
            val raw = PdfCraftBridge.redact(src.absolutePath, inputPassword, pages, rects, tmp.absolutePath)
            val report = parseRedactReport(raw)
            resultNote = report?.let { AppText.get(R.string.rr_prefix, describeRedactReport(it, AppText)) } ?: raw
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
    override val runLabelRes = R.string.run_metadata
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
                loadError = AppText.get(R.string.err_read_file)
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
                OutlinedButton(onClick = { loadError = null; attempt++ }) { Text(stringResource(R.string.meta_retry)) }
            }
            if (loaded) {
                val enabled = !removeAll
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.prop_title)) }, enabled = enabled, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(author, { author = it }, label = { Text(stringResource(R.string.prop_author)) }, enabled = enabled, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(subject, { subject = it }, label = { Text(stringResource(R.string.meta_subject)) }, enabled = enabled, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(keywords, { keywords = it }, label = { Text(stringResource(R.string.meta_keywords)) }, enabled = enabled, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.meta_readonly), style = MaterialTheme.typography.titleSmall)
                ReadOnly(stringResource(R.string.meta_creator), original.creator)
                ReadOnly(stringResource(R.string.meta_producer), original.producer)
                ReadOnly(stringResource(R.string.meta_created), formatPdfDate(original.creationDate))
                ReadOnly(stringResource(R.string.prop_modified), formatPdfDate(original.modDate))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = removeAll, onCheckedChange = { removeAll = it })
                    Text(stringResource(R.string.meta_remove_all), style = MaterialTheme.typography.bodyMedium)
                }
                if (removeAll) Hint(stringResource(R.string.meta_remove_hint))
            }
        }
    }

    override fun validatePages(): String? = when {
        !loaded -> metadataLoadBlock(loaded, loadError)
        !removeAll && metadataChanges(original, title, author, subject, keywords).isEmpty() -> AppText.get(R.string.err_meta_unchanged)
        else -> null
    }

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: userError(AppText.get(R.string.err_read_file))
        val changes = if (removeAll) emptyList() else metadataChanges(original, title, author, subject, keywords)
        val tmp = ctx.newTempFile("pdf")
        try {
            PdfCraftBridge.setMetadata(
                src.absolutePath, inputPassword, changes.map { it.first }, changes.map { it.second }, removeAll, tmp.absolutePath
            )
            resultNote = if (removeAll) AppText.get(R.string.meta_removed) else AppText.plural(R.plurals.meta_fields_updated, changes.size, changes.size)
            return listOf(ctx.saveOutput(tmp, baseName, "metadatos"))
        } finally {
            tmp.delete()
        }
    }
}
