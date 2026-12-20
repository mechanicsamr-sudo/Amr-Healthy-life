package com.amr.companion.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryExtractionTest {
    private val ids = setOf(5L, 6L)

    @Test fun parsesValidItems() {
        val json = """{"items":[{"category":"commitment","content":"م. أحمد وعد يسلم الـ shop drawings يوم الأحد","people":["م. أحمد"],
            "project":"Tower B","due_date":"2026-12-21","basis":"stated","confidence":0.9,"source_message_id":5,"excerpt":"أحمد قال هيسلم الرسومات الأحد"}]}"""
        val out = MemoryExtraction.parse(json, ids, emptyList())
        assertEquals(1, out.size)
        val c = out[0]
        assertEquals("commitment", c.category)
        assertEquals(listOf("م. أحمد"), c.people)
        assertEquals("Tower B", c.project)
        assertEquals("2026-12-21", c.dueDate)
        assertEquals(5L, c.sourceMessageId)
        assertEquals(0.9f, c.confidence, 0.001f)
    }

    @Test fun neverKeepsInvalidOrUnsupportedValues() {
        val json = """{"items":[{"category":"gossip","content":"Meeting moved","people":[null,"  ",""],"project":null,
            "due_date":"next week","basis":"guess","confidence":7,"source_message_id":99,"excerpt":"moved"}]}"""
        val c = MemoryExtraction.parse(json, ids, emptyList()).single()
        assertEquals("note", c.category)            // unknown category -> note
        assertTrue(c.people.isEmpty())
        assertNull(c.project)
        assertNull(c.dueDate)                       // not an ISO date -> dropped, not guessed
        assertEquals("inferred", c.basis)           // unknown basis -> treated as inferred
        assertEquals(1f, c.confidence)              // clamped
        assertNull(c.sourceMessageId)               // id not in this conversation -> no link
    }

    @Test fun removesDuplicatesOfExistingAndWithinBatch() {
        val json = """{"items":[
            {"category":"fact","content":"المشروع إسمه برج B","people":[],"project":null,"due_date":null,"basis":"stated","confidence":1,"source_message_id":5,"excerpt":""},
            {"category":"fact","content":"Chiller is 500 TR.","people":[],"project":null,"due_date":null,"basis":"stated","confidence":1,"source_message_id":6,"excerpt":""},
            {"category":"fact","content":"chiller is 500 tr","people":[],"project":null,"due_date":null,"basis":"stated","confidence":1,"source_message_id":6,"excerpt":""},
            {"category":"fact","content":"   ","people":[],"project":null,"due_date":null,"basis":"stated","confidence":1,"source_message_id":6,"excerpt":""}]}"""
        val out = MemoryExtraction.parse(json, ids, existingContents = listOf("المشروع اسمه برج B"))   // أ/ا variant
        assertEquals(listOf("Chiller is 500 TR."), out.map { it.content })
    }

    @Test fun badJsonGivesNothing() {
        assertTrue(MemoryExtraction.parse("not json", ids, emptyList()).isEmpty())
        assertTrue(MemoryExtraction.parse("""{"items":[]}""", ids, emptyList()).isEmpty())
    }

    @Test fun schemaRequiresEveryField() {
        @Suppress("UNCHECKED_CAST")
        val item = ((MemoryExtraction.schema["properties"] as Map<String, Any?>)["items"] as Map<String, Any?>)["items"] as Map<String, Any?>
        val props = (item["properties"] as Map<*, *>).keys
        assertEquals(props, (item["required"] as List<*>).toSet())
        assertEquals(false, item["additionalProperties"])
    }

    @Test fun promptMarksNewMessagesAndKnownItems() {
        val p = MemoryExtraction.userPrompt(
            listOf(MemoryExtraction.SourceMessage(4, "user", "old", "t", false), MemoryExtraction.SourceMessage(5, "user", "new", "t", true)),
            knownMemories = listOf("X"), knownProjects = listOf("Tower B"),
        )
        assertTrue(p.contains("id=\"4\" role=\"user\" time=\"t\" context"))
        assertTrue(p.contains("id=\"5\" role=\"user\" time=\"t\" NEW"))
        assertTrue(p.contains("- Tower B") && p.contains("- X"))
        assertFalse(MemoryExtraction.system("2026-12-20").contains("{{"))
    }
}
