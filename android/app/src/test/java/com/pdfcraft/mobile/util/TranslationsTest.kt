package com.pdfcraft.mobile.util

import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.reader.formatBytes
import com.pdfcraft.mobile.reader.pagesLabel
import com.pdfcraft.mobile.settings.formatCacheSize
import com.pdfcraft.mobile.ui.tools.RangeParse
import com.pdfcraft.mobile.ui.tools.parsePageRanges
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The four shipped languages are complete and consistent (S20), and the save-folder label is translated (S18). */
class TranslationsTest {
    private val dirs = mapOf("en" to "values", "es" to "values-es", "pt" to "values-pt-rBR", "fr" to "values-fr")

    private data class Entry(val kind: String, val translatable: Boolean, val body: String)

    private fun entries(dir: String): Map<String, Entry> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/$dir/strings.xml"))
        val out = LinkedHashMap<String, Entry>()
        val nodes = doc.documentElement.childNodes
        for (i in 0 until nodes.length) {
            val n = nodes.item(i)
            if (n.nodeName != "string" && n.nodeName != "plurals") continue
            val name = n.attributes.getNamedItem("name").nodeValue
            val translatable = n.attributes.getNamedItem("translatable")?.nodeValue != "false"
            out[name] = Entry(n.nodeName, translatable, n.textContent)
        }
        return out
    }

    private fun placeholders(s: String) = Regex("%\\d+\\$[sd]").findAll(s).map { it.value }.toSortedSet()

    @Test fun everyKeyExistsInEveryLanguage() {
        val base = entries("values").filterValues { it.translatable }
        assertTrue(base.size > 400)
        for ((lang, dir) in dirs) {
            val other = entries(dir)
            val missing = base.keys.filter { it !in other }
            assertTrue("$lang is missing ${missing.take(5)}", missing.isEmpty())
            val extra = other.keys.filter { it !in base && !(entries("values")[it]?.translatable == false) }
            assertTrue("$lang has keys English lacks: ${extra.take(5)}", extra.isEmpty())
        }
    }

    @Test fun placeholdersMatchTheEnglishOnes() {
        val base = entries("values")
        for ((lang, dir) in dirs) {
            for ((key, e) in entries(dir)) {
                val reference = base[key] ?: continue
                if (e.kind == "string") assertEquals("$lang/$key", placeholders(reference.body), placeholders(e.body))
            }
        }
    }

    @Test fun noTranslationIsBlank() {
        for ((lang, dir) in dirs) for ((key, e) in entries(dir)) assertTrue("$lang/$key", e.body.isNotBlank())
    }

    @Test fun saveFolderLabelFollowsTheLanguage() {
        assertEquals("Descargas/PDFReader", OutputStore.displayLocation(TestStrings.es))
        assertEquals("Downloads/PDFReader", OutputStore.displayLocation(TestStrings.en))
        assertEquals("Downloads/PDFReader", OutputStore.displayLocation(TestStrings.pt))
        assertEquals("Téléchargements/PDFReader", OutputStore.displayLocation(TestStrings.fr))
    }

    @Test fun physicalSaveFolderIsUnchanged() {
        assertEquals("PDFReader", OutputStore.FOLDER)
    }

    @Test fun numbersUseTheDecimalSeparatorOfTheLanguage() {
        assertEquals("1,5 KB", formatBytes(1536, TestStrings.es))
        assertEquals("1.5 KB", formatBytes(1536, TestStrings.en))
        assertEquals("1,5 KB", formatBytes(1536, TestStrings.pt))
        assertEquals("1,5 KB", formatBytes(1536, TestStrings.fr))
        assertEquals("2,0 MB", formatCacheSize(2L * 1024 * 1024, TestStrings.es))
        assertEquals("2.0 MB", formatCacheSize(2L * 1024 * 1024, TestStrings.en))
    }

    @Test fun pluralsFollowTheLanguage() {
        assertEquals("1 page", pagesLabel(1, TestStrings.en))
        assertEquals("3 pages", pagesLabel(3, TestStrings.en))
        assertEquals("1 página", pagesLabel(1, TestStrings.pt))
        assertEquals("2 pages", pagesLabel(2, TestStrings.fr))
    }

    @Test fun validationMessagesAreTranslated() {
        val en = parsePageRanges("9", 5, TestStrings.en) as RangeParse.Error
        assertEquals("Page 9 doesn\u2019t exist: the PDF has 5 pages", en.message)
        val fr = parsePageRanges("abc", 5, TestStrings.fr) as RangeParse.Error
        assertEquals("«\u00a0abc\u00a0» n\u2019est pas une plage valide", fr.message)
    }

    @Test fun ourOwnErrorsAreShownAsWrittenInAnyLanguage() {
        val msg = TestStrings.en.get(R.string.err_select_page)
        assertEquals(msg, friendlyError(UserFacingException(msg), TestStrings.en))
    }

    @Test fun bridgeSpanishMessagesAreTranslatedForOtherLanguagesAndUntouchedInSpanish() {
        val raw = "La página 7 no existe: el PDF tiene 3"
        assertEquals(raw, friendlyMessage(raw, TestStrings.es))
        assertEquals("Page 7 doesn\u2019t exist: the PDF has 3 pages", friendlyMessage(raw, TestStrings.en))
        assertEquals("A página 7 não existe: o PDF tem 3 páginas", friendlyMessage(raw, TestStrings.pt))
        assertEquals("No pages selected", friendlyMessage("No hay páginas seleccionadas", TestStrings.en))
        assertEquals("Could not add the watermark", friendlyMessage("No se pudo añadir la marca de agua: boom", TestStrings.en))
        assertEquals("Impossible de caviarder\u00a0: l\u2019opération a été annulée pour ne laisser aucun contenu non effacé et aucun fichier n\u2019a été créé", friendlyMessage("No se pudo censurar: x", TestStrings.fr))
    }

    @Test fun engineEnglishErrorsMapToTheShownLanguage() {
        assertEquals("Could not compress the PDF", friendlyMessage("Failed to compress PDF: boom", TestStrings.en))
        assertEquals("Le mot de passe est incorrect", friendlyMessage("Wrong password", TestStrings.fr))
        assertEquals(TestStrings.pt.get(R.string.err_generic), friendlyMessage("something odd", TestStrings.pt))
    }
}
