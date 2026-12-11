package com.pdfcraft.mobile.ui.tools

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.util.AppText
import com.pdfcraft.mobile.util.Strings

/*
 * Pure helpers of the Editar tools (option -> engine parameters, units, texts). JVM-testable.
 */

fun mmToPt(mm: Float): Float = mm * 72f / 25.4f

/** Parses a non-negative millimetre value ("12", "7,5", "7.5"); null when empty or invalid. */
fun parseMm(text: String): Float? {
    val v = text.trim().replace(',', '.').toFloatOrNull() ?: return null
    return if (v.isFinite() && v >= 0f) v else null
}

sealed interface MarginsParse {
    /** Margins in points: left, bottom, right, top. */
    data class Ok(val leftBottomRightTop: List<Float>) : MarginsParse
    data class Error(val message: String) : MarginsParse
}

/** Margins in mm typed by the user (empty = 0). [uniform] uses only [all]. */
fun parseCropMargins(
    uniform: Boolean, all: String, left: String, bottom: String, right: String, top: String,
    strings: Strings = AppText
): MarginsParse {
    val texts = if (uniform) listOf(all, all, all, all) else listOf(left, bottom, right, top)
    val names = listOf(R.string.side_adj_left, R.string.side_adj_bottom, R.string.side_adj_right, R.string.side_adj_top)
    val pts = ArrayList<Float>(4)
    for ((i, t) in texts.withIndex()) {
        if (t.isBlank()) { pts += 0f; continue }
        val mm = parseMm(t) ?: return MarginsParse.Error(
            if (uniform) strings.get(R.string.err_crop_margin_all, t) else strings.get(R.string.err_crop_margin_side, strings.get(names[i]), t)
        )
        pts += mmToPt(mm)
    }
    if (pts.all { it == 0f }) return MarginsParse.Error(strings.get(R.string.err_crop_none))
    return MarginsParse.Ok(pts)
}

enum class WatermarkColor(@StringRes val labelRes: Int, val rgb: Int) {
    GRIS(R.string.color_gray, 0x808080),
    ROJO(R.string.color_red, 0xC0392B),
    AZUL(R.string.color_blue, 0x2A5CAA),
    NEGRO(R.string.color_black, 0x000000)
}

enum class NumberPosition(@StringRes val labelRes: Int, val native: Int) {
    ABAJO_CENTRO(R.string.pos_bottom_center, 0),
    ABAJO_DERECHA(R.string.pos_bottom_right, 1),
    ABAJO_IZQUIERDA(R.string.pos_bottom_left, 2),
    ARRIBA_CENTRO(R.string.pos_top_center, 3),
    ARRIBA_DERECHA(R.string.pos_top_right, 4),
    ARRIBA_IZQUIERDA(R.string.pos_top_left, 5)
}

/** Page number formats; [template] uses the engine tokens (`<<1>>` number, `<<n>>` page count). */
enum class NumberFormat(@StringRes val labelRes: Int, @StringRes val templateRes: Int) {
    SIMPLE(R.string.numfmt_simple, R.string.numfmt_simple_template),
    PAGINA_DE(R.string.numfmt_page_of, R.string.numfmt_page_of_template);

    /** The text stamped on the pages, in the shown language. */
    fun template(strings: Strings = AppText): String = strings.get(templateRes)
}

/** [suffix] is the stable file-name suffix of the output (not translated). */
enum class ResizeTarget(@StringRes val labelRes: Int, val suffix: String, val widthPt: Double, val heightPt: Double) {
    A4(R.string.size_a4, "a4", 595.276, 841.89),
    LETTER(R.string.size_letter, "carta", 612.0, 792.0),
    A5(R.string.size_a5, "a5", 419.528, 595.276),
    LEGAL(R.string.size_legal, "legal", 612.0, 1008.0)
}

/** Native orientation code of `resize`: 0 like each source page, 1 vertical, 2 horizontal. */
fun resizeOrientationCode(o: OrientationOption): Int = when (o) {
    OrientationOption.AUTO -> 0
    OrientationOption.VERTICAL -> 1
    OrientationOption.HORIZONTAL -> 2
}

/** Pages for the native call: null means all pages. */
fun nativePages(all: Boolean, rangeText: String, pageCount: Int): Pair<IntArray?, String?> {
    if (all) return null to null
    val sel = pagesForExport(false, rangeText, pageCount)
    return if (sel.error != null) null to sel.error else sel.pages.toIntArray() to null
}

fun flattenNote(count: Int, strings: Strings = AppText): String =
    if (count == 0) strings.get(R.string.note_flatten_none) else strings.plural(R.plurals.note_flattened, count, count)

/** "N pages <verb>": [res] is one of the `note_*` plurals; [args] fill {1}, {2}… after the count. */
fun pagesNote(n: Int, @PluralsRes res: Int, vararg args: Any, strings: Strings = AppText): String =
    strings.plural(res, n, n, *args)
