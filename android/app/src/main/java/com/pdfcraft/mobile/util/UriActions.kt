package com.pdfcraft.mobile.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/** Share / open-with / copy helpers for content URIs (tool outputs, MediaStore files). */
object UriActions {
    fun share(context: Context, uri: Uri, mimeType: String, title: String = "Compartir") {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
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
            context.startActivity(Intent.createChooser(intent, "Abrir con"))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No hay ninguna app para abrir este archivo", Toast.LENGTH_SHORT).show()
        }
    }

    fun copyUriToUri(context: Context, source: Uri, dest: Uri) {
        val input = context.contentResolver.openInputStream(source) ?: error("No se pudo leer el archivo")
        input.use { i ->
            context.contentResolver.openOutputStream(dest)?.use { o -> i.copyTo(o) }
                ?: error("No se pudo guardar en el destino seleccionado")
        }
    }
}
