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
}
