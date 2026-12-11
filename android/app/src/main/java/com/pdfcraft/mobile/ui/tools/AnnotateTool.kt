package com.pdfcraft.mobile.ui.tools

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.annotation.StringRes
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.nativebridge.PdfCraftBridge
import com.pdfcraft.mobile.nativebridge.PdfPageSize
import com.pdfcraft.mobile.util.AppText
import com.pdfcraft.mobile.util.OutputEntry
import com.pdfcraft.mobile.util.userError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

object AnnotateRunner : ToolRunner {
    override val toolId = "annotate"
    override val input = ToolInput.SINGLE_PDF
    override val runLabelRes = R.string.run_annotate
    override fun createSession(): ToolSession = AnnotateSession()
}

private enum class AnnotMode(@StringRes val labelRes: Int) { DRAW(R.string.annot_mode_draw), TEXT(R.string.opt_text), NOTE(R.string.annot_mode_note) }

private enum class PenWidth(@StringRes val labelRes: Int, val pt: Float) { FINO(R.string.pen_thin, 1.5f), MEDIO(R.string.pen_medium, 3f), GRUESO(R.string.pen_thick, 6f) }

private val TEXT_SIZES = listOf(10f to R.string.txt_small, 14f to R.string.txt_normal, 20f to R.string.txt_large, 28f to R.string.txt_huge)

/** Where the user tapped and what they are adding there, while the dialog is open. */
private data class PendingTap(val mode: AnnotMode, val x: Float, val y: Float)

private class AnnotateSession : PdfPageToolSession() {
    private val items = mutableStateListOf<AnnotItem>()
    private var page by mutableIntStateOf(0)
    private var mode by mutableStateOf(AnnotMode.DRAW)
    private var color by mutableStateOf(AnnotColor.NEGRO)
    private var pen by mutableStateOf(PenWidth.MEDIO)
    private var fontSize by mutableStateOf(14f)
    private var tap by mutableStateOf<PendingTap?>(null)
    private var live by mutableStateOf<List<Pair<Float, Float>>>(emptyList())

    override fun onNewDocument(pageCount: Int) {
        page = 0
        items.clear()
        live = emptyList()
    }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.annot_step1), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { page = (page - 1).coerceAtLeast(0) }, enabled = page > 0) { Text(stringResource(R.string.action_previous)) }
                Text(stringResource(R.string.page_x_of_y, page + 1, pageCount), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { page = (page + 1).coerceAtMost(pageCount - 1) }, enabled = page < pageCount - 1) { Text(stringResource(R.string.action_next)) }
            }
            Text(stringResource(R.string.annot_step2), style = MaterialTheme.typography.titleSmall)
            ChoiceChips(AnnotMode.entries.map { it to stringResource(it.labelRes) }, mode) { mode = it }
            ChoiceChips(AnnotColor.entries.map { it to stringResource(it.labelRes) }, color) { color = it }
            when (mode) {
                AnnotMode.DRAW -> ChoiceChips(PenWidth.entries.map { it to stringResource(it.labelRes) }, pen) { pen = it }
                AnnotMode.TEXT -> ChoiceChips(TEXT_SIZES.map { it.first to stringResource(it.second) }, fontSize) { fontSize = it }
                AnnotMode.NOTE -> {}
            }
            Text(
                when (mode) {
                    AnnotMode.DRAW -> stringResource(R.string.annot_hint_draw)
                    AnnotMode.TEXT -> stringResource(R.string.annot_hint_text)
                    AnnotMode.NOTE -> stringResource(R.string.annot_hint_note)
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            PagePreview(handle, sizes.getOrNull(page) ?: PdfPageSize(595f, 842f))
            PendingList()
        }
        tap?.let { TextDialog(it) }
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
        val density = LocalDensity.current
        // Displayed page width in points: converts font sizes to what the preview shows.
        val pagePt = bmp.width / scale
        val gestures = Modifier.pointerInput(mode, color, pen, page) {
            if (mode == AnnotMode.DRAW) {
                detectDragGestures(
                    onDragStart = { live = listOf(pointFraction(it.x, box.width.toFloat()) to pointFraction(it.y, box.height.toFloat())) },
                    onDrag = { change, _ ->
                        change.consume()
                        live = live + (pointFraction(change.position.x, box.width.toFloat()) to pointFraction(change.position.y, box.height.toFloat()))
                    },
                    onDragEnd = { finishStroke(cancelled = false) },
                    onDragCancel = { finishStroke(cancelled = true) }
                )
            } else {
                detectTapGestures { p ->
                    tap = PendingTap(mode, pointFraction(p.x, box.width.toFloat()), pointFraction(p.y, box.height.toFloat()))
                }
            }
        }
        Box(
            Modifier.fillMaxWidth().aspectRatio(bmp.width.toFloat() / bmp.height)
                .border(1.dp, MaterialTheme.colorScheme.outline)
                .onSizeChanged { box = it }
                .then(gestures)
        ) {
            Image(
                bmp.asImageBitmap(), contentDescription = stringResource(R.string.preview_cd), contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxWidth().aspectRatio(bmp.width.toFloat() / bmp.height)
            )
            Canvas(Modifier.fillMaxWidth().aspectRatio(bmp.width.toFloat() / bmp.height)) {
                val k = size.width / pagePt
                fun draw(points: List<Pair<Float, Float>>, argb: Int, widthPt: Float) {
                    if (points.isEmpty()) return
                    val c = Color(argb)
                    val pts = points.map { Offset(it.first * size.width, it.second * size.height) }
                    if (pts.size == 1) {
                        drawCircle(c, widthPt * k / 2f, pts[0])
                        return
                    }
                    val path = Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                    }
                    drawPath(path, c, style = Stroke(widthPt * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                for (it in items) if (it is AnnotItem.Ink && it.page == page) it.strokes.forEach { s -> draw(s, it.color.argb, it.width) }
                draw(live, color.argb, pen.pt)
                for (it in items) if (it is AnnotItem.Note && it.page == page) {
                    val c = Offset(it.x * size.width, it.y * size.height)
                    drawRect(Color(0xFFFFE680), c, androidx.compose.ui.geometry.Size(20f * k * 1.2f, 20f * k * 1.2f))
                    drawRect(Color(it.color.argb), c, androidx.compose.ui.geometry.Size(20f * k * 1.2f, 20f * k * 1.2f), style = Stroke(2f))
                }
            }
            if (box.width > 0) {
                val k = box.width / pagePt
                for (it in items) if (it is AnnotItem.Text && it.page == page) {
                    Text(
                        it.text,
                        color = Color(it.color.argb),
                        fontSize = with(density) { (it.size * k).toSp() },
                        modifier = Modifier
                            .offset { IntOffset((it.left * box.width).roundToInt(), (it.top * box.height).roundToInt()) }
                            .width(with(density) { (it.width * box.width).toDp() })
                            .border(1.dp, Color(it.color.argb).copy(alpha = 0.4f))
                    )
                }
            }
        }
    }

    private fun finishStroke(cancelled: Boolean) {
        val pts = strokeToCommit(live, cancelled)
        live = emptyList()
        // Each stroke is its own annotation, so "Deshacer" removes one stroke at a time; a cancelled drag is discarded.
        if (pts == null) return
        items.add(AnnotItem.Ink(page, color, pen.pt, listOf(pts)))
    }

    @Composable
    private fun PendingList() {
        Text(stringResource(R.string.annot_pending, items.size), style = MaterialTheme.typography.titleSmall)
        if (items.isEmpty()) {
            Text(stringResource(R.string.annot_none_yet), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return
        }
        items.forEachIndexed { i, it ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}. ${describeAnnot(it, AppText)}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            }
        }
        OutlinedButton(onClick = { items.removeAt(items.lastIndex) }) { Text(stringResource(R.string.action_undo)) }
    }

    @Composable
    private fun TextDialog(pending: PendingTap) {
        // Survives the activity recreation of a theme change while the dialog is open.
        var text by rememberSaveable(pending) { mutableStateOf("") }
        val isNote = pending.mode == AnnotMode.NOTE
        AlertDialog(
            onDismissRequest = { tap = null },
            title = { Text(stringResource(if (isNote) R.string.annot_dialog_note_title else R.string.annot_dialog_text_title)) },
            text = {
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    label = { Text(stringResource(if (isNote) R.string.annot_mode_note else R.string.opt_text)) },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                )
            },
            confirmButton = {
                TextButton(
                    enabled = cleanAnnotText(text) != null,
                    onClick = {
                        val clean = cleanAnnotText(text) ?: return@TextButton
                        if (isNote) {
                            items.add(AnnotItem.Note(page, color, pending.x, pending.y, clean))
                        } else {
                            val (left, w) = textBoxPlacement(pending.x)
                            items.add(AnnotItem.Text(page, color, fontSize, left, pending.y, w, clean))
                        }
                        tap = null
                    }
                ) { Text(stringResource(R.string.action_add)) }
            },
            dismissButton = { TextButton(onClick = { tap = null }) { Text(stringResource(R.string.action_cancel)) } }
        )
    }

    override fun validatePages(): String? = if (items.isEmpty()) AppText.get(R.string.err_annot_none) else null

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: userError(AppText.get(R.string.err_read_file))
        val spec = encodeAnnotations(items.toList())
        val n = items.size
        val tmp = ctx.newTempFile("pdf")
        try {
            PdfCraftBridge.annotate(src.absolutePath, inputPassword, spec, tmp.absolutePath)
            resultNote = AppText.plural(R.plurals.annots_added, n, n)
            return listOf(ctx.saveOutput(tmp, baseName, "anotado"))
        } finally {
            tmp.delete()
        }
    }
}
