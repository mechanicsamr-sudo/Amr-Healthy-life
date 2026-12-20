package com.amr.companion

import android.app.Application
import com.amr.companion.ai.AiProvider
import com.amr.companion.ai.ClaudeProvider
import com.amr.companion.data.CompanionDatabase
import com.amr.companion.data.SettingsRepository
import com.amr.companion.security.SecretStore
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
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        secrets = SecretStore(this)
        settings = SettingsRepository(this)
        db = CompanionDatabase.create(this)
        ai = ClaudeProvider { secrets.get(SecretStore.ANTHROPIC_API_KEY) }
        chat = ChatController(db.conversations(), settings, ai, appScope)
        appScope.launch { db.conversations().closeDanglingStreams() }
    }
}
