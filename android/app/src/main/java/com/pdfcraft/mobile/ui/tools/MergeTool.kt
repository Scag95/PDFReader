package com.pdfcraft.mobile.ui.tools

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.Description
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.nativebridge.PdfCraftBridge
import com.pdfcraft.mobile.util.AppText
import com.pdfcraft.mobile.util.OutputEntry
import com.pdfcraft.mobile.util.friendlyMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object MergeRunner : ToolRunner {
    override val toolId = "merge"
    override val input = ToolInput.MULTIPLE_PDFS
    override val runLabelRes = R.string.run_merge
    override fun createSession(): ToolSession = MergeSession()
}

private data class MergeEntry(
    val file: PickedFile,
    val local: File? = null,
    val pages: Int? = null,
    val password: String? = null,
    val thumb: ImageBitmap? = null,
    val needsPassword: Boolean = false,
    val wrongPassword: Boolean = false,
    val error: String? = null
)

/** 48x64 dp first-page preview; placeholder while loading or while the file is locked / unreadable. */
@Composable
private fun MergeThumb(thumb: ImageBitmap?) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier.size(width = 48.dp, height = 64.dp).clip(shape)
            .background(if (thumb != null) Color.White else MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
        contentAlignment = Alignment.Center
    ) {
        if (thumb != null) {
            Image(thumb, contentDescription = "Vista previa", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(Icons.Default.Description, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
        }
    }
}

private class MergeSession : ToolSession {
    private var sourceInputs: List<PickedFile>? = null
    private var entries by mutableStateOf(listOf<MergeEntry>())

    override val showsInputList: Boolean get() = false

    private fun update(uri: android.net.Uri, f: (MergeEntry) -> MergeEntry) {
        entries = entries.map { if (it.file.uri == uri) f(it) else it }
    }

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
            // Keep state (password, thumbnail, order) of files already in the list; append the new ones.
            val byUri = entries.associateBy { it.file.uri }
            entries = syncEntries(entries.map { it.file }, inputs) { it.uri }.map { byUri[it.uri] ?: MergeEntry(it) }
        }
        // (Re)load page counts for entries that are not resolved yet or got a new password.
        LaunchedEffect(entries.map { Triple(it.file.uri, it.password, it.local == null) }) {
            for (e in entries) {
                if (e.pages != null || e.error != null || (e.needsPassword && e.password == null)) continue
                val result = withContext(Dispatchers.IO) {
                    val local = try {
                        e.local ?: ToolRunContext(context) {}.copyToCache(e.file)
                    } catch (ex: Exception) {
                        return@withContext e.copy(error = friendlyMessage(ex.message))
                    }
                    when (val r = tryOpenPdf(local.absolutePath, e.password)) {
                        is OpenResult.Ok -> {
                            val n = PdfCraftBridge.pageCount(r.handle)
                            val thumb = try {
                                val h = PdfCraftBridge.pageSizes(r.handle).firstOrNull()?.heightPt?.takeIf { it > 0f } ?: 842f
                                PdfCraftBridge.renderPage(r.handle, 0, 256f / h, preview = true)?.asImageBitmap()
                            } catch (_: Throwable) { null }
                            PdfCraftBridge.close(r.handle)
                            e.copy(local = local, pages = n, thumb = thumb, needsPassword = false, wrongPassword = false)
                        }
                        is OpenResult.NeedsPassword -> e.copy(local = local, needsPassword = true, wrongPassword = r.wrongPassword, password = null)
                        is OpenResult.Failed -> e.copy(local = local, error = r.message)
                    }
                }
                update(e.file.uri) { result }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.merge_order, entries.size),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            entries.forEachIndexed { i, e ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            MergeThumb(e.thumb)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text("${i + 1}. ${e.file.name}", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    when {
                                        e.error != null -> e.error
                                        e.needsPassword -> stringResource(R.string.merge_protected)
                                        e.pages != null -> pluralStringResource(R.plurals.pages_count, e.pages, e.pages)
                                        else -> stringResource(R.string.merge_reading)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (e.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { move(i, -1) }, enabled = i > 0) { Icon(Icons.Default.ArrowUpward, stringResource(R.string.move_up)) }
                            IconButton(onClick = { move(i, 1) }, enabled = i < entries.size - 1) { Icon(Icons.Default.ArrowDownward, stringResource(R.string.move_down)) }
                            IconButton(onClick = { entries = entries.filterIndexed { k, _ -> k != i } }) { Icon(Icons.Default.Close, stringResource(R.string.remove)) }
                        }
                        if (e.needsPassword) {
                            PasswordPrompt(stringResource(R.string.merge_password_for, e.file.name), e.wrongPassword) { pwd ->
                                update(e.file.uri) { it.copy(password = pwd) }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun release() { entries.forEach { it.local?.delete() } }

    override fun currentInputs(inputs: List<PickedFile>): List<PickedFile> = entries.map { it.file }

    override fun validate(inputs: List<PickedFile>): String? = when {
        entries.size < 2 -> AppText.get(R.string.err_merge_select)
        entries.any { it.error != null || it.needsPassword || it.pages == null } -> AppText.get(R.string.err_merge_review)
        else -> null
    }

    override suspend fun run(ctx: ToolRunContext, inputs: List<PickedFile>): List<OutputEntry> {
        val list = entries
        val extra = ArrayList<File>()
        val paths = try {
            list.map { (it.local?.takeIf(File::exists) ?: ctx.copyToCache(it.file).also { f -> extra += f }).absolutePath }
        } catch (e: Throwable) {
            extra.forEach { it.delete() }
            throw e
        }
        val tmp = ctx.newTempFile("pdf")
        try {
            PdfCraftBridge.merge(paths, list.map { it.password }, tmp.absolutePath)
            return listOf(ctx.saveOutput(tmp, list.first().file.name, "unido"))
        } finally {
            tmp.delete()
            extra.forEach { it.delete() }
        }
    }
}
