package com.amr.companion.ai

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * Turns a conversation into suggested memory records using Claude's
 * structured (JSON-schema) output. Suggestions are never used by the
 * assistant until the user confirms them.
 */
object MemoryExtraction {
    val CATEGORIES = listOf("fact", "person", "project", "decision", "commitment", "task", "deadline", "event", "preference", "note")
    private val BASES = setOf("stated", "inferred")

    data class SourceMessage(val id: Long, val role: String, val text: String, val timeIso: String, val isNew: Boolean)

    data class Candidate(
        val category: String,
        val content: String,
        val people: List<String>,
        val project: String?,
        val dueDate: String?,
        val basis: String,
        val confidence: Float,
        val sourceMessageId: Long?,
        val excerpt: String,
    )

    private fun nullable(type: String) = mapOf("type" to listOf(type, "null"))

    /** JSON Schema for the reply (all properties required; nullable where optional). */
    val schema: Map<String, Any?> = mapOf(
        "type" to "object",
        "additionalProperties" to false,
        "required" to listOf("items"),
        "properties" to mapOf(
            "items" to mapOf(
                "type" to "array",
                "items" to mapOf(
                    "type" to "object",
                    "additionalProperties" to false,
                    "required" to listOf("category", "content", "people", "project", "due_date", "basis", "confidence", "source_message_id", "excerpt"),
                    "properties" to mapOf(
                        "category" to mapOf("type" to "string", "enum" to CATEGORIES),
                        "content" to mapOf("type" to "string"),
                        "people" to mapOf("type" to "array", "items" to mapOf("type" to "string")),
                        "project" to nullable("string"),
                        "due_date" to nullable("string"),
                        "basis" to mapOf("type" to "string", "enum" to BASES.toList()),
                        "confidence" to mapOf("type" to "number"),
                        "source_message_id" to nullable("integer"),
                        "excerpt" to mapOf("type" to "string"),
                    ),
                ),
            ),
        ),
    )

    fun system(todayIso: String): String = """
You extract long-term personal memory records from a conversation between the user and their AI assistant.
The user is a mechanical (MEP) manager on large real-estate projects in Egypt and writes in Egyptian Arabic, English, or both.

Rules:
- Extract only from messages marked NEW. Earlier messages are context only.
- Keep only information worth remembering after this conversation ends: facts about the user's work and life, projects, people and their roles, decisions, commitments (someone promised something), tasks the user must do, deadlines and dates, events, and stable preferences.
- Do not extract greetings, small talk, questions the user only asked, general knowledge, hypotheticals, or the assistant's own advice, suggestions or drafts. The exception is when the user clearly accepted a suggestion as their decision or plan.
- Never invent anything. Every record must be directly supported by one message. Put a short verbatim quote from that message (original language) in "excerpt" and its id in "source_message_id".
- basis: "stated" when the user said it explicitly; "inferred" when it is your interpretation. Use "inferred" sparingly and give it a lower confidence.
- confidence: a number from 0 to 1.
- content: one self-contained sentence, in the language the user used, clear on its own months later (who, what, when). Do not add details that are not in the message.
- people: names or roles exactly as mentioned, e.g. "م. أحمد (الاستشاري)". Never guess who someone is.
- project: the project name as mentioned, or null. Reuse a name from KNOWN PROJECTS when it is clearly the same project.
- due_date: yyyy-MM-dd only when a date is explicit or clearly relative (e.g. "بكرة", "next Sunday"). Resolve it from the message time. Otherwise null.
- Skip anything already covered by KNOWN MEMORIES (same meaning, even if worded differently).
- If nothing is worth remembering, return {"items": []}.

Today's date: $todayIso.
""".trim()

    fun userPrompt(messages: List<SourceMessage>, knownMemories: List<String>, knownProjects: List<String>): String = buildString {
        appendLine("KNOWN PROJECTS:")
        if (knownProjects.isEmpty()) appendLine("(none)") else knownProjects.forEach { appendLine("- $it") }
        appendLine()
        appendLine("KNOWN MEMORIES:")
        if (knownMemories.isEmpty()) appendLine("(none)") else knownMemories.forEach { appendLine("- ${it.take(240)}") }
        appendLine()
        appendLine("CONVERSATION:")
        for (m in messages) {
            val tag = if (m.isNew) "NEW" else "context"
            appendLine("<message id=\"${m.id}\" role=\"${m.role}\" time=\"${m.timeIso}\" $tag>")
            appendLine(m.text.trim())
            appendLine("</message>")
        }
    }

    /**
     * Validates the model's JSON. Invalid fields are dropped or nulled, never
     * guessed. Duplicates of [existingContents] (and within the batch) are removed.
     */
    fun parse(json: String, validMessageIds: Set<Long>, existingContents: Collection<String>): List<Candidate> {
        val items: JSONArray = runCatching { JSONObject(json).getJSONArray("items") }.getOrNull() ?: return emptyList()
        val seen = existingContents.map(::normalize).toMutableSet()
        val out = mutableListOf<Candidate>()
        for (i in 0 until items.length()) {
            val o = items.optJSONObject(i) ?: continue
            val content = str(o, "content")?.take(600) ?: continue
            val key = normalize(content)
            if (key.isEmpty() || !seen.add(key)) continue
            val category = str(o, "category")?.lowercase()?.takeIf { it in CATEGORIES } ?: "note"
            val people = o.optJSONArray("people")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf { s -> s.isNotEmpty() && s != "null" } }
            }.orEmpty().distinct().take(10)
            val due = str(o, "due_date")?.let { d -> runCatching { LocalDate.parse(d).toString() }.getOrNull() }
            val basis = str(o, "basis")?.lowercase()?.takeIf { it in BASES } ?: "inferred"
            val conf = o.optDouble("confidence", 0.5).let { if (it.isNaN()) 0.5 else it }.coerceIn(0.0, 1.0).toFloat()
            val msgId = if (o.isNull("source_message_id")) null else o.optLong("source_message_id", -1).takeIf { it in validMessageIds }
            out += Candidate(category, content, people, str(o, "project")?.take(80), due, basis, conf, msgId, str(o, "excerpt")?.take(300).orEmpty())
        }
        return out
    }

    private fun str(o: JSONObject, k: String): String? =
        if (!o.has(k) || o.isNull(k)) null else o.optString(k).trim().takeIf { it.isNotEmpty() && it != "null" }

    /** Comparison key: case, Arabic letter variants, diacritics, tatweel and punctuation ignored. */
    fun normalize(s: String): String = buildString {
        for (c0 in s.lowercase()) {
            val c = when (c0) {
                'أ', 'إ', 'آ', 'ٱ' -> 'ا'
                'ة' -> 'ه'
                'ى' -> 'ي'
                else -> c0
            }
            when {
                c in '\u064B'..'\u0652' || c == '\u0640' -> {}
                c.isLetterOrDigit() -> append(c)
                c.isWhitespace() && isNotEmpty() && last() != ' ' -> append(' ')
            }
        }
    }.trim()
}
