package com.pdfcraft.mobile.util

import org.junit.Assert.assertEquals
import org.junit.Test

class SeguridadErrorMessagesTest {
    @Test fun wrongPasswordIsClear() {
        assertEquals("La contraseña no es correcta", friendlyMessage("Cannot open PDF: incorrect password"))
        assertEquals("La contraseña no es correcta", friendlyMessage("Wrong password"))
    }

    @Test fun redactRefusalFailsClosedMessage() {
        assertEquals(
            "No se pudo censurar: se canceló para no dejar contenido sin borrar y no se creó ningún archivo",
            friendlyMessage("Failed to redact PDF: unsupported content")
        )
    }

    @Test fun otherSecurityFailures() {
        assertEquals("No se pudo proteger el PDF", friendlyMessage("Failed to protect PDF: x"))
        assertEquals("No se pudo desbloquear el PDF", friendlyMessage("Failed to unlock PDF: x"))
        assertEquals("No se pudieron guardar los metadatos", friendlyMessage("Failed to set metadata: x"))
    }

    @Test fun plainPasswordRequiredStillSaysProtected() {
        assertEquals("El PDF está protegido con contraseña", friendlyMessage("Cannot open PDF: password required"))
    }

    // Real engine texts, wrapped by Rust as "No se pudo abrir el PDF: {e}".
    @Test fun realEngineWrongPassword() {
        assertEquals("La contraseña no es correcta", friendlyMessage("No se pudo abrir el PDF: the password is incorrect"))
    }

    @Test fun realEngineMissingPassword() {
        assertEquals("El PDF está protegido con contraseña", friendlyMessage("No se pudo abrir el PDF: the document is protected by a password"))
    }

    @Test fun spanishOpenFailureStillPassesThrough() {
        assertEquals("No se pudo abrir el PDF: puede estar dañado", friendlyMessage("No se pudo abrir el PDF: puede estar dañado"))
    }
}
