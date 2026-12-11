package com.pdfcraft.mobile.settings

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.annotation.StringRes
import com.pdfcraft.mobile.R
import java.util.Locale

/**
 * App language (S20): follow the system, or force one of the four shipped languages.
 * [tag] is the BCP-47 tag handed to the platform; null for [SYSTEM].
 */
enum class AppLanguage(val stored: String, val tag: String?, @StringRes val labelRes: Int) {
    SYSTEM("system", null, R.string.language_system),
    SPANISH("es", "es", R.string.lang_name_es),
    ENGLISH("en", "en", R.string.lang_name_en),
    PORTUGUESE_BR("pt-BR", "pt-BR", R.string.lang_name_pt),
    FRENCH("fr", "fr", R.string.lang_name_fr);

    companion object {
        /** Parses a persisted value; anything unknown or missing falls back to [SYSTEM]. */
        fun fromStored(value: String?): AppLanguage = entries.firstOrNull { it.stored == value } ?: SYSTEM

        /** Choice for a platform locale tag (matched by language); unsupported or blank -> [SYSTEM]. */
        fun fromLocaleTag(tag: String?): AppLanguage {
            val language = tag.orEmpty().substringBefore('-').substringBefore('_').lowercase()
            return entries.firstOrNull { it.tag != null && it.tag.substringBefore('-') == language } ?: SYSTEM
        }
    }
}

/** Tag of the resources shown: the explicit choice, else the system language when shipped, else English. */
fun resolveLanguageTag(language: AppLanguage, systemLanguage: String?): String {
    language.tag?.let { return it }
    return AppLanguage.fromLocaleTag(systemLanguage).tag ?: "en"
}

/**
 * Process default locale for [language] on API 26-32: the forced language, else [systemLocale]
 * (the system's own locale, read from the unwrapped base configuration) so switching back to
 * Sistema undoes an earlier forced Locale.setDefault.
 */
fun defaultLocaleFor(language: AppLanguage, systemLocale: Locale): Locale =
    language.tag?.let { Locale.forLanguageTag(it) } ?: systemLocale

/**
 * Persists the language and applies it. API 33+: the platform's per-app locale (LocaleManager,
 * declared in res/xml/locales_config.xml) which also recreates the Activity. API 26-32: stored in
 * SharedPreferences, applied by [wrap] in MainActivity.attachBaseContext, followed by recreate().
 */
object LanguageStore {
    private const val PREFS = "pdfcraft_settings"
    private const val KEY = "language"

    fun load(context: Context): AppLanguage {
        if (Build.VERSION.SDK_INT >= 33) {
            val locales = context.getSystemService(LocaleManager::class.java).applicationLocales
            return languageFrom(Build.VERSION.SDK_INT, if (locales.isEmpty) null else locales[0].toLanguageTag(), null)
        }
        return languageFrom(Build.VERSION.SDK_INT, null, context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))
    }

    /**
     * Pure part of [load]: API 33+ reads the first per-app locale tag (null when none is set),
     * older APIs the persisted value.
     */
    fun languageFrom(sdk: Int, applicationLocaleTag: String?, stored: String?): AppLanguage =
        if (sdk >= 33) {
            if (applicationLocaleTag.isNullOrEmpty()) AppLanguage.SYSTEM else AppLanguage.fromLocaleTag(applicationLocaleTag)
        } else {
            AppLanguage.fromStored(stored)
        }

    fun set(activity: Activity, language: AppLanguage) {
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, language.stored).apply()
        if (Build.VERSION.SDK_INT >= 33) {
            activity.getSystemService(LocaleManager::class.java).applicationLocales =
                language.tag?.let { LocaleList.forLanguageTags(it) } ?: LocaleList.getEmptyLocaleList()
        } else {
            activity.recreate()
        }
    }

    /** API 26-32: base context carrying the stored language (unchanged for System and on API 33+). */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= 33) return base
        val language = load(base)
        // The base context is not wrapped yet: its configuration carries the system locale.
        val locale = defaultLocaleFor(language, base.resources.configuration.locales[0])
        Locale.setDefault(locale)
        if (language.tag == null) return base
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }
}
