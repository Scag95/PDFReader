package com.pdfcraft.mobile.ui.tools

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.TextFormat
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.nativebridge.PdfCraftBridge
import com.pdfcraft.mobile.nativebridge.PdfPageSize
import com.pdfcraft.mobile.util.AppText
import com.pdfcraft.mobile.util.OutputEntry
import com.pdfcraft.mobile.util.PdfFileHelper
import com.pdfcraft.mobile.util.reportError
import com.pdfcraft.mobile.util.userError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.NumberFormat
import kotlin.math.roundToInt

/** Pause after the last keystroke or style choice before checking whether the draft still fits its paragraph box. */
private const val FIT_DEBOUNCE_MS = 400L

private const val PREFS = "edit_text"
private const val PREF_STYLE_HINT_SEEN = "style_hint_seen"

/** The six sober colours of the colour panel (artboard 02) with their names. */
private val PANEL_COLORS = listOf(
    0x1E1B18 to R.string.color_black,
    0x645D56 to R.string.color_gray,
    0x5B5046 to R.string.color_brown,
    0xB3261E to R.string.color_red,
    0x1A3FA0 to R.string.color_blue,
    0x2E6B3F to R.string.color_green
)

/** Always-available families when the bridge's inventory could not be read. */
private val STANDARD_FONTS = listOf("Helvetica", "Times", "Courier").map { TextFont(TextFontKind.STANDARD, "std:$it", it, true, false, false) }

/** Focus ring and caret of the in-place editor: drawn over the white page, so not themed. */
private val EDIT_FOCUS = Color(0xFF1A5FB4)

private val FONT_MIME_TYPES = arrayOf(
    "font/ttf", "font/otf", "font/sfnt", "application/x-font-ttf", "application/x-font-otf",
    "application/font-sfnt", "application/vnd.ms-opentype", "application/octet-stream"
)

object EditTextRunner : ToolRunner {
    override val toolId = "edit_text"
    override val input = ToolInput.SINGLE_PDF
    override val runLabelRes = R.string.action_save
    override fun createSession(): ToolSession = EditTextSession()
}

private fun familyOf(name: String): FontFamily = when (approxFamily(name)) {
    FontFamilyKind.SERIF -> FontFamily.Serif
    FontFamilyKind.MONO -> FontFamily.Monospace
    FontFamilyKind.SANS -> FontFamily.SansSerif
}

private fun rgbColor(rgb: Int): Color = Color(0xFF000000.toInt() or (rgb and 0xFFFFFF))

private fun spanStyleOf(st: TextRunStyle, toSp: (Float) -> TextUnit) = SpanStyle(
    color = rgbColor(st.color),
    fontSize = toSp(st.size),
    fontWeight = if (st.bold) FontWeight.Bold else FontWeight.Normal,
    fontStyle = if (st.italic) FontStyle.Italic else FontStyle.Normal,
    fontFamily = familyOf(st.fontLabel),
    textDecoration = if (st.underline) TextDecoration.Underline else TextDecoration.None
)

/** Draws the draft with its spans (the field's own text carries no styles); offsets are unchanged. */
private class StyleSpansTransformation(private val spans: List<StyledSpan>, private val toSp: (Float) -> TextUnit) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val b = AnnotatedString.Builder(text)
        for (s in spans) {
            val start = s.start.coerceIn(0, text.length)
            val end = s.end.coerceIn(start, text.length)
            if (start < end) b.addStyle(spanStyleOf(s.style, toSp), start, end)
        }
        return TransformedText(b.toAnnotatedString(), OffsetMapping.Identity)
    }
}

/** A page loaded for editing: preview, its render scale (px per pt), paragraphs with runs, fonts and colours. */
private class LoadedPage(
    val bitmap: Bitmap,
    val scale: Float,
    val paragraphs: List<StyledParagraph>,
    val fonts: List<TextFont>,
    val colors: List<Int>
)

/**
 * «Editar texto»: tap a paragraph on the page preview to edit it in place, with a floating format bar beside it
 * (S8-S10). Each applied edit writes a new working copy next to the cached input (a stack, so «Deshacer» drops the
 * last one); saving publishes the latest copy.
 */
private class EditTextSession : PdfPageToolSession() {
    private val versions = mutableStateListOf<File>()

    /** The page each version in [versions] edited (parallel list): pages render from the last version that touched them. */
    private val editedPages = mutableStateListOf<Int>()

    /** The page of the paragraph being edited. */
    private var activePage by mutableIntStateOf(0)

    /** Pan/zoom of the document (viewport px; zoom 1 = the pages fit the width). */
    private var zoom by mutableFloatStateOf(MIN_DOC_ZOOM)
    private var panX by mutableFloatStateOf(0f)
    private var panY by mutableFloatStateOf(0f)

    /** Rendered pages by `page|source` (see [pageSource]); only the pages near the viewport are kept. */
    private val pageCache = mutableStateMapOf<String, LoadedPage>()
    private val pageErrors = mutableStateMapOf<String, String>()
    private var fontMenuOpen by mutableStateOf(false)
    private var colorMenuOpen by mutableStateOf(false)
    private var busy by mutableStateOf(false)
    private var fontNote by mutableStateOf<String?>(null)
    private var actionError by mutableStateOf<String?>(null)

    // In-place editor of the active paragraph.
    private var active by mutableStateOf<StyledParagraph?>(null)
    private var field by mutableStateOf(TextFieldValue(""))
    private var spans by mutableStateOf(StyleSpans.of("", emptyList()))
    private var pending by mutableStateOf<PendingStyle?>(null)
    private var editError by mutableStateOf<String?>(null)

    /** The bar minimised to a round button (comment mg9q97kx); kept while editing, across paragraphs. */
    private var barCollapsed by mutableStateOf(false)

    /** Fonts added from the phone this session (copies in the app cache, `file:` ids). */
    private val addedFonts = mutableStateListOf<TextFont>()

    /** The file every view and edit works on: the last applied version, else the cached input. */
    private val current: File? get() = versions.lastOrNull() ?: cachedInput

    private fun dropVersions() {
        versions.forEach { it.delete() }
        versions.clear()
        editedPages.clear()
        pageCache.clear()
        pageErrors.clear()
    }

    private fun dropFonts() {
        addedFonts.forEach { File(it.id.removePrefix("file:")).delete() }
        addedFonts.clear()
    }

    private fun closeEditor() {
        active = null
        field = TextFieldValue("")
        spans = StyleSpans.of("", emptyList())
        pending = null
        editError = null
        fontMenuOpen = false
        colorMenuOpen = false
    }

    private fun openEditor(p: StyledParagraph, onPage: Int) {
        val text = p.paragraph.text
        activePage = onPage
        active = p
        field = TextFieldValue(text, TextRange(text.length))
        spans = StyleSpans.fromRuns(text, p.runs)
        pending = null
        editError = null
        actionError = null
    }

    override fun onNewDocument(pageCount: Int) {
        dropVersions()
        zoom = MIN_DOC_ZOOM
        panX = 0f
        panY = 0f
        activePage = 0
        closeEditor()
        fontNote = null
        actionError = null
    }

    private fun undo() {
        if (versions.isEmpty()) return
        versions.removeAt(versions.lastIndex).delete()
        editedPages.removeAt(editedPages.lastIndex)
        closeEditor()
        fontNote = null
        actionError = null
    }

    /** Keeps the spans in step with the draft; a caret move away from a pending choice drops it. */
    private fun onFieldChange(new: TextFieldValue) {
        if (busy) return
        val old = field
        if (new.text != old.text) {
            val caret = if (new.selection.collapsed) new.selection.start else null
            spans = spans.edit(new.text, caret, pending)
            pending = null
        } else {
            val p = pending
            if (p != null && !(new.selection.collapsed && new.selection.start == p.at)) pending = null
        }
        field = new
    }

    /** A bar choice: on the selection, or (collapsed) on what is typed next at the caret. */
    private fun choose(change: StyleChange) {
        if (busy) return
        val sel = field.selection
        if (sel.collapsed) pending = spans.pendingFor(sel.start, change, pending)
        else spans = spans.apply(sel.min, sel.max, change)
        editError = null
    }

    /** ✓ or a tap outside: applies the draft (unchanged → just closes; blank → says so and keeps editing). */
    private fun applyEdit(scope: CoroutineScope, then: (() -> Unit)? = null) {
        val para = active ?: return
        val from = current ?: return
        if (busy) return
        val text = field.text
        val spec = spans.spec()
        if (text.isBlank()) {
            editError = AppText.get(R.string.bridge_text_blank)
            return
        }
        if (!canApplyEdit(para.paragraph.text, text, spec)) {
            closeEditor()
            return
        }
        val dir = from.parentFile ?: return
        val out = File(dir, "${System.nanoTime()}_edit.pdf")
        val password = inputPassword
        val p = activePage
        busy = true
        editError = null
        scope.launch {
            var applied = false
            try {
                val font = withContext(Dispatchers.IO) {
                    try {
                        PdfCraftBridge.editTextStyled(from.absolutePath, password, p, para.paragraph.index, text, spec, out.absolutePath)
                    } catch (e: Throwable) {
                        out.delete()
                        throw e
                    }
                }
                versions.add(out)
                editedPages.add(p)
                fontNote = if (font.isNotEmpty()) AppText.get(R.string.edit_text_substitute_font, font) else null
                closeEditor()
                applied = true
            } catch (e: CancellationException) {
                out.delete()
                throw e
            } catch (e: Throwable) {
                editError = reportError("EditText", e)
            } finally {
                busy = false
            }
            if (applied) then?.invoke()
        }
    }

    /**
     * «Añadir fuente del móvil»: copies the picked file to the app cache and checks with the bridge that it can be
     * embedded on this page (open licence, valid TTF/OTF) before offering it; a refusal shows the bridge's message.
     */
    private fun addFont(context: Context, uri: Uri, scope: CoroutineScope) {
        val para = active ?: return
        val from = current ?: return
        if (busy) return
        val text = field.text.ifBlank { para.paragraph.text }
        val sel = field.selection
        val (a, b) = if (text == field.text && !sel.collapsed) sel.min to sel.max
        else 0 to (if (text.length > 1 && Character.isHighSurrogate(text[0])) 2 else 1)
        val password = inputPassword
        val p = activePage
        busy = true
        editError = null
        scope.launch {
            var copy: File? = null
            try {
                val font = withContext(Dispatchers.IO) {
                    val name = PdfFileHelper.getFileName(context, uri)
                    val dir = File(context.cacheDir, "edit_text_fonts").apply { mkdirs() }
                    val f = File(dir, "${System.nanoTime()}_" + name.replace(Regex("[^a-zA-Z0-9._-]"), "_"))
                    copy = f
                    context.contentResolver.openInputStream(uri)?.use { i -> f.outputStream().use { i.copyTo(it) } }
                        ?: userError(AppText.get(R.string.bridge_font_read))
                    val id = "file:" + f.absolutePath
                    PdfCraftBridge.textFitsStyled(from.absolutePath, password, p, para.paragraph.index, text, "$a $b font=${escapeSpecValue(id)}")
                    TextFont(TextFontKind.FILE, id, name.substringBeforeLast('.').ifBlank { name }, false, false, false)
                }
                addedFonts.add(font)
                if (active?.paragraph?.index == para.paragraph.index) choose(StyleChange.Font(font))
            } catch (e: CancellationException) {
                copy?.delete()
                throw e
            } catch (e: Throwable) {
                copy?.delete()
                editError = reportError("EditText", e)
            } finally {
                busy = false
            }
        }
    }

    /** Not used: the whole screen is [FullScreenOptions] (S11). */
    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {}

    override val fullScreenOptions: Boolean get() = true

    /** Where the in-place field of [para] sits on a page of [w] x [h] px, at least [minWidth] wide. */
    private class FieldRect(val left: Float, val top: Float, val width: Float, val boxHeight: Float)

    private fun fieldRect(para: TextParagraph, w: Float, h: Float, minWidth: Float): FieldRect {
        val fieldWidth = maxOf((para.right - para.left) * w, minOf(minWidth, w)).coerceAtMost(w)
        val left = (para.left * w).coerceAtMost(w - fieldWidth).coerceAtLeast(0f)
        return FieldRect(left, para.top * h, fieldWidth, ((para.bottom - para.top) * h).coerceAtLeast(0f))
    }

    private fun pageFile(p: Int): File? {
        val i = pageSource(editedPages, p)
        return if (i >= 0) versions.getOrNull(i) else cachedInput
    }

    private fun pageKey(p: Int) = "$p|${pageSource(editedPages, p)}"

    /** The full-screen editor of artboard 04: one app bar, then every page in a pinch-zoomable continuous scroll. */
    @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
    @Composable
    override fun FullScreenOptions(scope: FullScreenToolScope) {
        val coroutine = rememberCoroutineScope()
        val name = scope.inputs.firstOrNull()?.name.orEmpty()
        val edits = versions.size
        val editing = active != null
        val draftChanged = active?.let { field.text != it.paragraph.text || spans.spec().isNotEmpty() } == true
        var leaveDialog by remember { mutableStateOf(false) }
        fun back() {
            when (editorBack(editing, busy, edits)) {
                EditorBack.DISCARD_DRAFT -> closeEditor()
                EditorBack.IGNORE -> Unit
                EditorBack.CONFIRM_LEAVE -> leaveDialog = true
                EditorBack.LEAVE -> scope.leave()
            }
        }
        BackHandler { back() }
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.tool_edit_text_name), fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(
                            pluralStringResource(R.plurals.edit_text_changes, edits, name, edits),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = ::back) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = ::undo, enabled = edits > 0 && !busy && !editing) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = stringResource(R.string.action_undo))
                    }
                    Button(
                        onClick = { if (draftChanged) applyEdit(coroutine) { scope.run() } else scope.run() },
                        enabled = canSave(busy, edits, draftChanged),
                        modifier = Modifier.padding(end = 8.dp)
                    ) { Text(stringResource(R.string.action_save)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
            DocumentLoader(scope.inputs, Modifier.padding(16.dp)) { _, sizes, count -> Document(sizes, count, scope, coroutine) }
        }
        if (leaveDialog) {
            AlertDialog(
                onDismissRequest = { leaveDialog = false },
                title = { Text(stringResource(R.string.edit_text_leave_title)) },
                text = { Text(stringResource(R.string.edit_text_leave_body)) },
                confirmButton = {
                    TextButton(onClick = { leaveDialog = false; scope.leave() }) { Text(stringResource(R.string.edit_text_leave_discard)) }
                },
                dismissButton = { TextButton(onClick = { leaveDialog = false }) { Text(stringResource(R.string.action_cancel)) } }
            )
        }
    }

    /** Pan/zoom by [pan] and [factor] around [focal] (viewport px), kept over the content. */
    private fun transform(focal: Offset, pan: Offset, factor: Float, viewport: IntSize, contentHeight: Float) {
        val nz = zoomBy(zoom, factor)
        val ratio = nz / zoom
        zoom = nz
        panX = clampTranslation(zoomTranslation(panX, focal.x, ratio) + pan.x, viewport.width.toFloat(), viewport.width.toFloat(), nz)
        panY = clampTranslation(zoomTranslation(panY, focal.y, ratio) + pan.y, viewport.height.toFloat(), contentHeight, nz)
    }

    @Composable
    private fun Document(sizes: List<PdfPageSize>, pageCount: Int, scope: FullScreenToolScope, coroutine: CoroutineScope) {
        val density = LocalDensity.current
        var viewport by remember { mutableStateOf(IntSize.Zero) }
        var barSize by remember { mutableStateOf(IntSize.Zero) }
        var bottomPanel by remember { mutableStateOf(IntSize.Zero) }
        val margin = with(density) { 8.dp.toPx() }
        val gap = with(density) { 12.dp.toPx() }
        val layout = remember(sizes, viewport.width) {
            docLayout(sizes.map { it.widthPt to it.heightPt }, (viewport.width - 2 * margin).coerceAtLeast(1f), gap)
        }
        val contentHeight = layout.total
        val range by remember(layout) {
            derivedStateOf {
                val h = viewport.height.toFloat()
                visiblePages(layout, -panY / zoom, (h - panY) / zoom, h / zoom / 2)
            }
        }
        val slotKey by remember(layout) {
            derivedStateOf {
                centerPage((0 until pageCount).filter { it in range }.map { PageSlot(it, (panY + layout.tops[it] * zoom).toInt(), (layout.heights[it] * zoom).toInt()) }, viewport.height)
            }
        }
        val password = inputPassword
        // Drop pages that scrolled far away or were superseded by a newer version, so memory stays bounded.
        LaunchedEffect(range, editedPages.size) {
            val keep = (maxOf(0, range.first - 1)..minOf(pageCount - 1, range.last + 1)).map { pageKey(it) }.toSet()
            pageCache.keys.filter { it !in keep }.forEach { pageCache.remove(it) }
            pageErrors.keys.filter { it !in keep }.forEach { pageErrors.remove(it) }
        }
        // Keep the paragraph being edited in view (the keyboard shrinks the viewport).
        val ed = active
        LaunchedEffect(ed?.paragraph?.index, activePage, viewport.height) {
            val para = ed?.paragraph ?: return@LaunchedEffect
            if (layout.heights.getOrNull(activePage) == null || viewport.height == 0) return@LaunchedEffect
            val fr = fieldRect(para, layout.width, layout.heights[activePage], 0f)
            val top = panY + (layout.tops[activePage] + fr.top) * zoom
            val bottom = top + fr.boxHeight * zoom
            if (top < 0f || bottom > viewport.height - gap) {
                panY = clampTranslation(panY + viewport.height * 0.2f - top, viewport.height.toFloat(), contentHeight, zoom)
            }
        }
        var flingJob by remember { mutableStateOf<Job?>(null) }
        val centre = slotKey
        val centreLoaded = pageCache[pageKey(centre)]
        val hint = when {
            ed != null -> R.string.edit_text_editing_hint
            centreLoaded != null && centreLoaded.paragraphs.isEmpty() -> R.string.edit_text_no_paragraphs
            centreLoaded != null && centreLoaded.paragraphs.any { it.paragraph.invisible } -> R.string.edit_text_invisible_note
            versions.isEmpty() -> R.string.edit_text_tap_hint
            else -> null
        }

        Box(
            Modifier.fillMaxSize().imePadding().clipToBounds().background(Color(0xFF8F877E))
                .onSizeChanged {
                    viewport = it
                    panX = clampTranslation(panX, it.width.toFloat(), it.width.toFloat(), zoom)
                    panY = clampTranslation(panY, it.height.toFloat(), contentHeight, zoom)
                }
                .pointerInput(layout) {
                    docGestures(
                        onDown = { flingJob?.cancel() },
                        onTransform = { c, pan, f -> transform(c, pan, f, viewport, contentHeight) },
                        onFling = { v ->
                            flingJob = coroutine.launch {
                                var last = Offset.Zero
                                Animatable(Offset.Zero, Offset.VectorConverter).animateDecay(Offset(v.x, v.y), exponentialDecay()) {
                                    transform(Offset.Zero, value - last, 1f, viewport, contentHeight)
                                    last = value
                                }
                            }
                        }
                    )
                }
                .pointerInput(layout, busy) {
                    detectTapGestures { pos ->
                        if (busy) return@detectTapGestures
                        val hit = screenToPage(layout, margin, panX, panY, zoom, pos.x, pos.y)
                        val cur = active
                        if (cur != null) {
                            val r = cur.paragraph
                            if (hit != null && hit.page == activePage && hit.fx in r.left..r.right && hit.fy in r.top..r.bottom) return@detectTapGestures
                            if (field.text != r.text || spans.spec().isNotEmpty()) {
                                applyEdit(coroutine)
                                return@detectTapGestures
                            }
                            closeEditor()
                        }
                        hit ?: return@detectTapGestures
                        val loaded = pageCache[pageKey(hit.page)] ?: return@detectTapGestures
                        val found = paragraphAt(loaded.paragraphs.map { it.paragraph }, hit.fx, hit.fy) ?: return@detectTapGestures
                        openEditor(loaded.paragraphs.first { it.paragraph.index == found.index }, hit.page)
                    }
                }
        ) {
            if (viewport.width > 0) {
                Box(
                    // Unbounded + TopStart: a plain requiredSize taller than the viewport is centred in it, which shifted the
                    // drawn pages up by (content - viewport) / 2 while hit testing and the bar assumed the top-left origin.
                    Modifier.wrapContentSize(Alignment.TopStart, unbounded = true)
                        .requiredSize(with(density) { viewport.width.toDp() }, with(density) { contentHeight.toDp() })
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0f, 0f)
                            scaleX = zoom
                            scaleY = zoom
                            translationX = panX
                            translationY = panY
                        }
                ) {
                    for (i in range) PageView(i, layout, margin, password)
                }
                val activeLoaded = ed?.let { pageCache[pageKey(activePage)] }
                if (ed != null && activeLoaded != null && layout.heights.getOrNull(activePage) != null) {
                    FormatBar(ed, activeLoaded, viewport, layout, margin, barSize, { barSize = it }, bottomPanel.height.toFloat(), coroutine)
                }
            }
            if (busy && ed == null) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
            if (pageCount > 0) {
                Surface(
                    shape = RoundedCornerShape(10.dp), color = Color(0xBF1E1B18), contentColor = Color.White,
                    modifier = Modifier.align(Alignment.TopEnd).padding(10.dp)
                ) {
                    Text(stringResource(R.string.page_x_of_y, centre + 1, pageCount), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                }
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { bottomPanel = it }.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.End
            ) {
                Surface(shape = RoundedCornerShape(10.dp), color = Color(0xBF1E1B18), contentColor = Color.White) {
                    val z = NumberFormat.getNumberInstance(LocalConfiguration.current.locales[0]).apply { minimumFractionDigits = 1; maximumFractionDigits = 1 }.format(zoom)
                    Text(stringResource(R.string.edit_text_zoom_hint, z), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                }
                val messages = listOfNotNull(scope.error?.let { it to true }, actionError?.let { it to true }, fontNote?.let { it to false }, hint?.let { stringResource(it) to false })
                if (messages.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp), color = Color(0xE01E1B18), contentColor = Color.White,
                        modifier = Modifier.fillMaxWidth().clickable { scope.dismissError(); actionError = null }
                    ) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            for ((text, isError) in messages) {
                                Text(text, style = MaterialTheme.typography.bodySmall, color = if (isError) Color(0xFFFFB4AB) else Color.White)
                            }
                        }
                    }
                }
            }
        }
    }

    /** Pinch zoom and drag (with fling) without consuming taps: moves are consumed only once past the touch slop. */
    private suspend fun PointerInputScope.docGestures(
        onDown: () -> Unit,
        onTransform: (centroid: Offset, pan: Offset, zoom: Float) -> Unit,
        onFling: (Velocity) -> Unit
    ) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            onDown()
            var pastSlop = false
            var zoomAcc = 1f
            var panAcc = Offset.Zero
            val tracker = VelocityTracker()
            val slop = viewConfiguration.touchSlop
            var event: androidx.compose.ui.input.pointer.PointerEvent
            do {
                event = awaitPointerEvent()
                val cancelled = event.changes.any { it.isConsumed }
                if (!cancelled) {
                    val zoomChange = event.calculateZoom()
                    val pan = event.calculatePan()
                    if (!pastSlop) {
                        zoomAcc *= zoomChange
                        panAcc += pan
                        val zoomMotion = kotlin.math.abs(1 - zoomAcc) * event.calculateCentroidSize(useCurrent = false)
                        if (zoomMotion > slop || panAcc.getDistance() > slop) pastSlop = true
                    }
                    if (pastSlop) {
                        val centroid = event.calculateCentroid(useCurrent = true)
                        if (centroid != Offset.Unspecified) {
                            onTransform(centroid, pan, zoomChange)
                            event.changes.firstOrNull()?.let { tracker.addPosition(it.uptimeMillis, centroid) }
                        }
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                }
            } while (!cancelled && event.changes.any { it.pressed })
            if (pastSlop && event.changes.size <= 1) {
                val v = tracker.calculateVelocity()
                if (kotlin.math.abs(v.x) + kotlin.math.abs(v.y) > 200f) onFling(v)
            }
        }
    }

    /** One page of the column: placeholder until it renders, then the bitmap with its paragraph boxes and the in-place field. */
    @Composable
    private fun PageView(i: Int, layout: DocLayout, margin: Float, password: String?) {
        val density = LocalDensity.current
        val src = pageFile(i) ?: return
        val key = pageKey(i)
        val path = src.absolutePath
        LaunchedEffect(key) {
            if (pageCache[key] != null) return@LaunchedEffect
            try {
                pageCache[key] = withContext(Dispatchers.IO) { loadPage(path, password, i) }
                pageErrors.remove(key)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                pageErrors[key] = reportError("EditText", e)
            }
        }
        val h = layout.heights[i]
        val boxColor = MaterialTheme.colorScheme.primary
        val hiddenColor = MaterialTheme.colorScheme.tertiary
        val lp = pageCache[key]
        val ed = active
        Box(
            Modifier.offset { IntOffset(margin.roundToInt(), layout.tops[i].roundToInt()) }
                .requiredSize(with(density) { layout.width.toDp() }, with(density) { h.toDp() })
                .background(Color.White)
        ) {
            if (lp == null) {
                val err = pageErrors[key]
                if (err != null) Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
                else CircularProgressIndicator(Modifier.align(Alignment.Center))
                return@Box
            }
            Image(
                lp.bitmap.asImageBitmap(), contentDescription = stringResource(R.string.preview_cd),
                contentScale = ContentScale.FillBounds, modifier = Modifier.matchParentSize()
            )
            Canvas(Modifier.matchParentSize()) {
                val dashed = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
                val pad = 2.dp.toPx()
                for (sp in lp.paragraphs) {
                    val para = sp.paragraph
                    if (ed != null && activePage == i && ed.paragraph.index == para.index) continue
                    val topLeft = Offset(para.left * this.size.width - pad, para.top * this.size.height - pad)
                    val boxSize2 = Size((para.right - para.left) * this.size.width + 2 * pad, (para.bottom - para.top) * this.size.height + 2 * pad)
                    val color = if (para.invisible) hiddenColor else boxColor
                    if (para.invisible) drawRect(color.copy(alpha = 0.12f), topLeft, boxSize2)
                    drawRect(color.copy(alpha = 0.7f), topLeft, boxSize2, style = dashed)
                }
            }
            if (ed != null && activePage == i) {
                key(i, ed.paragraph.index) { EditorField(ed, lp, layout.width, h, src, password) }
            }
        }
    }

    private fun loadPage(path: String, password: String?, p: Int): LoadedPage {
        val h = PdfCraftBridge.open(path, password)
        var scale = 1f
        val rendered = try {
            val size = PdfCraftBridge.pageSizes(h).getOrNull(p) ?: PdfPageSize(595f, 842f)
            scale = (1400f / size.widthPt).coerceIn(0.5f, 3f)
            PdfCraftBridge.renderPage(h, p, scale)
        } finally {
            PdfCraftBridge.close(h)
        }
        val bmp = rendered ?: userError(AppText.get(R.string.err_render))
        val list = PdfCraftBridge.textParagraphsStyled(path, password, p)
        // The font list and colours only enrich the menus: a failure leaves the defaults.
        val fonts = try {
            PdfCraftBridge.textFonts(path, password, p)
        } catch (e: Exception) {
            android.util.Log.w("EditText", "font list failed: ${e.message}", e)
            emptyList()
        }
        val colors = try {
            PdfCraftBridge.textColors(path, password, p)
        } catch (e: Exception) {
            android.util.Log.w("EditText", "colour list failed: ${e.message}", e)
            emptyList()
        }
        return LoadedPage(bmp, scale, list, fonts, colors)
    }

    /** The in-place text field on the page (inside the zoomed layer), with its messages below. */
    @Composable
    private fun EditorField(ed: StyledParagraph, loaded: LoadedPage, w: Float, h: Float, src: File, password: String?) {
        val density = LocalDensity.current
        val context = LocalContext.current
        val para = ed.paragraph
        // Page px per PDF point: the bitmap is the displayed page at `scale` px per pt.
        val pxPerPt = w / (loaded.bitmap.width / loaded.scale)
        val toSp: (Float) -> TextUnit = { pt -> with(density) { (pt * pxPerPt).toSp() } }
        val fr = fieldRect(para, w, h, with(density) { 120.dp.toPx() })
        val page = activePage

        val focus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(para.index, fontMenuOpen, colorMenuOpen) {
            if (!fontMenuOpen && !colorMenuOpen) {
                runCatching { focus.requestFocus() }
                keyboard?.show()
            }
        }

        val text = field.text
        val spec = spans.spec()
        var fits by remember(para.index, src.absolutePath) { mutableStateOf<Boolean?>(null) }
        var fitError by remember(para.index, src.absolutePath) { mutableStateOf<String?>(null) }
        val canApply = text.isNotBlank() && canApplyEdit(para.text, text, spec)
        LaunchedEffect(text, spec, para.index, src.absolutePath) {
            if (!canApply) {
                fits = null
                fitError = null
                return@LaunchedEffect
            }
            delay(FIT_DEBOUNCE_MS)
            try {
                fits = withContext(Dispatchers.IO) { PdfCraftBridge.textFitsStyled(src.absolutePath, password, page, para.index, text, spec) }
                fitError = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                fits = null
                fitError = reportError("EditText", e)
            }
        }

        val prefs = remember { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
        var hintSeen by remember { mutableStateOf(prefs.getBoolean(PREF_STYLE_HINT_SEEN, false)) }
        val state = spans.selectionStyle(field.selection.min, field.selection.max, pending)
        val transformation = StyleSpansTransformation(spans.spans, toSp)
        val baseSize = spans.spans.firstOrNull()?.style?.size ?: 12f

        Column(
            Modifier.offset { IntOffset(fr.left.roundToInt(), fr.top.roundToInt()) }
                .width(with(density) { fr.width.toDp() })
        ) {
            BasicTextField(
                value = field,
                onValueChange = ::onFieldChange,
                readOnly = busy,
                textStyle = TextStyle(color = rgbColor(0x1E1B18), fontSize = toSp(baseSize)),
                visualTransformation = transformation,
                cursorBrush = SolidColor(EDIT_FOCUS),
                modifier = Modifier.fillMaxWidth()
                    .heightIn(min = with(density) { fr.boxHeight.toDp() })
                    .background(Color.White)
                    .border(2.dp, EDIT_FOCUS)
                    .focusRequester(focus)
            )
            val messages = busy || editError != null || fitError != null || fits == false || !state.variants || !hintSeen
            if (messages) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shadowElevation = 2.dp,
                    modifier = Modifier.padding(top = 4.dp).widthIn(min = 200.dp)
                ) {
                    Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        (editError ?: fitError)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                        if (fits == false) Text(stringResource(R.string.edit_text_overflow), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                        if (!state.variants) {
                            Text(stringResource(R.string.edit_text_no_variants), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!hintSeen) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.edit_text_style_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                IconButton(onClick = {
                                    hintSeen = true
                                    prefs.edit().putBoolean(PREF_STYLE_HINT_SEEN, true).apply()
                                }) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close)) }
                            }
                        }
                    }
                }
            }
        }
    }

    /** The floating format bar, fixed size in the viewport (not zoomed) and kept beside the active paragraph (S8). */
    @Composable
    private fun FormatBar(
        ed: StyledParagraph,
        loaded: LoadedPage,
        viewport: IntSize,
        layout: DocLayout,
        margin: Float,
        barSize: IntSize,
        onBarSize: (IntSize) -> Unit,
        reservedBottom: Float,
        scope: CoroutineScope
    ) {
        val density = LocalDensity.current
        val para = ed.paragraph
        val minWidth = with(density) { 120.dp.toPx() }
        val gap = with(density) { 6.dp.toPx() }
        var fontMenu by this::fontMenuOpen
        var colorMenu by this::colorMenuOpen
        val state = spans.selectionStyle(field.selection.min, field.selection.max, pending)
        fun spotNow(bw: Float, bh: Float): BarSpot {
            val page = activePage
            val fr = fieldRect(para, layout.width, layout.heights[page], minWidth)
            val (left, top) = pageToScreen(layout, margin, panX, panY, zoom, page, fr.left / layout.width, fr.top / layout.heights[page])
            return floatingBarSpot(viewport.width.toFloat(), barAreaHeight(viewport.height.toFloat(), reservedBottom), left, left + fr.width * zoom, top, bw, bh, gap)
        }
        if (barCollapsed) {
            val side = with(density) { 48.dp.toPx() }
            Surface(
                onClick = { barCollapsed = false },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shadowElevation = 6.dp,
                modifier = Modifier.offset { spotNow(side, side).let { IntOffset(it.x.roundToInt(), it.y.roundToInt()) } }.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.TextFormat, contentDescription = stringResource(R.string.edit_text_expand))
                }
            }
            return
        }
        val barLabel = stringResource(R.string.edit_text_bar_label)
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 6.dp,
            modifier = Modifier.offset { spotNow(barSize.width.toFloat(), barSize.height.toFloat()).let { IntOffset(it.x.roundToInt(), it.y.roundToInt()) } }
                .onSizeChanged(onBarSize)
                .semantics { isTraversalGroup = true; contentDescription = barLabel }
        ) {
            Column(Modifier.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                BarButton(stringResource(R.string.edit_text_minimize), onClick = { barCollapsed = true }, height = 32.dp) {
                    Icon(Icons.Filled.UnfoldLess, contentDescription = null)
                }
                Box {
                    val label = state.fontLabel
                    BarButton(stringResource(R.string.edit_text_font_cd, label ?: "—"), onClick = { fontMenu = true }, enabled = !busy, open = fontMenu) {
                        Text("Aa", fontFamily = familyOf(label ?: ""), style = MaterialTheme.typography.titleMedium)
                    }
                    FontMenu(fontMenu, { fontMenu = false }, state, loaded.fonts, scope)
                }
                BarButton(stringResource(R.string.edit_text_size_up), onClick = { choose(StyleChange.SizeStep(0.5f)) }, enabled = !busy, height = 36.dp) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                }
                val sizeText = state.size?.let { formatSize(it) }
                Box(
                    Modifier.size(44.dp, 28.dp).semantics {
                        contentDescription = sizeText?.let { AppText.get(R.string.edit_text_size_cd, it) } ?: AppText.get(R.string.edit_text_size_mixed)
                    },
                    contentAlignment = Alignment.Center
                ) {
                    Text(sizeText ?: "–", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.clearAndSetSemantics {})
                }
                BarButton(stringResource(R.string.edit_text_size_down), onClick = { choose(StyleChange.SizeStep(-0.5f)) }, enabled = !busy, height = 36.dp) {
                    Icon(Icons.Filled.Remove, contentDescription = null)
                }
                Box {
                    val colorName = state.color?.let { colorName(it) } ?: stringResource(R.string.edit_text_color_mixed)
                    BarButton(stringResource(R.string.edit_text_color_cd, colorName), onClick = { colorMenu = true }, enabled = !busy, open = colorMenu) {
                        ColorDot(state.color, 20.dp)
                    }
                    ColorMenu(colorMenu, { colorMenu = false }, state.color, loaded.colors)
                }
                HorizontalDivider(Modifier.width(28.dp).padding(vertical = 3.dp), color = MaterialTheme.colorScheme.outlineVariant)
                StyleToggle(stringResource(R.string.edit_text_bold), state.bold, enabled = !busy && state.variants, onToggle = {
                    choose(spans.toggleFor(StyleKey.BOLD, field.selection.min, field.selection.max, pending))
                }) { Text("B", fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleMedium) }
                StyleToggle(stringResource(R.string.edit_text_italic), state.italic, enabled = !busy && state.variants, onToggle = {
                    choose(spans.toggleFor(StyleKey.ITALIC, field.selection.min, field.selection.max, pending))
                }) { Text("I", fontStyle = FontStyle.Italic, fontFamily = FontFamily.Serif, style = MaterialTheme.typography.titleMedium) }
                StyleToggle(stringResource(R.string.edit_text_underline), state.underline, enabled = !busy, onToggle = {
                    choose(spans.toggleFor(StyleKey.UNDERLINE, field.selection.min, field.selection.max, pending))
                }) { Text("U", textDecoration = TextDecoration.Underline, style = MaterialTheme.typography.titleMedium) }
                HorizontalDivider(Modifier.width(28.dp).padding(vertical = 3.dp), color = MaterialTheme.colorScheme.outlineVariant)
                BarButton(stringResource(R.string.edit_text_apply_cd), onClick = { applyEdit(scope) }, enabled = !busy, primary = true) {
                    Icon(Icons.Filled.Check, contentDescription = null)
                }
            }
        }
    }

    @Composable
    private fun formatSize(size: Float): String {
        val locale = LocalConfiguration.current.locales[0]
        return NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 }.format(size)
    }

    @Composable
    private fun colorName(rgb: Int): String =
        PANEL_COLORS.firstOrNull { it.first == rgb }?.let { stringResource(it.second) } ?: String.format("#%06X", rgb and 0xFFFFFF)

    @Composable
    private fun FontMenu(expanded: Boolean, onDismiss: () -> Unit, state: SelectionStyle, fonts: List<TextFont>, scope: CoroutineScope) {
        val context = LocalContext.current
        val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) addFont(context, uri, scope)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = onDismiss, modifier = Modifier.widthIn(max = 300.dp)) {
            val document = fonts.filter { it.kind == TextFontKind.DOCUMENT || it.kind == TextFontKind.REGISTERED }
            val standard = fonts.filter { it.kind == TextFontKind.STANDARD }.ifEmpty { STANDARD_FONTS }
            @Composable
            fun group(title: Int, list: List<TextFont>) {
                if (list.isEmpty()) return
                MenuHeader(stringResource(title))
                for (f in list) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                f.label, fontFamily = familyOf(f.label),
                                fontWeight = if (f.bold) FontWeight.Bold else null,
                                fontStyle = if (f.italic) FontStyle.Italic else null
                            )
                        },
                        onClick = {
                            choose(StyleChange.Font(f))
                            onDismiss()
                        },
                        trailingIcon = { if (state.fontId == f.id) Icon(Icons.Filled.Check, contentDescription = null) },
                        modifier = Modifier.semantics { selected = state.fontId == f.id }
                    )
                }
            }
            group(R.string.edit_text_fonts_document, document)
            group(R.string.edit_text_fonts_standard, standard)
            group(R.string.edit_text_fonts_phone, addedFonts.toList())
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.edit_text_font_add), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold) },
                leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                onClick = {
                    onDismiss()
                    pick.launch(FONT_MIME_TYPES)
                }
            )
            Text(
                stringResource(R.string.edit_text_font_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }
    }

    @Composable
    private fun ColorMenu(expanded: Boolean, onDismiss: () -> Unit, current: Int?, document: List<Int>) {
        var showHex by remember { mutableStateOf(false) }
        var hex by remember { mutableStateOf("") }
        fun pickColor(rgb: Int) {
            choose(StyleChange.Color(rgb))
            showHex = false
            onDismiss()
        }
        DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
            MenuHeader(stringResource(R.string.edit_text_color_title))
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((rgb, name) in PANEL_COLORS) Swatch(rgb, stringResource(name), current == rgb) { pickColor(rgb) }
            }
            if (document.isNotEmpty()) {
                MenuHeader(stringResource(R.string.edit_text_fonts_document))
                for (row in document.chunked(6)) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (rgb in row) Swatch(rgb, String.format("#%06X", rgb), current == rgb) { pickColor(rgb) }
                    }
                }
            }
            HorizontalDivider(Modifier.padding(top = 4.dp))
            DropdownMenuItem(
                text = { Text(stringResource(R.string.edit_text_color_other), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold) },
                leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                onClick = { showHex = !showHex }
            )
            if (showHex) {
                val parsed = parseHexColor(hex)
                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ColorDot(parsed, 24.dp)
                    OutlinedTextField(
                        value = hex,
                        onValueChange = { v -> hex = v.filter { it.isLetterOrDigit() || it == '#' }.take(7) },
                        label = { Text(stringResource(R.string.edit_text_color_hex)) },
                        singleLine = true,
                        isError = hex.isNotEmpty() && parsed == null,
                        modifier = Modifier.width(170.dp)
                    )
                    TextButton(onClick = { parsed?.let(::pickColor) }, enabled = parsed != null) { Text(stringResource(R.string.edit_text_color_use)) }
                }
            }
        }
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
        dropFonts()
        super.release()
    }
}

@Composable
private fun MenuHeader(text: String) {
    Text(
        text.uppercase(LocalConfiguration.current.locales[0]),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp).semantics { heading() }
    )
}

/** A 44 dp bar button; [open] marks a button whose menu is showing, [primary] the ✓. */
@Composable
private fun BarButton(
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    height: Dp = 44.dp,
    open: Boolean = false,
    primary: Boolean = false,
    content: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val bg = when {
        primary -> colors.primary
        open -> colors.secondaryContainer
        else -> Color.Transparent
    }
    val fg = when {
        primary -> colors.onPrimary
        open -> colors.onSecondaryContainer
        else -> colors.onSurface
    }
    Box(
        Modifier.size(44.dp, height).clip(RoundedCornerShape(12.dp)).background(bg)
            .semantics { contentDescription = description }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(LocalContentColor provides if (enabled) fg else fg.copy(alpha = 0.38f)) {
            Box(Modifier.clearAndSetSemantics {}) { content() }
        }
    }
}

/** B / I / U: a toggle whose pressed look and state follow the selection. */
@Composable
private fun StyleToggle(description: String, on: Boolean, enabled: Boolean, onToggle: () -> Unit, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val fg = if (on) colors.onPrimary else colors.onSurface
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(if (on) colors.primary else Color.Transparent)
            .semantics { contentDescription = description }
            .toggleable(value = on, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() }),
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(LocalContentColor provides if (enabled) fg else fg.copy(alpha = 0.38f)) {
            Box(Modifier.clearAndSetSemantics {}) { content() }
        }
    }
}

/** A round colour sample; null (mixed or unknown) is drawn empty. */
@Composable
private fun ColorDot(rgb: Int?, size: Dp) {
    Box(
        Modifier.size(size).clip(CircleShape)
            .background(rgb?.let(::rgbColor) ?: Color.Transparent)
            .border(2.dp, Color.White, CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
    )
}

@Composable
private fun Swatch(rgb: Int, name: String, selected: Boolean, onClick: () -> Unit) {
    val ring = MaterialTheme.colorScheme.primary
    Box(
        Modifier.size(36.dp)
            .then(if (selected) Modifier.border(2.dp, ring, CircleShape).padding(4.dp) else Modifier)
            .clip(CircleShape)
            .background(rgbColor(rgb))
            .border(1.dp, Color.Black.copy(alpha = 0.15f), CircleShape)
            .semantics {
                contentDescription = name
                role = Role.RadioButton
                this.selected = selected
            }
            .clickable(onClick = onClick)
    )
}
