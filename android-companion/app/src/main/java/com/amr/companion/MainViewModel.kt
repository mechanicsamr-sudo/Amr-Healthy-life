package com.amr.companion

import android.app.Application
import android.app.LocaleManager
import android.os.LocaleList
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.amr.companion.ai.AiEvent
import com.amr.companion.ai.ChatRequest
import com.amr.companion.ai.ChatTurn
import com.amr.companion.data.AppSettings
import com.amr.companion.data.ConversationEntity
import com.amr.companion.data.MemoryEntity
import com.amr.companion.data.MemoryStatus
import com.amr.companion.data.ProjectSummary
import com.amr.companion.data.SearchText
import com.amr.companion.data.UsageTotals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import com.amr.companion.security.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val c = app as CompanionApp
    val chat = c.chat
    val voice = c.voice
    val speech = c.speech

    /** Speaks a short sample with the current voice settings. */
    fun testVoice(text: String, arabic: Boolean) = viewModelScope.launch {
        val s = settings.value ?: return@launch
        if (!speech.awaitReady()) { chat.notice.value = ChatController.Notice(ChatController.NoticeKind.TTS_MISSING); return@launch }
        speech.stop()
        val r = speech.speak(text, if (arabic) "ar-EG" else "en-US", if (arabic) s.assistant.voiceId else s.assistant.voiceIdEn, s.voice.rate, s.voice.pitch)
        if (r == com.amr.companion.voice.SpeechOutput.Result.LANGUAGE_MISSING) chat.notice.value = ChatController.Notice(ChatController.NoticeKind.TTS_MISSING)
    }

    val settings: StateFlow<AppSettings?> = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val usage: StateFlow<UsageTotals> = c.db.conversations().usage().stateIn(viewModelScope, SharingStarted.Eagerly, UsageTotals(0, 0, 0))

    private val _maskedKey = MutableStateFlow(c.secrets.get(SecretStore.ANTHROPIC_API_KEY)?.let(SecretStore::mask))
    val maskedKey: StateFlow<String?> = _maskedKey

    sealed interface TestResult { data object Running : TestResult; data class Ok(val model: String) : TestResult; data class Fail(val kind: String, val detail: String) : TestResult }
    private val _test = MutableStateFlow<TestResult?>(null)
    val test: StateFlow<TestResult?> = _test

    fun update(t: (AppSettings) -> AppSettings) = viewModelScope.launch { c.settings.update(t) }

    fun applyLocale(tag: String) {
        val lm = getApplication<Application>().getSystemService(LocaleManager::class.java)
        if (lm.applicationLocales.toLanguageTags() != tag) lm.applicationLocales = LocaleList.forLanguageTags(tag)
    }

    fun saveKey(key: String) {
        val k = key.trim()
        if (k.isEmpty()) return
        c.secrets.put(SecretStore.ANTHROPIC_API_KEY, k)
        _maskedKey.value = SecretStore.mask(k)
        _test.value = null
    }

    fun removeKey() {
        c.secrets.remove(SecretStore.ANTHROPIC_API_KEY)
        _maskedKey.value = null
        _test.value = null
    }

    /** One tiny real request, so "connected" is only shown when the API actually answered. */
    fun testConnection() = viewModelScope.launch {
        val s = settings.value ?: return@launch
        _test.value = TestResult.Running
        var result: TestResult = TestResult.Fail("UNKNOWN", "no response")
        c.ai.streamReply(ChatRequest(system = "Reply with the single word OK.", turns = listOf(ChatTurn(ChatTurn.Role.USER, "ping")),
            model = s.model, effort = "low", maxTokens = 256)).collect { ev ->
            when (ev) {
                is AiEvent.Completed -> result = TestResult.Ok(ev.model ?: s.model)
                is AiEvent.Failed -> result = TestResult.Fail(ev.error.kind.name, ev.error.detail)
                is AiEvent.Refused -> result = TestResult.Ok(s.model)
                else -> {}
            }
        }
        _test.value = result
    }

    suspend fun exportFile(): File = DataExport.write(getApplication(), c.db.conversations(), c.db.memories())

    /** Deletes all conversations. Memory records stay (their source link shows as deleted). */
    fun deleteAll() = viewModelScope.launch {
        c.chat.newConversation()
        c.db.conversations().deleteAll()
    }

    fun deleteConversation(id: Long) = viewModelScope.launch {
        if (c.chat.activeConversation.value == id) c.chat.newConversation()
        c.db.conversations().deleteConversation(id)
    }

    // ---------------- Memory ----------------
    val memory = c.memory
    private val memDao = c.db.memories()
    val memorySearch = MutableStateFlow("")
    @OptIn(ExperimentalCoroutinesApi::class)
    val memories: StateFlow<List<MemoryEntity>> = memorySearch.flatMapLatest { q ->
        val match = SearchText.match(q, all = true)
        if (match == null) memDao.observeAll() else memDao.observeSearch(match)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val suggestedCount: StateFlow<Int> = memDao.suggestedCount().stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val projects: StateFlow<List<ProjectSummary>> = memDao.projects().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val actionable: StateFlow<List<MemoryEntity>> = memDao.actionable().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val conversations: StateFlow<List<ConversationEntity>> = c.db.conversations().conversations().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun confirmMemory(m: MemoryEntity) = viewModelScope.launch { memDao.update(m.copy(status = MemoryStatus.CONFIRMED, updatedAt = System.currentTimeMillis())) }
    fun confirmAllSuggested() = viewModelScope.launch { memDao.confirmAllSuggested(System.currentTimeMillis()) }
    /** Reject a suggestion or delete a record: it is removed completely. */
    fun deleteMemory(id: Long) = viewModelScope.launch { memDao.delete(id) }
    fun deleteAllMemory() = viewModelScope.launch { memDao.deleteAll() }

    /** Save an edit (an edited record counts as confirmed by the user) or a new manual record. */
    fun saveMemory(m: MemoryEntity) = viewModelScope.launch {
        val now = System.currentTimeMillis()
        if (m.id == 0L) memDao.insert(m.copy(createdAt = now, updatedAt = now, occurredAt = now, status = MemoryStatus.CONFIRMED))
        else memDao.update(m.copy(updatedAt = now, status = MemoryStatus.CONFIRMED))
    }

    fun suggestMemories(conversationId: Long) = c.memory.suggestFrom(conversationId, manual = true)
}
