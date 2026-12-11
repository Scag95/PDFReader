package com.pdfcraft.mobile.ui.tools

import com.pdfcraft.mobile.nativebridge.PdfRect

/*
 * Pure helpers of the Seguridad tools (Proteger, Desbloquear, Censurar, Metadatos): coordinate
 * mapping of the redaction marks, password / permission rules and metadata text handling.
 */

// ---------- Censurar: preview -> displayed-page points ----------

/** A rectangle as fractions (0..1) of the displayed page, origin top-left; corners in any order. */
data class FracRect(val x0: Float, val y0: Float, val x1: Float, val y1: Float)

/** Marks smaller than this fraction of the page (either side) are taps, not marks. */
private const val MIN_MARK_FRACTION = 0.005f

/**
 * Converts a rectangle dragged on the page preview into displayed-page points (x0 < x1, y0 < y1,
 * origin top-left of the page as shown, the size [dispW] x [dispH] being what `pageSizes()`
 * returns), or null when it is too small. No flip and no rotation: the native side maps these
 * points to user space with the page's /Rotate, CropBox/MediaBox origin and /UserUnit.
 */
fun previewRectToDisplay(r: FracRect, dispW: Float, dispH: Float): PdfRect? {
    val fx0 = minOf(r.x0, r.x1).coerceIn(0f, 1f)
    val fx1 = maxOf(r.x0, r.x1).coerceIn(0f, 1f)
    val fy0 = minOf(r.y0, r.y1).coerceIn(0f, 1f)
    val fy1 = maxOf(r.y0, r.y1).coerceIn(0f, 1f)
    if (fx1 - fx0 < MIN_MARK_FRACTION || fy1 - fy0 < MIN_MARK_FRACTION) return null
    return PdfRect(fx0 * dispW, fy0 * dispH, fx1 * dispW, fy1 * dispH)
}

/** (pages, rects) arrays for `nativeRedact`: pages[i] 0-based, 4 floats per mark. */
fun encodeRedactMarks(marks: List<Pair<Int, PdfRect>>): Pair<IntArray, FloatArray> {
    val pages = IntArray(marks.size) { marks[it].first }
    val rects = FloatArray(marks.size * 4)
    marks.forEachIndexed { i, (_, r) ->
        rects[i * 4] = r.x0; rects[i * 4 + 1] = r.y0; rects[i * 4 + 2] = r.x1; rects[i * 4 + 3] = r.y1
    }
    return pages to rects
}

data class RedactReport(
    val glyphs: Int, val imagesRemoved: Int, val imagesCleared: Int,
    val pathsRemoved: Int, val pathsClipped: Int, val marks: Int
)

/** Parses "glyphs=N;images_removed=N;…;marks=N"; null if it is not a report. */
fun parseRedactReport(raw: String?): RedactReport? {
    if (raw.isNullOrBlank()) return null
    val m = raw.split(';').mapNotNull { part ->
        val i = part.indexOf('=')
        if (i <= 0) null else part.substring(0, i).trim() to part.substring(i + 1).trim().toIntOrNull()
    }.toMap()
    if (m.isEmpty() || m.values.any { it == null }) return null
    fun v(k: String) = m[k] ?: 0
    return RedactReport(v("glyphs"), v("images_removed"), v("images_cleared"), v("paths_removed"), v("paths_clipped"), v("marks"))
}

private fun plural(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "$n $many"

fun describeRedactReport(r: RedactReport): String = listOf(
    plural(r.marks, "marca", "marcas"),
    "Texto: " + plural(r.glyphs, "carácter eliminado", "caracteres eliminados"),
    "Imágenes: " + plural(r.imagesRemoved, "eliminada", "eliminadas") + ", " +
        plural(r.imagesCleared, "borrada en parte", "borradas en parte"),
    "Trazos: " + plural(r.pathsRemoved, "eliminado", "eliminados") + ", " +
        plural(r.pathsClipped, "recortado", "recortados")
).joinToString(" · ")

// ---------- Proteger: passwords and permissions ----------

/** The three permissions of "Proteger"; everything is allowed by default. */
data class Permissions(val print: Boolean = true, val copy: Boolean = true, val modify: Boolean = true) {
    val restricts: Boolean get() = !(print && copy && modify)

    /** Spanish verbs of the blocked actions, in toggle order. */
    val blocked: List<String>
        get() = buildList {
            if (!print) add("imprimir")
            if (!copy) add("copiar")
            if (!modify) add("modificar")
        }
}

/** Owner password sent to the engine: the user password when none is given. */
fun effectiveOwner(user: String, owner: String): String = if (owner.isBlank()) user else owner

/**
 * The one rule for the owner password sent to `nativeProtect`: nothing restricted → no separate owner
 * password (empty; the engine falls back to the user password, so a hidden field value is never
 * sent); restricting → exactly as typed (passwords are never trimmed), blank → the user password.
 */
fun ownerPasswordToSend(user: String, owner: String, permissions: Permissions): String =
    if (permissions.restricts) effectiveOwner(user, owner) else ""

/** Why "Metadatos" cannot run yet: the real load error if loading failed, else the wait message; null once loaded. */
fun metadataLoadBlock(loaded: Boolean, loadError: String?): String? = when {
    loaded -> null
    loadError != null -> loadError
    else -> "Espera a que se lean los metadatos"
}

enum class OwnerAdvice { NONE, SAME_AS_USER }

/** Restrictions only hold against someone who knows the user password if the owner password differs from it. */
fun ownerAdvice(user: String, owner: String, permissions: Permissions): OwnerAdvice =
    if (permissions.restricts && effectiveOwner(user, owner) == user) OwnerAdvice.SAME_AS_USER else OwnerAdvice.NONE

/** Spanish error blocking "Proteger", or null when the input is valid. */
fun validateProtect(user: String, confirm: String, owner: String, permissions: Permissions): String? = when {
    user.isEmpty() -> "Escribe una contraseña"
    user != confirm -> "Las contraseñas no coinciden"
    else -> null
}

// ---------- Metadatos ----------

data class PdfMetadata(
    val title: String = "", val author: String = "", val subject: String = "", val keywords: String = "",
    val creator: String = "", val producer: String = "", val creationDate: String = "", val modDate: String = ""
)

/** Parses the "Key\tValue" lines of `nativeGetMetadata`; unknown keys and malformed lines are skipped. */
fun parseMetadata(raw: String?): PdfMetadata {
    if (raw.isNullOrEmpty()) return PdfMetadata()
    val map = HashMap<String, String>()
    for (line in raw.split('\n')) {
        val l = line.trimEnd('\r')
        val i = l.indexOf('\t')
        if (i <= 0) continue
        map[l.substring(0, i)] = l.substring(i + 1)
    }
    fun g(k: String) = map[k].orEmpty()
    return PdfMetadata(
        g("Title"), g("Author"), g("Subject"), g("Keywords"),
        g("Creator"), g("Producer"), g("CreationDate"), g("ModDate")
    )
}

/** (key, value) pairs of the four editable fields that differ from [orig]; an empty value clears the key. */
fun metadataChanges(orig: PdfMetadata, title: String, author: String, subject: String, keywords: String): List<Pair<String, String>> =
    listOf(
        Triple("Title", orig.title, title), Triple("Author", orig.author, author),
        Triple("Subject", orig.subject, subject), Triple("Keywords", orig.keywords, keywords)
    ).filter { it.second != it.third }.map { it.first to it.third }

private val PDF_DATE = Regex("^D:(\\d{4})(\\d{2})(\\d{2})(?:(\\d{2})(\\d{2}))?")

/** "D:20240102030405+01'00'" -> "2024-01-02 03:04"; anything else is returned unchanged. */
fun formatPdfDate(raw: String): String {
    val m = PDF_DATE.find(raw) ?: return raw
    val (y, mo, d, h, mi) = m.destructured
    return if (h.isEmpty()) "$y-$mo-$d" else "$y-$mo-$d $h:$mi"
}
