package com.amr.companion

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.speech.SpeechRecognizer
import com.amr.companion.ChatController.Notice
import com.amr.companion.ChatController.NoticeKind
import com.amr.companion.avatar.AvatarState
import com.amr.companion.data.AppLanguage
import com.amr.companion.data.AppSettings
import com.amr.companion.data.Recognition
import com.amr.companion.data.ReplyLanguage
import com.amr.companion.data.SettingsRepository
import com.amr.companion.voice.SpeechInput
import com.amr.companion.voice.SpeechInput.Engine
import com.amr.companion.voice.SpeechInput.Event
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Voice turns: microphone -> speech recognition -> chat -> spoken reply.
 *
 * The microphone is used only after the user taps the mic (or, in hands-free
 * mode, right after a spoken reply the user started by voice) and only while
 * the app is on screen. Leaving the app closes the microphone.
 */
class VoiceController(
    context: Context,
    private val chat: ChatController,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
) {
    private val ctx = context.applicationContext
    val input = SpeechInput(ctx)

    private val _listening = MutableStateFlow(false)
    val listening: StateFlow<Boolean> = _listening
    private val _partial = MutableStateFlow("")
    /** Live transcript while the user is speaking. */
    val partial: StateFlow<String> = _partial
    private val _lastEngine = MutableStateFlow<Engine?>(null)
    val lastEngine: StateFlow<Engine?> = _lastEngine

    private var listenJob: Job? = null
    @Volatile private var foreground = true
    /** True while a voice conversation is going on (hands-free continues only then). */
    @Volatile private var conversation = false

    init {
        scope.launch {
            chat.spokenReplyDone.collect {
                val s = settings.settings.first()
                if (s.voice.handsFree && conversation && foreground) startListening()
                else conversation = false
            }
        }
    }

    fun hasPermission() = ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** The mic button: start talking / "done talking" / interrupt the character and talk. */
    fun micPressed() {
        when {
            _listening.value -> input.finish()
            chat.busy.value -> scope.launch(Dispatchers.Main) { chat.stopAndJoin(); startListening() }
            else -> startListening()
        }
    }

    fun permissionDenied() { chat.notice.value = Notice(NoticeKind.PERMISSION) }

    fun startListening() {
        if (!hasPermission()) { permissionDenied(); return }
        if (!foreground) return
        listenJob?.cancel()
        conversation = true
        listenJob = scope.launch(Dispatchers.Main) { runListen(settings.settings.first()) }
    }

    /** Closes the microphone without sending anything. */
    fun cancelListening() {
        listenJob?.cancel()
        listenJob = null
        _listening.value = false
        _partial.value = ""
        conversation = false
        chat.voiceState(AvatarState.IDLE)
    }

    /** Stops everything: microphone, reply and speech. */
    fun stopAll() {
        cancelListening()
        chat.stop()
    }

    fun onForeground(visible: Boolean) {
        foreground = visible
        if (!visible && _listening.value) cancelListening()
        if (!visible) conversation = false
    }

    private suspend fun runListen(s: AppSettings) {
        val tag = recognitionTag(s)
        chat.notice.value = null
        _partial.value = ""
        _listening.value = true
        chat.voiceState(AvatarState.LISTENING)

        val engines = buildList {
            if (input.onDeviceAvailable()) add(Engine.ON_DEVICE)
            if (s.voice.recognition == Recognition.ON_DEVICE_FIRST && input.serviceAvailable()) add(Engine.SERVICE)
        }
        if (engines.isEmpty()) {
            finishWithout(Notice(NoticeKind.NO_RECOGNIZER))
            return
        }
        var finalText = ""
        var failure: Event.Failed? = null
        try {
            for (engine in engines) {
                failure = null
                var started = false
                input.listen(tag, engine).collect { ev ->
                    when (ev) {
                        is Event.Ready -> { started = true; _lastEngine.value = ev.engine }
                        is Event.Level -> chat.voiceState(AvatarState.LISTENING, ev.value)
                        is Event.Partial -> _partial.value = ev.text
                        Event.EndOfSpeech -> chat.voiceState(AvatarState.PROCESSING)
                        is Event.Final -> finalText = ev.text.trim()
                        is Event.Failed -> failure = ev
                    }
                }
                val f = failure
                // On-device recognizer could not start or lacks the language: try the phone's speech service if allowed.
                if (f != null && f.engine == Engine.ON_DEVICE && engine != engines.last() &&
                    (f.code in SpeechInput.LANGUAGE_ERRORS || (!started && f.code != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS))) continue
                break
            }
        } finally {
            _listening.value = false
        }
        if (finalText.isNotEmpty()) {
            _partial.value = ""
            chat.send(finalText, spoken = true)
            return
        }
        finishWithout(failure?.let { Notice(kindOf(it.code), it.code) } ?: Notice(NoticeKind.NO_MATCH))
    }

    private fun finishWithout(n: Notice) {
        _listening.value = false
        _partial.value = ""
        conversation = false
        chat.voiceState(AvatarState.IDLE)
        chat.notice.value = n
    }

    private fun kindOf(code: Int) = when (code) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> NoticeKind.NO_MATCH
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
        SpeechRecognizer.ERROR_SERVER, SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> NoticeKind.NETWORK
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> NoticeKind.LANGUAGE_UNAVAILABLE
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> NoticeKind.BUSY
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> NoticeKind.PERMISSION
        else -> NoticeKind.OTHER
    }

    companion object {
        /** Language the recognizer listens for, from the character's reply language. */
        fun recognitionTag(s: AppSettings): String = when (s.character.replyLanguage) {
            ReplyLanguage.ENGLISH -> "en-US"
            ReplyLanguage.EGYPTIAN_ARABIC -> "ar-EG"
            ReplyLanguage.MIXED -> if (s.language == AppLanguage.ARABIC) "ar-EG" else "en-US"
        }
    }
}
