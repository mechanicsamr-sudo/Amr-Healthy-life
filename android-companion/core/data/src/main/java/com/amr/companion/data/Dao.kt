package com.amr.companion.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Insert suspend fun insertConversation(c: ConversationEntity): Long
    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC") fun conversations(): Flow<List<ConversationEntity>>
    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC") suspend fun allConversations(): List<ConversationEntity>
    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC LIMIT 1") suspend fun latest(): ConversationEntity?
    @Query("UPDATE conversations SET updatedAt = :t WHERE id = :id") suspend fun touch(id: Long, t: Long)
    @Query("UPDATE conversations SET title = :title WHERE id = :id") suspend fun rename(id: Long, title: String)
    @Query("SELECT * FROM conversations WHERE id = :id") suspend fun conversation(id: Long): ConversationEntity?
    @Query("UPDATE conversations SET memoryCursor = :messageId WHERE id = :id") suspend fun setMemoryCursor(id: Long, messageId: Long)
    @Query("DELETE FROM conversations WHERE id = :id") suspend fun deleteConversation(id: Long)
    @Query("DELETE FROM conversations") suspend fun deleteAll()

    @Insert suspend fun insertMessage(m: MessageEntity): Long
    @Query("SELECT * FROM messages WHERE conversationId = :cid ORDER BY id") fun messages(cid: Long): Flow<List<MessageEntity>>
    @Query("SELECT * FROM messages WHERE conversationId = :cid ORDER BY id") suspend fun messageList(cid: Long): List<MessageEntity>
    @Query("UPDATE messages SET text = :text, status = :status, model = :model, inputTokens = :inTok, outputTokens = :outTok WHERE id = :id")
    suspend fun finishMessage(id: Long, text: String, status: String, model: String?, inTok: Long, outTok: Long)
    @Query("UPDATE messages SET text = :text WHERE id = :id") suspend fun updateText(id: Long, text: String)
    /** A reply left STREAMING by a killed process is marked STOPPED on next start. */
    @Query("UPDATE messages SET status = 'stopped' WHERE status = 'streaming'") suspend fun closeDanglingStreams()
    @Query("SELECT COALESCE(SUM(inputTokens),0) AS inputTokens, COALESCE(SUM(outputTokens),0) AS outputTokens, COUNT(*) AS replies FROM messages WHERE role = 'assistant' AND outputTokens > 0")
    fun usage(): Flow<UsageTotals>
}
