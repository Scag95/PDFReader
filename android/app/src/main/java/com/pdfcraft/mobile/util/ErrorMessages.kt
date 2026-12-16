package com.pdfcraft.mobile.util

import android.util.Log
import com.pdfcraft.mobile.R

/** The user-visible "something unexpected happened" text, in the shown language. */
val GENERIC_ERROR: String get() = AppText.get(R.string.err_generic)

/**
 * An error whose [message] is already user-facing text in the shown language: [friendlyError]
 * shows it as is. Throw it (via [userError]) instead of `error(...)` for messages we write ourselves.
 */
class UserFacingException(message: String) : Exception(message)

fun userError(message: String): Nothing = throw UserFacingException(message)

// "wrong password" style texts and the engine's real "the password is incorrect" (the bridge wraps
// it as "No se pudo abrir el PDF: {engine text}"; a missing password is "the document is protected
// by a password" and falls to the generic protected rule below).
private val WRONG_PASSWORD = Regex(
    "(wrong|incorrect|invalid|bad)\\s+(user\\s+)?password|password\\s+(is|was)\\s+(wrong|incorrect|invalid)",
    RegexOption.IGNORE_CASE
)

private val RULES: List<Pair<(String) -> Boolean, Int>> = listOf(
    { m: String -> WRONG_PASSWORD.containsMatchIn(m) } to R.string.err_wrong_password,
    // "No se pudo censurar:" is the bridge's prefix for an engine refusal (security.rs); the engine detail
    // is logged, the user sees the fail-closed explanation.
    { m: String -> m.startsWith("No se pudo censurar:") || m.startsWith("Failed to redact", true) } to R.string.err_redact_failed,
    // "No se pudo editar el texto:" wraps an engine refusal of «Editar texto» (text_edit.rs); the English
    // detail is logged, the user sees a translated failure.
    { m: String -> m.startsWith("No se pudo editar el texto:") } to R.string.err_text_edit_failed,
    { m: String -> m.contains("Failed to protect", true) || m.contains("Failed to encrypt", true) } to R.string.err_protect_failed,
    { m: String -> m.contains("Failed to unlock", true) || m.contains("Failed to decrypt", true) } to R.string.err_unlock_failed,
    { m: String -> m.startsWith("Failed to set metadata", true) || m.startsWith("Failed to read metadata", true) } to R.string.err_metadata_failed,
    { m: String -> m.contains("password", true) || m.contains("encrypt", true) } to R.string.err_password_protected,
    { m: String -> m.startsWith("Internal error") } to R.string.err_internal,
    { m: String -> m.contains("Cannot open PDF") || m.contains("Cannot parse PDF") } to R.string.err_open_pdf,
    { m: String -> m.contains("Cannot read PDF") } to R.string.err_read_pdf,
    { m: String -> m.contains("Cannot read image") } to R.string.err_read_image,
    { m: String -> m.contains("Failed to compress") } to R.string.err_compress,
    { m: String -> m.contains("Failed to convert to grayscale") } to R.string.err_grayscale,
    { m: String -> m.contains("Failed to create PDF") } to R.string.err_create_pdf,
    { m: String -> m.contains("Failed to merge") } to R.string.err_merge,
    { m: String -> m.contains("Failed to organize") } to R.string.err_organize,
    { m: String -> m.contains("Failed rotating") } to R.string.err_rotate,
    { m: String -> m.contains("Failed to set margin") } to R.string.err_margin,
    { m: String -> m.contains("Failed writing PDF bytes") || m.contains("Failed saving PDF") || m.contains("Failed saving file") } to R.string.err_save_pdf,
    { m: String -> m.contains("Failed saving image") } to R.string.err_save_image,
    { m: String -> m.contains("Render error") } to R.string.err_render,
    { m: String -> m.contains("Invalid PDF handle") } to R.string.err_handle,
    { m: String -> m.contains("At least one page must be selected") } to R.string.err_select_page,
    { m: String -> m.contains("Invalid path") || m.contains("Invalid input path") || m.contains("Invalid output path") } to R.string.err_invalid_path
)

/**
 * The Rust bridge words its own validation errors in Spanish (rust/ is not translated). For the
 * other languages each known message maps to a translated resource (engine detail after the colon
 * is logged, not shown); Spanish passes through untouched. Returns null when [m] is not one of them.
 */
private class BridgeRule(val pattern: Regex, val build: (MatchResult, Strings) -> String)

private fun simple(prefix: String, id: Int) =
    BridgeRule(Regex("^" + Regex.escape(prefix))) { _, s -> s.get(id) }

private val BRIDGE_RULES: List<BridgeRule> = listOf(
    BridgeRule(Regex("^La página (\\d+) no existe: el PDF tiene (\\d+)")) { m, s ->
        val count = m.groupValues[2].toIntOrNull() ?: 0
        s.plural(R.plurals.err_page_missing, count, m.groupValues[1], count)
    },
    BridgeRule(Regex("^La página (\\d+) no existe$")) { m, s -> s.get(R.string.err_page_n_missing, m.groupValues[1]) },
    BridgeRule(Regex("^El párrafo (\\d+) no existe en la página (\\d+)")) { m, s ->
        s.get(R.string.bridge_paragraph_missing, m.groupValues[1], m.groupValues[2])
    },
    BridgeRule(Regex("^La página (\\d+) ya tiene marcas de censura")) { m, s -> s.get(R.string.bridge_redact_existing, m.groupValues[1]) },
    BridgeRule(Regex("^El carácter «(.*?)» no se puede dibujar en la marca de agua")) { m, s -> s.get(R.string.bridge_watermark_char, m.groupValues[1]) },
    BridgeRule(Regex("^El carácter «(.*?)» no se puede dibujar en el número de página")) { m, s -> s.get(R.string.bridge_pagenum_char, m.groupValues[1]) },
    BridgeRule(Regex("^Los márgenes son demasiado grandes: la página (\\d+)")) { m, s -> s.get(R.string.bridge_margins_large, m.groupValues[1]) },
    BridgeRule(Regex("^Anotación (\\d+) no válida")) { m, s -> s.get(R.string.bridge_annot_invalid, m.groupValues[1]) },
    BridgeRule(Regex("^No se pudo añadir la anotación (\\d+)")) { m, s -> s.get(R.string.bridge_annot_add, m.groupValues[1]) },
    BridgeRule(Regex("^La zona (\\d+) no es válida")) { m, s -> s.get(R.string.bridge_zone_invalid, m.groupValues[1]) },
    BridgeRule(Regex("^No se pudo leer la geometría de la página (\\d+)")) { m, s -> s.get(R.string.bridge_geometry, m.groupValues[1]) },
    // «Editar texto» styled edits (text_edit.rs, S9/S10).
    BridgeRule(Regex("^El formato de estilo no es válido \\(línea (\\d+)\\)")) { m, s -> s.get(R.string.bridge_style_format, m.groupValues[1]) },
    BridgeRule(Regex("^El tramo (\\d+)-(\\d+) no está dentro del texto")) { m, s ->
        s.get(R.string.bridge_style_range, m.groupValues[1], m.groupValues[2])
    },
    BridgeRule(Regex("^El estilo «(.*?)» no es válido")) { m, s -> s.get(R.string.bridge_style_pair, m.groupValues[1]) },
    BridgeRule(Regex("^El estilo «(.*?)» no existe")) { m, s -> s.get(R.string.bridge_style_key, m.groupValues[1]) },
    BridgeRule(Regex("^El valor «(.*?)» de «(.*?)» no es válido")) { m, s ->
        s.get(R.string.bridge_style_value, m.groupValues[1], m.groupValues[2])
    },
    BridgeRule(Regex("^El color «(.*?)» no es válido")) { m, s -> s.get(R.string.bridge_style_color, m.groupValues[1]) },
    BridgeRule(Regex("^La fuente «(.*?)» no está en esta página")) { m, s -> s.get(R.string.bridge_font_missing, m.groupValues[1]) },
    BridgeRule(Regex("^La fuente «(.*?)» no tiene negrita ni cursiva")) { m, s -> s.get(R.string.bridge_font_no_variants, m.groupValues[1]) },
    BridgeRule(Regex("^La fuente elegida no puede mostrar el carácter (\\S+?):")) { m, s -> s.get(R.string.bridge_font_char, m.groupValues[1]) },
    simple("Los tramos de estilo se solapan", R.string.bridge_style_overlap),
    simple("El tamaño de letra debe estar entre 1 y 1000 pt", R.string.bridge_style_size),
    simple("No se pudo leer el archivo de fuente", R.string.bridge_font_read),
    simple("El archivo no es una fuente TrueType u OpenType válida", R.string.bridge_font_invalid),
    simple("La fuente no declara una licencia libre", R.string.bridge_font_license),
    simple("Esta familia de fuentes no se puede incrustar", R.string.bridge_font_excluded),
    simple("No se pudo leer el estilo del párrafo", R.string.bridge_style_read),
    simple("No hay páginas seleccionadas", R.string.bridge_no_pages),
    simple("Escribe el texto del párrafo", R.string.bridge_text_blank),
    simple("Los márgenes deben ser cero o más", R.string.bridge_margins_negative),
    simple("La posición de la firma no es válida", R.string.bridge_sign_position),
    simple("No se pudo leer la imagen de la firma", R.string.bridge_sign_image),
    simple("No se pudo añadir la firma", R.string.bridge_sign_add),
    simple("No se pudo añadir la marca de agua", R.string.bridge_watermark_add),
    simple("No se pudo numerar las páginas", R.string.bridge_numbering),
    simple("No se pudo recortar", R.string.bridge_crop),
    simple("No se pudo aplanar", R.string.bridge_flatten),
    simple("No se pudo cambiar el tamaño", R.string.bridge_resize),
    simple("No se pudo reposicionar una anotación", R.string.bridge_annot_move),
    simple("El tamaño de página no es válido", R.string.bridge_page_size_invalid),
    simple("No hay anotaciones que guardar", R.string.bridge_no_annots),
    simple("La página no existe", R.string.bridge_page_gone),
    simple("Escribe una contraseña para proteger el PDF", R.string.bridge_protect_password),
    simple("Las zonas a censurar no son válidas", R.string.bridge_redact_zones),
    simple("No se pudo leer las zonas a censurar", R.string.bridge_redact_zones_read),
    simple("Los metadatos no son válidos", R.string.bridge_metadata_invalid),
    simple("No se pudo marcar la zona", R.string.bridge_mark_zone),
    simple("No se pudieron borrar los metadatos", R.string.bridge_metadata_clear),
    simple("El nombre del metadato no es válido", R.string.bridge_metadata_name),
    simple("No se pudo guardar el metadato", R.string.bridge_metadata_set),
    simple("No se pudo obtener aleatoriedad segura", R.string.bridge_random),
    simple("El número de página no es válido", R.string.bridge_page_number_invalid),
    simple("No se pudo leer la lista de páginas", R.string.bridge_page_list),
    simple("No se pudo proteger el PDF", R.string.err_protect_failed),
    simple("No se pudo guardar el PDF", R.string.err_save_pdf),
    simple("No se pudo abrir el PDF", R.string.err_open_pdf),
    simple("El PDF está protegido: introduce la contraseña", R.string.err_pdf_locked)
)

private fun translateBridge(m: String, s: Strings): String? {
    if (s.locale.language == "es") return null
    for (rule in BRIDGE_RULES) {
        val match = rule.pattern.find(m) ?: continue
        return rule.build(match, s)
    }
    return null
}

private val SPANISH_HINT = Regex("[áéíóúñ¿¡]|^(No |Se |El |La |Los |Las |Esta |Este |Selecciona|Elige|Introduce|Espera|Revisa|Usa|Escribe|Dibuja|Indica|Activa|Añade|Anotación|Ha |Error al|Error abriendo)")

/** User-facing text for an engine/English [message]; our own messages pass through; unknown English -> generic. */
fun friendlyMessage(message: String?, strings: Strings = AppText): String {
    val m = message?.trim().orEmpty()
    if (m.isEmpty()) return strings.get(R.string.err_generic)
    RULES.firstOrNull { it.first(m) }?.let { return strings.get(it.second) }
    translateBridge(m, strings)?.let { return it }
    return if (SPANISH_HINT.containsMatchIn(m)) m else strings.get(R.string.err_generic)
}

fun friendlyError(t: Throwable, strings: Strings = AppText): String = when {
    t is OutOfMemoryError -> strings.get(R.string.err_oom)
    t is UserFacingException && !t.message.isNullOrBlank() -> t.message!!
    else -> friendlyMessage(t.message, strings)
}

/** Logs the full detail and returns the user-facing message. */
fun reportError(tag: String, t: Throwable): String {
    Log.w(tag, "Tool error: ${t.message}", t)
    return friendlyError(t)
}
