package com.pdfcraft.mobile.ui.tools

import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.util.AppText
import com.pdfcraft.mobile.util.Strings

/** Result of planning page groups: 0-based page indices per part, or a user-facing error message. */
sealed interface RangeParse {
    data class Ok(val parts: List<List<Int>>) : RangeParse
    data class Error(val message: String) : RangeParse
}

private val RANGE_TOKEN = Regex("^(\\d+)\\s*(?:-\\s*(\\d+))?$")

/**
 * Parses text such as "1-3, 5, 8-10" (1-based, inclusive) into one 0-based page list per range,
 * validating against [pageCount].
 */
fun parsePageRanges(text: String, pageCount: Int, strings: Strings = AppText): RangeParse {
    val tokens = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return RangeParse.Error(strings.get(R.string.range_empty))
    val parts = ArrayList<List<Int>>(tokens.size)
    for (token in tokens) {
        val m = RANGE_TOKEN.matchEntire(token) ?: return RangeParse.Error(strings.get(R.string.range_invalid, token))
        val start = m.groupValues[1].toIntOrNull() ?: return RangeParse.Error(strings.get(R.string.range_invalid, token))
        val endText = m.groupValues[2]
        val end = if (endText.isEmpty()) start else endText.toIntOrNull() ?: return RangeParse.Error(strings.get(R.string.range_invalid, token))
        if (end < start) return RangeParse.Error(strings.get(R.string.range_reversed, start, end))
        for (p in intArrayOf(start, end)) {
            if (p < 1 || p > pageCount) {
                return RangeParse.Error(strings.plural(R.plurals.err_page_missing, pageCount, p, pageCount))
            }
        }
        parts.add((start - 1 until end).toList())
    }
    return RangeParse.Ok(parts)
}

/** Splits [pageCount] pages into consecutive parts of [n] pages (the last may be shorter). */
fun splitEveryN(pageCount: Int, n: Int?, strings: Strings = AppText): RangeParse {
    if (n == null || n < 1) return RangeParse.Error(strings.get(R.string.split_n_invalid))
    if (pageCount < 1) return RangeParse.Error(strings.get(R.string.pdf_no_pages))
    val parts = (0 until pageCount).chunked(n)
    return RangeParse.Ok(parts)
}

/** All pages of all parts, in order (duplicates kept). */
fun flattenPages(parts: List<List<Int>>): List<Int> = parts.flatten()
