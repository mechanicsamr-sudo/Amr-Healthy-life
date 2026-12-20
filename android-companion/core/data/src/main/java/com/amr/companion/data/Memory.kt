package com.amr.companion.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** What kind of information a memory record holds. */
object MemoryCategory {
    const val FACT = "fact"
    const val PERSON = "person"
    const val PROJECT = "project"
    const val DECISION = "decision"
    const val COMMITMENT = "commitment"   // someone promised to do something
    const val TASK = "task"               // something the user needs to do
    const val DEADLINE = "deadline"
    const val EVENT = "event"
    const val PREFERENCE = "preference"
    const val NOTE = "note"
    val ALL = listOf(FACT, PERSON, PROJECT, DECISION, COMMITMENT, TASK, DEADLINE, EVENT, PREFERENCE, NOTE)
    /** Categories shown on the Tasks screen. */
    val ACTIONABLE = listOf(COMMITMENT, TASK, DEADLINE)
}

/** stated = the user (or the source) said it; inferred = the assistant concluded it. */
object MemoryBasis { const val STATED = "stated"; const val INFERRED = "inferred" }

/** suggested = waiting for the user's review; confirmed = approved (used by the assistant). */
object MemoryStatus { const val SUGGESTED = "suggested"; const val CONFIRMED = "confirmed" }

/** Where a record came from. Later phases add call, whatsapp, email, document. */
object MemorySource {
    const val CHAT = "chat"
    const val MANUAL = "manual"
    /** A conversation recorded by Listening mode; sourceConversationId is the audio conversation id. */
    const val AUDIO = "audio"
}

/**
 * One structured piece of personal memory. Every source (chat now; audio,
 * calls, WhatsApp, email later) writes this same record, so information can
 * be connected across sources.
 */
@Entity(
    tableName = "memories",
    indices = [Index("status"), Index("project"), Index("sourceConversationId"), Index("dueDate")],
)
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: String,
    /** The fact itself, one self-contained sentence. */
    val content: String,
    /** People involved, separated by "; ". */
    val people: String = "",
    val project: String? = null,
    /** For tasks and commitments: who has to act ([TaskOwner.ME], a person, or null). */
    val owner: String? = null,
    /** ISO date (yyyy-MM-dd) when the record has a deadline or date. */
    val dueDate: String? = null,
    val basis: String = MemoryBasis.STATED,
    /** 0..1, how sure the extraction was. Manual and confirmed-as-is records keep their value. */
    val confidence: Float = 1f,
    val status: String = MemoryStatus.SUGGESTED,
    val sourceType: String = MemorySource.CHAT,
    val sourceConversationId: Long? = null,
    val sourceMessageId: Long? = null,
    /** Short quote of the source text that supports the record ("why do you remember this"). */
    val sourceExcerpt: String = "",
    /** When the source happened. */
    val occurredAt: Long,
    val createdAt: Long,
    val updatedAt: Long,
    /** Normalised copy of the text fields for full-text search (see [SearchText]); set by [MemoryDao]. */
    val searchText: String = "",
) {
    fun withSearchText() = copy(searchText = SearchText.index(content, people, project, sourceExcerpt, category))

    fun peopleList(): List<String> = people.split(';').map { it.trim() }.filter { it.isNotEmpty() }
}

/** Full-text index over memory text, kept in sync by Room triggers. */
@Fts4(contentEntity = MemoryEntity::class, tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "memories_fts")
data class MemoryFts(val searchText: String)

data class ProjectSummary(val name: String, val count: Int, val lastUpdated: Long)

/** Writes always go through these methods so the search text is kept up to date. */
@Dao
abstract class MemoryDao {
    @Insert protected abstract suspend fun insertRaw(items: List<MemoryEntity>): List<Long>
    @Insert protected abstract suspend fun insertRaw(item: MemoryEntity): Long
    @Update protected abstract suspend fun updateRaw(item: MemoryEntity)

    suspend fun insert(items: List<MemoryEntity>): List<Long> = insertRaw(items.map { it.withSearchText() })
    suspend fun insert(item: MemoryEntity): Long = insertRaw(item.withSearchText())
    suspend fun update(item: MemoryEntity) = updateRaw(item.withSearchText())

    @Query("DELETE FROM memories WHERE id = :id") abstract suspend fun delete(id: Long)
    @Query("DELETE FROM memories") abstract suspend fun deleteAll()
    @Query("UPDATE memories SET status = 'confirmed', updatedAt = :t WHERE status = 'suggested'") abstract suspend fun confirmAllSuggested(t: Long)

    /** Suggestions first, then newest. */
    @Query("SELECT * FROM memories ORDER BY CASE status WHEN 'suggested' THEN 0 ELSE 1 END, updatedAt DESC")
    abstract fun observeAll(): Flow<List<MemoryEntity>>

    @Query("""SELECT memories.* FROM memories JOIN memories_fts ON memories.rowid = memories_fts.rowid
              WHERE memories_fts MATCH :match
              ORDER BY CASE memories.status WHEN 'suggested' THEN 0 ELSE 1 END, memories.updatedAt DESC""")
    abstract fun observeSearch(match: String): Flow<List<MemoryEntity>>

    @Query("SELECT COUNT(*) FROM memories WHERE status = 'suggested'") abstract fun suggestedCount(): Flow<Int>

    @Query("""SELECT project AS name, COUNT(*) AS count, MAX(updatedAt) AS lastUpdated FROM memories
              WHERE status = 'confirmed' AND project IS NOT NULL AND project != ''
              GROUP BY project ORDER BY lastUpdated DESC""")
    abstract fun projects(): Flow<List<ProjectSummary>>

    /** Confirmed commitments, tasks and deadlines: dated ones first (soonest first), then undated. */
    @Query("""SELECT * FROM memories WHERE status = 'confirmed' AND category IN ('commitment','task','deadline')
              ORDER BY CASE WHEN dueDate IS NULL THEN 1 ELSE 0 END, dueDate, updatedAt DESC""")
    abstract fun actionable(): Flow<List<MemoryEntity>>

    // ---- Retrieval for the assistant (confirmed records only) ----
    @Query("""SELECT memories.* FROM memories JOIN memories_fts ON memories.rowid = memories_fts.rowid
              WHERE memories_fts MATCH :match AND memories.status = 'confirmed'
              ORDER BY memories.updatedAt DESC LIMIT :limit""")
    abstract suspend fun searchConfirmed(match: String, limit: Int): List<MemoryEntity>

    @Query("SELECT * FROM memories WHERE status = 'confirmed' ORDER BY updatedAt DESC LIMIT :limit")
    abstract suspend fun recentConfirmed(limit: Int): List<MemoryEntity>

    @Query("""SELECT * FROM memories WHERE status = 'confirmed' AND dueDate IS NOT NULL AND dueDate <= :until
              ORDER BY dueDate LIMIT :limit""")
    abstract suspend fun dueConfirmed(until: String, limit: Int): List<MemoryEntity>

    @Query("SELECT content FROM memories") abstract suspend fun allContents(): List<String>
    @Query("SELECT content FROM memories ORDER BY updatedAt DESC LIMIT :limit") abstract suspend fun recentContents(limit: Int): List<String>
    @Query("SELECT DISTINCT project FROM memories WHERE project IS NOT NULL AND project != '' ORDER BY updatedAt DESC LIMIT 50")
    abstract suspend fun projectNames(): List<String>
    @Query("SELECT * FROM memories ORDER BY id") abstract suspend fun all(): List<MemoryEntity>
    @Query("SELECT * FROM memories WHERE id = :id") abstract suspend fun get(id: Long): MemoryEntity?
    @Query("SELECT * FROM memories WHERE status = 'suggested'") abstract suspend fun suggested(): List<MemoryEntity>
    /** Confirmed actionable records that have no task yet (backfill after the Phase 5 upgrade). */
    @Query("""SELECT * FROM memories WHERE status = 'confirmed' AND category IN ('commitment','task','deadline')
              AND id NOT IN (SELECT sourceMemoryId FROM tasks WHERE sourceMemoryId IS NOT NULL)""")
    abstract suspend fun confirmedActionableWithoutTask(): List<MemoryEntity>
}
