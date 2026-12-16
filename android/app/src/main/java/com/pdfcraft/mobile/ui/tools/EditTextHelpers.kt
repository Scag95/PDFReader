package com.pdfcraft.mobile.ui.tools

/**
 * One paragraph of a page as listed by the bridge (`nativeTextParagraphs`). The rect is in fractions
 * of the page as displayed (origin top-left); [index] is the paragraph number the edit calls take.
 */
data class TextParagraph(
    val index: Int,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val invisible: Boolean,
    val text: String
) {
    val area: Float get() = (right - left).coerceAtLeast(0f) * (bottom - top).coerceAtLeast(0f)
}

/**
 * Parses the bridge's line format: `left top right bottom invisible(0|1)` TAB text, one paragraph per
 * line, text escaped as `\\`, `\t`, `\n`. Malformed lines are skipped, but each paragraph keeps the
 * index of its own line.
 */
internal fun parseTextParagraphs(raw: String): List<TextParagraph> {
    val out = ArrayList<TextParagraph>()
    raw.split('\n').forEachIndexed { i, line ->
        val tab = line.indexOf('\t')
        if (tab < 0) return@forEachIndexed
        val nums = line.substring(0, tab).trim().split(Regex("\\s+"))
        if (nums.size != 5) return@forEachIndexed
        val l = nums[0].toFloatOrNull() ?: return@forEachIndexed
        val t = nums[1].toFloatOrNull() ?: return@forEachIndexed
        val r = nums[2].toFloatOrNull() ?: return@forEachIndexed
        val b = nums[3].toFloatOrNull() ?: return@forEachIndexed
        val invisible = when (nums[4]) {
            "0" -> false
            "1" -> true
            else -> return@forEachIndexed
        }
        out.add(TextParagraph(i, l, t, r, b, invisible, unescapeParagraphText(line.substring(tab + 1))))
    }
    return out
}

/** Reverses the bridge escapes; an unknown escape or a trailing backslash is kept as written. */
internal fun unescapeParagraphText(s: String): String {
    val sb = StringBuilder(s.length)
    var i = 0
    while (i < s.length) {
        val c = s[i]
        if (c == '\\' && i + 1 < s.length) {
            when (s[i + 1]) {
                '\\' -> { sb.append('\\'); i += 2; continue }
                't' -> { sb.append('\t'); i += 2; continue }
                'n' -> { sb.append('\n'); i += 2; continue }
            }
        }
        sb.append(c)
        i++
    }
    return sb.toString()
}

/**
 * The paragraph under a tap at ([x], [y]) (fractions of the displayed page): among the rects padded
 * by [pad] that contain the point, the smallest one; null when none.
 */
internal fun paragraphAt(list: List<TextParagraph>, x: Float, y: Float, pad: Float = 0.01f): TextParagraph? =
    list.filter { x >= it.left - pad && x <= it.right + pad && y >= it.top - pad && y <= it.bottom + pad }
        .minByOrNull { it.area }


/** Where the floating format bar goes, in px of the page preview. */
data class BarSpot(val x: Float, val y: Float)

/**
 * The floating bar beside the active paragraph (`[boxLeft, boxRight]`, top [boxTop]) in a preview of
 * [width] x [height]: on the side with more room ([gap] away; the right on a tie), aligned with the paragraph's
 * top, and always inside the preview (over the paragraph when neither side has room).
 */
internal fun floatingBarSpot(
    width: Float, height: Float, boxLeft: Float, boxRight: Float, boxTop: Float, barWidth: Float, barHeight: Float, gap: Float
): BarSpot {
    val x = if (width - boxRight >= boxLeft) boxRight + gap else boxLeft - gap - barWidth
    return BarSpot(x.coerceIn(0f, maxOf(0f, width - barWidth)), boxTop.coerceIn(0f, maxOf(0f, height - barHeight)))
}

/** Zoom range of the full-screen document (pinch). */
internal const val MIN_DOC_ZOOM = 1f
internal const val MAX_DOC_ZOOM = 3f

/**
 * Which file shows [page]: the index of the last version (in [editedPages], the page each version edited)
 * that changed it, or -1 for the original input. Pages no edit touched keep rendering from the same file,
 * so only edited pages re-render.
 */
internal fun pageSource(editedPages: List<Int>, page: Int): Int = editedPages.lastIndexOf(page)

/** The zoom after a pinch of [factor], kept in [MIN_DOC_ZOOM]..[MAX_DOC_ZOOM]. */
internal fun zoomBy(current: Float, factor: Float): Float = (current * factor).coerceIn(MIN_DOC_ZOOM, MAX_DOC_ZOOM)

/** A visible page of the document list: [offset] from the viewport top and [size], in px. */
data class PageSlot(val index: Int, val offset: Int, val size: Int)

/** The page for the «Pág. X / N» chip: the one at the viewport centre, else the nearest; 0 when nothing is laid out. */
internal fun centerPage(items: List<PageSlot>, viewportHeight: Int): Int {
    val c = viewportHeight / 2
    items.firstOrNull { c >= it.offset && c < it.offset + it.size }?.let { return it.index }
    return items.minByOrNull { minOf(kotlin.math.abs(it.offset - c), kotlin.math.abs(it.offset + it.size - c)) }?.index ?: 0
}

/** What Back does in the full-screen editor. */
internal enum class EditorBack { DISCARD_DRAFT, IGNORE, CONFIRM_LEAVE, LEAVE }

/**
 * Back while a paragraph is open discards its draft; while an edit applies it does nothing; otherwise it leaves
 * the tool, asking first when there are [edits] not saved yet.
 */
internal fun editorBack(editing: Boolean, busy: Boolean, edits: Int): EditorBack = when {
    busy -> EditorBack.IGNORE
    editing -> EditorBack.DISCARD_DRAFT
    edits > 0 -> EditorBack.CONFIRM_LEAVE
    else -> EditorBack.LEAVE
}

/** «Guardar» is enabled with an applied edit or a changed open draft (applied first), never while one applies. */
internal fun canSave(busy: Boolean, edits: Int, draftChanged: Boolean): Boolean = !busy && (edits > 0 || draftChanged)

/** Pages stacked in one column of [width] px (page `i` is `sizes[i]` pt scaled to it), [gap] px around and between them. */
internal class DocLayout(val tops: List<Float>, val heights: List<Float>, val width: Float, val total: Float)

internal fun docLayout(sizes: List<Pair<Float, Float>>, width: Float, gap: Float): DocLayout {
    val tops = ArrayList<Float>(sizes.size)
    val heights = ArrayList<Float>(sizes.size)
    var y = gap
    for ((w, h) in sizes) {
        val ph = if (w > 0f) width * h / w else 0f
        tops.add(y)
        heights.add(ph)
        y += ph + gap
    }
    return DocLayout(tops, heights, width, y)
}

/** A tap landed on [page] at ([fx], [fy]), fractions of the page (top-left origin). */
internal data class PageHit(val page: Int, val fx: Float, val fy: Float)

/** The page under a point of the document column ([x] from the page column's left edge, [y] from the top); null between pages. */
internal fun pageHitAt(layout: DocLayout, x: Float, y: Float): PageHit? {
    if (x < 0f || x > layout.width) return null
    for (i in layout.tops.indices) {
        val top = layout.tops[i]
        val h = layout.heights[i]
        if (y >= top && y <= top + h && h > 0f) return PageHit(i, x / layout.width, (y - top) / h)
    }
    return null
}

/** Pages intersecting the content range [fromY, toY] (document px) widened by [margin]; empty when none. */
internal fun visiblePages(layout: DocLayout, fromY: Float, toY: Float, margin: Float): IntRange {
    val first = layout.tops.indices.firstOrNull { layout.tops[it] + layout.heights[it] >= fromY - margin } ?: return IntRange.EMPTY
    val last = layout.tops.indices.lastOrNull { layout.tops[it] <= toY + margin } ?: return IntRange.EMPTY
    return if (first <= last) first..last else IntRange.EMPTY
}

/** A pan/zoom translation kept so the scaled content ([contentSize] * zoom px) always covers the [viewport]. */
internal fun clampTranslation(t: Float, viewport: Float, contentSize: Float, zoom: Float): Float =
    t.coerceIn(minOf(0f, viewport - contentSize * zoom), 0f)

/** Translation after zooming by [ratio] around [focal] (px in the viewport): the content under it stays put. */
internal fun zoomTranslation(t: Float, focal: Float, ratio: Float): Float = focal - (focal - t) * ratio

/**
 * The one mapping between the screen and the page column, used to draw, hit-test and place the bar: a page point
 * ([fx], [fy] fractions of page [page]) is at `pan + zoom * (margin + x, top + y)` px of the viewport.
 */
internal fun pageToScreen(layout: DocLayout, margin: Float, panX: Float, panY: Float, zoom: Float, page: Int, fx: Float, fy: Float): Pair<Float, Float> =
    Pair(panX + (margin + fx * layout.width) * zoom, panY + (layout.tops[page] + fy * layout.heights[page]) * zoom)

/** The page and page fractions under the viewport point ([x], [y]); null between pages. Inverse of [pageToScreen]. */
internal fun screenToPage(layout: DocLayout, margin: Float, panX: Float, panY: Float, zoom: Float, x: Float, y: Float): PageHit? =
    pageHitAt(layout, (x - panX) / zoom - margin, (y - panY) / zoom)

/** Height of the viewport the floating bar may use: what is left above the bottom message panel of [reserved] px. */
internal fun barAreaHeight(viewportHeight: Float, reserved: Float): Float = maxOf(0f, viewportHeight - reserved)
