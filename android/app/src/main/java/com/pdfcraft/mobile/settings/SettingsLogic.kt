package com.pdfcraft.mobile.settings

import android.content.Context
import java.util.Locale

/** User-selectable theme (S4): follow the system, or force Arena light / dark. */
enum class ThemeMode(val label: String, val stored: String) {
    SYSTEM("Sistema", "system"),
    LIGHT("Claro", "light"),
    DARK("Oscuro", "dark");

    /** Whether the dark Arena scheme applies, given the system's dark flag. */
    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK -> true
    }

    companion object {
        /** Parses a persisted value; anything unknown or missing falls back to [SYSTEM]. */
        fun fromStored(value: String?): ThemeMode = entries.firstOrNull { it.stored == value } ?: SYSTEM
    }
}

/** Human-readable cache size ("0 KB", "512 KB", "62,4 MB", "1,5 GB"), Spanish decimal comma. */
fun formatCacheSize(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "${kb.toInt().coerceAtLeast(1)} KB"
    val mb = kb / 1024.0
    val es = Locale.Builder().setLanguage("es").setRegion("ES").build()
    return if (mb < 1024.0) String.format(es, "%.1f MB", mb) else String.format(es, "%.1f GB", mb / 1024.0)
}

/** Persists the theme choice in SharedPreferences. */
object ThemeStore {
    private const val PREFS = "pdfcraft_settings"
    private const val KEY = "theme_mode"

    fun load(context: Context): ThemeMode =
        ThemeMode.fromStored(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))

    fun save(context: Context, mode: ThemeMode) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, mode.stored).apply()
    }
}
