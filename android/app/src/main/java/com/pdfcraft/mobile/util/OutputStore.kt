package com.pdfcraft.mobile.util

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.pdfcraft.mobile.R
import java.io.File

/** A file produced by a tool (PDF or image). [file] is set only for the API 26-28 fallback. */
data class OutputEntry(
    val name: String,
    val uri: Uri,
    val sizeBytes: Long,
    val mimeType: String,
    val dateMillis: Long,
    val file: File? = null
) {
    val isPdf: Boolean get() = mimeType == "application/pdf"
    val isImage: Boolean get() = mimeType.startsWith("image/")
}

/**
 * Persists tool outputs.
 *
 * - API 29+: `Download/PdfCraft` via MediaStore.Downloads (no permission needed).
 * - API 26-28: app-specific external dir `Android/data/<pkg>/files/PdfCraft` (no permission needed).
 */
object OutputStore {
    const val FOLDER = "PdfCraft"
    /** Spanish label kept for screens not yet moved to [displayLocation]. */
    const val DISPLAY_LOCATION = "Descargas/PdfCraft"
    /** Name of the save folder as shown to the user (translated; the physical folder is always Download/[FOLDER]). */
    fun displayLocation(strings: Strings = AppText): String = strings.get(R.string.save_location)

    /** Copies [source] to the output folder as `<base>_<suffix>.<ext>` (unique, `_2`, `_3`… if taken). */
    fun save(
        context: Context,
        source: File,
        baseName: String,
        suffix: String,
        extension: String = "pdf",
        mimeType: String = mimeForExtension(extension)
    ): OutputEntry {
        val clean = baseName.substringBeforeLast('.', baseName)
            .replace(Regex("[^\\p{L}\\p{N}._-]"), "_").trim('_').ifEmpty { AppText.get(R.string.default_file_base) }
        val taken = list(context).map { it.name }.toSet()
        var name = "${clean}_$suffix.$extension"
        var n = 2
        while (name in taken) name = "${clean}_${suffix}_${n++}.$extension"

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: userError(AppText.get(R.string.err_create_download_file))
            try {
                resolver.openOutputStream(uri)?.use { out -> source.inputStream().use { it.copyTo(out) } }
                    ?: userError(AppText.get(R.string.err_write_file))
                resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            OutputEntry(name, uri, source.length(), mimeType, System.currentTimeMillis())
        } else {
            val target = File(fallbackDir(context), name)
            source.copyTo(target, overwrite = false)
            entryForFile(context, target)
        }
    }

    /** Lists outputs, newest first. */
    fun list(context: Context): List<OutputEntry> {
        val result = mutableListOf<OutputEntry>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val projection = arrayOf(
                MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME, MediaStore.Downloads.SIZE,
                MediaStore.Downloads.MIME_TYPE, MediaStore.Downloads.DATE_MODIFIED
            )
            val selection = "${MediaStore.Downloads.RELATIVE_PATH} LIKE ? AND ${MediaStore.Downloads.IS_PENDING} = 0"
            val args = arrayOf("${Environment.DIRECTORY_DOWNLOADS}/$FOLDER%")
            try {
                context.contentResolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, projection, selection, args,
                    "${MediaStore.Downloads.DATE_MODIFIED} DESC"
                )?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLong(0)
                        result += OutputEntry(
                            name = c.getString(1) ?: continue,
                            uri = Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id.toString()),
                            sizeBytes = c.getLong(2),
                            mimeType = c.getString(3) ?: "application/octet-stream",
                            dateMillis = c.getLong(4) * 1000L
                        )
                    }
                }
            } catch (_: Exception) {
            }
        } else {
            fallbackDir(context).listFiles()?.filter { it.isFile }?.forEach { result += entryForFile(context, it) }
        }
        return result.sortedByDescending { it.dateMillis }
    }

    /** Deletes an output. Returns false when the system refuses (e.g. file owned by another install). */
    fun delete(context: Context, entry: OutputEntry): Boolean = try {
        if (entry.file != null) entry.file.delete()
        else context.contentResolver.delete(entry.uri, null, null) > 0
    } catch (_: Exception) {
        false
    }

    fun mimeForExtension(ext: String): String = when (ext.lowercase()) {
        "pdf" -> "application/pdf"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        else -> "application/octet-stream"
    }

    private fun fallbackDir(context: Context): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(base, FOLDER).apply { mkdirs() }
    }

    private fun entryForFile(context: Context, file: File) = OutputEntry(
        name = file.name,
        uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file),
        sizeBytes = file.length(),
        mimeType = mimeForExtension(file.extension),
        dateMillis = file.lastModified(),
        file = file
    )
}
