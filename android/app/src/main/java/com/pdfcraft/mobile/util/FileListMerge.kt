package com.pdfcraft.mobile.util

import com.pdfcraft.mobile.model.RecentPdfEntry

/** Identity fields of a tool output, used to detect recents that are only copies of it. */
data class OutputSummary(val name: String, val sizeBytes: Long)

/**
 * Opening a PDF copies it into app storage (`opened_pdfs/<ts>_<name>`) and registers that copy as a
 * recent, so a copy of an output (or of any file opened twice) has a different path but the same
 * display name and size. Identity is therefore name + size:
 * - a recent matching an output is a copy of it → dropped (the output is the real file);
 * - several recents with the same name + size → only the most recently opened is kept.
 */
fun dedupeRecents(outputs: List<OutputSummary>, recents: List<RecentPdfEntry>): List<RecentPdfEntry> {
    val outputKeys = outputs.map { it.name to it.sizeBytes }.toSet()
    return recents
        .filterNot { (it.displayName to it.fileSizeBytes) in outputKeys }
        .sortedByDescending { it.openedAtMillis }
        .distinctBy { it.displayName to it.fileSizeBytes }
}
