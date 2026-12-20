package com.amr.companion.ai

import com.amr.companion.ai.ChatTurn.Role.ASSISTANT
import com.amr.companion.ai.ChatTurn.Role.USER
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class ConversationHistoryTest {
    private fun r(role: ChatTurn.Role, t: String, ok: Boolean = true) = ConversationHistory.Row(role, t, ok)

    @Test fun normalConversationIsKept() {
        val h = ConversationHistory.build(listOf(r(USER, "hi"), r(ASSISTANT, "hello"), r(USER, "how?")))
        assertEquals(listOf(USER, ASSISTANT, USER), h.map { it.role })
    }

    @Test fun failedRepliesAreSkippedAndUserTurnsMerged() {
        // user asked, the reply failed, user asked again -> one merged user turn
        val h = ConversationHistory.build(listOf(r(USER, "a"), r(ASSISTANT, "INVALID_KEY", ok = false), r(USER, "b")))
        assertEquals(1, h.size)
        assertEquals("a\n\nb", h[0].text)
    }

    @Test fun historyAlwaysStartsAndEndsWithUser() {
        val h = ConversationHistory.build(listOf(r(ASSISTANT, "x"), r(USER, "q"), r(ASSISTANT, "partial")))
        assertEquals(USER, h.first().role); assertEquals(USER, h.last().role)
    }

    @Test fun longHistoryKeepsMostRecentTurns() {
        val rows = (1..100).flatMap { listOf(r(USER, "u$it"), r(ASSISTANT, "a$it")) } + r(USER, "last")
        val h = ConversationHistory.build(rows, maxTurns = 10)
        assertTrue(h.size <= 10)
        assertEquals("last", h.last().text)
        assertEquals(USER, h.first().role)
        for (i in 1 until h.size) assertFalse(h[i].role == h[i - 1].role)
    }

    @Test fun blankTurnsIgnored() {
        assertTrue(ConversationHistory.build(listOf(r(USER, "  "))).isEmpty())
    }
}
