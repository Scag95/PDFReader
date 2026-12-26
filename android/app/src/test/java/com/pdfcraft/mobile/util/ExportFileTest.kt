package com.pdfcraft.mobile.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.io.File

class ExportFileTest {
    private val dir = File("/cache/exports")

    @Test fun nameHasNoTimestamp() {
        assertEquals("Informe_organizado.pdf", PdfFileHelper.exportFile(dir, "Informe.pdf", "organizado", 1700000000000).name)
    }

    @Test fun repeatedExportsDoNotOverwriteEachOther() {
        assertNotEquals(
            PdfFileHelper.exportFile(dir, "Informe.pdf", "extraido", 1),
            PdfFileHelper.exportFile(dir, "Informe.pdf", "extraido", 2)
        )
    }
}
