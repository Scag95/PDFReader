package com.pdfcraft.mobile.nativebridge

import android.graphics.Bitmap
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class PdfPageSize(val widthPt: Float, val heightPt: Float)

data class SelectedTextSpan(
    val pageIndex: Int,
    val x0: Float,
    val y0: Float,
    val x1: Float,
    val y1: Float,
    val text: String
)

object PdfCraftBridge {
    init {
        System.loadLibrary("pdfcraft_bridge")
    }

    private external fun nativeOpen(path: String, password: String?): Long
    private external fun nativeClose(handle: Long)
    private external fun nativePageCount(handle: Long): Int
    private external fun nativePageSizes(handle: Long): FloatArray?
    private external fun nativeRenderPage(handle: Long, pageIndex: Int, scale: Float, preview: Boolean): ByteArray?
    private external fun nativeSaveReorganized(
        handle: Long,
        pageIndices: IntArray,
        rotationsDeg: IntArray,
        outputPath: String
    ): Boolean
    private external fun nativePageText(handle: Long, pageIndex: Int): String?
    private external fun nativeSelectLineAt(handle: Long, pageIndex: Int, xPt: Float, yPt: Float): String?
    private external fun nativeSearchPages(handle: Long, query: String): IntArray?

    fun open(path: String, password: String? = null): Long = nativeOpen(path, password)

    fun close(handle: Long) {
        if (handle != 0L) nativeClose(handle)
    }

    fun pageCount(handle: Long): Int = nativePageCount(handle)

    fun pageSizes(handle: Long): List<PdfPageSize> {
        val raw = nativePageSizes(handle) ?: return emptyList()
        val result = ArrayList<PdfPageSize>(raw.size / 2)
        var i = 0
        while (i + 1 < raw.size) {
            result.add(PdfPageSize(raw[i], raw[i + 1]))
            i += 2
        }
        return result
    }

    fun renderPage(handle: Long, pageIndex: Int, scale: Float, preview: Boolean = false): Bitmap? {
        val raw = nativeRenderPage(handle, pageIndex, scale, preview) ?: return null
        if (raw.size <= 8) return null
        val header = ByteBuffer.wrap(raw, 0, 8).order(ByteOrder.LITTLE_ENDIAN)
        val width = header.int
        val height = header.int
        val expectedBytes = width * height * 4
        if (width <= 0 || height <= 0 || raw.size < 8 + expectedBytes) return null

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(raw, 8, expectedBytes))
        return bitmap
    }

    fun saveReorganized(
        handle: Long,
        pageIndices: IntArray,
        rotationsDeg: IntArray,
        outputPath: String
    ): Boolean = nativeSaveReorganized(handle, pageIndices, rotationsDeg, outputPath)

    fun pageText(handle: Long, pageIndex: Int): String =
        nativePageText(handle, pageIndex).orEmpty()

    fun selectLineAt(handle: Long, pageIndex: Int, xPt: Float, yPt: Float): SelectedTextSpan? {
        val raw = nativeSelectLineAt(handle, pageIndex, xPt, yPt) ?: return null
        if (raw.isBlank()) return null
        val nl = raw.indexOf('\n')
        if (nl <= 0 || nl >= raw.length - 1) return null
        val coords = raw.substring(0, nl).split(',')
        if (coords.size != 4) return null
        val x0 = coords[0].toFloatOrNull() ?: return null
        val y0 = coords[1].toFloatOrNull() ?: return null
        val x1 = coords[2].toFloatOrNull() ?: return null
        val y1 = coords[3].toFloatOrNull() ?: return null
        val text = raw.substring(nl + 1).trim()
        if (text.isEmpty()) return null
        return SelectedTextSpan(pageIndex, x0, y0, x1, y1, text)
    }

    fun searchPages(handle: Long, query: String): List<Int> =
        nativeSearchPages(handle, query)?.toList() ?: emptyList()
}
