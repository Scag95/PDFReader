package com.pdfcraft.mobile.reader

import androidx.annotation.StringRes
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.util.AppText
import com.pdfcraft.mobile.util.Strings
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

// Pure reader logic (no Android types): outline lines, reading modes, bookmarks, content id,
// single-page navigation. The outline itself comes from the engine (pdfcraft-organize).

// ---- outline ----

data class OutlineItem(val depth: Int, val page: Int?, val title: String) {
    val isResolved: Boolean get() = page != null
}

/**
 * Parses the bridge's `depth\tpageIndex\ttitle` lines. `pageIndex` is 0-based or -1 (unresolved);
 * a page outside `0 until pageCount` is treated as unresolved. Malformed lines are skipped.
 */
fun parseOutline(raw: String?, pageCount: Int, strings: Strings = AppText): List<OutlineItem> {
    if (raw.isNullOrEmpty()) return emptyList()
    val out = ArrayList<OutlineItem>()
    for (line in raw.split('\n')) {
        if (line.isBlank()) continue
        val parts = line.split('\t', limit = 3)
        if (parts.size < 3) continue
        val depth = parts[0].trim().toIntOrNull() ?: continue
        val page = parts[1].trim().toIntOrNull() ?: continue
        val title = parts[2].trim().ifEmpty { strings.get(R.string.outline_untitled) }
        out += OutlineItem(depth.coerceAtLeast(0), page.takeIf { it in 0 until pageCount }, title)
    }
    return out
}

// ---- reading modes / layout ----

enum class ReadingMode(@StringRes val labelRes: Int, val backgroundArgb: Long?) {
    NORMAL(R.string.mode_normal, null),
    NIGHT(R.string.mode_night, 0xFF000000),
    SEPIA(R.string.mode_sepia, 0xFFE9DCC3);

    /** 4x5 colour matrix (row-major, Android `ColorMatrix` layout) for the page image, or null. */
    fun colorMatrix(): FloatArray? = when (this) {
        NORMAL -> null
        NIGHT -> floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f
        )
        SEPIA -> floatArrayOf(
            0.393f, 0.769f, 0.189f, 0f, 0f,
            0.349f, 0.686f, 0.168f, 0f, 0f,
            0.272f, 0.534f, 0.131f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
    }

    companion object {
        fun fromName(name: String?): ReadingMode = values().firstOrNull { it.name == name } ?: NORMAL
    }
}

enum class ReaderLayout(@StringRes val labelRes: Int) {
    CONTINUOUS(R.string.layout_continuous),
    SINGLE(R.string.layout_single);

    companion object {
        fun fromName(name: String?): ReaderLayout = values().firstOrNull { it.name == name } ?: CONTINUOUS
    }
}

// ---- bookmarks ----

/** `page` is 0-based; `label` is optional (empty = none). */
data class ReaderBookmark(val page: Int, val label: String = "")

fun hasBookmark(list: List<ReaderBookmark>, page: Int): Boolean = list.any { it.page == page }

/** Adds a bookmark on `page` (kept sorted by page); an existing one on that page is left as is. */
fun addBookmark(list: List<ReaderBookmark>, page: Int, label: String = ""): List<ReaderBookmark> =
    if (hasBookmark(list, page)) list else (list + ReaderBookmark(page, label)).sortedBy { it.page }

fun removeBookmark(list: List<ReaderBookmark>, page: Int): List<ReaderBookmark> = list.filterNot { it.page == page }

fun toggleBookmark(list: List<ReaderBookmark>, page: Int): List<ReaderBookmark> =
    if (hasBookmark(list, page)) removeBookmark(list, page) else addBookmark(list, page)

fun setBookmarkLabel(list: List<ReaderBookmark>, page: Int, label: String): List<ReaderBookmark> =
    list.map { if (it.page == page) it.copy(label = label) else it }

private fun escapeLabel(s: String): String =
    buildString { for (c in s) when (c) { '\\' -> append("\\\\"); '\t' -> append("\\t"); '\n' -> append("\\n"); '\r' -> append("\\r"); else -> append(c) } }

private fun unescapeLabel(s: String): String = buildString {
    var i = 0
    while (i < s.length) {
        val c = s[i]
        if (c == '\\' && i + 1 < s.length) {
            when (s[i + 1]) { 't' -> append('\t'); 'n' -> append('\n'); 'r' -> append('\r'); else -> append(s[i + 1]) }
            i += 2
        } else {
            append(c); i++
        }
    }
}

/** One `page\tlabel` line per bookmark (label escaped). */
fun serializeBookmarks(list: List<ReaderBookmark>): String =
    list.joinToString("\n") { "${it.page}\t${escapeLabel(it.label)}" }

fun deserializeBookmarks(raw: String?): List<ReaderBookmark> {
    if (raw.isNullOrEmpty()) return emptyList()
    val out = ArrayList<ReaderBookmark>()
    for (line in raw.split('\n')) {
        val parts = line.split('\t', limit = 2)
        if (parts.size < 2) continue
        val page = parts[0].toIntOrNull()?.takeIf { it >= 0 } ?: continue
        if (out.none { it.page == page }) out += ReaderBookmark(page, unescapeLabel(parts[1]))
    }
    return out.sortedBy { it.page }
}

/** Storage keys for a document, preferred first: its content id, then its path as fallback. */
fun bookmarkKeys(contentId: String?, path: String): List<String> =
    listOfNotNull(contentId?.let { "c:$it" }, "p:$path")

// ---- content id ----

const val CONTENT_ID_CHUNK = 64 * 1024

/** SHA-256 (hex) over the file size (8 bytes, big endian), then the first and the last chunk. */
fun contentId(size: Long, head: ByteArray, tail: ByteArray): String {
    val md = MessageDigest.getInstance("SHA-256")
    for (shift in 56 downTo 0 step 8) md.update((size ushr shift).toByte())
    md.update(head)
    md.update(tail)
    return md.digest().joinToString("") { "%02x".format(it) }
}

/** Content id of a file (first and last 64 KiB), or null when it cannot be read. */
fun contentIdOfFile(file: File): String? = try {
    RandomAccessFile(file, "r").use { raf ->
        val size = raf.length()
        val n = minOf(size, CONTENT_ID_CHUNK.toLong()).toInt()
        val head = ByteArray(n).also { raf.seek(0); raf.readFully(it) }
        val tail = ByteArray(n).also { raf.seek(size - n); raf.readFully(it) }
        contentId(size, head, tail)
    }
} catch (_: Exception) {
    null
}

// ---- single-page navigation (0-based) ----

fun clampPage(page: Int, pageCount: Int): Int = if (pageCount <= 0) 0 else page.coerceIn(0, pageCount - 1)
fun nextPage(current: Int, pageCount: Int): Int = clampPage(current + 1, pageCount)
fun previousPage(current: Int, pageCount: Int): Int = clampPage(current - 1, pageCount)
fun canGoNext(current: Int, pageCount: Int): Boolean = current + 1 < pageCount
fun canGoPrevious(current: Int): Boolean = current > 0
