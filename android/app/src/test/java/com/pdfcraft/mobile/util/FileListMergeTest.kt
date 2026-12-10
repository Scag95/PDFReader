package com.pdfcraft.mobile.util

import com.pdfcraft.mobile.model.RecentPdfEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class FileListMergeTest {
    private fun rec(name: String, size: Long, at: Long, path: String = "/f/${at}_$name") =
        RecentPdfEntry(filePath = path, displayName = name, openedAtMillis = at, fileSizeBytes = size)

    private val out = OutputSummary(name = "t3_a_rotado.pdf", sizeBytes = 100L)

    @Test fun recentCopyOfOutputIsDropped() {
        val kept = dedupeRecents(listOf(out), listOf(rec("t3_a_rotado.pdf", 100, 5)))
        assertEquals(emptyList<RecentPdfEntry>(), kept)
    }

    @Test fun sameNameDifferentSizeIsKept() {
        val r = rec("t3_a_rotado.pdf", 999, 5)
        assertEquals(listOf(r), dedupeRecents(listOf(out), listOf(r)))
    }

    @Test fun unrelatedRecentIsKept() {
        val r = rec("otro.pdf", 100, 5)
        assertEquals(listOf(r), dedupeRecents(listOf(out), listOf(r)))
    }

    @Test fun repeatedOpensOfSameFileKeepNewest() {
        val old = rec("x.pdf", 10, 1)
        val new = rec("x.pdf", 10, 9)
        assertEquals(listOf(new), dedupeRecents(emptyList(), listOf(old, new)))
    }
}
