package com.amr.companion

import android.app.Application
import com.amr.companion.ai.AiProvider
import com.amr.companion.ai.ClaudeProvider
import android.util.Base64
import com.amr.companion.data.AudioDatabase
import com.amr.companion.data.CompanionDatabase
import java.security.SecureRandom
import com.amr.companion.data.SettingsRepository
import com.amr.companion.security.SecretStore
import com.amr.companion.voice.SpeechOutput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Manual dependency container (small enough not to need a DI framework yet). */
class CompanionApp : Application() {
    lateinit var secrets: SecretStore; private set
    lateinit var settings: SettingsRepository; private set
    lateinit var db: CompanionDatabase; private set
    lateinit var ai: AiProvider; private set
    lateinit var chat: ChatController; private set
    lateinit var speech: SpeechOutput; private set
    lateinit var memory: MemoryService; private set
    lateinit var voice: VoiceController; private set
    lateinit var tasks: TaskService; private set
    lateinit var audioIntelligence: AudioIntelligence; private set
    /** Encrypted transcript database, opened on first use. */
    val audio: AudioDatabase by lazy { openAudioDb() }
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        secrets = SecretStore(this)
        settings = SettingsRepository(this)
        db = CompanionDatabase.create(this)
        ai = ClaudeProvider { secrets.get(SecretStore.ANTHROPIC_API_KEY) }
        speech = SpeechOutput(this)
        tasks = TaskService(db.tasks(), db.memories())
        memory = MemoryService(db.memories(), db.conversations(), settings, ai, appScope, tasks)
        audioIntelligence = AudioIntelligence({ audio }, db.memories(), tasks, settings, ai, appScope)
        chat = ChatController(db.conversations(), settings, ai, appScope, speech, memory, tasks, audioIntelligence)
        voice = VoiceController(this, chat, settings, appScope)
        appScope.launch { db.conversations().closeDanglingStreams() }
        appScope.launch { runCatching { tasks.syncFromMemory() } }
        appScope.launch(Dispatchers.IO) { runCatching { audioIntelligence.recover() } }
        Notifications.channels(this)
        appScope.launch { settings.settings.collect { ListeningSchedule.apply(this@CompanionApp, it.listening) } }
        // Listening mode pauses while the user talks to the assistant by voice or a reply is spoken.
        appScope.launch {
            kotlinx.coroutines.flow.combine(voice.listening, speech.speaking) { a, b -> a || b }.collect {
                if (it) ListeningHub.hold(ListeningHub.Pause.VOICE_CHAT) else ListeningHub.release(ListeningHub.Pause.VOICE_CHAT)
            }
        }
        // The visual character was removed (Product Direction V2): delete any portrait saved by Phase 1-2.
        appScope.launch(Dispatchers.IO) { java.io.File(filesDir, "avatar").deleteRecursively() }
    }

    /**
     * The 32-byte database key is random, created once, and kept encrypted by
     * the Android Keystore. If the key is gone (e.g. app data partly restored or
     * Keystore reset), the old encrypted file cannot be read and is removed.
     */
    private fun openAudioDb(): AudioDatabase {
        val stored = secrets.get(AUDIO_DB_KEY)
        val key = if (stored != null) Base64.decode(stored, Base64.NO_WRAP) else {
            deleteDatabase(AudioDatabase.FILE)
            ByteArray(32).also { SecureRandom().nextBytes(it); secrets.put(AUDIO_DB_KEY, Base64.encodeToString(it, Base64.NO_WRAP)) }
        }
        return AudioDatabase.create(this, key)
    }

    private companion object { const val AUDIO_DB_KEY = "audio_db_key" }
}
