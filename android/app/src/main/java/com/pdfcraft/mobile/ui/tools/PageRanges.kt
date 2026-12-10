package com.pdfcraft.mobile.ui.tools

/** Result of planning page groups: 0-based page indices per part, or a Spanish error message. */
sealed interface RangeParse {
    data class Ok(val parts: List<List<Int>>) : RangeParse
    data class Error(val message: String) : RangeParse
}

private val RANGE_TOKEN = Regex("^(\\d+)\\s*(?:-\\s*(\\d+))?$")

/**
 * Parses text such as "1-3, 5, 8-10" (1-based, inclusive) into one 0-based page list per range,
 * validating against [pageCount].
 */
fun parsePageRanges(text: String, pageCount: Int): RangeParse {
    val tokens = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return RangeParse.Error("Escribe al menos un rango, por ejemplo 1-3, 5")
    val parts = ArrayList<List<Int>>(tokens.size)
    for (token in tokens) {
        val m = RANGE_TOKEN.matchEntire(token) ?: return RangeParse.Error("\"$token\" no es un rango válido")
        val start = m.groupValues[1].toIntOrNull() ?: return RangeParse.Error("\"$token\" no es un rango válido")
        val endText = m.groupValues[2]
        val end = if (endText.isEmpty()) start else endText.toIntOrNull() ?: return RangeParse.Error("\"$token\" no es un rango válido")
        if (end < start) return RangeParse.Error("El rango \"$start-$end\" está al revés: usa $end-$start")
        for (p in intArrayOf(start, end)) {
            if (p < 1 || p > pageCount) {
                return RangeParse.Error("La página $p no existe: el PDF tiene $pageCount ${if (pageCount == 1) "página" else "páginas"}")
            }
        }
        parts.add((start - 1 until end).toList())
    }
    return RangeParse.Ok(parts)
}

/** Splits [pageCount] pages into consecutive parts of [n] pages (the last may be shorter). */
fun splitEveryN(pageCount: Int, n: Int?): RangeParse {
    if (n == null || n < 1) return RangeParse.Error("Indica cuántas páginas tendrá cada parte (1 o más)")
    if (pageCount < 1) return RangeParse.Error("El PDF no tiene páginas")
    val parts = (0 until pageCount).chunked(n)
    return RangeParse.Ok(parts)
}

/** All pages of all parts, in order (duplicates kept). */
fun flattenPages(parts: List<List<Int>>): List<Int> = parts.flatten()
