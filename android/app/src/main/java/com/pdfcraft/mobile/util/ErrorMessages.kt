package com.pdfcraft.mobile.util

import android.util.Log

const val GENERIC_ERROR = "Ha ocurrido un error inesperado al procesar el archivo"

// "wrong password" style texts and the engine's real "the password is incorrect" (the bridge wraps
// it as "No se pudo abrir el PDF: {engine text}"; a missing password is "the document is protected
// by a password" and falls to the generic protected rule below).
private val WRONG_PASSWORD = Regex(
    "(wrong|incorrect|invalid|bad)\\s+(user\\s+)?password|password\\s+(is|was)\\s+(wrong|incorrect|invalid)",
    RegexOption.IGNORE_CASE
)

private val RULES: List<Pair<(String) -> Boolean, String>> = listOf(
    { m: String -> WRONG_PASSWORD.containsMatchIn(m) } to "La contraseña no es correcta",
    // "No se pudo censurar:" is the bridge's prefix for an engine refusal (security.rs); the engine detail
    // is logged, the user sees the fail-closed explanation.
    { m: String -> m.startsWith("No se pudo censurar:") || m.startsWith("Failed to redact", true) } to "No se pudo censurar: se canceló para no dejar contenido sin borrar y no se creó ningún archivo",
    { m: String -> m.contains("Failed to protect", true) || m.contains("Failed to encrypt", true) } to "No se pudo proteger el PDF",
    { m: String -> m.contains("Failed to unlock", true) || m.contains("Failed to decrypt", true) } to "No se pudo desbloquear el PDF",
    { m: String -> m.startsWith("Failed to set metadata", true) || m.startsWith("Failed to read metadata", true) } to "No se pudieron guardar los metadatos",
    { m: String -> m.contains("password", true) || m.contains("encrypt", true) } to "El PDF está protegido con contraseña",
    { m: String -> m.startsWith("Internal error") } to "Error interno del motor PDF",
    { m: String -> m.contains("Cannot open PDF") || m.contains("Cannot parse PDF") } to "No se pudo abrir el PDF: puede estar dañado o no ser un PDF válido",
    { m: String -> m.contains("Cannot read PDF") } to "No se pudo leer el PDF",
    { m: String -> m.contains("Cannot read image") } to "No se pudo leer una de las imágenes",
    { m: String -> m.contains("Failed to compress") } to "No se pudo comprimir el PDF",
    { m: String -> m.contains("Failed to convert to grayscale") } to "No se pudo convertir el PDF a escala de grises",
    { m: String -> m.contains("Failed to create PDF") } to "No se pudo crear el PDF: usa imágenes JPG, PNG, TIFF, GIF o BMP",
    { m: String -> m.contains("Failed to merge") } to "No se pudo unir los PDF",
    { m: String -> m.contains("Failed to organize") } to "No se pudieron reorganizar las páginas",
    { m: String -> m.contains("Failed rotating") } to "No se pudo girar una página",
    { m: String -> m.contains("Failed to set margin") } to "No se pudo aplicar el margen",
    { m: String -> m.contains("Failed writing PDF bytes") || m.contains("Failed saving PDF") || m.contains("Failed saving file") } to "No se pudo guardar el PDF: comprueba el espacio libre",
    { m: String -> m.contains("Failed saving image") } to "No se pudo guardar la imagen: comprueba el espacio libre",
    { m: String -> m.contains("Render error") } to "No se pudo renderizar la página",
    { m: String -> m.contains("Invalid PDF handle") } to "El documento ya no está abierto; vuelve a abrirlo",
    { m: String -> m.contains("At least one page must be selected") } to "Selecciona al menos una página",
    { m: String -> m.contains("Invalid path") || m.contains("Invalid input path") || m.contains("Invalid output path") } to "Ruta de archivo no válida"
)

private val SPANISH_HINT = Regex("[áéíóúñ¿¡]|^(No |Se |El |La |Selecciona|Elige|Introduce|Espera|Revisa|Usa|Escribe|Dibuja|Indica|Activa|Añade|Anotación|Ha |Error al|Error abriendo)")

/** Spanish text for an engine/English [message]; Spanish messages pass through; unknown English -> generic. */
fun friendlyMessage(message: String?): String {
    val m = message?.trim().orEmpty()
    if (m.isEmpty()) return GENERIC_ERROR
    RULES.firstOrNull { it.first(m) }?.let { return it.second }
    return if (SPANISH_HINT.containsMatchIn(m)) m else GENERIC_ERROR
}

fun friendlyError(t: Throwable): String = when {
    t is OutOfMemoryError -> "No hay memoria suficiente para completar la operación"
    else -> friendlyMessage(t.message)
}

/** Logs the full detail and returns the Spanish message for the user. */
fun reportError(tag: String, t: Throwable): String {
    Log.w(tag, "Tool error: ${t.message}", t)
    return friendlyError(t)
}
