package com.pdfcraft.mobile.ui.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextStyleSpansTest {
    // ---- parsing the bridge formats ----

    @Test fun parsesParagraphsWithRunsAndEscapes() {
        val raw = "P\t0.10000 0.20000 0.50000 0.30000 0\tCafé 😀 a\\tb\\\\c\n" +
            "R\t0 5\tfont=Helvetica-Bold;res=F2;size=12.00;bold=1;italic=0;color=1E1B18\n" +
            "R\t5 13\tfont=My\\;Font;res=F\\;3;size=10.50;bold=0;italic=1;color=B3261E\n" +
            "P\t0.1 0.6 0.4 0.7 1\tAdios\n" +
            "R\t0 5\tfont=Times-Roman;res=F1;size=9.00;bold=0;italic=0;color=000000\n"
        val list = parseStyledParagraphs(raw)
        assertEquals(2, list.size)
        val a = list[0]
        assertEquals(0, a.paragraph.index)
        assertEquals("Café 😀 a\tb\\c", a.paragraph.text)
        assertEquals(13, a.paragraph.text.length)
        assertEquals(0.1f, a.paragraph.left, 1e-5f)
        assertEquals(0.3f, a.paragraph.bottom, 1e-5f)
        assertFalse(a.paragraph.invisible)
        assertEquals(2, a.runs.size)
        val r0 = a.runs[0]
        assertEquals(0, r0.start); assertEquals(5, r0.end)
        assertEquals("Helvetica-Bold", r0.font); assertEquals("F2", r0.resource)
        assertEquals(12f, r0.size, 1e-4f); assertTrue(r0.bold); assertFalse(r0.italic)
        assertEquals(0x1E1B18, r0.color)
        val r1 = a.runs[1]
        assertEquals("My;Font", r1.font); assertEquals("F;3", r1.resource)
        assertEquals(10.5f, r1.size, 1e-4f); assertTrue(r1.italic); assertEquals(0xB3261E, r1.color)
        assertEquals(1, list[1].paragraph.index)
        assertTrue(list[1].paragraph.invisible)
        assertEquals("Times-Roman", list[1].runs.single().font)
    }

    @Test fun malformedParagraphKeepsTheIndexOfTheNextOneAndDropsItsRuns() {
        val raw = "P\tbad\tx\nR\t0 1\tfont=A;res=F1;size=1;bold=0;italic=0;color=000000\nP\t0 0 1 1 0\tok\nR\tbad\nR\t0 2\tfont=B;res=F2;size=8;bold=0;italic=0;color=FFFFFF\n"
        val list = parseStyledParagraphs(raw)
        assertEquals(listOf(1), list.map { it.paragraph.index })
        assertEquals(listOf("B"), list.single().runs.map { it.font })
    }

    @Test fun parsesFontInventory() {
        val raw = "document\tres:F2\tHelvetica-Bold\t0\t1\t0\n" +
            "registered\tres:PCFull1\tMy\\tFont\t0\t0\t1\n" +
            "standard\tstd:Helvetica\tHelvetica\t1\t0\t0\n" +
            "basura\n"
        val list = parseTextFonts(raw)
        assertEquals(3, list.size)
        assertEquals(TextFont(TextFontKind.DOCUMENT, "res:F2", "Helvetica-Bold", false, true, false), list[0])
        assertEquals(TextFont(TextFontKind.REGISTERED, "res:PCFull1", "My\tFont", false, false, true), list[1])
        assertEquals(TextFont(TextFontKind.STANDARD, "std:Helvetica", "Helvetica", true, false, false), list[2])
    }

    @Test fun parsesColours() {
        assertEquals(listOf(0x1E1B18, 0xB3261E), parseTextColors("1E1B18\nb3261e\nzzz\n\n12345\n"))
    }

    @Test fun escapesSpecValues() {
        assertEquals("a\\\\b\\tc\\nd\\;e", escapeSpecValue("a\\b\tc\r\nd;e"))
    }

    // ---- spans ----

    private val a = TextRunStyle("res:F1", "Helvetica", true, 12f, bold = true, italic = false, underline = false, color = 0x1E1B18)
    private val b = TextRunStyle("res:F2", "Garamond", false, 10.5f, bold = false, italic = false, underline = false, color = 0x000000)

    private fun hola() = StyleSpans.of("Hola mundo", listOf(StyledSpan(0, 5, a), StyledSpan(5, 10, b)))

    @Test fun buildsSpansFromRunsMarkingStandardFontsAsVariable() {
        val p = parseStyledParagraphs(
            "P\t0 0 1 1 0\tHola mundo\nR\t0 5\tfont=Helvetica-Bold;res=F1;size=12.00;bold=1;italic=0;color=1E1B18\n" +
                "R\t5 10\tfont=Garamond;res=F2;size=10.50;bold=0;italic=0;color=000000\n"
        ).single()
        val s = StyleSpans.fromRuns(p.paragraph.text, p.runs)
        assertEquals(listOf(0 to 5, 5 to 10), s.spans.map { it.start to it.end })
        assertTrue(s.spans[0].style.variants)
        assertFalse(s.spans[1].style.variants)
        assertEquals("res:F1", s.spans[0].style.fontId)
        assertEquals("Helvetica-Bold", s.spans[0].style.fontLabel)
        assertFalse(s.spans[0].style.underline)
        assertEquals("", s.spec())
    }

    @Test fun insertInsideARunExtendsIt() {
        val s = hola().edit("Hola muXYndo", caret = 9)
        assertEquals(listOf(0 to 5, 5 to 12), s.spans.map { it.start to it.end })
        assertEquals(b, s.spans[1].style)
        assertEquals("", s.spec())
    }

    @Test fun insertAtABoundaryTakesTheRunBefore() {
        val s = hola().edit("Hola Zmundo", caret = 6)
        assertEquals(listOf(0 to 6, 6 to 11), s.spans.map { it.start to it.end })
        assertEquals(a, s.spans[0].style)
    }

    @Test fun deleteAcrossRunsShrinksBoth() {
        val s = hola().edit("Holndo", caret = 3)
        assertEquals(listOf(0 to 3, 3 to 6), s.spans.map { it.start to it.end })
        assertEquals(listOf(a, b), s.spans.map { it.style })
    }

    @Test fun replaceAtStartTakesTheRunAfter() {
        val s = hola().edit("Adiós mundo", caret = 5)
        assertEquals(listOf(0 to 6, 6 to 11), s.spans.map { it.start to it.end })
        assertEquals(listOf(a, b), s.spans.map { it.style })
    }

    @Test fun deletingEverythingThenTypingKeepsTheLastStyle() {
        val s = hola().edit("", caret = 0).edit("x", caret = 1)
        assertEquals(listOf(0 to 1), s.spans.map { it.start to it.end })
    }

    @Test fun caretDisambiguatesRepeatedCharacters() {
        assertEquals(TextChange(0, 0, 1), textChange("aa", "aaa", caret = 1))
        assertEquals(TextChange(2, 0, 1), textChange("aa", "aaa", caret = 3))
        assertEquals(TextChange(1, 1, 0), textChange("abc", "ac", caret = 1))
        assertEquals(TextChange(1, 2, 3), textChange("abcd", "axyzd", caret = 4))
    }

    @Test fun changeNeverSplitsASurrogatePair() {
        // 😀 U+1F600 and 😁 U+1F601 share the high surrogate.
        assertEquals(TextChange(1, 2, 2), textChange("a😀", "a😁", caret = 3))
        assertEquals(TextChange(1, 2, 0), textChange("a😀b", "ab", caret = 1))
    }

    @Test fun pendingStyleAppliesToTypedTextAndIsInheritedWhileTyping() {
        val pending = hola().pendingFor(5, StyleChange.Underline(true), null)
        assertEquals(5, pending.at)
        assertTrue(pending.style.underline)
        assertEquals(a.copy(underline = true), pending.style)
        var s = hola().edit("Hola Zmundo", caret = 6, pending = pending)
        assertEquals("5 6 underline=1", s.spec())
        s = s.edit("Hola ZWmundo", caret = 7)
        assertEquals("5 7 underline=1", s.spec())
        assertTrue(s.selectionStyle(6, 6, null).underline)
    }

    @Test fun pendingIsIgnoredWhenTypingElsewhere() {
        val pending = hola().pendingFor(5, StyleChange.Bold(false), null)
        val s = hola().edit("Hola mundoZ", caret = 11, pending = pending)
        assertEquals("", s.spec())
    }

    @Test fun pendingChoicesAccumulateAtTheSameCaret() {
        val p1 = hola().pendingFor(10, StyleChange.Italic(true), null)
        val p2 = hola().pendingFor(10, StyleChange.Color(0xB3261E), p1)
        val s = hola().edit("Hola mundo!", caret = 11, pending = p2)
        assertEquals("10 11 italic=1;color=B3261E", s.spec())
        assertTrue(s.selectionStyle(11, 11, null).italic)
    }

    @Test fun boldOverAPartialRangeIsExplicitAndMerged() {
        val s = hola().apply(2, 7, StyleChange.Bold(true))
        assertEquals(listOf(0 to 2, 2 to 5, 5 to 7, 7 to 10), s.spans.map { it.start to it.end })
        assertTrue(s.spans[2].style.bold)
        assertFalse(s.spans[3].style.bold)
        assertEquals("2 7 bold=1", s.spec())
    }

    @Test fun toggleOverMixedSelectionTurnsOn() {
        val s = hola()
        assertFalse(s.selectionStyle(0, 10, null).bold)
        assertEquals(StyleChange.Bold(true), s.toggleFor(StyleKey.BOLD, 0, 10, null))
        assertEquals(StyleChange.Bold(false), s.toggleFor(StyleKey.BOLD, 0, 3, null))
    }

    @Test fun serialisesEveryKeyInOrderWithEscapes() {
        var s = hola()
        s = s.apply(0, 4, StyleChange.Font(TextFont(TextFontKind.STANDARD, "std:Times", "Times", true, false, false)))
        s = s.apply(0, 4, StyleChange.Underline(true))
        s = s.apply(0, 4, StyleChange.Color(0xB3261E))
        s = s.apply(0, 4, StyleChange.SizeStep(0.5f))
        s = s.apply(0, 4, StyleChange.Italic(true))
        assertEquals("0 4 font=std:Times;italic=1;underline=1;size=12.5;color=B3261E", s.spec())
        s = s.apply(5, 10, StyleChange.Font(TextFont(TextFontKind.FILE, "file:/x/a;b.ttf", "a;b", false, false, false)))
        assertEquals("0 4 font=std:Times;italic=1;underline=1;size=12.5;color=B3261E\n5 10 font=file:/x/a\\;b.ttf", s.spec())
    }

    @Test fun sizeStepsByHalfPointsWithinLimits() {
        assertEquals(11f, hola().apply(5, 10, StyleChange.SizeStep(0.5f)).spans[1].style.size, 1e-4f)
        assertEquals(10f, hola().apply(5, 10, StyleChange.SizeStep(-0.5f)).spans[1].style.size, 1e-4f)
        val odd = StyleSpans.of("x", listOf(StyledSpan(0, 1, b.copy(size = 10.98f))))
        assertEquals(11.5f, odd.apply(0, 1, StyleChange.SizeStep(0.5f)).spans[0].style.size, 1e-4f)
        val tiny = StyleSpans.of("x", listOf(StyledSpan(0, 1, b.copy(size = 1f))))
        assertEquals(1f, tiny.apply(0, 1, StyleChange.SizeStep(-0.5f)).spans[0].style.size, 1e-4f)
        assertEquals("0 1 size=11", StyleSpans.of("x", listOf(StyledSpan(0, 1, b))).apply(0, 1, StyleChange.SizeStep(0.5f)).spec())
    }

    @Test fun pickingAFontWithoutVariantsDropsExplicitBoldAndUsesItsFace() {
        var s = hola().apply(0, 4, StyleChange.Bold(false))
        assertEquals("0 4 bold=0", s.spec())
        s = s.apply(0, 4, StyleChange.Font(TextFont(TextFontKind.DOCUMENT, "res:F9", "Arial-BoldMT", false, true, false)))
        assertEquals("0 4 font=res:F9", s.spec())
        val st = s.selectionStyle(0, 4, null)
        assertTrue(st.bold)
        assertFalse(st.variants)
        assertEquals("res:F9", st.fontId)
    }

    @Test fun utf16OffsetsWithEmojiAndAccents() {
        val text = "Café 😀 fin"
        val s = StyleSpans.of(text, listOf(StyledSpan(0, text.length, a)))
            .apply(5, 7, StyleChange.Bold(false))
        assertEquals("5 7 bold=0", s.spec())
        val typed = s.edit("Café 😀! fin", caret = 8)
        // "!" follows the emoji, so it takes the emoji's (explicit) style.
        assertEquals("5 8 bold=0", typed.spec())
        val accent = typed.edit("Cafés 😀! fin", caret = 5)
        assertEquals("6 9 bold=0", accent.spec())
    }

    @Test fun mixedStateIsNeutral() {
        val st = hola().selectionStyle(0, 10, null)
        assertNull(st.size)
        assertNull(st.color)
        assertNull(st.fontId)
        assertFalse(st.bold)
        assertFalse(st.variants)
        val one = hola().selectionStyle(0, 3, null)
        assertEquals(12f, one.size!!, 1e-4f)
        assertEquals(0x1E1B18, one.color)
        assertEquals("res:F1", one.fontId)
        assertTrue(one.bold)
        assertTrue(one.variants)
    }

    @Test fun collapsedSelectionShowsTheRunBeforeOrThePending() {
        val s = hola()
        assertTrue(s.selectionStyle(5, 5, null).bold)
        assertFalse(s.selectionStyle(6, 6, null).bold)
        assertTrue(s.selectionStyle(0, 0, null).bold)
        val pending = s.pendingFor(6, StyleChange.Bold(true), null)
        assertTrue(s.selectionStyle(6, 6, pending).bold)
        assertFalse(s.selectionStyle(7, 7, pending).bold)
    }

    @Test fun approximatesFamilies() {
        assertEquals(FontFamilyKind.SERIF, approxFamily("Times-Roman"))
        assertEquals(FontFamilyKind.SERIF, approxFamily("std:Times"))
        assertEquals(FontFamilyKind.SERIF, approxFamily("Georgia"))
        assertEquals(FontFamilyKind.MONO, approxFamily("Courier New"))
        assertEquals(FontFamilyKind.MONO, approxFamily("DejaVuSansMono"))
        assertEquals(FontFamilyKind.SANS, approxFamily("NotoSans-Regular"))
        assertEquals(FontFamilyKind.SANS, approxFamily("Helvetica-Bold"))
        assertEquals(FontFamilyKind.SERIF, approxFamily("NotoSerif"))
    }

    @Test fun applyNeedsNonBlankTextAndAChangeOfTextOrStyle() {
        assertFalse(canApplyEdit("Hola", "Hola", ""))
        assertTrue(canApplyEdit("Hola", "Hola", "0 4 bold=1"))
        assertFalse(canApplyEdit("Hola", "  ", "0 2 bold=1"))
        assertTrue(canApplyEdit("Hola", "Hola!", ""))
    }

    @Test fun parsesHexInput() {
        assertEquals(0xB3261E, parseHexColor("#b3261e"))
        assertEquals(0x1A3FA0, parseHexColor(" 1A3FA0 "))
        assertNull(parseHexColor("12345"))
        assertNull(parseHexColor("GGGGGG"))
    }
}
