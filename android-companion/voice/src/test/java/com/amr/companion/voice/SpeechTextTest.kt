package com.amr.companion.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTextTest {
    private fun chunkAll(vararg deltas: String): List<String> {
        val c = SentenceChunker()
        return deltas.flatMap { c.push(it) } + c.flush()
    }

    @Test fun splitsArabicAndEnglishSentencesAcrossDeltas() {
        val out = chunkAll("أهلاً يا عمرو", ". عامل إيه", "؟ النهارده عندك", " meeting الساعة 10:30. Ok")
        assertEquals(listOf("أهلاً يا عمرو.", "عامل إيه؟", "النهارده عندك meeting الساعة 10:30.", "Ok"), out)
    }

    @Test fun waitsForNextCharBeforeCuttingAtPeriod() {
        val c = SentenceChunker()
        assertEquals(emptyList<String>(), c.push("Pressure is 3."))
        assertEquals(emptyList<String>(), c.push("5 bar"))
        assertEquals(listOf("Pressure is 3.5 bar."), c.push(". Next") )
        assertEquals(listOf("Next"), c.flush())
    }

    @Test fun keepsNumberedListMarkersWithTheirItem() {
        val out = chunkAll("Steps:\n1. Check the valve.\n2. Test at 1.5x pressure.\n")
        assertEquals(listOf("Steps:", "1. Check the valve.", "2. Test at 1.5x pressure."), out)
    }

    @Test fun cutsLongRunsWithoutPunctuation() {
        val c = SentenceChunker(maxPending = 60)
        val out = c.push("كلمة ".repeat(30))
        assertTrue(out.isNotEmpty())
        assertTrue(out.all { it.length <= 61 })
    }

    @Test fun dropsPunctuationOnlyPieces() {
        assertEquals(listOf("Done."), chunkAll("Done. ... \n - \n"))
    }

    @Test fun cleansMarkdownForSpeech() {
        assertEquals("Check the BOQ item 3 and the spec", TtsText.clean("**Check** the `BOQ` item 3 and the [spec](https://x.y/z)"))
        assertEquals("Title First point", TtsText.clean("## Title\n- First point"))
        assertEquals("see", TtsText.clean("see https://example.com/page"))
    }

    @Test fun detectsScript() {
        assertTrue(Script.isMostlyArabic("راجع الـ BOQ النهارده"))
        assertFalse(Script.isMostlyArabic("Review the BOQ today"))
        assertFalse(Script.isMostlyArabic("12:30"))
    }

    @Test fun mapsRmsToLevel() {
        assertEquals(0f, rmsToLevel(-5f))
        assertEquals(1f, rmsToLevel(12f))
        assertEquals(0.5f, rmsToLevel(4f), 0.001f)
    }
}
