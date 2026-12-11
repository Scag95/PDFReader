package com.pdfcraft.mobile.util

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import java.util.Locale

/**
 * Source of translated text for code that has no composition (pure helpers, tool sessions, toasts).
 * In Compose prefer `stringResource` / `pluralStringResource`; unit tests pass a fake.
 */
interface Strings {
    fun get(@StringRes id: Int, vararg args: Any): String
    fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): String

    /** Locale of the shown language, for number and date formatting. */
    val locale: Locale
}

class ContextStrings(private val context: Context) : Strings {
    override fun get(id: Int, vararg args: Any): String = context.getString(id, *args)
    override fun plural(id: Int, count: Int, vararg args: Any): String =
        context.resources.getQuantityString(id, count, *args)

    override val locale: Locale get() = context.resources.configuration.locales[0]
}

/**
 * Resource-free stand-in used until [AppText] is attached: every text is the English generic error
 * (the only safe wording without knowing the id), plurals show the bare count.
 */
private object UnattachedStrings : Strings {
    private const val GENERIC = "An unexpected error occurred while processing the file"
    override fun get(id: Int, vararg args: Any): String = GENERIC
    override fun plural(id: Int, count: Int, vararg args: Any): String = count.toString()
    override val locale: Locale get() = Locale.getDefault()
}

/**
 * Process-wide [Strings] for non-composable code (tool sessions run outside composition). It is
 * re-pointed by MainActivity on every (re)creation, so it always follows the chosen language.
 * Before the first attach it answers with [UnattachedStrings] instead of throwing.
 */
object AppText : Strings {
    @Volatile
    private var delegate: Strings? = null

    /** Uses a configuration context of the application (never keeps the Activity alive). */
    fun attach(activity: Context) {
        val config = Configuration(activity.resources.configuration)
        delegate = ContextStrings(activity.applicationContext.createConfigurationContext(config))
    }

    /** Replaces the source (JVM unit tests install a resource-file backed [Strings]). */
    fun install(strings: Strings) { delegate = strings }

    /** Back to the unattached state (JVM tests of the fallback). */
    internal fun detach() { delegate = null }

    // Never throw: AppText is used inside error handling, which may run before MainActivity.onCreate attaches it.
    private fun d(): Strings = delegate ?: UnattachedStrings

    override fun get(id: Int, vararg args: Any): String = d().get(id, *args)
    override fun plural(id: Int, count: Int, vararg args: Any): String = d().plural(id, count, *args)
    override val locale: Locale get() = d().locale
}
