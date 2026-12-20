package com.amr.companion

import android.content.Context
import com.amr.companion.data.ConversationDao
import com.amr.companion.data.MemoryDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant

/** Full, human-readable export of everything the app stores about conversations. */
object DataExport {
    suspend fun write(ctx: Context, dao: ConversationDao, memories: MemoryDao): File = withContext(Dispatchers.IO) {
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
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        File(dir, "life_intelligence_export_${System.currentTimeMillis()}.json").apply { writeText(root.toString(2)) }
    }
}
