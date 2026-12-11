package com.pdfcraft.mobile.reader

// Pure text helpers for the reader's "Más opciones" sheet and the file-properties dialog.

fun bookmarksSubtitle(count: Int): String = when {
    count <= 0 -> "Aún no hay marcadores"
    count == 1 -> "1 marcador"
    else -> "$count marcadores"
}

fun pagesLabel(count: Int): String = if (count == 1) "1 página" else "$count páginas"

/** Human size with Spanish decimal comma: "512 B", "1,5 KB", "2,0 MB", "1,5 GB". */
fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "${bytes.coerceAtLeast(0)} B"
    val units = arrayOf("KB", "MB", "GB")
    var v = bytes / 1024.0
    var i = 0
    while (v >= 1024.0 && i < units.lastIndex) { v /= 1024.0; i++ }
    return String.format(java.util.Locale.ROOT, "%.1f", v).replace('.', ',') + " " + units[i]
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
 * ("Download/PdfCraft"), "Copia privada de la app" for the app's own copies of picked files
 * (their internal path means nothing to the user), or the absolute folder otherwise.
 */
fun locationLabel(path: String, appDirs: List<String>, externalRoot: String?): String {
    if (appDirs.any { it.isNotEmpty() && path.startsWith(it.trimEnd('/') + "/") }) return "Copia privada de la app"
    val folder = path.substringBeforeLast('/', "")
    val root = externalRoot?.trimEnd('/')
    if (!root.isNullOrEmpty()) {
        if (folder == root) return "Almacenamiento interno"
        if (folder.startsWith("$root/")) return folder.removePrefix("$root/")
    }
    return folder.ifEmpty { path }
}
