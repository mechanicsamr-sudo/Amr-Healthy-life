package com.amr.companion

import com.amr.companion.ai.AiError
import com.amr.companion.ai.AiEvent
import com.amr.companion.ai.AiProvider
import com.amr.companion.ai.ChatRequest
import com.amr.companion.ai.ChatTurn
import com.amr.companion.ai.MemoryExtraction
import com.amr.companion.ai.PromptBuilder
import com.amr.companion.data.AudioDatabase
import com.amr.companion.data.AudioStatus
import com.amr.companion.data.MemoryDao
import com.amr.companion.data.MemoryEntity
import com.amr.companion.data.MemorySource
import com.amr.companion.data.MemoryStatus
import com.amr.companion.data.SettingsRepository
import com.amr.companion.data.TranscriptSegmentEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Summaries of audio conversations recorded by Listening mode, with memory
 * and task-status suggestions from them (Phase 4). One Claude request per
 * audio conversation (more for very long ones).
 */
class AudioIntelligence(
    private val audioDb: () -> AudioDatabase,
    private val memories: MemoryDao,
    private val tasks: TaskService,
    private val settings: SettingsRepository,
    private val ai: AiProvider,
    private val scope: CoroutineScope,
) {
    private val lock = Mutex()
    private val _running = MutableStateFlow<Set<Long>>(emptySet())
    /** Audio conversations being summarised now. */
    val running: StateFlow<Set<Long>> = _running

    fun summarizeLater(conversationId: Long) { scope.launch { summarize(conversationId) } }

    /** After a crash or kill: close what was left open, then summarise pending conversations if allowed. */
    suspend fun recover() {
        val dao = audioDb().audio()
        val now = System.currentTimeMillis()
        // Never touch the session that is running right now (it may have started just before this).
        val live = ListeningHub.state.value.let { if (it.running) it.sessionId else null }
        dao.openConversations().filter { it.sessionId != live }
            .forEach { dao.updateConversation(it.copy(status = if (it.wordCount < 12) AudioStatus.SHORT else AudioStatus.CLOSED)) }
        dao.openSessions().filter { it.id != live }.forEach { dao.updateSession(it.copy(endedAt = now, endReason = "killed")) }
        if (settings.settings.first().listening.autoSummarize) dao.unsummarised().filter { it.status == AudioStatus.CLOSED }.forEach { summarize(it.id) }
    }

    /** Returns true when a summary was stored. */
    suspend fun summarize(conversationId: Long): Boolean = lock.withLock {
        val dao = audioDb().audio()
        val conv = dao.conversation(conversationId) ?: return false
        if (conv.status == AudioStatus.OPEN || conv.status == AudioStatus.SUMMARISED) return false
        val segments = dao.segments(conversationId)
        if (segments.isEmpty()) return false
        _running.update { it + conversationId }
        try {
            val s = settings.settings.first()
            val zone = ZoneId.systemDefault()
            val openTasks = tasks.openRefs()
            val parts = chunk(segments)
            val titles = mutableListOf<String>()
            val summaries = mutableListOf<String>()
            var added = 0
            for (part in parts) {
                val source = part.map {
                    MemoryExtraction.SourceMessage(it.id, "speech", it.text,
                        Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDateTime().withNano(0).toString(), isNew = true)
                }
                val request = ChatRequest(
                    system = MemoryExtraction.system(LocalDate.now().toString(), MemoryExtraction.SourceKind.AUDIO),
                    turns = listOf(ChatTurn(ChatTurn.Role.USER, MemoryExtraction.userPrompt(source, memories.recentContents(60),
                        memories.projectNames(), openTasks, MemoryExtraction.SourceKind.AUDIO))),
                    model = s.model, effort = "low", maxTokens = 8000,
                    jsonSchema = MemoryExtraction.schemaFor(MemoryExtraction.SourceKind.AUDIO),
                )
                val (text, failure, refused) = collect(request)
                if (failure != null) {
                    dao.updateConversation(conv.copy(status = AudioStatus.FAILED, failure = failure.kind.name))
                    return false
                }
                if (refused) continue
                val r = MemoryExtraction.parseAll(text, part.map { it.id }.toSet(), memories.allContents(), openTasks.map { it.id }.toSet())
                r.title?.let(titles::add)
                r.summary?.let(summaries::add)
                val byId = part.associateBy { it.id }
                val now = System.currentTimeMillis()
                memories.insert(r.items.map { c ->
                    MemoryEntity(
                        category = c.category, content = c.content, people = c.people.joinToString("; "), project = c.project, owner = c.owner,
                        dueDate = c.dueDate, basis = c.basis, confidence = c.confidence, status = MemoryStatus.SUGGESTED,
                        sourceType = MemorySource.AUDIO, sourceConversationId = conversationId, sourceMessageId = c.sourceMessageId,
                        sourceExcerpt = c.excerpt, occurredAt = c.sourceMessageId?.let { byId[it]?.startedAt } ?: conv.startedAt,
                        createdAt = now, updatedAt = now,
                    )
                })
                tasks.suggest(r.taskUpdates, MemorySource.AUDIO, conversationId)
                added += r.items.size
            }
            dao.updateConversation(conv.copy(status = AudioStatus.SUMMARISED, title = titles.firstOrNull().orEmpty(),
                summary = summaries.joinToString("\n\n"), memoryAdded = added, failure = ""))
            true
        } finally {
            _running.update { it - conversationId }
        }
    }

    /** Summaries from the last 24 hours, for the chat prompt. */
    suspend fun promptLines(limit: Int = 5, maxChars: Int = 2500): List<PromptBuilder.AudioLine> {
        val since = System.currentTimeMillis() - 24 * 3_600_000L
        val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        val zone = ZoneId.systemDefault()
        var used = 0
        return runCatching { audioDb().audio().summarisedSince(since, limit) }.getOrDefault(emptyList())
            .takeWhile { used += it.summary.length + it.title.length + 30; used <= maxChars }
            .map { PromptBuilder.AudioLine(it.id, Instant.ofEpochMilli(it.startedAt).atZone(zone).format(fmt), it.title, it.summary) }
    }

    private data class Reply(val text: String, val failure: AiError?, val refused: Boolean)

    private suspend fun collect(request: ChatRequest): Reply {
        val text = StringBuilder()
        var failure: AiError? = null
        var refused = false
        ai.streamReply(request).collect { ev ->
            when (ev) {
                is AiEvent.TextDelta -> text.append(ev.text)
                is AiEvent.Failed -> failure = ev.error
                is AiEvent.Refused -> refused = true
                is AiEvent.Completed -> {}
            }
        }
        return Reply(text.toString(), failure, refused)
    }

    /** Very long conversations are sent in parts of about [maxChars] characters. */
    private fun chunk(segments: List<TranscriptSegmentEntity>, maxChars: Int = 60_000): List<List<TranscriptSegmentEntity>> {
        val out = mutableListOf<MutableList<TranscriptSegmentEntity>>()
        var size = 0
        for (s in segments) {
            if (out.isEmpty() || size + s.text.length > maxChars) { out += mutableListOf<TranscriptSegmentEntity>(); size = 0 }
            out.last() += s
            size += s.text.length + 60
        }
        return out
    }
}
