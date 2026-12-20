package com.amr.companion.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** open = to do; waiting = waiting on someone else; done; cancelled. */
object TaskStatus {
    const val OPEN = "open"
    const val WAITING = "waiting"
    const val DONE = "done"
    const val CANCELLED = "cancelled"
    val ALL = listOf(OPEN, WAITING, DONE, CANCELLED)
    val ACTIVE = listOf(OPEN, WAITING)
}

/** Who has to act. "me" = the user; anything else is the name or role of another person. */
object TaskOwner { const val ME = "me" }

/**
 * A task or commitment the user is tracking (Phase 5). Created from a
 * confirmed memory record or by hand. A status change found in a later
 * conversation is stored as a suggestion (suggestedStatus) until the user
 * confirms it.
 */
@Entity(
    tableName = "tasks",
    indices = [Index("status"), Index("dueDate"), Index(value = ["sourceMemoryId"], unique = true)],
)
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val notes: String = "",
    val status: String = TaskStatus.OPEN,
    /** [TaskOwner.ME], another person's name, or null when unknown. */
    val owner: String? = null,
    /** Other people involved, separated by "; ". */
    val people: String = "",
    val project: String? = null,
    /** yyyy-MM-dd. */
    val dueDate: String? = null,
    /** Where it came from: [MemorySource] values. */
    val sourceType: String = MemorySource.MANUAL,
    /** The memory record it was created from (unique: one task per record). */
    val sourceMemoryId: Long? = null,
    /** Chat conversation id or audio conversation id, depending on [sourceType]. */
    val sourceRefId: Long? = null,
    val sourceExcerpt: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    val doneAt: Long? = null,
    /** A status change suggested from a later source, waiting for the user's confirmation. */
    val suggestedStatus: String? = null,
    val suggestedEvidence: String = "",
    val suggestedSourceType: String? = null,
    val suggestedSourceRefId: Long? = null,
    val suggestedAt: Long? = null,
) {
    val active: Boolean get() = status in TaskStatus.ACTIVE
}

@Dao
abstract class TaskDao {
    @Insert abstract suspend fun insert(task: TaskEntity): Long
    /** Ignored when a task already exists for the same memory record. */
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun insertIfNew(task: TaskEntity): Long
    @Update abstract suspend fun update(task: TaskEntity)
    @Query("DELETE FROM tasks WHERE id = :id") abstract suspend fun delete(id: Long)
    @Query("DELETE FROM tasks") abstract suspend fun deleteAll()
    @Query("SELECT * FROM tasks WHERE id = :id") abstract suspend fun get(id: Long): TaskEntity?

    /** Active first (dated soonest first, then undated), then finished (newest first). */
    @Query("""SELECT * FROM tasks ORDER BY
              CASE WHEN status IN ('open','waiting') THEN 0 ELSE 1 END,
              CASE WHEN status IN ('open','waiting') AND dueDate IS NULL THEN 1 ELSE 0 END,
              CASE WHEN status IN ('open','waiting') THEN dueDate END,
              updatedAt DESC""")
    abstract fun observeAll(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE status IN ('open','waiting') ORDER BY CASE WHEN dueDate IS NULL THEN 1 ELSE 0 END, dueDate, updatedAt DESC")
    abstract suspend fun active(): List<TaskEntity>

    @Query("SELECT COUNT(*) FROM tasks WHERE suggestedStatus IS NOT NULL") abstract fun suggestionCount(): Flow<Int>

    @Query("SELECT * FROM tasks ORDER BY id") abstract suspend fun all(): List<TaskEntity>
}

/** Turns a confirmed actionable memory record into a task. */
fun MemoryEntity.toTask(now: Long): TaskEntity = TaskEntity(
    title = content, owner = owner, people = people, project = project, dueDate = dueDate,
    sourceType = sourceType, sourceMemoryId = id, sourceRefId = sourceConversationId, sourceExcerpt = sourceExcerpt,
    createdAt = now, updatedAt = now,
)
