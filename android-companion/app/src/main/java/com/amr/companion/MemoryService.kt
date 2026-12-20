package com.amr.companion

import com.amr.companion.ai.AiError
import com.amr.companion.ai.AiEvent
import com.amr.companion.ai.AiProvider
import com.amr.companion.ai.ChatRequest
import com.amr.companion.ai.ChatTurn
import com.amr.companion.ai.MemoryExtraction
import com.amr.companion.ai.PromptBuilder
import com.amr.companion.data.ConversationDao
import com.amr.companion.data.MemoryDao
import com.amr.companion.data.MemoryEntity
import com.amr.companion.data.MemorySource
import com.amr.companion.data.MemoryStatus
import com.amr.companion.data.MessageRole
import com.amr.companion.data.MessageStatus
import com.amr.companion.data.SearchText
import com.amr.companion.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Personal memory: suggests records from conversations (the user approves
 * them) and retrieves confirmed records for the assistant.
 */
class MemoryService(
    private val memories: MemoryDao,
    private val conversations: ConversationDao,
    private val settings: SettingsRepository,
    private val ai: AiProvider,
    private val scope: CoroutineScope,
    private val tasks: TaskService,
) {
    sealed interface State {
        data object Idle : State
        data class Running(val conversationId: Long) : State
        data class Done(val conversationId: Long, val added: Int, val manual: Boolean) : State
        data class Failed(val conversationId: Long, val kind: AiError.Kind, val detail: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state
    private val lock = Mutex()

    /** [manual]: the user asked for it (show "nothing new" too); automatic runs stay quiet when nothing is found. */
    fun suggestFrom(conversationId: Long, manual: Boolean = false) { scope.launch { suggest(conversationId, manual) } }

    /** Looks at messages not yet processed in this conversation and stores suggestions. Returns how many were added. */
    suspend fun suggest(conversationId: Long, manual: Boolean = false): Int = lock.withLock {
        val conv = conversations.conversation(conversationId) ?: return 0
        val msgs = conversations.messageList(conversationId).filter {
            it.role == MessageRole.USER || it.status == MessageStatus.COMPLETE || (it.status == MessageStatus.STOPPED && it.text.isNotBlank())
        }
        val firstNew = msgs.indexOfFirst { it.id > conv.memoryCursor }
        if (firstNew < 0 || msgs.drop(firstNew).none { it.role == MessageRole.USER }) {
            _state.value = State.Done(conversationId, 0, manual)
            return 0
        }
        val window = (msgs.subList(maxOf(0, firstNew - 4), firstNew) + msgs.drop(firstNew)).takeLast(40)
        val s = settings.settings.first()
        _state.value = State.Running(conversationId)

        val zone = ZoneId.systemDefault()
        val openTasks = tasks.openRefs()
        val source = window.map {
            MemoryExtraction.SourceMessage(it.id, it.role, it.text.take(4000),
                Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDateTime().withNano(0).toString(), isNew = it.id > conv.memoryCursor)
        }
        val request = ChatRequest(
            system = MemoryExtraction.system(LocalDate.now().toString()),
            turns = listOf(ChatTurn(ChatTurn.Role.USER, MemoryExtraction.userPrompt(source, memories.recentContents(60), memories.projectNames(), openTasks))),
            model = s.model, effort = "low", maxTokens = 8000, jsonSchema = MemoryExtraction.schema,
        )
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
        failure?.let {
            // Cursor not advanced: the same messages are tried again next time.
            _state.value = State.Failed(conversationId, it.kind, it.detail)
            return 0
        }
        val result = if (refused) null else MemoryExtraction.parseAll(text.toString(), window.map { it.id }.toSet(), memories.allContents(), openTasks.map { it.id }.toSet())
        val candidates = result?.items.orEmpty()
        val byId = window.associateBy { it.id }
        val now = System.currentTimeMillis()
        memories.insert(candidates.map { c ->
            MemoryEntity(
                category = c.category, content = c.content, people = c.people.joinToString("; "), project = c.project, owner = c.owner,
                dueDate = c.dueDate, basis = c.basis, confidence = c.confidence, status = MemoryStatus.SUGGESTED,
                sourceType = MemorySource.CHAT, sourceConversationId = conversationId, sourceMessageId = c.sourceMessageId,
                sourceExcerpt = c.excerpt, occurredAt = c.sourceMessageId?.let { byId[it]?.createdAt } ?: now,
                createdAt = now, updatedAt = now,
            )
        })
        result?.let { tasks.suggest(it.taskUpdates, MemorySource.CHAT, conversationId) }
        conversations.setMemoryCursor(conversationId, msgs.last().id)
        _state.value = State.Done(conversationId, candidates.size, manual)
        candidates.size
    }

    /** Confirmed records for the assistant: matches for [text], items due within a week, and the most recent ones. */
    suspend fun contextFor(text: String, maxChars: Int = 6000): List<PromptBuilder.MemoryLine> {
        val hits = SearchText.match(text, all = false)?.let { runCatching { memories.searchConfirmed(it, 15) }.getOrNull() }.orEmpty()
        val due = memories.dueConfirmed(LocalDate.now().plusDays(7).toString(), 10)
        val recent = memories.recentConfirmed(8)
        val zone = ZoneId.systemDefault()
        var used = 0
        return (hits + due + recent).distinctBy { it.id }.takeWhile { used += it.content.length + 80; used <= maxChars }.map {
            PromptBuilder.MemoryLine(it.id, Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate().toString(), it.category,
                it.content, it.people, it.project, it.dueDate, it.basis)
        }
    }

    fun clearState() { _state.value = State.Idle }
}
