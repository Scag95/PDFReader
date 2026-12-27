package com.pdfcraft.mobile.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.model.RecentPdfEntry
import java.io.File
import java.io.FileOutputStream

object PdfFileHelper {
    private const val PREFS_NAME = "pdfcraft_recent_prefs"
    private const val KEY_RECENTS = "recent_entries_v2"
    private const val MAX_RECENTS = 20

    fun getFileName(context: Context, uri: Uri): String {
        if (uri.scheme == "content") {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { AppText.get(R.string.default_file_name) } ?: AppText.get(R.string.default_file_name)
    }

    fun copyUriToLocalFile(context: Context, uri: Uri, displayName: String): File {
        val target = openedCopyFile(File(context.filesDir, "opened_pdfs"), displayName, System.currentTimeMillis())
        target.parentFile?.mkdirs()
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(target).use { output ->
                input.copyTo(output)
            }
        } ?: userError(AppText.get(R.string.err_read_selected))
        return target
    }

    fun copyFileToUri(context: Context, source: File, destUri: Uri) {
        context.contentResolver.openOutputStream(destUri)?.use { output ->
            source.inputStream().use { input ->
                input.copyTo(output)
            }
        } ?: userError(AppText.get(R.string.err_write_dest))
    }

    /**
     * Internal copy of an opened PDF: the timestamp goes in the folder so the file keeps the original
     * name, which is what share targets that read the URI path (and the share sheet) show.
     */
    internal fun openedCopyFile(openedDir: File, displayName: String, timestamp: Long): File {
        val safeName = displayName.trim().replace(Regex("[/\\\\\\x00-\\x1F]"), "_").ifBlank { "document.pdf" }
        return File(File(openedDir, timestamp.toString()), safeName)
    }

    fun createTempOutputFile(context: Context, baseName: String, suffix: String): File =
        exportFile(File(context.cacheDir, "exports"), baseName, suffix, System.currentTimeMillis())
            .also { it.parentFile?.mkdirs() }

    /** The timestamp goes in the folder, not the name: exports stay unique and the user sees a clean name. */
    internal fun exportFile(exportsDir: File, baseName: String, suffix: String, timestamp: Long): File {
        val cleanBase = baseName.removeSuffix(".pdf").replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(File(exportsDir, timestamp.toString()), "${cleanBase}_$suffix.pdf")
    }

    fun saveCoverThumbnail(context: Context, pdfFile: File, bitmap: Bitmap): String? {
        return try {
            val dir = File(context.filesDir, "thumbs").apply { mkdirs() }
            val thumbFile = File(dir, "${pdfFile.absolutePath.hashCode()}.png")
            FileOutputStream(thumbFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 90, out)
            }
            thumbFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Content URI for one of our internal copies that reports [displayName] to the receiving app:
     * copies made before 1.0.6 are called `<timestamp>_<sanitized name>`, which must not leak out.
     */
    fun uriFor(context: Context, file: File, displayName: String): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file, displayName)

    fun sharePdf(
        context: Context,
        file: File,
        displayName: String,
        title: String = AppText.get(R.string.chooser_share_pdf)
    ) {
        val uri = uriFor(context, file, displayName)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            // ClipData lets the share sheet read the display name instead of falling back to the path.
            clipData = ClipData.newRawUri(displayName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }

    fun openPdfWith(context: Context, file: File, displayName: String) {
        val uri = uriFor(context, file, displayName)
        UriActions.openWith(context, uri, "application/pdf")
    }

    fun saveRecent(
        context: Context,
        file: File,
        displayName: String,
        pageCount: Int,
        thumbPath: String?
    ) {
        val existing = loadRecents(context).filterNot { it.filePath == file.absolutePath }.toMutableList()
        existing.add(
            0,
            RecentPdfEntry(
                filePath = file.absolutePath,
                displayName = displayName,
                openedAtMillis = System.currentTimeMillis(),
                pageCount = pageCount,
                fileSizeBytes = file.length(),
                thumbPath = thumbPath
            )
        )
        val trimmed = existing.take(MAX_RECENTS)
        val serialized = trimmed.joinToString("\n") {
            listOf(
                it.openedAtMillis.toString(),
                it.pageCount.toString(),
                it.fileSizeBytes.toString(),
                it.displayName.replace("|", " "),
                it.filePath,
                it.thumbPath.orEmpty()
            ).joinToString("|")
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECENTS, serialized)
            .apply()
    }

    fun loadRecents(context: Context): List<RecentPdfEntry> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_RECENTS, null) ?: return emptyList()
        return raw.lines()
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val parts = line.split("|")
                if (parts.size >= 5) {
                    val file = File(parts[4])
                    if (file.exists()) {
                        val thumb = parts.getOrNull(5)?.takeIf { it.isNotBlank() && File(it).exists() }
                        RecentPdfEntry(
                            filePath = parts[4],
                            displayName = parts[3],
                            openedAtMillis = parts[0].toLongOrNull() ?: 0L,
                            pageCount = parts[1].toIntOrNull() ?: 0,
                            fileSizeBytes = parts[2].toLongOrNull() ?: file.length(),
                            thumbPath = thumb
                        )
                    } else null
                } else null
            }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        val kb = bytes / 1024.0
        return if (kb < 1024.0) {
            "${kb.toInt().coerceAtLeast(1)} KB"
        } else {
            String.format(java.util.Locale.getDefault(), "%.1f MB", kb / 1024.0)
        }
    }
}
