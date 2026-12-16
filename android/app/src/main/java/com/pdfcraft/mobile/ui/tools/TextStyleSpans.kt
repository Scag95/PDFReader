package com.pdfcraft.mobile.ui.tools

import java.util.Locale
import kotlin.math.roundToInt

/*
 * «Editar texto» style model (S9, S10): what the bridge reports about a paragraph's runs, the page's fonts and
 * colours (rust/pdfcraft-bridge/src/text_edit.rs module doc), and the spans the editor keeps over the draft so a
 * bar choice applies to the selection and to the text typed next. Offsets are UTF-16 code units (Kotlin String
 * indexes), end exclusive, as in the bridge.
 */

/** One run of a paragraph as read by the bridge (`R` line). */
data class TextRun(
    val start: Int,
    val end: Int,
    val font: String,
    val resource: String,
    val size: Float,
    val bold: Boolean,
    val italic: Boolean,
    val color: Int
)

data class StyledParagraph(val paragraph: TextParagraph, val runs: List<TextRun>)

enum class TextFontKind { DOCUMENT, REGISTERED, STANDARD, FILE }

/** A font the editor offers: [id] is what the spec's `font=` takes. [variants]: bold/italic can be chosen. */
data class TextFont(
    val kind: TextFontKind,
    val id: String,
    val label: String,
    val variants: Boolean,
    val bold: Boolean,
    val italic: Boolean
)

/** Reverses the bridge escapes inside a `key=value` list value (`\\`, `\t`, `\n`, `\;`; any other `\x` → x). */
private fun unescapeValue(s: String): String {
    val sb = StringBuilder(s.length)
    var i = 0
    while (i < s.length) {
        val c = s[i]
        if (c == '\\' && i + 1 < s.length) {
            when (val n = s[i + 1]) {
                't' -> sb.append('\t')
                'n' -> sb.append('\n')
                else -> sb.append(n)
            }
            i += 2
            continue
        }
        sb.append(c)
        i++
    }
    return sb.toString()
}

/** Splits `k=v;k=v` at unescaped `;` and unescapes each pair into a map. */
private fun parsePairs(s: String): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    val cur = StringBuilder()
    fun flush() {
        val raw = cur.toString()
        cur.setLength(0)
        val eq = raw.indexOf('=')
        if (eq > 0) out[raw.substring(0, eq).trim()] = unescapeValue(raw.substring(eq + 1))
    }
    var i = 0
    while (i < s.length) {
        val c = s[i]
        if (c == '\\' && i + 1 < s.length) {
            cur.append(c).append(s[i + 1])
            i += 2
            continue
        }
        if (c == ';') flush() else cur.append(c)
        i++
    }
    flush()
    return out
}

/** `RRGGBB` (optionally with `#`) → 0xRRGGBB, or null. */
fun parseHexColor(s: String): Int? {
    val v = s.trim().removePrefix("#")
    if (v.length != 6 || !v.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
    return v.toInt(16)
}

private fun parseFlag(s: String?): Boolean? = when (s) {
    "1" -> true
    "0" -> false
    else -> null
}

/**
 * Parses `nativeTextParagraphsStyled`: per paragraph a `P` line (rect, invisible flag, text) followed by its `R`
 * lines. Every `P` line counts for the paragraph index, so a malformed one keeps the next one's number; runs of a
 * malformed paragraph and malformed runs are skipped.
 */
internal fun parseStyledParagraphs(raw: String): List<StyledParagraph> {
    val out = ArrayList<StyledParagraph>()
    var index = -1
    var current: TextParagraph? = null
    var runs = ArrayList<TextRun>()
    fun close() {
        current?.let { out.add(StyledParagraph(it, runs)) }
        current = null
        runs = ArrayList()
    }
    for (line in raw.split('\n')) {
        val parts = line.split('\t', limit = 3)
        when (parts[0]) {
            "P" -> {
                close()
                index++
                if (parts.size == 3) {
                    current = parseTextParagraphs(parts[1] + "\t" + parts[2]).singleOrNull()?.copy(index = index)
                }
            }
            "R" -> {
                if (current == null || parts.size != 3) continue
                val nums = parts[1].trim().split(' ')
                val start = nums.getOrNull(0)?.toIntOrNull() ?: continue
                val end = nums.getOrNull(1)?.toIntOrNull() ?: continue
                if (nums.size != 2 || start < 0 || end < start) continue
                val kv = parsePairs(parts[2])
                runs.add(
                    TextRun(
                        start, end,
                        font = kv["font"].orEmpty(),
                        resource = kv["res"].orEmpty(),
                        size = kv["size"]?.toFloatOrNull() ?: continue,
                        bold = parseFlag(kv["bold"]) ?: false,
                        italic = parseFlag(kv["italic"]) ?: false,
                        color = kv["color"]?.let(::parseHexColor) ?: 0
                    )
                )
            }
        }
    }
    close()
    return out
}

/** Parses `nativeTextFonts`: `kind TAB id TAB label TAB variants TAB bold TAB italic` per line. */
internal fun parseTextFonts(raw: String): List<TextFont> = raw.split('\n').mapNotNull { line ->
    val p = line.split('\t')
    if (p.size != 6) return@mapNotNull null
    val kind = when (p[0]) {
        "document" -> TextFontKind.DOCUMENT
        "registered" -> TextFontKind.REGISTERED
        "standard" -> TextFontKind.STANDARD
        else -> return@mapNotNull null
    }
    TextFont(
        kind, unescapeParagraphText(p[1]), unescapeParagraphText(p[2]),
        parseFlag(p[3]) ?: return@mapNotNull null,
        parseFlag(p[4]) ?: return@mapNotNull null,
        parseFlag(p[5]) ?: return@mapNotNull null
    )
}

/** Parses `nativeTextColors`: one `RRGGBB` per line. */
internal fun parseTextColors(raw: String): List<Int> = raw.split('\n').mapNotNull { parseHexColor(it) }

/** Escapes a value for a spec `key=value` list. */
internal fun escapeSpecValue(s: String): String =
    s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "").replace(";", "\\;")

/** The standard 14 names whose runs the engine switches to a bold/italic variant by itself. */
private val STANDARD_14 = setOf(
    "Helvetica", "Helvetica-Bold", "Helvetica-Oblique", "Helvetica-BoldOblique",
    "Times-Roman", "Times-Bold", "Times-Italic", "Times-BoldItalic",
    "Courier", "Courier-Bold", "Courier-Oblique", "Courier-BoldOblique"
)

enum class FontFamilyKind { SANS, SERIF, MONO }

/** The on-screen family that best approximates a PDF font name or id. */
fun approxFamily(name: String): FontFamilyKind {
    val n = name.lowercase(Locale.ROOT)
    return when {
        listOf("courier", "mono", "consol", "typewriter", "code").any { it in n } -> FontFamilyKind.MONO
        "sans" in n -> FontFamilyKind.SANS
        listOf("times", "serif", "georgia", "garamond", "roman", "cambria", "minion", "palatino", "baskerville", "book", "caslon")
            .any { it in n } -> FontFamilyKind.SERIF
        else -> FontFamilyKind.SANS
    }
}

enum class StyleKey { FONT, BOLD, ITALIC, UNDERLINE, SIZE, COLOR }

/** How a stretch of the draft looks. [fontId] is a spec `font=` value; [variants]: bold/italic can change. */
data class TextRunStyle(
    val fontId: String,
    val fontLabel: String,
    val variants: Boolean,
    val size: Float,
    val bold: Boolean,
    val italic: Boolean,
    val underline: Boolean,
    val color: Int
)

/** [explicit]: the keys the user chose for this stretch (only those are sent in the spec). */
data class StyledSpan(val start: Int, val end: Int, val style: TextRunStyle, val explicit: Set<StyleKey> = emptySet())

/** A bar choice made with a collapsed selection: applies to the text typed next at [at]. */
data class PendingStyle(val at: Int, val style: TextRunStyle, val explicit: Set<StyleKey>)

/** What a selection looks like; null / false where it is mixed. */
data class SelectionStyle(
    val fontId: String?,
    val fontLabel: String?,
    val variants: Boolean,
    val size: Float?,
    val bold: Boolean,
    val italic: Boolean,
    val underline: Boolean,
    val color: Int?
)

sealed class StyleChange {
    data class Bold(val on: Boolean) : StyleChange()
    data class Italic(val on: Boolean) : StyleChange()
    data class Underline(val on: Boolean) : StyleChange()
    data class SizeStep(val delta: Float) : StyleChange()
    data class Color(val rgb: Int) : StyleChange()
    data class Font(val font: TextFont) : StyleChange()

    /** The changed style and the keys it makes explicit; FONT without variants also un-sets BOLD/ITALIC. */
    internal fun applyTo(style: TextRunStyle, explicit: Set<StyleKey>): Pair<TextRunStyle, Set<StyleKey>> = when (this) {
        is Bold -> style.copy(bold = on) to explicit + StyleKey.BOLD
        is Italic -> style.copy(italic = on) to explicit + StyleKey.ITALIC
        is Underline -> style.copy(underline = on) to explicit + StyleKey.UNDERLINE
        is Color -> style.copy(color = rgb) to explicit + StyleKey.COLOR
        is SizeStep -> {
            var s = ((style.size + delta) * 2f).roundToInt() / 2f
            if (s == style.size) s += delta
            style.copy(size = s.coerceIn(MIN_SIZE, MAX_SIZE)) to explicit + StyleKey.SIZE
        }
        is Font -> if (font.variants) {
            style.copy(fontId = font.id, fontLabel = font.label, variants = true) to explicit + StyleKey.FONT
        } else {
            style.copy(fontId = font.id, fontLabel = font.label, variants = false, bold = font.bold, italic = font.italic) to
                explicit + StyleKey.FONT - StyleKey.BOLD - StyleKey.ITALIC
        }
    }

    companion object {
        const val MIN_SIZE = 1f
        const val MAX_SIZE = 1000f
    }
}

/** An edit of the draft: [deleted] code units at [start] replaced by [inserted] new ones. */
data class TextChange(val start: Int, val deleted: Int, val inserted: Int)

/**
 * The change from [old] to [new]. [caret] (the new collapsed caret) picks the place among repeated characters;
 * the change never starts or ends inside a surrogate pair.
 */
internal fun textChange(old: String, new: String, caret: Int?): TextChange {
    val minLen = minOf(old.length, new.length)
    var pMax = 0
    while (pMax < minLen && old[pMax] == new[pMax]) pMax++
    var sMax = 0
    while (sMax < minLen && old[old.length - 1 - sMax] == new[new.length - 1 - sMax]) sMax++
    val grow = new.length - old.length
    // A pure insertion/deletion ending at the caret, when the texts allow it.
    val at = when {
        caret == null || grow == 0 -> -1
        grow > 0 -> (caret - grow).takeIf { it in 0..pMax && old.length - it <= sMax } ?: -1
        else -> caret.takeIf { it in 0..pMax && new.length - it <= sMax } ?: -1
    }
    var p = if (at >= 0) at else pMax
    var s = if (at >= 0) minLen - at else minOf(sMax, minLen - pMax)
    if (p > 0 && p < old.length && Character.isLowSurrogate(old[p])) p--
    if (p > 0 && p < new.length && Character.isLowSurrogate(new[p])) p--
    while (s > 0 && (s > old.length - p || s > new.length - p)) s--
    if (s > 0 && old.length - s > p && Character.isLowSurrogate(old[old.length - s])) s--
    if (s > 0 && new.length - s > p && Character.isLowSurrogate(new[new.length - s])) s--
    return TextChange(p, old.length - s - p, new.length - s - p)
}

/** The styled spans over [text]: they cover it in order, without gaps. [fallback] styles text typed into nothing. */
class StyleSpans private constructor(val text: String, val spans: List<StyledSpan>, private val fallback: TextRunStyle) {

    companion object {
        private val DEFAULT = TextRunStyle("std:Helvetica", "Helvetica", true, 12f, false, false, false, 0)

        fun of(text: String, spans: List<StyledSpan>): StyleSpans =
            StyleSpans(text, merged(spans), spans.firstOrNull()?.style ?: DEFAULT)

        /** Spans from the bridge runs; existing text is not underlined (the engine cannot read it back). */
        fun fromRuns(text: String, runs: List<TextRun>): StyleSpans {
            val styles = runs.map {
                it to TextRunStyle(
                    fontId = "res:" + it.resource, fontLabel = it.font.ifEmpty { it.resource },
                    variants = it.font in STANDARD_14, size = it.size, bold = it.bold, italic = it.italic,
                    underline = false, color = it.color
                )
            }
            val fallback = styles.firstOrNull()?.second ?: DEFAULT
            if (text.isEmpty()) return StyleSpans(text, emptyList(), fallback)
            val out = ArrayList<StyledSpan>()
            var pos = 0
            var last = fallback
            for ((run, style) in styles.sortedBy { it.first.start }) {
                val start = run.start.coerceIn(pos, text.length)
                val end = run.end.coerceIn(start, text.length)
                if (start > pos) out.add(StyledSpan(pos, start, last))
                if (end > start) out.add(StyledSpan(start, end, style))
                pos = maxOf(pos, end)
                last = style
            }
            if (pos < text.length) out.add(StyledSpan(pos, text.length, last))
            return StyleSpans(text, merged(out), fallback)
        }

        private fun merged(spans: List<StyledSpan>): List<StyledSpan> {
            val out = ArrayList<StyledSpan>()
            for (s in spans) {
                if (s.end <= s.start) continue
                val last = out.lastOrNull()
                if (last != null && last.end == s.start && last.style == s.style && last.explicit == s.explicit) {
                    out[out.lastIndex] = last.copy(end = s.end)
                } else out.add(s)
            }
            return out
        }
    }

    private fun spanAt(i: Int): StyledSpan? = spans.firstOrNull { i >= it.start && i < it.end }

    /** The span typed text at [caret] continues: the one before it, else the first. */
    private fun spanBefore(caret: Int): StyledSpan? = (if (caret > 0) spanAt(caret - 1) else null) ?: spans.firstOrNull()

    /**
     * Follows the draft from [text] to [newText]: deleted text drops out, later spans shift, and inserted text takes
     * [pending] when it is typed at its caret, else the run before it (or after it at the start).
     */
    fun edit(newText: String, caret: Int?, pending: PendingStyle? = null): StyleSpans {
        if (newText == text) return this
        val ch = textChange(text, newText, caret)
        val delEnd = ch.start + ch.deleted
        val before = if (ch.start > 0) spanAt(ch.start - 1) else null
        val after = spanAt(delEnd) ?: spanAt(ch.start)
        val inherit = before ?: after ?: spans.lastOrNull()
        val out = ArrayList<StyledSpan>()
        for (s in spans) {
            if (s.end <= ch.start) out.add(s)
            else if (s.start >= delEnd) out.add(s.copy(start = s.start - ch.deleted, end = s.end - ch.deleted))
            else {
                val keepBefore = ch.start - s.start
                val keepAfter = s.end - delEnd
                val len = keepBefore.coerceAtLeast(0) + keepAfter.coerceAtLeast(0)
                val start = minOf(s.start, ch.start)
                if (len > 0) out.add(s.copy(start = start, end = start + len))
            }
        }
        if (ch.inserted > 0) {
            val (style, explicit) = when {
                pending != null && pending.at == ch.start && ch.deleted == 0 -> pending.style to pending.explicit
                inherit != null -> inherit.style to inherit.explicit
                else -> fallback to emptySet()
            }
            // A span straddling the insertion point is split around it; spans after it shift.
            val straddle = out.indexOfFirst { it.start < ch.start && it.end > ch.start }
            if (straddle >= 0) {
                val s = out[straddle]
                out[straddle] = s.copy(end = ch.start)
                out.add(straddle + 1, s.copy(start = ch.start))
            }
            for (i in out.indices) {
                val s = out[i]
                if (s.start >= ch.start) out[i] = s.copy(start = s.start + ch.inserted, end = s.end + ch.inserted)
            }
            val at = out.indexOfFirst { it.start >= ch.start }.let { if (it < 0) out.size else it }
            out.add(at, StyledSpan(ch.start, ch.start + ch.inserted, style, explicit))
        }
        return StyleSpans(newText, merged(out), inherit?.style ?: fallback)
    }

    /** Applies [change] to `[start, end)`, marking it explicit; an empty range changes nothing. */
    fun apply(start: Int, end: Int, change: StyleChange): StyleSpans {
        val a = start.coerceIn(0, text.length)
        val b = end.coerceIn(a, text.length)
        if (a == b) return this
        val out = ArrayList<StyledSpan>()
        for (s in spans) {
            if (s.end <= a || s.start >= b) {
                out.add(s)
                continue
            }
            if (s.start < a) out.add(s.copy(end = a))
            val (style, explicit) = change.applyTo(s.style, s.explicit)
            out.add(StyledSpan(maxOf(s.start, a), minOf(s.end, b), style, explicit))
            if (s.end > b) out.add(s.copy(start = b))
        }
        return StyleSpans(text, merged(out), fallback)
    }

    /** The pending style for a choice at the collapsed [caret], building on [current] when it is at the same place. */
    fun pendingFor(caret: Int, change: StyleChange, current: PendingStyle?): PendingStyle {
        val (style, explicit) = if (current != null && current.at == caret) current.style to current.explicit
        else spanBefore(caret)?.let { it.style to it.explicit } ?: (fallback to emptySet())
        val (s, e) = change.applyTo(style, explicit)
        return PendingStyle(caret, s, e)
    }

    /** What `[start, end)` looks like; a collapsed selection shows [pending] (when at it) or the run before. */
    fun selectionStyle(start: Int, end: Int, pending: PendingStyle?): SelectionStyle {
        val styles: List<TextRunStyle> = if (start >= end) {
            listOf(if (pending != null && pending.at == start) pending.style else spanBefore(start)?.style ?: fallback)
        } else spans.filter { it.end > start && it.start < end }.map { it.style }.ifEmpty { listOf(fallback) }
        fun <T> same(f: (TextRunStyle) -> T): T? = styles.map(f).distinct().singleOrNull()
        return SelectionStyle(
            fontId = same { it.fontId },
            fontLabel = same { it.fontId }?.let { styles.first().fontLabel },
            variants = styles.all { it.variants },
            size = same { it.size },
            bold = styles.all { it.bold },
            italic = styles.all { it.italic },
            underline = styles.all { it.underline },
            color = same { it.color }
        )
    }

    /** The B/I/U change a tap makes over `[start, end)`: on unless the whole selection already has it. */
    fun toggleFor(key: StyleKey, start: Int, end: Int, pending: PendingStyle?): StyleChange {
        val st = selectionStyle(start, end, pending)
        return when (key) {
            StyleKey.BOLD -> StyleChange.Bold(!st.bold)
            StyleKey.ITALIC -> StyleChange.Italic(!st.italic)
            StyleKey.UNDERLINE -> StyleChange.Underline(!st.underline)
            else -> throw IllegalArgumentException("not a toggle: $key")
        }
    }

    /** The style spec of the explicitly styled stretches (`start end key=value;...` lines), "" when none. */
    fun spec(): String {
        val lines = ArrayList<Triple<Int, Int, String>>()
        for (s in spans) {
            if (s.explicit.isEmpty()) continue
            val keys = keysOf(s)
            val last = lines.lastOrNull()
            if (last != null && last.second == s.start && last.third == keys) {
                lines[lines.lastIndex] = Triple(last.first, s.end, keys)
            } else lines.add(Triple(s.start, s.end, keys))
        }
        return lines.joinToString("\n") { "${it.first} ${it.second} ${it.third}" }
    }

    private fun keysOf(s: StyledSpan): String {
        val st = s.style
        val parts = ArrayList<String>()
        for (k in StyleKey.entries) {
            if (k !in s.explicit) continue
            parts.add(
                when (k) {
                    StyleKey.FONT -> "font=" + escapeSpecValue(st.fontId)
                    StyleKey.BOLD -> "bold=" + (if (st.bold) 1 else 0)
                    StyleKey.ITALIC -> "italic=" + (if (st.italic) 1 else 0)
                    StyleKey.UNDERLINE -> "underline=" + (if (st.underline) 1 else 0)
                    StyleKey.SIZE -> "size=" + formatPt(st.size)
                    StyleKey.COLOR -> "color=" + String.format(Locale.ROOT, "%06X", st.color and 0xFFFFFF)
                }
            )
        }
        return parts.joinToString(";")
    }
}

/** A size in points without trailing zeros, dot decimal (`12`, `12.5`). */
internal fun formatPt(v: Float): String = String.format(Locale.ROOT, "%.2f", v).trimEnd('0').trimEnd('.')

/** Apply is offered for a non-blank draft that changes the text or styles some of it. */
internal fun canApplyEdit(original: String, draft: String, spec: String = ""): Boolean =
    draft.isNotBlank() && (draft != original || spec.isNotEmpty())
