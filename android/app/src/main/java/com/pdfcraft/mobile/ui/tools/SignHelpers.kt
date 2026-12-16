package com.pdfcraft.mobile.ui.tools

import androidx.annotation.StringRes
import com.pdfcraft.mobile.R
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * Pure helpers of "Firmar": the signature's box on the page preview and the crop of the drawn
 * strokes. Fractions are of the page as displayed (origin top-left), as `PdfCraftBridge.sign` expects.
 */

const val SIGN_MIN_WIDTH = 0.05f
private const val SIGN_DEFAULT_WIDTH = 0.3f
private const val SIGN_DEFAULT_MARGIN = 0.05f

/** Box of the signature on the page, as fractions of the displayed page. */
data class SignRect(val left: Float, val top: Float, val width: Float, val height: Float)

/** Height fraction of a signature [width] wide (fraction of page width) that keeps its [aspect] (w/h) on a pw x ph page. */
fun signHeightFraction(width: Float, aspect: Float, pageW: Float, pageH: Float): Float =
    width * pageW / (aspect * pageH)

/** Keeps the box inside the page (it is shrunk first when it cannot fit at all). */
fun clampSignRect(r: SignRect): SignRect {
    val s = min(1f, min(1f / r.width, 1f / r.height))
    val w = r.width * s
    val h = r.height * s
    return SignRect(r.left.coerceIn(0f, 1f - w), r.top.coerceIn(0f, 1f - h), w, h)
}

/** Default placement: bottom-right corner with a small margin. */
fun defaultSignRect(aspect: Float, pageW: Float, pageH: Float): SignRect {
    var w = SIGN_DEFAULT_WIDTH
    val maxH = 0.2f
    if (signHeightFraction(w, aspect, pageW, pageH) > maxH) w = maxH * aspect * pageH / pageW
    val h = signHeightFraction(w, aspect, pageW, pageH)
    return clampSignRect(SignRect(1f - SIGN_DEFAULT_MARGIN - w, 1f - SIGN_DEFAULT_MARGIN - h, w, h))
}

/** Moves the box by a fraction of the page, keeping it inside. */
fun moveSignRect(r: SignRect, dx: Float, dy: Float): SignRect = clampSignRect(r.copy(left = r.left + dx, top = r.top + dy))

/** Sets the width keeping the aspect ratio and the centre (width limited to the page and [SIGN_MIN_WIDTH]). */
fun resizeSignRect(r: SignRect, newWidth: Float, aspect: Float, pageW: Float, pageH: Float): SignRect {
    val perWidth = signHeightFraction(1f, aspect, pageW, pageH)
    val w = newWidth.coerceIn(SIGN_MIN_WIDTH, min(1f, 1f / perWidth))
    val h = w * perWidth
    val cx = r.left + r.width / 2f
    val cy = r.top + r.height / 2f
    return clampSignRect(SignRect(cx - w / 2f, cy - h / 2f, w, h))
}

/** Pinch: multiplies the width by [factor]. */
fun scaleSignRect(r: SignRect, factor: Float, aspect: Float, pageW: Float, pageH: Float): SignRect =
    if (factor.isFinite() && factor > 0f) resizeSignRect(r, r.width * factor, aspect, pageW, pageH) else r

/** Pixel box (right/bottom exclusive). */
data class PixelBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/**
 * Smallest box that holds all stroke points drawn with a line [strokeWidth] wide plus [padding];
 * null when there is nothing drawn.
 */
fun strokeBounds(strokes: List<List<Pair<Float, Float>>>, strokeWidth: Float, padding: Float = 4f): PixelBounds? {
    val pts = strokes.flatten()
    if (pts.isEmpty()) return null
    val m = strokeWidth / 2f + padding
    return PixelBounds(
        floor(pts.minOf { it.first } - m).toInt(),
        floor(pts.minOf { it.second } - m).toInt(),
        max(ceil(pts.maxOf { it.first } + m).toInt(), floor(pts.minOf { it.first } - m).toInt() + 1),
        max(ceil(pts.maxOf { it.second } + m).toInt(), floor(pts.minOf { it.second } - m).toInt() + 1)
    )
}

/**
 * Copy of [pixels] (ARGB) where every pixel whose red, green and blue are all >= [threshold] is fully
 * transparent, so the paper around a photographed or JPG signature does not cover the page.
 */
fun removeWhiteBackground(pixels: IntArray, threshold: Int = 235): IntArray = IntArray(pixels.size) { i ->
    val p = pixels[i]
    val r = (p shr 16) and 0xFF
    val g = (p shr 8) and 0xFF
    val b = p and 0xFF
    if (r >= threshold && g >= threshold && b >= threshold) p and 0x00FFFFFF else p
}

/** Size that fits [w] x [h] in [maxSide] keeping the aspect ratio; never upscales, each side at least 1. */
fun downscaledSize(w: Int, h: Int, maxSide: Int): Pair<Int, Int> {
    val longest = max(w, h)
    if (longest <= maxSide) return max(w, 1) to max(h, 1)
    val s = maxSide.toDouble() / longest
    return max((w * s).roundToInt(), 1) to max((h * s).roundToInt(), 1)
}

/** Power-of-two `inSampleSize` that keeps the longest side of the decoded image at least [maxSide]. */
fun decodeSampleSize(w: Int, h: Int, maxSide: Int): Int {
    val longest = max(w, h)
    var sample = 1
    while (longest / (sample * 2) >= maxSide) sample *= 2
    return sample
}

private const val ARGB_BLACK = 0xFF000000.toInt()
private const val ARGB_WHITE = 0xFFFFFFFF.toInt()

/** Ink colour shown on the signature pad: black is drawn white on a dark pad so it stays visible. */
fun padInkArgb(inkArgb: Int, darkPad: Boolean): Int = if (darkPad && inkArgb == ARGB_BLACK) ARGB_WHITE else inkArgb

enum class InkColor(@StringRes val labelRes: Int, val argb: Int) {
    NEGRO(R.string.color_black, 0xFF000000.toInt()),
    AZUL(R.string.color_blue, 0xFF1A3FA0.toInt())
}
