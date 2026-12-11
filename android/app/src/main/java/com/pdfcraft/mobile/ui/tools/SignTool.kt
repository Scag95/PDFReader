package com.pdfcraft.mobile.ui.tools

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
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

/** Pen width in pad pixels, shared by the pad and the exported PNG. */
private const val PEN_PX = 9f

object SignRunner : ToolRunner {
    override val toolId = "sign"
    override val input = ToolInput.SINGLE_PDF
    override val runLabelRes = R.string.tool_sign_name
    override fun createSession(): ToolSession = SignSession()
}

/** Strokes cropped to their bounds on a transparent background; null when nothing is drawn. */
private fun renderSignature(strokes: List<List<Offset>>, argb: Int): Bitmap? {
    val pairs = strokes.map { s -> s.map { it.x to it.y } }
    val b = strokeBounds(pairs, PEN_PX) ?: return null
    val bmp = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = argb; strokeWidth = PEN_PX; style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    for (s in strokes) {
        if (s.isEmpty()) continue
        if (s.size == 1) {
            canvas.drawPoint(s[0].x - b.left, s[0].y - b.top, paint)
            continue
        }
        val p = AndroidPath()
        p.moveTo(s[0].x - b.left, s[0].y - b.top)
        for (i in 1 until s.size) p.lineTo(s[i].x - b.left, s[i].y - b.top)
        canvas.drawPath(p, paint)
    }
    return bmp
}

private class SignSession : PdfPageToolSession() {
    private val strokes = mutableStateListOf<List<Offset>>()
    private var ink by mutableStateOf(InkColor.NEGRO)
    private var page by mutableIntStateOf(0)
    private var rect by mutableStateOf<SignRect?>(null)

    /** Signature bitmap for the placement preview; re-rendered only when a stroke ends, the ink changes or the pad is cleared. */
    private var sigBitmap by mutableStateOf<Bitmap?>(null)

    private fun refreshSignature() {
        sigBitmap = renderSignature(strokes.toList(), ink.argb)
    }

    override fun onNewDocument(pageCount: Int) {
        page = pageCount - 1
        rect = null
    }

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.sign_step1), style = MaterialTheme.typography.titleSmall)
            SignaturePad()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ChoiceChips(InkColor.entries.map { it to stringResource(it.labelRes) }, ink) { ink = it; refreshSignature() }
                OutlinedButton(onClick = { strokes.clear(); rect = null; refreshSignature() }, enabled = strokes.isNotEmpty()) { Text(stringResource(R.string.action_erase)) }
            }
            Text(stringResource(R.string.sign_step2), style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { page = (page - 1).coerceAtLeast(0); rect = null }, enabled = page > 0) { Text(stringResource(R.string.action_previous)) }
                Text(stringResource(R.string.page_x_of_y, page + 1, pageCount), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { page = (page + 1).coerceAtMost(pageCount - 1); rect = null }, enabled = page < pageCount - 1) { Text(stringResource(R.string.action_next)) }
            }
            Text(stringResource(R.string.sign_step3), style = MaterialTheme.typography.titleSmall)
            PagePreview(handle, sizes.getOrNull(page) ?: PdfPageSize(595f, 842f))
        }
    }

    @Composable
    private fun SignaturePad() {
        val shape = MaterialTheme.shapes.medium
        val color = Color(ink.argb)
        Box(
            Modifier.fillMaxWidth().height(180.dp)
                .background(MaterialTheme.colorScheme.surface, shape)
                .border(1.dp, MaterialTheme.colorScheme.outline, shape)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { strokes.add(listOf(it)); rect = null },
                        onDrag = { change, _ ->
                            change.consume()
                            if (strokes.isNotEmpty()) strokes[strokes.lastIndex] = strokes.last() + change.position
                        },
                        onDragEnd = { refreshSignature() },
                        onDragCancel = { refreshSignature() }
                    )
                }
        ) {
            Canvas(Modifier.fillMaxWidth().height(180.dp)) {
                for (s in strokes) {
                    if (s.size == 1) {
                        drawCircle(color, PEN_PX / 2f, s[0])
                        continue
                    }
                    val path = Path().apply {
                        moveTo(s[0].x, s[0].y)
                        for (i in 1 until s.size) lineTo(s[i].x, s[i].y)
                    }
                    drawPath(path, color, style = Stroke(PEN_PX, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
            if (strokes.isEmpty()) {
                Text(
                    stringResource(R.string.sign_here), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center), style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }

    @Composable
    private fun PagePreview(handle: Long, size: PdfPageSize) {
        var preview by remember(handle, page) { mutableStateOf<Bitmap?>(null) }
        LaunchedEffect(handle, page) {
            preview = withContext(Dispatchers.IO) {
                PdfCraftBridge.renderPage(handle, page, (900f / size.widthPt).coerceIn(0.5f, 3f))
            }
        }
        val sig = sigBitmap
        if (sig == null) {
            Text(stringResource(R.string.sign_draw_first), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return
        }
        val bmp = preview
        if (bmp == null) {
            CircularProgressIndicator()
            return
        }
        val aspect = sig.width.toFloat() / sig.height
        val current = rect ?: defaultSignRect(aspect, size.widthPt, size.heightPt).also { rect = it }
        // The aspect ratio may have changed while drawing: keep the width and refit the height.
        val r = resizeSignRect(current, current.width, aspect, size.widthPt, size.heightPt)
        var box by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
        val density = LocalDensity.current
        Box(
            Modifier.fillMaxWidth().aspectRatio(bmp.width.toFloat() / bmp.height)
                .border(1.dp, MaterialTheme.colorScheme.outline)
                .onSizeChanged { box = it }
                .pointerInput(aspect, size) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        if (box.width > 0 && box.height > 0) {
                            val base = rect ?: r
                            rect = scaleSignRect(
                                moveSignRect(base, pan.x / box.width, pan.y / box.height), zoom, aspect, size.widthPt, size.heightPt
                            )
                        }
                    }
                }
        ) {
            Image(bmp.asImageBitmap(), contentDescription = stringResource(R.string.preview_cd), contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxWidth().aspectRatio(bmp.width.toFloat() / bmp.height))
            if (box.width > 0) {
                Image(
                    sig.asImageBitmap(), contentDescription = stringResource(R.string.signature_cd), filterQuality = FilterQuality.Medium,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier
                        .offset { IntOffset((r.left * box.width).roundToInt(), (r.top * box.height).roundToInt()) }
                        .size(
                            with(density) { (r.width * box.width).toDp() },
                            with(density) { (r.height * box.height).toDp() }
                        )
                        .border(1.dp, MaterialTheme.colorScheme.primary)
                )
            }
        }
        Text(stringResource(R.string.sign_drag_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            value = r.width,
            onValueChange = { rect = resizeSignRect(r, it, aspect, size.widthPt, size.heightPt) },
            valueRange = SIGN_MIN_WIDTH..1f
        )
    }

    override fun validatePages(): String? =
        if (strokes.none { it.isNotEmpty() }) AppText.get(R.string.err_sign_first) else null

    override fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry> {
        val src = inputFile ?: userError(AppText.get(R.string.err_read_file))
        val sig = renderSignature(strokes.toList(), ink.argb) ?: userError(AppText.get(R.string.err_sign_first))
        val size = PdfCraftBridge.pageSizes(handle).getOrNull(page) ?: userError(AppText.get(R.string.err_page_n_missing, page + 1))
        val aspect = sig.width.toFloat() / sig.height
        val base = rect ?: defaultSignRect(aspect, size.widthPt, size.heightPt)
        val r = resizeSignRect(base, base.width, aspect, size.widthPt, size.heightPt)
        val png = ctx.newTempFile("png")
        val tmp = ctx.newTempFile("pdf")
        try {
            png.outputStream().use { sig.compress(Bitmap.CompressFormat.PNG, 100, it) }
            PdfCraftBridge.sign(src.absolutePath, inputPassword, png.absolutePath, page, r.left, r.top, r.width, r.height, tmp.absolutePath)
            resultNote = AppText.get(R.string.sign_added, page + 1)
            return listOf(ctx.saveOutput(tmp, baseName, "firmado"))
        } finally {
            png.delete()
            tmp.delete()
        }
    }
}
