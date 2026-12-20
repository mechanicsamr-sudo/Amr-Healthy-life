package com.amr.companion.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** A chat conversation with the assistant. */
@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    /** Last message id already processed for memory suggestions. */
    @ColumnInfo(defaultValue = "0") val memoryCursor: Long = 0,
)

object MessageRole { const val USER = "user"; const val ASSISTANT = "assistant" }

object MessageStatus {
    const val COMPLETE = "complete"
    const val STREAMING = "streaming"
    const val STOPPED = "stopped"      // user interrupted the reply
    const val ERROR = "error"          // request failed; text holds the error shown to the user
    const val REFUSED = "refused"
}

@Entity(
    tableName = "messages",
    foreignKeys = [ForeignKey(entity = ConversationEntity::class, parentColumns = ["id"], childColumns = ["conversationId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("conversationId")],
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    val role: String,
    val text: String,
    val status: String,
    val createdAt: Long,
    /** Legacy (Phase 1-2): name of the removed character; kept so old rows stay readable. */
    val characterName: String? = null,
    val model: String? = null,
    val inputTokens: Long = 0,
    val outputTokens: Long = 0,
)

data class UsageTotals(val inputTokens: Long, val outputTokens: Long, val replies: Long)
