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

    @Test fun ownerKeptOnlyForActionableRecords() {
        val json = """{"items":[
            {"category":"commitment","content":"هبعت الـ submittal للاستشاري بكرة","people":["الاستشاري"],"project":null,"owner":"ME","due_date":"2026-12-21","basis":"stated","confidence":0.9,"source_message_id":5,"excerpt":"هبعت الـ submittal"},
            {"category":"fact","content":"الاستشاري هو دار الهندسة","people":[],"project":null,"owner":"م. أحمد","due_date":null,"basis":"stated","confidence":0.9,"source_message_id":6,"excerpt":"دار الهندسة"}],
            "task_updates":[]}"""
        val out = MemoryExtraction.parse(json, ids, emptyList())
        assertEquals("me", out[0].owner)        // normalised
        assertNull(out[1].owner)                // facts have no owner
    }

    @Test fun taskUpdatesNeedKnownTaskEvidenceAndValidStatus() {
        val json = """{"items":[],"task_updates":[
            {"task_id":3,"status":"done","evidence":"خلصت المخططات وبعتها","source_message_id":6},
            {"task_id":3,"status":"cancelled","evidence":"duplicate for same task","source_message_id":6},
            {"task_id":42,"status":"done","evidence":"unknown task","source_message_id":6},
            {"task_id":4,"status":"finished","evidence":"bad status","source_message_id":6},
            {"task_id":5,"status":"done","evidence":"","source_message_id":6},
            {"task_id":7,"status":"waiting","evidence":"مستني رد المورد","source_message_id":99}]}"""
        val r = MemoryExtraction.parseAll(json, ids, emptyList(), validTaskIds = setOf(3L, 4L, 5L, 7L))
        assertEquals(listOf(3L to "done", 7L to "waiting"), r.taskUpdates.map { it.taskId to it.status })
        assertEquals(6L, r.taskUpdates[0].sourceMessageId)
        assertNull(r.taskUpdates[1].sourceMessageId)   // unknown message id -> no link, not guessed
    }

    @Test fun audioSchemaAddsTitleAndSummaryAndPromptWarnsAboutSpeakers() {
        val audio = MemoryExtraction.schemaFor(MemoryExtraction.SourceKind.AUDIO)
        assertEquals(setOf("items", "task_updates", "title", "summary"), (audio["required"] as List<*>).toSet())
        assertFalse((MemoryExtraction.schema["required"] as List<*>).contains("summary"))
        val sys = MemoryExtraction.system("2026-12-20", MemoryExtraction.SourceKind.AUDIO)
        assertTrue(sys.contains("speakers are NOT identified"))
        assertTrue(sys.contains("Never state who said something"))
        val r = MemoryExtraction.parseAll("""{"items":[],"task_updates":[],"title":"اجتماع التنسيق","summary":"اتكلموا عن الطلمبات."}""", ids, emptyList(), emptySet())
        assertEquals("اجتماع التنسيق", r.title)
        assertEquals("اتكلموا عن الطلمبات.", r.summary)
    }

    @Test fun promptListsOpenTasksWithIds() {
        val p = MemoryExtraction.userPrompt(emptyList(), emptyList(), emptyList(),
            listOf(MemoryExtraction.TaskRef(9, "Send pump drawings", "open", "me", "2026-12-28")))
        assertTrue(p.contains("[task_id 9] (open, owner: me, due: 2026-12-28) Send pump drawings"))
    }
}
