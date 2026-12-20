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
    private val ACTIONABLE = setOf("commitment", "task", "deadline")

    private val TASK_STATUSES = listOf("open", "waiting", "done", "cancelled")

    /** CHAT: the user talking to the assistant. AUDIO: a transcript recorded by Listening mode (speakers unknown). */
    enum class SourceKind { CHAT, AUDIO }

    data class SourceMessage(val id: Long, val role: String, val text: String, val timeIso: String, val isNew: Boolean)

    /** An open task the model may report progress on. */
    data class TaskRef(val id: Long, val title: String, val status: String, val owner: String?, val due: String?)

    /** A status change for an existing task, supported by a quote. Stored as a suggestion only. */
    data class TaskUpdate(val taskId: Long, val status: String, val evidence: String, val sourceMessageId: Long?)

    data class Result(val items: List<Candidate>, val taskUpdates: List<TaskUpdate>, val title: String?, val summary: String?)

    data class Candidate(
        val category: String,
        val content: String,
        val people: List<String>,
        val project: String?,
        val dueDate: String?,
        val basis: String,
        /** "me", a person, or null (tasks and commitments only). */
        val owner: String? = null,
        val confidence: Float,
        val sourceMessageId: Long?,
        val excerpt: String,
    )

    private fun nullable(type: String) = mapOf("type" to listOf(type, "null"))

    /** JSON Schema for the reply (all properties required; nullable where optional). */
    fun schemaFor(kind: SourceKind): Map<String, Any?> {
        val item = mapOf(
            "type" to "object",
            "additionalProperties" to false,
            "required" to listOf("category", "content", "people", "project", "owner", "due_date", "basis", "confidence", "source_message_id", "excerpt"),
            "properties" to mapOf(
                "category" to mapOf("type" to "string", "enum" to CATEGORIES),
                "content" to mapOf("type" to "string"),
                "people" to mapOf("type" to "array", "items" to mapOf("type" to "string")),
                "project" to nullable("string"),
                "owner" to nullable("string"),
                "due_date" to nullable("string"),
                "basis" to mapOf("type" to "string", "enum" to BASES.toList()),
                "confidence" to mapOf("type" to "number"),
                "source_message_id" to nullable("integer"),
                "excerpt" to mapOf("type" to "string"),
            ),
        )
        val update = mapOf(
            "type" to "object",
            "additionalProperties" to false,
            "required" to listOf("task_id", "status", "evidence", "source_message_id"),
            "properties" to mapOf(
                "task_id" to mapOf("type" to "integer"),
                "status" to mapOf("type" to "string", "enum" to TASK_STATUSES),
                "evidence" to mapOf("type" to "string"),
                "source_message_id" to nullable("integer"),
            ),
        )
        val props = linkedMapOf<String, Any?>(
            "items" to mapOf("type" to "array", "items" to item),
            "task_updates" to mapOf("type" to "array", "items" to update),
        )
        if (kind == SourceKind.AUDIO) {
            props["title"] = mapOf("type" to "string")
            props["summary"] = mapOf("type" to "string")
        }
        return mapOf("type" to "object", "additionalProperties" to false, "required" to props.keys.toList(), "properties" to props)
    }

    /** Schema for chat extraction. */
    val schema: Map<String, Any?> = schemaFor(SourceKind.CHAT)

    fun system(todayIso: String, kind: SourceKind = SourceKind.CHAT): String = buildString {
        if (kind == SourceKind.CHAT) {
            appendLine("You extract long-term personal memory records from a conversation between the user and their AI assistant.")
        } else {
            appendLine("You summarise a conversation recorded around the user by the app's Listening mode, and extract long-term memory records from it.")
            appendLine("The transcript comes from automatic speech recognition: it has recognition mistakes, no punctuation guarantees, and speakers are NOT identified. Several people may be talking; the user may be one of them.")
        }
        appendLine("The user is a mechanical (MEP) manager on large real-estate projects in Egypt and speaks Egyptian Arabic, English, or both.")
        appendLine()
        appendLine("Rules:")
        appendLine("- Extract only from messages marked NEW. Earlier messages are context only.")
        appendLine("- Keep only information worth remembering later: facts about the user's work and life, projects, people and their roles, decisions, commitments (someone promised something), tasks, deadlines and dates, events, and stable preferences.")
        if (kind == SourceKind.CHAT) {
            appendLine("- Do not extract greetings, small talk, questions the user only asked, general knowledge, hypotheticals, or the assistant's own advice, suggestions or drafts. The exception is when the user clearly accepted a suggestion as their decision or plan.")
        } else {
            appendLine("- Do not extract small talk, unclear fragments, or anything you cannot read with confidence because of recognition errors. When a passage is garbled, leave it out rather than guess.")
            appendLine("- Never state who said something unless the transcript itself names the speaker. Write \"it was agreed that…\" or \"someone said…\" instead of attributing words to a person. Attributions you conclude yourself are \"inferred\".")
        }
        appendLine("- Never invent anything. Every record must be directly supported by one message. Put a short verbatim quote from that message (original language) in \"excerpt\" and its id in \"source_message_id\".")
        appendLine("- basis: \"stated\" when it was said explicitly; \"inferred\" when it is your interpretation. Use \"inferred\" sparingly and give it a lower confidence.")
        appendLine("- confidence: a number from 0 to 1." + if (kind == SourceKind.AUDIO) " Lower it when recognition quality is doubtful." else "")
        appendLine("- content: one self-contained sentence, in the language used, clear on its own months later (who, what, when). Do not add details that are not in the message.")
        appendLine("- people: names or roles exactly as mentioned, e.g. \"م. أحمد (الاستشاري)\". Never guess who someone is.")
        appendLine("- project: the project name as mentioned, or null. Reuse a name from KNOWN PROJECTS when it is clearly the same project.")
        appendLine("- owner (commitment, task and deadline records only, otherwise null): \"me\" when the user is the one who must act" +
            (if (kind == SourceKind.AUDIO) " and the transcript makes that clear" else "") +
            ", the person's name or role when someone else must act, or null when it is not clear.")
        appendLine("- due_date: yyyy-MM-dd only when a date is explicit or clearly relative (e.g. \"بكرة\", \"next Sunday\"). Resolve it from the message time. Otherwise null.")
        appendLine("- Skip anything already covered by KNOWN MEMORIES or OPEN TASKS (same meaning, even if worded differently).")
        appendLine("- task_updates: only when a NEW message clearly says that one of the OPEN TASKS is done, cancelled, or now waiting on someone else (or open again). Give its task_id, the new status, a verbatim quote in \"evidence\" and the message id. Never mark a task done because it was merely mentioned.")
        if (kind == SourceKind.AUDIO) {
            appendLine("- title: a short neutral title for the conversation (max 8 words) in its main language.")
            appendLine("- summary: 2 to 6 sentences in the conversation's main language: topics, decisions and open points. Only what the transcript supports; say when parts were unclear.")
        }
        appendLine("- If nothing is worth remembering, return empty arrays.")
        appendLine()
        append("Today's date: $todayIso.")
    }

    fun userPrompt(
        messages: List<SourceMessage>, knownMemories: List<String>, knownProjects: List<String>,
        openTasks: List<TaskRef> = emptyList(), kind: SourceKind = SourceKind.CHAT,
    ): String = buildString {
        appendLine("KNOWN PROJECTS:")
        if (knownProjects.isEmpty()) appendLine("(none)") else knownProjects.forEach { appendLine("- $it") }
        appendLine()
        appendLine("KNOWN MEMORIES:")
        if (knownMemories.isEmpty()) appendLine("(none)") else knownMemories.forEach { appendLine("- ${it.take(240)}") }
        appendLine()
        appendLine("OPEN TASKS:")
        if (openTasks.isEmpty()) appendLine("(none)") else openTasks.forEach { t ->
            appendLine("- [task_id ${t.id}] (${t.status}" + (t.owner?.let { ", owner: $it" } ?: "") + (t.due?.let { ", due: $it" } ?: "") + ") ${t.title.take(200)}")
        }
        appendLine()
        appendLine(if (kind == SourceKind.CHAT) "CONVERSATION:" else "TRANSCRIPT (each message is one recognised stretch of speech; role \"speech\" means the speaker is unknown):")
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
    fun parse(json: String, validMessageIds: Set<Long>, existingContents: Collection<String>): List<Candidate> =
        parseAll(json, validMessageIds, existingContents, emptySet()).items

    /** Full result: memory items, task status suggestions (only for [validTaskIds]) and, for audio, title and summary. */
    fun parseAll(json: String, validMessageIds: Set<Long>, existingContents: Collection<String>, validTaskIds: Set<Long>): Result {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return Result(emptyList(), emptyList(), null, null)
        val updates = mutableListOf<TaskUpdate>()
        root.optJSONArray("task_updates")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optLong("task_id", -1).takeIf { it in validTaskIds } ?: continue
                val st = str(o, "status")?.lowercase()?.takeIf { it in TASK_STATUSES } ?: continue
                val ev = str(o, "evidence")?.take(300) ?: continue      // no quote, no suggestion
                val msg = if (o.isNull("source_message_id")) null else o.optLong("source_message_id", -1).takeIf { it in validMessageIds }
                if (updates.none { it.taskId == id }) updates += TaskUpdate(id, st, ev, msg)
            }
        }
        return Result(parseItems(root, validMessageIds, existingContents), updates, str(root, "title")?.take(120), str(root, "summary")?.take(2000))
    }

    private fun parseItems(root: JSONObject, validMessageIds: Set<Long>, existingContents: Collection<String>): List<Candidate> {
        val items: JSONArray = root.optJSONArray("items") ?: return emptyList()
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
            val owner = if (category in ACTIONABLE) str(o, "owner")?.take(60)?.let { if (it.equals("me", true)) "me" else it } else null
            out += Candidate(category, content, people, str(o, "project")?.take(80), due, basis, owner, conf, msgId, str(o, "excerpt")?.take(300).orEmpty())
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
