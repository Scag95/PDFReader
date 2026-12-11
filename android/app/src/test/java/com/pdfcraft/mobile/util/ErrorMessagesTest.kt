package com.pdfcraft.mobile.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test

class ErrorMessagesTest {
    @Before fun spanish() = TestStrings.installEs()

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

class EditarErrorMessagesTest {
    @Before fun spanish() = TestStrings.installEs()

    private val ownMessages = listOf(
        "No se pudo abrir el PDF: xref roto",
        "No hay páginas seleccionadas",
        "La página 7 no existe: el PDF tiene 3",
        "El carácter «ñ» no se puede dibujar en la marca de agua; usa letras latinas, números y signos habituales",
        "No se pudo añadir la marca de agua: x",
        "No se pudo numerar las páginas: x",
        "No se pudo recortar: x",
        "No se pudo aplanar: x",
        "No se pudo cambiar el tamaño: x",
        "El tamaño de página no es válido",
        "La posición de la firma no es válida: colócala dentro de la página",
        "No se pudo leer la imagen de la firma: dibújala de nuevo",
        "No se pudo añadir la firma: x",
        "Anotación 2 no válida: la página 9 no existe",
        "No hay anotaciones que guardar: dibuja, escribe o añade una nota",
        "No se pudo añadir la anotación 1: x",
        "La página no existe",
        "Escribe el texto de la marca de agua",
        "Dibuja tu firma antes de firmar",
        "Añade al menos una anotación",
        "Indica el número inicial (por ejemplo 1)",
        "Activa al menos una opción: anotaciones o campos de formulario",
        "El PDF está protegido: introduce la contraseña"
    )

    @Test fun ownSpanishEditarMessagesPassThroughUnchanged() {
        for (m in ownMessages) {
            assertEquals(m, friendlyMessage(m))
            assertEquals(m, friendlyError(RuntimeException(m)))
        }
    }

    @Test fun englishJniErrorsFromEditarEntriesAreSpanish() {
        assertEquals("Ruta de archivo no válida", friendlyMessage("Invalid input path"))
        assertEquals("No se pudo guardar el PDF: comprueba el espacio libre", friendlyMessage("Failed saving file to disk: x"))
        assertEquals("No se pudo leer el PDF", friendlyMessage("Cannot read PDF file: nope"))
    }

    @Test fun imageSaveFailureIsNotReportedAsPdf() {
        assertEquals("No se pudo guardar la imagen: comprueba el espacio libre", friendlyMessage("Failed saving image to disk: No space"))
        assertEquals("No se pudo guardar la imagen: comprueba el espacio libre", friendlyMessage("Failed saving image /a/b.jpg: x"))
    }
}
