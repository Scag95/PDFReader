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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.TextFormat
import androidx.compose.material.icons.filled.UnfoldLess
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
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
    private var page by mutableIntStateOf(0)
    private val versions = mutableStateListOf<File>()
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
    }

    private fun openEditor(p: StyledParagraph) {
        val text = p.paragraph.text
        active = p
        field = TextFieldValue(text, TextRange(text.length))
        spans = StyleSpans.fromRuns(text, p.runs)
        pending = null
        editError = null
        actionError = null
    }

    override fun onNewDocument(pageCount: Int) {
        dropVersions()
        page = 0
        closeEditor()
        fontNote = null
        actionError = null
    }

    private fun goTo(p: Int) {
        page = p
        closeEditor()
        actionError = null
    }

    private fun undo() {
        if (versions.isEmpty()) return
        versions.removeAt(versions.lastIndex).delete()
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
    private fun applyEdit(scope: CoroutineScope) {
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
        val p = page
        busy = true
        editError = null
        scope.launch {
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
                fontNote = if (font.isNotEmpty()) AppText.get(R.string.edit_text_substitute_font, font) else null
                closeEditor()
            } catch (e: CancellationException) {
                out.delete()
                throw e
            } catch (e: Throwable) {
                editError = reportError("EditText", e)
            } finally {
                busy = false
            }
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
        val p = page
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

    @Composable
    override fun PageOptions(handle: Long, sizes: List<PdfPageSize>, pageCount: Int) {
        val scope = rememberCoroutineScope()
        val src = current
        val password = inputPassword
        val size = sizes.getOrNull(page) ?: PdfPageSize(595f, 842f)
        val editing = active != null
        BackHandler(enabled = editing && !busy) { closeEditor() }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { goTo((page - 1).coerceAtLeast(0)) }, enabled = page > 0 && !busy && !editing) {
                    Text(stringResource(R.string.action_previous))
                }
                Text(stringResource(R.string.page_x_of_y, page + 1, pageCount), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { goTo((page + 1).coerceAtMost(pageCount - 1)) }, enabled = page < pageCount - 1 && !busy && !editing) {
                    Text(stringResource(R.string.action_next))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    pluralStringResource(R.plurals.edit_text_edited, versions.size, versions.size),
                    modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium
                )
                OutlinedButton(onClick = ::undo, enabled = versions.isNotEmpty() && !busy && !editing) { Text(stringResource(R.string.action_undo)) }
            }
            fontNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary) }
            actionError?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
            if (busy && !editing) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (src != null) PagePreview(src, password, size, scope)
        }
    }

    @Composable
    private fun PagePreview(src: File, password: String?, pageSize: PdfPageSize, scope: CoroutineScope) {
        val path = src.absolutePath
        val p = page
        var loaded by remember(path, p) { mutableStateOf<LoadedPage?>(null) }
        var loadError by remember(path, p) { mutableStateOf<String?>(null) }
        LaunchedEffect(path, p, password) {
            try {
                loaded = withContext(Dispatchers.IO) {
                    val scale = (900f / pageSize.widthPt).coerceIn(0.5f, 3f)
                    val h = PdfCraftBridge.open(path, password)
                    val rendered = try {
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
                    LoadedPage(bmp, scale, list, fonts, colors)
                }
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
        val lp = loaded
        if (lp == null) {
            CircularProgressIndicator()
            return
        }
        val list = lp.paragraphs
        val ed = active
        val hint = when {
            list.isEmpty() -> R.string.edit_text_no_paragraphs
            ed != null -> R.string.edit_text_editing_hint
            else -> R.string.edit_text_tap_hint
        }
        Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (list.any { it.paragraph.invisible }) {
            Text(stringResource(R.string.edit_text_invisible_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val density = LocalDensity.current
        var boxSize by remember { mutableStateOf(IntSize.Zero) }
        var barSize by remember { mutableStateOf(IntSize.Zero) }
        var editorBottom by remember { mutableIntStateOf(0) }
        val boxColor = MaterialTheme.colorScheme.primary
        val hiddenColor = MaterialTheme.colorScheme.tertiary
        // While editing, the preview grows to hold the bar and the field growing below the page.
        val barMin = if (ed != null && !barCollapsed) barSize.height else 0
        val minHeight = if (ed != null) with(density) { maxOf(barMin, editorBottom).toDp() } else 0.dp
        Box(Modifier.fillMaxWidth().heightIn(min = minHeight)) {
            Box(
                Modifier.fillMaxWidth().aspectRatio(lp.bitmap.width.toFloat() / lp.bitmap.height)
                    .border(1.dp, MaterialTheme.colorScheme.outline)
                    .onSizeChanged { boxSize = it }
                    .pointerInput(list, busy, ed) {
                        detectTapGestures { pos ->
                            if (busy || size.width <= 0 || size.height <= 0) return@detectTapGestures
                            val fx = pos.x / size.width
                            val fy = pos.y / size.height
                            val cur = active
                            if (cur != null) {
                                val r = cur.paragraph
                                if (fx in r.left..r.right && fy in r.top..r.bottom) return@detectTapGestures
                                if (field.text != r.text || spans.spec().isNotEmpty()) {
                                    applyEdit(scope)
                                    return@detectTapGestures
                                }
                                // Nothing changed: close, and open the tapped paragraph if there is one.
                                closeEditor()
                            }
                            val hit = paragraphAt(list.map { it.paragraph }, fx, fy) ?: return@detectTapGestures
                            openEditor(list.first { it.paragraph.index == hit.index })
                        }
                    }
            ) {
                Image(
                    lp.bitmap.asImageBitmap(), contentDescription = stringResource(R.string.preview_cd),
                    contentScale = ContentScale.FillBounds, modifier = Modifier.matchParentSize()
                )
                Canvas(Modifier.matchParentSize()) {
                    val stroke = 1.dp.toPx()
                    val dashed = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
                    val pad = 2.dp.toPx()
                    for (sp in list) {
                        val para = sp.paragraph
                        if (ed?.paragraph?.index == para.index) continue
                        val topLeft = Offset(para.left * this.size.width - pad, para.top * this.size.height - pad)
                        val boxSize2 = Size((para.right - para.left) * this.size.width + 2 * pad, (para.bottom - para.top) * this.size.height + 2 * pad)
                        val color = if (para.invisible) hiddenColor else boxColor
                        if (para.invisible) drawRect(color.copy(alpha = 0.12f), topLeft, boxSize2)
                        drawRect(color.copy(alpha = 0.7f), topLeft, boxSize2, style = dashed)
                    }
                }
            }
            if (ed != null && boxSize.width > 0) {
                key(ed.paragraph.index) {
                    Editor(ed, lp, boxSize, barSize, { barSize = it }, { editorBottom = it }, src, password, scope)
                }
            }
        }
    }

    @Composable
    private fun Editor(
        ed: StyledParagraph,
        loaded: LoadedPage,
        boxSize: IntSize,
        barSize: IntSize,
        onBarSize: (IntSize) -> Unit,
        onEditorBottom: (Int) -> Unit,
        src: File,
        password: String?,
        scope: CoroutineScope
    ) {
        val density = LocalDensity.current
        val context = LocalContext.current
        val para = ed.paragraph
        val w = boxSize.width.toFloat()
        val h = boxSize.height.toFloat()
        // Preview px per PDF point: the bitmap is the displayed page at `scale` px per pt.
        val pxPerPt = w / (loaded.bitmap.width / loaded.scale)
        val toSp: (Float) -> TextUnit = { pt -> with(density) { (pt * pxPerPt).toSp() } }
        val minWidth = with(density) { 120.dp.toPx() }.coerceAtMost(w)
        val boxLeft = para.left * w
        val fieldWidth = maxOf((para.right - para.left) * w, minWidth).coerceAtMost(w)
        val fieldLeft = boxLeft.coerceAtMost(w - fieldWidth).coerceAtLeast(0f)
        val fieldTop = para.top * h
        val boxHeight = ((para.bottom - para.top) * h).coerceAtLeast(0f)

        val focus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        var fontMenu by remember { mutableStateOf(false) }
        var colorMenu by remember { mutableStateOf(false) }
        LaunchedEffect(para.index, fontMenu, colorMenu) {
            if (!fontMenu && !colorMenu) {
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
            Modifier.offset { IntOffset(fieldLeft.roundToInt(), fieldTop.roundToInt()) }
                .width(with(density) { fieldWidth.toDp() })
                .onSizeChanged { onEditorBottom(fieldTop.roundToInt() + it.height) }
        ) {
            BasicTextField(
                value = field,
                onValueChange = ::onFieldChange,
                readOnly = busy,
                textStyle = TextStyle(color = rgbColor(0x1E1B18), fontSize = toSp(baseSize)),
                visualTransformation = transformation,
                cursorBrush = SolidColor(EDIT_FOCUS),
                modifier = Modifier.fillMaxWidth()
                    .heightIn(min = with(density) { boxHeight.toDp() })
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

        val gap = with(density) { 6.dp.toPx() }
        val containerHeight = maxOf(h, barSize.height.toFloat())
        if (barCollapsed) {
            val side = with(density) { 48.dp.toPx() }
            val spot = floatingBarSpot(w, containerHeight, fieldLeft, fieldLeft + fieldWidth, fieldTop, side, side, gap)
            Surface(
                onClick = { barCollapsed = false },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shadowElevation = 6.dp,
                modifier = Modifier.offset { IntOffset(spot.x.roundToInt(), spot.y.roundToInt()) }.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.TextFormat, contentDescription = stringResource(R.string.edit_text_expand))
                }
            }
            return
        }
        val spot = floatingBarSpot(w, containerHeight, fieldLeft, fieldLeft + fieldWidth, fieldTop, barSize.width.toFloat(), barSize.height.toFloat(), gap)
        val barLabel = stringResource(R.string.edit_text_bar_label)
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 6.dp,
            modifier = Modifier.offset { IntOffset(spot.x.roundToInt(), spot.y.roundToInt()) }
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
