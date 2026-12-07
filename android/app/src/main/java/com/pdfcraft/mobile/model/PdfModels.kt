package com.pdfcraft.mobile.model

import com.pdfcraft.mobile.nativebridge.PdfPageSize
import java.io.File

data class OpenPdfDocument(
    val handle: Long,
    val file: File,
    val displayName: String,
    val pageSizes: List<PdfPageSize>
) {
    val pageCount: Int get() = pageSizes.size
}

data class PageOrganizeItem(
    val id: Int,
    val originalIndex: Int,
    val extraRotationDeg: Int = 0
)

data class RecentPdfEntry(
    val filePath: String,
    val displayName: String,
    val openedAtMillis: Long
)

enum class AppScreen {
    HOME,
    VIEWER,
    ORGANIZE
}
