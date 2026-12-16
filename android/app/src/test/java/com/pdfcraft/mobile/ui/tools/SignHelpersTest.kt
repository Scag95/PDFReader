package com.pdfcraft.mobile.ui.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignHelpersTest {
    private val pw = 600f
    private val ph = 800f

    @Test fun defaultIsBottomRightInsideThePage() {
        val r = defaultSignRect(3f, pw, ph)
        assertEquals(0.3f, r.width, 1e-4f)
        assertEquals(0.95f, r.left + r.width, 1e-4f)
        assertEquals(0.95f, r.top + r.height, 1e-4f)
        // 3:1 aspect on a 600x800 page: 180 pt wide -> 60 pt high.
        assertEquals(60f / 800f, r.height, 1e-4f)
    }

    @Test fun tallSignatureIsShrunkToFitTheDefault() {
        val r = defaultSignRect(0.5f, pw, ph)
        assertTrue(r.height <= 0.2f + 1e-4f)
        assertEquals(0.95f, r.left + r.width, 1e-4f)
    }

    @Test fun moveKeepsTheBoxInsideThePage() {
        val r = moveSignRect(SignRect(0.5f, 0.5f, 0.3f, 0.1f), 1f, 1f)
        assertEquals(0.7f, r.left, 1e-4f)
        assertEquals(0.9f, r.top, 1e-4f)
        assertEquals(0f, moveSignRect(r, -5f, -5f).left, 0f)
    }

    @Test fun resizeKeepsCentreAndAspect() {
        val aspect = 3f
        val start = SignRect(0.4f, 0.4f, 0.2f, signHeightFraction(0.2f, aspect, pw, ph))
        val r = resizeSignRect(start, 0.4f, aspect, pw, ph)
        assertEquals(0.4f, r.width, 1e-4f)
        assertEquals(0.5f, r.left + r.width / 2, 1e-4f)
        assertEquals(start.top + start.height / 2, r.top + r.height / 2, 1e-4f)
        assertEquals(aspect, r.width * pw / (r.height * ph), 1e-3f)
    }

    @Test fun resizeIsLimitedToPageAndMinimum() {
        val aspect = 2f
        val r = SignRect(0.4f, 0.4f, 0.2f, signHeightFraction(0.2f, aspect, pw, ph))
        assertEquals(SIGN_MIN_WIDTH, resizeSignRect(r, 0.001f, aspect, pw, ph).width, 1e-6f)
        val big = resizeSignRect(r, 5f, aspect, pw, ph)
        assertTrue(big.width <= 1f && big.left >= 0f && big.left + big.width <= 1f + 1e-4f)
        assertTrue(big.top >= 0f && big.top + big.height <= 1f + 1e-4f)
    }

    @Test fun pinchScalesWidthAndIgnoresInvalidFactor() {
        val r = SignRect(0.4f, 0.4f, 0.2f, 0.05f)
        assertEquals(0.3f, scaleSignRect(r, 1.5f, 4f, 800f, 800f).width, 1e-4f)
        assertEquals(r, scaleSignRect(r, Float.NaN, 4f, 800f, 800f))
        assertEquals(r, scaleSignRect(r, 0f, 4f, 800f, 800f))
    }

    @Test fun strokeBoundsCropToStrokesWithPenWidthAndPadding() {
        val b = strokeBounds(listOf(listOf(10f to 20f, 50f to 30f), listOf(40f to 60f)), strokeWidth = 8f, padding = 2f)!!
        assertEquals(PixelBounds(4, 14, 56, 66), b)
        assertEquals(52, b.width)
        assertEquals(52, b.height)
    }

    @Test fun strokeBoundsOfASingleDotIsNotEmptyAndNothingIsNull() {
        val b = strokeBounds(listOf(listOf(5f to 5f)), 6f, 0f)!!
        assertTrue(b.width >= 1 && b.height >= 1)
        assertNull(strokeBounds(emptyList(), 6f))
        assertNull(strokeBounds(listOf(emptyList()), 6f))
    }

    private fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b

    @Test fun whiteAndNearWhitePixelsBecomeTransparent() {
        val src = intArrayOf(argb(255, 255, 255, 255), argb(255, 240, 238, 250))
        val out = removeWhiteBackground(src)
        assertEquals(0, out[0] ushr 24)
        assertEquals(0, out[1] ushr 24)
    }

    @Test fun colouredAndDarkPixelsAreUnchanged() {
        val ink = argb(255, 10, 20, 30)
        val blue = argb(255, 26, 63, 160)
        val reddishWhite = argb(255, 255, 255, 200) // blue channel below the threshold
        val src = intArrayOf(ink, blue, reddishWhite)
        assertTrue(src.contentEquals(removeWhiteBackground(src)))
    }

    @Test fun alreadyTransparentPixelsStayTransparentAndInputIsNotModified() {
        val src = intArrayOf(0, argb(0, 10, 10, 10), argb(255, 255, 255, 255))
        val copy = src.copyOf()
        val out = removeWhiteBackground(src)
        assertEquals(0, out[0] ushr 24)
        assertEquals(0, out[1] ushr 24)
        assertEquals(0, out[2] ushr 24)
        assertTrue(copy.contentEquals(src))
    }

    @Test fun thresholdBoundaryIsInclusive() {
        val at = argb(255, 235, 235, 235)
        val below = argb(255, 235, 234, 235)
        val out = removeWhiteBackground(intArrayOf(at, below))
        assertEquals(0, out[0] ushr 24)
        assertEquals(below, out[1])
        val custom = removeWhiteBackground(intArrayOf(argb(255, 200, 200, 200)), threshold = 200)
        assertEquals(0, custom[0] ushr 24)
    }

    @Test fun downscaledSizeKeepsAspectAndLimitsTheLongestSide() {
        assertEquals(1200 to 900, downscaledSize(4000, 3000, 1200))
        assertEquals(900 to 1200, downscaledSize(3000, 4000, 1200))
        assertEquals(300 to 200, downscaledSize(300, 200, 1200))
        assertEquals(1200 to 1200, downscaledSize(1200, 1200, 1200))
        assertEquals(1200 to 1, downscaledSize(12000, 2, 1200))
        assertEquals(1 to 1, downscaledSize(0, 0, 1200))
    }

    @Test fun sampleSizeIsAPowerOfTwoThatKeepsTheImageAtLeastMaxSide() {
        assertEquals(1, decodeSampleSize(1000, 800, 1200))
        assertEquals(2, decodeSampleSize(2400, 1800, 1200))
        assertEquals(2, decodeSampleSize(4000, 3000, 1200))
        assertEquals(4, decodeSampleSize(4800, 3600, 1200))
    }

    @Test fun padInkIsWhiteOnlyForBlackOnADarkPad() {
        val black = InkColor.NEGRO.argb
        val blue = InkColor.AZUL.argb
        assertEquals(0xFFFFFFFF.toInt(), padInkArgb(black, darkPad = true))
        assertEquals(black, padInkArgb(black, darkPad = false))
        assertEquals(blue, padInkArgb(blue, darkPad = true))
        assertEquals(blue, padInkArgb(blue, darkPad = false))
    }
}
