package com.pdfcraft.mobile.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.io.File

class OpenedCopyFileTest {
    private val dir = File("/files/opened_pdfs")

    @Test fun nameIsTheOriginalWithoutTimestamp() {
        assertEquals("Informe_Prueba.pdf", PdfFileHelper.openedCopyFile(dir, "Informe_Prueba.pdf", 1798377417103).name)
    }

    @Test fun keepsSpacesAndAccentsOfTheOriginalName() {
        assertEquals("Contrato año 2026.pdf", PdfFileHelper.openedCopyFile(dir, "Contrato año 2026.pdf", 1).name)
    }

    @Test fun pathSeparatorsCannotEscapeTheFolder() {
        val file = PdfFileHelper.openedCopyFile(dir, "../a/b\\c.pdf", 1)
        assertEquals(File(dir, "1"), file.parentFile)
        assertEquals(".._a_b_c.pdf", file.name)
    }

    @Test fun blankNameFallsBackToDocumentPdf() {
        assertEquals("document.pdf", PdfFileHelper.openedCopyFile(dir, "  ", 1).name)
    }

    @Test fun reopeningTheSameFileDoesNotOverwriteTheEarlierCopy() {
        assertNotEquals(
            PdfFileHelper.openedCopyFile(dir, "Informe.pdf", 1),
            PdfFileHelper.openedCopyFile(dir, "Informe.pdf", 2)
        )
    }
}
