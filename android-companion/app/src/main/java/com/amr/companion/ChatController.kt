package com.amr.companion

import com.amr.companion.ai.AiError
import com.amr.companion.ai.AiEvent
import com.amr.companion.ai.AiProvider
import com.amr.companion.ai.ChatRequest
import com.amr.companion.ai.ChatTurn
import com.amr.companion.ai.ConversationHistory
import com.amr.companion.ai.PromptBuilder
import com.amr.companion.avatar.AvatarState
import com.amr.companion.data.AppSettings
import com.amr.companion.data.ConversationDao
import com.amr.companion.data.ConversationEntity
import com.amr.companion.data.Gender
import com.amr.companion.data.MessageEntity
import com.amr.companion.data.MessageRole
import com.amr.companion.data.MessageStatus
import com.amr.companion.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Orchestrates one conversation turn: saves the user message, builds the
 * prompt and history, streams the reply into the database, and drives the
 * avatar state. Lives in the application scope so a reply keeps streaming
 * when the user switches screens.
 */
class ChatController(
    private val dao: ConversationDao,
    private val settings: SettingsRepository,
    private val ai: AiProvider,
    private val scope: CoroutineScope,
) {
    val activeConversation = MutableStateFlow<Long?>(null)
    private val _avatar = MutableStateFlow(AvatarState.IDLE)
    val avatarState: StateFlow<AvatarState> = _avatar
    private val _speech = MutableStateFlow(0f)
    val speechLevel: StateFlow<Float> = _speech
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    private var replyJob: Job? = null
    private var settleJob: Job? = null

    init {
        scope.launch { activeConversation.value = dao.latest()?.id }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val messages: Flow<List<MessageEntity>> = activeConversation.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else dao.messages(id)
    }

    fun conversations(): Flow<List<ConversationEntity>> = dao.conversations()

    fun select(id: Long) { if (!_busy.value) activeConversation.value = id }
    fun newConversation() { if (!_busy.value) activeConversation.value = null }

    /** Text typed in the input box: the character looks attentive. */
    fun userTyping(active: Boolean) {
        if (_busy.value) return
        val s = _avatar.value
        if (active && (s == AvatarState.IDLE || s == AvatarState.INTERRUPTED)) _avatar.value = AvatarState.LISTENING
        if (!active && s == AvatarState.LISTENING) _avatar.value = AvatarState.IDLE
    }

    fun send(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || _busy.value) return
        _busy.value = true
        settleJob?.cancel()
        replyJob = scope.launch { runTurn(clean) }
    }

    /** Immediate stop: cancels the request; the partial reply is kept and marked "stopped". */
    fun stop() {
        replyJob?.cancel()
    }

    /** Asks again after an error: the failed reply is ignored by the history builder. */
    fun retryLast() {
        val cid = activeConversation.value ?: return
        if (_busy.value) return
        _busy.value = true
        settleJob?.cancel()
        replyJob = scope.launch { streamReply(cid, settings.settings.first()) }
    }

    private suspend fun runTurn(text: String) {
        val s = settings.settings.first()
        val now = System.currentTimeMillis()
        val cid = activeConversation.value ?: dao.insertConversation(
            ConversationEntity(title = text.take(48), createdAt = now, updatedAt = now)
        ).also { activeConversation.value = it }
        dao.insertMessage(MessageEntity(conversationId = cid, role = MessageRole.USER, text = text, status = MessageStatus.COMPLETE, createdAt = now))
        dao.touch(cid, now)
        streamReply(cid, s)
    }

    private suspend fun streamReply(cid: Long, s: AppSettings) {
        _avatar.value = AvatarState.PROCESSING
        val rows = dao.messageList(cid).map {
            ConversationHistory.Row(
                if (it.role == MessageRole.USER) ChatTurn.Role.USER else ChatTurn.Role.ASSISTANT,
                it.text,
                usable = it.status == MessageStatus.COMPLETE || (it.status == MessageStatus.STOPPED && it.text.isNotBlank()),
            )
        }
        val c = s.character
        val request = ChatRequest(
            system = PromptBuilder.system(
                PromptBuilder.Persona(
                    characterName = c.displayName(),
                    gender = if (c.gender == Gender.FEMALE) "female" else "male",
                    personality = c.personality.name, speakingStyle = c.speakingStyle.name,
                    replyLanguage = c.replyLanguage.name, replyLength = c.replyLength.name,
                    userName = s.userName,
                ),
                LocalDate.now().toString(),
            ),
            turns = ConversationHistory.build(rows),
            model = s.model,
            effort = s.effort.wire,
        )
        val msgId = dao.insertMessage(MessageEntity(conversationId = cid, role = MessageRole.ASSISTANT, text = "", status = MessageStatus.STREAMING,
            createdAt = System.currentTimeMillis(), characterName = c.displayName(), model = s.model))

        val buf = StringBuilder()
        var lastFlush = 0L
        var finalStatus = MessageStatus.STOPPED
        var usageIn = 0L; var usageOut = 0L; var model: String? = s.model
        val thinkingTimer = scope.launch { delay(1200); if (_avatar.value == AvatarState.PROCESSING) _avatar.value = AvatarState.THINKING }
        try {
            ai.streamReply(request).collect { ev ->
                when (ev) {
                    is AiEvent.TextDelta -> {
                        thinkingTimer.cancel()
                        _avatar.value = AvatarState.SPEAKING
                        _speech.value = (0.35f + ev.text.length / 40f).coerceAtMost(1f)
                        buf.append(ev.text)
                        val t = System.currentTimeMillis()
                        if (t - lastFlush > 120) { dao.updateText(msgId, buf.toString()); lastFlush = t }
                    }
                    is AiEvent.Completed -> {
                        finalStatus = MessageStatus.COMPLETE
                        usageIn = ev.usage?.inputTokens ?: 0; usageOut = ev.usage?.outputTokens ?: 0
                        model = ev.model ?: model
                    }
                    is AiEvent.Refused -> {
                        finalStatus = MessageStatus.REFUSED
                        buf.setLength(0); buf.append(ev.category ?: "")
                    }
                    is AiEvent.Failed -> {
                        finalStatus = MessageStatus.ERROR
                        buf.setLength(0); buf.append(ev.error.kind.name).append('\n').append(ev.error.detail.take(300))
                    }
                }
            }
        } finally {
            thinkingTimer.cancel()
            val status = finalStatus
            // NonCancellable-free: these DAO calls run on Room's own executor via the app scope.
            scope.launch {
                dao.finishMessage(msgId, buf.toString(), status, model, usageIn, usageOut)
                dao.touch(cid, System.currentTimeMillis())
            }
            _speech.value = 0f
            _busy.value = false
            _avatar.value = when (status) {
                MessageStatus.COMPLETE -> AvatarState.IDLE
                MessageStatus.STOPPED -> AvatarState.INTERRUPTED
                else -> AvatarState.ERROR
            }
            if (status != MessageStatus.COMPLETE) {
                settleJob = scope.launch { delay(if (status == MessageStatus.STOPPED) 1800 else 6000); if (!_busy.value) _avatar.value = AvatarState.IDLE }
            }
        }
    }

    companion object {
        fun errorKind(text: String): AiError.Kind? =
            AiError.Kind.entries.firstOrNull { it.name == text.substringBefore('\n') }
    }
}
