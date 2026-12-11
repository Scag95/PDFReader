package com.pdfcraft.mobile.ui.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import com.pdfcraft.mobile.util.TestStrings
import org.junit.Test

class ConvertHelpersTest {
    @Before fun spanish() = TestStrings.installEs()

    @Test fun compressLevelsMapToNativeLevels() {
        assertEquals(0, CompressLevel.BAJA.nativeLevel)
        assertEquals(1, CompressLevel.MEDIA.nativeLevel)
        assertEquals(2, CompressLevel.ALTA.nativeLevel)
    }

    @Test fun savedPercentRoundsAndHandlesGrowth() {
        assertEquals(50, savedPercent(1000, 500))
        assertEquals(33, savedPercent(300, 200))
        assertEquals(0, savedPercent(1000, 1000))
        assertEquals(-10, savedPercent(1000, 1100))
        assertEquals(0, savedPercent(0, 10))
    }

    @Test fun compressSummaryShrunk() {
        assertEquals("De 2.0 MB a 1.0 MB: ahorras un 50 %", compressSummary(2_000_000, 1_000_000) { "${it / 1_000_000}.0 MB" })
    }

    @Test fun compressSummaryNotSmaller() {
        val s = compressSummary(1000, 1000) { "$it B" }
        assertTrue(s, s.startsWith("No se ha podido reducir"))
        assertTrue(compressSummary(1000, 1200) { "$it B" }.startsWith("No se ha podido reducir"))
    }

    @Test fun marginMillimetresToPoints() {
        assertEquals(0f, MarginOption.NONE.points, 0.001f)
        assertEquals(28.346f, MarginOption.SMALL.points, 0.01f)
        assertEquals(56.693f, MarginOption.LARGE.points, 0.01f)
    }

    @Test fun layoutFitImageAddsOnlyMargin() {
        val l = imageLayout(PageSizeOption.FIT, OrientationOption.AUTO, MarginOption.SMALL)
        assertEquals(0, l.mode)
        assertEquals(MarginOption.SMALL.points, l.marginPt, 0.001f)
    }

    @Test fun layoutA4Orientations() {
        val auto = imageLayout(PageSizeOption.A4, OrientationOption.AUTO, MarginOption.NONE)
        assertEquals(1, auto.mode); assertTrue(auto.turn)
        assertEquals(595f, auto.widthPt, 1f); assertEquals(842f, auto.heightPt, 1f)
        val v = imageLayout(PageSizeOption.A4, OrientationOption.VERTICAL, MarginOption.NONE)
        assertTrue(!v.turn); assertTrue(v.widthPt < v.heightPt)
        val h = imageLayout(PageSizeOption.LETTER, OrientationOption.HORIZONTAL, MarginOption.LARGE)
        assertTrue(!h.turn); assertEquals(792f, h.widthPt, 0.1f); assertEquals(612f, h.heightPt, 0.1f)
        assertEquals(MarginOption.LARGE.points, h.marginPt, 0.001f)
    }

    @Test fun renderScaleFromDpi() {
        assertEquals(150f / 72f, renderScale(150, 595f, 842f), 0.0001f)
        assertEquals(1f, renderScale(72, 595f, 842f), 0.0001f)
    }

    @Test fun renderScaleRespects64MegapixelCap() {
        val s = renderScale(300, 14400f, 14400f)
        val px = (14400.0 * s) * (14400.0 * s)
        assertTrue(px <= 64_000_000.0 * 1.001)
        assertTrue(s < 300f / 72f)
    }

    @Test fun imageOutputSuffixes() {
        assertEquals("p3", pageImageSuffix(2))
        assertEquals("img1", extractedImageSuffix(1))
    }

    @Test fun parseManifestSplitsImagesAndSkipped() {
        val m = parseExtractManifest(
            listOf("I\t1\tpng\t/tmp/a.png", "I\t2\tjpg\t/tmp/b.jpg", "S\t3\tJPEG 2000 images can't be exported yet")
        )
        assertEquals(listOf(ExtractedFile(1, "png", "/tmp/a.png"), ExtractedFile(2, "jpg", "/tmp/b.jpg")), m.images)
        assertEquals(listOf(SkippedImage(3, "JPEG 2000 images can't be exported yet")), m.skipped)
    }

    @Test fun skippedSummaryGroupsJpeg2000() {
        val lines = summarizeSkipped(
            listOf("JPEG 2000 images can't be exported yet", "JPEG 2000 images can't be exported yet", "a damaged colour space")
        )
        assertEquals(listOf("2 imágenes JPEG 2000 no se pueden extraer", "1 imagen omitida: a damaged colour space"), lines)
        assertEquals(listOf("1 imagen JPEG 2000 no se puede extraer"), summarizeSkipped(listOf("JPEG 2000 images can't be exported yet")))
    }

    @Test fun grayscaleNote() {
        assertEquals("1 imagen sigue en color (formato no compatible)", grayscaleNote(1))
        assertEquals("3 imágenes siguen en color (formato no compatible)", grayscaleNote(3))
        assertEquals(null, grayscaleNote(0))
    }

    @Test fun selectedPagesAllOrRange() {
        assertEquals(listOf(0, 1, 2), pagesForExport(true, "", 3).pages)
        assertEquals(listOf(1, 2, 4), pagesForExport(false, "2-3, 5", 5).pages)
        assertEquals(listOf(0, 1), pagesForExport(false, "1-2, 2", 5).pages)
        assertTrue(pagesForExport(false, "9", 5).error != null)
    }
}
