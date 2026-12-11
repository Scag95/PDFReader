package com.pdfcraft.mobile.ui.tools

import androidx.annotation.StringRes
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.util.AppText
import com.pdfcraft.mobile.util.Strings
import kotlin.math.sqrt

/*
 * Pure helpers of the Convertir tools (option -> engine parameters, texts, naming). JVM-testable.
 */

/**
 * Compress levels, mapped in Rust (`compress::settings_for`) to pdfcraft-optimize settings:
 * BAJA  = images to 200 ppi (above 300), JPEG 80 — little loss;
 * MEDIA = `Preset::Standard` (150 ppi above 225, JPEG 60);
 * ALTA  = Mobile geometry (96 ppi above 144) with JPEG 45 — smallest file.
 */
enum class CompressLevel(@StringRes val labelRes: Int, val nativeLevel: Int, @StringRes val hintRes: Int) {
    BAJA(R.string.comp_low, 0, R.string.comp_low_hint),
    MEDIA(R.string.comp_medium, 1, R.string.comp_medium_hint),
    ALTA(R.string.comp_high, 2, R.string.comp_high_hint)
}

/** Percentage saved (negative when the file grew). 0 when [before] is unknown. */
fun savedPercent(before: Long, after: Long): Int =
    if (before <= 0L) 0 else Math.round((before - after) * 100.0 / before).toInt()

fun compressSummary(before: Long, after: Long, strings: Strings = AppText, formatSize: (Long) -> String): String =
    if (after < before) strings.get(R.string.comp_summary_saved, formatSize(before), formatSize(after), savedPercent(before, after))
    else strings.get(R.string.comp_summary_none, formatSize(before), formatSize(after))

enum class MarginOption(@StringRes val labelRes: Int, val mm: Float) {
    NONE(R.string.margin_none, 0f),
    SMALL(R.string.margin_small, 10f),
    LARGE(R.string.margin_large, 20f);

    val points: Float get() = mm * 72f / 25.4f
}

enum class PageSizeOption(@StringRes val labelRes: Int, val widthPt: Float, val heightPt: Float) {
    FIT(R.string.size_fit, 0f, 0f),
    A4(R.string.size_a4, 595.276f, 841.89f),
    LETTER(R.string.size_letter, 612f, 792f)
}

enum class OrientationOption(@StringRes val labelRes: Int) {
    AUTO(R.string.orient_auto), VERTICAL(R.string.orient_vertical), HORIZONTAL(R.string.orient_horizontal)
}

/** Arguments of `PdfCraftBridge.imagesToPdf` (mode 0 = page fits the image, 1 = fixed size). */
data class ImageLayout(val mode: Int, val widthPt: Float, val heightPt: Float, val turn: Boolean, val marginPt: Float)

fun imageLayout(size: PageSizeOption, orientation: OrientationOption, margin: MarginOption): ImageLayout {
    if (size == PageSizeOption.FIT) return ImageLayout(0, 0f, 0f, false, margin.points)
    val (w, h) = when (orientation) {
        OrientationOption.HORIZONTAL -> size.heightPt to size.widthPt
        else -> size.widthPt to size.heightPt
    }
    return ImageLayout(1, w, h, orientation == OrientationOption.AUTO, margin.points)
}

const val MAX_RENDER_PIXELS = 64_000_000.0

/** Render scale (device px per PDF point) for [dpi], lowered so the page stays within 64 megapixels. */
fun renderScale(dpi: Int, widthPt: Float, heightPt: Float): Float {
    val scale = dpi / 72f
    val pixels = widthPt.toDouble() * scale * heightPt.toDouble() * scale
    return if (pixels > MAX_RENDER_PIXELS) (scale * sqrt(MAX_RENDER_PIXELS / pixels)).toFloat() else scale
}

/** Output suffix of page [index] (0-based) of PDF -> image: `<base>_p<N>`. */
fun pageImageSuffix(index: Int): String = "p${index + 1}"

/** Output suffix of the [n]-th (1-based) extracted image: `<base>_img<N>`. */
fun extractedImageSuffix(n: Int): String = "img$n"

data class PageSelection(val pages: List<Int>, val error: String?)

/** 0-based pages to export: all of them, or those of a range text such as "1-3, 5" (deduplicated). */
fun pagesForExport(all: Boolean, rangeText: String, pageCount: Int): PageSelection =
    if (all) PageSelection((0 until pageCount).toList(), null)
    else when (val r = parsePageRanges(rangeText, pageCount)) {
        is RangeParse.Ok -> PageSelection(flattenPages(r.parts).distinct(), null)
        is RangeParse.Error -> PageSelection(emptyList(), r.message)
    }

data class ExtractedFile(val page: Int, val extension: String, val path: String)
data class SkippedImage(val page: Int, val reason: String)
data class ExtractManifest(val images: List<ExtractedFile>, val skipped: List<SkippedImage>)

/** Parses the lines returned by `PdfCraftBridge.extractImages` (`I\tpage\text\tpath` / `S\tpage\treason`). */
fun parseExtractManifest(lines: List<String>): ExtractManifest {
    val images = ArrayList<ExtractedFile>()
    val skipped = ArrayList<SkippedImage>()
    for (line in lines) {
        val p = line.split('\t')
        when {
            p.size >= 4 && p[0] == "I" -> p[1].toIntOrNull()?.let { images += ExtractedFile(it, p[2], p.drop(3).joinToString("\t")) }
            p.size >= 3 && p[0] == "S" -> p[1].toIntOrNull()?.let { skipped += SkippedImage(it, p.drop(2).joinToString("\t")) }
        }
    }
    return ExtractManifest(images, skipped)
}

private const val JPX_REASON = "JPEG 2000"

/** Lines describing skipped images, grouped by reason (JPEG 2000 gets its own wording). */
fun summarizeSkipped(reasons: List<String>, strings: Strings = AppText): List<String> =
    reasons.groupingBy { it }.eachCount().map { (reason, n) ->
        if (reason.contains(JPX_REASON)) strings.plural(R.plurals.skipped_jpx, n, n)
        else strings.plural(R.plurals.skipped_other, n, n, reason)
    }

/** Note about images that stayed in colour, or null when none did. */
fun grayscaleNote(imagesLeft: Int, strings: Strings = AppText): String? =
    if (imagesLeft <= 0) null else strings.plural(R.plurals.gray_left, imagesLeft, imagesLeft)
