package com.amr.companion

import android.content.Context
import com.amr.companion.data.ConversationDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant

/** Full, human-readable export of everything the app stores about conversations. */
object DataExport {
    suspend fun write(ctx: Context, dao: ConversationDao): File = withContext(Dispatchers.IO) {
        val root = JSONObject()
        root.put("app", "AI Personal Life Companion")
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
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        File(dir, "companion_export_${System.currentTimeMillis()}.json").apply { writeText(root.toString(2)) }
    }
}
