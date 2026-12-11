package com.pdfcraft.mobile.reader

import android.content.Context

/** Global reader settings (reading mode, layout). Separate prefs file from the recents. */
object ReaderSettings {
    private const val FILE = "pdfcraft_reader_prefs"

    fun loadMode(context: Context): ReadingMode =
        ReadingMode.fromName(context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString("mode", null))

    fun saveMode(context: Context, mode: ReadingMode) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("mode", mode.name).apply()
    }

    fun loadLayout(context: Context): ReaderLayout =
        ReaderLayout.fromName(context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString("layout", null))

    fun saveLayout(context: Context, layout: ReaderLayout) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("layout", layout.name).apply()
    }
}

/** Per-document bookmarks, keyed by [bookmarkKeys] (content id first, path as fallback). */
object BookmarkStore {
    private const val FILE = "pdfcraft_bookmarks_prefs"

    /** Bookmarks stored under the first of `keys` that has an entry. */
    fun load(context: Context, keys: List<String>): List<ReaderBookmark> {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        for (k in keys) {
            val raw = prefs.getString(k, null) ?: continue
            return deserializeBookmarks(raw)
        }
        return emptyList()
    }

    /** Stores under the preferred (first) key; an empty list removes the entry. */
    fun save(context: Context, keys: List<String>, list: List<ReaderBookmark>) {
        val key = keys.firstOrNull() ?: return
        val edit = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
        if (list.isEmpty()) edit.remove(key) else edit.putString(key, serializeBookmarks(list))
        edit.apply()
    }
}
