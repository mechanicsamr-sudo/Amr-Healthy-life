package com.amr.companion

import com.amr.companion.ai.AiError
import com.amr.companion.ai.AiEvent
import com.amr.companion.ai.AiProvider
import com.amr.companion.ai.ChatRequest
import com.amr.companion.ai.ChatTurn
import com.amr.companion.ai.ConversationHistory
import com.amr.companion.ai.PromptBuilder
import com.amr.companion.data.AppSettings
import com.amr.companion.data.ConversationDao
import com.amr.companion.data.ConversationEntity
import com.amr.companion.data.MessageEntity
import com.amr.companion.data.MessageRole
import com.amr.companion.data.MessageStatus
import com.amr.companion.data.SettingsRepository
import com.amr.companion.data.SpeakMode
import com.amr.companion.voice.Script
import com.amr.companion.voice.SentenceChunker
import com.amr.companion.voice.SpeechOutput
import com.amr.companion.voice.TtsText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.job
import kotlin.coroutines.coroutineContext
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
 * assistant status. Lives in the application scope so a reply keeps streaming
 * when the user switches screens.
 */
class ChatController(
    private val dao: ConversationDao,
    private val settings: SettingsRepository,
    private val ai: AiProvider,
    private val scope: CoroutineScope,
    private val speech: SpeechOutput,
    private val memory: MemoryService,
    private val tasks: TaskService,
    private val audio: AudioIntelligence,
) {
    /** Voice problems shown to the user (recognition or text-to-speech). */
    enum class NoticeKind { NO_MATCH, LANGUAGE_UNAVAILABLE, NO_RECOGNIZER, NETWORK, BUSY, PERMISSION, TTS_MISSING, OTHER }
    data class Notice(val kind: NoticeKind, val code: Int = 0)
    val notice = MutableStateFlow<Notice?>(null)

    private val _spokenReplyDone = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Emits after a reply has been fully generated and fully spoken (used by hands-free mode). */
    val spokenReplyDone: SharedFlow<Unit> = _spokenReplyDone

    val activeConversation = MutableStateFlow<Long?>(null)
    private val _state = MutableStateFlow(AssistantState.IDLE)
    val state: StateFlow<AssistantState> = _state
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

    /** Text typed in the input box: status shows the assistant is attentive. */
    fun userTyping(active: Boolean) {
        if (_busy.value) return
        val s = _state.value
        if (active && (s == AssistantState.IDLE || s == AssistantState.INTERRUPTED)) _state.value = AssistantState.LISTENING
        if (!active && s == AssistantState.LISTENING) _state.value = AssistantState.IDLE
    }

    /** [spoken]: the user said this by voice (affects reply style and whether it is read aloud). */
    fun send(text: String, spoken: Boolean = false) {
        val clean = text.trim()
        if (clean.isEmpty() || _busy.value) return
        _busy.value = true
        settleJob?.cancel()
        replyJob = scope.launch { runTurn(clean, spoken) }
    }

    /** Immediate stop: cancels the request and silences speech; the partial reply is kept and marked "stopped". */
    fun stop() {
        speech.stop()
        replyJob?.cancel()
    }

    suspend fun stopAndJoin() {
        stop()
        replyJob?.join()
    }

    /** Avatar state while the microphone is in use (only when no reply is running). */
    fun voiceState(state: AssistantState, level: Float = 0f) {
        if (_busy.value) return
        settleJob?.cancel()
        _state.value = state
        _speech.value = level
    }

    /** Asks again after an error: the failed reply is ignored by the history builder. */
    fun retryLast() {
        val cid = activeConversation.value ?: return
        if (_busy.value) return
        _busy.value = true
        settleJob?.cancel()
        replyJob = scope.launch { streamReply(cid, settings.settings.first(), spoken = false) }
    }

    private suspend fun runTurn(text: String, spoken: Boolean) {
        val s = settings.settings.first()
        val now = System.currentTimeMillis()
        val cid = activeConversation.value ?: dao.insertConversation(
            ConversationEntity(title = text.take(48), createdAt = now, updatedAt = now)
        ).also { activeConversation.value = it }
        dao.insertMessage(MessageEntity(conversationId = cid, role = MessageRole.USER, text = text, status = MessageStatus.COMPLETE, createdAt = now))
        dao.touch(cid, now)
        streamReply(cid, s, spoken)
    }

    private suspend fun streamReply(cid: Long, s: AppSettings, spoken: Boolean) {
        _state.value = AssistantState.PROCESSING
        val stored = dao.messageList(cid)
        val rows = stored.map {
            ConversationHistory.Row(
                if (it.role == MessageRole.USER) ChatTurn.Role.USER else ChatTurn.Role.ASSISTANT,
                it.text,
                usable = it.status == MessageStatus.COMPLETE || (it.status == MessageStatus.STOPPED && it.text.isNotBlank()),
            )
        }
        val c = s.assistant
        // Confirmed memory relevant to the latest user message (never suggestions).
        val memories = runCatching { memory.contextFor(stored.lastOrNull { it.role == MessageRole.USER }?.text.orEmpty()) }.getOrDefault(emptyList())
        val taskLines = runCatching { tasks.promptLines() }.getOrDefault(emptyList())
        val audioLines = runCatching { audio.promptLines() }.getOrDefault(emptyList())
        var speak = when (s.voice.speakMode) {
            SpeakMode.NEVER -> false
            SpeakMode.ALWAYS -> true
            SpeakMode.VOICE_TURNS -> spoken
        }
        if (speak && !speech.awaitReady()) { speak = false; notice.value = Notice(NoticeKind.TTS_MISSING) }
        val request = ChatRequest(
            system = PromptBuilder.system(
                PromptBuilder.Persona(
                    tone = c.personality.name, speakingStyle = c.speakingStyle.name,
                    replyLanguage = c.replyLanguage.name, replyLength = c.replyLength.name,
                    userName = s.userName,
                ),
                LocalDate.now().toString(),
                voice = speak,
                memories = memories,
                tasks = taskLines,
                audio = audioLines,
            ),
            turns = ConversationHistory.build(rows),
            model = s.model,
            effort = s.effort.wire,
        )
        val msgId = dao.insertMessage(MessageEntity(conversationId = cid, role = MessageRole.ASSISTANT, text = "", status = MessageStatus.STREAMING,
            createdAt = System.currentTimeMillis(), model = s.model))

        val buf = StringBuilder()
        var lastFlush = 0L
        var finalStatus = MessageStatus.STOPPED
        var usageIn = 0L; var usageOut = 0L; var model: String? = s.model
        var finished = false
        val thinkingTimer = scope.launch { delay(1200); if (_state.value == AssistantState.PROCESSING) _state.value = AssistantState.THINKING }
        val chunker = SentenceChunker()
        // With speech on, the status is "speaking" when audio plays, not when text arrives.
        val speechWatch = if (speak) scope.launch {
            combine(speech.speaking, speech.level) { on, lv -> on to lv }.collect { (on, lv) ->
                if (on) { thinkingTimer.cancel(); _state.value = AssistantState.SPEAKING; _speech.value = lv }
            }
        } else null
        fun say(sentence: String) {
            val t = TtsText.clean(sentence)
            if (t.isEmpty()) return
            val arabic = Script.isMostlyArabic(t)
            val r = speech.speak(t, if (arabic) "ar-EG" else "en-US", if (arabic) c.voiceId else c.voiceIdEn, s.voice.rate, s.voice.pitch)
            if (r == SpeechOutput.Result.LANGUAGE_MISSING) notice.value = Notice(NoticeKind.TTS_MISSING)
        }
        try {
            ai.streamReply(request).collect { ev ->
                when (ev) {
                    is AiEvent.TextDelta -> {
                        if (speak) {
                            chunker.push(ev.text).forEach(::say)
                        } else {
                            thinkingTimer.cancel()
                            _state.value = AssistantState.SPEAKING
                            _speech.value = (0.35f + ev.text.length / 40f).coerceAtMost(1f)
                        }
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
            if (speak && finalStatus == MessageStatus.COMPLETE) {
                // Text is complete: save it now, then wait while the last sentences are spoken.
                chunker.flush().forEach(::say)
                dao.finishMessage(msgId, buf.toString(), finalStatus, model, usageIn, usageOut)
                dao.touch(cid, System.currentTimeMillis())
                finished = true
                speech.awaitIdle()
            }
        } finally {
            thinkingTimer.cancel()
            speechWatch?.cancel()
            if (speak) speech.stop()
            val status = finalStatus
            val cancelled = coroutineContext.job.isCancelled
            if (!finished) {
                // These DAO calls run on Room's own executor via the app scope (works after cancellation too).
                scope.launch {
                    dao.finishMessage(msgId, buf.toString(), status, model, usageIn, usageOut)
                    dao.touch(cid, System.currentTimeMillis())
                }
            }
            _speech.value = 0f
            _busy.value = false
            _state.value = when {
                cancelled || status == MessageStatus.STOPPED -> AssistantState.INTERRUPTED
                status == MessageStatus.COMPLETE -> AssistantState.IDLE
                else -> AssistantState.ERROR
            }
            if (_state.value != AssistantState.IDLE) {
                val shown = _state.value
                settleJob = scope.launch {
                    delay(if (shown == AssistantState.INTERRUPTED) 1800 else 6000)
                    if (!_busy.value && _state.value == shown) _state.value = AssistantState.IDLE
                }
            } else if (speak) {
                _spokenReplyDone.tryEmit(Unit)
            }
            if (status == MessageStatus.COMPLETE && s.memory.autoSuggest) memory.suggestFrom(cid)
        }
    }

    companion object {
        fun errorKind(text: String): AiError.Kind? =
            AiError.Kind.entries.firstOrNull { it.name == text.substringBefore('\n') }
    }
}
