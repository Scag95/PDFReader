package com.pdfcraft.mobile.settings

import android.content.Context
import androidx.annotation.StringRes
import com.pdfcraft.mobile.R

/** User-selectable colour palette (S21). Each static palette has a light and a dark scheme (ui/theme/Palettes.kt). */
enum class AppPalette(@StringRes val labelRes: Int, val stored: String) {
    ARENA(R.string.palette_arena, "arena"),
    SALVIA(R.string.palette_salvia, "salvia"),
    AZUL_NIEBLA(R.string.palette_azul_niebla, "azul_niebla"),
    ARCILLA(R.string.palette_arcilla, "arcilla"),
    MORA(R.string.palette_mora, "mora"),
    GRAFITO_TURQUESA(R.string.palette_grafito_turquesa, "grafito_turquesa"),
    /** Material You; needs Android 12+ (API 31), Arena otherwise. */
    DINAMICO(R.string.palette_dynamic, "dynamic");

    /** The palette actually drawn on [sdkInt]: Color dinámico falls back to Arena below Android 12. */
    fun effective(sdkInt: Int): AppPalette = if (this == DINAMICO && !isDynamicSupported(sdkInt)) ARENA else this

    companion object {
        /** Color dinámico (Material You); drawn as Arena below Android 12 via [effective]. */
        val DEFAULT = DINAMICO
        private const val DYNAMIC_MIN_SDK = 31

        fun isDynamicSupported(sdkInt: Int): Boolean = sdkInt >= DYNAMIC_MIN_SDK

        /** Parses a persisted value; anything unknown or missing falls back to [DEFAULT] (Color dinámico). */
        fun fromStored(value: String?): AppPalette = entries.firstOrNull { it.stored == value } ?: DEFAULT
    }
}

/** Persists the palette choice in SharedPreferences. */
object PaletteStore {
    private const val PREFS = "pdfcraft_settings"
    private const val KEY = "palette"

    fun load(context: Context): AppPalette =
        AppPalette.fromStored(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))

    fun save(context: Context, palette: AppPalette) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, palette.stored).apply()
    }
}
