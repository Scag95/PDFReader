package com.pdfcraft.mobile.util

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.pdfcraft.mobile.R

/** Share / open-with / copy helpers for content URIs (tool outputs, MediaStore files). */
object UriActions {
    fun share(context: Context, uri: Uri, mimeType: String, title: String = AppText.get(R.string.chooser_share)) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            // ClipData lets the share sheet read the display name instead of falling back to the path.
            clipData = ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }

    fun openWith(context: Context, uri: Uri, mimeType: String) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(Intent.createChooser(intent, AppText.get(R.string.chooser_open_with)))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, AppText.get(R.string.no_app_to_open), Toast.LENGTH_SHORT).show()
        }
    }

    fun copyUriToUri(context: Context, source: Uri, dest: Uri) {
        val input = context.contentResolver.openInputStream(source) ?: userError(AppText.get(R.string.err_read_file))
        input.use { i ->
            context.contentResolver.openOutputStream(dest)?.use { o -> i.copyTo(o) }
                ?: userError(AppText.get(R.string.err_write_dest))
        }
    }
}
