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
    val openedAtMillis: Long,
    val pageCount: Int = 0,
    val fileSizeBytes: Long = 0L,
    val thumbPath: String? = null
)

enum class AppScreen {
    HOME,
    VIEWER,
    ORGANIZE
}
