package com.pdfcraft.mobile.util

import com.pdfcraft.mobile.R
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * A [Strings] backed by the real res/values-xx/strings.xml files, so JVM tests assert the shipped
 * texts of one language without Android (ids are mapped to names through the generated R class).
 */
class XmlStrings(valuesDir: String, override val locale: Locale) : Strings {
    private val strings = HashMap<String, String>()
    private val plurals = HashMap<String, Map<String, String>>()

    init {
        // Untranslatable entries (brand, language names, "A4"…) live only in values/.
        load("values")
        if (valuesDir != "values") load(valuesDir)
    }

    private fun load(dir: String) {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/$dir/strings.xml"))
        val root = doc.documentElement.childNodes
        for (i in 0 until root.length) {
            val n = root.item(i)
            when (n.nodeName) {
                "string" -> strings[n.attributes.getNamedItem("name").nodeValue] = unescape(n.textContent)
                "plurals" -> {
                    val items = HashMap<String, String>()
                    for (j in 0 until n.childNodes.length) {
                        val item = n.childNodes.item(j)
                        if (item.nodeName == "item") items[item.attributes.getNamedItem("quantity").nodeValue] = unescape(item.textContent)
                    }
                    plurals[n.attributes.getNamedItem("name").nodeValue] = items
                }
            }
        }
    }

    private fun unescape(s: String) = s.replace(Regex("\\\\(.)")) { if (it.groupValues[1] == "n") "\n" else it.groupValues[1] }

    private fun nameOf(cls: Class<*>, id: Int): String = cls.fields.first { it.getInt(null) == id }.name

    override fun get(id: Int, vararg args: Any): String =
        String.format(locale, strings.getValue(nameOf(R.string::class.java, id)), *args)

    override fun plural(id: Int, count: Int, vararg args: Any): String {
        val items = plurals.getValue(nameOf(R.plurals::class.java, id))
        val template = if (isOne(count)) items["one"] ?: items.getValue("other") else items.getValue("other")
        return String.format(locale, template, *args)
    }

    // CLDR integer rule for "one": fr and pt (incl. pt-BR) use i = 0..1; en and es use n = 1.
    private fun isOne(count: Int): Boolean = when (locale.language) {
        "fr", "pt" -> count == 0 || count == 1
        else -> count == 1
    }
}

object TestStrings {
    val es: Strings by lazy { XmlStrings("values-es", Locale.forLanguageTag("es-ES")) }
    val en: Strings by lazy { XmlStrings("values", Locale.ENGLISH) }
    val pt: Strings by lazy { XmlStrings("values-pt-rBR", Locale.forLanguageTag("pt-BR")) }
    val fr: Strings by lazy { XmlStrings("values-fr", Locale.FRENCH) }
    val all: Map<String, Strings> get() = mapOf("es" to es, "en" to en, "pt" to pt, "fr" to fr)

    /** Spanish is the reference language of the pre-i18n tests. */
    fun installEs() = AppText.install(es)
}
