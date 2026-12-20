package com.amr.companion

import android.app.Application
import com.amr.companion.ai.AiProvider
import com.amr.companion.ai.ClaudeProvider
import com.amr.companion.data.CompanionDatabase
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
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        secrets = SecretStore(this)
        settings = SettingsRepository(this)
        db = CompanionDatabase.create(this)
        ai = ClaudeProvider { secrets.get(SecretStore.ANTHROPIC_API_KEY) }
        speech = SpeechOutput(this)
        memory = MemoryService(db.memories(), db.conversations(), settings, ai, appScope)
        chat = ChatController(db.conversations(), settings, ai, appScope, speech, memory)
        voice = VoiceController(this, chat, settings, appScope)
        appScope.launch { db.conversations().closeDanglingStreams() }
        // The visual character was removed (Product Direction V2): delete any portrait saved by Phase 1-2.
        appScope.launch(Dispatchers.IO) { java.io.File(filesDir, "avatar").deleteRecursively() }
    }
}
