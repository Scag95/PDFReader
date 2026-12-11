package com.pdfcraft.mobile.reader

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.pdfcraft.mobile.model.AppScreen
import com.pdfcraft.mobile.model.OpenPdfDocument
import com.pdfcraft.mobile.nativebridge.PdfCraftBridge

/**
 * Viewer state that must survive Activity recreation (theme change…): current screen, open
 * document (native handle stays open), current page, reading mode and layout. The handle is
 * closed when the document is replaced/closed or when the ViewModel is cleared.
 */
class ReaderViewModel(app: Application) : AndroidViewModel(app) {
    var screen by mutableStateOf(AppScreen.HOME)
    var openDoc by mutableStateOf<OpenPdfDocument?>(null)
        private set

    /** 0-based current page of the open document. */
    var currentPage by mutableIntStateOf(0)

    var mode by mutableStateOf(ReaderSettings.loadMode(app))
        private set
    var layout by mutableStateOf(ReaderSettings.loadLayout(app))
        private set

    fun chooseMode(m: ReadingMode) {
        mode = m
        ReaderSettings.saveMode(getApplication(), m)
    }

    fun chooseLayout(l: ReaderLayout) {
        layout = l
        ReaderSettings.saveLayout(getApplication(), l)
    }

    /** Replaces the open document, closing the previous native handle. */
    fun setDocument(doc: OpenPdfDocument) {
        openDoc?.let { if (it.handle != doc.handle) PdfCraftBridge.close(it.handle) }
        openDoc = doc
        currentPage = 0
    }

    fun closeDocument() {
        openDoc?.let { PdfCraftBridge.close(it.handle) }
        openDoc = null
        currentPage = 0
    }

    override fun onCleared() {
        closeDocument()
    }
}
