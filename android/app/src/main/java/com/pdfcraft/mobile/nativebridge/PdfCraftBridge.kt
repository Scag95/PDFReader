package com.pdfcraft.mobile.nativebridge

import android.graphics.Bitmap
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class PdfPageSize(val widthPt: Float, val heightPt: Float)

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
}
