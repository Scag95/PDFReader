package com.pdfcraft.mobile.ui.tools

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.pdfcraft.mobile.model.PageOrganizeItem
import com.pdfcraft.mobile.nativebridge.PdfCraftBridge
import com.pdfcraft.mobile.nativebridge.PdfPageSize
import com.pdfcraft.mobile.ui.PageThumbnailCard
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.util.AppText
import com.pdfcraft.mobile.util.OutputEntry
import com.pdfcraft.mobile.util.friendlyMessage
import com.pdfcraft.mobile.util.reportError
import com.pdfcraft.mobile.util.userError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Outcome of trying to open a PDF from a local path. */
internal sealed interface OpenResult {
    data class Ok(val handle: Long) : OpenResult
    data class NeedsPassword(val wrongPassword: Boolean) : OpenResult
    data class Failed(val message: String) : OpenResult
}

internal fun tryOpenPdf(path: String, password: String?): OpenResult = try {
    OpenResult.Ok(PdfCraftBridge.open(path, password))
} catch (e: Exception) {
    val msg = e.message.orEmpty()
    if (msg.contains("password", ignoreCase = true) || msg.contains("encrypt", ignoreCase = true)) {
        OpenResult.NeedsPassword(wrongPassword = !password.isNullOrEmpty())
    } else {
        android.util.Log.w("PdfTool", "open failed: $msg", e)
        OpenResult.Failed(friendlyMessage(msg).let { if (it.startsWith(AppText.get(R.string.err_open_simple))) it else AppText.get(R.string.err_open_prefixed, it) })
    }
}

/** Inline password prompt used in the options step of protected PDFs. */
@Composable
internal fun PasswordPrompt(label: String, wrong: Boolean, modifier: Modifier = Modifier, onSubmit: (String) -> Unit) {
    var pwd by remember { mutableStateOf("") }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.pdf_protected), style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(
            value = pwd,
            onValueChange = { pwd = it },
            label = { Text(label) },
            singleLine = true,
            isError = wrong,
            supportingText = if (wrong) ({ Text(stringResource(R.string.password_wrong)) }) else null,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedButton(onClick = { onSubmit(pwd) }, enabled = pwd.isNotEmpty()) { Text(stringResource(R.string.action_open)) }
    }
}

/** Chips for picking one option out of a few. */
@Composable
internal fun <T> ChoiceChips(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            FilterChip(selected = value == selected, onClick = { onSelect(value) }, label = { Text(label) })
        }
    }
}

/** Thumbnail grid of pages in a bounded-height box (safe inside a scrolling column). */
@Composable
internal fun PageGrid(
    handle: Long,
    sizes: List<PdfPageSize>,
    items: List<PageOrganizeItem>,
    selected: Set<Int>,
    onToggle: (Int) -> Unit,
    height: Int = 440
) {
    val cache = remember(handle) { object : LruCache<Int, Bitmap>(48) {} }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 104.dp),
        modifier = Modifier.fillMaxWidth().height(height.dp),
        contentPadding = PaddingValues(4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        itemsIndexed(items, key = { _, it -> it.id }) { pos, item ->
            PageThumbnailCard(
                handle = handle,
                item = item,
                displayNumber = pos + 1,
                pageSize = sizes.getOrElse(item.originalIndex) { PdfPageSize(595f, 842f) },
                selected = item.id in selected,
                thumbCache = cache,
                onToggleSelect = { onToggle(item.id) }
            )
        }
    }
}

@Composable
internal fun SelectAllRow(total: Int, selectedCount: Int, onAll: () -> Unit, onNone: () -> Unit) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text(stringResource(R.string.select_count, selectedCount, total), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 8.dp))
        TextButton(onClick = onAll) { Text(stringResource(R.string.select_all)) }
        TextButton(onClick = onNone) { Text(stringResource(R.string.select_none)) }
    }
}

internal fun identityItems(count: Int, rotation: (Int) -> Int = { 0 }): List<PageOrganizeItem> =
    (0 until count).map { PageOrganizeItem(id = it, originalIndex = it, extraRotationDeg = rotation(it)) }

/**
 * Base for tools that work on one PDF and its pages. It copies the picked file to the cache, opens
 * it (asking for the password when needed), exposes the page count/sizes/handle to [PageOptions],
 * and hands [process] a fresh handle at run time.
 */
internal abstract class PdfPageToolSession : ToolSession {
    private var docKey by mutableStateOf<String?>(null)
    private var cached: File? = null
    private var cachedKey: String? = null
    private var password by mutableStateOf<String?>(null)
    private var passwordWrong by mutableStateOf(false)
    private var needsPassword by mutableStateOf(false)
    private var loadError by mutableStateOf<String?>(null)
    private var handle by mutableLongStateOf(0L)
    private var sizes by mutableStateOf<List<PdfPageSize>>(emptyList())
    protected var pageCount by mutableIntStateOf(0)
        private set

    /** Local cache copy of the picked PDF and its password; valid inside [process]. */
    protected var inputFile: File? = null
        private set
    protected val inputPassword: String? get() = password

    /** Cache copy made while the options are shown (null until the PDF has been copied). */
    protected val cachedInput: File? get() = cached

    override var resultNote: String? by mutableStateOf(null)
        protected set

    /** Called once per newly loaded document (reset selections here). */
    protected abstract fun onNewDocument(pageCount: Int)

    @Composable
    protected abstract fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int)

    /** Returns an error to block running, or null. Only called once a document is loaded. */
    protected abstract fun validatePages(): String?

    protected abstract fun process(ctx: ToolRunContext, handle: Long, pageCount: Int, baseName: String): List<OutputEntry>

    private fun closeHandle() {
        if (handle != 0L) PdfCraftBridge.close(handle)
        handle = 0L
    }

    @Composable
    override fun Options(inputs: List<PickedFile>) {
        DocumentLoader(inputs) { h, s, n -> PageOptions(h, s, n) }
    }

    /**
     * Copies and opens the picked PDF, then shows the password prompt, the load error, a spinner, or [content]
     * once it is open. [statusModifier] places those three states (e.g. padding in a full-screen session).
     */
    @Composable
    protected fun DocumentLoader(
        inputs: List<PickedFile>,
        statusModifier: Modifier = Modifier,
        content: @Composable (handle: Long, sizes: List<PdfPageSize>, pageCount: Int) -> Unit
    ) {
        val context = LocalContext.current
        val file = inputs.firstOrNull() ?: return
        LaunchedEffect(file.uri, password) {
            val key = file.uri.toString()
            val result = withContext(Dispatchers.IO) {
                val local = if (cachedKey == key && cached?.exists() == true) cached!! else {
                    try {
                        cached?.delete()
                        cached = null; cachedKey = null
                        ToolRunContext(context) {}.copyToCache(file).also { cached = it; cachedKey = key }
                    } catch (e: Exception) {
                        return@withContext OpenResult.Failed(reportError("PdfTool", e))
                    }
                }
                val r = tryOpenPdf(local.absolutePath, password)
                if (r is OpenResult.Ok) {
                    val s = PdfCraftBridge.pageSizes(r.handle)
                    Triple(r, s, key)
                } else r
            }
            closeHandle()
            when (result) {
                is Triple<*, *, *> -> {
                    @Suppress("UNCHECKED_CAST")
                    val s = result.second as List<PdfPageSize>
                    handle = (result.first as OpenResult.Ok).handle
                    sizes = s
                    needsPassword = false
                    loadError = null
                    if (docKey != key) {
                        docKey = key
                        pageCount = s.size
                        onNewDocument(s.size)
                    }
                }
                is OpenResult.NeedsPassword -> {
                    needsPassword = true; passwordWrong = result.wrongPassword; loadError = null; docKey = null
                }
                is OpenResult.Failed -> { loadError = result.message; needsPassword = false; docKey = null }
                else -> Unit
            }
        }
        DisposableEffect(Unit) { onDispose { closeHandle() } }

        when {
            needsPassword -> PasswordPrompt(stringResource(R.string.password_for, file.name), passwordWrong, statusModifier) { password = it }
            loadError != null -> Text(loadError!!, color = MaterialTheme.colorScheme.error, modifier = statusModifier)
            handle == 0L -> CircularProgressIndicator(statusModifier)
            else -> content(handle, sizes, pageCount)
        }
    }

    final override fun validate(inputs: List<PickedFile>): String? {
        if (docKey == null || pageCount == 0) return AppText.get(R.string.err_wait_open)
        return validatePages()
    }

    final override suspend fun run(ctx: ToolRunContext, inputs: List<PickedFile>): List<OutputEntry> {
        val file = inputs.first()
        // One copy of the input: reuse the one made while opening the options; only copy if missing,
        // and then remove that extra copy after the run.
        val reused = cached?.takeIf { cachedKey == file.uri.toString() && it.exists() }
        val local = reused ?: ctx.copyToCache(file)
        inputFile = local
        resultNote = null
        val opened = tryOpenPdf(local.absolutePath, password)
        val h = when (opened) {
            is OpenResult.Ok -> opened.handle
            is OpenResult.NeedsPassword -> userError(AppText.get(R.string.err_pdf_locked))
            is OpenResult.Failed -> userError(opened.message)
        }
        try {
            return process(ctx, h, PdfCraftBridge.pageCount(h), file.name)
        } finally {
            PdfCraftBridge.close(h)
            if (reused == null) local.delete()
            inputFile = null
        }
    }

    override fun release() {
        cached?.delete()
        cached = null
        cachedKey = null
    }

    /** Writes [pages] (0-based, in order) with optional [rotations] into a new saved output. */
    protected fun saveParts(
        ctx: ToolRunContext,
        handle: Long,
        baseName: String,
        suffix: String,
        pages: List<Int>,
        rotations: IntArray = IntArray(pages.size)
    ): OutputEntry {
        val tmp = ctx.newTempFile("pdf")
        try {
            PdfCraftBridge.saveReorganized(handle, pages.toIntArray(), rotations, tmp.absolutePath)
            return ctx.saveOutput(tmp, baseName, suffix)
        } finally {
            tmp.delete()
        }
    }
}
