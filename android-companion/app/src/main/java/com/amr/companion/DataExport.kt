package com.amr.companion

import android.content.Context
import com.amr.companion.data.ConversationDao
import com.amr.companion.data.AudioDao
import com.amr.companion.data.MemoryDao
import com.amr.companion.data.TaskDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant

/** Full, human-readable export of everything the app stores: conversations, memory, tasks and transcripts. */
object DataExport {
    suspend fun write(ctx: Context, dao: ConversationDao, memories: MemoryDao, tasks: TaskDao, audio: AudioDao): File = withContext(Dispatchers.IO) {
        val root = JSONObject()
        root.put("app", "AI Life Intelligence")
        root.put("exportedAt", Instant.now().toString())
        val convs = JSONArray()
        for (c in dao.allConversations()) {
            val msgs = JSONArray()
            for (m in dao.messageList(c.id)) {
                msgs.put(JSONObject().apply {
                    put("role", m.role); put("text", m.text); put("status", m.status)
                    put("createdAt", Instant.ofEpochMilli(m.createdAt).toString())
                    m.characterName?.let { put("character", it) }
                    m.model?.let { put("model", it) }
                    if (m.outputTokens > 0) { put("inputTokens", m.inputTokens); put("outputTokens", m.outputTokens) }
                })
            }
            convs.put(JSONObject().apply {
                put("id", c.id); put("title", c.title)
                put("createdAt", Instant.ofEpochMilli(c.createdAt).toString())
                put("messages", msgs)
            })
        }
        root.put("conversations", convs)
        val mem = JSONArray()
        for (m in memories.all()) {
            mem.put(JSONObject().apply {
                put("id", m.id); put("status", m.status); put("category", m.category); put("content", m.content)
                put("people", JSONArray(m.peopleList())); put("project", m.project ?: JSONObject.NULL); put("dueDate", m.dueDate ?: JSONObject.NULL)
                put("owner", m.owner ?: JSONObject.NULL)
                put("basis", m.basis); put("confidence", m.confidence.toDouble())
                put("source", JSONObject().apply {
                    put("type", m.sourceType); put("conversationId", m.sourceConversationId ?: JSONObject.NULL)
                    put("messageId", m.sourceMessageId ?: JSONObject.NULL); put("excerpt", m.sourceExcerpt)
                })
                put("occurredAt", Instant.ofEpochMilli(m.occurredAt).toString())
                put("updatedAt", Instant.ofEpochMilli(m.updatedAt).toString())
            })
        }
        root.put("memories", mem)
        fun t(ms: Long?) = ms?.let { Instant.ofEpochMilli(it).toString() } ?: JSONObject.NULL
        root.put("tasks", JSONArray().apply {
            for (x in tasks.all()) put(JSONObject().apply {
                put("id", x.id); put("title", x.title); put("status", x.status); put("owner", x.owner ?: JSONObject.NULL)
                put("people", x.people); put("project", x.project ?: JSONObject.NULL); put("dueDate", x.dueDate ?: JSONObject.NULL)
                put("notes", x.notes); put("source", JSONObject().apply {
                    put("type", x.sourceType); put("memoryId", x.sourceMemoryId ?: JSONObject.NULL); put("refId", x.sourceRefId ?: JSONObject.NULL); put("excerpt", x.sourceExcerpt)
                })
                put("createdAt", t(x.createdAt)); put("updatedAt", t(x.updatedAt)); put("doneAt", t(x.doneAt))
            })
        })
        // Listening mode: text only (audio is never stored).
        val segs = audio.allSegments().groupBy { it.conversationId }
        root.put("listeningSessions", JSONArray().apply {
            for (s in audio.allSessions()) put(JSONObject().apply {
                put("id", s.id); put("startedAt", t(s.startedAt)); put("endedAt", t(s.endedAt)); put("language", s.language)
                put("engine", s.engine); put("endReason", s.endReason ?: JSONObject.NULL); put("pausedSeconds", s.pausedMs / 1000)
            })
        })
        root.put("audioConversations", JSONArray().apply {
            for (a in audio.allConversations()) put(JSONObject().apply {
                put("id", a.id); put("sessionId", a.sessionId); put("startedAt", t(a.startedAt)); put("endedAt", t(a.endedAt))
                put("status", a.status); put("title", a.title); put("summary", a.summary)
                put("transcript", JSONArray().apply {
                    for (g in segs[a.id].orEmpty()) put(JSONObject().apply { put("at", t(g.startedAt)); put("text", g.text); put("language", g.language) })
                })
            })
        })
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        File(dir, "life_intelligence_export_${System.currentTimeMillis()}.json").apply { writeText(root.toString(2)) }
    }
}
