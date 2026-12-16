package com.pdfcraft.mobile.nativebridge

import android.graphics.Bitmap
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.ui.tools.StyledParagraph
import com.pdfcraft.mobile.ui.tools.TextFont
import com.pdfcraft.mobile.ui.tools.TextParagraph
import com.pdfcraft.mobile.ui.tools.parseStyledParagraphs
import com.pdfcraft.mobile.ui.tools.parseTextColors
import com.pdfcraft.mobile.ui.tools.parseTextFonts
import com.pdfcraft.mobile.ui.tools.parseTextParagraphs
import com.pdfcraft.mobile.util.AppText
import com.pdfcraft.mobile.util.userError
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class PdfPageSize(val widthPt: Float, val heightPt: Float)

data class PdfRect(val x0: Float, val y0: Float, val x1: Float, val y1: Float)

data class PdfTextSelection(
    val pageIndex: Int,
    val startGlyph: Int,
    val endGlyph: Int,
    val rects: List<PdfRect>,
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
    private external fun nativeMerge(paths: Array<String>, passwords: Array<String?>?, outputPath: String): Boolean
    private external fun nativeCompress(path: String, password: String?, level: Int, outputPath: String): LongArray?
    private external fun nativeImagesToPdf(
        paths: Array<String>,
        mode: Int,
        widthPt: Float,
        heightPt: Float,
        turn: Boolean,
        marginPt: Float,
        outputPath: String
    ): Boolean
    private external fun nativeExtractImages(path: String, password: String?, minSide: Int, outDir: String): Array<String>?
    private external fun nativeGrayscale(path: String, password: String?, annotations: Boolean, outputPath: String): Int
    private external fun nativeWatermark(
        path: String, password: String?, text: String, opacity: Float, rotation: Float, fontSize: Float,
        rgb: Int, pages: IntArray?, outputPath: String
    ): Int
    private external fun nativePageNumbers(
        path: String, password: String?, template: String, position: Int, start: Int, fontSize: Float,
        pages: IntArray?, outputPath: String
    ): Int
    private external fun nativeCrop(
        path: String, password: String?, left: Float, bottom: Float, right: Float, top: Float,
        pages: IntArray?, outputPath: String
    ): Int
    private external fun nativeResize(
        path: String, password: String?, widthPt: Double, heightPt: Double, orientation: Int, outputPath: String
    ): Int
    private external fun nativeFlatten(path: String, password: String?, comments: Boolean, fields: Boolean, outputPath: String): Int
    private external fun nativeSign(
        path: String, password: String?, pngPath: String, page: Int, left: Float, top: Float, width: Float, height: Float,
        outputPath: String
    ): Int
    private external fun nativeAnnotate(path: String, password: String?, spec: String, outputPath: String): Int
    private external fun nativeProtect(
        path: String, password: String?, userPassword: String, ownerPassword: String,
        allowPrint: Boolean, allowCopy: Boolean, allowModify: Boolean, outputPath: String
    ): Int
    private external fun nativeUnlock(path: String, password: String, outputPath: String): Int
    private external fun nativeRedact(
        path: String, password: String?, pages: IntArray, rects: FloatArray, outputPath: String
    ): String?
    private external fun nativeTextParagraphs(path: String, password: String?, page: Int): String?
    private external fun nativeTextFits(path: String, password: String?, page: Int, block: Int, text: String): Int
    private external fun nativeEditText(
        path: String, password: String?, page: Int, block: Int, text: String, outPath: String
    ): String?
    private external fun nativeTextParagraphsStyled(path: String, password: String?, page: Int): String?
    private external fun nativeTextFonts(path: String, password: String?, page: Int): String?
    private external fun nativeTextColors(path: String, password: String?, page: Int): String?
    private external fun nativeTextFitsStyled(path: String, password: String?, page: Int, block: Int, text: String, spec: String): Int
    private external fun nativeEditTextStyled(
        path: String, password: String?, page: Int, block: Int, text: String, spec: String, outPath: String
    ): String?
    private external fun nativeGetMetadata(path: String, password: String?): String?
    private external fun nativeSetMetadata(
        path: String, password: String?, keys: Array<String>, values: Array<String>, removeAll: Boolean, outputPath: String
    ): Int
    private external fun nativePageText(handle: Long, pageIndex: Int): String?
    private external fun nativeSelectWordAt(handle: Long, pageIndex: Int, xPt: Float, yPt: Float): String?
    private external fun nativeUpdateSelection(
        handle: Long,
        pageIndex: Int,
        anchorGlyph: Int,
        dragXPt: Float,
        dragYPt: Float
    ): String?
    private external fun nativeSearchPages(handle: Long, query: String): IntArray?
    private external fun nativeOutline(handle: Long): String?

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

    /** Merges the PDFs at [paths] (in order) into [outputPath]. [passwords] is parallel to [paths]. */
    fun merge(paths: List<String>, passwords: List<String?>?, outputPath: String): Boolean =
        nativeMerge(paths.toTypedArray(), passwords?.toTypedArray(), outputPath)

    /** Compresses the PDF at [path] (level 0 Baja, 1 Media, 2 Alta). Returns `[bytesBefore, bytesAfter]`. */
    fun compress(path: String, password: String?, level: Int, outputPath: String): LongArray =
        nativeCompress(path, password, level, outputPath) ?: userError(AppText.get(R.string.err_compress))

    /** Builds a PDF with one page per image file (see `imageLayout`). */
    fun imagesToPdf(paths: List<String>, layout: com.pdfcraft.mobile.ui.tools.ImageLayout, outputPath: String): Boolean =
        nativeImagesToPdf(
            paths.toTypedArray(), layout.mode, layout.widthPt, layout.heightPt, layout.turn, layout.marginPt, outputPath
        )

    /** Extracts embedded images into [outDir]; returns manifest lines (see `parseExtractManifest`). */
    fun extractImages(path: String, password: String?, minSide: Int, outDir: String): List<String> =
        nativeExtractImages(path, password, minSide, outDir)?.toList() ?: userError(AppText.get(R.string.br_extract_images))

    /** Converts to grayscale; returns how many images stayed in colour. */
    fun grayscale(path: String, password: String?, annotations: Boolean, outputPath: String): Int =
        nativeGrayscale(path, password, annotations, outputPath).also { if (it < 0) userError(AppText.get(R.string.br_grayscale)) }

    /** Text watermark on [pages] (0-based; null = all). [rgb] is 0xRRGGBB, [fontSize] 0 = automatic. Returns pages marked. */
    fun watermark(
        path: String, password: String?, text: String, opacity: Float, rotation: Float, fontSize: Float,
        rgb: Int, pages: IntArray?, outputPath: String
    ): Int = nativeWatermark(path, password, text, opacity, rotation, fontSize, rgb, pages, outputPath)
        .also { if (it < 0) userError(AppText.get(R.string.bridge_watermark_add)) }

    /** Stamps [template] (`<<1>>` number, `<<n>>` total) at [position] (0 abajo centro … 5 arriba izquierda). */
    fun pageNumbers(
        path: String, password: String?, template: String, position: Int, start: Int, fontSize: Float,
        pages: IntArray?, outputPath: String
    ): Int = nativePageNumbers(path, password, template, position, start, fontSize, pages, outputPath)
        .also { if (it < 0) userError(AppText.get(R.string.bridge_numbering)) }

    /** Crops [pages] (null = all) by margins in points as displayed. Returns pages cropped. */
    fun crop(
        path: String, password: String?, leftPt: Float, bottomPt: Float, rightPt: Float, topPt: Float,
        pages: IntArray?, outputPath: String
    ): Int = nativeCrop(path, password, leftPt, bottomPt, rightPt, topPt, pages, outputPath)
        .also { if (it < 0) userError(AppText.get(R.string.br_crop_pdf)) }

    /** Resizes every page to a portrait [widthPt] x [heightPt] (orientation 0 auto, 1 vertical, 2 horizontal). */
    fun resize(path: String, password: String?, widthPt: Double, heightPt: Double, orientation: Int, outputPath: String): Int =
        nativeResize(path, password, widthPt, heightPt, orientation, outputPath)
            .also { if (it < 0) userError(AppText.get(R.string.br_resize_pages)) }

    /** Flattens annotations and/or form fields; returns how many were merged into the pages. */
    fun flatten(path: String, password: String?, comments: Boolean, fields: Boolean, outputPath: String): Int =
        nativeFlatten(path, password, comments, fields, outputPath).also { if (it < 0) userError(AppText.get(R.string.br_flatten_pdf)) }

    /**
     * Stamps the PNG at [pngPath] (transparent background) on [page] (0-based). The box is given as fractions of
     * the page as displayed, origin top-left. Returns the pages stamped (1).
     */
    fun sign(
        path: String, password: String?, pngPath: String, page: Int, left: Float, top: Float, width: Float, height: Float,
        outputPath: String
    ): Int = nativeSign(path, password, pngPath, page, left, top, width, height, outputPath)
        .also { if (it < 0) userError(AppText.get(R.string.bridge_sign_add)) }

    /** Adds the annotations in [spec] (one per line, see `AnnotateHelpers.encodeAnnotations`); returns how many. */
    fun annotate(path: String, password: String?, spec: String, outputPath: String): Int =
        nativeAnnotate(path, password, spec, outputPath).also { if (it < 0) userError(AppText.get(R.string.br_annotate)) }

    /** AES-256 encryption with [userPassword]; empty [ownerPassword] = same as the user password. */
    fun protect(
        path: String, password: String?, userPassword: String, ownerPassword: String,
        allowPrint: Boolean, allowCopy: Boolean, allowModify: Boolean, outputPath: String
    ) {
        nativeProtect(path, password, userPassword, ownerPassword, allowPrint, allowCopy, allowModify, outputPath)
            .also { if (it < 0) userError(AppText.get(R.string.err_protect_failed)) }
    }

    /** Opens with [password] and writes a copy without encryption. */
    fun unlock(path: String, password: String, outputPath: String) {
        nativeUnlock(path, password, outputPath).also { if (it < 0) userError(AppText.get(R.string.err_unlock_failed)) }
    }

    /**
     * Real redaction: [rects] holds 4 floats (x0, y0, x1, y1; PDF points, origin bottom-left) per mark, [pages]
     * the 0-based page of each mark. Returns the report ("glyphs=N;images_removed=N;…;marks=N").
     */
    fun redact(path: String, password: String?, pages: IntArray, rects: FloatArray, outputPath: String): String =
        nativeRedact(path, password, pages, rects, outputPath) ?: userError(AppText.get(R.string.br_redact))

    /** Paragraphs of [page] (0-based) with their boxes as fractions of the displayed page (see `parseTextParagraphs`). */
    fun textParagraphs(path: String, password: String?, page: Int): List<TextParagraph> =
        parseTextParagraphs(nativeTextParagraphs(path, password, page) ?: userError(AppText.get(R.string.err_text_edit_failed)))

    /** True when [text] fits in paragraph [block]'s box; false when it would grow past it (it can still be applied). */
    fun textFits(path: String, password: String?, page: Int, block: Int, text: String): Boolean {
        val r = nativeTextFits(path, password, page, block, text)
        if (r < 0) userError(AppText.get(R.string.err_text_edit_failed))
        return r == 1
    }

    /**
     * Rewrites paragraph [block] of [page] with [text] into [outPath] (encrypted with the same password if the
     * input was). Returns the substitute font used for characters the paragraph's font lacks, "" when none.
     */
    fun editText(path: String, password: String?, page: Int, block: Int, text: String, outPath: String): String =
        nativeEditText(path, password, page, block, text, outPath) ?: userError(AppText.get(R.string.err_text_edit_failed))

    /** Paragraphs of [page] (0-based) with their style runs (see `parseStyledParagraphs`). */
    fun textParagraphsStyled(path: String, password: String?, page: Int): List<StyledParagraph> =
        parseStyledParagraphs(nativeTextParagraphsStyled(path, password, page) ?: userError(AppText.get(R.string.err_text_edit_failed)))

    /** The fonts a paragraph of [page] can be set in (document, registered, standard; see `parseTextFonts`). */
    fun textFonts(path: String, password: String?, page: Int): List<TextFont> =
        parseTextFonts(nativeTextFonts(path, password, page) ?: userError(AppText.get(R.string.err_text_edit_failed)))

    /** The distinct text colours of [page] as 0xRRGGBB, in order of appearance. */
    fun textColors(path: String, password: String?, page: Int): List<Int> =
        parseTextColors(nativeTextColors(path, password, page) ?: userError(AppText.get(R.string.err_text_edit_failed)))

    /** [textFits] with a style [spec] over [text] (`StyleSpans.spec`). */
    fun textFitsStyled(path: String, password: String?, page: Int, block: Int, text: String, spec: String): Boolean {
        val r = nativeTextFitsStyled(path, password, page, block, text, spec)
        if (r < 0) userError(AppText.get(R.string.err_text_edit_failed))
        return r == 1
    }

    /** [editText] with a style [spec] over [text] (`StyleSpans.spec`). Returns the substitute font, "" when none. */
    fun editTextStyled(path: String, password: String?, page: Int, block: Int, text: String, spec: String, outPath: String): String =
        nativeEditTextStyled(path, password, page, block, text, spec, outPath) ?: userError(AppText.get(R.string.err_text_edit_failed))

    /** "Key\tValue" lines (Title, Author, Subject, Keywords, Creator, Producer, CreationDate, ModDate). */
    fun getMetadata(path: String, password: String?): String =
        nativeGetMetadata(path, password) ?: userError(AppText.get(R.string.br_metadata_read))

    /** [removeAll] wipes the metadata first; then [keys]/[values] are applied (empty value clears the key). */
    fun setMetadata(
        path: String, password: String?, keys: List<String>, values: List<String>, removeAll: Boolean, outputPath: String
    ) {
        nativeSetMetadata(path, password, keys.toTypedArray(), values.toTypedArray(), removeAll, outputPath)
            .also { if (it < 0) userError(AppText.get(R.string.err_metadata_failed)) }
    }

    /** Outline lines `depth\tpageIndex\ttitle` ("" when none); throws RuntimeException on error. */
    fun outline(handle: Long): String = nativeOutline(handle) ?: ""

    fun pageText(handle: Long, pageIndex: Int): String =
        nativePageText(handle, pageIndex).orEmpty()

    fun selectWordAt(handle: Long, pageIndex: Int, xPt: Float, yPt: Float): PdfTextSelection? =
        parseSelection(pageIndex, nativeSelectWordAt(handle, pageIndex, xPt, yPt))

    fun updateSelection(
        handle: Long,
        pageIndex: Int,
        anchorGlyph: Int,
        dragXPt: Float,
        dragYPt: Float
    ): PdfTextSelection? =
        parseSelection(pageIndex, nativeUpdateSelection(handle, pageIndex, anchorGlyph, dragXPt, dragYPt))

    private fun parseSelection(pageIndex: Int, raw: String?): PdfTextSelection? {
        if (raw.isNullOrBlank()) return null
        val nl1 = raw.indexOf('\n')
        if (nl1 <= 0) return null
        val nl2 = raw.indexOf('\n', nl1 + 1)
        if (nl2 <= nl1) return null

        val rangeParts = raw.substring(0, nl1).split(',')
        if (rangeParts.size != 2) return null
        val startGlyph = rangeParts[0].toIntOrNull() ?: return null
        val endGlyph = rangeParts[1].toIntOrNull() ?: return null

        val rectsRaw = raw.substring(nl1 + 1, nl2)
        val rects = rectsRaw.split(';').mapNotNull { token ->
            val p = token.split(',')
            if (p.size == 4) {
                val x0 = p[0].toFloatOrNull()
                val y0 = p[1].toFloatOrNull()
                val x1 = p[2].toFloatOrNull()
                val y1 = p[3].toFloatOrNull()
                if (x0 != null && y0 != null && x1 != null && y1 != null && x1 > x0 && y1 > y0) {
                    PdfRect(x0, y0, x1, y1)
                } else null
            } else null
        }

        val text = raw.substring(nl2 + 1).trim()
        if (text.isEmpty() || rects.isEmpty()) return null
        return PdfTextSelection(pageIndex, startGlyph, endGlyph, rects, text)
    }

    fun searchPages(handle: Long, query: String): List<Int> =
        nativeSearchPages(handle, query)?.toList() ?: emptyList()
}
