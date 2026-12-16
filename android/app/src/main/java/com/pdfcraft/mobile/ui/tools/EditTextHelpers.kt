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
