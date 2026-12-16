package com.pdfcraft.mobile.ui.tools

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.nativebridge.PdfCraftBridge
import com.pdfcraft.mobile.nativebridge.PdfPageSize
import com.pdfcraft.mobile.util.AppText
import com.pdfcraft.mobile.util.OutputEntry
import com.pdfcraft.mobile.util.reportError
import com.pdfcraft.mobile.util.userError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Pause after the last keystroke before checking whether the draft still fits its paragraph box. */
private const val FIT_DEBOUNCE_MS = 400L

object EditTextRunner : ToolRunner {
    override val toolId = "edit_text"
    override val input = ToolInput.SINGLE_PDF
    override val runLabelRes = R.string.action_save
    override fun createSession(): ToolSession = EditTextSession()
}

/**
 * «Editar texto»: tap a paragraph on the page preview, edit it, apply. Each applied edit writes a new
 * working copy next to the cached input (a stack, so «Deshacer» drops the last one); saving publishes
 * the latest copy.
 */
private class EditTextSession : PdfPageToolSession() {
    private var page by mutableIntStateOf(0)
    private val versions = mutableStateListOf<File>()
    private var selected by mutableStateOf<TextParagraph?>(null)
    private var draft by mutableStateOf("")
    private var busy by mutableStateOf(false)
    private var fontNote by mutableStateOf<String?>(null)
    private var actionError by mutableStateOf<String?>(null)

    /** The file every view and edit works on: the last applied version, else the cached input. */
    private val current: File? get() = versions.lastOrNull() ?: cachedInput

    private fun dropVersions() {
        versions.forEach { it.delete() }
        versions.clear()
    }

    private fun clearSelection() {
        selected = null
        draft = ""
    }

    override fun onNewDocument(pageCount: Int) {
        dropVersions()
        page = 0
        clearSelection()
        fontNote = null
        actionError = null
    }

    private fun goTo(p: Int) {
        page = p
        clearSelection()
        actionError = null
    }

    private fun undo() {
        if (versions.isEmpty()) return
        versions.removeAt(versions.lastIndex).delete()
        clearSelection()
        fontNote = null
        actionError = null
    }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        val scope = rememberCoroutineScope()
        val src = current
        val password = inputPassword
        val size = sizes.getOrNull(page) ?: PdfPageSize(595f, 842f)

        fun apply(para: TextParagraph, text: String) {
            val from = src ?: return
            val dir = from.parentFile ?: return
            val out = File(dir, "${System.nanoTime()}_edit.pdf")
            val p = page
            busy = true
            actionError = null
            scope.launch {
                try {
                    val font = withContext(Dispatchers.IO) {
                        try {
                            PdfCraftBridge.editText(from.absolutePath, password, p, para.index, text, out.absolutePath)
                        } catch (e: Throwable) {
                            out.delete()
                            throw e
                        }
                    }
                    versions.add(out)
                    fontNote = if (font.isNotEmpty()) AppText.get(R.string.edit_text_substitute_font, font) else null
                    clearSelection()
                } catch (e: CancellationException) {
                    out.delete()
                    throw e
                } catch (e: Throwable) {
                    actionError = reportError("EditText", e)
                } finally {
                    busy = false
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { goTo((page - 1).coerceAtLeast(0)) }, enabled = page > 0 && !busy) {
                    Text(stringResource(R.string.action_previous))
                }
                Text(stringResource(R.string.page_x_of_y, page + 1, pageCount), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { goTo((page + 1).coerceAtMost(pageCount - 1)) }, enabled = page < pageCount - 1 && !busy) {
                    Text(stringResource(R.string.action_next))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    pluralStringResource(R.plurals.edit_text_edited, versions.size, versions.size),
                    modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium
                )
                OutlinedButton(onClick = ::undo, enabled = versions.isNotEmpty() && !busy) { Text(stringResource(R.string.action_undo)) }
            }
            fontNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary) }
            actionError?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (src != null) PagePreview(src, password, size)
        }

        val para = selected
        if (para != null && src != null) EditDialog(src, password, para, busy, onApply = { apply(para, draft) })
    }

    @Composable
    private fun PagePreview(src: File, password: String?, pageSize: PdfPageSize) {
        val path = src.absolutePath
        val p = page
        var preview by remember(path, p) { mutableStateOf<Bitmap?>(null) }
        var paragraphs by remember(path, p) { mutableStateOf<List<TextParagraph>?>(null) }
        var loadError by remember(path, p) { mutableStateOf<String?>(null) }
        LaunchedEffect(path, p, password) {
            try {
                val (bmp, list) = withContext(Dispatchers.IO) {
                    val h = PdfCraftBridge.open(path, password)
                    val bmp = try {
                        PdfCraftBridge.renderPage(h, p, (900f / pageSize.widthPt).coerceIn(0.5f, 3f))
                    } finally {
                        PdfCraftBridge.close(h)
                    }
                    bmp to PdfCraftBridge.textParagraphs(path, password, p)
                }
                preview = bmp
                paragraphs = list
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                loadError = reportError("EditText", e)
            }
        }

        loadError?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            return
        }
        val bmp = preview
        val list = paragraphs
        if (bmp == null || list == null) {
            CircularProgressIndicator()
            return
        }
        val hint = when {
            list.isEmpty() -> R.string.edit_text_no_paragraphs
            else -> R.string.edit_text_tap_hint
        }
        Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (list.any { it.invisible }) {
            Text(stringResource(R.string.edit_text_invisible_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val boxColor = MaterialTheme.colorScheme.primary
        val hiddenColor = MaterialTheme.colorScheme.tertiary
        val sel = selected
        Box(
            Modifier.fillMaxWidth().aspectRatio(bmp.width.toFloat() / bmp.height)
                .border(1.dp, MaterialTheme.colorScheme.outline)
                .pointerInput(list, busy) {
                    detectTapGestures { pos ->
                        if (busy || size.width <= 0 || size.height <= 0) return@detectTapGestures
                        val hit = paragraphAt(list, pos.x / size.width, pos.y / size.height) ?: return@detectTapGestures
                        selected = hit
                        draft = hit.text
                        actionError = null
                    }
                }
        ) {
            Image(
                bmp.asImageBitmap(), contentDescription = stringResource(R.string.preview_cd),
                contentScale = ContentScale.FillBounds, modifier = Modifier.matchParentSize()
            )
            Canvas(Modifier.matchParentSize()) {
                val stroke = 1.5.dp.toPx()
                val dashed = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
                for (para in list) {
                    val topLeft = Offset(para.left * this.size.width, para.top * this.size.height)
                    val boxSize = Size((para.right - para.left) * this.size.width, (para.bottom - para.top) * this.size.height)
                    val color = if (para.invisible) hiddenColor else boxColor
                    if (sel?.index == para.index) drawRect(color.copy(alpha = 0.2f), topLeft, boxSize)
                    drawRect(color, topLeft, boxSize, style = if (para.invisible) dashed else Stroke(stroke))
                }
            }
        }
    }

    @Composable
    private fun EditDialog(src: File, password: String?, para: TextParagraph, busy: Boolean, onApply: () -> Unit) {
        val text = draft
        val canApply = canApplyEdit(para.text, text)
        var fits by remember(para.index, src.absolutePath) { mutableStateOf<Boolean?>(null) }
        LaunchedEffect(text, para.index, src.absolutePath) {
            if (!canApply) {
                fits = null
                return@LaunchedEffect
            }
            delay(FIT_DEBOUNCE_MS)
            fits = try {
                withContext(Dispatchers.IO) { PdfCraftBridge.textFits(src.absolutePath, password, page, para.index, text) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                android.util.Log.w("EditText", "fit check failed: ${e.message}", e)
                null
            }
        }
        AlertDialog(
            onDismissRequest = { if (!busy) clearSelection() },
            title = { Text(stringResource(R.string.edit_text_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { draft = it },
                        label = { Text(stringResource(R.string.edit_text_field_label)) },
                        minLines = 3,
                        maxLines = 10,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (canApply && fits == false) {
                        Text(stringResource(R.string.edit_text_overflow), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                    }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = onApply, enabled = canApply && !busy) { Text(stringResource(R.string.edit_text_apply)) }
            },
            dismissButton = {
                TextButton(onClick = ::clearSelection, enabled = !busy) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    override fun validatePages(): String? = when {
        busy -> AppText.get(R.string.edit_text_wait)
        versions.isEmpty() -> AppText.get(R.string.err_edit_text_first)
        else -> null
    }

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val edited = versions.lastOrNull() ?: userError(AppText.get(R.string.err_edit_text_first))
        val n = versions.size
        val out = ctx.saveOutput(edited, baseName, "editado")
        resultNote = AppText.plural(R.plurals.edit_text_edited, n, n)
        return listOf(out)
    }

    override fun release() {
        dropVersions()
        super.release()
    }
}
