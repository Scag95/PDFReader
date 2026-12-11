package com.pdfcraft.mobile.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ErrorMessagesTest {
    @Test fun mapsKnownEnglishEngineErrors() {
        assertEquals("No se pudo abrir el PDF: puede estar dañado o no ser un PDF válido", friendlyMessage("Cannot open PDF: xref broken"))
        assertEquals("No se pudo comprimir el PDF", friendlyMessage("Failed to compress PDF: boom"))
        assertEquals("No se pudo convertir el PDF a escala de grises", friendlyMessage("Failed to convert to grayscale: x"))
        assertEquals("No se pudo guardar el PDF: comprueba el espacio libre", friendlyMessage("Failed saving PDF to disk: No space"))
        assertEquals("No se pudo guardar el PDF: comprueba el espacio libre", friendlyMessage("Failed writing PDF bytes: x"))
        assertEquals("No se pudo leer una de las imágenes", friendlyMessage("Cannot read image /a/b.png: nope"))
        assertEquals("No se pudo unir los PDF", friendlyMessage("Failed to merge PDFs: x"))
        assertEquals("El documento ya no está abierto; vuelve a abrirlo", friendlyMessage("Invalid PDF handle"))
        assertEquals("Selecciona al menos una página", friendlyMessage("At least one page must be selected"))
    }

    @Test fun internalErrorPrefixMapsToEngineMessage() {
        assertEquals("Error interno del motor PDF", friendlyMessage("Internal error: panicked at index"))
        assertEquals("Error interno del motor PDF", friendlyError(RuntimeException("Internal error: boom")))
    }

    @Test fun passwordErrorsMapToProtectedMessage() {
        assertEquals("El PDF está protegido con contraseña", friendlyMessage("Cannot open PDF: password required"))
    }

    @Test fun spanishMessagesPassThrough() {
        assertEquals("Selecciona al menos una imagen", friendlyMessage("Selecciona al menos una imagen"))
    }

    @Test fun unknownEnglishFallsBackToGeneric() {
        val m = friendlyMessage("something odd happened")
        assertEquals(GENERIC_ERROR, m)
        assertFalse(m.contains("odd"))
    }

    @Test fun blankIsGeneric() {
        assertEquals(GENERIC_ERROR, friendlyMessage(null))
        assertEquals(GENERIC_ERROR, friendlyMessage("  "))
    }

    @Test fun nativePanicRuntimeExceptionIsGenericButOurOwnExceptionsKeepMessage() {
        assertEquals(GENERIC_ERROR, friendlyError(RuntimeException("panic in native code: index out of bounds")))
        assertEquals("No se pudo renderizar la página 3", friendlyError(IllegalStateException("No se pudo renderizar la página 3")))
        assertEquals("No hay memoria suficiente para completar la operación", friendlyError(OutOfMemoryError("x")))
    }
}
