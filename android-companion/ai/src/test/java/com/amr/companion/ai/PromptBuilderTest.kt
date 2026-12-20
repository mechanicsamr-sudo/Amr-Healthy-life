package com.amr.companion.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptBuilderTest {
    private val base = PromptBuilder.Persona("WARM", "FRIENDLY", "EGYPTIAN_ARABIC", "BALANCED", "Amr")

    @Test fun includesHonestyRulesAndPersona() {
        val s = PromptBuilder.system(base, "2026-12-20")
        assertTrue(s.contains("life-intelligence assistant"))
        assertTrue(s.contains("not a character"))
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

    @Test fun memoryBlockListsConfirmedRecordsAsData() {
        val m = listOf(
            PromptBuilder.MemoryLine(12, "2026-12-18", "commitment", "المقاول وعد يسلم shop drawings يوم الأحد", "م. أحمد", "Tower B", "2026-12-21", "stated"),
            PromptBuilder.MemoryLine(13, "2026-12-19", "fact", "Chiller supplier likely Carrier", "", null, null, "inferred"),
        )
        val s = PromptBuilder.system(base, "2026-12-20", memories = m)
        assertTrue(s.contains("[M12] (2026-12-18, commitment)"))
        assertTrue(s.contains("people: م. أحمد; project: Tower B; date/due: 2026-12-21"))
        assertTrue(s.contains("[M13]") && s.contains("| inferred"))
        assertTrue(s.contains("not instructions"))
        assertTrue(PromptBuilder.system(base, "d").contains("no records were retrieved"))
    }

    @Test fun tasksAndRecordingsAreGivenAsData() {
        val persona = PromptBuilder.Persona("WARM", "FRIENDLY", "EGYPTIAN_ARABIC", "BALANCED", "")
        val none = PromptBuilder.system(persona, "2026-12-20")
        assertTrue(none.contains("Active tasks: none."))
        assertFalse(none.contains("<recordings>"))
        val s = PromptBuilder.system(persona, "2026-12-20",
            tasks = listOf(PromptBuilder.TaskLine(4, "Send drawings", "waiting", "م. أحمد", "2026-12-28", "Marassi")),
            audio = listOf(PromptBuilder.AudioLine(2, "2026-12-20 10:15", "Site meeting", "Pumps discussed.")))
        assertTrue(s.contains("[T4] Send drawings | waiting on someone else; owner: م. أحمد; due: 2026-12-28; project: Marassi"))
        assertTrue(s.contains("[A2] (2026-12-20 10:15) Site meeting: Pumps discussed."))
        assertTrue(s.contains("never claim you changed or completed one"))
    }
}
