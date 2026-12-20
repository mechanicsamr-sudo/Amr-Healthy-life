package com.amr.companion.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptBuilderTest {
    private val base = PromptBuilder.Persona("Nour", "female", "WARM", "FRIENDLY", "EGYPTIAN_ARABIC", "BALANCED", "Amr")

    @Test fun includesHonestyRulesAndPersona() {
        val s = PromptBuilder.system(base, "2026-12-20")
        assertTrue(s.contains("You are Nour"))
        assertTrue(s.contains("Never claim to remember"))
        assertTrue(s.contains("Never invent"))
        assertTrue(s.contains("Egyptian Arabic"))
        assertTrue(s.contains("2026-12-20"))
        assertTrue(s.contains("cannot send messages"))
    }

    @Test fun languageChoiceChangesInstruction() {
        assertTrue(PromptBuilder.system(base.copy(replyLanguage = "ENGLISH"), "d").contains("Reply in English."))
    }

    @Test fun voiceModeAsksForSpokenStyle() {
        val v = PromptBuilder.system(base, "d", voice = true)
        assertTrue(v.contains("read aloud"))
        assertTrue(v.contains("no Markdown"))
        assertTrue(v.contains("Never claim to remember"))   // honesty rules still present
        assertFalse(PromptBuilder.system(base, "d").contains("read aloud"))
    }
}
