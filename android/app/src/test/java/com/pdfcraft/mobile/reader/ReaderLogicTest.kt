package com.pdfcraft.mobile.reader

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import com.pdfcraft.mobile.util.TestStrings
import org.junit.Test
import java.io.File

class ReaderLogicTest {
    @Before fun spanish() = TestStrings.installEs()

    // ---- outline ----
    @Test fun outlineParsesDepthPageAndTitle() {
        val items = parseOutline("0\t0\tCapítulo 1\n1\t4\tSección\n0\t-1\tRoto", pageCount = 10)
        assertEquals(
            listOf(
                OutlineItem(0, 0, "Capítulo 1"),
                OutlineItem(1, 4, "Sección"),
                OutlineItem(0, null, "Roto")
            ),
            items
        )
        assertTrue(items[0].isResolved)
        assertFalse(items[2].isResolved)
    }

    @Test fun outlineEmptyOrNullIsEmpty() {
        assertEquals(emptyList<OutlineItem>(), parseOutline("", 5))
        assertEquals(emptyList<OutlineItem>(), parseOutline(null, 5))
    }

    @Test fun outlineSkipsMalformedAndOutOfRangePages() {
        val items = parseOutline("basura\n\n0\tx\tNo número\n0\t9\tFuera\n0\t2\tOk", pageCount = 3)
        assertEquals(listOf(OutlineItem(0, null, "Fuera"), OutlineItem(0, 2, "Ok")), items)
    }

    @Test fun outlineKeepsTabsInsideTitleAndNamesEmptyOnes() {
        val items = parseOutline("2\t1\ta\tb\n0\t0\t", 5)
        assertEquals(OutlineItem(2, 1, "a\tb"), items[0])
        assertEquals("Sin título", items[1].title)
    }

    // ---- reading modes ----
    @Test fun normalModeHasNoFilter() {
        assertNull(ReadingMode.NORMAL.colorMatrix())
    }

    @Test fun nightModeInvertsRgbKeepsAlpha() {
        val m = ReadingMode.NIGHT.colorMatrix()!!
        assertArrayEquals(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f
            ),
            m, 0f
        )
    }

    @Test fun sepiaModeUsesSepiaMatrix() {
        val m = ReadingMode.SEPIA.colorMatrix()!!
        assertEquals(20, m.size)
        assertArrayEquals(floatArrayOf(0.393f, 0.769f, 0.189f, 0f, 0f), m.copyOfRange(0, 5), 1e-6f)
        assertArrayEquals(floatArrayOf(0f, 0f, 0f, 1f, 0f), m.copyOfRange(15, 20), 0f)
    }

    @Test fun modeAndLayoutRoundTripByNameWithDefaults() {
        for (m in ReadingMode.values()) assertEquals(m, ReadingMode.fromName(m.name))
        assertEquals(ReadingMode.NORMAL, ReadingMode.fromName("zzz"))
        assertEquals(ReadingMode.NORMAL, ReadingMode.fromName(null))
        for (l in ReaderLayout.values()) assertEquals(l, ReaderLayout.fromName(l.name))
        assertEquals(ReaderLayout.CONTINUOUS, ReaderLayout.fromName(null))
    }

    @Test fun modesHaveBackgrounds() {
        assertNull(ReadingMode.NORMAL.backgroundArgb)
        assertTrue(ReadingMode.NIGHT.backgroundArgb != null)
        assertTrue(ReadingMode.SEPIA.backgroundArgb != null)
    }

    // ---- bookmarks ----
    @Test fun toggleAddsThenRemoves() {
        val a = toggleBookmark(emptyList(), 3)
        assertEquals(listOf(ReaderBookmark(3, "")), a)
        assertTrue(hasBookmark(a, 3))
        assertEquals(emptyList<ReaderBookmark>(), toggleBookmark(a, 3))
    }

    @Test fun addIsSortedAndIdempotentRemoveDrops() {
        var l = addBookmark(emptyList(), 5, "x")
        l = addBookmark(l, 1, "")
        l = addBookmark(l, 5, "otra")
        assertEquals(listOf(ReaderBookmark(1, ""), ReaderBookmark(5, "x")), l)
        assertEquals(listOf(ReaderBookmark(1, "")), removeBookmark(l, 5))
        assertEquals(l, removeBookmark(l, 99))
    }

    @Test fun labelCanBeChanged() {
        val l = setBookmarkLabel(listOf(ReaderBookmark(2, "")), 2, "Importante")
        assertEquals(listOf(ReaderBookmark(2, "Importante")), l)
    }

    @Test fun serializationRoundTripsAwkwardLabels() {
        val l = listOf(ReaderBookmark(0, ""), ReaderBookmark(7, "a\tb\nc\\d\r e"))
        assertEquals(l, deserializeBookmarks(serializeBookmarks(l)))
        assertEquals(emptyList<ReaderBookmark>(), deserializeBookmarks(serializeBookmarks(emptyList())))
        assertEquals(emptyList<ReaderBookmark>(), deserializeBookmarks(null))
    }

    @Test fun deserializeIgnoresGarbage() {
        assertEquals(listOf(ReaderBookmark(4, "ok")), deserializeBookmarks("zz\n-1\tneg\n4\tok\nsolo"))
    }

    @Test fun keysPreferContentIdThenPath() {
        assertEquals(listOf("c:abc", "p:/x/y.pdf"), bookmarkKeys("abc", "/x/y.pdf"))
        assertEquals(listOf("p:/x/y.pdf"), bookmarkKeys(null, "/x/y.pdf"))
    }

    // ---- content id ----
    @Test fun contentIdIsSha256OverSizeHeadTail() {
        assertEquals(
            "af5570f5a1810b7af78caf4bc70a660f0df51e42baf91d4de5b2328de0e83dfc",
            contentId(0, ByteArray(0), ByteArray(0))
        )
        assertEquals(
            "d7e3c86bff250737ee375f8cce933c70d570605630156df04168caaacf329703",
            contentId(5, "ab".toByteArray(), "cde".toByteArray())
        )
        assertEquals(64, contentId(5, "ab".toByteArray(), "cde".toByteArray()).length)
        assertTrue(contentId(5, "ab".toByteArray(), "cde".toByteArray()) != contentId(6, "ab".toByteArray(), "cde".toByteArray()))
        assertTrue(contentId(5, "ab".toByteArray(), "cde".toByteArray()) != contentId(5, "ac".toByteArray(), "cde".toByteArray()))
    }

    @Test fun contentIdOfFileUsesFirstAndLast64KiB() {
        val data = ByteArray(200_000) { (it * 31 % 251).toByte() }
        val f = File.createTempFile("cid", ".bin")
        try {
            f.writeBytes(data)
            val expected = contentId(
                data.size.toLong(),
                data.copyOfRange(0, CONTENT_ID_CHUNK),
                data.copyOfRange(data.size - CONTENT_ID_CHUNK, data.size)
            )
            assertEquals(expected, contentIdOfFile(f))
            // a change in the middle is not seen (by design); a change in the head is
            val mid = data.copyOf().also { it[100_000] = 1 }
            f.writeBytes(mid)
            assertEquals(expected, contentIdOfFile(f))
            f.writeBytes(data.copyOf().also { it[10] = 99 })
            assertTrue(expected != contentIdOfFile(f))
        } finally {
            f.delete()
        }
    }

    @Test fun contentIdOfSmallFileAndMissingFile() {
        val f = File.createTempFile("cid", ".bin")
        try {
            f.writeBytes("abcde".toByteArray())
            assertEquals(contentId(5, "abcde".toByteArray(), "abcde".toByteArray()), contentIdOfFile(f))
        } finally {
            f.delete()
        }
        assertNull(contentIdOfFile(File("/nonexistent/zzz.pdf")))
    }

    // ---- navigation ----
    @Test fun navigationBounds() {
        assertEquals(0, clampPage(-3, 5))
        assertEquals(4, clampPage(9, 5))
        assertEquals(0, clampPage(2, 0))
        assertEquals(1, nextPage(0, 5))
        assertEquals(4, nextPage(4, 5))
        assertEquals(0, previousPage(0, 5))
        assertEquals(2, previousPage(3, 5))
        assertTrue(canGoNext(3, 5))
        assertFalse(canGoNext(4, 5))
        assertTrue(canGoPrevious(1))
        assertFalse(canGoPrevious(0))
        assertFalse(canGoNext(0, 0))
    }
}
