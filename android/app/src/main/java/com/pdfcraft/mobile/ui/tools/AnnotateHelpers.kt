package com.pdfcraft.mobile.ui.tools

import androidx.annotation.StringRes
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.util.AppText
import com.pdfcraft.mobile.util.Strings
import java.util.Locale

/*
 * Pure helpers of "Anotar": pending annotations and their line encoding for `PdfCraftBridge.annotate`
 * (parsed by rust/pdfcraft-bridge/src/annotate.rs). Positions are fractions of the page as displayed
 * (origin top-left); pages are 0-based.
 */

const val TEXT_BOX_WIDTH = 0.4f

enum class AnnotColor(@StringRes val labelRes: Int, val argb: Int, val hex: String) {
    NEGRO(R.string.color_black, 0xFF000000.toInt(), "000000"),
    AZUL(R.string.color_blue, 0xFF1A3FA0.toInt(), "1a3fa0"),
    ROJO(R.string.color_red, 0xFFD32F2F.toInt(), "d32f2f")
}

sealed interface AnnotItem {
    val page: Int
    val color: AnnotColor

    data class Ink(override val page: Int, override val color: AnnotColor, val width: Float, val strokes: List<List<Pair<Float, Float>>>) : AnnotItem
    data class Text(
        override val page: Int, override val color: AnnotColor, val size: Float,
        val left: Float, val top: Float, val width: Float, val text: String
    ) : AnnotItem
    data class Note(override val page: Int, override val color: AnnotColor, val x: Float, val y: Float, val text: String) : AnnotItem
}

/** Fraction of [extent] at pixel [px], kept inside the page. */
fun pointFraction(px: Float, extent: Float): Float = if (extent <= 0f) 0f else (px / extent).coerceIn(0f, 1f)

/** Left edge and width of a text box dropped at [x] that stays inside the page. */
fun textBoxPlacement(x: Float): Pair<Float, Float> = x.coerceIn(0f, 1f - TEXT_BOX_WIDTH) to TEXT_BOX_WIDTH

/** Trimmed text, or null when nothing is written. */
fun cleanAnnotText(s: String): String? = s.trim().takeIf { it.isNotEmpty() }

private fun fmt(v: Float): String = String.format(Locale.ROOT, "%s", v)

private fun escape(s: String): String = s.replace("\\", "\\\\").replace("\r\n", "\n").replace("\n", "\\n")

/** One line per annotation: `I|page|rrggbb|width|x,y x,y;...`, `T|page|rrggbb|size|left|top|width|text`, `N|page|rrggbb|x|y|text`. */
fun encodeAnnotations(items: List<AnnotItem>): String = items.joinToString("\n") { item ->
    when (item) {
        is AnnotItem.Ink -> "I|${item.page}|${item.color.hex}|${fmt(item.width)}|" +
            item.strokes.joinToString(";") { s -> s.joinToString(" ") { "${fmt(it.first)},${fmt(it.second)}" } }
        is AnnotItem.Text -> "T|${item.page}|${item.color.hex}|${fmt(item.size)}|${fmt(item.left)}|${fmt(item.top)}|${fmt(item.width)}|${escape(item.text)}"
        is AnnotItem.Note -> "N|${item.page}|${item.color.hex}|${fmt(item.x)}|${fmt(item.y)}|${escape(item.text)}"
    }
}

private fun snippet(s: String): String {
    val one = s.replace('\n', ' ')
    return if (one.length > 16) one.take(16).trimEnd() + "…" else one
}

fun describeAnnot(item: AnnotItem, strings: Strings = AppText): String = when (item) {
    is AnnotItem.Ink -> strings.get(R.string.annot_desc_ink, item.page + 1)
    is AnnotItem.Text -> strings.get(R.string.annot_desc_text, snippet(item.text), item.page + 1)
    is AnnotItem.Note -> strings.get(R.string.annot_desc_note, snippet(item.text), item.page + 1)
}

/** Points of a finished freehand stroke to commit as one annotation; null (discard) when cancelled or empty. */
fun strokeToCommit(points: List<Pair<Float, Float>>, cancelled: Boolean): List<Pair<Float, Float>>? =
    if (cancelled || points.isEmpty()) null else points
