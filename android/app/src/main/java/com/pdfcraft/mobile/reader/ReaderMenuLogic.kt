package com.pdfcraft.mobile.reader

import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.util.AppText
import com.pdfcraft.mobile.util.Strings

// Pure text helpers for the reader's "Más opciones" sheet and the file-properties dialog.

fun bookmarksSubtitle(count: Int, strings: Strings = AppText): String =
    if (count <= 0) strings.get(R.string.bookmarks_none) else strings.plural(R.plurals.bookmarks_count, count, count)

fun pagesLabel(count: Int, strings: Strings = AppText): String = strings.plural(R.plurals.pages_count, count, count)

/** Human size with the shown language's decimal separator: "512 B", "1,5 KB", "2,0 MB", "1,5 GB". */
fun formatBytes(bytes: Long, strings: Strings = AppText): String {
    if (bytes < 1024) return "${bytes.coerceAtLeast(0)} B"
    val units = arrayOf("KB", "MB", "GB")
    var v = bytes / 1024.0
    var i = 0
    while (v >= 1024.0 && i < units.lastIndex) { v /= 1024.0; i++ }
    return String.format(strings.locale, "%.1f", v) + " " + units[i]
}

/** Value for [key] in the bridge's "Key\tValue" metadata lines; null when absent or blank. */
fun metadataValue(raw: String?, key: String): String? {
    if (raw.isNullOrEmpty()) return null
    for (line in raw.split('\n')) {
        val parts = line.split('\t', limit = 2)
        if (parts.size == 2 && parts[0].trim() == key) return parts[1].trim().ifEmpty { null }
    }
    return null
}

/**
 * Where the open file lives, for the properties dialog: the folder relative to shared storage
 * ("Download/PDFReader"), "Copia privada de la app" for the app's own copies of picked files
 * (their internal path means nothing to the user), or the absolute folder otherwise.
 */
fun locationLabel(path: String, appDirs: List<String>, externalRoot: String?, strings: Strings = AppText): String {
    if (appDirs.any { it.isNotEmpty() && path.startsWith(it.trimEnd('/') + "/") }) return strings.get(R.string.location_private)
    val folder = path.substringBeforeLast('/', "")
    val root = externalRoot?.trimEnd('/')
    if (!root.isNullOrEmpty()) {
        if (folder == root) return strings.get(R.string.location_internal)
        if (folder.startsWith("$root/")) return folder.removePrefix("$root/")
    }
    return folder.ifEmpty { path }
}
