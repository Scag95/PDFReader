package com.pdfcraft.mobile.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import com.pdfcraft.mobile.util.TestStrings
import org.junit.Test

class ReaderMenuLogicTest {
    @Before fun spanish() = TestStrings.installEs()

    @Test fun bookmarkSubtitle() {
        assertEquals("Aún no hay marcadores", bookmarksSubtitle(0))
        assertEquals("1 marcador", bookmarksSubtitle(1))
        assertEquals("3 marcadores", bookmarksSubtitle(3))
    }

    @Test fun pagesLabel() {
        assertEquals("1 página", pagesLabel(1))
        assertEquals("12 páginas", pagesLabel(12))
        assertEquals("0 páginas", pagesLabel(0))
    }

    @Test fun fileSize() {
        assertEquals("0 B", formatBytes(0))
        assertEquals("512 B", formatBytes(512))
        assertEquals("1,0 KB", formatBytes(1024))
        assertEquals("1,5 KB", formatBytes(1536))
        assertEquals("2,0 MB", formatBytes(2L * 1024 * 1024))
        assertEquals("1,5 GB", formatBytes(1536L * 1024 * 1024))
        assertEquals("0 B", formatBytes(-5))
    }

    @Test fun metadataTitleAuthor() {
        val raw = "Title\tMi informe\nAuthor\tAna\nProducer\tX\nSubject\t"
        assertEquals("Mi informe", metadataValue(raw, "Title"))
        assertEquals("Ana", metadataValue(raw, "Author"))
        assertNull(metadataValue(raw, "Subject"))
        assertNull(metadataValue(raw, "Keywords"))
        assertNull(metadataValue(null, "Title"))
    }

    @Test fun location() {
        val app = listOf("/data/user/0/com.pdfcraft.mobile", "/storage/emulated/0/Android/data/com.pdfcraft.mobile")
        val ext = "/storage/emulated/0"
        assertEquals("Download/PDFReader", locationLabel("/storage/emulated/0/Download/PDFReader/a.pdf", app, ext))
        assertEquals("Almacenamiento interno", locationLabel("/storage/emulated/0/a.pdf", app, ext))
        assertEquals("Copia privada de la app", locationLabel("/data/user/0/com.pdfcraft.mobile/files/opened_pdfs/1_a.pdf", app, ext))
        assertEquals("Copia privada de la app", locationLabel("/storage/emulated/0/Android/data/com.pdfcraft.mobile/cache/a.pdf", app, ext))
        assertEquals("/mnt/usb/docs", locationLabel("/mnt/usb/docs/a.pdf", app, ext))
    }
}
