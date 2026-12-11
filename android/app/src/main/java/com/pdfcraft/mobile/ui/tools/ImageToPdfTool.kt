package com.pdfcraft.mobile.ui.tools

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image as ImageGlyph
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.nativebridge.PdfCraftBridge
import com.pdfcraft.mobile.util.OutputEntry
import com.pdfcraft.mobile.util.PdfFileHelper
import com.pdfcraft.mobile.util.AppText
import com.pdfcraft.mobile.util.friendlyError
import com.pdfcraft.mobile.util.userError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object ImageToPdfRunner : ToolRunner {
    override val toolId = "image_to_pdf"
    override val input = ToolInput.IMAGES
    override val runLabelRes = R.string.run_image_to_pdf
    override fun createSession(): ToolSession = ImageToPdfSession()
}

private data class ImageEntry(val file: PickedFile, val thumb: ImageBitmap? = null, val loaded: Boolean = false)

private fun decodeThumb(context: android.content.Context, uri: Uri, target: Int = 160): Bitmap? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= target && bounds.outHeight / (sample * 2) >= target) sample *= 2
    context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    }
} catch (_: Throwable) {
    null
}

private class ImageToPdfSession : ToolSession {
    private var sourceInputs: List<PickedFile>? = null
    private var entries by mutableStateOf(listOf<ImageEntry>())
    private var pageSize by mutableStateOf(PageSizeOption.FIT)
    private var orientation by mutableStateOf(OrientationOption.AUTO)
    private var margin by mutableStateOf(MarginOption.NONE)
    override var resultNote: String? by mutableStateOf(null)
        private set

    override val showsInputList: Boolean get() = false

    // The list the user sees (removed images are gone), so "+" never brings them back.
    override fun currentInputs(inputs: List<PickedFile>): List<PickedFile> = entries.map { it.file }

    private fun move(index: Int, delta: Int) {
        val j = index + delta
        if (index !in entries.indices || j !in entries.indices) return
        entries = entries.toMutableList().also { val e = it.removeAt(index); it.add(j, e) }
    }

    @Composable
    override fun Options(inputs: List<PickedFile>) {
        val context = LocalContext.current
        if (sourceInputs != inputs) {
            sourceInputs = inputs
            val byUri = entries.associateBy { it.file.uri }
            entries = syncEntries(entries.map { it.file }, inputs) { it.uri }.map { byUri[it.uri] ?: ImageEntry(it) }
        }
        LaunchedEffect(entries.map { it.file.uri to it.loaded }) {
            for (e in entries) {
                if (e.loaded) continue
                val thumb = withContext(Dispatchers.IO) { decodeThumb(context, e.file.uri)?.asImageBitmap() }
                entries = entries.map { if (it.file.uri == e.file.uri) it.copy(thumb = thumb, loaded = true) else it }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(pluralStringResource(R.plurals.opt_page_order_images, entries.size, entries.size), style = MaterialTheme.typography.titleSmall)
            entries.forEachIndexed { i, e ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        val shape = RoundedCornerShape(8.dp)
                        Box(
                            Modifier.size(56.dp).clip(shape)
                                .background(if (e.thumb != null) Color.White else MaterialTheme.colorScheme.surfaceContainerHigh)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (e.thumb != null) {
                                Image(e.thumb, "Vista previa", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            } else {
                                Icon(Icons.Filled.ImageGlyph, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${i + 1}. ${e.file.name}", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                PdfFileHelper.formatFileSize(e.file.sizeBytes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { move(i, -1) }, enabled = i > 0) { Icon(Icons.Default.ArrowUpward, stringResource(R.string.move_up)) }
                        IconButton(onClick = { move(i, 1) }, enabled = i < entries.size - 1) { Icon(Icons.Default.ArrowDownward, stringResource(R.string.move_down)) }
                        IconButton(onClick = { entries = entries.filterIndexed { k, _ -> k != i } }) { Icon(Icons.Default.Close, stringResource(R.string.remove)) }
                    }
                }
            }
            Text(stringResource(R.string.opt_page_size), style = MaterialTheme.typography.titleSmall)
            ScrollChips(PageSizeOption.entries.map { it to stringResource(it.labelRes) }, pageSize) { pageSize = it }
            if (pageSize != PageSizeOption.FIT) {
                Text(stringResource(R.string.opt_orientation), style = MaterialTheme.typography.titleSmall)
                ChoiceChips(OrientationOption.entries.map { it to stringResource(it.labelRes) }, orientation) { orientation = it }
            }
            Text(stringResource(R.string.opt_margin), style = MaterialTheme.typography.titleSmall)
            ScrollChips(MarginOption.entries.map { it to stringResource(it.labelRes) }, margin) { margin = it }
        }
    }

    override fun validate(inputs: List<PickedFile>): String? =
        if (entries.isEmpty()) AppText.get(R.string.err_select_image) else null

    override suspend fun run(ctx: ToolRunContext, inputs: List<PickedFile>): List<OutputEntry> {
        resultNote = null
        val list = entries
        val paths = ctx.copyAllToCache(list.map { it.file }) { ctx.reportProgress(it.toFloat() / list.size / 2f) }
        val tmp = ctx.newTempFile("pdf")
        try {
            ctx.reportProgress(null)
            try {
                PdfCraftBridge.imagesToPdf(paths.map { it.absolutePath }, imageLayout(pageSize, orientation, margin), tmp.absolutePath)
            } catch (e: RuntimeException) {
                android.util.Log.w("ImageToPdf", "imagesToPdf failed", e)
                val msg = friendlyError(e)
                userError(if (msg == AppText.get(R.string.err_create_pdf)) msg else msg + ". " + AppText.get(R.string.err_image_formats_hint))
            }
            resultNote = AppText.plural(R.plurals.pages_count, list.size, list.size)
            return listOf(ctx.saveOutput(tmp, list.first().file.name, "imagenes"))
        } finally {
            tmp.delete()
            paths.forEach { it.delete() }
        }
    }
}
