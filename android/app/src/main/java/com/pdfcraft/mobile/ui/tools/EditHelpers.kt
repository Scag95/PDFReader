package com.pdfcraft.mobile.ui.tools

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
fun parseCropMargins(uniform: Boolean, all: String, left: String, bottom: String, right: String, top: String): MarginsParse {
    val texts = if (uniform) listOf(all, all, all, all) else listOf(left, bottom, right, top)
    val names = listOf("izquierdo", "inferior", "derecho", "superior")
    val pts = ArrayList<Float>(4)
    for ((i, t) in texts.withIndex()) {
        if (t.isBlank()) { pts += 0f; continue }
        val mm = parseMm(t) ?: return MarginsParse.Error(
            if (uniform) "El margen \"$t\" no es un número válido (en mm)" else "El margen ${names[i]} \"$t\" no es un número válido (en mm)"
        )
        pts += mmToPt(mm)
    }
    if (pts.all { it == 0f }) return MarginsParse.Error("Indica al menos un margen mayor que 0 mm")
    return MarginsParse.Ok(pts)
}

enum class WatermarkColor(val label: String, val rgb: Int) {
    GRIS("Gris", 0x808080),
    ROJO("Rojo", 0xC0392B),
    AZUL("Azul", 0x2A5CAA),
    NEGRO("Negro", 0x000000)
}

enum class NumberPosition(val label: String, val native: Int) {
    ABAJO_CENTRO("Abajo centro", 0),
    ABAJO_DERECHA("Abajo derecha", 1),
    ABAJO_IZQUIERDA("Abajo izquierda", 2),
    ARRIBA_CENTRO("Arriba centro", 3),
    ARRIBA_DERECHA("Arriba derecha", 4),
    ARRIBA_IZQUIERDA("Arriba izquierda", 5)
}

/** Page number formats; [template] uses the engine tokens (`<<1>>` number, `<<n>>` page count). */
enum class NumberFormat(val label: String, val template: String) {
    SIMPLE("1", "<<1>>"),
    PAGINA_DE("Página 1 de N", "Página <<1>> de <<n>>")
}

enum class ResizeTarget(val label: String, val widthPt: Double, val heightPt: Double) {
    A4("A4", 595.276, 841.89),
    LETTER("Carta", 612.0, 792.0),
    A5("A5", 419.528, 595.276),
    LEGAL("Legal", 612.0, 1008.0)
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

fun flattenNote(count: Int): String = when (count) {
    0 -> "No había anotaciones ni campos que aplanar; el documento queda igual."
    1 -> "1 elemento aplanado"
    else -> "$count elementos aplanados"
}

fun pagesNote(n: Int, verb: String): String = "$n ${if (n == 1) "página" else "páginas"} $verb"
