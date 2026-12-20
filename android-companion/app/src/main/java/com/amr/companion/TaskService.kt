package com.amr.companion

import com.amr.companion.ai.MemoryExtraction
import com.amr.companion.ai.PromptBuilder
import com.amr.companion.data.MemoryCategory
import com.amr.companion.data.MemoryDao
import com.amr.companion.data.MemoryEntity
import com.amr.companion.data.MemoryStatus
import com.amr.companion.data.TaskDao
import com.amr.companion.data.TaskEntity
import com.amr.companion.data.TaskStatus
import com.amr.companion.data.toTask

/**
 * Tasks and commitments (Phase 5). A task is created when the user confirms
 * a commitment, task or deadline memory record, or by hand. Status changes
 * found in later conversations are only suggestions until the user confirms.
 */
class TaskService(private val tasks: TaskDao, private val memories: MemoryDao) {

    /** Creates tasks for confirmed actionable records that have none (e.g. confirmed before this version). */
    suspend fun syncFromMemory() {
        val now = System.currentTimeMillis()
        memories.confirmedActionableWithoutTask().forEach { tasks.insertIfNew(it.toTask(now)) }
    }

    suspend fun onMemoryConfirmed(m: MemoryEntity) {
        if (m.status == MemoryStatus.CONFIRMED && m.category in MemoryCategory.ACTIONABLE) tasks.insertIfNew(m.toTask(System.currentTimeMillis()))
    }

    /** Open tasks offered to extraction so it can report progress on them. */
    suspend fun openRefs(limit: Int = 40): List<MemoryExtraction.TaskRef> =
        tasks.active().take(limit).map { MemoryExtraction.TaskRef(it.id, it.title, it.status, it.owner, it.dueDate) }

    /** Active tasks for the chat prompt. */
    suspend fun promptLines(limit: Int = 15): List<PromptBuilder.TaskLine> =
        tasks.active().take(limit).map { PromptBuilder.TaskLine(it.id, it.title, it.status, it.owner, it.dueDate, it.project) }

    /** Stores status changes found in a source as suggestions. Same-status suggestions are ignored. */
    suspend fun suggest(updates: List<MemoryExtraction.TaskUpdate>, sourceType: String, sourceRefId: Long?) {
        val now = System.currentTimeMillis()
        for (u in updates) {
            val t = tasks.get(u.taskId) ?: continue
            if (t.status == u.status) continue
            tasks.update(t.copy(suggestedStatus = u.status, suggestedEvidence = u.evidence, suggestedSourceType = sourceType,
                suggestedSourceRefId = sourceRefId, suggestedAt = now))
        }
    }

    suspend fun acceptSuggestion(t: TaskEntity) {
        val s = t.suggestedStatus ?: return
        tasks.update(withStatus(t, s).copy(suggestedStatus = null, suggestedEvidence = "", suggestedSourceType = null, suggestedSourceRefId = null, suggestedAt = null))
    }

    suspend fun dismissSuggestion(t: TaskEntity) =
        tasks.update(t.copy(suggestedStatus = null, suggestedEvidence = "", suggestedSourceType = null, suggestedSourceRefId = null, suggestedAt = null))

    suspend fun setStatus(t: TaskEntity, status: String) = tasks.update(withStatus(t, status))

    suspend fun save(t: TaskEntity) {
        val now = System.currentTimeMillis()
        if (t.id == 0L) tasks.insert(t.copy(createdAt = now, updatedAt = now)) else tasks.update(t.copy(updatedAt = now))
    }

    suspend fun delete(id: Long) = tasks.delete(id)

    private fun withStatus(t: TaskEntity, status: String): TaskEntity {
        val now = System.currentTimeMillis()
        return t.copy(status = status, updatedAt = now, doneAt = if (status == TaskStatus.DONE) now else null)
    }
}
